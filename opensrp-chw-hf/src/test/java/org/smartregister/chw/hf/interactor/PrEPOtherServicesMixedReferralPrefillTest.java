package org.smartregister.chw.hf.interactor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT;

import android.app.Application;
import android.content.Context;
import android.preference.PreferenceManager;

import com.google.gson.Gson;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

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
public class PrEPOtherServicesMixedReferralPrefillTest {
    private static final String CLIENT = "synthetic-mixed-client";
    private static final String SOURCE = "other_services_referrals_provided";
    private static final String REFERRALS = "services_and_referral";
    private static final String SPECIFY = "services_and_referral_other";
    private static final Instant SUBMITTED_AT = Instant.parse("2026-11-27T02:30:00Z");
    private static final Gson GSON = new Gson();

    private final Locale originalLocale = Locale.getDefault();

    @After
    public void restoreLocale() {
        Locale.setDefault(originalLocale);
    }

    @Test
    public void combinesStiAndTextInEnglishRegardlessOfSavedOrder() throws JSONException {
        Context context = selectLanguage("en", "sw");
        assertMixedStiAndText(context, "CECAP\nMAT");
    }

    @Test
    public void combinesStiAndTextInKiswahiliRegardlessOfSavedOrder() throws JSONException {
        Context context = selectLanguage("sw", "en");
        assertMixedStiAndText(context, "Saratani ya shingo ya kizazi\nHuduma za MAT");
    }

    @Test
    public void ordersAllTextReferralsByMarpFormAndAddsOthersOnce() throws JSONException {
        JSONObject form = prepared("other");
        Visit visit = source("mat", "cecap", "hvbc", "fp", "vmmc");
        assertProjection(project(selectLanguage("en", "sw"), form, visit), Set.of("other"),
                "VMMC\nFamily Planning\nHepatitis B & C\nCECAP\nMAT");
        assertProjection(project(selectLanguage("sw", "en"), form, visit), Set.of("other"),
                "VMMC\nUzazi wa Mpango\nHoma ya Ini B & C\nSaratani ya shingo ya kizazi\nHuduma za MAT");
    }

    @Test
    public void combinesOneTextWithOneCodedReferral() throws JSONException {
        Context context = selectLanguage("sw", "en");
        assertProjection(project(context, prepared("sti", "other"), source("hvbc", "sti")),
                Set.of("sti", "other"), "Homa ya Ini B & C");
    }

    @Test
    public void keepsCodedOnlyReferralsWithoutGeneratingOthers() throws JSONException {
        Context context = selectLanguage("en", "sw");
        assertProjection(project(context, prepared("other", "psychosocial", "sti"),
                source("sti", "psychosocial")), Set.of("sti", "psychosocial"), null);
    }

    @Test
    public void skipsUnavailableOptionsAndKeepsEligibleCodedReferral() throws JSONException {
        Context context = selectLanguage("en", "sw");
        Visit visit = source("mat", "rch", "sti");
        assertProjection(project(context, prepared("sti"), visit), Set.of("sti"), null);
        assertProjection(project(context, prepared("sti", "other"), visit), Set.of("sti", "other"), "MAT");
    }

    @Test
    public void ignoresWrongClientWrongDayDraftAndAmbiguousSubmissions() throws JSONException {
        Context context = selectLanguage("en", "sw");
        JSONObject form = prepared("sti", "other");
        Visit differentClient = source("sti", "mat");
        differentClient.setBaseEntityId("another-synthetic-client");
        Visit differentDay = source("sti", "mat");
        differentDay.setDate(Date.from(SUBMITTED_AT.minusSeconds(86400)));
        Visit draft = source("sti", "mat");
        draft.setFormSubmissionId(null);
        assertTrue(project(context, form, differentClient, differentDay, draft).isEmpty());

        Visit first = source("sti", "mat");
        Visit second = source("sti", "cecap");
        second.setVisitId("another-synthetic-visit");
        assertTrue(project(context, form, first, second).isEmpty());
    }

