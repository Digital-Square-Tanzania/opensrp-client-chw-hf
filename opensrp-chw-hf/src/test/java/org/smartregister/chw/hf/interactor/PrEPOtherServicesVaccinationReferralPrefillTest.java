package org.smartregister.chw.hf.interactor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT;

import android.app.Application;
import android.content.Context;
import android.preference.PreferenceManager;

import com.google.gson.Gson;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesActionHelper;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, application = Application.class, sdk = 28)
public class PrEPOtherServicesVaccinationReferralPrefillTest {
    private static final String CLIENT = "synthetic-vaccination-client";
    private static final String SOURCE = "other_services_referrals_provided";
    private static final String COVID = "covid_vaccination";
    private static final String REFERRALS = "services_and_referral";
    private static final String VACCINATION = "vaccination";
    private static final String OTHER = "services_and_referral_other";
    private static final Instant SUBMITTED_AT = Instant.parse("2026-11-27T02:30:00Z");
    private static final Gson GSON = new Gson();
    private final Locale originalLocale = Locale.getDefault();

    @After
    public void restoreLocale() {
        Locale.setDefault(originalLocale);
    }

    @Test
    public void fillsOnlyTheVaccinationReferralUsingTheSelectedAppLanguage() throws Exception {
        JSONObject form = prepared();
        Visit visit = source(SOURCE, COVID);
        String originalForm = form.toString();
        String originalEvent = visit.getJson();
        assertProjection(project("en", "sw", form, visit), Set.of(VACCINATION), "COVID vaccination", null);
        assertProjection(project("sw", "en", form, visit), Set.of(VACCINATION), "Chanjo ya UVIKO", null);
        assertEquals(originalForm, form.toString());
        assertEquals(originalEvent, visit.getJson());
    }

    @Test
    public void fillsIndependentSpecifyFieldsInEitherSavedOrder() throws Exception {
        JSONObject form = prepared();
        for (Visit visit : List.of(source(SOURCE, COVID, "cecap"), source(SOURCE, "cecap", COVID))) {
            assertProjection(project("en", "sw", form, visit), Set.of(VACCINATION, "other"),
                    "COVID vaccination", "CECAP");
            assertProjection(project("sw", "en", form, visit), Set.of(VACCINATION, "other"),
                    "Chanjo ya UVIKO", "Saratani ya shingo ya kizazi");
        }
    }

    @Test
    public void retainsCodedReferralsAndOrdersTheOthersCaptions() throws Exception {
        Visit visit = source(SOURCE, "mat", "psychosocial", "cecap", COVID, "sti");
        assertProjection(project("sw", "en", prepared(), visit), Set.of(VACCINATION, "sti", "psychosocial", "other"),
                "Chanjo ya UVIKO", "Saratani ya shingo ya kizazi\nHuduma za MAT");
    }

    @Test
    public void projectsExplicitNoneAloneAndKeepsTheSavedProviderChoiceOnReopen() throws Exception {
        for (String app : List.of("en", "sw")) {
            JSONObject form = prepared();
            Visit visit = source(SOURCE, "none", "legal_service", "mat", COVID);
            var suggestion = project(app, app, form, visit);
            assertProjection(suggestion, Set.of("none"), null, null);
            JSONObject launch = PrEPOtherServicesActionHelper.withMarpSuggestions(form, Map.of(), suggestion);
            assertEquals(Set.of("none"), checkedReferralCodes(launch));
            assertFalse(PrEPOtherServicesActionHelper.canSuggestReferral(launch));
            assertProjection(project(app, app, form, source(SOURCE, "none")), Set.of("none"), null, null);

            Event submitted = new Event();
            submitted.addObs(new Obs().withFormSubmissionField(REFERRALS).withFieldCode(REFERRALS)
                    .withValues(List.of("sti")));
            Event saved = GSON.fromJson(GSON.toJson(submitted), Event.class);
            JSONObject reopened = PrEPOtherServicesActionHelper.withSavedReferral(form, saved.getObs(), Set.of());
            assertEquals(Set.of("sti"), checkedReferralCodes(reopened));
            assertFalse(PrEPOtherServicesActionHelper.canSuggestReferral(reopened));
        }
    }

    @Test
    public void usesTheClinicDayAcrossMidnightAndSuppressesSuggestionsForAnEarlierDraft() throws Exception {
        Instant now = Instant.parse("2026-12-12T21:01:00Z"); // 00:01 the next clinic day
        Calendar serviceDay = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        serviceDay.setTime(Date.from(now));
        Calendar referralDay = PrEPOtherServicesCodedReferralPrefill.currentReferralDay(Date.from(now), serviceDay);
        assertNotNull(referralDay);
        Visit previous = source(SOURCE, "legal_service");
        previous.setDate(Date.from(now.minusSeconds(120)));
        Visit today = source(SOURCE, "mat");
        today.setDate(Date.from(now));
        Context context = selectLanguage("en", "sw");
        assertTrue(PrEPOtherServicesCodedReferralPrefill.withAdditionalReferrals(
                prepared(), Map.of(), List.of(previous), CLIENT, referralDay, context).isEmpty());
        assertProjection(PrEPOtherServicesCodedReferralPrefill.withAdditionalReferrals(
                prepared(), Map.of(), List.of(previous, today), CLIENT, referralDay, context),
                Set.of("other"), null, "MAT");

        serviceDay.setTime(previous.getDate());
        assertNull(PrEPOtherServicesCodedReferralPrefill.currentReferralDay(Date.from(now), serviceDay));
    }

