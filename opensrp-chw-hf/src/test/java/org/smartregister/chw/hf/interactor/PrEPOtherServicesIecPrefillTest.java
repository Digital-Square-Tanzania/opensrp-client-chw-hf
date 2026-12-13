package org.smartregister.chw.hf.interactor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_STRUCTURAL_SERVICE_VISIT;

import com.google.gson.Gson;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesActionHelper;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.domain.tag.FormTag;
import org.smartregister.util.JsonFormUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.TimeZone;

public class PrEPOtherServicesIecPrefillTest {
    private static final Gson GSON = new Gson();
    private static final String CLIENT = "synthetic-client";
    private static final String SUBMISSION = "synthetic-submission";
    private static final String TOPICS = "health_education_provided";
    private static final String STI_MODES = "health_education_delivery_modes_sti";
    private static final String TB_MODES = "health_education_delivery_modes_tb";
    private static final String STI_OTHER = "health_education_delivery_other_sti";
    private static final String TB_OTHER = "health_education_delivery_other_tb";
    private static final String CHANNELS = "prep_iec_communication_channels";
    private static final String OTHER_TEXT = "prep_iec_communication_channel_other";
    private static final String NOTICE = "prep_condom_prefill_notice";
    private static final String EAT = "Africa/Dar_es_Salaam";
    private static final Date NOW = date("2026-11-27T05:00:00Z");
    private static final Date BEFORE_MIDNIGHT_EAT = date("2026-11-26T20:55:00Z");

    @Test
    public void returnsSupportedChannelUnionAndSeparateVerbatimOtherTexts() {
        String first = "  Peer group, evening | Tuesday  ";
        String second = "Ujumbe: simu; jioni.";
        Visit source = row(obs(TOPICS, "sti", "tb", "sti", "unknown_topic"),
                obs(STI_MODES, "leaflets", "television", "other", "Vipeperushi", "unsupported"),
                obs(TB_MODES, "leaflets", "health_care_provider", "other"),
                obs(STI_OTHER, first), obs(TB_OTHER, second),
                obs("health_education_delivery_modes_unknown_topic", "other"),
                obs("health_education_delivery_other_unknown_topic", "Unsupported topic text"));
        String original = source.getJson();

        PrEPOtherServicesIecPrefill.Result result = project(source);
        assertEquals(Set.of("leaflets", "television", "health_care_provider", "other"), result.getChannelCodes());
        assertEquals(Map.of("sti", first, "tb", second), result.getOtherTextByTopic());
        assertEquals(original, source.getJson());
    }

    @Test
    public void keepsEqualOtherTextsFromDifferentTopics() {
        Visit source = row(obs(TOPICS, "sti", "other"),
                obs(STI_MODES, "other"), obs("health_education_delivery_modes_other", "other"),
                obs(STI_OTHER, "Same text"), obs("health_education_delivery_other_other", "Same text"),
                obs("others_health_education_provided", "Separate topic title"));

        PrEPOtherServicesIecPrefill.Result result = project(source);
        assertEquals(Set.of("other"), result.getChannelCodes());
        assertEquals(Map.of("sti", "Same text", "other", "Same text"), result.getOtherTextByTopic());
    }

    @Test
    public void preparesOneMultilineValueInFormOrderWithoutChangingTheInput() throws JSONException {
        String first = "  First, original.  ";
        String repeated = "Same, repeated";
        Visit source = row(obs(TOPICS, "gbv", "pep", "tb", "sti"),
                obs("health_education_delivery_modes_gbv", "other"),
                obs("health_education_delivery_other_gbv", repeated),
                obs("health_education_delivery_modes_pep", "other"),
                obs(TB_MODES, "health_care_provider", "other"), obs(TB_OTHER, repeated),
                obs(STI_MODES, "leaflets", "other"), obs(STI_OTHER, first),
                obs("health_education_delivery_modes_hbv_hcv", "television", "other"),
                obs("health_education_delivery_other_hbv_hcv", "Unselected stale text"));
        JSONObject prepared = preparedForm();
        String original = prepared.toString();

        JSONObject launch = PrEPOtherServicesIecPrefill.withSuggestion(prepared, project(source));
        JSONArray fields = launch.getJSONObject("step1").getJSONArray("fields");
        assertEquals(NOTICE, fields.getJSONObject(0).getString("key"));
        assertFalse(launch.has(NOTICE));
        JSONObject channels = fields.getJSONObject(1);
        assertEquals(new JSONArray().put("leaflets").put("health_care_provider").put("other").toString(),
                channels.getJSONArray("value").toString());
        assertFalse(channels.getJSONArray("options").getJSONObject(2).optBoolean("value"));
        assertEquals(first + "\n" + repeated + "\n" + repeated, fields.getJSONObject(2).getString("value"));
        assertEquals(original, prepared.toString());
    }

