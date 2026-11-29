package org.smartregister.chw.hf.interactor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.PrEP_FOLLOWUP_FORMS.OTHER_SERVICES;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import com.google.gson.Gson;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesActionHelper;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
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
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PropertyResourceBundle;
import java.util.Set;
import java.util.TimeZone;

public class PrEPOtherServicesCondomPrefillTest {
    private static final Gson GSON = new Gson();
    private static final String CLIENT = "synthetic-client";
    private static final String SUBMISSION = "synthetic-submission";
    private static final String GIVEN = "condoms_given";
    private static final String TYPES = "type_of_issued_condoms";
    private static final String MALE = "male_condoms";
    private static final String FEMALE = "female_condoms";
    private static final String MALE_COUNT = "number_of_male_condoms_issued";
    private static final String FEMALE_COUNT = "number_of_female_condoms_issued";
    private static final List<String> CONDOM_FIELDS = List.of(GIVEN, TYPES, MALE_COUNT, FEMALE_COUNT);
    private static final Date NOW = date("2026-11-27T08:00:00Z");
    private static final Date AFTER_MIDNIGHT_EAT = date("2026-11-26T21:05:00Z");
    private static final Date BEFORE_MIDNIGHT_EAT = date("2026-11-26T20:55:00Z");

    @Test
    public void englishSavePopulatesKiswahiliPreparedForm() throws Exception {
        assertFormCases("", "_sw");
    }

    @Test
    public void kiswahiliSavePopulatesEnglishPreparedForm() throws Exception {
        assertFormCases("_sw", "");
    }

    @Test
    public void sameServiceDayUsesTheSuppliedTimeZoneAndTheRowDate() {
        Visit source = row(answer("no"));
        source.setDate(AFTER_MIDNIGHT_EAT);
        assertEquals(Set.of(GIVEN), project(source).keySet());
        assertTrue(PrEPOtherServicesCondomPrefill.project(List.of(source), CLIENT, day("UTC")).isEmpty());
        source.setDate(BEFORE_MIDNIGHT_EAT);
        assertTrue(project(source).isEmpty());
    }

    @Test
    public void ignoresOtherClientsDaysEncountersAndDrafts() {
        Visit otherClient = row(answer("yes"));
        otherClient.setBaseEntityId("another-client");
        Visit otherDay = row(answer("yes"));
        otherDay.setDate(BEFORE_MIDNIGHT_EAT);
        Visit otherEncounter = row(answer("yes"));
        otherEncounter.setVisitType(KVP_OTHER_SERVICE_VISIT);
        Visit draft = row(answer("yes"));
        draft.setFormSubmissionId(null);

        assertTrue(project(otherClient, otherDay, otherEncounter, draft).isEmpty());
        assertEquals("no", project(otherClient, draft, row(answer("no")), otherEncounter, otherDay)
                .get(GIVEN).get(0).getDetails());
    }

    @Test
    public void noSourceLeavesThePreparedDestinationUnanswered() throws Exception {
        assertTrue(PrEPOtherServicesCondomPrefill.project(null, CLIENT, day("UTC")).isEmpty());
        assertTrue(project((Visit) null).isEmpty());
        assertTrue(PrEPOtherServicesCondomPrefill.project(List.of(row(answer("no"))), " ", day("UTC")).isEmpty());
        assertTrue(PrEPOtherServicesCondomPrefill.project(List.of(row(answer("no"))), CLIENT, null).isEmpty());

        JSONObject form = preparedOtherServices("");
        KvpJsonFormUtils.populateForm(form, project());
        for (String key : CONDOM_FIELDS) {
            assertEquals(key, "", field(form, key).optString("value"));
        }
    }

    @Test
    public void duplicateSavedRowsStayAmbiguousEvenWhenOneCannotBeParsed() {
        Visit first = row(answer("no"));
        Visit second = row(answer("no"));
        second.setVisitId("another-visit");
        assertTrue(project(first, second).isEmpty());
        assertTrue(project(second, first).isEmpty());
        assertTrue(project(first, first).isEmpty());
        second.setJson("{");
        assertTrue(project(first, second).isEmpty());
    }

    @Test
    public void rejectsMismatchedAndMissingSubmissionIdentities() throws Exception {
        Visit source = row(answer("no"));
        JSONObject event = new JSONObject(source.getJson());
        source.setJson(event.put("formSubmissionId", "different-submission").toString());
        assertTrue(project(source).isEmpty());
        source.setJson(event.put("formSubmissionId", SUBMISSION).put("baseEntityId", "different-client").toString());
        assertTrue(project(source).isEmpty());
        source.setJson(event.put("baseEntityId", CLIENT).put("eventType", KVP_OTHER_SERVICE_VISIT).toString());
        assertTrue(project(source).isEmpty());
        event.put("eventType", KVP_BIO_MEDICAL_SERVICE_VISIT).remove("formSubmissionId");
        source.setJson(event.toString());
        assertTrue(project(source).isEmpty());
        source.setProcessed(true);
        source.setFormSubmissionId(null);
        assertTrue(project(source).isEmpty());
        source.setFormSubmissionId(" ");
        source.setJson(event.put("formSubmissionId", " ").toString());
        assertTrue(project(source).isEmpty());
    }

