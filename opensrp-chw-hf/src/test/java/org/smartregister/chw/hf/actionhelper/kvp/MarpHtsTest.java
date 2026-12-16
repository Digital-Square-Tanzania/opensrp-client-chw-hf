package org.smartregister.chw.hf.actionhelper.kvp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;
import static org.smartregister.chw.hf.utils.MarpHts.CTC_NUMBER;
import static org.smartregister.chw.hf.utils.MarpHts.CTC_SERVICES;
import static org.smartregister.util.JsonFormUtils.VALUE;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import com.google.gson.Gson;
import com.vijay.jsonwizard.fragments.JsonFormFragment;

import org.jeasy.rules.api.Facts;
import org.jeasy.rules.api.Rule;
import org.jeasy.rules.api.Rules;
import org.jeasy.rules.mvel.MVELRuleFactory;
import org.jeasy.rules.support.YamlRuleDefinitionReader;
import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.fakes.RoboMenuItem;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHtsPrefill;
import org.smartregister.chw.hf.activity.KvpBioMedicalServiceActivity;
import org.smartregister.chw.hf.activity.MarpHtsFormActivity;
import org.smartregister.chw.hf.interactor.KvpBioMedicalServiceInteractor;
import org.smartregister.chw.hf.utils.MarpHts;
import org.smartregister.chw.hf.utils.MarpHtsSuggestion;
import org.smartregister.chw.hf.utils.MarpPregnancyScreening;
import org.smartregister.chw.hf.utils.MarpPregnancyStatus;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.util.JsonFormUtils;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javax.xml.parsers.DocumentBuilderFactory;

public class MarpHtsTest {
    private static final Path ASSETS = Paths.get("src/main/assets");
    private static final String RAW_ID = "02030100000123";
    private static final String CTC_ID = "02-03-0100-000123";
    private static final String REFUSED_RESULTS = "refused_results";
    private static final List<String> CTC_ANSWERS = List.of("enrolled_but_not_on_arv", "enrolled_and_on_arv");
    private static final List<String> RESULTS = List.of("negative", "positive", "inconclusive", REFUSED_RESULTS, "known_positive");
    private static final List<String> METHODS = List.of("hivst", "hiv_cv_test", "hivst_and_hiv_cv_test", "other_method");
    private static final String VERIFY_SUGGESTION = "verify_marp_hts_suggestion";
    private static final String REVIEW_SUGGESTION = "review_marp_hts_suggestion";

    @Test
    public void firstVisitCohortRequiresTheRecordedHighRiskGroup() {
        String highRisk = MarpPregnancyScreening.GROUP_CODE;
        assertTrue(MarpHtsSuggestion.isEligible(highRisk, MarpPregnancyStatus.PREGNANT));
        assertTrue(MarpHtsSuggestion.isEligible(highRisk, MarpPregnancyStatus.BREASTFEEDING));
        assertTrue(MarpHtsSuggestion.isEligible(highRisk, ""));
        assertFalse(MarpHtsSuggestion.isEligible(highRisk, MarpPregnancyStatus.NEITHER));
        assertFalse(MarpHtsSuggestion.isEligible("fsw", MarpPregnancyStatus.PREGNANT));
        assertFalse(MarpHtsSuggestion.isEligible("fsw", MarpPregnancyStatus.BREASTFEEDING));
        assertFalse(MarpHtsSuggestion.isEligible("", MarpPregnancyStatus.PREGNANT));
    }

    @Test
    public void offersAllThreeEditableDefaultsWithLocalizedReviewOnACopy() throws Exception {
        for (String locale : List.of("values", "values-sw")) {
            Context context = localizedContext(locale);
            BaseKvpVisitAction action = open("", Map.of(), context);
            JSONObject launch = MarpHtsSuggestion.forDisplay(payload(action), context);
            Map<String, String> defaults = Map.of("tested_hiv", "yes",
                    "previous_hiv_testing_method", "hiv_cv_test", "hiv_status", "negative");
            for (Map.Entry<String, String> answer : defaults.entrySet()) {
                JSONObject field = field(launch, answer.getKey());
                assertEquals(answer.getValue(), field.optString(VALUE));
                assertEquals("native_radio", field.getString("type"));
                assertFalse(field.optBoolean("read_only"));
                assertNull(observation(eventFrom(action), answer.getKey()));
            }
            assertEquals("values-sw".equals(locale) ? "Hasi" : "Negative",
                    field(launch, "hiv_status").getJSONArray("options").getJSONObject(0).getString("text"));
            assertEquals(REVIEW_SUGGESTION, launch.getJSONObject("step1").getJSONArray("fields")
                    .getJSONObject(0).getString("key"));
            assertNull(field(launch, VERIFY_SUGGESTION));
            for (String key : List.of("testing_site", "kits_distributed")) {
                assertFalse(field(launch, key).has(VALUE));
                assertTrue(field(launch, key).getJSONObject("v_required").getBoolean(VALUE));
            }
            assertFalse(MarpHtsSuggestion.isShown(payload(action)));
            assertFalse(((KvpHtsActionHelper) action.getKvpVisitActionHelper()).hasAssessmentInput());
        }
    }

