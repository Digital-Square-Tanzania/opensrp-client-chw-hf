package org.smartregister.chw.hf.sync.utils;

import android.content.ContentValues;
import android.database.Cursor;

import com.google.gson.Gson;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTime;
import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.dao.PrepCreatinineResults;
import org.smartregister.chw.hf.dao.PrepCreatinineResults.Result;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.domain.Event;
import org.smartregister.domain.Obs;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.kvp.util.PrEPVisitsUtil.TEST_RESULTS_EVENT;
import static org.smartregister.chw.kvp.util.Constants.TABLES.PREP_HEPATITIS_AND_CRCL_TEST_RESULTS;

public final class PrEPCreatinineRegistration {
    public static final String LINK_VISIT = "prep_crcl_capture_visit_v1";
    private static final Gson GSON = new Gson();
    private static final List<String> CAPTURE_FIELDS = List.of(
            PrEPCreatinineCapture.CAPTURE, PrEPCreatinineCapture.TARGET, PrEPCreatinineCapture.DOCUMENTED,
            PrEPCreatinineCapture.COLLECTION_DAY, PrEPCreatinineCapture.CLEARANCE, PrEPCreatinineCapture.OUTCOME,
            "tested_crcl", "crcl_result_given", "crcl_results", "crcl_test_date", "prep_crcl_method",
            "prep_crcl_lab_ml_min", "prep_crcl_serum_unit", "prep_crcl_serum_umol_l", "prep_crcl_serum_mg_dl",
            PrEPCreatinineCapture.RESULT_AGE, PrEPCreatinineCapture.RESULT_SEX, PrEPCreatinineCapture.RESULT_WEIGHT);
    private static final String DEFERRED = "prep_creatinine_deferred_collection";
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
                if ("yes".equals(answer(source, "tested_crcl"))) {
                    validateNewCapture(db, visit, key -> sameAnswer(db, visit.getVisitId(), source, source, key));
                }
                return companion;
            }
            if (!matches(source, visit.getBaseEntityId(), visit.getFormSubmissionId())) {
                throw new IllegalStateException("The saved creatinine Screening was replaced");
            }
            if (retainedPendingDisposition(db, visit, source) != null
                    || !loss && retainedHistoryCaptureSubmission(db, visit, source) != null) {
                // Processing a revised questionnaire must not register or overwrite the same specimen.
                return null;
            }
            companion.addDetails(LINK_VISIT, visit.getVisitId());
            companion.addDetails(LINK_SUBMISSION, visit.getFormSubmissionId());
            if (loss) {
                PrEPCreatinineSpecimens.State original = PrEPCreatinineLoss.validateEnqueue(db, visit, source);
                PrEPCreatinineMutation.requireProjection(db, original.selection);
                JSONObject target = lossEvidence(original, visit.getVisitId(), visit.getFormSubmissionId(),
                        PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime()),
                        key -> sameAnswer(db, visit.getVisitId(), source, source, key));
                companion.setEventType(PrEPCreatinineMutation.EVENT_TYPE);
                companion.addDetails(PrEPCreatinineMutation.TARGET, target.toString());
                companion.addDetails(PrEPCreatinineLoss.ROUTE, "yes");
                return companion;
            }
            String target = sameAnswer(db, visit.getVisitId(), source, source, PrEPCreatinineCapture.TARGET);
            if (target == null) {
                validateNewCapture(db, visit, key -> sameAnswer(db, visit.getVisitId(), source, source, key));
                return companion;
            }
            PrEPCreatinineSpecimens.State original = PrEPCreatinineSpecimens.requireSinglePending(
                    db, visit.getBaseEntityId(), target);
            String given = sameAnswer(db, visit.getVisitId(), source, source, "crcl_result_given");
            if ("no".equals(given)) {
                // Preserve the existing pending specimen without creating a second companion.
                return null;
            }
            if (!"yes".equals(given)) {
                throw new IllegalStateException("The saved creatinine result availability is missing");
            }
            PrEPCreatinineMutation.requireProjection(db, original.selection);
            Answers fields = key -> sameAnswer(db, visit.getVisitId(), source, source, key);
            LocalDate today = PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime());
            String day = PrEPCreatinineCapture.documentedDay(fields.read(PrEPCreatinineCapture.COLLECTION_DAY), today);
            screeningResultDay(fields, day == null ? original.collectionDay : day, today);
            JSONObject evidence = resultEvidence(original, day, "yes".equals(fields.read(PrEPCreatinineCapture.DOCUMENTED)),
                    result(fields, fields.read(PrEPCreatinineCapture.CLEARANCE),
                            fields.read(PrEPCreatinineCapture.OUTCOME)));
            companion.setEventType(PrEPCreatinineMutation.EVENT_TYPE);
            companion.addDetails(PrEPCreatinineMutation.TARGET, evidence.toString());
            companion.addDetails(PrEPCreatinineCapture.TARGET, target);
            return companion;
        } catch (JSONException e) {
            throw new IllegalStateException("Cannot read the saved creatinine Screening", e);
        }
    }

    private static void validateNewCapture(SQLiteDatabase db, Visit visit, Answers evidence)
            throws JSONException {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime());
        String day = PrEPCreatinineCapture.newCollectionDay(evidence.read(PrEPCreatinineCapture.DOCUMENTED),
                evidence.read(PrEPCreatinineCapture.COLLECTION_DAY), today);
        String client = visit.getBaseEntityId();
        PrEPCreatinineSpecimens.Selection registration = PrEPCreatinineSpecimens.original(client, visit.getVisitId(),
                visit.getFormSubmissionId(), visit.getVisitId() + "-crcl");
        PrEPCreatinineSpecimens.State existing = PrEPCreatinineSpecimens.revision(db, registration);
        if (existing != null) {
            if (existing.replacesSpecimen != null || !Objects.equals(day, existing.collectionDay)) {
                throw new IllegalStateException("The saved collection differs from its original registration");
            }
            return;
        }
        if (evidence.read(PrEPCreatinineCapture.CAPTURE) == null) {
            PrepTestResults.Row projection = PrepTestResults.find(db, client, registration.specimenId, PrepTestResults.CRCL);
            if (projection != null && derivedCompanion(registration.sourceSubmissionId).equals(projection.submissionId)) {
                return;
            }
        }
        PrEPCreatinineSpecimens.requireFreeCollectionDay(db, client, day);
        PrEPCreatinineSpecimens.requireNoPending(db, client);
    }

    static boolean createsSpecimen(JSONObject event) throws JSONException {
        return PrEPCreatinineCapture.isNewCapture(answer(event, PrEPCreatinineCapture.CAPTURE),
                answer(event, PrEPCreatinineCapture.TARGET))
                || answer(event, PrEPCreatinineCapture.CAPTURE) == null && "yes".equals(answer(event, "tested_crcl"))
                || PrEPCreatinineLoss.choice(answer(event, PrEPCreatinineLoss.REPLACE)) != null;
    }

    static void validateCollectionBeforeProcess(SQLiteDatabase db, Visit visit, JSONObject source) throws JSONException {
        if (retainedPendingDisposition(db, visit, source) != null) {
            return;
        }
        if (PrEPCreatinineLoss.hasAction(source)) {
            PrEPCreatinineLoss.validateEnqueue(db, visit, source);
        } else if (retainedHistoryCaptureSubmission(db, visit, source) == null) {
            validateNewCapture(db, visit, key -> sameAnswer(db, visit.getVisitId(), source, source, key));
        }
    }

    /** A History revision keeps its original disposition and never processes the specimen a second time. */
    static String retainedPendingDisposition(SQLiteDatabase db, Visit visit, JSONObject source) throws JSONException {
        String disposition = answer(source, PrEPCreatinineCapture.DISPOSITION);
        if (disposition == null) {
            return null;
        }
        String client = visit.getBaseEntityId();
        String visitId = visit.getVisitId();
        String submission = visit.getFormSubmissionId();
        List<String> ancestors = PrEPVisitRevisions.ancestors(
                GSON.fromJson(source.toString(), org.smartregister.clientandeventmodel.Event.class).getDetails(),
                submission);
        for (String ancestor : ancestors) {
            JSONObject primary;
            try {
                primary = storedEvent(db, ancestor, client, PrEP_FOLLOWUP_VISIT);
            } catch (IllegalStateException missing) {
                continue;
            }
            long service = visit.getDate().getTime();
            verifyDispositionVisit(source, primary, client, submission, visitId, service);
            Answers exact = key -> sameAnswer(db, visitId, source, primary, key);
            exact.read(PrEPCreatinineCapture.DISPOSITION);
            exact.read(PrEPCreatinineCapture.NEW_SAMPLE);
            exact.read(PrEPCreatinineCapture.RESULT_DATE);
            String lost = exact.read(PrEPCreatinineLoss.LOST);
            String replacement = exact.read(PrEPCreatinineLoss.REPLACE);
            String replacementDay = exact.read(PrEPCreatinineLoss.DAY);
            for (String key : CAPTURE_FIELDS) {
                exact.read(key);
            }
            if ("waiting".equals(disposition)) {
                return ancestor;
            }
            if ("lost".equals(disposition)) {
                LocalDate today = PrEPScreeningHivHistory.clinicDay(service);
                PrEPCreatinineLoss.verifyDisposition(disposition, exact.read(PrEPCreatinineCapture.NEW_SAMPLE),
                        lost, replacement, replacementDay, today);
                if (hasAppliedLoss(db, client, visitId, ancestor, lost, replacement)) {
                    return ancestor;
                }
            } else if ("returned".equals(disposition)
                    && PrEPCreatinineSpecimens.recordedBy(db, client, visitId, ancestor) != null) {
                return ancestor;
            }
            throw new IllegalStateException("The original pending specimen disposition has not been applied");
        }
        if (!ancestors.isEmpty()) {
            throw new IllegalStateException("The original pending specimen disposition is unavailable");
        }
        return null;
    }

    private static void verifyDispositionVisit(JSONObject source, JSONObject primary, String client, String submission,
                                               String visitId, long service) throws JSONException {
        if (!matches(source, client, submission)
                || !visitId.equals(source.getJSONObject("details").opt(LINK_VISIT))
                || !visitId.equals(primary.getJSONObject("details").opt(LINK_VISIT))
                || DateTime.parse(primary.getString("eventDate")).getMillis() != service) {
            throw new IllegalStateException("The original pending disposition belongs to a different visit");
        }
    }

    private static boolean hasAppliedLoss(SQLiteDatabase db, String client, String visit, String ancestor,
                                          String lost, String replacement) {
        PrEPCreatinineSpecimens.State original = PrEPCreatinineSpecimens.revision(db, client, lost);
        return original != null && PrEPCreatinineSpecimens.revision(db, original.selection.next("loss")) != null
                && (replacement == null || PrEPCreatinineSpecimens.find(db, client, visit, ancestor,
                        visit + "-crcl") != null);
    }

    private static Result screeningResult(JSONObject event) throws JSONException {
        return result(key -> answer(event, key), answer(event, PrEPCreatinineCapture.CLEARANCE),
                answer(event, PrEPCreatinineCapture.OUTCOME));
    }

    /** Use the same audited result correction as Profile, inside the History transaction. */
    static void correctHistoryResult(SQLiteDatabase db, Visit previous, Visit replacement) {
        try {
            JSONObject before = new JSONObject(previous.getJson());
            if (!"serum_cg".equals(answer(before, "prep_crcl_method"))
                    || !PrEPCreatinineCapture.isNewCapture(answer(before, PrEPCreatinineCapture.CAPTURE),
                            answer(before, PrEPCreatinineCapture.TARGET))) {
                return;
            }
            JSONObject after = new JSONObject(replacement.getJson());
            Result original = screeningResult(before);
            Result corrected = screeningResult(after);
            if (original.equals(corrected)) {
                return;
            }
            String visit = previous.getVisitId();
            PrEPCreatinineProfileStore store = new PrEPCreatinineProfileStore(db);
            PrepCreatinineResults.Selection selection = store.read(PrepTestResults.find(db,
                    previous.getBaseEntityId(), visit + "-crcl", PrepTestResults.CRCL));
            if (selection == null || !visit.equals(selection.visit) || !original.equals(selection.result)
                    || !PrEPVisitRevisions.ancestors(GSON.fromJson(replacement.getJson(),
                            org.smartregister.clientandeventmodel.Event.class).getDetails(),
                            replacement.getFormSubmissionId()).contains(selection.source)
                    || !Objects.equals(answer(before, PrEPCreatinineCapture.COLLECTION_DAY),
                            answer(after, PrEPCreatinineCapture.COLLECTION_DAY))) {
                throw new IllegalStateException("The original creatinine specimen has changed");
            }
            store.complete(PrepCreatinineResults.Submission.correction(selection, corrected));
        } catch (JSONException invalid) {
            throw new IllegalStateException("Invalid historical creatinine result", invalid);
        }
    }

    public static void linkHistoryCapture(org.smartregister.clientandeventmodel.Event event, String visitId) {
        event.addDetails(LINK_VISIT, visitId);
        event.addDetails(LINK_SUBMISSION, event.getFormSubmissionId());
    }

    /** Resolves the exact source of a new capture carried forward by a History amendment. */
    static String retainedHistoryCaptureSubmission(SQLiteDatabase db, Visit visit, JSONObject source) throws JSONException {
        boolean awaitingResult = "no".equals(answer(source, "crcl_result_given"));
        PrEPCreatinineSpecimens.State retained = retainedHistoryCapture(db, visit, source, awaitingResult);
        if (retained == null) {
            return null;
        }
        return awaitingResult ? retained.selection.sourceSubmissionId : retained.resultSource.submissionId;
    }

    static PrEPCreatinineSpecimens.State retainedHistoryResult(SQLiteDatabase db, Visit visit, JSONObject source)
            throws JSONException {
        return retainedHistoryCapture(db, visit, source, false);
    }

    /** A superseding visit keeps the original registration and its primary and companion events. */
    private static PrEPCreatinineSpecimens.State retainedHistoryCapture(SQLiteDatabase db, Visit visit, JSONObject source,
                                                                        boolean awaitingResult) throws JSONException {
        if (!PrEPCreatinineCapture.isNewCapture(answer(source, PrEPCreatinineCapture.CAPTURE),
                answer(source, PrEPCreatinineCapture.TARGET)) || PrEPCreatinineLoss.hasAction(source)) {
            return null;
        }
        JSONObject routing = source.optJSONObject("details");
        if (routing == null) {
            return null;
        }
        List<String> ancestors = PrEPVisitRevisions.ancestors(
                GSON.fromJson(source.toString(), org.smartregister.clientandeventmodel.Event.class).getDetails(),
                visit.getFormSubmissionId());
        // A History edit can collect the first specimen. Later edits must still prove its original source.
        boolean firstCapture = visit.getFormSubmissionId().equals(routing.opt(LINK_SUBMISSION))
                && visit.getVisitId().equals(routing.opt(LINK_VISIT));
        if (ancestors.isEmpty() || firstCapture) {
            return null;
        }
        long serviceTime = visit.getDate().getTime();
        requireReplacementCapture(source, routing, visit, serviceTime, awaitingResult);
        return findRetainedCapture(db, visit, source, ancestors, awaitingResult, serviceTime);
    }

    private static PrEPCreatinineSpecimens.State findRetainedCapture(SQLiteDatabase db, Visit visit, JSONObject source,
            List<String> ancestors, boolean awaitingResult, long serviceTime) throws JSONException {
        String client = visit.getBaseEntityId();
        String visitId = visit.getVisitId();
        String specimen = visitId + "-crcl";
        for (String ancestor : ancestors) {
            PrEPCreatinineSpecimens.State recorded = awaitingResult ? null
                    : PrEPCreatinineSpecimens.recordedBy(db, client, visitId, ancestor);
            if (!awaitingResult && recorded == null) {
                continue;
            }
            PrEPCreatinineSpecimens.State original = PrEPCreatinineSpecimens.revision(db,
                    PrEPCreatinineSpecimens.original(client, visitId, ancestor, specimen));
            if (awaitingResult && original == null) {
                continue;
            }
            if (!canRetainCapture(original, recorded, serviceTime, awaitingResult)) {
                break;
            }
            PrEPCreatinineSpecimens.State retained = verifyRetainedCapture(db, visit, source, ancestor, original,
                    recorded, awaitingResult, serviceTime);
            if (retained != null) {
                return retained;
            }
            break;
        }
        // A History edit can precede the very first Process. Only a matching local
        // chain with no prior registration may use the normal new-capture checks.
        if (isUnprocessedCapture(db, visit, source, ancestors, serviceTime)) {
            return null;
        }
        throw new IllegalStateException("The original dated creatinine result cannot be verified for this replacement");
    }

    private static boolean isUnprocessedCapture(SQLiteDatabase db, Visit visit, JSONObject source,
                                                List<String> ancestors, long serviceTime) throws JSONException {
        String client = visit.getBaseEntityId();
        String visitId = visit.getVisitId();
        String specimen = visitId + "-crcl";
        if (!Boolean.FALSE.equals(visit.getProcessed())
                || PrEPCreatinineSpecimens.forProjection(db, client, specimen) != null
                || PrepTestResults.find(db, client, specimen, PrepTestResults.CRCL) != null) {
            return false;
        }
        for (String ancestor : ancestors) {
            JSONObject original = PrEPVisitRevisions.unqueuedSnapshot(db, client, ancestor);
            if (original == null || !matches(original, client, ancestor)
                    || !visitId.equals(original.getJSONObject("details").opt(LINK_VISIT))
                    || DateTime.parse(original.getString("eventDate")).getMillis() != serviceTime
                    || retainedCollectionDay(db, visit, source, original, serviceTime) == null) {
                return false;
            }
        }
        return true;
    }

    private static PrEPCreatinineSpecimens.State verifyRetainedCapture(SQLiteDatabase db, Visit visit, JSONObject source,
            String ancestor, PrEPCreatinineSpecimens.State original, PrEPCreatinineSpecimens.State recorded,
            boolean awaitingResult, long serviceTime) throws JSONException {
        String client = visit.getBaseEntityId();
        String visitId = visit.getVisitId();
        String specimen = visitId + "-crcl";
        JSONObject primary = storedEvent(db, ancestor, client, PrEP_FOLLOWUP_VISIT);
        JSONObject companion = storedEvent(db, derivedCompanion(ancestor), client, TEST_RESULTS_EVENT);
        if (!matchesOriginalCapture(primary, companion, visitId, ancestor, specimen, serviceTime)) {
            return null;
        }
        PrEPCreatinineMutation.requireProjection(db, original.selection);
        if (!awaitingResult && "serum_cg".equals(answer(primary, "prep_crcl_method"))
                && !screeningResult(primary).equals(screeningResult(source))) {
            // A correction belongs to this specimen only if the Profile revision already proves its inputs.
            PrEPCreatinineSpecimens.State current = PrEPCreatinineSpecimens.forProjection(db, client, specimen);
            if (current == null || !ancestor.equals(current.selection.sourceSubmissionId)
                    || current.resultSource == null || !screeningResult(source).equals(current.resultSource.input)
                    || !original.collectionDay.equals(retainedCollectionDay(db, visit, source, source, serviceTime))) {
                throw new IllegalStateException("Unverified History correction");
            }
            return current;
        }
        String day = retainedCollectionDay(db, visit, source, primary, serviceTime);
        if (!original.collectionDay.equals(day)) {
            return null;
        }
        Answers exact = key -> sameAnswer(db, visitId, source, primary, key);
        return retainedResult(original, recorded, companion, exact, awaitingResult);
    }

    private static void requireReplacementCapture(JSONObject source, JSONObject routing, Visit visit,
                                                  long serviceTime, boolean awaitingResult) throws JSONException {
        if (!matches(source, visit.getBaseEntityId(), visit.getFormSubmissionId())
                || !visit.getVisitId().equals(routing.opt(LINK_VISIT))
                || !(awaitingResult ? "no" : "yes").equals(answer(source, "crcl_result_given"))
                || !"yes".equals(answer(source, PrEPCreatinineCapture.DOCUMENTED))
                || DateTime.parse(source.getString("eventDate")).getMillis() != serviceTime) {
            throw new IllegalStateException("The PrEP replacement lacks its original creatinine capture evidence");
        }
    }

    private static boolean matchesOriginalCapture(JSONObject primary, JSONObject companion, String visitId,
                                                  String ancestor, String specimen, long serviceTime) throws JSONException {
        JSONObject link = companion.getJSONObject("details");
        return visitId.equals(primary.getJSONObject("details").opt(LINK_VISIT))
                && DateTime.parse(primary.getString("eventDate")).getMillis() == serviceTime
                && PREP_HEPATITIS_AND_CRCL_TEST_RESULTS.equals(companion.opt("entityType"))
                && visitId.equals(link.opt(LINK_VISIT)) && ancestor.equals(link.opt(LINK_SUBMISSION))
                && specimen.equals(answer(companion, "visit_id")) && "crcl".equals(answer(companion, "test_type"));
    }

    private static String retainedCollectionDay(SQLiteDatabase db, Visit visit, JSONObject source, JSONObject primary,
                                                long serviceTime) throws JSONException {
        String visitId = visit.getVisitId();
        JSONObject pending = Boolean.TRUE.equals(visit.getProcessed()) ? source : new JSONObject(visit.getPreProcessedJson());
        if (!matches(pending, visit.getBaseEntityId(), visit.getFormSubmissionId()) || !visitId.equals(pending.getJSONObject("details").opt(LINK_VISIT))) {
            return null;
        }
        for (String field : CAPTURE_FIELDS) {
            if (!Objects.equals(sameAnswer(db, visitId, source, primary, field), answer(pending, field))) {
                throw new IllegalStateException("The submitted creatinine evidence differs from its original result");
            }
        }
        Answers exact = key -> sameAnswer(db, visitId, source, primary, key);
        return PrEPCreatinineCapture.documentedDay(exact.read(PrEPCreatinineCapture.COLLECTION_DAY),
                PrEPScreeningHivHistory.clinicDay(serviceTime));
    }

    private static PrEPCreatinineSpecimens.State retainedResult(PrEPCreatinineSpecimens.State original,
            PrEPCreatinineSpecimens.State recorded, JSONObject companion, Answers exact, boolean awaitingResult)
            throws JSONException {
        if (awaitingResult) {
            return original.replacesSpecimen == null && "yes".equals(exact.read("tested_crcl"))
                    && StringUtils.isBlank(answer(companion, "test_results")) ? original : null;
        }
        String clearance = exact.read(PrEPCreatinineCapture.CLEARANCE);
        String outcome = exact.read(PrEPCreatinineCapture.OUTCOME);
        return Objects.equals(recorded.clearance, clearance)
                && Objects.equals(recorded.resultSource.outcome, outcome)
                && recorded.resultSource.input.equals(result(exact, clearance, outcome)) ? recorded : null;
    }

    private static boolean canRetainCapture(PrEPCreatinineSpecimens.State original,
            PrEPCreatinineSpecimens.State recorded, long serviceTime, boolean awaitingResult) {
        return original != null && original.status == PrEPCreatinineSpecimens.Status.PENDING
                && original.collectionDay != null
                && (awaitingResult || matchesRecordedCapture(original, recorded, serviceTime));
    }

    private static boolean matchesRecordedCapture(PrEPCreatinineSpecimens.State original,
                                                  PrEPCreatinineSpecimens.State recorded, long serviceTime) {
        return original.collectionDay.equals(recorded.collectionDay)
                && original.selection.next("result").revision.equals(recorded.selection.revision)
                && original.selection.revision.equals(recorded.previousRevision)
                && recorded.resultSource != null && recorded.resultSource.recordedAt == serviceTime
                && recorded.resultSource.input != null;
    }

    public static boolean targetsPending(Event event) {
        return PrEPCreatinineMutation.detail(event, PrEPCreatinineCapture.TARGET) != null;
    }

    /** Runs before the legacy companion projector, inside its local processing receipt. */
    public static boolean apply(SQLiteDatabase db, Event companion) throws JSONException {
        if (!TEST_RESULTS_EVENT.equals(companion.getEventType())
                && !PrEPCreatinineMutation.EVENT_TYPE.equals(companion.getEventType())) {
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
        try (Cursor row = db.rawQuery(SOURCE, new String[]{item, client, PrEP_FOLLOWUP_VISIT, companion.getEventType()})) {
            if (!row.moveToFirst()) {
                if (targetsPending(companion)) {
                    throw new IllegalStateException("No exact source receipt for the creatinine result");
                }
                return false;
            }
            return applyFromReceipt(db, companion, client, row);
        }
    }

    private static boolean applyFromReceipt(SQLiteDatabase db, Event companion, String client, Cursor row)
            throws JSONException {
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
                key -> sameAnswer(db, visit, visitEvent, primary, key), true, null, false);
    }

    public static boolean isCreatinine(Event event) {
        return PREP_HEPATITIS_AND_CRCL_TEST_RESULTS.equals(event.getEntityType())
                && "crcl".equals(answer(event, "test_type"));
    }

    public static void deferCollection(SQLiteDatabase db, Event event) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + DEFERRED + " (submission_id TEXT PRIMARY KEY NOT NULL)");
        db.execSQL("INSERT OR IGNORE INTO " + DEFERRED + " (submission_id) VALUES (?)",
                new Object[]{event.getFormSubmissionId()});
    }

    public static List<String> deferredCollections(SQLiteDatabase db) {
        if (!hasDeferredTable(db)) {
            return Collections.emptyList();
        }
        List<String> pending = new ArrayList<>();
        try (Cursor rows = db.rawQuery("SELECT submission_id FROM " + DEFERRED + " ORDER BY rowid", null)) {
            while (rows.moveToNext()) {
                pending.add(rows.getString(0));
            }
        }
        return pending;
    }

    public static boolean clearDeferredCollection(SQLiteDatabase db, Event event) {
        return hasDeferredTable(db)
                && db.delete(DEFERRED, "submission_id = ?", new String[]{event.getFormSubmissionId()}) == 1;
    }

    private static boolean hasDeferredTable(SQLiteDatabase db) {
        try (Cursor table = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
                new String[]{DEFERRED})) {
            return table.moveToFirst();
        }
    }

    /** Older companions lack a ledger marker. An active untracked row still reserves the pending slot. */
    public static boolean shouldProjectLegacy(SQLiteDatabase db, Event event) {
        if (isKnownSpecimen(db, event)) {
            if (!isOriginalProjection(db, event)) {
                throw new IllegalStateException("The creatinine operation requires a verified lineage marker");
            }
            return false;
        }
        String client = event.getBaseEntityId();
        String specimen = answer(event, "visit_id");
        String date = answer(event, "test_date");
        String result = answer(event, "test_results");
        if (!PREP_HEPATITIS_AND_CRCL_TEST_RESULTS.equals(event.getEntityType())
                || specimen == null || specimen.trim().isEmpty()) {
            throw new IllegalStateException("The legacy creatinine projection has no exact specimen identity");
        }
        PrepTestResults.Row row = PrepTestResults.find(db, client, specimen, PrepTestResults.CRCL);
        if (row == null) {
            requireNewLegacyProjection(db, event, client, specimen);
            return true;
        }
        return shouldUpdateLegacyProjection(row, event.getFormSubmissionId(), date, result);
    }

    private static void requireNewLegacyProjection(SQLiteDatabase db, Event event, String client, String specimen) {
        if (PrepTestResults.EVENT_TYPE.equals(event.getEventType())) {
            throw new IllegalStateException("The selected legacy creatinine result is unavailable");
        }
        try (Cursor ambiguous = db.rawQuery("SELECT 1 FROM " + PREP_HEPATITIS_AND_CRCL_TEST_RESULTS
                + " WHERE entity_id = ? AND base_entity_id = ? AND test_type = 'crcl' LIMIT 1",
                new String[]{client, specimen})) {
            if (ambiguous.moveToFirst()) {
                throw new IllegalStateException("The legacy creatinine specimen is ambiguous");
            }
        }
        PrEPCreatinineSpecimens.requireNoPending(db, client);
    }

    private static boolean shouldUpdateLegacyProjection(PrepTestResults.Row row, String submission, String date,
                                                        String result) {
        if (submission != null && submission.equals(row.submissionId) && Objects.equals(row.date, date)
                && Objects.equals(row.result, result)) {
            return false;
        }
        if (!row.matchesLegacyCreatinineEdit(submission, date, result)) {
            throw new IllegalStateException("Use Test Results to resolve the exact creatinine specimen");
        }
        return true;
    }

    private static boolean isKnownSpecimen(SQLiteDatabase db, Event event) {
        if (!"crcl".equals(answer(event, "test_type"))) {
            return false;
        }
        String specimen = answer(event, "visit_id");
        return specimen != null && PrEPCreatinineSpecimens.forProjection(db, event.getBaseEntityId(), specimen) != null;
    }

    private static boolean isOriginalProjection(SQLiteDatabase db, Event event) {
        if (!"crcl".equals(answer(event, "test_type"))) {
            return false;
        }
        PrEPCreatinineSpecimens.State known = PrEPCreatinineSpecimens.forProjection(
                db, event.getBaseEntityId(), answer(event, "visit_id"));
        return known != null && derivedCompanion(known.selection.sourceSubmissionId).equals(event.getFormSubmissionId())
                && PrEPProcessingReceipt.hasProjection(db, event,
                    org.smartregister.chw.kvp.util.Constants.TABLES.PREP_HEPATITIS_AND_CRCL_TEST_RESULTS);
    }

    public static boolean isLinked(Event event) {
        return PrEPCreatinineMutation.detail(event, LINK_VISIT) != null
                || PrEPCreatinineMutation.detail(event, LINK_SUBMISSION) != null;
    }

    public static boolean applyDownloaded(SQLiteDatabase db, Event companion, PrEPCreatinineMutation.Decoder decode)
            throws JSONException {
        return applyDownloaded(db, companion, decode, false);
    }

    static boolean applyDownloaded(SQLiteDatabase db, Event companion, PrEPCreatinineMutation.Decoder decode,
                                   boolean resolvingInSameTransaction) throws JSONException {
        if (resolvingInSameTransaction && !db.inTransaction()) {
            throw new IllegalStateException("Explicit reconciliation requires a write transaction");
        }
        if (!isLinked(companion) || !isCreatinine(companion)) {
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
        return applyCapture(db, companion, visit, submission, primary, key -> answer(primary, key), false, decode,
                resolvingInSameTransaction);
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
                                        JSONObject primary, Answers evidence, boolean local,
                                        PrEPCreatinineMutation.Decoder decode, boolean resolvingInSameTransaction)
            throws JSONException {
        db.beginTransactionNonExclusive();
        try {
            boolean mutation = applyVerifiedCapture(db, companion, visit, submission, primary, evidence, local, decode,
                    resolvingInSameTransaction);
            db.setTransactionSuccessful();
            return mutation;
        } finally {
            db.endTransaction();
        }
    }

    private static boolean applyVerifiedCapture(SQLiteDatabase db, Event companion, String visit, String submission,
                                                JSONObject primary, Answers evidence, boolean local,
                                                PrEPCreatinineMutation.Decoder decode, boolean resolvingInSameTransaction)
            throws JSONException {
        String client = companion.getBaseEntityId();
        String specimen = answer(companion, "visit_id");
        boolean loss = verifyCaptureRoute(companion, primary, visit, submission, client, specimen);
        long recorded = DateTime.parse(primary.getString("eventDate")).getMillis();
        LocalDate today = PrEPScreeningHivHistory.clinicDay(recorded);
        if (loss) {
            applyVerifiedLoss(db, companion, visit, submission, specimen, evidence, today, decode);
            return true;
        }
        if (!"yes".equals(evidence.read(PrEPCreatinineCapture.CAPTURE))
                || !"yes".equals(evidence.read("tested_crcl"))) {
            throw new IllegalStateException("Missing saved creatinine Screening evidence");
        }
        String collection = evidence.read(PrEPCreatinineCapture.COLLECTION_DAY);
        boolean documented = "yes".equals(evidence.read(PrEPCreatinineCapture.DOCUMENTED));
        String day = PrEPCreatinineCapture.documentedDay(collection, today);
        PrEPCreatinineSpecimens.ResultSource result = readVerifiedResult(evidence, visit, submission, recorded);
        String target = evidence.read(PrEPCreatinineCapture.TARGET);
        if (target != null || targetsPending(companion)) {
            recordPendingResult(db, companion, target, day, documented, result, evidence, today, decode);
            return true;
        }
        if (day != null && !documented) {
            throw new IllegalStateException("Missing documentary evidence for a creatinine collection day");
        }
        if (result != null && evidence.read(PrEPCreatinineCapture.RESULT_DATE) != null) {
            screeningResultDay(evidence, day, today);
        }
        PrEPCreatinineSpecimens.Selection registration = PrEPCreatinineSpecimens.original(client, visit, submission, specimen);
        registerVerifiedCollection(db, companion, registration, day, result, local, resolvingInSameTransaction);
        return false;
    }

    private static boolean verifyCaptureRoute(Event companion, JSONObject primary, String visit, String submission,
                                              String client, String specimen) throws JSONException {
        if (!derivedCompanion(submission).equals(companion.getFormSubmissionId())
                || !(visit + "-crcl").equals(specimen) || !matches(primary, client, submission)) {
            throw new IllegalStateException("The creatinine registration does not match its original submission");
        }
        boolean typed = PrEPCreatinineMutation.EVENT_TYPE.equals(companion.getEventType());
        boolean loss = "yes".equals(PrEPCreatinineMutation.detail(companion, PrEPCreatinineLoss.ROUTE));
        if (typed != (loss || targetsPending(companion)) || typed && (!isLinked(companion)
                || PrEPCreatinineMutation.detail(companion, PrEPCreatinineMutation.TARGET) == null)) {
            throw new IllegalStateException("The creatinine mutation requires its exact versioned route");
        }
        if (loss != PrEPCreatinineLoss.hasAction(primary)) {
            throw new IllegalStateException("The creatinine action does not match its saved primary");
        }
        return loss;
    }

    private static void applyVerifiedLoss(SQLiteDatabase db, Event companion, String visit, String submission,
                                          String specimen, Answers evidence, LocalDate today,
                                          PrEPCreatinineMutation.Decoder decode) throws JSONException {
        String lost = PrEPCreatinineLoss.choice(evidence.read(PrEPCreatinineLoss.LOST));
        String replacement = PrEPCreatinineLoss.choice(evidence.read(PrEPCreatinineLoss.REPLACE));
        if ("yes".equals(evidence.read("tested_crcl")) || targetsPending(companion)) {
            throw new IllegalStateException("The creatinine action conflicts with a returned result");
        }
        PrEPCreatinineSpecimens.State original = mutationSource(db, companion, lost == null ? replacement : lost, decode);
        PrEPCreatinineMutation.requireTarget(companion, lossEvidence(original, visit, submission, today, evidence));
        String replacementDate = evidence.read(PrEPCreatinineLoss.DAY);
        boolean explicit = PrEPCreatinineLoss.verifyDisposition(evidence.read(PrEPCreatinineCapture.DISPOSITION),
                evidence.read(PrEPCreatinineCapture.NEW_SAMPLE), lost, replacement, replacementDate, today);
        boolean lossOnly = PrEPCreatinineLoss.apply(db, companion.getBaseEntityId(), visit, submission, today, lost,
                replacement, replacementDate, explicit);
        if (!lossOnly) {
            projectReplacement(db, companion, specimen, PrEPCreatinineCapture.documentedDay(
                    evidence.read(PrEPCreatinineLoss.DAY), today));
        }
    }

    private static PrEPCreatinineSpecimens.ResultSource readVerifiedResult(Answers evidence, String visit,
            String submission, long recorded) throws JSONException {
        String availability = evidence.read("crcl_result_given");
        String clearance = evidence.read(PrEPCreatinineCapture.CLEARANCE);
        String outcome = evidence.read(PrEPCreatinineCapture.OUTCOME);
        if (!("yes".equals(availability) && clearance != null || "no".equals(availability) && clearance == null)
                || (outcome == null) != (clearance == null)) {
            throw new IllegalStateException("Inconsistent saved creatinine result");
        }
        return clearance == null ? null : new PrEPCreatinineSpecimens.ResultSource(visit, submission, recorded, outcome,
                result(evidence, clearance, outcome));
    }

    private static void recordPendingResult(SQLiteDatabase db, Event companion, String target, String day,
            boolean documented, PrEPCreatinineSpecimens.ResultSource result, Answers evidence, LocalDate today,
            PrEPCreatinineMutation.Decoder decode) throws JSONException {
        if (target == null || !targetsPending(companion)
                || !target.equals(companion.getDetails().get(PrEPCreatinineCapture.TARGET)) || result == null) {
            throw new IllegalStateException("The companion does not match the exact saved pending selection");
        }
        PrEPCreatinineSpecimens.State selected = mutationSource(db, companion, target, decode);
        screeningResultDay(evidence, day == null ? selected.collectionDay : day, today);
        PrEPCreatinineMutation.requireTarget(companion, resultEvidence(selected, day, documented, result.input));
        if (selected.status != PrEPCreatinineSpecimens.Status.PENDING
                || selected.selection.sourceVisitId.equals(result.visitId)
                || day != null && !documented && !day.equals(selected.collectionDay)) {
            throw new IllegalStateException("The original pending selection is unavailable");
        }
        PrEPCreatinineSpecimens.recordProcessedResult(db, selected.selection, day,
                result.input.method, result.input.clearanceMlMin, result, true);
    }

    private static void registerVerifiedCollection(SQLiteDatabase db, Event companion,
            PrEPCreatinineSpecimens.Selection registration, String day, PrEPCreatinineSpecimens.ResultSource result,
            boolean local, boolean resolvingInSameTransaction) {
        PrEPCreatinineSpecimens.State registered;
        if (resolvingInSameTransaction || !local && PrEPProcessingReceipt.hasProjection(db, companion,
                PREP_HEPATITIS_AND_CRCL_TEST_RESULTS)) {
            if (resolvingInSameTransaction && result != null) {
                throw new IllegalStateException("Explicit reconciliation requires the original waiting specimen");
            }
            registered = PrEPCreatinineSpecimens.registerFromProjection(db, registration, day, resolvingInSameTransaction);
        } else {
            registered = PrEPCreatinineSpecimens.register(db, registration.clientId, registration.sourceVisitId,
                    registration.sourceSubmissionId, registration.specimenId, day, local);
        }
        if (result != null) {
            PrEPCreatinineSpecimens.recordProcessedResult(db, registered.selection, day,
                    result.input.method, result.input.clearanceMlMin, result, false);
        }
    }

    private static PrEPCreatinineSpecimens.State mutationSource(SQLiteDatabase db, Event event, String revision,
            PrEPCreatinineMutation.Decoder decode) throws JSONException {
        String client = event.getBaseEntityId();
        JSONObject envelope = new JSONObject(PrEPCreatinineMutation.detail(event, PrEPCreatinineMutation.TARGET));
        PrEPCreatinineSpecimens.Selection exact = new PrEPCreatinineSpecimens.Selection(client,
                envelope.getString("visit"), envelope.getString("source"), envelope.getString("row"), revision);
        PrEPCreatinineMutation.requireProjection(db, exact);
        PrEPCreatinineSpecimens.State state = PrEPCreatinineSpecimens.revision(db, exact);
        if (state == null && decode != null) {
            PrEPCreatinineMutation.recoverLinkedRegistration(db, client, exact.sourceSubmissionId, decode);
            state = PrEPCreatinineSpecimens.revision(db, exact);
        }
        if (state == null) {
            throw new IllegalStateException("The exact original creatinine revision is unavailable");
        }
        return state;
    }

    private static JSONObject resultEvidence(PrEPCreatinineSpecimens.State source, String documentedDay,
            boolean documented, Result result) throws JSONException {
        String collection = documentedDay == null ? source.collectionDay : documentedDay;
        return PrEPCreatinineMutation.identity(source.selection, source.selection.next("result").revision)
                .put("collection", collection == null ? JSONObject.NULL : collection)
                .put("documented", documented).put("result", PrEPCreatinineResultPayload.encode(result));
    }

    private static String screeningResultDay(Answers evidence, String collectionDay, LocalDate today) throws JSONException {
        String disposition = evidence.read(PrEPCreatinineCapture.DISPOSITION);
        if (disposition == null && evidence.read(PrEPCreatinineCapture.RESULT_DATE) == null) {
            return null;
        }
        if (disposition != null && !"returned".equals(disposition)) {
            throw new IllegalArgumentException("The saved disposition does not record a returned creatinine result");
        }
        return PrEPCreatinineCapture.resultDay(evidence.read(PrEPCreatinineCapture.RESULT_DATE), collectionDay, today);
    }

    /** Read the provider-entered date from the source that committed this exact specimen revision. */
    static LocalDate recordedResultDay(SQLiteDatabase db, PrEPCreatinineSpecimens.State selected) {
        PrEPCreatinineSpecimens.State state = beforeProfileCorrections(db, selected);
        if (state == null || state.resultSource == null || state.previousRevision == null) {
            return null;
        }
        PrEPCreatinineSpecimens.ResultSource source = state.resultSource;
        try {
            JSONObject primary = storedEvent(db, source.submissionId, state.selection.clientId, PrEP_FOLLOWUP_VISIT);
            String day = screeningResultDay(key -> answer(primary, key), state.collectionDay,
                    PrEPScreeningHivHistory.clinicDay(source.recordedAt));
            if (day == null || DateTime.parse(primary.getString("eventDate")).getMillis() != source.recordedAt
                    || !source.visitId.equals(primary.getJSONObject("details").opt(LINK_VISIT))) {
                return null;
            }
            if (source.visitId.equals(state.selection.sourceVisitId)) {
                return originalResultDay(db, state, primary, day);
            }
            return returnedResultDay(db, state, primary, day);
        } catch (JSONException | RuntimeException unverified) {
            // Legacy results and incomplete source events have no verified result date to display.
            return null;
        }
    }

    private static LocalDate returnedResultDay(SQLiteDatabase db, PrEPCreatinineSpecimens.State state,
                                               JSONObject primary, String day) throws JSONException {
        PrEPCreatinineSpecimens.ResultSource source = state.resultSource;
        if (!state.previousRevision.equals(answer(primary, PrEPCreatinineCapture.TARGET))) {
            return null;
        }
        JSONObject companion = storedEvent(db, derivedCompanion(source.submissionId), state.selection.clientId,
                PrEPCreatinineMutation.EVENT_TYPE);
        JSONObject details = companion.getJSONObject("details");
        JSONObject proof = new JSONObject(details.getString(PrEPCreatinineMutation.TARGET));
        if (source.visitId.equals(details.opt(LINK_VISIT)) && source.submissionId.equals(details.opt(LINK_SUBMISSION))
                && state.selection.specimenId.equals(proof.opt("row")) && state.previousRevision.equals(proof.opt("expected"))
                && state.selection.revision.equals(proof.opt("committed"))) {
            return LocalDate.parse(day);
        }
        return null;
    }

    private static LocalDate originalResultDay(SQLiteDatabase db, PrEPCreatinineSpecimens.State state,
                                               JSONObject primary, String day) throws JSONException {
        PrEPCreatinineSpecimens.ResultSource source = state.resultSource;
        if (source.submissionId.equals(state.selection.sourceSubmissionId)
                && "yes".equals(answer(primary, PrEPCreatinineCapture.CAPTURE))
                && "yes".equals(answer(primary, "tested_crcl"))
                && "yes".equals(answer(primary, "crcl_result_given"))
                && answer(primary, PrEPCreatinineCapture.DISPOSITION) == null
                && answer(primary, PrEPCreatinineCapture.TARGET) == null
                && state.selection.revision.equals(PrEPCreatinineSpecimens.original(state.selection.clientId,
                        source.visitId, source.submissionId, state.selection.specimenId).next("result").revision)) {
            JSONObject companion = storedEvent(db, derivedCompanion(source.submissionId),
                    state.selection.clientId, TEST_RESULTS_EVENT);
            JSONObject link = companion.getJSONObject("details");
            if (source.visitId.equals(link.opt(LINK_VISIT))
                    && source.submissionId.equals(link.opt(LINK_SUBMISSION))
                    && state.selection.specimenId.equals(answer(companion, "visit_id"))
                    && "crcl".equals(answer(companion, "test_type"))) {
                return LocalDate.parse(day);
            }
        }
        return null;
    }

    private static PrEPCreatinineSpecimens.State beforeProfileCorrections(SQLiteDatabase db,
            PrEPCreatinineSpecimens.State selected) {
        // Profile corrections revise the same specimen result and keep its last recorded lab date.
        PrEPCreatinineSpecimens.State state = selected;
        while (state != null && state.resultSource != null && state.previousRevision != null
                && state.selection.revision.equals(state.resultSource.submissionId)) {
            PrEPCreatinineSpecimens.Selection prior = new PrEPCreatinineSpecimens.Selection(state.selection.clientId,
                    state.selection.sourceVisitId, state.selection.sourceSubmissionId, state.selection.specimenId,
                    state.previousRevision);
            if (!state.selection.revision.equals(prior.next("result").revision)) {
                return null;
            }
            state = PrEPCreatinineSpecimens.revision(db, prior);
        }
        return state;
    }

    private static JSONObject lossEvidence(PrEPCreatinineSpecimens.State source, String visit, String submission,
                                           LocalDate today, Answers answers) throws JSONException {
        boolean lost = PrEPCreatinineLoss.choice(answers.read(PrEPCreatinineLoss.LOST)) != null;
        boolean replacement = PrEPCreatinineLoss.choice(answers.read(PrEPCreatinineLoss.REPLACE)) != null;
        String committed = lost ? source.selection.next("loss").revision : source.selection.revision;
        JSONObject exact = PrEPCreatinineMutation.identity(source.selection, committed)
                .put("loss", lost).put("collection", source.collectionDay == null ? JSONObject.NULL : source.collectionDay);
        if (replacement) {
            String replacementRow = visit + "-crcl";
            exact.put("replacementRow", replacementRow).put("replacementDay",
                    PrEPCreatinineCapture.documentedDay(answers.read(PrEPCreatinineLoss.DAY), today))
                    .put("replacementRevision", PrEPCreatinineSpecimens.original(
                            source.selection.clientId, visit, submission, replacementRow).revision);
        }
        return exact;
    }

    private static Result result(Answers evidence, String clearance, String outcome) throws JSONException {
        String method = evidence.read("prep_crcl_method");
        boolean lab = "lab".equals(method);
        String unit = lab ? "ml_min" : evidence.read("prep_crcl_serum_unit");
        String raw = evidence.read(lab ? "prep_crcl_lab_ml_min"
                : "umol_l".equals(unit) ? "prep_crcl_serum_umol_l" : "prep_crcl_serum_mg_dl");
        return PrEPCreatinineResultPayload.verify(new Result(method, unit, raw,
                lab ? null : PrEPCreatinineCapture.serumWeight(
                        evidence.read(PrEPCreatinineCapture.RESULT_WEIGHT), evidence.read("client_weight")),
                lab ? null : evidence.read(PrEPCreatinineCapture.RESULT_AGE),
                lab ? null : evidence.read(PrEPCreatinineCapture.RESULT_SEX), clearance, outcome));
    }

    /** The replacement is a new row. Never upsert over an existing projection or modify the original. */
    private static void projectReplacement(SQLiteDatabase db, Event event, String row, String day) {
        String recorded = DateTimeFormat.forPattern("dd-MM-yyyy").print(LocalDate.parse(day));
        try (Cursor existing = db.rawQuery("SELECT entity_id, form_submission_id, test_type, test_date, test_results, is_closed"
                + " FROM " + PREP_HEPATITIS_AND_CRCL_TEST_RESULTS + " WHERE base_entity_id = ? LIMIT 2", new String[]{row})) {
            if (existing.moveToFirst()) {
                if (!event.getBaseEntityId().equals(existing.getString(0))
                        || !event.getFormSubmissionId().equals(existing.getString(1))
                        || !"crcl".equals(existing.getString(2)) || !recorded.equals(existing.getString(3))
                        || !existing.isNull(4) || existing.getInt(5) != 0 || existing.moveToNext()) {
                    throw new IllegalStateException("The replacement creatinine projection conflicts with an existing row");
                }
                return;
            }
        }
        ContentValues values = new ContentValues();
        values.put("id", row);
        values.put("base_entity_id", row);
        values.put("entity_id", event.getBaseEntityId());
        values.put("form_submission_id", event.getFormSubmissionId());
        values.put("test_type", "crcl");
        values.put("test_date", recorded);
        values.put("is_closed", 0);
        if (event.getVersion() > 0) {
            values.put("last_interacted_with", event.getVersion());
        }
        db.insertOrThrow(PREP_HEPATITIS_AND_CRCL_TEST_RESULTS, null, values);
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
