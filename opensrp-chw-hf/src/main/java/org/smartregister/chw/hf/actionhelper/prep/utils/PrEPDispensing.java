package org.smartregister.chw.hf.actionhelper.prep.utils;

import static com.vijay.jsonwizard.constants.JsonFormConstants.COUNT;
import static com.vijay.jsonwizard.constants.JsonFormConstants.DATE_PICKER;
import static com.vijay.jsonwizard.constants.JsonFormConstants.FIELDS;
import static com.vijay.jsonwizard.constants.JsonFormConstants.KEY;
import static com.vijay.jsonwizard.constants.JsonFormConstants.TYPE;

import android.view.View;
import android.widget.EditText;

import com.vijay.jsonwizard.R;

import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Collection;

public final class PrEPDispensing {
    public static final String HISTORY_FORM = "prep_history_dispensing";
    public static final String DRUG = "prep_drug_offered";
    public static final String OTHER_DRUG = "other_prep_drug_offered";
    public static final int LEN_INJECTION_DAYS = 180;
    public static final String LEN = "len";
    public static final String LEGACY_INJECTABLE = "injectable";
    public static final String DATE = "prep_dispensing_date";
    public static final String DAYS = "prep_days_supplied";
    public static final String PILLS = "prep_pills_number";

    private PrEPDispensing() {
    }

    /** Interprets the coded medicine of a PrEP dispensing for clinical use. */
    public static String clinicalMedicine(String recordedCode) {
        return LEGACY_INJECTABLE.equals(recordedCode) ? LEN : recordedCode;
    }

    public static void restoreLegacyMedicine(JSONObject initiation) throws JSONException {
        JSONArray fields = initiation.getJSONObject("step2").getJSONArray(FIELDS);
        for (int i = 0; i < fields.length(); i++) {
            JSONObject field = fields.getJSONObject(i);
            if (DRUG.equals(field.getString(KEY))) {
                JSONArray options = field.getJSONArray("options");
                for (int j = 0; j < options.length(); j++) {
                    JSONObject option = options.getJSONObject(j);
                    if (LEN.equals(option.getString(KEY))) {
                        // Keep LEN's label while round-tripping the original stored option.
                        option.put(KEY, LEGACY_INJECTABLE);
                        option.put("openmrs_entity_id", LEGACY_INJECTABLE);
                        field.put("value", LEGACY_INJECTABLE);
                        return;
                    }
                }
            }
        }
        throw new JSONException("Missing PrEP LEN option");
    }

    public static boolean isDispensing(Event event) {
        String status = value(event, "prep_status");
        return "initiated".equals(status) || "continuing".equals(status) || "re_start".equals(status);
    }

    public static boolean hasPair(Event event) {
        LocalDate date = PrEPScreeningHivHistory.parseFormDate(value(event, DATE));
        String days = value(event, DAYS);
        return date != null && !date.isAfter(LocalDate.now())
                && days != null && days.matches("0*(?:[1-9][0-9]?|[12][0-9]{2}|3[0-5][0-9]|36[0-5])");
    }

    public static boolean needsHistoryCapture(Event event) {
        String pills = value(event, PILLS);
        return pills != null && pills.matches("[0-9]*[1-9][0-9]*") && !hasPair(event);
    }

    public static boolean isSupplyField(String field) {
        return DATE.equals(field) || DAYS.equals(field);
    }

    public static void preserveSelectedDate(Collection<View> widgets) {
        for (View widget : widgets) {
            if (widget instanceof EditText && DATE.equals(widget.getTag(R.id.key))
                    && DATE_PICKER.equals(widget.getTag(R.id.type)) && widget.isShown()) {
                // Native Form's cached formatter can shift the Save tag after a timezone change.
                // The mounted PrEP picker displays the selected day in the form's date format.
                String displayed = ((EditText) widget).getText().toString();
                widget.setTag(R.id.locale_independent_value,
                        PrEPScreeningHivHistory.parseFormDate(displayed) == null ? "" : displayed);
            }
        }
    }

    public static JSONObject historyForm(JSONObject initiation, String title) throws JSONException {
        JSONArray fields = new JSONArray();
        JSONArray initiationFields = initiation.getJSONObject("step2").getJSONArray(FIELDS);
        for (int i = 0; i < initiationFields.length(); i++) {
            JSONObject field = initiationFields.getJSONObject(i);
            if (isSupplyField(field.getString(KEY))) {
                field.remove("relevance");
                fields.put(field);
            }
        }
        if (fields.length() != 2) {
            throw new JSONException("Missing PrEP dispensing fields");
        }
        JSONObject form = new JSONObject();
        form.put(COUNT, "1");
        form.put("encounter_type", "PrEP Dispensing Details");
        form.put("step1", new JSONObject().put("title", title).put(FIELDS, fields));
        return form;
    }

    public static void prepareHistoryInitiation(JSONObject initiation, boolean separatePair) throws JSONException {
        JSONArray fields = initiation.getJSONObject("step2").getJSONArray(FIELDS);
        for (int i = fields.length() - 1; i >= 0; i--) {
            JSONObject field = fields.getJSONObject(i);
            String key = field.getString(KEY);
            if (separatePair && isSupplyField(key)) {
                fields.remove(i);
            } else if (PILLS.equals(key)) {
                // Keep the stored value available to the existing appointment calculation.
                field.put(TYPE, "hidden");
                field.remove("relevance");
                field.remove("v_required");
                field.remove("v_numeric");
                field.remove("v_max");
            }
        }
    }

    static String value(Event event, String key) {
        String value = null;
        if (event != null && event.getObs() != null) {
            for (Obs observation : event.getObs()) {
                if (key.equals(observation.getFormSubmissionField())) {
                    if (value != null || observation.getValues() == null || observation.getValues().size() != 1
                            || !(observation.getValues().get(0) instanceof String)) {
                        return null;
                    }
                    value = (String) observation.getValues().get(0);
                }
            }
        }
        return value;
    }
}
