package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.PrEP_FOLLOWUP_FORMS.SCREENING;

import android.content.Context;

import com.google.gson.Gson;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesActionHelper;
import org.smartregister.chw.hf.utils.MarpVisitStatus;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.JsonFormUtils;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public final class PrEPScreeningStiPrefill {
    private static final Gson GSON = new Gson();
    private static final String VISIT_DATE = "kvp_visit_date";
    private static final String SOURCE_SCREENING = "sti_screening";
    private static final String SOURCE_TREATMENT = "treatment_provided";
    private static final String SOURCE_NOT_SCREENED = "screening_not_conducted";
    private static final String DESTINATION_SCREENING = "sti_rti_screening";
    private static final String DESTINATION_TREATMENT = "sti_rti_treatment";
    private static final String DESTINATION_NOT_SCREENED = "not_screened";
    private static final String NEGATIVE = "negative";
    private static final String POSITIVE = "positive";
    private static final String TREATED = "treated";
    private static final String NOTICE = "marp_prefill_prompt";

    private PrEPScreeningStiPrefill() {
    }

    public static JSONObject withSuggestion(JSONObject prepared, Visit selected, Event saved, String clientId,
                                            Calendar serviceDay, VisitRepository repository, Context context)
            throws JSONException {
        if (!"PrEP Screening".equals(prepared.optString("encounter_type"))
                || !PrEPOtherServicesActionHelper.hasPreparedStiFields(prepared, SCREENING)
                || (selected != null && hasSavedScreening(prepared, selected, saved))) {
            return prepared;
        }

        JSONObject copy = new JSONObject(prepared.toString());
        JSONArray fields = copy.getJSONObject("step1").getJSONArray("fields");
        JSONObject negative = unansweredRadio(fields, DESTINATION_SCREENING, NEGATIVE);
        JSONObject positive = unansweredRadio(fields, DESTINATION_SCREENING, POSITIVE);
        JSONObject notScreened = unansweredRadio(fields, DESTINATION_SCREENING, DESTINATION_NOT_SCREENED);
        JSONObject treatment = unansweredRadio(fields, DESTINATION_TREATMENT, TREATED);
        if (treatment == null || (negative == null && positive == null && notScreened == null)) {
            return prepared;
        }

        Visit source = findSubmittedBiomedicalVisit(repository, clientId, serviceDay);
        // The Biomedical writer has no treatment answer when Negative is selected.
        if (negative != null && hasBiomedicalAnswers(source, serviceDay, SOURCE_SCREENING, NEGATIVE, null, null)
                && addReviewNotice(copy, context)) {
            negative.put("value", NEGATIVE);
            return copy;
        }
        if (positive != null && hasBiomedicalAnswers(source, serviceDay,
                SOURCE_SCREENING, POSITIVE, SOURCE_TREATMENT, TREATED) && addReviewNotice(copy, context)) {
            positive.put("value", POSITIVE);
            treatment.put("value", TREATED);
            return copy;
        }
        if (notScreened != null && hasBiomedicalAnswers(source, serviceDay,
                SOURCE_SCREENING, SOURCE_NOT_SCREENED, null, null) && addReviewNotice(copy, context)) {
            notScreened.put("value", DESTINATION_NOT_SCREENED);
            return copy;
        }
        return prepared;
    }

    static boolean addReviewNotice(JSONObject copy, Context context) throws JSONException {
        JSONObject template = new JSONObject().put("properties_file_name", "prep_visit_type")
                .put("text", "{{marp_prefill_prompt}}");
        String text = new JSONObject(NativeFormLangUtils.getTranslatedString(template.toString(), context))
                .getString("text");
        if (StringUtils.isBlank(text) || template.getString("text").equals(text)) {
            return false;
        }
        JSONObject step = copy.getJSONObject("step1");
        JSONArray fields = step.getJSONArray("fields");
        JSONArray prompted = new JSONArray().put(new JSONObject().put("key", NOTICE)
                .put("type", "toaster_notes").put("toaster_type", "warning").put("text", text));
        for (int i = 0; i < fields.length(); i++) {
            JSONObject field = fields.getJSONObject(i);
            if (!NOTICE.equals(field.getString("key"))) {
                prompted.put(field);
            }
        }
        step.put("fields", prompted);
        return true;
    }

    static boolean hasSavedScreening(JSONObject prepared, Visit selected, Event saved) throws JSONException {
        Set<String> keys = new HashSet<>();
        JSONArray fields = KvpJsonFormUtils.kvpFormFields(prepared);
        for (int i = 0; i < fields.length(); i++) {
            keys.add(fields.getJSONObject(i).getString("key"));
        }
        keys.remove(VISIT_DATE);
        // A Screening observation or detail, including an explicit empty value, is prior provider work.
        if (saved.getObs() == null || saved.getObs().stream().anyMatch(obs -> obs == null
                || keys.contains(obs.getFormSubmissionField()) || keys.contains(obs.getFieldCode()))) {
            return true;
        }
        return KvpLibrary.getInstance().visitDetailsRepository().getPrEPVisitDetails(selected.getVisitId())
                .stream().anyMatch(detail -> keys.contains(detail.getVisitKey()));
    }

    static JSONObject unansweredRadio(JSONArray fields, String key, String code) throws JSONException {
        JSONObject field = JsonFormUtils.getFieldJSONObject(fields, key);
        if (field == null || !"native_radio".equals(field.optString("type"))
                || StringUtils.isNotBlank(field.optString("value"))) {
            return null;
        }
        JSONArray options = field.getJSONArray("options");
        int matches = 0;
        for (int i = 0; i < options.length(); i++) {
            if (code.equals(options.getJSONObject(i).getString("key"))) {
                matches++;
            }
        }
        return matches == 1 ? field : null;
    }

    static Visit matchingBiomedicalSource(VisitRepository repository, String clientId, Calendar serviceDay,
                                           String firstKey, String firstCode, String secondKey, String secondCode) {
        Visit source = findSubmittedBiomedicalVisit(repository, clientId, serviceDay);
        return hasBiomedicalAnswers(source, serviceDay, firstKey, firstCode, secondKey, secondCode) ? source : null;
    }

    private static Visit findSubmittedBiomedicalVisit(VisitRepository repository, String clientId, Calendar serviceDay) {
        Visit candidate = null;
        for (Visit row : repository.getVisits(clientId, KVP_BIO_MEDICAL_SERVICE_VISIT)) {
            if (clientId.equals(row.getBaseEntityId()) && KVP_BIO_MEDICAL_SERVICE_VISIT.equals(row.getVisitType())
                    && MarpVisitStatus.isOnDate(row.getDate(), serviceDay) && !MarpVisitStatus.isDraft(row)) {
                if (candidate != null) {
                    return null;
                }
                candidate = row;
            }
        }
        if (candidate == null || StringUtils.isBlank(candidate.getVisitId())
                || StringUtils.isBlank(candidate.getFormSubmissionId())) {
            return null;
        }
        Visit source = repository.getVisitByVisitId(candidate.getVisitId());
        if (source == null || !clientId.equals(source.getBaseEntityId())
                || !KVP_BIO_MEDICAL_SERVICE_VISIT.equals(source.getVisitType())
                || !candidate.getVisitId().equals(source.getVisitId())
                || !candidate.getFormSubmissionId().equals(source.getFormSubmissionId())
                || !Objects.equals(candidate.getDate(), source.getDate())) {
            return null;
        }
        return source;
    }

    private static boolean hasBiomedicalAnswers(Visit source, Calendar serviceDay, String firstKey, String firstCode,
                                                String secondKey, String secondCode) {
        if (source == null) {
            return false;
        }
        // The serialized event timestamp can carry local wall-clock text with a literal Z.
        SimpleDateFormat format = new SimpleDateFormat("dd-MM-yyyy", Locale.ROOT);
        format.setTimeZone(serviceDay.getTimeZone());
        String date = format.format(source.getDate());
        if (!matchesEvent(source, source.getJson(), date, firstKey, firstCode, secondKey, secondCode)
                || (Boolean.TRUE.equals(source.getProcessed()) ? StringUtils.isNotBlank(source.getPreProcessedJson())
                        : !matchesEvent(source, source.getPreProcessedJson(), date,
                                firstKey, firstCode, secondKey, secondCode))) {
            return false;
        }
        List<VisitDetail> details = KvpLibrary.getInstance().visitDetailsRepository()
                .getPrEPVisitDetails(source.getVisitId());
        return matchesDetail(details, source, firstKey, firstCode)
                && (secondKey == null || matchesDetail(details, source, secondKey, secondCode));
    }

    private static boolean matchesEvent(Visit source, String json, String date, String firstKey, String firstCode,
                                        String secondKey, String secondCode) {
        Event event = GSON.fromJson(json, Event.class);
        return event != null && source.getBaseEntityId().equals(event.getBaseEntityId())
                && source.getVisitType().equals(event.getEventType())
                && source.getFormSubmissionId().equals(event.getFormSubmissionId())
                && hasSingleCode(event.getObs(), VISIT_DATE, date)
                && hasSingleCode(event.getObs(), firstKey, firstCode)
                && (secondKey == null || hasSingleCode(event.getObs(), secondKey, secondCode));
    }

    private static boolean matchesDetail(List<VisitDetail> details, Visit source, String key, String code) {
        VisitDetail match = null;
        for (VisitDetail detail : details) {
            if (key.equals(detail.getVisitKey())) {
                if (match != null) {
                    return false;
                }
                match = detail;
            }
        }
        return match != null && source.getVisitId().equals(match.getVisitId())
                && (match.getBaseEntityId() == null || source.getBaseEntityId().equals(match.getBaseEntityId()))
                && code.equals(match.getDetails())
                && matchesCode(GSON.fromJson(match.getJsonDetails(), Obs.class), key, code);
    }

    private static boolean hasSingleCode(List<Obs> observations, String key, String code) {
        if (observations == null) {
            return false;
        }
        Obs match = null;
        for (Obs obs : observations) {
            if (obs == null) {
                return false;
            }
            if (key.equals(obs.getFormSubmissionField()) || key.equals(obs.getFieldCode())) {
                if (match != null) {
                    return false;
                }
                match = obs;
            }
        }
        return matchesCode(match, key, code);
    }

    private static boolean matchesCode(Obs obs, String key, String code) {
        return obs != null && key.equals(obs.getFormSubmissionField()) && key.equals(obs.getFieldCode())
                && obs.getValues() != null && obs.getValues().size() == 1 && code.equals(obs.getValues().get(0));
    }
}