    @Test
    public void preservesOnlyTheLegacySingleVmmcSuggestionOnAnAlreadySavedCard() {
        Calendar clinicDay = Calendar.getInstance(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
        clinicDay.setTime(Date.from(SUBMITTED_AT));
        assertProjection(PrEPOtherServicesVmmcPrefill.project(List.of(source("vmmc")), CLIENT, clinicDay, true),
                Set.of("other"), "VMMC");
        assertTrue(PrEPOtherServicesVmmcPrefill.project(
                List.of(source("mat", "vmmc")), CLIENT, clinicDay, true).isEmpty());
    }

    private static void assertMixedStiAndText(Context context, String expected) throws JSONException {
        JSONObject form = prepared("sti", "other");
        for (Visit visit : List.of(source("sti", "cecap", "mat"), source("mat", "cecap", "sti"))) {
            String originalPayload = visit.getJson();
            assertProjection(project(context, form, visit), Set.of("sti", "other"), expected);
            assertEquals(originalPayload, visit.getJson());
        }
    }

    private static void assertProjection(Map<String, List<VisitDetail>> result, Set<String> codes, String caption) {
        assertTrue("the projection should have a referral checkbox detail", result.containsKey(REFERRALS));
        List<String> choices = Arrays.asList(detail(result, REFERRALS).split(",", -1));
        assertEquals("referral checkbox codes", codes, new HashSet<>(choices));
        assertEquals(codes.size(), choices.size());
        assertEquals(caption == null ? Set.of(REFERRALS) : Set.of(REFERRALS, SPECIFY), result.keySet());
        if (caption != null) {
            assertEquals(caption, detail(result, SPECIFY));
        }
    }

    private static String detail(Map<String, List<VisitDetail>> result, String key) {
        assertEquals(1, result.get(key).size());
        return result.get(key).get(0).getDetails();
    }

    private static Map<String, List<VisitDetail>> project(Context context, JSONObject prepared, Visit... rows) {
        Calendar clinicDay = Calendar.getInstance(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
        clinicDay.setTime(Date.from(SUBMITTED_AT));
        List<Visit> visits = Arrays.asList(rows);
        return PrEPOtherServicesCodedReferralPrefill.withAdditionalReferrals(prepared,
                PrEPOtherServicesVmmcPrefill.project(visits, CLIENT, clinicDay), visits, CLIENT, clinicDay, context);
    }

    private static JSONObject prepared(String... codes) throws JSONException {
        JSONArray options = new JSONArray();
        for (String code : codes) {
            options.put(new JSONObject().put("key", code).put("openmrs_entity_id", code));
        }
        JSONObject referrals = new JSONObject().put("key", REFERRALS).put("options", options);
        JSONObject specify = new JSONObject().put("key", SPECIFY).put("type", "edit_text");
        return new JSONObject().put("step1", new JSONObject().put("fields",
                new JSONArray().put(referrals).put(specify)));
    }

    private static Context selectLanguage(String app, String phone) {
        Locale.setDefault(Locale.forLanguageTag(phone));
        RuntimeEnvironment.setQualifiers(phone);
        Context context = RuntimeEnvironment.getApplication();
        assertTrue(PreferenceManager.getDefaultSharedPreferences(context).edit().putString("locale", app).commit());
        return context;
    }

    private static Visit source(String... codes) {
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setEventType(KVP_OTHER_SERVICE_VISIT);
        event.setFormSubmissionId("synthetic-mixed-submission");
        event.setObs(List.of(new Obs().withFormSubmissionField(SOURCE).withFieldCode(SOURCE)
                .withValues(new ArrayList<>(List.of(codes)))));

        Visit visit = new Visit();
        visit.setVisitId("synthetic-mixed-visit");
        visit.setBaseEntityId(CLIENT);
        visit.setVisitType(KVP_OTHER_SERVICE_VISIT);
        visit.setFormSubmissionId(event.getFormSubmissionId());
        visit.setDate(Date.from(SUBMITTED_AT));
        visit.setJson(GSON.toJson(event));
        return visit;
    }
}