    @Test
    public void ordinarySaveWithoutVerificationStoresAndReopensNegative() throws Exception {
        Context context = localizedContext("values");
        BaseKvpVisitAction action = open("", Map.of(), context);
        JSONObject launch = MarpHtsSuggestion.forDisplay(payload(action), context);
        completeTestingFacts(launch);
        action.setJsonPayload(launch.toString());

        Event event = eventFrom(action);
        assertEquals(List.of("negative"), observation(event, "hiv_status").getValues());
        assertEquals(List.of("yes"), observation(event, "tested_hiv").getValues());
        assertTrue(((KvpHtsActionHelper) action.getKvpVisitActionHelper()).hasAssessmentInput());
        JSONObject saved = payload(action);
        assertFalse(MarpHtsSuggestion.isShown(saved));
        assertNull(field(saved, REVIEW_SUGGESTION));
        assertNull(field(saved, VERIFY_SUGGESTION));
        // An old returned payload cannot keep the retired field as an observation or gate.
        launch.getJSONObject("step1").getJSONArray("fields").put(new JSONObject()
                .put("key", VERIFY_SUGGESTION).put("type", "edit_text").put(VALUE, "no")
                .put("openmrs_entity", "concept").put("openmrs_entity_id", VERIFY_SUGGESTION));
        action.setJsonPayload(launch.toString());
        assertNull(observation(eventFrom(action), VERIFY_SUGGESTION));
        assertEquals(List.of("negative"), observation(eventFrom(action), "hiv_status").getValues());

        JSONObject reopened = payload(open("negative", details(event), context));
        assertSame(reopened, MarpHtsSuggestion.forDisplay(reopened, context));
        assertEquals("negative", field(reopened, "hiv_status").getString(VALUE));
    }

    @Test
    public void invalidOrHiddenTestingFactsCannotRecordSuggestedNegative() throws Exception {
        Context context = localizedContext("values");
        for (String key : List.of("tested_hiv", "previous_hiv_testing_method", "testing_site", "kits_distributed")) {
            BaseKvpVisitAction action = open("", Map.of(), context);
            JSONObject launch = MarpHtsSuggestion.forDisplay(payload(action), context);
            completeTestingFacts(launch);
            field(launch, key).remove(VALUE);
            action.setJsonPayload(launch.toString());
            assertNull(key, observation(eventFrom(action), "hiv_status"));
        }
        BaseKvpVisitAction action = open("", Map.of(), context);
        JSONObject launch = MarpHtsSuggestion.forDisplay(payload(action), context);
        completeTestingFacts(launch);
        field(launch, "previous_hiv_testing_method").put(VALUE, "other_method");
        action.setJsonPayload(launch.toString());
        assertNull(observation(eventFrom(action), "hiv_status"));

        field(launch, "other_previous_hiv_testing_method").put(VALUE, "Synthetic method");
        action.setJsonPayload(launch.toString());
        assertEquals(List.of("negative"), observation(eventFrom(action), "hiv_status").getValues());
        assertEquals(List.of("Synthetic method"), observation(eventFrom(action),
                "other_previous_hiv_testing_method").getValues());
    }

    @Test
    public void preservesEachExistingPartialOrDocumentedAnswer() throws Exception {
        Context context = localizedContext("values");
        for (Map.Entry<String, String> answer : Map.of(
                "tested_hiv", "no",
                "previous_hiv_testing_method", "hivst",
                "other_previous_hiv_testing_method", "Synthetic method",
                "hiv_status", "inconclusive",
                "testing_site", "community",
                "kits_distributed", "yes").entrySet()) {
            VisitDetail detail = new VisitDetail();
            detail.setDetails(answer.getValue());
            JSONObject existing = payload(open("", Map.of(answer.getKey(), List.of(detail)), context));
            assertEquals(answer.getKey(), answer.getValue(), field(existing, answer.getKey()).optString(VALUE));
            assertSame(answer.getKey(), existing, MarpHtsSuggestion.forDisplay(existing, context));
        }
    }

    @Test
    public void canReplaceNegativeWithPositiveAndReopenExistingResult() throws Exception {
        Context context = localizedContext("values");
        BaseKvpVisitAction action = open("", Map.of(), context);
        JSONObject launch = MarpHtsSuggestion.forDisplay(payload(action), context);
        completeTestingFacts(launch);
        field(launch, "hiv_status").put(VALUE, "positive");
        field(launch, CTC_SERVICES).put(VALUE, CTC_ANSWERS.get(0));
        field(launch, CTC_NUMBER).put(VALUE, RAW_ID);
        action.setJsonPayload(launch.toString());

        Event event = eventFrom(action);
        assertEquals(List.of("positive"), observation(event, "hiv_status").getValues());
        assertEquals(List.of(CTC_ID), observation(event, CTC_NUMBER).getValues());
        JSONObject existing = payload(open("positive", details(event), context));
        assertSame(existing, MarpHtsSuggestion.forDisplay(existing, context));
    }

    @Test
    public void negativePromptWaitsForTheOrdinaryTestingDetails() throws Exception {
        Rules rules = relevanceRules("marp_hts_suggestion_relevance.yml");
        Facts facts = new Facts();
        facts.put("step1_tested_hiv", "yes");
        facts.put("step1_previous_hiv_testing_method", "hiv_cv_test");
        facts.put("step1_other_previous_hiv_testing_method", "");
        facts.put("step1_hiv_status", "negative");
        facts.put("step1_verify_marp_hts_suggestion", "");
        facts.put("step1_testing_site", "");
        facts.put("step1_kits_distributed", "");
        assertFalse(relevant(rules, "prompt_for_hiv_negative", facts));
        facts.put("step1_testing_site", "facility");
        assertFalse(relevant(rules, "prompt_for_hiv_negative", facts));
        facts.put("step1_kits_distributed", "no");
        assertTrue(relevant(rules, "prompt_for_hiv_negative", facts));
        facts.put("step1_previous_hiv_testing_method", "other_method");
        assertFalse(relevant(rules, "prompt_for_hiv_negative", facts));
        facts.put("step1_other_previous_hiv_testing_method", "Synthetic method");
        assertTrue(relevant(rules, "prompt_for_hiv_negative", facts));
        facts.put("step1_hiv_status", "positive");
        assertFalse(relevant(rules, "prompt_for_hiv_negative", facts));
    }