    @Test
    public void leavesPreparedAnswersAndAmbiguousDestinationsAlone() throws JSONException {
        PrEPOtherServicesIecPrefill.Result suggestion = project(leafletsRow());
        JSONObject prepared = preparedForm();
        JSONArray fields = prepared.getJSONObject("step1").getJSONArray("fields");
        fields.getJSONObject(1).put("value", "Provider answer");
        assertSame(prepared, PrEPOtherServicesIecPrefill.withSuggestion(prepared, suggestion));

        prepared = preparedForm();
        fields = prepared.getJSONObject("step1").getJSONArray("fields");
        fields.getJSONObject(0).getJSONArray("options").getJSONObject(2).put("value", true);
        assertSame(prepared, PrEPOtherServicesIecPrefill.withSuggestion(prepared, suggestion));

        prepared = preparedForm();
        fields = prepared.getJSONObject("step1").getJSONArray("fields");
        fields.put(fields.getJSONObject(0));
        assertSame(prepared, PrEPOtherServicesIecPrefill.withSuggestion(prepared, suggestion));
        assertSame(prepared, PrEPOtherServicesIecPrefill.withSuggestion(prepared, project()));
    }

    @Test
    public void keepsEarlierSuggestionsAndTheirNotice() throws JSONException {
        JSONObject prepared = preparedForm();
        JSONObject notice = (JSONObject) prepared.remove(NOTICE);
        JSONArray fields = prepared.getJSONObject("step1").getJSONArray("fields");
        JSONObject condoms = new JSONObject().put("key", "condoms_given").put("value", "yes");
        fields.put(notice).put(condoms);

        JSONObject launch = PrEPOtherServicesIecPrefill.withSuggestion(prepared, project(leafletsRow()));
        JSONArray launched = launch.getJSONObject("step1").getJSONArray("fields");
        assertEquals(4, launched.length());
        assertEquals(notice.toString(), launched.getJSONObject(2).toString());
        assertEquals(condoms.toString(), launched.getJSONObject(3).toString());
    }

    @Test
    public void showsOneScreeningStyleWarningFirstInBothLanguages() throws Exception {
        JSONObject screening = readAsset("prep_screening");
        JSONObject screeningWarning = JsonFormUtils.getFieldJSONObject(
                KvpJsonFormUtils.kvpFormFields(screening), "prep_hiv_test_required_first");
        assertWarningInLanguage(screeningWarning, Locale.ENGLISH,
                "Some answers were filled in from information already recorded. Check them and change if needed.");
        assertWarningInLanguage(screeningWarning, Locale.forLanguageTag("sw"),
                "Baadhi ya majibu yamejazwa kutoka kwenye taarifa zilizorekodiwa tayari. Yakague na uyabadilishe ikihitajika.");
    }

    @Test
    public void hasNoDisplayedNoticeWhenThereAreNoSuggestions() throws Exception {
        JSONObject prepared = readAsset("prep_other_services");
        JSONObject launch = PrEPOtherServicesActionHelper.withMarpSuggestions(prepared, Map.of(), Map.of());
        assertSame(prepared, PrEPOtherServicesIecPrefill.withSuggestion(launch, project()));
        assertTrue(launch.has(NOTICE));
        assertNull(JsonFormUtils.getFieldJSONObject(KvpJsonFormUtils.kvpFormFields(launch), NOTICE));
    }

