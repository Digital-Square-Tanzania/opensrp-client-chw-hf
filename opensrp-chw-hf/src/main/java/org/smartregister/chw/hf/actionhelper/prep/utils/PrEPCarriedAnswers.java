package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Uses stable codes to distinguish a saved suggestion from a provider's own answer. */
public final class PrEPCarriedAnswers {
    private PrEPCarriedAnswers() {
    }

    public static String answer(Event event, String key) {
        if (event == null || event.getObs() == null) {
            return "";
        }
        Obs selected = null;
        for (Obs obs : event.getObs()) {
            if (obs != null && (key.equals(obs.getFormSubmissionField()) || key.equals(obs.getFieldCode()))) {
                if (selected != null) {
                    return "";
                }
                selected = obs;
            }
        }
        if (selected == null || selected.getValues() == null || selected.getValues().size() != 1
                || !(selected.getValues().get(0) instanceof String)) {
            return "";
        }
        return (String) selected.getValues().get(0);
    }

    public static String detail(Event event, String key) {
        return event == null || event.getDetails() == null
                ? "" : StringUtils.defaultString(event.getDetails().get(key));
    }

    public static boolean offer(JSONObject form, JSONArray fields, Event saved, Map<String, List<VisitDetail>> details,
                                String source, String[] keys, String[] answers, boolean existingLink)
            throws JSONException {
        String marker = marker(keys[0]);
        JSONArray values = codes(saved, keys);
        String previous = detail(saved, marker);
        boolean recorded = Arrays.stream(keys).anyMatch(key -> StringUtils.isNotBlank(answer(saved, key))
                || details != null && details.getOrDefault(key, List.of()).stream()
                .anyMatch(row -> StringUtils.isNotBlank(row.getDetails())));
        // An old link is evidence that the previous Screening panel came from MARP.
        // Without a marker or a link, even a legacy explicit No belongs to the provider.
        if (recorded && !(previous.endsWith("\n" + values) || existingLink)) {
            return false;
        }
        for (int i = 0; i < keys.length; i++) {
            JSONObject field = getFieldJSONObject(fields, keys[i]);
            if (field == null || !recorded && StringUtils.isNotBlank(field.optString("value"))) {
                return false;
            }
        }
        for (int i = 0; i < keys.length; i++) {
            getFieldJSONObject(fields, keys[i]).put("value", answers[i]);
        }
        form.put(marker, source + "\n" + new JSONArray(Arrays.asList(answers)));
        return true;
    }

    public static boolean hasSuggestion(JSONObject form, String key) {
        return form.has(marker(key));
    }

    /** Uses the prepared card and the converted observations, never metadata from the form result. */
    public static boolean retain(Event target, Event card, JSONObject prepared, String... keys) {
        String marker = marker(keys[0]);
        String offered = prepared.optString(marker);
        if (offered.isEmpty()) {
            return false;
        }
        if (offered.endsWith("\n" + codes(card, keys))) {
            target.addDetails(marker, offered);
            return true;
        }
        if (target.getDetails() != null) {
            target.getDetails().remove(marker);
        }
        return false;
    }

    private static JSONArray codes(Event event, String[] keys) {
        JSONArray values = new JSONArray();
        for (String key : keys) {
            values.put(answer(event, key));
        }
        return values;
    }

    private static String marker(String field) {
        return "kituoniPrepCarried_" + field;
    }
}
