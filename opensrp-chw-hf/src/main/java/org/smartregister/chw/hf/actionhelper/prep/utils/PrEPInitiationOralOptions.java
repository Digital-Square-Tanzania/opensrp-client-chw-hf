package org.smartregister.chw.hf.actionhelper.prep.utils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class PrEPInitiationOralOptions {
    private PrEPInitiationOralOptions() {
    }

    /** Filters a fresh ordinary Initiation form in place using the verified Screening restriction. */
    static void apply(JSONObject form, boolean injectableOnly) throws JSONException {
        if (!injectableOnly) {
            return;
        }
        boolean lowClearance = form.getJSONObject("global").optBoolean("prep_crcl_initiation_low_clearance");
        JSONArray fields = form.getJSONObject("step2").getJSONArray("fields");
        for (int i = 0; i < fields.length(); i++) {
            JSONObject field = fields.getJSONObject(i);
            String key = field.getString("key");
            if ("prep_preferred_type".equals(key)) {
                removeChoice(field, "oral_prep");
                if (lowClearance) {
                    removeChoice(field, "other");
                }
            } else if ("prep_drug_offered".equals(key)) {
                removeChoice(field, "tdf_ftc");
            }
        }
    }

    private static void removeChoice(JSONObject field, String code) throws JSONException {
        JSONArray options = field.getJSONArray("options");
        for (int i = options.length() - 1; i >= 0; i--) {
            if (code.equals(options.getJSONObject(i).getString("key"))) {
                options.remove(i);
            }
        }
        if (code.equals(field.optString("value"))) {
            field.remove("value");
        }
    }
}
