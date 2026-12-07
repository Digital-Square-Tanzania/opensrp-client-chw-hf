package org.smartregister.chw.hf.actionhelper.prep;

import android.content.Context;

import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningInjectableRestriction.Reason;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;

public final class PrEPInitiationRestrictionNotice {
    public static final String SCREENING_NOTICE = "prep_screening_injectable_only_notice";

    private PrEPInitiationRestrictionNotice() {
    }

    public static void apply(JSONObject form, Set<Reason> reasons, Context context) throws JSONException {
        if (reasons.isEmpty()) {
            return;
        }

        JSONObject notice = notice("prep_injectable_only_notice", "warning",
                message(reasons, context, "initiation", "<br>"));

        PrEPInitiationOralOptions.apply(form, true);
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
        if (!reasons.isEmpty()) {
            JSONArray fields = form.getJSONObject("step" + form.getInt("count")).getJSONArray("fields");
            fields.put(notice(SCREENING_NOTICE, "info",
                    message(reasons, context, "screening", "<br>")));
        }
    }

    public static String acceptedScreeningMessage(Set<Reason> reasons, Context context) {
        return message(reasons, context, "screening", "\n");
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