    @Test
    public void warningDoesNotCreateAnAnswerOrChangeSavedObservations() throws Exception {
        JSONObject prepared = readAsset("prep_other_services");
        JSONObject launch = withCondomAndIecSuggestions(prepared);
        JSONArray fields = launch.getJSONObject("step1").getJSONArray("fields");
        JSONObject warning = fields.getJSONObject(0);
        assertEquals(NOTICE, warning.getString("key"));
        assertFalse(warning.has("value"));
        assertFalse(warning.has("options"));
        assertFalse(warning.has("openmrs_entity_id"));

        Event withNotice = saveAndReadBack(launch);
        fields.remove(0);
        Event withoutNotice = saveAndReadBack(launch);
        assertEquals(GSON.toJsonTree(withoutNotice.getObs()), GSON.toJsonTree(withNotice.getObs()));
        assertTrue(withNotice.getObs().stream().anyMatch(answer ->
                CHANNELS.equals(answer.getFormSubmissionField()) && answer.getValues().equals(List.of("leaflets"))));
        assertTrue(withNotice.getObs().stream().anyMatch(answer ->
                "condoms_given".equals(answer.getFormSubmissionField()) && answer.getValues().equals(List.of("no"))));
    }

    private static void assertWarningInLanguage(JSONObject screeningWarning, Locale locale, String expectedText)
            throws Exception {
        JSONObject asset = readAsset("prep_other_services");
        assertEquals("{{condom_prefill_notice}}", asset.getJSONObject(NOTICE).getString("text"));
        ResourceBundle bundle = ResourceBundle.getBundle(asset.getString("properties_file_name"), locale);
        JSONObject prepared = new JSONObject(
                NativeFormLangUtils.getTranslatedStringWithDBResourceBundle(null, asset.toString(), bundle));
        JSONObject iecOnly = PrEPOtherServicesIecPrefill.withSuggestion(prepared, project(leafletsRow()));
        for (JSONObject launch : List.of(iecOnly, withCondomAndIecSuggestions(prepared))) {
            JSONArray fields = launch.getJSONObject("step1").getJSONArray("fields");
            JSONObject warning = fields.getJSONObject(0);
            assertEquals(NOTICE, warning.getString("key"));
            assertEquals(expectedText, warning.getString("text"));
            assertEquals(screeningWarning.getString("type"), warning.getString("type"));
            assertEquals(screeningWarning.getString("toaster_type"), warning.getString("toaster_type"));
            assertFalse(launch.has(NOTICE));
            assertEquals(prepared.getJSONObject("step1").getJSONArray("fields").length() + 1, fields.length());
            for (int i = 1; i < fields.length(); i++) {
                assertFalse(NOTICE.equals(fields.getJSONObject(i).getString("key")));
            }
        }
    }

    private static JSONObject withCondomAndIecSuggestions(JSONObject prepared) throws JSONException {
        VisitDetail condoms = new VisitDetail();
        condoms.setDetails("no");
        JSONObject suggested = PrEPOtherServicesActionHelper.withMarpSuggestions(
                prepared, Map.of("condoms_given", List.of(condoms)), Map.of());
        return PrEPOtherServicesIecPrefill.withSuggestion(suggested, project(leafletsRow()));
    }

    private static Event saveAndReadBack(JSONObject form) throws JSONException {
        JSONObject submitted = new JSONObject(form.toString());
        Event event = JsonFormUtils.createEvent(KvpJsonFormUtils.kvpFormFields(submitted),
                submitted.getJSONObject("metadata"), new FormTag(), CLIENT,
                Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT, Constants.TABLES.PrEP_FOLLOWUP);
        return GSON.fromJson(NCUtil.eventToVisit(event, "synthetic-prep-visit").getJson(), Event.class);
    }

    private static JSONObject readAsset(String name) throws Exception {
        return new JSONObject(Files.readString(Path.of("src/main/assets/json.form", name + ".json")));
    }

    private static JSONObject preparedForm() throws JSONException {
        JSONArray options = new JSONArray();
        for (String code : Arrays.asList("leaflets", "health_care_provider", "television", "other")) {
            options.put(new JSONObject().put("key", code).put("openmrs_entity_id", code));
        }
        JSONArray fields = new JSONArray()
                .put(new JSONObject().put("key", CHANNELS).put("type", "check_box")
                        .put("openmrs_entity_id", CHANNELS).put("options", options))
                .put(new JSONObject().put("key", OTHER_TEXT).put("type", "edit_text")
                        .put("openmrs_entity_id", OTHER_TEXT));
        return new JSONObject().put("count", "1").put("step1", new JSONObject().put("fields", fields))
                .put(NOTICE, new JSONObject().put("key", NOTICE));
    }