    @Test
    public void bindsPackagedReferralOptionsByCodeAfterReordering() throws Exception {
        JSONObject form = prepared();
        JSONObject referrals = field(form, REFERRALS);
        JSONArray original = referrals.getJSONArray("options");
        JSONArray reversed = new JSONArray();
        for (int index = original.length() - 1; index >= 0; index--) {
            reversed.put(original.getJSONObject(index));
        }
        referrals.put("options", reversed);
        Set<String> exactCodes = Set.of("rch", "psychosocial", "legal_service", "iga1", "sti");
        for (String app : List.of("en", "sw")) {
            for (String code : exactCodes) {
                var suggestion = project(app, app, form, source(SOURCE, code));
                JSONObject launch = PrEPOtherServicesActionHelper.withMarpSuggestions(form, Map.of(), suggestion);
                assertEquals(Set.of(code), checkedReferralCodes(launch));
            }
        }
    }

    @Test
    public void skipsVaccinationWhenThePreparedChoiceIsUnavailableOrReadOnly() throws Exception {
        JSONObject missingChoice = prepared();
        JSONObject readOnly = prepared();
        JSONArray options = field(missingChoice, REFERRALS).getJSONArray("options");
        for (int index = 0; index < options.length(); index++) {
            if (VACCINATION.equals(options.getJSONObject(index).getString("key"))) {
                options.remove(index);
                field(readOnly, REFERRALS).getJSONArray("options").getJSONObject(index).put("read_only", true);
                break;
            }
        }
        Visit visit = source(SOURCE, "cecap", COVID);
        assertProjection(project("en", "sw", missingChoice, visit), Set.of("other"), null, "CECAP");
        assertProjection(project("en", "sw", readOnly, visit), Set.of("other"), null, "CECAP");
    }

    @Test
    public void skipsVaccinationWhenSpecifyIsReadOnlyAlreadyAnsweredOrWronglyLinked() throws Exception {
        Visit visit = source(SOURCE, COVID, "sti");
        JSONObject readOnly = prepared();
        field(readOnly, VACCINATION).put("editable", false);
        JSONObject answered = prepared();
        field(answered, VACCINATION).put("value", "Existing provider text");
        JSONObject wrongRelevance = prepared();
        field(wrongRelevance, VACCINATION).put("relevance", field(wrongRelevance, OTHER).getJSONObject("relevance"));
        JSONObject optional = prepared();
        field(optional, VACCINATION).getJSONObject("v_required").put("value", false);
        for (JSONObject form : List.of(readOnly, answered, wrongRelevance, optional)) {
            assertProjection(project("en", "sw", form, visit), Set.of("sti"), null, null);
        }
    }

    @Test
    public void ignoresServiceOnlyMalformedAndInexactSources() throws Exception {
        Visit wrongClient = source(SOURCE, COVID);
        wrongClient.setBaseEntityId("other-synthetic-client");
        Visit wrongDay = source(SOURCE, COVID);
        wrongDay.setDate(Date.from(SUBMITTED_AT.minusSeconds(86400)));
        Visit draft = source(SOURCE, COVID);
        draft.setFormSubmissionId(null);
        Visit wrongSubmission = source(SOURCE, COVID);
        wrongSubmission.setFormSubmissionId("other-synthetic-submission");
        Visit competing = source(SOURCE, "legal_service");
        competing.setVisitId("other-synthetic-visit");
        JSONObject form = prepared();
        assertTrue(project("en", "sw", form).isEmpty());
        for (Visit visit : List.of(source("other_services_provided", "covid_vaccine"), source(SOURCE, COVID, COVID),
                wrongClient, wrongDay, draft, wrongSubmission)) {
            assertTrue(project("en", "sw", form, visit).isEmpty());
        }
        assertTrue(project("en", "sw", form, source(SOURCE, COVID), competing).isEmpty());
    }

    private static JSONObject prepared() throws Exception {
        byte[] fixture = Files.readAllBytes(Paths.get("src/main/assets/json.form/prep_other_services.json"));
        return new JSONObject(new String(fixture, StandardCharsets.UTF_8));
    }

