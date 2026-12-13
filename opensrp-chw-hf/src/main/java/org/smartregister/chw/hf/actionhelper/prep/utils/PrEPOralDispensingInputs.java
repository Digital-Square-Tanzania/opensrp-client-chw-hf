package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.DAYS;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.DRUG;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.PILLS;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralDispensing.CONFIRMATION;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralDispensing.PILLS_OVERRIDDEN;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralDispensing.ROUTE;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralDispensing.count;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import com.vijay.jsonwizard.interfaces.JsonApi;
import com.vijay.jsonwizard.utils.Utils;
import com.vijay.jsonwizard.utils.ValidationStatus;
import com.vijay.jsonwizard.views.JsonFormFragmentView;

import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.utils.JsonFormUtils;

import java.util.Map;
import java.util.ResourceBundle;

import timber.log.Timber;

public final class PrEPOralDispensingInputs {
    private static final String DETAILS = "step2";
    private final JsonApi api;
    private final EditText days;
    private final EditText pills;
    private final RadioGroup confirmation;
    private final JSONObject global;
    private final int otherPillLimit;
    private final ResourceBundle copy;
    private int previousDays;
    private boolean fillingPills;

    public PrEPOralDispensingInputs(JsonApi api, int otherPillLimit, ResourceBundle copy) {
        this.api = api;
        this.otherPillLimit = otherPillLimit;
        this.copy = copy;
        days = (EditText) api.getFormDataView(DETAILS + ":" + DAYS);
        pills = (EditText) api.getFormDataView(DETAILS + ":" + PILLS);
        confirmation = (RadioGroup) api.getFormDataView(DETAILS + ":" + CONFIRMATION);
        global = api.getmJSONObject().optJSONObject("global");
        previousDays = count(days.getText());
        watch(days, this::daysChanged);
        watch(pills, this::pillsChanged);
        if (isOral()) {
            fillPillsFromDays();
            showErrors();
        }
    }

    public void radioChanged(Object key, Object option) {
        if (CONFIRMATION.equals(key) && "no".equals(option) && confirmation.isShown()) {
            setOverridden(false);
            days.setText(Integer.toString(PrEPOralDispensing.STANDARD_DAYS));
        } else if (ROUTE.equals(key) || DRUG.equals(key) || PrEPLenStockOut.STOCK.equals(key)) {
            if (isOral()) {
                fillPillsFromDays();
            } else {
                clearConfirmation();
            }
            showErrors();
        }
    }

    public void validate(JsonFormFragmentView fragment, Map<String, ValidationStatus> invalid, String prefix) {
        addError(fragment, invalid, prefix + DAYS, days, daysError());
        addError(fragment, invalid, prefix + PILLS, pills, pillsError());
    }

    private static void addError(JsonFormFragmentView fragment, Map<String, ValidationStatus> invalid,
                                 String key, EditText field, String error) {
        if (error != null && field.isShown() && !invalid.containsKey(key)) {
            field.post(() -> field.setError(error));
            invalid.put(key, new ValidationStatus(false, error, fragment, field));
        }
    }

    private String daysError() {
        int value = count(days.getText());
        if (isOral()) {
            if (value > PrEPOralDispensing.MAXIMUM_DAYS) {
                return copy.getString("prep_oral_maximum_days");
            }
            return value == 0 && days.length() > 0 ? copy.getString("prep_oral_positive_days") : null;
        }
        return days.length() > 0 && (value == 0 || value > 365)
                ? copy.getString("prep_days_supplied_range") : null;
    }

    private String pillsError() {
        int value = count(pills.getText());
        if (isOral()) {
            return pills.length() > 0 && value < count(days.getText())
                    ? copy.getString("prep_oral_minimum_pills") : null;
        }
        return value > otherPillLimit ? copy.getString("prep_pills_max_" + otherPillLimit) : null;
    }

    private void daysChanged() {
        int value = count(days.getText());
        if (previousDays != value) {
            previousDays = value;
            clearConfirmation();
        }
        if (value == 0 && isOral()) {
            clearValue(DAYS);
        }
        if (isOral()) {
            fillPillsFromDays();
        }
        showErrors();
    }

    private void pillsChanged() {
        if (!fillingPills && isOral()) {
            setOverridden(true);
            pills.setError(pillsError());
        }
    }

    private void fillPillsFromDays() {
        if (global.optBoolean(PILLS_OVERRIDDEN)) {
            return;
        }
        int value = count(days.getText());
        String defaultPills = value >= 1 && value <= PrEPOralDispensing.MAXIMUM_DAYS
                ? Integer.toString(value) : "";
        if (!defaultPills.contentEquals(pills.getText())) {
            fillingPills = true;
            try {
                pills.setText(defaultPills);
                if (defaultPills.isEmpty()) {
                    clearValue(PILLS);
                }
            } finally {
                fillingPills = false;
            }
        }
    }

    private void showErrors() {
        if (days.isShown()) {
            days.setError(daysError());
        }
        if (pills.isShown()) {
            pills.setError(pillsError());
        }
    }

    private boolean isOral() {
        return PrEPOralDispensing.applies(answer(ROUTE), answer(DRUG), answer(PrEPLenStockOut.STOCK));
    }

    private String answer(String key) {
        return Utils.getValueAfterTranslation(field(key));
    }

    private JSONObject field(String key) {
        return org.smartregister.util.JsonFormUtils.getFieldJSONObject(
                api.getStep(DETAILS).optJSONArray("fields"), key);
    }

    private void clearConfirmation() {
        // Native Form nests the radio buttons inside row wrappers.
        clearRadioButtons(confirmation);
        clearValue(CONFIRMATION);
    }

    private static void clearRadioButtons(View view) {
        if (view instanceof RadioButton) {
            ((RadioButton) view).setChecked(false);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                clearRadioButtons(group.getChildAt(i));
            }
        }
    }

    private void clearValue(String key) {
        try {
            JsonFormUtils.clearFormValue(api, DETAILS, field(key));
        } catch (JSONException e) {
            Timber.e(e, "Could not clear PrEP oral dispensing field %s", key);
        }
    }

    private void setOverridden(boolean overridden) {
        try {
            global.put(PILLS_OVERRIDDEN, overridden);
        } catch (JSONException e) {
            Timber.e(e, "Could not track the PrEP pill count override");
        }
    }

    private static void watch(EditText input, Runnable onChange) {
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable text) {
                onChange.run();
            }
        });
    }
}