    @Test
    public void excludesUnselectedModesStaleTextAndLegacyCounts() {
        Obs count = obs("iec_sbcc_materials", "40");
        Visit source = row(obs(TOPICS, "tb"), obs(STI_MODES, "other", "leaflets"), obs(STI_OTHER, "Stale"),
                obs(TB_MODES, "health_care_provider"), obs(TB_OTHER, "Stale"), count);
        assertEquals(Set.of("health_care_provider"), project(source).getChannelCodes());
        assertTrue(project(source).getOtherTextByTopic().isEmpty());
        assertEmpty(project(row(obs(TOPICS, "tb"), count)));
        assertEmpty(project(row(obs(TOPICS, "none", "sti"), obs(STI_MODES, "leaflets"))));
        assertEmpty(project(row(obs(STI_MODES, "leaflets"))));
    }

    @Test
    public void requiresBothWriterKeysAndUniqueObservationsForEachAnswer() {
        Obs topics = obs(TOPICS, "sti", "tb");
        Obs sti = obs(STI_MODES, "leaflets");
        Obs tb = obs(TB_MODES, "health_care_provider");
        for (Obs malformed : Arrays.asList(obs(STI_MODES, "television"),
                obsWithKeys(STI_MODES, "wrong_code", "leaflets"),
                obsWithKeys("wrong_field", STI_MODES, "leaflets"))) {
            assertEquals(Set.of("health_care_provider"), project(row(topics, sti, malformed, tb)).getChannelCodes());
        }
        assertEmpty(project(row(obsWithKeys(TOPICS, "wrong_code", "sti"), sti)));
        assertEmpty(project(row(topics, topics, sti)));
        assertEmpty(project(row(topics, sti, null)));
    }

    @Test
    public void acceptsOnlyOneNonblankStringForAnOtherAnswer() {
        Obs topics = obs(TOPICS, "sti");
        Obs mode = obs(STI_MODES, "other");
        for (Obs text : Arrays.asList(obs(STI_OTHER), obs(STI_OTHER, " \t"), obs(STI_OTHER, false),
                obs(STI_OTHER, "First", "Second"), obsWithKeys(STI_OTHER, "wrong_code", "Text"))) {
            PrEPOtherServicesIecPrefill.Result result = project(row(topics, mode, text));
            assertEquals(Set.of("other"), result.getChannelCodes());
            assertTrue(result.getOtherTextByTopic().isEmpty());
        }
        assertTrue(project(row(topics, mode, obs(STI_OTHER, "First"), obs(STI_OTHER, "Second")))
                .getOtherTextByTopic().isEmpty());
    }

    @Test
    public void requiresOneSubmittedBehavioralRowForTheExactClientAndLocalDay() {
        Visit accepted = leafletsRow();
        Visit priorDay = leafletsRow();
        priorDay.setDate(BEFORE_MIDNIGHT_EAT);
        Visit otherClient = leafletsRow();
        otherClient.setBaseEntityId("another-client");
        Visit otherType = leafletsRow();
        otherType.setVisitType(KVP_STRUCTURAL_SERVICE_VISIT);
        Visit draft = leafletsRow();
        draft.setFormSubmissionId(null);

        assertEmpty(project(priorDay, otherClient, otherType, draft));
        assertEquals(Set.of("leaflets"), project(priorDay, otherClient, otherType, draft, accepted).getChannelCodes());
        assertEmpty(project(accepted, accepted));
        Visit unreadable = leafletsRow();
        unreadable.setVisitId("second-visit");
        unreadable.setJson("{");
        assertEmpty(project(accepted, unreadable));
    }