    @Test
    public void ignoresMarpPepWhilePreservingTheOtherReferralMappings() throws Exception {
        for (String app : List.of("en", "sw")) {
            String phone = "en".equals(app) ? "sw" : "en";
            JSONObject form = prepared();
            Visit pepOnly = source(SOURCE, "pep");
            String pepJson = pepOnly.getJson();
            assertTrue(project(app, phone, form, pepOnly).isEmpty());
            assertEquals(pepJson, pepOnly.getJson());
            Visit mixed = source(SOURCE, "mat", "sti", "pep", "cecap", "fp", "iga1", COVID, "vmmc",
                    "legal_service", "rch", "psychosocial", "hvbc");
            String stored = mixed.getJson();
            String vaccination = "en".equals(app) ? "COVID vaccination" : "Chanjo ya UVIKO";
            String other = "en".equals(app) ? "VMMC\nFamily Planning\nHepatitis B & C\nCECAP\nMAT"
                    : "VMMC\nUzazi wa Mpango\nHoma ya Ini B & C\nSaratani ya shingo ya kizazi\nHuduma za MAT";
            assertProjection(project(app, phone, form, mixed),
                    Set.of("other", VACCINATION, "psychosocial", "legal_service", "iga1", "sti", "rch"),
                    vaccination, other);
            JSONObject male = PrEPOtherServicesActionHelper.withMaternalOptions(form, "Male", List.of(), Map.of(), false);
            assertProjection(project(app, phone, male, mixed),
                    Set.of("other", VACCINATION, "psychosocial", "legal_service", "iga1", "sti"),
                    vaccination, other);
            assertEquals(stored, mixed.getJson());
        }
    }

    private static JSONObject field(JSONObject form, String key) throws Exception {
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        for (int index = 0; index < fields.length(); index++) {
            JSONObject field = fields.getJSONObject(index);
            if (key.equals(field.getString("key"))) {
                return field;
            }
        }
        throw new AssertionError(key);
    }

    private static Map<String, List<VisitDetail>> project(String app, String phone, JSONObject form, Visit... rows) {
        Context context = selectLanguage(app, phone);
        Calendar day = Calendar.getInstance(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
        day.setTime(Date.from(SUBMITTED_AT));
        List<Visit> visits = Arrays.asList(rows);
        var vmmc = PrEPOtherServicesVmmcPrefill.project(visits, CLIENT, day);
        return PrEPOtherServicesCodedReferralPrefill.withAdditionalReferrals(form, vmmc, visits, CLIENT, day, context);
    }

    private static Context selectLanguage(String app, String phone) {
        Locale.setDefault(Locale.forLanguageTag(phone));
        RuntimeEnvironment.setQualifiers(phone);
        Context context = RuntimeEnvironment.getApplication();
        assertTrue(PreferenceManager.getDefaultSharedPreferences(context).edit().putString("locale", app).commit());
        return context;
    }

    private static Set<String> checkedReferralCodes(JSONObject form) throws Exception {
        Set<String> codes = new HashSet<>();
        JSONArray options = field(form, REFERRALS).getJSONArray("options");
        for (int index = 0; index < options.length(); index++) {
            JSONObject option = options.getJSONObject(index);
            if (option.optBoolean("value")) {
                codes.add(option.getString("key"));
            }
        }
        return codes;
    }

    private static void assertProjection(Map<String, List<VisitDetail>> result, Set<String> codes,
                                         String vaccination, String other) {
        Set<String> fields = new HashSet<>(Set.of(REFERRALS));
        if (vaccination != null) fields.add(VACCINATION);
        if (other != null) fields.add(OTHER);
        assertEquals(fields, result.keySet());
        List<String> choices = Arrays.asList(detail(result, REFERRALS).split(","));
        assertEquals(codes, new HashSet<>(choices));
        assertEquals(codes.size(), choices.size());
        if (vaccination != null) assertEquals(vaccination, detail(result, VACCINATION));
        if (other != null) assertEquals(other, detail(result, OTHER));
    }

    private static String detail(Map<String, List<VisitDetail>> result, String key) {
        assertEquals(1, result.get(key).size());
        assertEquals(key, result.get(key).get(0).getVisitKey());
        return result.get(key).get(0).getDetails();
    }

    private static Visit source(String field, String... codes) {
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setEventType(KVP_OTHER_SERVICE_VISIT);
        event.setFormSubmissionId("synthetic-vaccination-submission");
        event.setObs(List.of(new Obs().withFormSubmissionField(field).withFieldCode(field)
                .withValues(new ArrayList<>(List.of(codes)))));
        Visit visit = new Visit();
        visit.setVisitId("synthetic-vaccination-visit");
        visit.setBaseEntityId(CLIENT);
        visit.setVisitType(KVP_OTHER_SERVICE_VISIT);
        visit.setFormSubmissionId(event.getFormSubmissionId());
        visit.setDate(Date.from(SUBMITTED_AT));
        visit.setJson(GSON.toJson(event));
        return visit;
    }
}
