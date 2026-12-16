package org.smartregister.chw.hf.actionhelper.kvp;

import static org.smartregister.chw.hf.utils.MarpHts.CTC_ENROLLED;
import static org.smartregister.chw.hf.utils.MarpHts.CTC_NUMBER;
import static org.smartregister.chw.hf.utils.MarpHts.CTC_SERVICES;
import static org.smartregister.chw.hf.utils.MarpHts.KITS_DISTRIBUTED;
import static org.smartregister.util.JsonFormUtils.VALUE;

import android.content.Context;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.core.utils.CoreJsonFormUtils;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.utils.MarpHts;
import org.smartregister.chw.hf.utils.MarpHts.FollowUp;
import org.smartregister.chw.hf.utils.MarpHtsSuggestion;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.util.JsonFormUtils;

import java.util.List;
import java.util.Map;

import timber.log.Timber;

public class KvpHtsActionHelper implements BaseKvpVisitAction.KvpVisitActionHelper {

    private static final String JIPIME_MODULE_NOTE = "prompt_for_hivst";
    private final String lastHivStatus;
    private final FollowUp followUp;
    protected String hiv_status;
    private String testedHiv;
    private String testingMethod;
    private boolean followUpComplete;
    private String jsonPayload;
    private Context context;
    private boolean editingSavedHts;
    private boolean savingSuggestion;

    public KvpHtsActionHelper(String lastHivStatus) {
        this(lastHivStatus, FollowUp.STANDARD);
    }

    protected KvpHtsActionHelper(String lastHivStatus, FollowUp followUp) {
        this.lastHivStatus = lastHivStatus;
        this.followUp = followUp;
    }

    @Override
    public void onJsonFormLoaded(String jsonPayload, Context context, Map<String, List<VisitDetail>> map) {
        this.jsonPayload = jsonPayload;
        this.context = context;
        editingSavedHts = map != null && map.containsKey("tested_hiv");
    }

    @Override
    public String getPreProcessed() {
        try {
            JSONObject jsonObject = new JSONObject(jsonPayload);
            JSONObject step = jsonObject.getJSONObject("step1");
            JSONArray fields = step.getJSONArray("fields");
            localizeYesNo(fields, KITS_DISTRIBUTED, R.string.marp_hts_kits_distributed);
            JsonFormUtils.getFieldJSONObject(fields, KITS_DISTRIBUTED).remove("relevance");
            if (followUp != FollowUp.STANDARD) {
                prepareFollowUp(step, fields);
                return jsonObject.toString();
            }
            JSONObject global = jsonObject.getJSONObject("global");

            global.put("hiv_status", lastHivStatus);
            global.put("editing_saved_hts", editingSavedHts ? "yes" : "no");

            localizeYesNo(fields, "tested_hiv", R.string.marp_hts_tested_hiv);

            JSONArray methods = localizeRadio(fields, "previous_hiv_testing_method", R.string.marp_hts_testing_method);
            localizeChoice(methods, "hiv_cv_test", R.string.marp_hts_conventional_test);
            localizeChoice(methods, "hivst_and_hiv_cv_test", R.string.marp_hts_hivst_and_conventional_test);
            localizeChoice(methods, "other_method", R.string.marp_hts_other_method);

            JSONArray sites = localizeRadio(fields, "testing_site", R.string.marp_hts_testing_site);
            localizeChoice(sites, "community", R.string.marp_hts_community);
            localizeChoice(sites, "facility", R.string.marp_hts_facility);

            JSONArray results = localizeRadio(fields, "hiv_status", R.string.marp_hts_testing_results);
            localizeChoice(results, "negative", R.string.marp_hts_negative);
            localizeChoice(results, "positive", R.string.marp_hts_positive);
            localizeChoice(results, "inconclusive", R.string.marp_hts_inconclusive);
            localizeChoice(results, "refused_results", R.string.refused_results);
            localizeChoice(results, "known_positive", R.string.marp_hts_known_positive);

            JSONObject date = JsonFormUtils.getFieldJSONObject(fields, MarpHts.TEST_DATE);
            date.put("hint", context.getString(R.string.marp_hts_actual_test_date));
            date.put("max_date", PrEPScreeningHivHistory.clinicDay().toString("dd-MM-yyyy"));
            localizeCtcFields(fields);
            return jsonObject.toString();
        } catch (JSONException e) {
            e.printStackTrace();
        }
        return null;
    }