    @Test
    public void evaluatesTheRowDateAtTheSelectedServiceDayMidnight() {
        Visit source = leafletsRow();
        source.setDate(date("2026-11-26T21:30:00Z"));
        assertEquals(Set.of("leaflets"), project(source).getChannelCodes());
        assertEmpty(PrEPOtherServicesIecPrefill.project(Arrays.asList(source), CLIENT, day("UTC")));
        source.setDate(BEFORE_MIDNIGHT_EAT);
        assertEmpty(project(source));
    }

    @Test
    public void rejectsInvalidRowAndEventIdentity() {
        Visit source = leafletsRow();
        Event event = GSON.fromJson(source.getJson(), Event.class);
        for (String invalidId : Arrays.asList(null, " ", SUBMISSION + " ", "different-id")) {
            event.setFormSubmissionId(invalidId);
            source.setJson(GSON.toJson(event));
            assertEmpty(project(source));
        }
        event.setFormSubmissionId(SUBMISSION);
        event.setBaseEntityId("another-client");
        source.setJson(GSON.toJson(event));
        assertEmpty(project(source));
        event.setBaseEntityId(CLIENT);
        event.setEventType(KVP_STRUCTURAL_SERVICE_VISIT);
        source.setJson(GSON.toJson(event));
        assertEmpty(project(source));

        source = leafletsRow();
        source.setProcessed(true);
        source.setFormSubmissionId(" ");
        assertEmpty(project(source));
        source.setFormSubmissionId(SUBMISSION);
        source.setVisitId(null);
        assertEmpty(project(source));
    }

    @Test
    public void rejectsMissingInputsAndUnreadableEvents() {
        assertEmpty(PrEPOtherServicesIecPrefill.project(null, CLIENT, day(EAT)));
        assertEmpty(PrEPOtherServicesIecPrefill.project(Arrays.asList(leafletsRow()), " ", day(EAT)));
        assertEmpty(PrEPOtherServicesIecPrefill.project(Arrays.asList(leafletsRow()), CLIENT, null));
        assertEmpty(project());
        assertEmpty(project((Visit) null));

        Visit source = leafletsRow();
        for (String payload : Arrays.asList(null, "", "{", "[]", "{}", "null", "{\"obs\":{}}")) {
            source.setJson(payload);
            assertEmpty(project(source));
        }
    }

    @Test
    public void resultCollectionsAreReadOnly() {
        PrEPOtherServicesIecPrefill.Result result = project(
                row(obs(TOPICS, "sti"), obs(STI_MODES, "other"), obs(STI_OTHER, "Group")));
        assertThrows(UnsupportedOperationException.class, () -> result.getChannelCodes().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.getOtherTextByTopic().clear());
        assertEquals(Set.of("other"), result.getChannelCodes());
        assertEquals(Map.of("sti", "Group"), result.getOtherTextByTopic());
    }

    private static Visit leafletsRow() {
        return row(obs(TOPICS, "sti"), obs(STI_MODES, "leaflets"));
    }

    private static Visit row(Obs... answers) {
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setEventType(KVP_BEHAVIORAL_SERVICE_VISIT);
        event.setFormSubmissionId(SUBMISSION);
        event.setEventDate(NOW);
        event.setObs(Arrays.asList(answers));

        Visit visit = new Visit();
        visit.setVisitId("synthetic-visit");
        visit.setBaseEntityId(CLIENT);
        visit.setVisitType(KVP_BEHAVIORAL_SERVICE_VISIT);
        visit.setDate(NOW);
        visit.setProcessed(false);
        visit.setFormSubmissionId(SUBMISSION);
        visit.setJson(GSON.toJson(event));
        return visit;
    }

    private static Obs obs(String key, Object... values) {
        return obsWithKeys(key, key, values);
    }

    private static Obs obsWithKeys(String field, String code, Object... values) {
        return new Obs("concept", "text", code, null, Arrays.asList(values), null, null, field);
    }

    private static PrEPOtherServicesIecPrefill.Result project(Visit... visits) {
        return PrEPOtherServicesIecPrefill.project(Arrays.asList(visits), CLIENT, day(EAT));
    }

    private static void assertEmpty(PrEPOtherServicesIecPrefill.Result result) {
        assertTrue(result.getChannelCodes().isEmpty());
        assertTrue(result.getOtherTextByTopic().isEmpty());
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
