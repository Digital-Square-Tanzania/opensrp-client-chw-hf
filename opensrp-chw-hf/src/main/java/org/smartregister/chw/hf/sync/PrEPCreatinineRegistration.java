package org.smartregister.chw.hf.sync;

import android.database.Cursor;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.DateTime;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningHivHistory;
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

final class PrEPCreatinineRegistration {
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
            if (!"yes".equals(answer(source, PrEPCreatinineCapture.CAPTURE))) {
                return companion;
            }
            if (!matches(source, visit.getBaseEntityId(), visit.getFormSubmissionId())) {
                throw new IllegalStateException("The saved creatinine Screening was replaced");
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
            String capture = answer(primary, PrEPCreatinineCapture.CAPTURE);
            if (capture == null && answer(visitEvent, PrEPCreatinineCapture.CAPTURE) == null
                    && !targetsPending(companion)) {
                // Older companions keep their raw values. Their visit timestamp does not establish collection.
                return false;
            }
            String specimen = answer(companion, "visit_id");
            String expectedItem = UUID.nameUUIDFromBytes(("prep:crcl:" + submission)
                    .getBytes(StandardCharsets.UTF_8)).toString();
            if (!"yes".equals(capture) || !expectedItem.equals(item) || !(visit + "-crcl").equals(specimen)
                    || !matches(visitEvent, client, submission) || !matches(primary, client, submission)) {
                throw new IllegalStateException("The creatinine registration does not match its original submission");
            }
            sameAnswer(db, visit, visitEvent, primary, PrEPCreatinineCapture.CAPTURE);
            if (!"yes".equals(sameAnswer(db, visit, visitEvent, primary, "tested_crcl"))) {
                throw new IllegalStateException("Missing saved creatinine Screening answer");
            }
            String collection = sameAnswer(db, visit, visitEvent, primary, PrEPCreatinineCapture.COLLECTION_DAY);
            boolean documented = "yes".equals(sameAnswer(db, visit, visitEvent, primary,
                    PrEPCreatinineCapture.DOCUMENTED));
            long recorded = DateTime.parse(primary.getString("eventDate")).getMillis();
            String day = PrEPCreatinineCapture.documentedDay(collection, PrEPScreeningHivHistory.clinicDay(recorded));
            String availability = sameAnswer(db, visit, visitEvent, primary, "crcl_result_given");
            String clearance = sameAnswer(db, visit, visitEvent, primary, PrEPCreatinineCapture.CLEARANCE);
            if (!("yes".equals(availability) && clearance != null || "no".equals(availability) && clearance == null)) {
                throw new IllegalStateException("Inconsistent saved creatinine result availability");
            }
            String outcome = sameAnswer(db, visit, visitEvent, primary, PrEPCreatinineCapture.OUTCOME);
            if ((outcome == null) != (clearance == null)) {
                throw new IllegalStateException("The saved creatinine result lacks its exact outcome");
            }
            String target = sameAnswer(db, visit, visitEvent, primary, PrEPCreatinineCapture.TARGET);
            if (target != null || targetsPending(companion)) {
                if (target == null || !targetsPending(companion)
                        || !target.equals(companion.getDetails().get(PrEPCreatinineCapture.TARGET)) || clearance == null) {
                    throw new IllegalStateException("The companion does not match the exact saved pending selection");
                }
                PrEPCreatinineSpecimens.State selected = PrEPCreatinineSpecimens.revision(db, client, target);
                if (selected == null || selected.status != PrEPCreatinineSpecimens.Status.PENDING
                        || selected.selection.sourceVisitId.equals(visit)
                        || day != null && !documented && !day.equals(selected.collectionDay)) {
                    throw new IllegalStateException("The original pending selection is unavailable");
                }
                String method = sameAnswer(db, visit, visitEvent, primary, "prep_crcl_method");
                PrEPCreatinineSpecimens.recordProcessedResult(db, selected.selection, day, method, clearance,
                        new PrEPCreatinineSpecimens.ResultSource(visit, submission, recorded, outcome), true);
                return true;
            }
            if (day != null && !documented) {
                throw new IllegalStateException("Missing documentary evidence for a creatinine collection day");
            }
            PrEPCreatinineSpecimens.State registered =
                    PrEPCreatinineSpecimens.register(db, client, visit, submission, specimen, day);
            if (clearance != null) {
                String method = sameAnswer(db, visit, visitEvent, primary, "prep_crcl_method");
                PrEPCreatinineSpecimens.recordProcessedResult(db, registered.selection, day, method, clearance,
                        new PrEPCreatinineSpecimens.ResultSource(visit, submission, recorded, outcome), false);
            }
            return false;
        }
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

    private static String answer(JSONObject event, String key) throws JSONException {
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

    private static String answer(Event event, String key) {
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
