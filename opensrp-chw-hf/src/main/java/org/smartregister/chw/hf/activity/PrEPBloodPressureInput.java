package org.smartregister.chw.hf.activity;

import static com.vijay.jsonwizard.constants.JsonFormConstants.FIELDS;
import static com.vijay.jsonwizard.constants.JsonFormConstants.MLS.PROPERTIES_FILE_NAME;
import static com.vijay.jsonwizard.constants.JsonFormConstants.STEP1;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.rengwuxian.materialedittext.MaterialEditText;
import com.rengwuxian.materialedittext.validation.METValidator;
import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.interfaces.JsonApi;

import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHypertension;
import org.smartregister.chw.kvp.util.Constants;

import timber.log.Timber;

final class PrEPBloodPressureInput {
    private PrEPBloodPressureInput() {
    }

    static void bind(JsonApi form, MaterialEditText diastolic) {
        Object address = diastolic.getTag(R.id.address);
        String systolicAddress;
        if ("step1:hypertension_diastolic_screened".equals(address)) {
            systolicAddress = "step1:hypertension_systolic_screened";
        } else if ("step1:hypertension_diastolic_known".equals(address)) {
            systolicAddress = "step1:hypertension_systolic_known";
        } else {
            return;
        }

        JSONObject json = form.getmJSONObject();
        if (!Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(json.optString(PROPERTIES_FILE_NAME))) {
            return;
        }
        View pairedReading = form.getFormDataView(systolicAddress);
        if (!(pairedReading instanceof MaterialEditText)) {
            return;
        }
        MaterialEditText systolic = (MaterialEditText) pairedReading;
        JSONObject field = getFieldJSONObject(json.optJSONObject(STEP1).optJSONArray(FIELDS),
                (String) diastolic.getTag(R.id.key));
        diastolic.addValidator(new METValidator(field.optString("bp_pair_error")) {
            @Override
            public boolean isValid(@NonNull CharSequence text, boolean isEmpty) {
                return !PrEPScreeningHypertension.invertedPair(systolic.getText(), text);
            }
        });

        systolic.addTextChangedListener(new ReadingWatcher(form, systolic, diastolic));
        diastolic.addTextChangedListener(new ReadingWatcher(form, diastolic, null));
    }

    // Native Form skips its write on error. Keep the transient rule input current so an invalid edit
    // cannot leave the previous warning visible. The form's validators still control Save.
    private static final class ReadingWatcher implements TextWatcher {
        private final JsonApi form;
        private final MaterialEditText reading;
        private final MaterialEditText dependentReading;

        ReadingWatcher(JsonApi form, MaterialEditText reading, @Nullable MaterialEditText dependentReading) {
            this.form = form;
            this.reading = reading;
            this.dependentReading = dependentReading;
        }

        @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {
            // React only after the edit is complete.
        }
        @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
            // React only after the edit is complete.
        }

        @Override
        public void afterTextChanged(Editable text) {
            if (dependentReading != null && dependentReading.isShown() && dependentReading.length() != 0) {
                dependentReading.validate();
            }
            if (!reading.isShown() || reading.getError() == null) {
                return;
            }
            try {
                form.writeValue(STEP1, (String) reading.getTag(R.id.key), text.toString(),
                        "", "transient", "", false);
            } catch (JSONException e) {
                Timber.e(e, "Cannot refresh the PrEP Screening blood pressure reading");
            }
        }
    }
}
