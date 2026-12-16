package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.DATE;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.DAYS;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.DRUG;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.PILLS;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralDispensing.CONFIRMATION;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralDispensing.PILLS_OVERRIDDEN;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralDispensing.ROUTE;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralDispensing.count;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralSupply.LEFT;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralSupply.REASON;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralSupply.SPECIFY;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment.DATE_FIELD;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.interfaces.JsonApi;
import com.vijay.jsonwizard.utils.Utils;
import com.vijay.jsonwizard.utils.ValidationStatus;
import com.vijay.jsonwizard.views.JsonFormFragmentView;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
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
    private final boolean supplyWindowEnabled;
    private final EditText left;
    private final EditText dispensingDate;
    private final EditText appointment;
    private final EditText specify;
    private int previousDays;
    private boolean fillingPills;
    private boolean initializedLeft;

    public PrEPOralDispensingInputs(JsonApi api, int otherPillLimit, ResourceBundle copy) {
        this.api = api;
        this.otherPillLimit = otherPillLimit;
        this.copy = copy;
        days = (EditText) api.getFormDataView(DETAILS + ":" + DAYS);
        pills = (EditText) api.getFormDataView(DETAILS + ":" + PILLS);
        confirmation = (RadioGroup) api.getFormDataView(DETAILS + ":" + CONFIRMATION);
        global = api.getmJSONObject().optJSONObject("global");
        supplyWindowEnabled = global.optBoolean(PrEPOralSupply.ENABLED);
        left = input(api, LEFT);
        dispensingDate = input(api, DATE);
        appointment = input(api, DATE_FIELD);
        specify = input(api, SPECIFY);
        previousDays = count(days.getText());
        watch(days, this::daysChanged);
        watch(pills, this::pillsChanged);
        if (supplyWindowEnabled) {
            LocalDate savedDay = PrEPOralAppointmentPicker.selectedDay(appointment);
            if (savedDay != null) {
                appointment.setText(PrEPOralAppointmentPicker.displayDay(savedDay, copy));
            }
            appointment.setOnLongClickListener(view -> {
                clearAppointment();
                return true;
            });
            prefillPillsLeft();
            watch(left, () -> {
                clearAppointment();
                clearInapplicableReason();
            });
            watch(dispensingDate, () -> {
                clearAppointment();
                dispensingDate.setError(dispensingDateError());
            });
            if (left.isShown()) {
                clearInapplicableReason();
            }
        }
        if (isOral()) {
            fillPillsFromDays();
            showErrors();
        }
    }

    public void radioChanged(Object key, Object option) {
        if (CONFIRMATION.equals(key) && "no".equals(option) && confirmation.isShown()) {
            setOverridden(false);
            days.setText(Integer.toString(PrEPOralDispensing.STANDARD_DAYS));
        } else if (supplyWindowEnabled && REASON.equals(key) && !"other".equals(option)) {
            clearInput(specify, SPECIFY);
        } else if (ROUTE.equals(key) || DRUG.equals(key) || PrEPLenStockOut.STOCK.equals(key)) {
            if (isOral()) {
                fillPillsFromDays();
            } else {
                clearConfirmation();
            }
            showErrors();
            if (supplyWindowEnabled) {
                clearAppointment();
                prefillPillsLeft();
                clearInapplicableReason();
            }
        }
    }

    public void validate(JsonFormFragmentView fragment, Map<String, ValidationStatus> invalid, String prefix) {
        addError(fragment, invalid, prefix + DAYS, days, daysError());
        addError(fragment, invalid, prefix + PILLS, pills, pillsError());
        if (supplyWindowEnabled) {
            addError(fragment, invalid, prefix + DATE, dispensingDate, dispensingDateError());
            addError(fragment, invalid, prefix + LEFT, left,
                    left.length() > 0 && PrEPOralSupply.pillsLeft(text(left)) < 0
                            ? copy.getString("prep_oral_pills_left_invalid") : null);
            addError(fragment, invalid, prefix + SPECIFY, specify,
                    StringUtils.isBlank(text(specify)) ? copy.getString("prep_oral_fewer_pills_specify_required") : null);
            if (appointment.isShown() && appointment.length() > 0) {
                PrEPAppointmentWindow window = currentWindow(api);
                LocalDate day = PrEPOralAppointmentPicker.selectedDay(appointment);
                if (window == null || !window.allows(day)
                        || !PrEPOralAppointmentPicker.displayDay(day, copy).equals(text(appointment))) {
                    addError(fragment, invalid, prefix + DATE_FIELD, appointment, copy.getString(PrEPOralSupply.WINDOW_ERROR));
                }
            }
        }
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
        if (value > PrEPDispensing.LEN_INJECTION_DAYS
                && PrEPDispensing.LEN.equals(PrEPDispensing.clinicalMedicine(answer(DRUG)))) {
            return copy.getString("prep_len_maximum_days");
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
            if (supplyWindowEnabled) {
                clearAppointment();
            }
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

    static PrEPAppointmentWindow currentWindow(JsonApi api) {
        String drug = Utils.getValueAfterTranslation(org.smartregister.util.JsonFormUtils.getFieldJSONObject(
                api.getStep(DETAILS).optJSONArray("fields"), DRUG));
        if (!"tdf_ftc".equals(drug)) {
            return PrEPAppointmentWindow.fromNonOralSupply(
                    PrEPScreeningHivHistory.parseFormDate(text(input(api, DATE))), clinicDay(api),
                    text(input(api, DAYS)), drug);
        }
        EditText left = input(api, LEFT);
        return PrEPOralSupply.window(clinicDay(api), text(input(api, DATE)), text(input(api, DAYS)),
                left.isShown() ? PrEPOralSupply.pillsLeft(text(left)) : 0);
    }

    static LocalDate clinicDay(JsonApi api) {
        return PrEPScreeningHivHistory.parseFormDate(api.getmJSONObject().optJSONObject("global")
                .optString(PrEPSuppliedAppointment.CLINIC_DAY));
    }

    private String dispensingDateError() {
        LocalDate actual = PrEPScreeningHivHistory.parseFormDate(text(dispensingDate));
        LocalDate today = clinicDay(api);
        return actual != null && today != null && actual.isAfter(today)
                ? copy.getString(PrEPOralSupply.FUTURE_ERROR) : null;
    }

    private void prefillPillsLeft() {
        JSONObject status = org.smartregister.util.JsonFormUtils.getFieldJSONObject(
                api.getStep("step1").optJSONArray("fields"), "prep_status");
        if (!initializedLeft && isOral() && "continuing".equals(Utils.getValueAfterTranslation(status))) {
            initializedLeft = true;
            if (left.length() == 0) {
                left.setText(global.optString(PrEPOralSupply.OPENED_LEFT,
                        Integer.toString(global.optInt(PrEPOralSupply.ESTIMATE))));
            }
        }
    }

    private void clearInapplicableReason() {
        int confirmed = PrEPOralSupply.pillsLeft(text(left));
        if (!isOral() || confirmed < 0 || confirmed >= global.optInt(PrEPOralSupply.ESTIMATE)) {
            clearRadioButtons(api.getFormDataView(DETAILS + ":" + REASON));
            clearValue(REASON);
            clearInput(specify, SPECIFY);
        }
    }

    private void clearAppointment() {
        appointment.setTag(R.id.locale_independent_value, "");
        clearInput(appointment, DATE_FIELD);
    }

    private void clearInput(EditText input, String key) {
        if (input.length() > 0) {
            input.setText("");
        }
        clearValue(key);
    }

    private static EditText input(JsonApi api, String field) {
        return (EditText) api.getFormDataView(DETAILS + ":" + field);
    }

    private static String text(EditText input) {
        return input.getText().toString();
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

    static void watch(EditText input, Runnable onChange) {
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {
                // React only after the edit is complete.
            }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                // React only after the edit is complete.
            }
            @Override public void afterTextChanged(Editable text) {
                onChange.run();
            }
        });
    }
}