    private void localizeCtcFields(JSONArray fields) throws JSONException {
        JSONObject ctcServices = JsonFormUtils.getFieldJSONObject(fields, CTC_SERVICES);
        ctcServices.put("label", context.getString(R.string.marp_hts_ctc_services));
        ctcServices.getJSONObject("v_required").put("err", context.getString(R.string.marp_hts_ctc_services_required));
        JSONArray ctcOptions = ctcServices.getJSONArray("options");
        localizeChoice(ctcOptions, "enrolled_but_not_on_arv", R.string.marp_hts_ctc_enrolled_without_art);
        localizeChoice(ctcOptions, "enrolled_and_on_arv", R.string.marp_hts_ctc_enrolled_on_art);

        JSONObject ctcNumber = JsonFormUtils.getFieldJSONObject(fields, CTC_NUMBER);
        ctcNumber.put("hint", context.getString(R.string.marp_hts_ctc_id));
        ctcNumber.getJSONObject("v_required").put("err", context.getString(R.string.marp_hts_ctc_id_required));
        ctcNumber.getJSONObject("v_regex").put("err", context.getString(R.string.marp_hts_ctc_id_format_error));
    }

    private void prepareFollowUp(JSONObject step, JSONArray fields) throws JSONException {
        JSONArray followUpFields = new JSONArray();
        if (followUp != FollowUp.KIT_ONLY) {
            localizeCtcFields(fields);
            JSONObject number = JsonFormUtils.getFieldJSONObject(fields, CTC_NUMBER);
            if (followUp == FollowUp.CTC_ENROLLMENT) {
                JSONObject enrollment = new JSONObject(JsonFormUtils.getFieldJSONObject(fields, KITS_DISTRIBUTED).toString());
                enrollment.put("key", CTC_ENROLLED);
                enrollment.put("openmrs_entity_id", CTC_ENROLLED);
                enrollment.put("label", context.getString(R.string.marp_hts_ctc_enrollment_question));
                enrollment.remove(VALUE);
                JSONObject relevance = new JSONObject().put("step1:" + CTC_ENROLLED,
                        new JSONObject().put("type", "string").put("ex", "equalTo(., \"yes\")"));
                JSONObject services = JsonFormUtils.getFieldJSONObject(fields, CTC_SERVICES);
                services.put("relevance", relevance);
                number.put("relevance", relevance);
                followUpFields.put(enrollment).put(services);
            } else {
                number.remove("relevance");
            }
            followUpFields.put(number);
        }
        followUpFields.put(JsonFormUtils.getFieldJSONObject(fields, KITS_DISTRIBUTED));
        JSONObject jipimeNote = JsonFormUtils.getFieldJSONObject(fields, JIPIME_MODULE_NOTE);
        if (jipimeNote != null) {
            followUpFields.put(jipimeNote);
        }
        step.put("fields", followUpFields);
    }

    private JSONArray localizeRadio(JSONArray fields, String key, int label) throws JSONException {
        JSONObject field = JsonFormUtils.getFieldJSONObject(fields, key);
        field.put("label", context.getString(label));
        return field.getJSONArray("options");
    }

    private void localizeYesNo(JSONArray fields, String key, int label) throws JSONException {
        JSONArray options = localizeRadio(fields, key, label);
        localizeChoice(options, "yes", R.string.marp_hts_yes);
        localizeChoice(options, "no", R.string.marp_hts_no);
    }

    private void localizeChoice(JSONArray options, String key, int text) throws JSONException {
        JsonFormUtils.getFieldJSONObject(options, key).put("text", context.getString(text));
    }