    private static void completeTestingFacts(JSONObject form) throws Exception {
        field(form, "tested_hiv").put(VALUE, "yes");
        field(form, "previous_hiv_testing_method").put(VALUE, "hiv_cv_test");
        field(form, "testing_site").put(VALUE, "facility");
        field(form, "kits_distributed").put(VALUE, "no");
    }

    @Test
    public void usesRegisterLabelsAndResultOrderInBothLanguages() throws Exception {
        JSONObject english = payload(open("", Map.of(), localizedContext("values")));
        JSONObject swahili = payload(open("", Map.of(), localizedContext("values-sw")));

        assertEquals("Has the client tested for HIV", field(english, "tested_hiv").getString("label"));
        assertEquals("Amepima maambukizi ya VVU", field(swahili, "tested_hiv").getString("label"));
        assertEquals("Received HIV Self-Testing (HIVST) Kit", field(english, "kits_distributed").getString("label"));
        assertEquals("Amepewa kitepe cha JIPIME", field(swahili, "kits_distributed").getString("label"));

        assertRadio(english, "previous_hiv_testing_method", "HIV testing method", METHODS,
                List.of("HIVST", "HIV conventional test", "HIVST and HIV conventional test", "Other method"));
        assertRadio(swahili, "previous_hiv_testing_method", "Njia ya kupima VVU", METHODS,
                List.of("HIVST", "Kipimo cha kawaida cha VVU", "HIVST na kipimo cha kawaida cha VVU", "Njia nyingine"));
        assertRadio(english, "testing_site", "HIV Testing Site", List.of("community", "facility"),
                List.of("Community", "Facility"));
        assertRadio(swahili, "testing_site", "Mahali huduma ya upimaji ilipofanyika", List.of("community", "facility"),
                List.of("Jamii", "Kituoni"));
        assertRadio(english, "hiv_status", "HIV testing results", RESULTS,
                List.of("Negative", "Positive", "Inconclusive", "Refuse to receive the results", "Known positive"));
        assertRadio(swahili, "hiv_status", "Majibu baada ya kupima VVU", RESULTS,
                List.of("Hasi", "Chanya", "Majibu tata", "Amekataa kupokea majibu", "Tayari ana maambukizi"));
        assertRadio(english, CTC_SERVICES, "CTC services", CTC_ANSWERS,
                List.of("Enrolled but not initiated on ART", "Enrolled and initiated on ART"));
        assertRadio(swahili, CTC_SERVICES, "Huduma za CTC", CTC_ANSWERS,
                List.of("Ameandikishwa CTC hajaanza ART", "Ameandikishwa na ameanzishiwa ART"));
    }

    @Test
    public void positiveAndKnownPositiveRequireAnIdForBothExistingChoices() throws Exception {
        JSONObject form = form();
        assertNull(field(form, "client_type"));
        assertNull(field(form, "received_test_results"));
        assertEquals("CTC services", field(form, CTC_SERVICES).getString("label"));
        assertEquals("CTC ID #", field(form, CTC_NUMBER).getString("hint"));
        assertTrue(field(form, CTC_NUMBER).getJSONObject("v_required").getBoolean(VALUE));
        assertEquals(2, field(form, CTC_SERVICES).getJSONArray("options").length());

        Rules rules = relevanceRules();
        Facts facts = new Facts();
        for (String result : List.of("positive", "known_positive")) {
            facts.put("step1_hiv_status", result);
            facts.put("step1_ctc_services", "");
            assertTrue(relevant(rules, CTC_SERVICES, facts));
            assertFalse(relevant(rules, CTC_NUMBER, facts));
            for (String answer : CTC_ANSWERS) {
                facts.put("step1_ctc_services", answer);
                assertTrue(relevant(rules, CTC_NUMBER, facts));
            }
        }
        for (String result : List.of("negative", "inconclusive", REFUSED_RESULTS, "")) {
            facts.put("step1_hiv_status", result);
            assertFalse(relevant(rules, CTC_SERVICES, facts));
            assertFalse(relevant(rules, CTC_NUMBER, facts));
        }
    }

    @Test
    public void hivstOnlyAndNotTestedSkipSiteAndResult() throws Exception {
        Rules rules = relevanceRules();
        Facts facts = new Facts();
        for (String testedHiv : List.of("", "no", "yes")) {
            facts.put("step1_tested_hiv", testedHiv);
            assertEquals("yes".equals(testedHiv), relevant(rules, "previous_hiv_testing_method", facts));
            for (String method : List.of("", "not_tested", "hivst", "hiv_cv_test", "hivst_and_hiv_cv_test", "other_method")) {
                facts.put("step1_previous_hiv_testing_method", method);
                boolean expected = "yes".equals(testedHiv)
                        && List.of("hiv_cv_test", "hivst_and_hiv_cv_test", "other_method").contains(method);
                assertEquals(expected, relevant(rules, "testing_site", facts));
                assertEquals(expected, relevant(rules, "hiv_status", facts));
            }
        }
        assertFalse(field(form(), "kits_distributed").has("relevance"));
    }

