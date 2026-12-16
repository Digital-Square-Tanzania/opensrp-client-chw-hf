package org.smartregister.chw.hf.actionhelper.prep.utils;

import android.content.Context;

import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningInjectableRestriction.Reason;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineRestrictionEvidence;

import java.util.ArrayList;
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
        boolean low = reasons.contains(Reason.LOW_CLEARANCE);
        JSONObject global = form.getJSONObject("global");
        global.put("prep_crcl_initiation_low_clearance", low);
        if (!low) {
            String message = message(reasons, context, "<br>");
            if (!message.isEmpty()) {
                global.put("prep_treatment_advice", true);
                JSONArray fields = form.getJSONObject("step2").getJSONArray("fields");
                org.smartregister.util.JsonFormUtils.getFieldJSONObject(fields, "prep_treatment_notice")
                        .put("text", message);
            }
            return;
        }
        PrEPInitiationOralOptions.apply(form, true);
        JSONObject notice = notice("prep_injectable_only_notice", "warning", rejectionMessage(reasons, context));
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
        String advice = message(reasons, context, "<br>");
        if (!advice.isEmpty()) {
            JSONArray fields = form.getJSONObject("step" + form.getInt("count")).getJSONArray("fields");
            fields.put(notice(SCREENING_NOTICE, "warning", advice));
        }
    }

    /** Ordinary Screening can gain or lose current reasons before the edited card is saved. */
    public static void prepareScreening(JSONObject form, Set<Reason> savedReasons, JSONObject history)
            throws JSONException {
        JSONArray retained = new JSONArray();
        if (savedReasons.contains(Reason.DIABETES_TREATMENT)
                && PrEPScreeningDiabetes.treatmentHiddenByHistory(form)) {
            retained.put(Reason.DIABETES_TREATMENT.name());
        }
        // Native Form's global map contains only scalar values.
        form.put(SCREENING_HISTORY, history.put("retained", retained));
        form.getJSONObject("step1").getJSONArray("fields").put(notice(SCREENING_NOTICE, "warning", ""));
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
        return message(reasons, context, "\n");
    }

    public static String rejectionMessage(Set<Reason> reasons, Context context) {
        return acceptedScreeningMessage(reasons, context);
    }

    private static JSONObject notice(String key, String toasterType, String message) throws JSONException {
        return new JSONObject().put("key", key).put("type", "toaster_notes")
                .put("toaster_type", toasterType).put("text", message);
    }

    private static String message(Set<Reason> reasons, Context context, String separator) {
        Locale locale = Locale.forLanguageTag(NativeFormLangUtils.getLanguage(context));
        ResourceBundle labels = ResourceBundle.getBundle("prep_initiation",
                "sw".equals(locale.getLanguage()) ? locale : Locale.ROOT);
        if (reasons.contains(Reason.LOW_CLEARANCE)) {
            return labels.getString("prep_crcl_initiation_low_clearance");
        }
        String suffix = reasons.contains(Reason.VALID_CLEARANCE) ? "_link" : "_check";
        List<String> lines = new ArrayList<>();
        if (reasons.contains(Reason.DIABETES_TREATMENT)) {
            lines.add(labels.getString("prep_diabetes" + suffix));
        }
        if (reasons.contains(Reason.HYPERTENSION_TREATMENT)) {
            lines.add(labels.getString("prep_bp" + suffix));
        }
        return String.join(separator, lines);
    }
}