    @Test
    public void rejectsAbsentOrMalformedStoredEvents() {
        Visit source = row(answer("no"));
        for (String json : Arrays.asList(null, "", "{", "[]", "{}", "null", "{\"obs\":{}}")) {
            source.setJson(json);
            assertTrue(json, project(source).isEmpty());
        }
        assertTrue(project(row((Obs) null)).isEmpty());
    }

    @Test
    public void requiresOneCodedYesOrNoObservation() {
        assertTrue(project(row()).isEmpty());
        assertTrue(project(row(answer("no"), answer("no"))).isEmpty());
        assertTrue(project(row(answer("no"), answer("yes"))).isEmpty());
        for (List<Object> values : Arrays.<List<Object>>asList(
                null, List.of(), List.of("no", "yes"), List.of("No"), List.of("Hapana"), List.of(false))) {
            assertTrue(String.valueOf(values), project(row(observation(GIVEN, values))).isEmpty());
        }
        Obs inconsistentCode = new Obs("concept", "coded", "wrong-code", "", List.of("no"), List.of(), null, GIVEN);
        assertTrue(project(row(inconsistentCode)).isEmpty());
        Obs inconsistentSubmissionField = new Obs("concept", "coded", GIVEN, "", List.of("no"), List.of(),
                null, "wrong-key");
        assertTrue(project(row(answer("no"), inconsistentSubmissionField)).isEmpty());
    }

    @Test
    public void yesRejectsMissingUnknownOrDuplicateTypesAsAGroup() {
        Obs count = observation(MALE_COUNT, List.of("10"));
        assertTrue(project(row(answer("yes"), count)).isEmpty());
        for (List<Object> types : List.<List<Object>>of(
                List.of(), List.of("Male Condoms"), List.of(MALE, "unknown"), List.of(MALE, MALE))) {
            assertTrue(types.toString(), project(row(answer("yes"), observation(TYPES, types), count)).isEmpty());
        }
        Obs male = observation(TYPES, List.of(MALE));
        assertTrue(project(row(answer("yes"), male, male, count)).isEmpty());
    }

    @Test
    public void yesRejectsMissingAmbiguousOrInvalidSelectedCountsAsAGroup() {
        Obs given = answer("yes");
        Obs types = observation(TYPES, List.of(MALE, FEMALE));
        Obs male = observation(MALE_COUNT, List.of("10"));
        assertTrue(project(row(given, types, male)).isEmpty());
        Obs female = observation(FEMALE_COUNT, List.of("7"));
        assertTrue(project(row(given, types, male, female, female)).isEmpty());
        for (List<Object> counts : Arrays.<List<Object>>asList(null, List.of(), List.of("7", "8"),
                Arrays.asList((Object) null), List.of(""), List.of("."), List.of("-1"), List.of("1000"),
                List.of("999.1"), List.of("1e2"), List.of("ten"), List.of(false))) {
            assertTrue(String.valueOf(counts),
                    project(row(given, types, male, observation(FEMALE_COUNT, counts))).isEmpty());
        }
    }

    @Test
    public void preservesSavedNumericTextWithinTheMARPFormLimits() {
        for (String count : List.of("0", "07", "10.5", ".5", "999", "999.0")) {
            Visit source = row(answer("yes"), observation(TYPES, List.of(MALE)),
                    observation(MALE_COUNT, List.of(count)));
            assertEquals(count, project(source).get(MALE_COUNT).get(0).getDetails());
        }
    }

    private static void assertFormCases(String inputLocale, String outputLocale) throws Exception {
        assertForm(inputLocale, outputLocale, "yes", Set.of(MALE), "10", "99", "10", "");
        assertForm(inputLocale, outputLocale, "yes", Set.of(FEMALE), "", "7", "", "7");
        assertForm(inputLocale, outputLocale, "yes", Set.of(MALE, FEMALE), "10", "7", "10", "7");
        assertForm(inputLocale, outputLocale, "no", Set.of(MALE, FEMALE), "10", "7", "", "");
    }

