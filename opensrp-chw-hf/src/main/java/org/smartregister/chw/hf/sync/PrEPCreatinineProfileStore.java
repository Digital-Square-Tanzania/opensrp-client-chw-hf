package org.smartregister.chw.hf.sync;


import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.dao.PrepCreatinineResults;
import org.smartregister.chw.hf.dao.PrepCreatinineResults.CollectionProvenance;
import org.smartregister.chw.hf.dao.PrepCreatinineResults.SpecimenStatus;
import org.smartregister.chw.hf.dao.PrepPendingCreatinine;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.JsonFormUtils;

import java.util.Collections;
import java.util.Date;
import java.util.Objects;
import java.util.function.LongSupplier;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.kvp.util.Constants.TABLES.PREP_HEPATITIS_AND_CRCL_TEST_RESULTS;
import static org.smartregister.chw.kvp.util.PrEPVisitsUtil.TEST_RESULTS_EVENT;

public final class PrEPCreatinineProfileStore implements PrepCreatinineResults.Store {
    static final String TRACK = "prep_crcl_profile_result_v1";
    private final SQLiteDatabase db;
    private final Queue queue;
    private final LongSupplier clock;

    public PrEPCreatinineProfileStore(SQLiteDatabase db) {
        this(db, PrEPCreatinineProfileStore::enqueue, System::currentTimeMillis);
    }

    PrEPCreatinineProfileStore(SQLiteDatabase db, Queue queue, LongSupplier clock) {
        this.db = db;
        this.queue = queue;
        this.clock = clock;
    }

    @Override
    public PrepCreatinineResults.Selection read(PrepTestResults.Row row) {
        if (row == null || !row.isCreatinine() || row.marpLink != null) {
            return null;
        }
        PrEPCreatinineSpecimens.State state = PrEPCreatinineSpecimens.forProjection(db, row.clientId, row.rowId);
        if (state != null) {
            PrEPCreatinineSpecimens.Selection origin = state.selection;
            if (!PrEPCreatinineRegistration.derivedCompanion(origin.sourceSubmissionId).equals(row.submissionId)) {
                // A legacy update replaced the projection. Fail closed without opening either editor.
                throw new IllegalStateException("The creatinine projection no longer matches the original submission");
            }
            SpecimenStatus status = state.status == PrEPCreatinineSpecimens.Status.RESULT ? SpecimenStatus.COMPLETED
                    : SpecimenStatus.valueOf(state.status.name());
            return new PrepCreatinineResults.Selection(row, origin.sourceVisitId, origin.sourceSubmissionId,
                    null, state.collectionDay == null ? null : LocalDate.parse(state.collectionDay),
                    state.collectionProof, status, state.resultSource == null ? null : state.resultSource.input,
                    origin.revision, state.previousRevision, status == SpecimenStatus.COMPLETED,
                    PrEPCreatinineRegistration.recordedResultDay(db, state));
        }
        PrepPendingCreatinine.RecordedWait wait = PrepPendingCreatinine.read(db, row);
        if (wait == null) {
            return null;
        }
        PrEPCreatinineSpecimens.Selection original = PrEPCreatinineSpecimens.original(
                row.clientId, wait.sourceVisitId, wait.sourceSubmissionId, row.rowId);
        return new PrepCreatinineResults.Selection(row, wait.sourceVisitId, wait.sourceSubmissionId, null,
                null, null, SpecimenStatus.PENDING, null, original.revision, null, false);
    }

    @Override
    public String complete(PrepCreatinineResults.Submission submission) {
        PrepCreatinineResults.Selection chosen = submission.selected;
        db.beginTransactionNonExclusive();
        try {
            PrepTestResults.Row row = PrepTestResults.find(db, chosen.client, chosen.row, PrepTestResults.CRCL);
            PrepCreatinineResults.Selection current = read(row);
            if (current == null || !current.canEdit() || !current.matchesRenderedSelection(chosen)) {
                throw new IllegalStateException("The selected creatinine result changed");
            }
            long now = clock.getAsLong();
            PrepCreatinineResults.Result result = PrEPCreatinineResultPayload.verify(submission.result);
            PrEPCreatinineSpecimens.Selection selected = new PrEPCreatinineSpecimens.Selection(chosen.client,
                    chosen.visit, chosen.source, chosen.row, chosen.revision);
            if (PrEPCreatinineSpecimens.revision(db, selected) == null) {
                // Only the verified legacy wait above can adopt a ledger identity here.
                PrEPCreatinineSpecimens.register(db, chosen.client, chosen.visit, chosen.source, chosen.row, null);
            }
            Event event = resultEvent(selected, chosen.projectionSubmission, submission, now);
            PrEPCreatinineSpecimens.State committed = applyResult(db, selected, event.getFormSubmissionId(),
                    now, submission.collectionDay.toString(), submission.collectionProvenance, result);
            if (!selected.revision.equals(committed.selection.revision)) {
                queue.write(event);
                JSONObject persisted = PrEPCreatinineRegistration.storedEvent(
                        db, event.getFormSubmissionId(), chosen.client, PrEPCreatinineMutation.EVENT_TYPE);
                if (!event.getDetails().get(TRACK).equals(persisted.getJSONObject("details").opt(TRACK))) {
                    throw new IllegalStateException("The exact creatinine operation was not queued");
                }
            }
            db.setTransactionSuccessful();
            return committed.selection.revision;
        } catch (Exception e) {
            throw new IllegalStateException("Could not save the exact creatinine result", e);
        } finally {
            db.endTransaction();
        }
    }

