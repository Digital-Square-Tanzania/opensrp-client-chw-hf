package org.smartregister.chw.hf.activity;

import static com.vijay.jsonwizard.constants.JsonFormConstants.FIELDS;
import static com.vijay.jsonwizard.constants.JsonFormConstants.MASK_EDIT_TEXT;
import static com.vijay.jsonwizard.constants.JsonFormConstants.STEP1;
import static com.vijay.jsonwizard.constants.JsonFormConstants.TYPE;
import static com.vijay.jsonwizard.constants.JsonFormConstants.VALUE;
import static com.vijay.jsonwizard.constants.JsonFormConstants.V_REGEX;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.widget.RelativeLayout;
import android.widget.TextView;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.validators.edittext.RequiredValidator;

import org.json.JSONArray;
import org.json.JSONObject;

import io.github.softmedtanzania.MaskedEditText;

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

    static void bindRequiredCaption(View view, String key) {
        if (!(view instanceof MaskedEditText) || !(STEP1 + ":" + key).equals(view.getTag(R.id.address))) {
            return;
        }

        MaskedEditText input = (MaskedEditText) view;
        if (input.getValidators() != null) {
            input.getValidators().replaceAll(validator -> validator instanceof RequiredValidator
                    ? new RequiredValidator(validator.getErrorMessage()) {
                        @Override
                        public boolean isValid(CharSequence formatted, boolean isEmpty) {
                            // The visible padding and separators are not an entered CTC number.
                            return !TextUtils.isEmpty(input.getRawText().trim());
                        }
                    } : validator);
        }
        CharSequence caption = input.getFloatingLabelText();
        CharSequence hint = input.getHint();
        if (TextUtils.isEmpty(caption) || !(hint instanceof Spanned) || !hint.toString().endsWith(" *")) {
            return;
        }

        // Native Form adds the red span to the mask hint. The floating label draws plain text.
        int markerStart = hint.length() - " *".length();
        TextView label = new TextView(input.getContext());
        label.setId(View.generateViewId());
        label.setLabelFor(input.getId());
        label.setTextSize(TypedValue.COMPLEX_UNIT_PX, input.getFloatingLabelTextSize());
        label.setTextColor(input.getHintTextColors());
        label.setPaddingRelative(input.getPaddingStart(), 0, input.getPaddingEnd(), 0);
        label.setText(new SpannableStringBuilder(caption).append(hint, markerStart, hint.length()));

        // Keep the caption inside the native row so it follows the CTC field's relevance.
        RelativeLayout row = (RelativeLayout) input.getParent();
        row.addView(label, 0, new RelativeLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        RelativeLayout.LayoutParams inputParams = (RelativeLayout.LayoutParams) input.getLayoutParams();
        inputParams.removeRule(RelativeLayout.ALIGN_PARENT_TOP);
        inputParams.addRule(RelativeLayout.BELOW, label.getId());
        input.setLayoutParams(inputParams);
        input.setFloatingLabel(MaskedEditText.FLOATING_LABEL_NONE);
        input.setHint(hint.subSequence(0, markerStart));
    }
}