    private static void assertForm(String inputLocale, String outputLocale, String given, Set<String> types,
                                   String savedMale, String savedFemale, String projectedMale, String projectedFemale)
            throws Exception {
        JSONObject sourceForm = translatedForm("kvp_condom_provision", "marp_biomedical" + inputLocale);
        field(sourceForm, GIVEN).put("value", given);
        JSONObject typeField = field(sourceForm, TYPES);
        JSONArray selections = new JSONArray();
        JSONArray options = typeField.getJSONArray("options");
        for (int i = 0; i < options.length(); i++) {
            JSONObject option = options.getJSONObject(i);
            String code = option.getString("key");
            option.put("value", types.contains(code));
            if (types.contains(code)) {
                selections.put(code);
            }
        }
        typeField.put("value", selections);
        field(sourceForm, MALE_COUNT).put("value", savedMale);
        field(sourceForm, FEMALE_COUNT).put("value", savedFemale);

        Event event = event();
        for (String key : CONDOM_FIELDS) {
            JsonFormUtils.addObservation(event, field(sourceForm, key));
        }
        event.addObs(observation("testing_site", List.of("facility")));
        String originalEvent = GSON.toJson(event);
        Visit source = row(event);
        Map<String, List<VisitDetail>> details = project(source);
        assertEquals(originalEvent, GSON.toJson(event));
        assertEquals(originalEvent, source.getJson());
        assertEquals(SUBMISSION, source.getFormSubmissionId());
        assertFalse(details.containsKey("testing_site"));
        details.forEach((key, values) -> {
            assertEquals(1, values.size());
            assertEquals(key, values.get(0).getVisitKey());
            assertNull(values.get(0).getHumanReadable());
            assertNull(values.get(0).getJsonDetails());
        });

        JSONObject destination = preparedOtherServices(outputLocale);
        String prepared = destination.toString();
        JSONObject copy = new JSONObject(prepared);
        KvpJsonFormUtils.populateForm(copy, details);
        assertEquals(prepared, destination.toString());
        assertTrue(PrEPOtherServicesActionHelper.hasPreparedStiFields(copy, OTHER_SERVICES));
        assertEquals(given, field(copy, GIVEN).getString("value"));
        JSONArray radioOptions = field(copy, GIVEN).getJSONArray("options");
        assertEquals(outputLocale.equals("_sw") ? "Ndiyo" : "Yes", radioOptions.getJSONObject(0).getString("text"));
        assertEquals(outputLocale.equals("_sw") ? "Hapana" : "No", radioOptions.getJSONObject(1).getString("text"));
        assertEquals(projectedMale, field(copy, MALE_COUNT).optString("value"));
        assertEquals(projectedFemale, field(copy, FEMALE_COUNT).optString("value"));
        if ("no".equals(given)) {
            assertEquals(Set.of(GIVEN), details.keySet());
        }
        Set<String> selected = new HashSet<>();
        JSONArray loadedOptions = field(copy, TYPES).getJSONArray("options");
        for (int i = 0; i < loadedOptions.length(); i++) {
            JSONObject option = loadedOptions.getJSONObject(i);
            if (option.getBoolean("value")) {
                selected.add(option.getString("key"));
            }
        }
        assertEquals("yes".equals(given) ? types : Set.of(), selected);
    }

    private static JSONObject preparedOtherServices(String locale) throws Exception {
        JSONObject asset = translatedForm(OTHER_SERVICES, OTHER_SERVICES + locale);
        PrEPOtherServicesActionHelper helper = new PrEPOtherServicesActionHelper(true);
        helper.onJsonFormLoaded(asset.toString(), null, Map.of());
        return new JSONObject(helper.getPreProcessed());
    }

    private static JSONObject translatedForm(String form, String bundle) throws Exception {
        byte[] fixture = Files.readAllBytes(Paths.get("src/main/assets/json.form", form + ".json"));
        String asset = new String(fixture, StandardCharsets.UTF_8);
        try (Reader reader = Files.newBufferedReader(Paths.get("src/main/resources", bundle + ".properties"))) {
            return new JSONObject(NativeFormLangUtils.getTranslatedStringWithDBResourceBundle(
                    null, asset, new PropertyResourceBundle(reader)));
        }
    }

    private static JSONObject field(JSONObject form, String key) throws Exception {
        return getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), key);
    }

    private static Visit row(Obs... observations) {
        Event event = event();
        event.setObs(Arrays.asList(observations));
        return row(event);
    }

    private static Visit row(Event event) {
        Visit row = new Visit();
        row.setVisitId("synthetic-visit");
        row.setBaseEntityId(CLIENT);
        row.setVisitType(KVP_BIO_MEDICAL_SERVICE_VISIT);
        row.setDate(NOW);
        row.setFormSubmissionId(SUBMISSION);
        row.setProcessed(false);
        row.setJson(GSON.toJson(event));
        return row;
    }

    private static Event event() {
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setEventType(KVP_BIO_MEDICAL_SERVICE_VISIT);
        event.setEventDate(NOW);
        event.setFormSubmissionId(SUBMISSION);
        return event;
    }

    private static Obs answer(String code) {
        return observation(GIVEN, List.of(code));
    }

    private static Obs observation(String key, List<Object> values) {
        return new Obs("concept", "coded", key, "", values, List.of("source display text"), null, key);
    }

    private static Map<String, List<VisitDetail>> project(Visit... visits) {
        return PrEPOtherServicesCondomPrefill.project(Arrays.asList(visits), CLIENT, day("Africa/Dar_es_Salaam"));
    }

    private static Calendar day(String zone) {
        Calendar day = Calendar.getInstance(TimeZone.getTimeZone(zone));
        day.setTime(NOW);
        return day;
    }

    private static Date date(String instant) {
        return Date.from(Instant.parse(instant));
    }
}
