package org.smartregister.chw.hf.utils;

import static org.smartregister.util.JsonFormUtils.VALUE;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.content.Context;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.R;

public final class MarpHtsSuggestion {
    private static final String FLAG = "marp_hts_suggestion";
    private static final String REVIEW = "review_marp_hts_suggestion";
    private static final String RESULT = "hiv_status";
    private static final String NEGATIVE = "negative";
    private static final String PREP_PROMPT = "prompt_for_hiv_negative";
    private static final String SUGGESTION_RULES = "marp_hts_suggestion_relevance.yml";

    private MarpHtsSuggestion() {
    }

    public static boolean isEligible(String dominantGroup, String pregnancyStatus) {
        // The dominant group is assigned by the high-risk maternal screening path.
        return MarpPregnancyScreening.GROUP_CODE.equals(dominantGroup)
                && (StringUtils.isBlank(pregnancyStatus)
                || MarpPregnancyStatus.PREGNANT.equals(pregnancyStatus)
                || MarpPregnancyStatus.BREASTFEEDING.equals(pregnancyStatus));
    }

    public static JSONObject forDisplay(JSONObject original, Context context) throws JSONException {
        JSONArray originalFields = fields(original);
        for (int i = 0; i < originalFields.length(); i++) {
            if (StringUtils.isNotBlank(originalFields.getJSONObject(i).optString(VALUE))) {
                return original;
            }
        }

        // The Biomedical action keeps the original so Submit cannot map the suggestion.
        JSONObject form = new JSONObject(original.toString());
        form.getJSONObject("global").put(FLAG, "yes");
        JSONObject step = form.getJSONObject("step1");
        JSONArray fields = step.getJSONArray("fields");
        JSONArray displayFields = new JSONArray().put(new JSONObject()
                .put("key", REVIEW)
                .put("type", "toaster_notes")
                .put("toaster_type", "warning")
                .put("text", context.getString(R.string.marp_hts_suggestion_review)));
        getFieldJSONObject(fields, "tested_hiv").put(VALUE, "yes");
        getFieldJSONObject(fields, "previous_hiv_testing_method").put(VALUE, "hiv_cv_test");
        getFieldJSONObject(fields, RESULT).put(VALUE, NEGATIVE);
        getFieldJSONObject(fields, PREP_PROMPT).put("relevance", new JSONObject().put("rules-engine",
                new JSONObject().put("ex-rules", new JSONObject().put("rules-file", SUGGESTION_RULES))));
        for (int i = 0; i < fields.length(); i++) {
            displayFields.put(fields.getJSONObject(i));
        }
        step.put("fields", displayFields);
        return form;
    }

    public static boolean isShown(JSONObject form) {
        JSONObject global = form.optJSONObject("global");
        return global != null && "yes".equals(global.optString(FLAG));
    }

    public static String acceptedResult(JSONObject form) throws JSONException {
        JSONArray fields = fields(form);
        String result = answer(fields, RESULT);
        String method = answer(fields, "previous_hiv_testing_method");
        String site = answer(fields, "testing_site");
        String kits = answer(fields, "kits_distributed");
        boolean hasMethod = "hiv_cv_test".equals(method) || "hivst_and_hiv_cv_test".equals(method)
                || ("other_method".equals(method)
                && StringUtils.isNotBlank(answer(fields, "other_previous_hiv_testing_method")));
        boolean hasActualDetails = "yes".equals(answer(fields, "tested_hiv")) && hasMethod
                && ("community".equals(site) || "facility".equals(site))
                && ("yes".equals(kits) || "no".equals(kits));
        return hasActualDetails ? result : "";
    }

    public static void removeFromPayload(JSONObject form, String acceptedResult) throws JSONException {
        form.getJSONObject("global").remove(FLAG);
        JSONArray fields = fields(form);
        if (StringUtils.isBlank(acceptedResult)) {
            getFieldJSONObject(fields, RESULT).remove(VALUE);
        }
        getFieldJSONObject(fields, PREP_PROMPT).put("relevance", new JSONObject().put("step1:hiv_status",
                new JSONObject().put("type", "string").put("ex", "equalTo(., \"negative\")")));
        for (int i = fields.length() - 1; i >= 0; i--) {
            if (REVIEW.equals(fields.getJSONObject(i).optString("key"))) {
                fields.remove(i);
            }
        }
    }

    private static JSONArray fields(JSONObject form) throws JSONException {
        return form.getJSONObject("step1").getJSONArray("fields");
    }

    private static String answer(JSONArray fields, String key) {
        JSONObject field = getFieldJSONObject(fields, key);
        return field == null ? "" : field.optString(VALUE);
    }
}