    @Test
    public void validatesOnlyTheTwoApprovedLayoutsAndFormatsWithoutParsingAsANumber() throws Exception {
        JSONObject id = field(form(), CTC_NUMBER);
        Pattern regex = Pattern.compile(id.getJSONObject("v_regex").getString(VALUE));
        assertEquals("number", id.getString("edit_type"));
        assertTrue(regex.matcher(RAW_ID).matches());
        assertTrue(regex.matcher(CTC_ID).matches());
        assertEquals(CTC_ID, MarpHts.formatCtcId(RAW_ID));
        assertEquals(CTC_ID, MarpHts.formatCtcId(CTC_ID));
        for (String invalid : List.of("", "0203010000012", "020301000001234", "0-203-0100-000123",
                "02-03-0100-00012a", "02-03-0100-000123 ", "02-03-0100-000123\n", " O2030100000123")) {
            assertFalse(invalid, regex.matcher(invalid).matches());
            assertEquals(invalid, MarpHts.formatCtcId(invalid));
        }
    }

    @Test
    public void savedIdAndEnrollmentRoundTripAsExistingObservations() throws Exception {
        for (String result : List.of("positive", "known_positive")) {
            for (String answer : CTC_ANSWERS) {
                BaseKvpVisitAction action = open("", Map.of());
                action.setJsonPayload(answered(result, answer, RAW_ID).toString());
                Event event = eventFrom(action);
                Obs id = observation(event, CTC_NUMBER);
                assertEquals(CTC_NUMBER, id.getFieldCode());
                assertEquals(List.of(CTC_ID), id.getValues());
                assertEquals(List.of(answer), observation(event, CTC_SERVICES).getValues());

                JSONObject reopened = payload(open(result, details(event)));
                assertEquals(CTC_ID, field(reopened, CTC_NUMBER).getString(VALUE));
                assertEquals(answer, field(reopened, CTC_SERVICES).getString(VALUE));
                assertEquals(result, field(reopened, "hiv_status").getString(VALUE));
                assertEquals("yes", reopened.getJSONObject("global").getString("editing_saved_hts"));
            }
        }
    }

    @Test
    public void resultsWithoutConfirmedPositiveDropStaleCtcValuesBeforeObservationMapping() throws Exception {
        BaseKvpVisitAction action = open("", Map.of());
        JSONObject form = answered("positive", CTC_ANSWERS.get(0), CTC_ID);
        action.setJsonPayload(form.toString());
        assertEquals(List.of(CTC_ID), observation(eventFrom(action), CTC_NUMBER).getValues());
        for (String result : List.of("negative", "inconclusive", REFUSED_RESULTS, "")) {
            field(form, "hiv_status").put(VALUE, result);
            action.setJsonPayload(form.toString());
            assertFalse(field(payload(action), CTC_SERVICES).has(VALUE));
            assertFalse(field(payload(action), CTC_NUMBER).has(VALUE));
            assertNull(observation(eventFrom(action), CTC_SERVICES));
            assertNull(observation(eventFrom(action), CTC_NUMBER));
        }
    }

    @Test
    public void refusalRoundTripsAndKeepsHtsAvailableWithoutKnownStatusRouting() throws Exception {
        BaseKvpVisitAction action = open("", Map.of());
        action.setJsonPayload(answered(REFUSED_RESULTS, CTC_ANSWERS.get(0), CTC_ID).toString());
        Event event = eventFrom(action);
        Obs result = observation(event, "hiv_status");
        assertEquals("hiv_status", result.getFieldCode());
        assertEquals(List.of(REFUSED_RESULTS), result.getValues());
        assertEquals(BaseKvpVisitAction.Status.COMPLETED, action.getActionStatus());

        JSONObject reopened = payload(open(REFUSED_RESULTS, details(event)));
        assertEquals(REFUSED_RESULTS, field(reopened, "hiv_status").getString(VALUE));
        assertFalse(field(reopened, CTC_SERVICES).has(VALUE));
        assertFalse(field(reopened, CTC_NUMBER).has(VALUE));

        Rules rules = relevanceRules();
        Facts facts = new Facts();
        facts.put("global_hiv_status", REFUSED_RESULTS);
        facts.put("global_editing_saved_hts", "no");
        facts.put("step1_hiv_status", REFUSED_RESULTS);
        assertTrue(relevant(rules, "tested_hiv", facts));
        assertFalse(relevant(rules, "enroll_prep_services", facts));
        JSONObject prepPrompt = field(reopened, "prompt_for_hiv_negative")
                .getJSONObject("relevance").getJSONObject("step1:hiv_status");
        assertEquals("equalTo(., \"negative\")", prepPrompt.getString("ex"));
        assertFalse(MarpHts.isPositiveResult(REFUSED_RESULTS));
    }

    @Test
    public void reopensNegativeAndInconclusiveRecordsUsingTheOriginalCodes() throws Exception {
        for (String result : List.of("negative", "inconclusive")) {
            BaseKvpVisitAction action = open("", Map.of());
            action.setJsonPayload(answered(result, "", "").toString());
            Event event = eventFrom(action);
            assertEquals(List.of(result), observation(event, "hiv_status").getValues());
            assertEquals(result, field(payload(open(result, details(event))), "hiv_status").getString(VALUE));
        }
    }

