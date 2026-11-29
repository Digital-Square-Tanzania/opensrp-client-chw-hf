package org.smartregister.chw.hf.sync;

import android.database.Cursor;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.DateTime;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.dao.PrepCreatinineResults.Result;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.domain.Event;
import org.smartregister.domain.Obs;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.kvp.util.PrEPVisitsUtil.TEST_RESULTS_EVENT;

public final class PrEPCreatinineRegistration {
    public static final String LINK_VISIT = "prep_crcl_capture_visit_v1";
    private static final String LINK_SUBMISSION = "prep_crcl_capture_submission_v1";
    private static final String SOURCE = "SELECT r.visit_id, r.primary_id, v.visit_json, p.json"
            + " FROM prep_processing_receipt r JOIN " + VisitRepository.VISIT_TABLE + " v"
            + " ON v.visit_id = r.visit_id AND v.form_submission_id = r.primary_id"
            + " AND v.base_entity_id = r.client_id AND v.visit_type = r.encounter AND v.processed = 1"
            + " JOIN prep_visit_state s ON s.visit_id = v.visit_id AND s.submitted = 1"
            + " JOIN event p ON p.formSubmissionId = r.primary_id AND p.baseEntityId = r.client_id"
            + " AND p.eventType = r.encounter"
            + " WHERE r.item_id = ? AND r.client_id = ? AND r.encounter = ? AND r.event_type = ?"
            + " AND r.position > 0 LIMIT 2";

    private PrEPCreatinineRegistration() {
    }

    static org.smartregister.clientandeventmodel.Event prepareCompanion(
            SQLiteDatabase db, Visit visit, org.smartregister.clientandeventmodel.Event companion) {
        try {
            JSONObject source = new JSONObject(visit.getJson());
            boolean loss = PrEPCreatinineLoss.hasAction(source);
            if (!loss && !"yes".equals(answer(source, PrEPCreatinineCapture.CAPTURE))) {
                return companion;
            }
            if (!matches(source, visit.getBaseEntityId(), visit.getFormSubmissionId())) {
                throw new IllegalStateException("The saved creatinine Screening was replaced");
            }
            companion.addDetails(LINK_VISIT, visit.getVisitId());
            companion.addDetails(LINK_SUBMISSION, visit.getFormSubmissionId());
            if (loss) {
                PrEPCreatinineLoss.validateEnqueue(db, visit, source);
                companion.addDetails(PrEPCreatinineLoss.ROUTE, "yes");
                return companion;
            }
            String target = sameAnswer(db, visit.getVisitId(), source, source, PrEPCreatinineCapture.TARGET);
            List<PrEPCreatinineSpecimens.State> pending = PrEPCreatinineSpecimens.pending(db, visit.getBaseEntityId());
            if (target == null && pending.isEmpty()) {
                return companion;
            }
            if (pending.size() != 1 || !pending.get(0).selection.revision.equals(target)) {
                throw new IllegalStateException("Pending creatinine specimens changed before Process");
            }
            String given = sameAnswer(db, visit.getVisitId(), source, source, "crcl_result_given");
            if ("no".equals(given)) {
                // Preserve the existing pending specimen without creating a second companion.
                return null;
            }
            if (!"yes".equals(given)) {
                throw new IllegalStateException("The saved creatinine result availability is missing");
            }
            companion.addDetails(PrEPCreatinineCapture.TARGET, target);
            return companion;
        } catch (JSONException e) {
            throw new IllegalStateException("Cannot read the saved creatinine Screening", e);
        }
    }

    static boolean targetsPending(Event event) {
        return TEST_RESULTS_EVENT.equals(event.getEventType()) && event.getDetails() != null
                && event.getDetails().containsKey(PrEPCreatinineCapture.TARGET);
    }

