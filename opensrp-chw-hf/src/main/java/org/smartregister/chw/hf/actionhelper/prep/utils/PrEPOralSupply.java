package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.DATE;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.DAYS;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.DRUG;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralDispensing.ROUTE;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment.DATE_FIELD;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.clientandeventmodel.Event;

import java.util.Set;

public final class PrEPOralSupply {
    public static final String ENABLED = "prep_oral_supply_window";
    public static final String ESTIMATE = "prep_oral_pills_estimate";
    public static final String OPENED_LEFT = "prep_oral_opened_pills_left";
    public static final String LEFT = "prep_oral_pills_left";
    public static final String REASON = "prep_oral_fewer_pills_reason";
    public static final String SPECIFY = "prep_oral_fewer_pills_specify";
    public static final String FUTURE_ERROR = "prep_oral_dispensing_date_future";
    public static final String WINDOW_ERROR = "prep_oral_next_visit_range";
    public static final Set<String> ANSWERS = Set.of(LEFT, REASON, SPECIFY);
    private static final Set<String> REASONS = Set.of("lost", "stolen", "damaged", "shared",
            "took_more_than_prescribed", "other");
    private static final String VERSION = "kituoniPrepOralSupplyWindow";

    private PrEPOralSupply() {
    }

    public static boolean applies(Event card) {
        return PrEPDispensing.isDispensing(card) && PrEPOralDispensing.applies(
                answer(card, ROUTE), answer(card, DRUG), answer(card, PrEPLenStockOut.STOCK));
    }

    public static boolean usesWindow(Event event) {
        return event != null && event.getDetails() != null && "v1".equals(event.getDetails().get(VERSION));
    }

    public static boolean continuing(Event card) {
        return "continuing".equals(answer(card, "prep_status"));
    }

    public static int pillsLeft(String value) {
        if (value == null || !value.matches("[0-9]+")) {
            return -1;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static PrEPAppointmentWindow window(Event event, LocalDate clinicDay) {
        return applies(event) ? window(clinicDay, answer(event, DATE), answer(event, DAYS),
                continuing(event) ? pillsLeft(answer(event, LEFT)) : 0) : null;
    }

    public static PrEPAppointmentWindow window(LocalDate clinicDay, String dispensingDate, String days, int left) {
        return PrEPAppointmentWindow.fromOralSupply(
                PrEPScreeningHivHistory.parseFormDate(dispensingDate), clinicDay, days, left);
    }

    public static void prepareSave(Event target, Event card, JSONObject prepared, LocalDate clinicDay)
            throws JSONException {
        boolean oral = prepared.getJSONObject("global").optBoolean(ENABLED) && applies(card);
        if (oral) {
            PrEPAppointmentWindow window = window(card, clinicDay);
            if (window == null || !window.allows(PrEPScreeningHivHistory.parseFormDate(answer(card, DATE_FIELD)))) {
                throw new IllegalArgumentException("Invalid oral PrEP dispensing date, supply or appointment");
            }
            target.addDetails(VERSION, "v1");
        } else {
            clearWindow(target);
        }

        boolean carry = oral && continuing(card);
        int estimate = prepared.getJSONObject("global").optInt(ESTIMATE);
        boolean fewer = carry && pillsLeft(answer(card, LEFT)) < estimate;
        String reason = answer(card, REASON);
        boolean other = fewer && "other".equals(reason);
        String specify = answer(card, SPECIFY);
        if (fewer && (reason == null || !REASONS.contains(reason)) || other && StringUtils.isBlank(specify)) {
            throw new IllegalArgumentException("Missing reason for fewer oral PrEP pills");
        }
        card.getObs().removeIf(obs -> (!carry && LEFT.equals(obs.getFormSubmissionField()))
                || (!fewer && REASON.equals(obs.getFormSubmissionField()))
                || (!other && SPECIFY.equals(obs.getFormSubmissionField())));
    }

    public static void clearWindow(Event event) {
        if (event != null && event.getDetails() != null) {
            event.getDetails().remove(VERSION);
        }
    }

    private static String answer(Event event, String field) {
        return PrEPSuppliedAppointment.value(PrEPSuppliedAppointment.codedAnswer(event, field));
    }
}
