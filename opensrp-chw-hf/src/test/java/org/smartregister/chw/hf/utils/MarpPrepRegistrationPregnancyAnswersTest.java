package org.smartregister.chw.hf.utils;

import com.google.gson.Gson;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.smartregister.chw.hf.utils.MarpPrepRegistrationReadback.PregnancyAnswers;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.util.MarpVisitProcessing.Outcome;
import org.smartregister.clientandeventmodel.Event;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_REGISTRATION;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_STRUCTURAL_SERVICE_VISIT;

public class MarpPrepRegistrationPregnancyAnswersTest {
    private static final String CLIENT = "synthetic-client";
    private static final Calendar TODAY = day(25, 8);

    @Test
    public void pregnancyYesLeavesBreastfeedingEmpty() throws Exception {
        assertAnswers("yes", null, completedDay("pregnant"), screening(25, "yes", null));
        assertAnswers("yes", null, completedDay(null), screening(25, "yes", null));
    }

    @Test
    public void breastfeedingAloneDoesNotSupplyPregnancyNo() throws Exception {
        assertAnswers(null, "yes", completedDay("breastfeeding"), null);
        assertAnswers(null, "yes", completedDay(null), screening(25, null, "yes"));
        JSONObject withEmptyPregnancy = screening(25, null, "yes");
        withEmptyPregnancy.getJSONArray("obs").put(observation(MarpPregnancyScreening.PREGNANCY_FIELD, "")
                .put("values", new JSONArray()));
        assertAnswers(null, "yes", completedDay(null), withEmptyPregnancy);
        assertAnswers("no", "yes", completedDay("breastfeeding"), screening(25, "no", "yes"));
        assertAnswers("no", "no", completedDay("not_pregnant_not_breastfeeding"), null);
    }

    @Test
    public void noCurrentAnswersOrEvidenceConflictLeavesProviderEntry() throws Exception {
        assertAnswers(null, null, completedDay(null), screening(24, "yes", null));
        assertAnswers(null, null, completedDay("pregnant"), screening(25, "no", "no"));
        assertAnswers(null, null, completedDay("breastfeeding"), screening(25, "no", "no"));
        JSONObject unrelated = screening(25, "yes", null).put("baseEntityId", "other-client");
        assertAnswers(null, null, completedDay(null), unrelated);
        List<Visit> oldDay = completedDay("pregnant");
        oldDay.forEach(card -> card.setDate(day(24, 23).getTime()));
        assertAnswers(null, null, oldDay, null);
    }

    @Test
    public void incompleteUnprocessedOrAmbiguousVisitCannotSupplyAnswers() throws Exception {
        List<Visit> cards = completedDay("pregnant");
        assertValues(null, null, MarpPrepRegistrationReadback.pregnancyAnswers(cards, CLIENT, TODAY, null,
                card -> Outcome.STALE_OR_INVALID));
        Visit wrongClient = cards.get(3);
        wrongClient.setBaseEntityId("other-client");
        assertAnswers(null, null, cards, screening(25, "yes", null));
        cards.set(3, visit(KVP_OTHER_SERVICE_VISIT, null));
        cards.add(visit(KVP_BIO_MEDICAL_SERVICE_VISIT, "pregnant"));
        assertAnswers(null, null, cards, screening(25, "yes", null));
    }

    @Test
    public void mismatchedSubmissionAndDuplicateObservationFailClosed() throws Exception {
        List<Visit> stale = completedDay("pregnant");
        stale.get(0).setFormSubmissionId("new-current-submission");
        assertThrows(JSONException.class, () -> assertAnswers(null, null, stale, null));

        List<Visit> duplicate = completedDay("pregnant");
        JSONObject body = new JSONObject(duplicate.get(0).getJson());
        body.getJSONArray("obs").put(observation(MarpPregnancyStatus.FIELD, "breastfeeding"));
        duplicate.get(0).setJson(body.toString());
        assertThrows(JSONException.class, () -> assertAnswers(null, null, duplicate, null));
    }

    private static void assertAnswers(String pregnancy, String breastfeeding, List<Visit> cards,
                                      JSONObject screening) throws JSONException {
        assertValues(pregnancy, breastfeeding, MarpPrepRegistrationReadback.pregnancyAnswers(
                cards, CLIENT, TODAY, screening, card -> Outcome.LOCAL_SUCCESS));
    }

    private static void assertValues(String pregnancy, String breastfeeding, PregnancyAnswers actual) {
        assertEquals(pregnancy, actual.pregnancy);
        assertEquals(breastfeeding, actual.breastfeeding);
    }

    private static List<Visit> completedDay(String status) throws JSONException {
        List<Visit> cards = new ArrayList<>();
        cards.add(visit(KVP_BIO_MEDICAL_SERVICE_VISIT, status));
        cards.add(visit(KVP_BEHAVIORAL_SERVICE_VISIT, null));
        cards.add(visit(KVP_STRUCTURAL_SERVICE_VISIT, null));
        cards.add(visit(KVP_OTHER_SERVICE_VISIT, null));
        return cards;
    }

    private static Visit visit(String type, String status) throws JSONException {
        Visit visit = new Visit();
        visit.setVisitType(type);
        visit.setVisitId("visit-" + type);
        visit.setBaseEntityId(CLIENT);
        visit.setFormSubmissionId("submission-" + type);
        visit.setDate(TODAY.getTime());
        visit.setProcessed(true);
        JSONArray obs = new JSONArray();
        if (status != null) {
            obs.put(observation(MarpPregnancyStatus.FIELD, status));
        }
        visit.setJson(new JSONObject().put("baseEntityId", CLIENT).put("eventType", type)
                .put("formSubmissionId", visit.getFormSubmissionId()).put("obs", obs).toString());
        return visit;
    }

    private static JSONObject screening(int day, String pregnancy, String breastfeeding) throws JSONException {
        Event event = new Event();
        event.setEventDate(day(day, 1).getTime());
        JSONObject body = new JSONObject(new Gson().toJson(event));
        JSONArray obs = new JSONArray();
        if (pregnancy != null) {
            obs.put(observation(MarpPregnancyScreening.PREGNANCY_FIELD, pregnancy));
        }
        if (breastfeeding != null) {
            obs.put(observation(MarpPregnancyScreening.BREASTFEEDING_FIELD, breastfeeding));
        }
        return body.put("baseEntityId", CLIENT).put("eventType", KVP_REGISTRATION).put("obs", obs);
    }

    private static JSONObject observation(String key, String value) throws JSONException {
        return new JSONObject().put("fieldCode", key).put("formSubmissionField", key)
                .put("values", new JSONArray().put(value));
    }

    private static Calendar day(int date, int hour) {
        Calendar day = Calendar.getInstance(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
        day.clear();
        day.set(2026, Calendar.NOVEMBER, date, hour, 0);
        return day;
    }
}