    @Test
    public void legacyVisitOpensWithItsRecordedResultAndPreservesRetiredObservationsOnResave() throws Exception {
        BaseKvpVisitAction action = open("", Map.of());
        action.setJsonPayload(answered("positive", CTC_ANSWERS.get(0), "").toString());
        Event legacy = eventFrom(action);
        for (String key : List.of("client_type", "received_test_results")) {
            Obs obs = new Obs();
            obs.setFormSubmissionField(key);
            obs.setFieldCode(key);
            obs.setValues(List.of("legacy-answer"));
            obs.setHumanReadableValues(List.of("legacy-answer"));
            legacy.addObs(obs);
        }

        JSONObject reopened = payload(open("positive", details(legacy)));
        assertEquals("positive", field(reopened, "hiv_status").getString(VALUE));
        assertFalse(field(reopened, CTC_NUMBER).has(VALUE));
        assertNull(field(reopened, "client_type"));
        assertNull(field(reopened, "received_test_results"));
        Facts facts = new Facts();
        facts.put("global_hiv_status", "positive");
        facts.put("global_editing_saved_hts", reopened.getJSONObject("global").getString("editing_saved_hts"));
        Rules rules = relevanceRules();
        assertTrue(relevant(rules, "tested_hiv", facts));
        facts.put("global_editing_saved_hts", "no");
        assertFalse(relevant(rules, "tested_hiv", facts));

        Event replacement = new Event();
        MarpHts.retainRemovedAnswers(legacy, replacement);
        assertEquals(2, replacement.getObs().size());
        assertEquals(List.of("legacy-answer"), observation(replacement, "client_type").getValues());
        assertEquals(List.of("legacy-answer"), observation(replacement, "received_test_results").getValues());
    }

    private static JSONObject form() throws Exception {
        return new JSONObject(new String(Files.readAllBytes(ASSETS.resolve("json.form/kvp_hts.json")),
                StandardCharsets.UTF_8));
    }

    private static JSONObject answered(String result, String ctcServices, String id) throws Exception {
        JSONObject form = form();
        field(form, "tested_hiv").put(VALUE, "yes");
        field(form, "previous_hiv_testing_method").put(VALUE, "hiv_cv_test");
        field(form, "hiv_status").put(VALUE, result);
        field(form, CTC_SERVICES).put(VALUE, ctcServices);
        field(form, CTC_NUMBER).put(VALUE, id);
        return form;
    }

