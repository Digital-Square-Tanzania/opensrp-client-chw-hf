package org.smartregister.chw.hf.interactor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.smartregister.chw.hf.utils.MarpEnrollmentDate.observation;
import static org.smartregister.chw.hf.utils.MarpPregnancyStatus.FIELD;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.util.JsonFormUtils.VALUE;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.JsonFormUtils;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.PropertyResourceBundle;
import java.util.TimeZone;

public class PrEPVisitTypePrefillTest {
    private static final String CLIENT = "fixture-client";
    private static final String NOTE = "marp_prefill_prompt";
    // UTC dates differ. Both timestamps fall on 26 November on the device.
    private static final Date NOW = date("2026-11-26T09:00:00Z");
    private static final Date TODAY = date("2026-11-25T21:05:00Z");
    private static final Date YESTERDAY = date("2026-11-25T20:55:00Z");

    @Test
    public void mapsBothSitesAndAllThreeStoredPregnancyAnswers() throws Exception {
        String[] statuses = {"pregnant", "breastfeeding", "not_pregnant_not_breastfeeding"};
        for (String sourceSite : Arrays.asList("community", "facility")) {
            for (String status : statuses) {
                Visit source = biomedical(sourceSite, status, TODAY);
                assertEquals(sourceSite, source.getVisitDetails().get("testing_site").get(0).getDetails());
                assertEquals(status, source.getVisitDetails().get(FIELD).get(0).getDetails());
                source.setProcessed("facility".equals(sourceSite));
                JSONObject step = step("prep_visit_type");
                apply(step, null, null, source);
                assertEquals("community".equals(sourceSite) ? "community_outreach" : "facility",
                        field(step, "place").getString(VALUE));
                assertEquals(status, field(step, FIELD).getString(VALUE));
                assertEquals(NOTE, fields(step).getJSONObject(0).getString("key"));
                assertFalse(field(step, "visit_type").has(VALUE));
            }
        }
    }

    @Test
    public void ignoresMissingCrossDayCrossClientAndWrongEncounterSources() throws Exception {
        assertEmpty(stepAfter());

        Visit earlier = biomedical("community", "pregnant", YESTERDAY);
        earlier.setUpdatedAt(NOW);
        earlier.setCreatedAt(NOW);
        earlier.setProcessed(true);
        assertEmpty(stepAfter(earlier));

        Visit otherClient = biomedical("community", "pregnant", TODAY);
        otherClient.setBaseEntityId("other-client");
        assertEmpty(stepAfter(otherClient));
        Visit otherEncounter = biomedical("community", "pregnant", TODAY);
        otherEncounter.setVisitType(PrEP_FOLLOWUP_VISIT);
        assertEmpty(stepAfter(otherEncounter));
    }

    @Test
    public void rejectsUnsubmittedMismatchedAndAmbiguousBiomedicalRows() throws Exception {
        Visit unsubmitted = biomedical("community", "pregnant", TODAY);
        unsubmitted.setFormSubmissionId(null);
        assertEmpty(stepAfter(unsubmitted));

        Visit changed = biomedical("community", "pregnant", TODAY);
        changed.setFormSubmissionId("other-submission");
        assertEmpty(stepAfter(changed));

        Visit first = biomedical("facility", "pregnant", TODAY);
        Visit second = biomedical("community", "breastfeeding", TODAY);
        second.setVisitId("other-visit");
        assertEmpty(stepAfter(first, second));
    }

    @Test
    public void ignoresUnknownCodesAndDoesNotRecreateAnExcludedPregnancyField() throws Exception {
        Event legacy = event(KVP_BIO_MEDICAL_SERVICE_VISIT, TODAY);
        legacy.addObs(observationWithCode("testing_site", "outside"));
        legacy.addObs(observationWithCode(FIELD, "unknown"));
        assertEmpty(stepAfter(NCUtil.eventToVisit(legacy, "legacy-visit")));

        JSONObject step = step("prep_visit_type");
        fields(step).remove(2); // The interactor removes this field for male and unknown sex.
        apply(step, null, null, biomedical(null, "pregnant", TODAY));
        assertNull(field(step, FIELD));
        assertNull(field(step, NOTE));

        apply(step, null, null, biomedical("facility", "pregnant", TODAY));
        assertNull(field(step, FIELD));
        assertEquals("facility", field(step, "place").getString(VALUE));
        assertEquals(NOTE, fields(step).getJSONObject(0).getString("key"));
    }