    static boolean marked(org.smartregister.domain.Event event) {
        return PrEPCreatinineMutation.detail(event, TRACK) != null;
    }

    static void replay(SQLiteDatabase db, org.smartregister.domain.Event event, PrEPCreatinineMutation.Decoder decode)
            throws JSONException {
        if (!PrEPCreatinineMutation.EVENT_TYPE.equals(event.getEventType())
                || !PREP_HEPATITIS_AND_CRCL_TEST_RESULTS.equals(event.getEntityType())
                || !"crcl".equals(PrEPCreatinineRegistration.answer(event, "test_type"))) {
            throw new IllegalStateException("Unexpected creatinine result event");
        }
        JSONObject payload = new JSONObject(event.getDetails().get(TRACK));
        String rowId = PrEPCreatinineRegistration.answer(event, "visit_id");
        if (!payload.getString("row").equals(rowId) || !event.getBaseEntityId().equals(payload.getString("client"))) {
            throw new IllegalStateException("The result event has conflicting specimen identities");
        }
        String client = event.getBaseEntityId();
        PrEPCreatinineSpecimens.Selection selected = new PrEPCreatinineSpecimens.Selection(client,
                payload.getString("visit"), payload.getString("source"), rowId, payload.getString("expected"));
        String projection = payload.getString("projection");
        if (!PrEPCreatinineRegistration.derivedCompanion(selected.sourceSubmissionId).equals(projection)
                || !selected.next("result").revision.equals(event.getFormSubmissionId())
                || !event.getFormSubmissionId().equals(payload.getString("committed"))) {
            throw new IllegalStateException("Invalid creatinine operation lineage");
        }
        PrepTestResults.Row original = PrepTestResults.find(db, client, rowId, PrepTestResults.CRCL);
        if (original == null || !projection.equals(original.submissionId)) {
            throw new IllegalStateException("The original creatinine projection is not present");
        }
        if (PrEPCreatinineSpecimens.revision(db, selected) == null) {
            // The old receiver can retain both the ordinary registration and this mutation while only projecting the former.
            JSONObject primary = PrEPCreatinineRegistration.storedEvent(db, selected.sourceSubmissionId,
                    selected.clientId, PrEP_FOLLOWUP_VISIT);
            if ("yes".equals(PrEPCreatinineRegistration.answer(primary, PrEPCreatinineCapture.CAPTURE))
                    && decode != null) {
                PrEPCreatinineMutation.recoverLinkedRegistration(db, client, selected.sourceSubmissionId, decode);
            } else {
                verifyOriginalWait(db, selected, original);
                PrEPCreatinineSpecimens.register(db, client, selected.sourceVisitId, selected.sourceSubmissionId,
                        rowId, null);
            }
        }
        long recorded = payload.getLong("recorded");
        if (event.getEventDate() == null || event.getEventDate().getMillis() != recorded) {
            throw new IllegalStateException("The creatinine operation has a conflicting recording instant");
        }
        applyResult(db, selected, event.getFormSubmissionId(), recorded, payload.getString("collection"),
                CollectionProvenance.valueOf(payload.getString("proof")),
                PrEPCreatinineResultPayload.decode(payload.getString("result")));
    }