    private static JSONObject field(JSONObject form, String key) throws Exception {
        return JsonFormUtils.getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), key);
    }

    private static JSONObject payload(BaseKvpVisitAction action) throws Exception {
        return new JSONObject(action.getJsonPayload());
    }

    private static void assertRadio(JSONObject form, String key, String label, List<String> codes,
                                    List<String> texts) throws Exception {
        JSONObject field = field(form, key);
        assertEquals(label, field.getString("label"));
        JSONArray options = field.getJSONArray("options");
        assertEquals(codes.size(), options.length());
        for (int i = 0; i < codes.size(); i++) {
            JSONObject option = options.getJSONObject(i);
            assertEquals(codes.get(i), option.getString("key"));
            assertEquals(codes.get(i), option.getString("openmrs_entity_id"));
            assertEquals(texts.get(i), option.getString("text"));
        }
    }

    private static Context localizedContext(String directory) throws Exception {
        Path stringsFile = ASSETS.resolveSibling("res").resolve(directory).resolve("strings.xml");
        NodeList strings = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(stringsFile.toFile()).getElementsByTagName("string");
        Map<Integer, String> texts = new HashMap<>();
        for (int i = 0; i < strings.getLength(); i++) {
            Element element = (Element) strings.item(i);
            String name = element.getAttribute("name");
            if (name.startsWith("marp_hts_") || REFUSED_RESULTS.equals(name)) {
                texts.put(R.string.class.getField(name).getInt(null), element.getTextContent());
            }
        }
        Context context = mock(Context.class);
        when(context.getString(anyInt())).thenAnswer(invocation -> texts.get(invocation.getArgument(0)));
        return context;
    }

    private static BaseKvpVisitAction open(String lastHivStatus, Map<String, List<VisitDetail>> details) throws Exception {
        Context context = mock(Context.class);
        when(context.getString(anyInt())).thenReturn("Localized label");
        return open(lastHivStatus, details, context);
    }

    private static BaseKvpVisitAction open(String lastHivStatus, Map<String, List<VisitDetail>> details,
                                           Context context) throws Exception {
        return new BaseKvpVisitAction.Builder(context, "HTS")
                .withFormName("kvp_hts")
                .withJsonPayload(form().toString())
                .withDetails(details)
                .withHelper(new KvpHtsActionHelper(lastHivStatus))
                .build();
    }

    private static Event eventFrom(BaseKvpVisitAction action) throws Exception {
        Event event = new Event();
        JSONArray fields = payload(action).getJSONObject("step1").getJSONArray("fields");
        for (int i = 0; i < fields.length(); i++) {
            JsonFormUtils.addObservation(event, fields.getJSONObject(i));
        }
        return event;
    }

    private static Map<String, List<VisitDetail>> details(Event event) throws Exception {
        return NCUtil.eventsObsToDetails(event.getObs(), "synthetic-visit", "synthetic-client");
    }

    private static Obs observation(Event event, String key) {
        List<Obs> observations = event.getObs();
        return observations == null ? null : observations.stream()
                .filter(obs -> key.equals(obs.getFormSubmissionField())).findFirst().orElse(null);
    }

    private static Rules relevanceRules() throws Exception {
        return relevanceRules("kvp_hts_relevance.yml");
    }

    private static Rules relevanceRules(String filename) throws Exception {
        try (Reader reader = Files.newBufferedReader(ASSETS.resolve("rule").resolve(filename))) {
            return new MVELRuleFactory(new YamlRuleDefinitionReader()).createRules(reader);
        }
    }

    private static boolean relevant(Rules rules, String key, Facts facts) {
        for (Rule rule : rules) {
            if (rule.getName().equals("step1_" + key)) {
                return rule.evaluate(facts);
            }
        }
        throw new AssertionError("No relevance rule for " + key);
    }

    @RunWith(RobolectricTestRunner.class)
    @Config(application = Application.class, sdk = 28)
    public static class NativeForm {
        private static final String CLIENT = "synthetic-marp-client";
        private static final String BIOMEDICAL = Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
        private static final Gson GSON = new Gson();

        @Test
        public void checkedDefaultsRequireSiteAndKitAndSaveThroughTheOrdinaryMapper() throws Exception {
            for (String locale : List.of("en", "sw")) {
                RuntimeEnvironment.setQualifiers(locale);
                Context context = RuntimeEnvironment.getApplication();
                BaseKvpVisitAction action = open("", Map.of(), context);
                String maternalStatus = "en".equals(locale) ? MarpPregnancyStatus.PREGNANT
                        : MarpPregnancyStatus.BREASTFEEDING;
                boolean eligible = MarpHtsSuggestion.isEligible(MarpPregnancyScreening.GROUP_CODE, maternalStatus);
                assertTrue(maternalStatus, eligible);
                JSONObject saved;
                try (ActivityController<MarpHtsFormActivity> controller = openNative(action, eligible)) {
                    MarpHtsFormActivity activity = controller.get();
                    assertChecked(activity, "tested_hiv", "yes");
                    assertChecked(activity, "previous_hiv_testing_method", "hiv_cv_test");
                    assertChecked(activity, "hiv_status", "negative");
                    assertNull(activity.getFormDataView("step1:" + VERIFY_SUGGESTION));
                    String rulePath = "rule/marp_hts_suggestion_relevance.yml";
                    try (InputStream rules = activity.getAssets().open(rulePath)) {
                        assertEquals("Native rule asset", Files.readString(ASSETS.resolve(rulePath)),
                                new String(rules.readAllBytes(), StandardCharsets.UTF_8));
                    }
                    JSONObject prepPrompt = field(activity.getmJSONObject(), "prompt_for_hiv_negative");
                    assertFalse(prepPrompt.getBoolean("is_visible"));

                    rejectSave(activity, "testing_site");
                    choose(activity, "testing_site", "facility");
                    rejectSave(activity, "kits_distributed");
                    choose(activity, "kits_distributed", "no");
                    assertTrue(prepPrompt.getBoolean("is_visible"));
                    saved = save(activity);
                }
                action.setJsonPayload(saved.toString());
                Event event = submitAndCheckDownstream(action, true);
                assertEquals(List.of("hiv_cv_test"), observation(event, "previous_hiv_testing_method").getValues());
                assertEquals(List.of("facility"), observation(event, "testing_site").getValues());
                assertEquals(List.of("no"), observation(event, "kits_distributed").getValues());
                assertNull(observation(event, VERIFY_SUGGESTION));

                Map<String, List<VisitDetail>> history = details(eventFrom(action));
                BaseKvpVisitAction reopened = open("negative", history, context);
                try (ActivityController<MarpHtsFormActivity> controller = openNative(reopened, false)) {
                    assertChecked(controller.get(), "tested_hiv", "yes");
                    assertChecked(controller.get(), "previous_hiv_testing_method", "hiv_cv_test");
                    assertChecked(controller.get(), "hiv_status", "negative");
                }
            }
        }

        @Test
        public void issue363OrdinaryHtsRecordsOnlyAnExplicitHivDate() throws Exception {
            for (String locale : List.of("en", "sw")) {
                RuntimeEnvironment.setQualifiers(locale);
                BaseKvpVisitAction action = open("", Map.of(), RuntimeEnvironment.getApplication());
                try (ActivityController<MarpHtsFormActivity> controller = openNative(action, true)) {
                    MarpHtsFormActivity activity = controller.get();
                    choose(activity, "testing_site", "facility");
                    choose(activity, "kits_distributed", "no");
                    EditText date = (EditText) activity.getFormDataView("step1:" + MarpHts.TEST_DATE);
                    assertTrue(date.isShown());
                    assertEquals("sw".equals(locale) ? "Tarehe halisi ya kupima VVU" : "Actual HIV test date",
                            date.getHint().toString());
                    assertEquals("", date.getText().toString());
                    date.setText("26-11-2026");
                    date.setTag(com.vijay.jsonwizard.R.id.locale_independent_value, "26-11-2026");
                    action.setJsonPayload(save(activity).toString());
                }
                Event event = submitAndCheckDownstream(action, true);
                assertEquals(List.of("26-11-2026"), observation(event, MarpHts.TEST_DATE).getValues());
            }
        }

        @Test
        public void openingCancellingAndSubmittingWithoutSavingHtsDoNotSupplyEvidence() throws Exception {
            Context context = RuntimeEnvironment.getApplication();
            BaseKvpVisitAction action = open("", Map.of(), context);
            String original = action.getJsonPayload();
            try (ActivityController<MarpHtsFormActivity> controller = openNative(action, true)) {
                MarpHtsFormActivity activity = controller.get();
                assertEquals(original, action.getJsonPayload());
                activity.onBackPressed();
                shadowOf(Looper.getMainLooper()).idle();
                assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).getResultCode());
                assertNull(shadowOf(activity).getResultIntent());
            }
            assertEquals(original, action.getJsonPayload());
            Event event = submitAndCheckDownstream(action, false);
            for (String key : List.of("tested_hiv", "previous_hiv_testing_method", "hiv_status", "testing_site",
                    "kits_distributed", VERIFY_SUGGESTION)) {
                assertNull(observation(event, key));
            }
        }

        @Test
        public void editsClearDependentAnswersAndSaveTheProviderSelection() throws Exception {
            Context context = RuntimeEnvironment.getApplication();
            BaseKvpVisitAction action = open("", Map.of(), context);
            try (ActivityController<MarpHtsFormActivity> controller = openNative(action, true)) {
                MarpHtsFormActivity activity = controller.get();
                choose(activity, "testing_site", "community");
                choose(activity, "previous_hiv_testing_method", "other_method");
                rejectSave(activity, "other_previous_hiv_testing_method");
                EditText other = (EditText) activity.getFormDataView("step1:other_previous_hiv_testing_method");
                assertTrue(other.isShown());
                other.setText("Synthetic method");
                settle(activity);
                choose(activity, "previous_hiv_testing_method", "hivst");
                assertHiddenAndEmpty(activity, "other_previous_hiv_testing_method");
                assertHiddenAndEmpty(activity, "testing_site");
                assertHiddenAndEmpty(activity, "hiv_status");
                choose(activity, "previous_hiv_testing_method", "hiv_cv_test");
                assertFalse(radio(activity, "hiv_status", "negative").isChecked());
                assertFalse(radio(activity, "testing_site", "community").isChecked());

                choose(activity, "tested_hiv", "no");
                assertHiddenAndEmpty(activity, "previous_hiv_testing_method");
                assertHiddenAndEmpty(activity, "hiv_status");
                assertHiddenAndEmpty(activity, "testing_site");
                choose(activity, "kits_distributed", "yes"); // Independently reportable on the ordinary HTS form.
                action.setJsonPayload(save(activity).toString());
            }
            Event event = eventFrom(action);
            assertEquals(List.of("no"), observation(event, "tested_hiv").getValues());
            assertEquals(List.of("yes"), observation(event, "kits_distributed").getValues());
            assertNull(observation(event, "previous_hiv_testing_method"));
            assertNull(observation(event, "hiv_status"));
            assertNull(observation(event, "testing_site"));
            JSONObject reopened = payload(open("", details(event), context));
            assertSame(reopened, MarpHtsSuggestion.forDisplay(reopened, context));
        }

        private static Event submitAndCheckDownstream(BaseKvpVisitAction action, boolean hasResult) throws Exception {
            KvpLibrary previous = ReflectionHelpers.getStaticField(KvpLibrary.class, "instance");
            KvpLibrary library = mock(KvpLibrary.class);
            VisitDetailsRepository detailRepository = mock(VisitDetailsRepository.class);
            when(library.visitDetailsRepository()).thenReturn(detailRepository);
            when(library.getSourceDateFormat()).thenReturn("dd-MM-yyyy");
            when(library.getSaveDateFormat()).thenReturn("yyyy-MM-dd");
            ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", library);
            try {
                Event event = KvpJsonFormUtils.processVisitJsonForm(mock(AllSharedPreferences.class), CLIENT,
                        BIOMEDICAL, Map.of("HTS", action.getJsonPayload()), "ec_kvp_bio_medical_services");
                Calendar day = Calendar.getInstance(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
                day.clear();
                day.set(2026, Calendar.NOVEMBER, 26, 9, 0);
                event.setEventDate(day.getTime());
                event.setFormSubmissionId("synthetic-biomedical-submission");
                event.addObs(new Obs("concept", "text", "kvp_visit_date", "", List.of("26-11-2026"),
                        List.of("26-11-2026"), null, "kvp_visit_date"));
                Visit source = NCUtil.eventToVisit(event, "synthetic-visit");
                source.setJson(GSON.toJson(event));
                source.setProcessed(true);
                when(detailRepository.getPrEPVisitDetails(source.getVisitId())).thenReturn(source.getVisitDetails().values()
                        .stream().flatMap(List::stream).collect(Collectors.toList()));
                VisitRepository visits = mock(VisitRepository.class);
                when(visits.getVisits(CLIENT, BIOMEDICAL)).thenReturn(List.of(source));
                when(visits.getVisitByVisitId(source.getVisitId())).thenReturn(source);
                Visit selected = new Visit();
                selected.setVisitId("synthetic-prep-visit");
                selected.setFormSubmissionId("synthetic-prep-submission");
                selected.setBaseEntityId(CLIENT);
                selected.setVisitType(Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT);
                // The ordinary reader requires the existing prepared-screening marker.
                JSONObject screening = new JSONObject(Files.readString(ASSETS.resolve("json.form/prep_screening.json")));
                screening.put("prep_sti_preparation", new JSONObject()
                        .put("card", Constants.PrEP_FOLLOWUP_FORMS.SCREENING).put("includes_sti", true));
                Event emptyScreening = new Event();
                emptyScreening.setObs(List.of());
                JSONObject next = PrEPScreeningHtsPrefill.withSuggestion(screening, selected, emptyScreening, CLIENT,
                        day, visits, RuntimeEnvironment.getApplication(), true, null);
                if (hasResult) {
                    assertEquals(List.of("negative"), observation(event, "hiv_status").getValues());
                    assertEquals("negative", field(next, "prep_hiv_result").optString(VALUE));
                    assertTrue(PrEPScreeningHtsPrefill.hasMarpSuggestion(next));
                    assertEquals("", field(next, "prep_hiv_test_date").optString(VALUE));
                    verifyActualDateRequired(next, selected, emptyScreening, visits, day);
                } else {
                    assertSame(screening, next);
                }
                return event;
            } finally {
                ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", previous);
            }
        }

        private static void verifyActualDateRequired(JSONObject prepared, Visit selected, Event saved,
                                                     VisitRepository visits, Calendar day) throws Exception {
            LocalDate clinicDay = new LocalDate(2026, 11, 26);
            JSONObject returned = new JSONObject(prepared.toString());
            assertEquals("marp", field(prepared, "prep_hiv_result_source").optString(VALUE));
            assertEquals("", field(prepared, "prep_hiv_actual_test_date").optString(VALUE));
            try {
                PrEPScreeningHivHistory.prepareSave(
                        prepared.toString(), returned.toString(), clinicDay);
                fail("The Biomedical service day alone must not validate an HIV test date");
            } catch (JSONException expected) {
                assertEquals("Invalid actual PrEP HIV test date", expected.getMessage());
            }

            String actualDay = "25-11-2026";
            field(returned, "prep_hiv_actual_test_date").put(VALUE, actualDay);
            field(returned, "prep_hiv_test_date").put(VALUE, actualDay);
            PrEPScreeningHtsPrefill.verifyMarpSuggestionSave(prepared, returned, selected, saved,
                    visits, day, clinicDay, null);
            String payload = PrEPScreeningHivHistory.prepareSave(
                    prepared.toString(), returned.toString(), clinicDay);
            assertEquals(actualDay, field(new JSONObject(payload), "prep_hiv_test_date").optString(VALUE));
        }

        private static ActivityController<MarpHtsFormActivity> openNative(BaseKvpVisitAction action, boolean eligible)
                throws Exception {
            KvpBioMedicalServiceActivity biomedical = Robolectric.buildActivity(KvpBioMedicalServiceActivity.class).get();
            KvpBioMedicalServiceInteractor interactor = mock(KvpBioMedicalServiceInteractor.class, CALLS_REAL_METHODS);
            ReflectionHelpers.setField(interactor, "context", biomedical);
            ReflectionHelpers.setField(interactor, "offerHtsSuggestion", eligible);
            ReflectionHelpers.setField(biomedical, "biomedicalInteractor", interactor);
            biomedical.startFormActivity(payload(action));
            Intent intent = shadowOf(biomedical).getNextStartedActivityForResult().intent;
            assertEquals(MarpHtsFormActivity.class.getName(), intent.getComponent().getClassName());
            ActivityController<MarpHtsFormActivity> controller =
                    Robolectric.buildActivity(MarpHtsFormActivity.class, intent).setup();
            settle(controller.get());
            return controller;
        }

        private static RadioButton radio(MarpHtsFormActivity activity, String key, String option) {
            RadioGroup group = (RadioGroup) activity.getFormDataView("step1:" + key);
            assertNotNull(key, group);
            for (int i = 0; i < group.getChildCount(); i++) {
                View item = group.getChildAt(i);
                if (option.equals(item.getTag(com.vijay.jsonwizard.R.id.childKey))) {
                    int id = (int) item.getTag(com.vijay.jsonwizard.R.id.native_radio_button_view_id);
                    return item.findViewById(id);
                }
            }
            throw new AssertionError(key + " / " + option);
        }

        private static void assertChecked(MarpHtsFormActivity activity, String key, String option) {
            RadioButton button = radio(activity, key, option);
            assertTrue(key, button.isShown() && button.isEnabled() && button.isChecked());
        }

        private static void choose(MarpHtsFormActivity activity, String key, String option) throws Exception {
            RadioButton button = radio(activity, key, option);
            assertTrue(key, button.isShown() && button.isEnabled());
            button.performClick();
            settle(activity);
        }

        private static void assertHiddenAndEmpty(MarpHtsFormActivity activity, String key) throws Exception {
            assertFalse(key, activity.getFormDataView("step1:" + key).isShown());
            assertEquals(key, "", field(activity.getmJSONObject(), key).optString(VALUE));
        }

        private static void rejectSave(MarpHtsFormActivity activity, String key) {
            JsonFormFragment fragment = pressSave(activity);
            assertNull(shadowOf(activity).getResultIntent());
            assertTrue(key, fragment.getPresenter().getInvalidFields().keySet().stream()
                    .anyMatch(address -> address.endsWith(":" + key)));
        }

        private static JSONObject save(MarpHtsFormActivity activity) throws Exception {
            JsonFormFragment fragment = pressSave(activity);
            assertEquals(fragment.getPresenter().getInvalidFields().keySet().toString(),
                    Activity.RESULT_OK, shadowOf(activity).getResultCode());
            return new JSONObject(shadowOf(activity).getResultIntent().getStringExtra("json"));
        }

        private static JsonFormFragment pressSave(MarpHtsFormActivity activity) {
            JsonFormFragment fragment = (JsonFormFragment) activity.getSupportFragmentManager()
                    .findFragmentById(com.vijay.jsonwizard.R.id.container);
            assertNotNull(fragment);
            fragment.onOptionsItemSelected(new RoboMenuItem(com.vijay.jsonwizard.R.id.action_save));
            shadowOf(Looper.getMainLooper()).idle();
            return fragment;
        }

        private static void settle(MarpHtsFormActivity activity) throws Exception {
            for (int i = 0; i < 2; i++) {
                CountDownLatch queued = new CountDownLatch(1);
                activity.getAppExecutors().diskIO().execute(queued::countDown);
                assertTrue(queued.await(5, TimeUnit.SECONDS));
                shadowOf(Looper.getMainLooper()).idle();
            }
        }
    }
}
