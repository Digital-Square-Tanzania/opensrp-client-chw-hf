package org.smartregister.chw.hf.actionhelper.prep.utils;

import android.content.Context;

import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningInjectableRestriction.Reason;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineRestrictionEvidence;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;

public final class PrEPInitiationRestrictionNotice {
    public static final String SCREENING_NOTICE = "prep_screening_injectable_only_notice";
    private static final String SCREENING_HISTORY = "prep_screening_restriction_history";

    private PrEPInitiationRestrictionNotice() {
    }

    public static void apply(JSONObject form, Set<Reason> reasons, Context context) throws JSONException {
        if (reasons.isEmpty()) {
            return;
        }

        boolean lowClearance = reasons.contains(Reason.LOW_CLEARANCE);
        form.getJSONObject("global").put("prep_crcl_initiation_low_clearance", lowClearance);
        PrEPInitiationOralOptions.apply(form, true);
        Set<Reason> otherReasons = withoutLowClearance(reasons);
        if (otherReasons.isEmpty()) {
            return;
        }
        JSONObject notice = notice("prep_injectable_only_notice", "info",
                message(otherReasons, context, "initiation", "<br>"));

        JSONObject step = form.getJSONObject("step1");
        JSONArray fields = step.getJSONArray("fields");
        JSONArray withNotice = new JSONArray().put(notice);
        for (int i = 0; i < fields.length(); i++) {
            withNotice.put(fields.getJSONObject(i));
        }
        step.put("fields", withNotice);
    }

    /** Adds the accepted outcome to the end of the ordinary Screening form. */
    public static void appendAcceptedScreening(JSONObject form, Set<Reason> reasons, Context context)
            throws JSONException {
        Set<Reason> otherReasons = withoutLowClearance(reasons);
        if (!otherReasons.isEmpty()) {
            JSONArray fields = form.getJSONObject("step" + form.getInt("count")).getJSONArray("fields");
            fields.put(notice(SCREENING_NOTICE, "info",
                    message(otherReasons, context, "screening", "<br>")));
        }
    }

    /** Ordinary Screening can gain or lose current reasons before the edited card is saved. */
    public static void prepareScreening(JSONObject form, Set<Reason> savedReasons, JSONObject history)
            throws JSONException {
        JSONArray retained = new JSONArray();
        if (savedReasons.contains(Reason.DIABETES_TREATMENT)) {
            retained.put(Reason.DIABETES_TREATMENT.name());
        }
        // Native Form's global map contains only scalar values.
        form.put(SCREENING_HISTORY, history.put("retained", retained));
        form.getJSONObject("step1").getJSONArray("fields").put(notice(SCREENING_NOTICE, "info", ""));
    }

    /** Null denotes the legacy launch path, whose existing notice is already prepared. */
    public static Set<Reason> activeScreeningReasons(JSONObject form) {
        JSONObject history = form.optJSONObject(SCREENING_HISTORY);
        if (history == null) {
            return null;
        }
        Set<Reason> reasons = PrEPCreatinineRestrictionEvidence.screeningReasons(form, history);
        if (Reason.HYPERTENSION_TREATMENT.matches(PrEPScreeningHypertension.activeTreatment(form))) {
            reasons.add(Reason.HYPERTENSION_TREATMENT);
        }
        JSONArray retained = history.optJSONArray("retained");
        for (int index = 0; retained != null && index < retained.length(); index++) {
            if (Reason.DIABETES_TREATMENT.name().equals(retained.optString(index))) {
                reasons.add(Reason.DIABETES_TREATMENT);
            }
        }
        return reasons;
    }

    public static String acceptedScreeningMessage(Set<Reason> reasons, Context context) {
        return message(reasons, context, "screening", "\n");
    }

    public static String rejectionMessage(Set<Reason> reasons, Context context) {
        Set<Reason> otherReasons = withoutLowClearance(reasons);
        if (!reasons.contains(Reason.LOW_CLEARANCE)) {
            return acceptedScreeningMessage(otherReasons, context);
        }
        Locale locale = Locale.forLanguageTag(NativeFormLangUtils.getLanguage(context));
        String lowClearance = ResourceBundle.getBundle("prep_initiation",
                "sw".equals(locale.getLanguage()) ? locale : Locale.ROOT)
                .getString("prep_crcl_initiation_low_clearance");
        return otherReasons.isEmpty() ? lowClearance
                : lowClearance + "\n" + acceptedScreeningMessage(otherReasons, context);
    }

    private static Set<Reason> withoutLowClearance(Set<Reason> reasons) {
        if (!reasons.contains(Reason.LOW_CLEARANCE)) {
            return reasons;
        }
        Set<Reason> others = EnumSet.copyOf(reasons);
        others.remove(Reason.LOW_CLEARANCE);
        return others;
    }

    private static JSONObject notice(String key, String toasterType, String message) throws JSONException {
        return new JSONObject().put("key", key).put("type", "toaster_notes")
                .put("toaster_type", toasterType).put("text", message);
    }

    private static String message(Set<Reason> reasons, Context context, String heading, String separator) {
        Locale locale = Locale.forLanguageTag(NativeFormLangUtils.getLanguage(context));
        ResourceBundle labels = ResourceBundle.getBundle("prep_injectable_only",
                "sw".equals(locale.getLanguage()) ? locale : Locale.ROOT);
        List<String> localizedReasons = new ArrayList<>();
        for (Reason reason : Reason.values()) {
            if (reasons.contains(reason)) {
                localizedReasons.add(labels.getString(reason.name()));
            }
        }
        return labels.getString(heading) + separator + String.join(separator, localizedReasons);
    }
}
