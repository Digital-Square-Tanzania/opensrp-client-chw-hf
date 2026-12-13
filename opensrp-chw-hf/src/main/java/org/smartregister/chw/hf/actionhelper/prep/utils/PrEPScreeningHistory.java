package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import android.database.Cursor;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.PrEPDiabetesScreening;

import java.util.Arrays;
import java.util.List;

import timber.log.Timber;

/** Reads exact earlier submitted Screening evidence independently of HIV tests. */
public final class PrEPScreeningHistory {
    private static final String MARKER = "diabetes";
    private static final List<String> SAVED_CHOICES = Arrays.asList("treated", "not_treated", "not_diabetic");
    private static final String VISITS = VisitRepository.VISIT_TABLE;
    private static final String DETAILS = VisitDetailsRepository.VISIT_DETAILS_TABLE;

    private PrEPScreeningHistory() {
    }

    /** A null result means the available records do not establish prior Screening. */
    public static String priorSubmission(VisitRepository repository, String client, String selectedVisit,
                                         String selectedSubmission, long asOf) {
        try {
            return readPriorSubmission(repository, client, selectedVisit, selectedSubmission, asOf);
        } catch (RuntimeException e) {
            Timber.d("PrEP Screening history unavailable (%s)", e.getClass().getSimpleName());
            return null;
        }
    }