    @Test
    public void pregnancyAloneShowsTheApprovedTopPromptInBothLocales() throws Exception {
        JSONObject form = form("prep_visit_type");
        JSONObject step = form.getJSONObject("step1");
        apply(step, null, null, biomedical(null, "breastfeeding", TODAY));
        assertFalse(field(step, "place").has(VALUE));
        assertEquals("breastfeeding", field(step, FIELD).getString(VALUE));
        assertEquals("Some answers were filled in from information already recorded. Check them and change if needed.",
                translatedPrompt(form, "prep_visit_type.properties"));
        assertEquals("Baadhi ya majibu yamejazwa kutoka taarifa zilizokwisha rekodiwa. Yahakiki na ubadilishe kama inahitajika.",
                translatedPrompt(form, "prep_visit_type_sw.properties"));
    }

    @Test
    public void retainedPrEPDetailsWinAndOnlyTheMissingFieldIsFilled() throws Exception {
        Visit source = biomedical("community", "pregnant", TODAY);
        JSONObject form = form("prep_visit_type");
        JSONObject step = form.getJSONObject("step1");
        VisitDetail retained = new VisitDetail();
        retained.setDetails("facility");
        Map<String, List<VisitDetail>> details = Collections.singletonMap("place",
                Collections.singletonList(retained));
        apply(step, details, null, source);
        KvpJsonFormUtils.populateForm(form, details);
        assertEquals("facility", field(step, "place").getString(VALUE));
        assertEquals("pregnant", field(step, FIELD).getString(VALUE));
        assertEquals(NOTE, fields(step).getJSONObject(0).getString("key"));
    }

    @Test
    public void retainedEventAndPreparedAnswersSuppressSuggestionsEvenWithoutDetailRows() throws Exception {
        JSONObject step = step("prep_visit_type");
        Event prep = event(PrEP_FOLLOWUP_VISIT, TODAY);
        addRadio(prep, step, "place", "facility");
        field(step, "place").remove(VALUE);
        field(step, FIELD).put(VALUE, "breastfeeding");
        Visit draft = NCUtil.eventToVisit(prep, "retained-prep");
        apply(step, null, draft, biomedical("community", "pregnant", TODAY));
        assertFalse(field(step, "place").has(VALUE));
        assertEquals("breastfeeding", field(step, FIELD).getString(VALUE));
        assertNull(field(step, NOTE));
    }

    @Test
    public void preparationOnlyReadsAndCardConversionUsesTheEditedAnswers() throws Exception {
        Visit source = biomedical("community", "pregnant", TODAY);
        String savedSource = source.getJson();
        JSONObject step = step("prep_visit_type");
        VisitRepository repository = repository(source);
        PrEPVisitTypePrefill.apply(new JSONObject().put("step1", step), null, null, CLIENT, today(), repository);
        verify(repository, org.mockito.Mockito.times(2)).getVisits(CLIENT, KVP_BIO_MEDICAL_SERVICE_VISIT);
        assertEquals(savedSource, source.getJson());

        field(step, "place").put(VALUE, "facility");
        field(step, FIELD).put(VALUE, "breastfeeding");
        field(step, "visit_type").put(VALUE, "returning_client");
        Event card = event(PrEP_FOLLOWUP_VISIT, NOW);
        for (int i = 0; i < fields(step).length(); i++) {
            JsonFormUtils.addObservation(card, fields(step).getJSONObject(i));
        }
        assertEquals("facility", observation(card, "place"));
        assertEquals("breastfeeding", observation(card, FIELD));
        assertEquals("returning_client", observation(card, "visit_type"));
        assertEquals("", observation(card, NOTE));
        Visit converted = NCUtil.eventToVisit(card, "saved-prep");
        assertEquals("facility", converted.getVisitDetails().get("place").get(0).getDetails());
        assertEquals("breastfeeding", converted.getVisitDetails().get(FIELD).get(0).getDetails());
        assertFalse(converted.getVisitDetails().containsKey(NOTE));
    }

