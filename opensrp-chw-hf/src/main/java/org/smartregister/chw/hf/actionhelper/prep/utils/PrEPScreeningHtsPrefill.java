package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningStiPrefill.addReviewNotice;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningStiPrefill.hasSavedScreening;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningStiPrefill.matchingBiomedicalSource;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningStiPrefill.unansweredRadio;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.kvp.util.Constants.PrEP_FOLLOWUP_FORMS.SCREENING;

import android.content.Context;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.core.utils.CoreJsonFormUtils;
import org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesActionHelper;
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
    private static final String MARP_SUGGESTION = "prep_hiv_marp_suggestion";
    private static final String SUGGESTED_RESULT = "prep_hiv_marp_suggested_result";
    private static final String DOCUMENTED_DATE = "prep_hiv_marp_documented_date";
    private static final String PROVENANCE = "prep_hiv_marp_source";
    private static final String NEW_TEST = "prep_hiv_new_test";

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
        boolean first = isFirstPregnancyScreening(global, saved);
        if (first) {
            JSONObject date = JsonFormUtils.getFieldJSONObject(fields, PrEPScreeningHivHistory.TEST_DATE);
            if (date == null || StringUtils.isNotBlank(date.optString("value"))) {
                return prepared;
            }
        }

        PrEPScreeningHtsSource.Evidence evidence = readEvidence(repository, clientId, serviceDay, first,
                allowOrdinarySuggestions);
        switch (evidence.outcome) {
            case PrEPScreeningHtsSource.INCOMPLETE:
            case PrEPScreeningHtsSource.CONFLICT:
                global.put("prep_screening_marp_hts_notice", evidence.outcome);
                return copy;
            case PrEPScreeningHtsSource.TESTED_NO:
                return suggest(prepared, copy, fields, context, NOT_TESTED, null);
            default:
                JSONObject launch = suggestResult(prepared, copy, fields, context, evidence.outcome);
                if (launch == copy && evidence.source != null && isResult(resultCode(evidence.outcome))) {
                    if (selected == null) {
                        return prepared;
                    }
                    String date = PrEPScreeningHtsSource.documentedDate(evidence.source, serviceDay);
                    JsonFormUtils.getFieldJSONObject(fields, PrEPScreeningHivHistory.TEST_DATE).put("value", date);
                    if (date.isEmpty()) {
                        JsonFormUtils.getFieldJSONObject(fields, PrEPScreeningHivHistory.ACTUAL_TEST_DATE)
                                .put("max_date", PrEPScreeningHivHistory.clinicDay().toString("dd-MM-yyyy"));
                    }
                    global.put(MARP_SUGGESTION, true).put(SUGGESTED_RESULT, resultCode(evidence.outcome)).put(DOCUMENTED_DATE, date);
                    launch.put(PROVENANCE, new JSONObject()
                            .put("client", clientId).put("visit", selected.getVisitId())
                            .put("submission", selected.getFormSubmissionId())
                            .put("sourceVisit", evidence.source.getVisitId())
                            .put("sourceSubmission", evidence.source.getFormSubmissionId()));
                }
                return launch;
        }
    }

    public static boolean hasMarpSuggestion(JSONObject prepared) {
        JSONObject global = prepared.optJSONObject("global");
        return global != null && global.optBoolean(MARP_SUGGESTION);
    }

    public static void removeNewTestDeclaration(Event screening) {
        screening.getObs().removeIf(obs -> obs != null && NEW_TEST.equals(obs.getFormSubmissionField()));
    }

    public static void verifyMarpSuggestionSave(JSONObject prepared, JSONObject returned, Visit selected, Event saved,
                                         Event returnedEvent, VisitRepository repository, Calendar serviceDay,
                                         LocalDate clinicDay) throws JSONException {
        JSONObject global = prepared.getJSONObject("global");
        JSONObject provenance = prepared.getJSONObject(PROVENANCE);
        if (serviceDay == null || selected == null || !PrEP_FOLLOWUP_VISIT.equals(selected.getVisitType())
                || !selected.getBaseEntityId().equals(provenance.optString("client"))
                || !selected.getVisitId().equals(provenance.optString("visit"))
                || !selected.getFormSubmissionId().equals(provenance.optString("submission"))
                || PrEPScreeningHivHistory.clinicDay(serviceDay.getTimeInMillis()).isAfter(clinicDay)) {
            throw new JSONException("The selected PrEP Screening changed");
        }
        String date = PrEPScreeningHtsSource.answer(returnedEvent, PrEPScreeningHivHistory.TEST_DATE);
        String result = PrEPScreeningHtsSource.answer(returnedEvent, PrEPScreeningHivHistory.RESULT);
        String testing = PrEPScreeningHtsSource.answer(returnedEvent, PrEPScreeningHivHistory.TESTING);
        if (date == null || result == null || testing == null) {
            throw new JSONException("Ambiguous returned PrEP HIV answers");
        }
        boolean unsetDate = date.isEmpty() || "0".equals(date);
        // Only the established test-date field persists. The picker is provider input for this Save.
        returnedEvent.getObs().removeIf(obs -> obs != null
                && (PrEPScreeningHivHistory.ACTUAL_TEST_DATE.equals(obs.getFormSubmissionField())
                || (unsetDate && PrEPScreeningHivHistory.TEST_DATE.equals(obs.getFormSubmissionField()))));
        if (unsetDate) {
            // The wizard serializes an empty hidden calculation as zero.
            date = "";
        }
        if (!TESTED_RECEIVED_RESULTS.equals(testing) || !isResult(result)) {
            if (StringUtils.isNotBlank(date)) {
                throw new JSONException("Unexpected PrEP HIV test date");
            }
            return;
        }
        if ("yes".equals(CoreJsonFormUtils.getValue(returned, NEW_TEST))) {
            if (!clinicDay.toString("dd-MM-yyyy").equals(date)) {
                throw new JSONException("The declared new HIV test must use the current clinic day");
            }
            return;
        }
        boolean first = isFirstPregnancyScreening(global, saved);
        PrEPScreeningHtsSource.Evidence evidence = readEvidence(repository, selected.getBaseEntityId(), serviceDay,
                first, true);
        if (evidence.source == null || !evidence.source.getVisitId().equals(provenance.optString("sourceVisit"))
                || !evidence.source.getFormSubmissionId().equals(provenance.optString("sourceSubmission"))
                || !result.equals(global.optString(SUGGESTED_RESULT)) || !result.equals(resultCode(evidence.outcome))) {
            throw new JSONException("The PrEP HIV suggestion or MARP source changed");
        }
        String verifiedDate = PrEPScreeningHtsSource.documentedDate(evidence.source, serviceDay);
        if (!verifiedDate.equals(global.optString(DOCUMENTED_DATE))) {
            throw new JSONException("The MARP HIV test date evidence changed");
        }
        if (verifiedDate.isEmpty()) {
            String actualDate = CoreJsonFormUtils.getValue(returned, PrEPScreeningHivHistory.ACTUAL_TEST_DATE);
            LocalDate actualDay = PrEPScreeningHivHistory.parseFormDate(actualDate);
            if (actualDay == null || actualDay.isAfter(clinicDay) || !actualDate.equals(date)) {
                throw new JSONException("Invalid actual HIV test date for the MARP result");
            }
        } else if (!verifiedDate.equals(date)) {
            throw new JSONException("The returned HIV test date does not match the MARP source");
        }
    }

    private static PrEPScreeningHtsSource.Evidence readEvidence(VisitRepository repository, String clientId,
                                                               Calendar serviceDay, boolean first,
                                                               boolean allowOrdinarySuggestions) {
        if (first) {
            return PrEPScreeningHtsSource.read(repository, clientId, serviceDay);
        }
        if (allowOrdinarySuggestions) {
            for (String code : new String[]{REFUSED_RESULTS, NEGATIVE, INCONCLUSIVE, POSITIVE}) {
                Visit source = matchingBiomedicalSource(repository, clientId, serviceDay, "tested_hiv", "yes",
                        "hiv_status", code);
                if (source != null) {
                    return new PrEPScreeningHtsSource.Evidence(code, source);
                }
            }
        }
        return new PrEPScreeningHtsSource.Evidence("", null);
    }

    private static boolean isFirstPregnancyScreening(JSONObject global, Event saved) {
        return "first_screening".equals(global.optString("prep_screening_history_disposition"))
                && isSavedPregnancyOrBreastfeeding(saved);
    }

    private static boolean isResult(String code) {
        return NEGATIVE.equals(code) || POSITIVE.equals(code) || INDETERMINATE.equals(code);
    }

    private static String resultCode(String code) {
        return INCONCLUSIVE.equals(code) ? INDETERMINATE : code;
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
                resultCode(code));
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
