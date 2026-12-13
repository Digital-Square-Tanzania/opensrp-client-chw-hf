package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.util.JsonFormUtils.FIELDS;
import static org.smartregister.util.JsonFormUtils.STEP1;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.core.utils.CoreJsonFormUtils;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.util.PrEPMarpHepatitis;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.util.JsonFormUtils;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

public final class PrEPScreeningHepatitis {
    private PrEPScreeningHepatitis() {
    }

    public static void prefill(JSONObject form, SQLiteDatabase db, String clientId, Map<String, List<VisitDetail>> saved,
                        Date now, TimeZone zone) throws JSONException {
        JSONObject global = form.getJSONObject("global");
        JSONArray fields = form.getJSONObject(STEP1).getJSONArray(FIELDS);
        for (String virus : new String[]{"hbv", "hcv"}) {
            String testedKey = "tested_" + virus;
            if ((saved != null && saved.containsKey(testedKey))
                    || !global.optBoolean("should_record_" + virus + "_tests")) {
                continue;
            }
            String type = resultType(virus);
            PrEPMarpHepatitis.Source source = PrEPMarpHepatitis.sameDay(db, clientId, type, now, zone);
            if (source != null) {
                boolean returned = StringUtils.isNotBlank(source.result);
                JsonFormUtils.getFieldJSONObject(fields, testedKey).put("value", "yes");
                JsonFormUtils.getFieldJSONObject(fields, virus + "_result_given").put("value", returned ? "yes" : "no");
                JsonFormUtils.getFieldJSONObject(fields, virus + "_results")
                        .put("value", returned ? source.result : "");
                form.put(PrEPMarpHepatitis.key(type), source.link());
            }
        }
    }

    /** Accept provenance only from the exact prepared card held by the visit activity. */
    public static void retainLinks(Event visit, Event savedCard, JSONObject prepared, JSONObject saved) {
        for (String virus : new String[]{"hbv", "hcv"}) {
            String key = PrEPMarpHepatitis.key(resultType(virus));
            String existing = visit.getDetails() == null ? null : visit.getDetails().get(key);
            String selected = prepared.optString(key);
            if (StringUtils.isBlank(existing) && StringUtils.isBlank(selected)) {
                continue;
            }
            String testedKey = "tested_" + virus;
            // A hidden, previously unsaved panel produces no screening answer.
            if (StringUtils.isBlank(existing) && !hasAnswer(savedCard, testedKey)) {
                continue;
            }
            String returnedKey = virus + "_result_given";
            if (!sameAnswer(prepared, saved, testedKey) || !sameAnswer(prepared, saved, returnedKey)
                    || ("yes".equals(CoreJsonFormUtils.getValue(prepared, returnedKey))
                    && !sameAnswer(prepared, saved, virus + "_results"))) {
                throw new IllegalStateException("A linked MARP specimen cannot be changed from PrEP Screening");
            }
            if (StringUtils.isBlank(existing)) {
                visit.addDetails(key, selected);
            }
        }
    }

    private static boolean hasAnswer(Event card, String key) {
        return card.getObs() != null && card.getObs().stream().anyMatch(obs -> key.equals(obs.getFormSubmissionField())
                && obs.getValues() != null && obs.getValues().stream()
                .anyMatch(value -> value != null && StringUtils.isNotBlank(value.toString())));
    }

    private static boolean sameAnswer(JSONObject prepared, JSONObject saved, String key) {
        return StringUtils.equals(CoreJsonFormUtils.getValue(prepared, key), CoreJsonFormUtils.getValue(saved, key));
    }

    private static String resultType(String virus) {
        return "hbv".equals(virus) ? PrepTestResults.HBV : PrepTestResults.HCV;
    }
}