    /** Runs before the legacy companion projector, inside its local processing receipt. */
    static boolean apply(SQLiteDatabase db, Event companion) throws JSONException {
        if (!TEST_RESULTS_EVENT.equals(companion.getEventType())) {
            return false;
        }
        if (!"crcl".equals(answer(companion, "test_type"))) {
            if (targetsPending(companion)) {
                throw new IllegalStateException("The marked companion is not a creatinine result");
            }
            return false;
        }
        String client = companion.getBaseEntityId();
        String item = companion.getFormSubmissionId();
        try (Cursor row = db.rawQuery(SOURCE, new String[]{item, client, PrEP_FOLLOWUP_VISIT, TEST_RESULTS_EVENT})) {
            if (!row.moveToFirst()) {
                if (targetsPending(companion)) {
                    throw new IllegalStateException("No exact source receipt for the creatinine result");
                }
                return false;
            }
            String visit = row.getString(0);
            String submission = row.getString(1);
            JSONObject visitEvent = new JSONObject(row.getString(2));
            JSONObject primary = new JSONObject(row.getString(3));
            if (row.moveToNext()) {
                throw new IllegalStateException("Ambiguous original creatinine registration");
            }
            if (isLinked(companion) && (!visit.equals(companion.getDetails().get(LINK_VISIT))
                    || !submission.equals(companion.getDetails().get(LINK_SUBMISSION)))) {
                throw new IllegalStateException("The creatinine companion link disagrees with its local receipt");
            }
            if (answer(primary, PrEPCreatinineCapture.CAPTURE) == null
                    && answer(visitEvent, PrEPCreatinineCapture.CAPTURE) == null && !targetsPending(companion)
                    && !isLinked(companion)) {
                return false;
            }
            if (!matches(visitEvent, client, submission)) {
                throw new IllegalStateException("The original creatinine visit changed");
            }
            return applyCapture(db, companion, visit, submission, primary,
                    key -> sameAnswer(db, visit, visitEvent, primary, key), true);
        }
    }

    static boolean isKnownSpecimen(SQLiteDatabase db, Event event) {
        if (!"crcl".equals(answer(event, "test_type"))) {
            return false;
        }
        String specimen = answer(event, "visit_id");
        return specimen != null && PrEPCreatinineSpecimens.forProjection(db, event.getBaseEntityId(), specimen) != null;
    }

    static boolean isOriginalProjection(SQLiteDatabase db, Event event) {
        if (!"crcl".equals(answer(event, "test_type"))) {
            return false;
        }
        PrEPCreatinineSpecimens.State known = PrEPCreatinineSpecimens.forProjection(
                db, event.getBaseEntityId(), answer(event, "visit_id"));
        return known != null && derivedCompanion(known.selection.sourceSubmissionId).equals(event.getFormSubmissionId())
                && PrEPProcessingReceipt.hasProjection(db, event,
                    org.smartregister.chw.kvp.util.Constants.TABLES.PREP_HEPATITIS_AND_CRCL_TEST_RESULTS);
    }

    static boolean isLinked(Event event) {
        return TEST_RESULTS_EVENT.equals(event.getEventType()) && event.getDetails() != null
                && (event.getDetails().containsKey(LINK_VISIT) || event.getDetails().containsKey(LINK_SUBMISSION));
    }

    static boolean applyDownloaded(SQLiteDatabase db, Event companion) throws JSONException {
        if (!"crcl".equals(answer(companion, "test_type"))) {
            throw new IllegalStateException("The linked companion is not a creatinine event");
        }
        String visit = companion.getDetails().get(LINK_VISIT);
        String submission = companion.getDetails().get(LINK_SUBMISSION);
        if (visit == null || visit.isEmpty() || submission == null || submission.isEmpty()) {
            throw new IllegalStateException("The downloaded creatinine companion has an incomplete primary link");
        }
        JSONObject primary = storedEvent(db, submission, companion.getBaseEntityId(), PrEP_FOLLOWUP_VISIT);
        if (primary.optJSONObject("details") == null
                || !visit.equals(primary.getJSONObject("details").opt(LINK_VISIT))) {
            throw new IllegalStateException("The downloaded primary did not attest the original visit");
        }
        return applyCapture(db, companion, visit, submission, primary, key -> answer(primary, key), false);
    }

