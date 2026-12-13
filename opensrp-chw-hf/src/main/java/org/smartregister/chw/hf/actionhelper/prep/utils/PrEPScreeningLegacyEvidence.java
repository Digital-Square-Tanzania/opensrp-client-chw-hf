package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import android.database.Cursor;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitRepository;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

import timber.log.Timber;

/** Checks the current selected visit before a new treatment answer can replace legacy evidence. */
final class PrEPScreeningLegacyEvidence {
    private static final String LEGACY = "legacy";
    private static final String UNVERIFIED = "unverified";
    private static final Gson GSON = new Gson();

    private PrEPScreeningLegacyEvidence() {
    }

    static String currentHold(VisitRepository visits, String clientId, String visitId, String submissionId,
                              List<VisitDetail> rows, String field, List<String> codes) {
        if (visitId == null && submissionId == null) {
            return rows == null || rows.isEmpty() ? null : UNVERIFIED;
        }
        try {
            if (visits == null || visitId == null || submissionId == null) {
                return UNVERIFIED;
            }
            Visit selected = visits.getPrEPVisit(clientId, visitId, submissionId);
            if (selected == null) {
                return UNVERIFIED;
            }
            try (Cursor cursor = visits.getReadableDatabase().rawQuery(
                    "SELECT 1 FROM " + VisitRepository.VISIT_TABLE + " WHERE form_submission_id = ? LIMIT 2",
                    new String[]{submissionId})) {
                if (cursor.getCount() != 1) {
                    return UNVERIFIED;
                }
            }
            List<VisitDetail> saved = rows == null ? Collections.emptyList() : rows;
            String hold = inEvent(selected.getJson(), clientId, visitId, submissionId, saved, field, codes);
            String pending = selected.getPreProcessedJson();
            if (pending != null && !pending.isEmpty()
                    && !Objects.equals(hold, inEvent(pending, clientId, visitId, submissionId, saved, field, codes))) {
                return UNVERIFIED;
            }
            return hold;
        } catch (JSONException | RuntimeException e) {
            Timber.d("Could not verify current PrEP legacy Screening evidence (%s)", e.getClass().getSimpleName());
            return UNVERIFIED;
        }
    }

    static String inEvent(String json, String clientId, String visitId, String submissionId,
                          List<VisitDetail> rows, String field, List<String> codes) throws JSONException {
        JSONObject event = new JSONObject(json);
        if (!clientId.equals(event.opt("baseEntityId")) || !submissionId.equals(event.opt("formSubmissionId"))
                || !PrEP_FOLLOWUP_VISIT.equals(event.opt("eventType"))) {
            return UNVERIFIED;
        }
        JSONArray observations = event.getJSONArray("obs");
        JSONObject legacy = null;
        for (int i = 0; i < observations.length(); i++) {
            JSONObject obs = observations.getJSONObject(i);
            if (field.equals(obs.opt("formSubmissionField")) || field.equals(obs.opt("fieldCode"))) {
                if (legacy != null) {
                    return UNVERIFIED;
                }
                legacy = obs;
            }
        }
        if (legacy == null) {
            return rows.isEmpty() ? null : UNVERIFIED;
        }
        JSONArray values = legacy.optJSONArray("values");
        if (rows.size() != 1 || !field.equals(legacy.opt("formSubmissionField"))
                || !field.equals(legacy.opt("fieldCode")) || !"concept".equals(legacy.opt("fieldType"))
                || values == null || values.length() != 1 || !codes.contains(values.opt(0))) {
            return UNVERIFIED;
        }
        VisitDetail detail = rows.get(0);
        return detail != null && visitId.equals(detail.getVisitId()) && field.equals(detail.getVisitKey())
                && (detail.getBaseEntityId() == null || clientId.equals(detail.getBaseEntityId()))
                && values.opt(0).equals(detail.getDetails())
                && GSON.fromJson(legacy.toString(), JsonObject.class).equals(
                        GSON.fromJson(detail.getJsonDetails(), JsonObject.class))
                ? LEGACY : UNVERIFIED;
    }
}
