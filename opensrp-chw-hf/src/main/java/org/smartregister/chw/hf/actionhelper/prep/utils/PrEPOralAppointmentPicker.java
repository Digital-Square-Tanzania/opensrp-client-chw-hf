package org.smartregister.chw.hf.actionhelper.prep.utils;

import android.app.Activity;

import com.rengwuxian.materialedittext.MaterialEditText;
import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.customviews.DatePickerDialog;
import com.vijay.jsonwizard.interfaces.JsonApi;
import com.vijay.jsonwizard.widgets.DatePickerFactory;

import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;

import java.util.TimeZone;

/** Applies current oral supply bounds when the existing date picker opens. */
public final class PrEPOralAppointmentPicker extends DatePickerFactory {
    private final JsonApi api;
    private final String missingSupply;

    public PrEPOralAppointmentPicker(JsonApi api, String missingSupply) {
        this.api = api;
        this.missingSupply = missingSupply;
    }

    @Override
    protected void showDatePickerDialog(Activity activity, DatePickerDialog dialog, MaterialEditText input) {
        if (PrEPSuppliedAppointment.DATE_FIELD.equals(input.getTag(R.id.key))) {
            PrEPAppointmentWindow window = PrEPOralDispensingInputs.currentWindow(api);
            if (window == null) {
                input.setError(missingSupply);
                return;
            }
            dialog.setMinDate(millis(window.getEarliestDate()));
            // Native Form compares the selected day at the current time of day.
            dialog.setMaxDate(millis(window.getLatestDate().plusDays(1)) - 1);
        }
        super.showDatePickerDialog(activity, dialog, input);
    }

    private static long millis(LocalDate date) {
        return date.toDateTimeAtStartOfDay(DateTimeZone.forTimeZone(TimeZone.getDefault())).getMillis();
    }
}