    static JSONObject storedEvent(SQLiteDatabase db, String submission, String client, String type) throws JSONException {
        try (Cursor rows = db.rawQuery("SELECT baseEntityId, eventType, json FROM event"
                + " WHERE formSubmissionId = ? LIMIT 2", new String[]{submission})) {
            if (!rows.moveToFirst() || !client.equals(rows.getString(0)) || !type.equals(rows.getString(1))) {
                throw new IllegalStateException("The exact source event is unavailable");
            }
            JSONObject event = new JSONObject(rows.getString(2));
            if (rows.moveToNext() || !client.equals(event.opt("baseEntityId"))
                    || !submission.equals(event.opt("formSubmissionId")) || !type.equals(event.opt("eventType"))) {
                throw new IllegalStateException("The source event identity is ambiguous or inconsistent");
            }
            return event;
        }
    }

    static String derivedCompanion(String submission) {
        return UUID.nameUUIDFromBytes(("prep:crcl:" + submission).getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static boolean applyCapture(SQLiteDatabase db, Event companion, String visit, String submission,
                                        JSONObject primary, Answers evidence, boolean local) throws JSONException {
        String client = companion.getBaseEntityId();
        String specimen = answer(companion, "visit_id");
        if (!derivedCompanion(submission).equals(companion.getFormSubmissionId())
                || !(visit + "-crcl").equals(specimen) || !matches(primary, client, submission)) {
            throw new IllegalStateException("The creatinine registration does not match its original submission");
        }
        boolean loss = companion.getDetails() != null && "yes".equals(companion.getDetails().get(PrEPCreatinineLoss.ROUTE));
        if (loss != PrEPCreatinineLoss.hasAction(primary)) {
            throw new IllegalStateException("The creatinine action does not match its saved primary");
        }
        long recorded = DateTime.parse(primary.getString("eventDate")).getMillis();
        if (loss) {
            String lost = evidence.read(PrEPCreatinineLoss.LOST);
            String replacement = evidence.read(PrEPCreatinineLoss.REPLACE);
            if ("yes".equals(evidence.read("tested_crcl")) || targetsPending(companion)) {
                throw new IllegalStateException("The creatinine action conflicts with a returned result");
            }
            return PrEPCreatinineLoss.apply(db, client, visit, submission,
                    PrEPScreeningHivHistory.clinicDay(recorded), lost, replacement,
                    evidence.read(PrEPCreatinineLoss.DAY));
        }
        if (!"yes".equals(evidence.read(PrEPCreatinineCapture.CAPTURE))
                || !"yes".equals(evidence.read("tested_crcl"))) {
            throw new IllegalStateException("Missing saved creatinine Screening evidence");
        }
        String collection = evidence.read(PrEPCreatinineCapture.COLLECTION_DAY);
        boolean documented = "yes".equals(evidence.read(PrEPCreatinineCapture.DOCUMENTED));
        String day = PrEPCreatinineCapture.documentedDay(collection, PrEPScreeningHivHistory.clinicDay(recorded));
        String availability = evidence.read("crcl_result_given");
        String clearance = evidence.read(PrEPCreatinineCapture.CLEARANCE);
        String outcome = evidence.read(PrEPCreatinineCapture.OUTCOME);
        if (!("yes".equals(availability) && clearance != null || "no".equals(availability) && clearance == null)
                || (outcome == null) != (clearance == null)) {
            throw new IllegalStateException("Inconsistent saved creatinine result");
        }
        PrEPCreatinineSpecimens.ResultSource result = null;
        if (clearance != null) {
            String method = evidence.read("prep_crcl_method");
            boolean lab = "lab".equals(method);
            String unit = lab ? "ml_min" : evidence.read("prep_crcl_serum_unit");
            String raw = evidence.read(lab ? "prep_crcl_lab_ml_min"
                    : "umol_l".equals(unit) ? "prep_crcl_serum_umol_l" : "prep_crcl_serum_mg_dl");
            Result input = PrEPCreatinineResultPayload.verify(new Result(method, unit, raw,
                    lab ? null : evidence.read("client_weight"),
                    lab ? null : evidence.read(PrEPCreatinineCapture.RESULT_AGE),
                    lab ? null : evidence.read(PrEPCreatinineCapture.RESULT_SEX), clearance, outcome));
            result = new PrEPCreatinineSpecimens.ResultSource(visit, submission, recorded, outcome, input);
        }
        String target = evidence.read(PrEPCreatinineCapture.TARGET);
        if (target != null || targetsPending(companion)) {
            if (target == null || !targetsPending(companion)
                    || !target.equals(companion.getDetails().get(PrEPCreatinineCapture.TARGET)) || result == null) {
                throw new IllegalStateException("The companion does not match the exact saved pending selection");
            }
            PrEPCreatinineSpecimens.State selected = PrEPCreatinineSpecimens.revision(db, client, target);
            if (selected == null || selected.status != PrEPCreatinineSpecimens.Status.PENDING
                    || selected.selection.sourceVisitId.equals(visit)
                    || day != null && !documented && !day.equals(selected.collectionDay)) {
                throw new IllegalStateException("The original pending selection is unavailable");
            }
            // The pending count is a local Save/Process rule. Download binds the recorded exact revision
            // and does not depend on the order in which another device learned of unrelated specimens.
            PrEPCreatinineSpecimens.recordProcessedResult(db, selected.selection, day,
                    result.input.method, clearance, result, local);
            return true;
        }
        if (day != null && !documented) {
            throw new IllegalStateException("Missing documentary evidence for a creatinine collection day");
        }
        PrEPCreatinineSpecimens.State registered =
                PrEPCreatinineSpecimens.register(db, client, visit, submission, specimen, day);
        if (result != null) {
            PrEPCreatinineSpecimens.recordProcessedResult(db, registered.selection, day,
                    result.input.method, clearance, result, false);
        }
        return false;
    }

    @FunctionalInterface
    private interface Answers {
        String read(String key) throws JSONException;
    }

    private static boolean matches(JSONObject event, String client, String submission) {
        return client.equals(event.opt("baseEntityId")) && submission.equals(event.opt("formSubmissionId"))
                && PrEP_FOLLOWUP_VISIT.equals(event.opt("eventType"));
    }

    private static String sameAnswer(SQLiteDatabase db, String visit, JSONObject local, JSONObject primary, String key)
            throws JSONException {
        String answer = answer(primary, key);
        if (!Objects.equals(answer, answer(local, key))) {
            throw new IllegalStateException("Creatinine source event differs from the selected visit");
        }
        try (Cursor detail = db.rawQuery("SELECT details FROM " + VisitDetailsRepository.VISIT_DETAILS_TABLE
                + " WHERE visit_id = ? AND visit_key = ? LIMIT 2", new String[]{visit, key})) {
            String saved = detail.moveToFirst() ? detail.getString(0) : null;
            if (!Objects.equals(answer, saved) || detail.moveToNext()) {
                throw new IllegalStateException("Creatinine source event differs from its exact visit detail");
            }
        }
        return answer;
    }

    static String answer(JSONObject event, String key) throws JSONException {
        JSONArray observations = event.getJSONArray("obs");
        String value = null;
        for (int index = 0; index < observations.length(); index++) {
            JSONObject obs = observations.getJSONObject(index);
            if (key.equals(obs.opt("formSubmissionField"))) {
                JSONArray values = obs.optJSONArray("values");
                if (value != null || values == null || values.length() != 1 || !(values.opt(0) instanceof String)) {
                    throw new JSONException("Ambiguous creatinine observation " + key);
                }
                value = values.getString(0);
            }
        }
        return value;
    }

    static String answer(Event event, String key) {
        String value = null;
        if (event.getObs() != null) {
            for (Obs obs : event.getObs()) {
                if (key.equals(obs.getFormSubmissionField())) {
                    List<Object> values = obs.getValues();
                    if (value != null || values == null || values.size() != 1 || !(values.get(0) instanceof String)) {
                        throw new IllegalArgumentException("Ambiguous creatinine companion observation " + key);
                    }
                    value = (String) values.get(0);
                }
            }
        }
        return value;
    }
}
