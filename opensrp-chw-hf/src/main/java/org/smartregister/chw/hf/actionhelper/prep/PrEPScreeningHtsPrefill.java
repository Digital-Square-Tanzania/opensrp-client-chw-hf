package org.smartregister.chw.hf.actionhelper.prep;

import static org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningStiPrefill.addReviewNotice;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningStiPrefill.hasSavedScreening;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningStiPrefill.hasSubmittedBiomedicalAnswers;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningStiPrefill.unansweredRadio;
import static org.smartregister.chw.kvp.util.Constants.PrEP_FOLLOWUP_FORMS.SCREENING;

import android.content.Context;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.utils.MarpPregnancyStatus;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.util.JsonFormUtils;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PrEPScreeningHtsPrefill {
    private static final String TESTED_RECEIVED_RESULTS = "tested_received_results";
    private static final String REFUSED_RESULTS = "refused_results";
    private static final String NOT_TESTED = "not_tested";
    private static final String NEGATIVE = "negative";
    private static final String POSITIVE = "positive";
    private static final String INCONCLUSIVE = "inconclusive";
    private static final String INDETERMINATE = "indeterminate";

    private PrEPScreeningHtsPrefill() {
    }

    public static Map<String, List<VisitDetail>> withoutUnsetTestDate(Map<String, List<VisitDetail>> details) {
        List<VisitDetail> dates = details == null ? null : details.get(PrEPScreeningHivHistory.TEST_DATE);
        if (dates == null) {
            return details;
        }
        List<VisitDetail> actualDates = new ArrayList<>(dates);
        if (!actualDates.removeIf(PrEPScreeningHtsPrefill::isUnsetTestDate)) {
            return details;
        }
        Map<String, List<VisitDetail>> prepared = new HashMap<>(details);
        if (actualDates.isEmpty()) {
            prepared.remove(PrEPScreeningHivHistory.TEST_DATE);
        } else {
            prepared.put(PrEPScreeningHivHistory.TEST_DATE, actualDates);
        }
        return prepared;
    }

    private static boolean isUnsetTestDate(VisitDetail detail) {
        if ("0".equals(detail.getDetails())) {
            return true;
        }
        String rawObservation = detail.getJsonDetails();
        if (StringUtils.isBlank(rawObservation)) {
            return false;
        }
        // KVP normalizes the hidden Native Form zero to an epoch date. Use the original answer to skip it.
        try {
            JSONArray values = new JSONObject(rawObservation).optJSONArray("values");
            return values != null && values.length() == 1 && "0".equals(values.optString(0));
        } catch (JSONException malformed) {
            return false;
        }
    }

    public static JSONObject withSuggestion(JSONObject prepared, Visit selected, Event saved, String clientId,
                                            Calendar serviceDay, VisitRepository repository, Context context,
                                            boolean allowOrdinarySuggestions)
            throws JSONException {
        if (!"PrEP Screening".equals(prepared.optString("encounter_type"))
                || !PrEPOtherServicesActionHelper.hasPreparedStiFields(prepared, SCREENING)
                || (selected != null && hasSavedScreening(prepared, selected, saved))) {
            return prepared;
        }

        JSONObject copy = new JSONObject(prepared.toString());
        JSONArray fields = copy.getJSONObject("step1").getJSONArray("fields");
        JSONObject hivResult = JsonFormUtils.getFieldJSONObject(fields, PrEPScreeningHivHistory.RESULT);
        if (unansweredRadio(fields, PrEPScreeningHivHistory.TESTING, TESTED_RECEIVED_RESULTS) == null
                || hivResult == null || StringUtils.isNotBlank(hivResult.optString("value"))) {
            return prepared;
        }

        JSONObject global = copy.getJSONObject("global");
        if ("first_screening".equals(global.optString("prep_screening_history_disposition"))
                && isSavedPregnancyOrBreastfeeding(saved)) {
            JSONObject date = JsonFormUtils.getFieldJSONObject(fields, PrEPScreeningHivHistory.TEST_DATE);
            if (date == null || StringUtils.isNotBlank(date.optString("value"))) {
                return prepared;
            }
            String evidence = PrEPScreeningHtsSource.read(repository, clientId, serviceDay);
            switch (evidence) {
                case PrEPScreeningHtsSource.INCOMPLETE:
                case PrEPScreeningHtsSource.CONFLICT:
                    global.put("prep_screening_marp_hts_notice", evidence);
                    return copy;
                case PrEPScreeningHtsSource.TESTED_NO:
                    return suggest(prepared, copy, fields, context, NOT_TESTED, null);
                default:
                    return suggestResult(prepared, copy, fields, context, evidence);
            }
        }

        if (!allowOrdinarySuggestions) {
            return prepared;
        }
        for (String code : new String[]{REFUSED_RESULTS, NEGATIVE, INCONCLUSIVE, POSITIVE}) {
            if (hasSubmittedBiomedicalAnswers(repository, clientId, serviceDay, "tested_hiv", "yes",
                    "hiv_status", code)) {
                return suggestResult(prepared, copy, fields, context, code);
            }
        }
        return prepared;
    }

    private static boolean isSavedPregnancyOrBreastfeeding(Event saved) {
        String status = PrEPScreeningHtsSource.answer(saved, MarpPregnancyStatus.FIELD);
        return MarpPregnancyStatus.PREGNANT.equals(status) || MarpPregnancyStatus.BREASTFEEDING.equals(status);
    }

    private static JSONObject suggestResult(JSONObject prepared, JSONObject copy, JSONArray fields, Context context,
                                            String code) throws JSONException {
        if (REFUSED_RESULTS.equals(code)) {
            return suggest(prepared, copy, fields, context, REFUSED_RESULTS, null);
        }
        if (!NEGATIVE.equals(code) && !INCONCLUSIVE.equals(code) && !POSITIVE.equals(code)) {
            return prepared;
        }
        return suggest(prepared, copy, fields, context, TESTED_RECEIVED_RESULTS,
                INCONCLUSIVE.equals(code) ? INDETERMINATE : code);
    }

    private static JSONObject suggest(JSONObject prepared, JSONObject copy, JSONArray fields, Context context,
                                      String testingCode, String resultCode) throws JSONException {
        JSONObject testing = unansweredRadio(fields, PrEPScreeningHivHistory.TESTING, testingCode);
        JSONObject result = resultCode == null ? null : unansweredRadio(fields, PrEPScreeningHivHistory.RESULT, resultCode);
        if (testing == null || (resultCode != null && result == null) || !addReviewNotice(copy, context)) {
            return prepared;
        }
        testing.put("value", testingCode);
        if (result != null) {
            result.put("value", resultCode);
        }
        return copy;
    }
}
