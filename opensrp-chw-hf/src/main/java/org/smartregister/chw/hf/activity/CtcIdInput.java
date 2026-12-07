package org.smartregister.chw.hf.activity;

import static com.vijay.jsonwizard.constants.JsonFormConstants.FIELDS;
import static com.vijay.jsonwizard.constants.JsonFormConstants.MASK_EDIT_TEXT;
import static com.vijay.jsonwizard.constants.JsonFormConstants.STEP1;
import static com.vijay.jsonwizard.constants.JsonFormConstants.TYPE;
import static com.vijay.jsonwizard.constants.JsonFormConstants.VALUE;
import static com.vijay.jsonwizard.constants.JsonFormConstants.V_REGEX;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import org.json.JSONArray;
import org.json.JSONObject;

final class CtcIdInput {
    private CtcIdInput() {
    }

    static void clearInvalidPrefill(JSONObject form, String key) {
        JSONObject step = form == null ? null : form.optJSONObject(STEP1);
        JSONArray fields = step == null ? null : step.optJSONArray(FIELDS);
        JSONObject field = fields == null ? null : getFieldJSONObject(fields, key);
        if (field == null || !MASK_EDIT_TEXT.equals(field.optString(TYPE))) {
            return;
        }

        JSONObject validation = field.optJSONObject(V_REGEX);
        String value = field.optString(VALUE);
        // The widget truncates or strips invalid input during hydration. Require re-entry
        // instead of presenting a different ID as the value from the saved record.
        if (!value.isEmpty() && validation != null && !value.matches(validation.optString(VALUE))) {
            field.remove(VALUE);
        }
    }
}
