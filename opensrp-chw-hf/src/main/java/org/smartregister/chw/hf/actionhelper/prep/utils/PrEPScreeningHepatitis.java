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
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.util.PrEPMarpHepatitis;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.util.JsonFormUtils;

import java.util.Calendar;
import java.util.List;
import java.util.Map;

public final class PrEPScreeningHepatitis {
    private PrEPScreeningHepatitis() {
    }

    public static void prefill(JSONObject form, SQLiteDatabase db, Visit sourceVisit, Event source, Event saved,
                               Map<String, List<VisitDetail>> details, Calendar day, String clientId)
            throws JSONException {
        JSONObject global = form.getJSONObject("global");
        JSONArray fields = form.getJSONObject(STEP1).getJSONArray(FIELDS);
        for (String virus : new String[]{"hbv", "hcv"}) {
            String type = resultType(virus);
            String linkKey = PrEPMarpHepatitis.key(type);
            boolean hasSavedLink = restoreSavedLink(form, saved, linkKey);
            if (source == null || global.optBoolean("pending_" + virus)) {
                continue;
            }

            String tested = PrEPCarriedAnswers.answer(source, type + "_testing");
            String resultGiven = PrEPCarriedAnswers.answer(source, type + "_result_given");
            String result = PrEPCarriedAnswers.answer(source, type + "_result");
            result = validResultOrEmpty(result);
            PrEPMarpHepatitis.Source specimen = null;
            if ("yes".equals(tested)) {
                specimen = exactSourceSpecimen(db, sourceVisit, clientId, type, day);
                // A verified result entered on the exact waiting specimen can complete the panel.
                if (!"yes".equals(resultGiven) && specimen != null && isResult(specimen.result)) {
                    resultGiven = "yes";
                    result = specimen.result;
                }
            } else if ("no".equals(tested)) {
                resultGiven = "";
            } else {
                continue;
            }

            resultGiven = normalizedResultGiven(resultGiven);
            if (!"yes".equals(resultGiven)) {
                result = "";
            }
            if (wouldClearSavedResult(saved, virus, tested, resultGiven, result)) {
                continue;
            }
            String revision = sourceRevision(source, specimen);
            String[] keys = keys(virus);
            boolean filled = PrEPCarriedAnswers.offer(form, fields, saved, details, revision,
                    keys, new String[]{tested, resultGiven, result}, hasSavedLink);
            if (!filled) {
                continue;
            }
            applyCarriedLink(form, global, virus, linkKey, resultGiven, result, specimen);
        }
    }

    private static boolean restoreSavedLink(JSONObject form, Event saved, String linkKey) throws JSONException {
        String existingLink = PrEPCarriedAnswers.detail(saved, linkKey);
        if (!existingLink.isEmpty()) {
            form.put(linkKey, existingLink);
        }
        return !existingLink.isEmpty();
    }

    private static String sourceRevision(Event source, PrEPMarpHepatitis.Source specimen) {
        String revision = source.getFormSubmissionId();
        if (specimen != null) {
            revision += ":" + specimen.revision;
        }
        return revision;
    }

    private static PrEPMarpHepatitis.Source exactSourceSpecimen(SQLiteDatabase db, Visit sourceVisit,
                                                                String clientId, String type, Calendar day) {
        PrEPMarpHepatitis.Source specimen = PrEPMarpHepatitis.sameDay(db, clientId, type,
                day.getTime(), day.getTimeZone());
        return specimen == null || specimen.rowId.equals(sourceVisit.getVisitId() + "-" + type) ? specimen : null;
    }

    private static String normalizedResultGiven(String resultGiven) {
        return "yes".equals(resultGiven) || "no".equals(resultGiven) ? resultGiven : "";
    }

    private static boolean wouldClearSavedResult(Event saved, String virus, String tested, String resultGiven,
                                                  String result) {
        // An incomplete upstream edit cannot clear a result already saved in Screening.
        return "yes".equals(tested) && (resultGiven.isEmpty() || "yes".equals(resultGiven) && result.isEmpty())
                && !PrEPCarriedAnswers.answer(saved, virus + "_result_given").isEmpty();
    }

    private static void applyCarriedLink(JSONObject form, JSONObject global, String virus, String linkKey,
                                         String resultGiven, String result, PrEPMarpHepatitis.Source specimen)
            throws JSONException {
        global.put("should_record_" + virus + "_tests", true);
        form.remove(linkKey);
        if (specimen != null && ("no".equals(resultGiven)
                || ("yes".equals(resultGiven) && specimen.result.equals(result)))) {
            form.put(linkKey, specimen.link());
        }
    }

    public static void retainCarriedAnswers(Event target, Event savedCard, JSONObject prepared) {
        for (String virus : new String[]{"hbv", "hcv"}) {
            String[] keys = keys(virus);
            if (!PrEPCarriedAnswers.hasSuggestion(prepared, keys[0])) {
                continue;
            }

            String linkKey = PrEPMarpHepatitis.key(resultType(virus));
            boolean adopted = PrEPCarriedAnswers.retain(target, savedCard, prepared, keys);
            if (adopted && "yes".equals(PrEPCarriedAnswers.answer(savedCard, keys[0]))) {
                String link = prepared.optString(linkKey);
                if (link.isEmpty()) {
                    // With no verified MARP specimen, the library would create a second specimen
                    // for an answer carried from MARP. Wait for the exact projection before saving it.
                    throw new IllegalStateException("The carried MARP hepatitis specimen is not available");
                }
                target.addDetails(linkKey, link);
            } else if (target.getDetails() != null) {
                target.getDetails().remove(linkKey);
            }
        }
    }

    private static String validResultOrEmpty(String result) {
        return isResult(result) ? result : "";
    }

    private static boolean isResult(String value) {
        return "positive".equals(value) || "negative".equals(value);
    }

    private static String[] keys(String virus) {
        return new String[]{"tested_" + virus, virus + "_result_given", virus + "_results"};
    }

    /** Accept provenance only from the exact prepared card held by the visit activity. */
    public static void clearScreeningLinks(Event visit) {
        if (visit.getDetails() != null) {
            for (String virus : new String[]{"hbv", "hcv"}) {
                visit.getDetails().remove(PrEPMarpHepatitis.key(resultType(virus)));
            }
        }
    }

    public static void retainLinks(Event visit, Event savedCard, JSONObject prepared, JSONObject saved) {
        for (String virus : new String[]{"hbv", "hcv"}) {
            if (PrEPCarriedAnswers.hasSuggestion(prepared, "tested_" + virus)) {
                continue; // The ordinary launch has explicit carry-over provenance.
            }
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
            requireUnchangedLinkedResult(virus, prepared, saved, testedKey);
            if (StringUtils.isBlank(existing)) {
                visit.addDetails(key, selected);
            }
        }
    }

    private static void requireUnchangedLinkedResult(String virus, JSONObject prepared, JSONObject saved,
                                                     String testedKey) {
        String returnedKey = virus + "_result_given";
        if (!sameAnswer(prepared, saved, testedKey) || !sameAnswer(prepared, saved, returnedKey)
                || ("yes".equals(CoreJsonFormUtils.getValue(prepared, returnedKey))
                && !sameAnswer(prepared, saved, virus + "_results"))) {
            throw new IllegalStateException("A linked MARP specimen cannot be changed from PrEP Screening");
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
