package org.smartregister.chw.hf.actionhelper.prep.utils;

import android.app.Activity;
import android.widget.EditText;

import com.rengwuxian.materialedittext.MaterialEditText;
import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.customviews.DatePickerDialog;
import com.vijay.jsonwizard.interfaces.JsonApi;
import com.vijay.jsonwizard.utils.Utils;

import org.joda.time.LocalDate;
import org.json.JSONException;
import org.smartregister.util.JsonFormUtils;

import java.util.ResourceBundle;

import timber.log.Timber;

/** History only. LEN uses days supplied, without the oral pill balance or inclusive last pill. */
public final class PrEPLenHistoryAppointment extends PrEPActualDatePicker {
    public static final String SERVICE_DAY = "prep_len_history_service_day";
    private final JsonApi api;

    public PrEPLenHistoryAppointment(JsonApi api, ResourceBundle copy) {
        super(PrEPDispensing.DATE, PrEPScreeningHivHistory::clinicDay, copy.getString(PrEPOralSupply.FUTURE_ERROR));
        this.api = api;
    }

    static PrEPAppointmentWindow window(LocalDate serviceDay, String date, String days) {
        LocalDate actual = PrEPScreeningHivHistory.parseFormDate(date);
        // An edit may correct dispensing to a day after the original visit.
        return PrEPAppointmentWindow.fromSavedSupply(actual,
                actual != null && actual.isAfter(serviceDay) ? actual : serviceDay, days);
    }

    private static EditText input(JsonApi api, String key) {
        return (EditText) api.getFormDataView("step2:" + key);
    }

    private static PrEPAppointmentWindow current(JsonApi api) {
        LocalDate serviceDay = PrEPScreeningHivHistory.parseFormDate(
                api.getmJSONObject().optJSONObject("global").optString(SERVICE_DAY));
        return window(serviceDay, input(api, PrEPDispensing.DATE).getText().toString(),
                input(api, PrEPDispensing.DAYS).getText().toString());
    }

    private static boolean isLen(JsonApi api) {
        String drug = Utils.getValueAfterTranslation(JsonFormUtils.getFieldJSONObject(
                api.getStep("step2").optJSONArray("fields"), PrEPDispensing.DRUG));
        return PrEPDispensing.LEN.equals(PrEPDispensing.clinicalMedicine(drug));
    }

    public static void bind(JsonApi api) {
        Runnable update = () -> {
            if (!isLen(api)) {
                return;
            }
            EditText appointment = input(api, PrEPSuppliedAppointment.DATE_FIELD);
            PrEPAppointmentWindow window = current(api);
            String value = "";
            if (window != null && window.allows(window.getSuggestedDate())) {
                try {
                    String error = JsonFormUtils.getFieldJSONObject(api.getStep("step2").getJSONArray("fields"),
                            PrEPSuppliedAppointment.DATE_FIELD).getJSONArray("constraints").getJSONObject(0).getString("err");
                    appointment.setTag(R.id.constraints, PrEPSuppliedAppointment.historyConstraints(window, error).toString());
                    value = PrEPSuppliedAppointment.format(window.getSuggestedDate());
                } catch (JSONException e) {
                    Timber.e(e, "Unable to update LEN appointment constraints");
                }
            }
            appointment.setTag(R.id.locale_independent_value, value);
            appointment.setText(value);
            appointment.setError(null);
        };
        PrEPOralDispensingInputs.watch(input(api, PrEPDispensing.DATE), update);
        PrEPOralDispensingInputs.watch(input(api, PrEPDispensing.DAYS), update);
    }

    @Override
    protected void showDatePickerDialog(Activity activity, DatePickerDialog dialog, MaterialEditText input) {
        if (PrEPSuppliedAppointment.DATE_FIELD.equals(input.getTag(R.id.key)) && isLen(api)) {
            PrEPAppointmentWindow window = current(api);
            if (window == null || !window.hasSelectableDate()) {
                return;
            }
            dialog.setMinDate(window.getEarliestDate().toDate().getTime());
            // Native Form compares the selected day with the current time of day attached.
            dialog.setMaxDate(window.getLatestDate().plusDays(1).toDate().getTime() - 1);
        }
        super.showDatePickerDialog(activity, dialog, input);
    }
}