    private static void verifyOriginalWait(SQLiteDatabase db, PrEPCreatinineSpecimens.Selection selected,
                                           PrepTestResults.Row original) throws JSONException {
        JSONObject primary = PrEPCreatinineRegistration.storedEvent(db, selected.sourceSubmissionId,
                selected.clientId, PrEP_FOLLOWUP_VISIT);
        JSONObject companion = PrEPCreatinineRegistration.storedEvent(db, original.submissionId,
                selected.clientId, TEST_RESULTS_EVENT);
        if (!PrEPCreatinineSpecimens.original(selected.clientId, selected.sourceVisitId,
                    selected.sourceSubmissionId, selected.specimenId).revision.equals(selected.revision)
                || !(selected.sourceVisitId + "-crcl").equals(selected.specimenId)
                || !(original.result == null || original.result.trim().isEmpty())
                || !"yes".equals(PrEPCreatinineRegistration.answer(primary, "tested_crcl"))
                || !"no".equals(PrEPCreatinineRegistration.answer(primary, "crcl_result_given"))
                || PrEPCreatinineRegistration.answer(primary, "crcl_results") != null
                || PrEPCreatinineRegistration.answer(primary, "prep_crcl_method") != null
                || PrEPCreatinineRegistration.answer(primary, "prep_crcl_lab_ml_min") != null
                || PrEPCreatinineRegistration.answer(primary, "prep_crcl_serum_unit") != null
                || PrEPCreatinineRegistration.answer(primary, "prep_crcl_serum_umol_l") != null
                || PrEPCreatinineRegistration.answer(primary, "prep_crcl_serum_mg_dl") != null
                || PrEPCreatinineRegistration.answer(primary, PrEPCreatinineCapture.CAPTURE) != null
                || !PREP_HEPATITIS_AND_CRCL_TEST_RESULTS.equals(companion.opt("entityType"))
                || !selected.specimenId.equals(PrEPCreatinineRegistration.answer(companion, "visit_id"))
                || !"crcl".equals(PrEPCreatinineRegistration.answer(companion, "test_type"))
                || !Objects.equals(original.date, PrEPCreatinineRegistration.answer(companion, "test_date"))
                || PrEPCreatinineRegistration.answer(companion, "test_results") != null) {
            throw new IllegalStateException("The legacy creatinine wait could not be verified");
        }
    }

    private static PrEPCreatinineSpecimens.State applyResult(SQLiteDatabase db,
            PrEPCreatinineSpecimens.Selection selected, String operation, long recorded, String day,
            CollectionProvenance proof, PrepCreatinineResults.Result result) {
        if (result == null || LocalDate.parse(day).isAfter(PrEPScreeningHivHistory.clinicDay(recorded))) {
            throw new IllegalArgumentException("Invalid creatinine collection evidence");
        }
        return PrEPCreatinineSpecimens.recordProfileResult(db, selected, day,
                new PrEPCreatinineSpecimens.ResultSource(selected.sourceVisitId, operation, recorded,
                        result.outcome, result), proof);
    }

    private static Event resultEvent(PrEPCreatinineSpecimens.Selection selected, String projection,
                                     PrepCreatinineResults.Submission submission, long now) throws JSONException {
        if (!PrEPCreatinineRegistration.derivedCompanion(selected.sourceSubmissionId).equals(projection)) {
            throw new IllegalStateException("The projection does not match the exact creatinine specimen");
        }
        String committed = selected.next("result").revision;
        JSONObject payload = PrEPCreatinineMutation.identity(selected, committed).put("recorded", now)
                .put("collection", submission.collectionDay.toString()).put("proof", submission.collectionProvenance.name())
                .put("result", PrEPCreatinineResultPayload.encode(submission.result));
        Event event = new Event();
        event.setEventType(PrEPCreatinineMutation.EVENT_TYPE);
        event.setEntityType(PREP_HEPATITIS_AND_CRCL_TEST_RESULTS);
        event.setBaseEntityId(selected.clientId);
        event.setFormSubmissionId(committed);
        event.setEventDate(new Date(now));
        event.addDetails(TRACK, payload.toString());
        add(event, "visit_id", selected.specimenId);
        add(event, "test_type", "crcl");
        return event;
    }

    private static void add(Event event, String key, String value) {
        event.addObs(new Obs().withFormSubmissionField(key).withFieldCode(key)
                .withFieldType("formsubmissionField").withFieldDataType("text").withParentCode("")
                .withValue(value).withHumanReadableValues(Collections.emptyList()));
    }

    private static void enqueue(Event event) throws JSONException {
        KvpJsonFormUtils.tagEvent(org.smartregister.util.Utils.getAllSharedPreferences(), event);
        JSONObject json = new JSONObject(JsonFormUtils.gson.toJson(event));
        json.put("eventDate", new DateTime(event.getEventDate().getTime(), DateTimeZone.UTC).toString());
        NCUtil.getSyncHelper().addEvent(event.getBaseEntityId(), json);
    }

    @FunctionalInterface
    interface Queue {
        void write(Event event) throws Exception;
    }
}