    private static String readPriorSubmission(VisitRepository repository, String client, String selectedVisit,
                                              String selectedSubmission, long asOf) {
        if (StringUtils.isBlank(client) || asOf <= 0 || (selectedVisit == null) != (selectedSubmission == null)
                || (selectedVisit != null && StringUtils.isAnyBlank(selectedVisit, selectedSubmission))) {
            return null;
        }
        SQLiteDatabase db = repository.getReadableDatabase();
        try (Cursor tables = db.rawQuery(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'prep_visit_state'", null)) {
            if (!tables.moveToFirst()) {
                return null;
            }
        }

        String[] args = {client, PrEP_FOLLOWUP_VISIT, selectedVisit == null ? "" : selectedVisit,
                selectedSubmission == null ? "" : selectedSubmission, Long.toString(asOf)};
        String sql = "WITH input(client, encounter, selected_visit, selected_submission, as_of) AS "
                + "(VALUES (?, ?, ?, ?, CAST(? AS INTEGER))), "
                + "identified AS (SELECT v.* FROM input JOIN " + VISITS + " v "
                + "ON v.base_entity_id = client AND v.visit_type = encounter "
                + "WHERE v.visit_id <> '' AND v.form_submission_id <> '' "
                + "AND (SELECT COUNT(*) FROM " + VISITS + " d WHERE d.visit_id = v.visit_id) = 1 "
                + "AND (SELECT COUNT(*) FROM " + VISITS + " d WHERE d.form_submission_id = v.form_submission_id) = 1), "
                + "cutoff AS (SELECT input.*, c.visit_json AS selected_json, "
                + "CASE WHEN selected_visit = '' THEN as_of ELSE c.created_at END AS before "
                + "FROM input LEFT JOIN identified c ON c.base_entity_id = client AND c.visit_type = encounter "
                + "AND c.visit_id = selected_visit AND c.form_submission_id = selected_submission) "
                + "SELECT v.visit_id, v.form_submission_id, v.visit_json, v.pre_processed, v.processed, "
                + "cutoff.selected_json, d.json_details, d.details, before, "
                // Keep the original legacy evidence requirements without making its detail mandatory for Part 9.
                + "(typeof(d.created_at) = 'integer' AND d.created_at > 0 AND d.created_at <= s.saved_at "
                + "AND typeof(d.updated_at) = 'integer' AND d.updated_at >= d.created_at "
                + "AND NOT EXISTS (SELECT 1 FROM " + DETAILS + " changed WHERE changed.visit_id = v.visit_id "
                + "AND changed.updated_at > s.saved_at) "
                + "AND (SELECT COUNT(*) FROM " + DETAILS + " e WHERE e.visit_id = v.visit_id AND e.visit_key = 'diabetes') = 1) "
                + "FROM cutoff JOIN identified v ON v.base_entity_id = client AND v.visit_type = encounter "
                + "JOIN prep_visit_state s ON s.visit_id = v.visit_id "
                + "LEFT JOIN " + DETAILS + " d ON d.visit_id = v.visit_id AND d.visit_key = 'diabetes' "
                + "WHERE v.visit_id <> selected_visit AND typeof(before) = 'integer' AND before > 0 AND before <= as_of "
                + "AND s.submitted = 1 AND typeof(s.saved_at) = 'integer' AND s.saved_at > 0 AND s.saved_at < before "
                + "AND typeof(v.updated_at) = 'integer' AND v.updated_at >= s.saved_at AND v.updated_at < before "
                + "ORDER BY s.saved_at DESC, v.visit_id";
        try (Cursor rows = db.rawQuery(sql, args)) {
            while (rows.moveToNext()) {
                String submission = rows.getString(1);
                if (StringUtils.isAnyBlank(rows.getString(0), submission)) {
                    continue;
                }
                try {
                    if (selectedVisit != null && exactEvent(rows.getString(5), client, selectedSubmission) == null) {
                        return null;
                    }
                    String processed = rows.getString(4);
                    if (!"0".equals(processed) && !"1".equals(processed)) {
                        continue;
                    }
                    Visit candidate = new Visit();
                    candidate.setVisitId(rows.getString(0));
                    candidate.setBaseEntityId(client);
                    candidate.setVisitType(PrEP_FOLLOWUP_VISIT);
                    candidate.setFormSubmissionId(submission);
                    candidate.setJson(rows.getString(2));
                    candidate.setPreProcessedJson(rows.getString(3));
                    candidate.setProcessed("1".equals(processed));
                    if (PrEPDiabetesScreening.hasDedicatedEvidence(candidate)) {
                        if (PrEPDiabetesScreening.readPrior(repository, candidate, rows.getLong(8)) != null) {
                            return submission;
                        }
                        continue;
                    }
                    JSONObject event = exactEvent(rows.getString(2), client, submission);
                    String marker = rows.getInt(9) == 1 ? markerIn(event) : null;
                    if (marker != null && marker.equals(rows.getString(7))
                            && marker.equals(detailMarker(rows.getString(6)))
                            && samePendingProof(rows.getString(4), rows.getString(3), client, submission, marker)) {
                        return submission;
                    }
                } catch (JSONException e) {
                    // A malformed snapshot cannot establish prior Screening.
                }
            }
        }
        return null;
    }

    private static boolean samePendingProof(String processed, String pending, String client, String submission,
                                            String marker) throws JSONException {
        if ("1".equals(processed)) {
            return "".equals(pending); // Process Visit consumes the pending payload.
        }
        return "0".equals(processed) && marker.equals(markerIn(exactEvent(pending, client, submission)));
    }

    private static JSONObject exactEvent(String json, String client, String submission) throws JSONException {
        if (StringUtils.isBlank(json)) {
            return null;
        }
        JSONObject event = new JSONObject(json);
        return client.equals(event.opt("baseEntityId")) && submission.equals(event.opt("formSubmissionId"))
                && PrEP_FOLLOWUP_VISIT.equals(event.opt("eventType")) ? event : null;
    }

    private static String markerIn(JSONObject event) throws JSONException {
        JSONArray obs = event == null ? null : event.optJSONArray("obs");
        String answer = null;
        if (obs != null) {
            for (int i = 0; i < obs.length(); i++) {
                JSONObject item = obs.optJSONObject(i);
                if (item != null && MARKER.equals(item.opt("formSubmissionField"))) {
                    if (answer != null || (answer = markerValue(item)) == null) {
                        return null;
                    }
                }
            }
        }
        return answer;
    }

    private static String detailMarker(String json) throws JSONException {
        return StringUtils.isBlank(json) ? null : markerValue(new JSONObject(json));
    }

    private static String markerValue(JSONObject obs) throws JSONException {
        JSONArray values = obs.optJSONArray("values");
        if (!MARKER.equals(obs.opt("formSubmissionField")) || !MARKER.equals(obs.opt("fieldCode"))
                || !"concept".equals(obs.opt("fieldType")) || values == null || values.length() != 1) {
            return null;
        }
        Object value = values.get(0);
        return value instanceof String && SAVED_CHOICES.contains(value) ? (String) value : null;
    }
}
