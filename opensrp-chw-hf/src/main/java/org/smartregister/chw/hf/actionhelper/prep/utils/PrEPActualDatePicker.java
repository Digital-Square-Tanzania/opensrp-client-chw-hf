package org.smartregister.chw.hf.actionhelper.prep.utils;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.rengwuxian.materialedittext.MaterialEditText;
import com.rengwuxian.materialedittext.validation.METValidator;
import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.customviews.DatePickerDialog;
import com.vijay.jsonwizard.domain.Form;
import com.vijay.jsonwizard.utils.Utils;
import com.vijay.jsonwizard.widgets.DatePickerFactory;

import org.joda.time.LocalDate;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.function.Supplier;

/** Lets the two actual-date fields report an attempted future day before changing their value. */
public class PrEPActualDatePicker extends DatePickerFactory {
    private final String field;
    private final Supplier<LocalDate> clinicDay;
    private final String futureError;

    public PrEPActualDatePicker(String field, Supplier<LocalDate> clinicDay, String futureError) {
        this.field = field;
        this.clinicDay = clinicDay;
        this.futureError = futureError;
    }

    @Override
    protected DatePickerDialog createDateDialog(Context context, TextView duration, MaterialEditText input,
                                                JSONObject json) throws JSONException {
        if (!field.equals(input.getTag(R.id.key))) {
            return super.createDateDialog(context, duration, input, json);
        }

        ActualDateValidator validator = new ActualDateValidator(input);
        List<METValidator> validators = input.getValidators();
        if (validators == null) {
            input.addValidator(validator);
        } else {
            // Report the attempt first even when there is no previously accepted date.
            validators.add(0, validator);
        }
        input.addTextChangedListener(validator);

        // The spinner clamps at max_date before the date-set callback. Check the selected day
        // here so an invalid attempt cannot change the text, stored tag, or dependent answers.
        DatePickerDialog dialog = new DatePickerDialog();
        dialog.setContext(context);
        dialog.setOnDateSetListener((view, year, month, day) -> {
            LocalDate selected = new LocalDate(year, month + 1, day);
            LocalDate today = latestDay();
            if (selected.isAfter(today)) {
                if (!PrEPDispensing.DATE.equals(field)) {
                    validator.rejectedAttempt = true;
                    input.setError(futureError);
                    return;
                }
                android.widget.Toast.makeText(context, futureError, android.widget.Toast.LENGTH_SHORT).show();
                selected = today;
            }
            String value = PrEPSuppliedAppointment.format(selected);
            String displayFormat = Form.getDatePickerDisplayFormat();
            input.setTag(R.id.locale_independent_value, value);
            String display = displayFormat == null || displayFormat.isEmpty() ? value
                    : Utils.formatDateToPattern(value, "dd-MM-yyyy", displayFormat);
            validator.rejectedAttempt = false;
            if (!display.contentEquals(input.getText())) {
                input.setText(display);
            }
            input.setError(null);
        });
        return dialog;
    }

    private LocalDate latestDay() {
        LocalDate day = clinicDay.get();
        return day == null ? PrEPScreeningHivHistory.clinicDay() : day;
    }

    private final class ActualDateValidator extends METValidator implements TextWatcher {
        private final MaterialEditText input;
        private boolean rejectedAttempt;

        private ActualDateValidator(MaterialEditText input) {
            super(futureError);
            this.input = input;
        }

        @Override
        public boolean isValid(@NonNull CharSequence text, boolean isEmpty) {
            if (!input.isShown()) {
                return true;
            }
            LocalDate today = latestDay();
            String stored = (String) input.getTag(R.id.locale_independent_value);
            return !rejectedAttempt && !PrEPScreeningHivHistory.isFutureDate(text.toString(), today)
                    && !PrEPScreeningHivHistory.isFutureDate(stored, today);
        }

        @Override
        public void beforeTextChanged(CharSequence text, int start, int count, int after) {
            // Date validation runs in onTextChanged.
        }

        @Override
        public void onTextChanged(CharSequence text, int start, int before, int count) {
            rejectedAttempt = false;
        }

        @Override
        public void afterTextChanged(Editable text) {
            // Date validation runs in onTextChanged.
        }
    }
}