    @Test
    public void refreshesACarriedPregnancyButKeepsAProviderOverride() throws Exception {
        JSONObject first = form("prep_visit_type");
        PrEPVisitTypePrefill.apply(first, null, null, CLIENT, today(),
                repository(biomedical(null, "pregnant", TODAY)));
        Event saved = event(PrEP_FOLLOWUP_VISIT, NOW);
        saved.addObs(observationWithCode(FIELD, "pregnant"));
        org.smartregister.chw.hf.actionhelper.prep.utils.PrEPCarriedAnswers.retain(saved, saved, first, FIELD);
        Visit revision = biomedical(null, "not_pregnant_not_breastfeeding", TODAY);
        JSONObject reopened = form("prep_visit_type");
        PrEPVisitTypePrefill.apply(reopened, null, saved, CLIENT, today(), repository(revision));
        assertEquals("not_pregnant_not_breastfeeding", field(reopened.getJSONObject("step1"), FIELD).getString(VALUE));

        // Save a different valid option from the prepared suggestion.
        saved.getObs().clear();
        saved.addObs(observationWithCode(FIELD, "breastfeeding"));
        org.smartregister.chw.hf.actionhelper.prep.utils.PrEPCarriedAnswers.retain(saved, saved, reopened, FIELD);
        JSONObject afterOverride = form("prep_visit_type");
        JSONObject step = afterOverride.getJSONObject("step1");
        field(step, FIELD).put(VALUE, "breastfeeding");
        PrEPVisitTypePrefill.apply(afterOverride, null, saved, CLIENT, today(), repository(revision));
        assertEquals("breastfeeding", field(step, FIELD).getString(VALUE));
        assertNull(field(step, NOTE));
    }

    @Test
    public void issue405PreviousRegistrationIsNeverAPregnancySource() throws Exception {
        Event registration = event("PrEP Registration", YESTERDAY);
        registration.addObs(observationWithCode("is_the_client_pregnant", "no"));
        registration.addObs(observationWithCode("is_the_client_breast_feeding", "no"));
        VisitRepository visits = repository();
        var db = mock(net.zetetic.database.sqlcipher.SQLiteDatabase.class);
        when(visits.getReadableDatabase()).thenReturn(db);
        registration.setEventType(org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_REGISTRATION);
        registration.addObs(observationWithCode("agreed_to_use_prep", "yes"));
        var rows = mock(android.database.Cursor.class);
        when(db.rawQuery(org.mockito.Mockito.anyString(), org.mockito.Mockito.any(String[].class))).thenReturn(rows);
        when(rows.moveToFirst()).thenReturn(true);
        when(rows.getString(0)).thenReturn(new com.google.gson.Gson().toJson(registration));
        when(rows.getString(1)).thenReturn(registration.getFormSubmissionId());
        when(rows.getString(2)).thenReturn(YESTERDAY.toString());
        JSONObject form = form("prep_visit_type");
        PrEPVisitTypePrefill.apply(form, null, null, CLIENT, today(), visits);
        assertEmpty(form.getJSONObject("step1"));
    }

    @Test
    public void initiationReadsVisitTypeCodes() throws Exception {
        String status = "not_pregnant_not_breastfeeding";
        Event visit = event(PrEP_FOLLOWUP_VISIT, NOW);
        visit.addObs(observationWithCode(FIELD, status));
        JSONObject initiation = form("prep_initiation");
        PrEPVisitTypePrefill.prepareInitiation(initiation, visit);
        assertEquals(status, initiation.getJSONObject("global").getString("prep_visit_type_pregnancy"));
        assertFalse(field(initiation.getJSONObject("step1"), "pregnancy_breast_feeding_status").has(VALUE));
    }

    @Test
    public void issue368UsesOnlyTheSelectedVisitTypeAnswer() throws Exception {
        String legacy = "pregnancy_breast_feeding_status";
        JSONObject initiation = form("prep_initiation");
        for (String answer : List.of("pregnant", "breastfeeding", "not_pregnant_not_breastfeeding", "unknown", "")) {
            Event visit = event(PrEP_FOLLOWUP_VISIT, NOW);
            visit.addObs(observationWithCode(legacy, "none"));
            if (!answer.isEmpty()) {
                visit.addObs(observationWithCode(FIELD, answer));
            }
            PrEPVisitTypePrefill.prepareInitiation(initiation, visit);
            assertEquals("unknown".equals(answer) ? "" : answer,
                    initiation.getJSONObject("global").getString(PrEPVisitTypePrefill.INITIATION_PREGNANCY));
            assertEquals("none", observation(visit, legacy));
        }
    }