    @Override
    public void onPayloadReceived(String jsonPayload) {
        try {
            JSONObject jsonObject = new JSONObject(jsonPayload);
            if (followUp != FollowUp.STANDARD) {
                followUpComplete = isFollowUpComplete(jsonObject);
                return;
            }
            testedHiv = CoreJsonFormUtils.getValue(jsonObject, "tested_hiv");
            testingMethod = CoreJsonFormUtils.getValue(jsonObject, "previous_hiv_testing_method");
            savingSuggestion = MarpHtsSuggestion.isShown(jsonObject);
            hiv_status = savingSuggestion ? MarpHtsSuggestion.acceptedResult(jsonObject)
                    : CoreJsonFormUtils.getValue(jsonObject, "hiv_status");
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    private boolean isFollowUpComplete(JSONObject form) throws JSONException {
        if (!MarpHts.isKitProvisionAnswer(CoreJsonFormUtils.getValue(form, KITS_DISTRIBUTED))) {
            return false;
        }
        switch (followUp) {
            case CTC_ENROLLMENT:
                String enrolled = CoreJsonFormUtils.getValue(form, CTC_ENROLLED);
                return "no".equals(enrolled) || ("yes".equals(enrolled)
                        && MarpHts.isCtcEnrolled(CoreJsonFormUtils.getValue(form, CTC_SERVICES))
                        && StringUtils.isNotBlank(CoreJsonFormUtils.getValue(form, CTC_NUMBER)));
            case CTC_NUMBER:
                return StringUtils.isNotBlank(CoreJsonFormUtils.getValue(form, CTC_NUMBER));
            default:
                return true;
        }
    }

    protected boolean hasAssessmentInput() {
        // These testing paths can inform assessment without a reportable result.
        return StringUtils.isNotBlank(hiv_status) || "no".equals(testedHiv)
                || ("yes".equals(testedHiv) && ("hivst".equals(testingMethod) || "not_tested".equals(testingMethod)));
    }

    @Override
    public BaseKvpVisitAction.ScheduleStatus getPreProcessedStatus() {
        return null;
    }

    @Override
    public String getPreProcessedSubTitle() {
        return null;
    }

    @Override
    public String postProcess(String s) {
        return null;
    }

    @Override
    public String evaluateSubTitle() {
        return null;
    }

    @Override
    public BaseKvpVisitAction.Status evaluateStatusOnPayload() {
        if (followUp != FollowUp.STANDARD) {
            return followUpComplete ? BaseKvpVisitAction.Status.COMPLETED : BaseKvpVisitAction.Status.PENDING;
        }
        if (StringUtils.isBlank(testedHiv))
            return BaseKvpVisitAction.Status.PENDING;
        else {
            return BaseKvpVisitAction.Status.COMPLETED;
        }
    }

    @Override
    public void onPayloadReceived(BaseKvpVisitAction baseKvpVisitAction) {
        try {
            JSONObject form = new JSONObject(baseKvpVisitAction.getJsonPayload());
            JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
            if (followUp != FollowUp.STANDARD) {
                prepareFollowUpPayload(fields);
                baseKvpVisitAction.setProcessedJsonPayload(form.toString());
                return;
            }
            if (savingSuggestion) {
                MarpHtsSuggestion.removeFromPayload(form, hiv_status);
            }
            prepareStandardPayload(fields);
            baseKvpVisitAction.setProcessedJsonPayload(form.toString());
        } catch (JSONException e) {
            Timber.e(e, "Unable to prepare the MARP HTS payload");
        }
    }

    private void prepareStandardPayload(JSONArray fields) throws JSONException {
        // Discard the retired display control if returned by a form opened before the upgrade.
        for (int i = fields.length() - 1; i >= 0; i--) {
            if ("verify_marp_hts_suggestion".equals(fields.getJSONObject(i).optString("key"))) {
                fields.remove(i);
            }
        }
        JSONObject ctcServices = JsonFormUtils.getFieldJSONObject(fields, CTC_SERVICES);
        JSONObject ctcNumber = JsonFormUtils.getFieldJSONObject(fields, CTC_NUMBER);
        JSONObject date = JsonFormUtils.getFieldJSONObject(fields, MarpHts.TEST_DATE);
        if (date != null && (!"yes".equals(testedHiv) || !MarpHts.isReceivedTestResult(hiv_status)
                || PrEPScreeningHivHistory.parseFormDate(date.optString(VALUE)) == null
                || PrEPScreeningHivHistory.isFutureDate(date.optString(VALUE), PrEPScreeningHivHistory.clinicDay()))) {
            date.remove(VALUE);
        }
        if (!MarpHts.isPositiveResult(hiv_status)) {
            ctcServices.remove(VALUE);
        }
        if (!MarpHts.isCtcEnrolled(ctcServices.optString(VALUE))) {
            ctcNumber.remove(VALUE);
        } else if (ctcNumber.has(VALUE)) {
            ctcNumber.put(VALUE, MarpHts.formatCtcId(ctcNumber.getString(VALUE)));
        }
    }

    private void prepareFollowUpPayload(JSONArray fields) throws JSONException {
        for (int i = fields.length() - 1; i >= 0; i--) {
            String key = fields.getJSONObject(i).optString("key");
            boolean ctcField = (followUp != FollowUp.KIT_ONLY && CTC_NUMBER.equals(key))
                    || (followUp == FollowUp.CTC_ENROLLMENT && (CTC_ENROLLED.equals(key) || CTC_SERVICES.equals(key)));
            if (!ctcField && !KITS_DISTRIBUTED.equals(key) && !JIPIME_MODULE_NOTE.equals(key)) {
                fields.remove(i);
            }
        }
        JSONObject number = JsonFormUtils.getFieldJSONObject(fields, CTC_NUMBER);
        if (followUp == FollowUp.CTC_ENROLLMENT
                && !"yes".equals(JsonFormUtils.getFieldJSONObject(fields, CTC_ENROLLED).optString(VALUE))) {
            JsonFormUtils.getFieldJSONObject(fields, CTC_SERVICES).remove(VALUE);
            number.remove(VALUE);
        }
        if (number != null && number.has(VALUE)) {
            number.put(VALUE, MarpHts.formatCtcId(number.getString(VALUE)));
        }
    }
}
