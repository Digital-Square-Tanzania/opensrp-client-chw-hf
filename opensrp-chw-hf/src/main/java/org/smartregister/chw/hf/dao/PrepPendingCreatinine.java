package org.smartregister.chw.hf.dao;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.kvp.util.Constants.TABLES.PREP_HEPATITIS_AND_CRCL_TEST_RESULTS;
import static org.smartregister.chw.kvp.util.PrEPVisitsUtil.TEST_RESULTS_EVENT;

import android.database.Cursor;
import android.database.SQLException;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.kvp.repository.VisitRepository;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import timber.log.Timber;

/** Verifies the original recorded wait behind an exact CRCL projection. */
public final class PrepPendingCreatinine {
    private static final String READ_SOURCE = "SELECT r.visit_id, r.primary_id, v.visit_json, p.json, e.json"
            + " FROM prep_processing_receipt r"
            + " JOIN " + VisitRepository.VISIT_TABLE + " v ON v.visit_id = r.visit_id"
            + " AND v.base_entity_id = r.client_id AND v.visit_type = r.encounter"
            + " AND v.form_submission_id = r.primary_id AND v.processed = 1"
            + " JOIN prep_visit_state s ON s.visit_id = v.visit_id AND s.submitted = 1"
            + " JOIN event p ON p.formSubmissionId = r.primary_id AND p.baseEntityId = r.client_id"
            + " AND p.eventType = r.encounter"
            + " JOIN event e ON e.formSubmissionId = r.item_id AND e.baseEntityId = r.client_id"
            + " AND e.eventType = r.event_type"
            + " JOIN " + PREP_HEPATITIS_AND_CRCL_TEST_RESULTS + " t ON t.entity_id = r.client_id"
            + " AND t.form_submission_id = r.item_id AND t.base_entity_id = ? AND t.test_date = ?"
            + " AND t.test_type = 'crcl' AND t.is_closed = 0 AND COALESCE(TRIM(t.test_results), '') = ''"
            + " WHERE r.client_id = ? AND r.item_id = ? AND r.encounter = ? AND r.event_type = ?"
            + " AND r.succeeded = 1 AND NOT EXISTS (SELECT 1 FROM prep_processing_receipt pending"
            + " WHERE pending.client_id = r.client_id AND pending.visit_id = r.visit_id"
            + " AND pending.primary_id = r.primary_id AND pending.encounter = r.encounter"
            + " AND pending.succeeded = 0) LIMIT 2";

    private PrepPendingCreatinine() {
    }

    /**
     * Returns source identity for one selected projection. The legacy projection date is a visit
     * timestamp. A recorded wait establishes neither a collected sample day nor permission to write.
     */
    public static RecordedWait read(SQLiteDatabase db, PrepTestResults.Row selected) {
        if (selected == null || !selected.isCreatinine() || selected.marpLink != null
                || StringUtils.isAnyBlank(selected.clientId, selected.rowId, selected.submissionId, selected.date)
                || StringUtils.isNotBlank(selected.result)) {
            return null;
        }
        try (Cursor tables = db.rawQuery("SELECT COUNT(*) FROM sqlite_master WHERE type = 'table'"
                + " AND name IN ('prep_processing_receipt', 'prep_visit_state')", null)) {
            if (!tables.moveToFirst() || tables.getInt(0) != 2) {
                return null;
            }
        }
        try (Cursor source = db.rawQuery(READ_SOURCE, new String[]{selected.rowId, selected.date,
                selected.clientId, selected.submissionId, PrEP_FOLLOWUP_VISIT, TEST_RESULTS_EVENT})) {
            return readSource(selected, source);
        } catch (SQLException e) {
            Timber.d("The selected creatinine source is unavailable (%s)", e.getClass().getSimpleName());
            return null;
        }
    }

    static RecordedWait readSource(PrepTestResults.Row selected, Cursor source) {
        if (!source.moveToFirst()) {
            return null;
        }
        RecordedWait wait = verify(selected, source.getString(0), source.getString(1),
                source.getString(2), source.getString(3), source.getString(4));
        return source.moveToNext() ? null : wait;
    }

    private static RecordedWait verify(PrepTestResults.Row selected, String visit, String submission,
                                       String visitJson, String primaryJson, String companionJson) {
        if (StringUtils.isAnyBlank(visit, submission, visitJson, primaryJson, companionJson)
                || !selected.rowId.equals(visit + "-crcl")
                || !selected.submissionId.equals(UUID.nameUUIDFromBytes(
                        ("prep:crcl:" + submission).getBytes(StandardCharsets.UTF_8)).toString())) {
            return null;
        }
        try {
            JSONObject local = new JSONObject(visitJson);
            JSONObject primary = new JSONObject(primaryJson);
            JSONObject companion = new JSONObject(companionJson);
            if (!isWaitingScreening(local, selected.clientId, submission)
                    || !isWaitingScreening(primary, selected.clientId, submission)
                    || !matchesEvent(companion, selected.clientId, selected.submissionId, TEST_RESULTS_EVENT)
                    || !PREP_HEPATITIS_AND_CRCL_TEST_RESULTS.equals(companion.optString("entityType"))
                    || !selected.rowId.equals(observation(companion, "visit_id"))
                    || !PrepTestResults.CRCL.equals(observation(companion, "test_type"))
                    || !selected.date.equals(observation(companion, "test_date"))
                    || observation(companion, "test_results") != null) {
                return null;
            }
            return new RecordedWait(selected, visit, submission);
        } catch (JSONException e) {
            return null;
        }
    }

    private static boolean isWaitingScreening(JSONObject event, String client, String submission) throws JSONException {
        return matchesEvent(event, client, submission, PrEP_FOLLOWUP_VISIT)
                && "yes".equals(observation(event, "tested_crcl"))
                && "no".equals(observation(event, "crcl_result_given"))
                && observation(event, "crcl_results") == null
                && observation(event, "prep_crcl_method") == null
                && observation(event, "prep_crcl_lab_ml_min") == null
                && observation(event, "prep_crcl_serum_unit") == null
                && observation(event, "prep_crcl_serum_umol_l") == null
                && observation(event, "prep_crcl_serum_mg_dl") == null;
    }

    private static boolean matchesEvent(JSONObject event, String client, String submission, String type) {
        return client.equals(event.opt("baseEntityId")) && submission.equals(event.opt("formSubmissionId"))
                && type.equals(event.opt("eventType"));
    }

    private static String observation(JSONObject event, String key) throws JSONException {
        JSONArray observations = event.getJSONArray("obs");
        String value = null;
        for (int index = 0; index < observations.length(); index++) {
            JSONObject obs = observations.getJSONObject(index);
            if (key.equals(obs.opt("fieldCode")) || key.equals(obs.opt("formSubmissionField"))) {
                JSONArray values = obs.optJSONArray("values");
                if (value != null || !key.equals(obs.opt("formSubmissionField"))
                        || (!key.startsWith("prep_crcl_") && !key.equals(obs.opt("fieldCode")))
                        || values == null || values.length() != 1 || !(values.opt(0) instanceof String)) {
                    throw new JSONException("Unresolved creatinine observation " + key);
                }
                value = values.getString(0);
            }
        }
        return value;
    }

    public static final class RecordedWait {
        public final PrepTestResults.Row specimen;
        public final String sourceVisitId;
        public final String sourceSubmissionId;

        private RecordedWait(PrepTestResults.Row specimen, String sourceVisitId, String sourceSubmissionId) {
            this.specimen = specimen;
            this.sourceVisitId = sourceVisitId;
            this.sourceSubmissionId = sourceSubmissionId;
        }
    }
}
