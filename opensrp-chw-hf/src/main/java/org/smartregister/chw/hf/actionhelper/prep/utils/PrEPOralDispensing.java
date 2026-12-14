package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.DAYS;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.DRUG;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.PILLS;

import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.clientandeventmodel.Event;

public final class PrEPOralDispensing {
    public static final String ROUTE = "prep_preferred_type";
    public static final String CONFIRMATION = "prep_oral_weekend_or_holiday";
    public static final int STANDARD_DAYS = 180;
    public static final int MAXIMUM_DAYS = 187;
    public static final String PILLS_OVERRIDDEN = "kituoniPrepOralPillsOverridden";
    private static final String ORAL = "oral_prep";

    private PrEPOralDispensing() {
    }

    public static boolean applies(String route, String drug, String stockOut) {
        return ORAL.equals(route) && "tdf_ftc".equals(drug) && !"yes".equals(stockOut);
    }

    public static boolean needsConfirmation(int days) {
        return days > STANDARD_DAYS && days <= MAXIMUM_DAYS;
    }

    public static int count(CharSequence input) {
        if (input == null || !input.toString().matches("[0-9]+")) {
            return 0;
        }
        try {
            return Integer.parseInt(input.toString());
        } catch (NumberFormatException tooLarge) {
            return Integer.MAX_VALUE;
        }
    }

    public static void restoreOverride(JSONObject form, Event saved) throws JSONException {
        if (!PrEPDispensing.isDispensing(saved) || !applies(PrEPDispensing.value(saved, ROUTE),
                PrEPDispensing.value(saved, DRUG), PrEPDispensing.value(saved, PrEPLenStockOut.STOCK))) {
            return;
        }
        String recorded = saved.getDetails() == null ? null : saved.getDetails().get(PILLS_OVERRIDDEN);
        int pills = count(PrEPDispensing.value(saved, PILLS));
        int days = count(PrEPDispensing.value(saved, DAYS));
        // Preserve a distinct pill count on older drafts that predate the override marker.
        form.getJSONObject("global").put(PILLS_OVERRIDDEN, recorded == null ? pills > 0 && pills != days : "true".equals(recorded));
    }

    public static void prepareSave(Event target, Event card, JSONObject returned) throws JSONException {
        int days = count(PrEPDispensing.value(card, DAYS));
        boolean oral = PrEPDispensing.isDispensing(card) && applies(PrEPDispensing.value(card, ROUTE),
                PrEPDispensing.value(card, DRUG), PrEPDispensing.value(card, PrEPLenStockOut.STOCK));
        if (oral) {
            int pills = count(PrEPDispensing.value(card, PILLS));
            if (days < 1 || days > MAXIMUM_DAYS || pills < days
                    || needsConfirmation(days) && !"yes".equals(PrEPDispensing.value(card, CONFIRMATION))) {
                throw new IllegalArgumentException("Invalid oral PrEP dispensing answers");
            }
            target.addDetails(PILLS_OVERRIDDEN, Boolean.toString(returned.getJSONObject("global")
                    .optBoolean(PILLS_OVERRIDDEN)));
        } else if (target.getDetails() != null) {
            target.getDetails().remove(PILLS_OVERRIDDEN);
        }
        if (!oral || !needsConfirmation(days)) {
            card.getObs().removeIf(obs -> CONFIRMATION.equals(obs.getFormSubmissionField()));
        }
    }
}
