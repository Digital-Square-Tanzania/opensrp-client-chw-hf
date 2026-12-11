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
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, application = Application.class, sdk = 28)
public class PrEPOtherServicesCodedReferralPrefillTest {
    private static final String CLIENT = "synthetic-client";
    private static final String SOURCE = "other_services_referrals_provided";
    private static final String REFERRALS = "services_and_referral";
    private static final String SPECIFY = "services_and_referral_other";
    private static final Gson GSON = new Gson();
    private final Locale originalLocale = Locale.getDefault();

    @After
    public void restoreLocale() {
        Locale.setDefault(originalLocale);
    }

    @Test
    public void usesEnglishCaptionsOnAKiswahiliPhone() throws JSONException {
        Context context = selectLanguage("en", "sw");
        assertCaption(context, "hvbc", "Hepatitis B & C");
        assertCaption(context, "cecap", "CECAP");
        assertCaption(context, "mat", "MAT");
        assertCaption(context, "fp", "Family Planning");
    }

    @Test
    public void usesKiswahiliCaptionsOnAnEnglishPhone() throws JSONException {
        Context context = selectLanguage("sw", "en");
        assertCaption(context, "hvbc", "Homa ya Ini B & C");
        assertCaption(context, "cecap", "Saratani ya shingo ya kizazi");
        assertCaption(context, "mat", "Huduma za MAT");
        assertCaption(context, "fp", "Uzazi wa Mpango");
    }

    @Test
    public void requiresExactValuesAndAnEditableOtherOption() throws JSONException {
        Context context = selectLanguage("en", "sw");
        Map<String, String> localized = Map.of("hvbc", "Hepatitis B & C", "cecap", "CECAP", "mat", "MAT");
        for (String code : localized.keySet()) {
            assertTrue(project(context, false, source(code)).isEmpty());
            assertTrue(project(context, true, source(code, code)).isEmpty());
            Map<String, List<VisitDetail>> mixed = project(context, true, source(code, "fp"));
            assertEquals(Set.of(REFERRALS, SPECIFY), mixed.keySet());
            assertEquals("other", mixed.get(REFERRALS).get(0).getDetails());
            assertEquals("Family Planning\n" + localized.get(code), mixed.get(SPECIFY).get(0).getDetails());
            assertTrue(project(context, true, source(code.toUpperCase(Locale.ROOT))).isEmpty());
        }
        assertTrue(project(context, true, source((Object) null)).isEmpty());
    }

    private static Context selectLanguage(String app, String phone) {
        Locale.setDefault(Locale.forLanguageTag(phone));
        RuntimeEnvironment.setQualifiers(phone);
        Context context = RuntimeEnvironment.getApplication();
        assertTrue(PreferenceManager.getDefaultSharedPreferences(context)
                .edit().putString("locale", app).commit());
        return context;
    }

    private static void assertCaption(Context context, String code, String expected) throws JSONException {
        Visit source = source(code);
        String originalPayload = source.getJson();

        Map<String, List<VisitDetail>> result = project(context, true, source);

        assertEquals(Set.of(REFERRALS, SPECIFY), result.keySet());
        assertEquals("other", result.get(REFERRALS).get(0).getDetails());
        assertEquals(expected, result.get(SPECIFY).get(0).getDetails());
        assertEquals(originalPayload, source.getJson());
    }

    private static Map<String, List<VisitDetail>> project(Context context, boolean editable, Visit source)
            throws JSONException {
        JSONObject option = new JSONObject().put("key", "other").put("openmrs_entity_id", "other")
                .put("editable", editable);
        JSONObject field = new JSONObject().put("key", REFERRALS).put("options", new JSONArray().put(option));
        JSONObject form = new JSONObject().put("step1", new JSONObject().put("fields", new JSONArray().put(field)));
        Calendar serviceDay = Calendar.getInstance(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
        serviceDay.setTime(source.getDate());
        return PrEPOtherServicesCodedReferralPrefill.withAdditionalReferrals(
                form, Map.of(), List.of(source), CLIENT, serviceDay, context);
    }

    private static Visit source(Object... values) {
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setEventType(KVP_OTHER_SERVICE_VISIT);
        event.setFormSubmissionId("synthetic-submission");
        event.setObs(List.of(new Obs().withFormSubmissionField(SOURCE).withFieldCode(SOURCE)
                .withValues(Arrays.asList(values))));

        Visit visit = new Visit();
        visit.setVisitId("synthetic-visit");
        visit.setBaseEntityId(CLIENT);
        visit.setVisitType(KVP_OTHER_SERVICE_VISIT);
        visit.setFormSubmissionId(event.getFormSubmissionId());
        visit.setDate(Date.from(Instant.parse("2026-11-27T02:30:00Z")));
        visit.setJson(GSON.toJson(event));
        return visit;
    }
}