    @Test
    public void carriedPregnancyUsesTheFacilityMidnightAndNeedsACompletedDatedDay() throws Exception {
        Visit older = biomedical(null, "pregnant", YESTERDAY);
        older.setUpdatedAt(NOW);
        Visit undated = biomedical(null, "pregnant", TODAY);
        undated.setDate(null);
        Visit tomorrow = biomedical(null, "pregnant", date("2026-11-26T21:00:01Z"));
        Visit sameDay = biomedical(null, "not_pregnant_not_breastfeeding", TODAY);
        assertEmpty(stepAfter(older, undated, tomorrow));
        assertEquals("not_pregnant_not_breastfeeding", field(stepAfter(older, undated, tomorrow, sameDay), FIELD)
                .getString(VALUE));

        VisitRepository incomplete = mock(VisitRepository.class);
        when(incomplete.getVisits(CLIENT, KVP_BIO_MEDICAL_SERVICE_VISIT)).thenReturn(List.of(sameDay));
        JSONObject form = form("prep_visit_type");
        PrEPVisitTypePrefill.apply(form, null, null, CLIENT, today(), incomplete);
        assertEmpty(form.getJSONObject("step1"));
    }

    private static JSONObject stepAfter(Visit... visits) throws Exception {
        JSONObject step = step("prep_visit_type");
        apply(step, null, null, visits);
        return step;
    }

    private static void assertEmpty(JSONObject step) throws Exception {
        assertFalse(field(step, "place").has(VALUE));
        assertFalse(field(step, FIELD).has(VALUE));
        assertFalse(field(step, "visit_type").has(VALUE));
        assertNull(field(step, NOTE));
    }

    private static void apply(JSONObject step, Map<String, List<VisitDetail>> details, Visit draft,
                              Visit... visits) throws Exception {
        PrEPVisitTypePrefill.apply(new JSONObject().put("step1", step), details,
                MarpPepVisitInteractor.readEvent(draft), CLIENT, today(), repository(visits));
    }

    private static VisitRepository repository(Visit... visits) throws Exception {
        VisitRepository repository = mock(VisitRepository.class);
        when(repository.getVisits(CLIENT, KVP_BIO_MEDICAL_SERVICE_VISIT)).thenReturn(Arrays.asList(visits));
        for (String type : List.of(org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT,
                org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_STRUCTURAL_SERVICE_VISIT,
                org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT)) {
            Event card = event(type, TODAY);
            card.addObs(observationWithCode("fixture_completed", "yes"));
            when(repository.getVisits(CLIENT, type)).thenReturn(List.of(NCUtil.eventToVisit(card, type + "-visit")));
        }
        return repository;
    }

    private static Visit biomedical(String site, String status, Date visitDate) throws Exception {
        Event event = event(KVP_BIO_MEDICAL_SERVICE_VISIT, visitDate);
        addRadio(event, step("kvp_hts"), "testing_site", site);
        addRadio(event, step("kvp_client_status"), FIELD, status);
        return NCUtil.eventToVisit(event, "fixture-visit");
    }

    private static Event event(String encounter, Date visitDate) {
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setEventType(encounter);
        event.setEventDate(visitDate);
        event.setFormSubmissionId("fixture-submission");
        return event;
    }

    private static Obs observationWithCode(String key, String value) {
        return new Obs("concept", "coded", key, "", Collections.singletonList(value),
                Collections.emptyList(), null, key);
    }

    private static String translatedPrompt(JSONObject form, String bundle) throws Exception {
        try (Reader reader = Files.newBufferedReader(Paths.get("src/main/resources", bundle))) {
            JSONObject translated = new JSONObject(NativeFormLangUtils.getTranslatedStringWithDBResourceBundle(
                    null, form.toString(), new PropertyResourceBundle(reader)));
            JSONObject note = fields(translated.getJSONObject("step1")).getJSONObject(0);
            assertEquals(NOTE, note.getString("key"));
            return note.getString("text");
        }
    }

    private static void addRadio(Event event, JSONObject step, String key, String value) throws Exception {
        if (value == null) {
            return;
        }
        JSONObject radio = field(step, key);
        radio.put(VALUE, value);
        JsonFormUtils.addObservation(event, radio);
    }

    private static Calendar today() {
        Calendar today = Calendar.getInstance(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
        today.setTime(NOW);
        return today;
    }

    private static Date date(String iso) {
        return Date.from(Instant.parse(iso));
    }

    private static JSONObject form(String name) throws Exception {
        byte[] fixture = Files.readAllBytes(Paths.get("src/main/assets/json.form", name + ".json"));
        return new JSONObject(new String(fixture, StandardCharsets.UTF_8));
    }

    private static JSONObject step(String name) throws Exception {
        return form(name).getJSONObject("step1");
    }

    private static JSONArray fields(JSONObject step) throws Exception {
        return step.getJSONArray("fields");
    }

    private static JSONObject field(JSONObject step, String key) throws Exception {
        return getFieldJSONObject(fields(step), key);
    }
}
