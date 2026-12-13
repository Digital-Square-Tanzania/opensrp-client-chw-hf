package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.app.Application;
import android.preference.PreferenceManager;

import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.joda.time.LocalDate;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mvel2.MVEL;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPLenStockOut;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 34)
public class PrEPStockOutReferralDateTest {
    private static final LocalDate DAY = new LocalDate(2026, 11, 29);
    private static final String REFERRAL = "services_and_referral";
    private static final String OTHER = "services_and_referral_other";
    private static final String CONFIRM = "prep_len_confirm_provider_referral";
    private static final String DATE = "next_visit_date";
    private static final String REFERRAL_PROOF = "prep_len_verified_referral_detail";
    private static final String DATE_PROOF = "prep_len_verified_follow_up";
    private static final String PREFILL = "Fictional destination";
    private static final String FUTURE = "30-11-2026";

    @Test
    public void newAndUnverifiedPrefilledReferralsRevealTheFutureDateInTheSameFormInBothLanguages() throws Exception {
        for (String app : List.of("en", "sw")) {
            for (String device : List.of("en", "sw")) {
                JSONObject fresh = form(decision(saved(null), true), null, app, device);
                JSONObject restored = form(decision(saved(PREFILL), true), PREFILL, app, device);
                for (JSONObject form : List.of(fresh, restored)) {
                    assertFalse(field(form, DATE).has("value"));
                    assertEquals(FUTURE, field(form, DATE).getString("min_date"));
                    assertFalse(field(form, DATE).has("max_date"));
                    assertEquals(app.equals("sw") ? "Hakupewa PrEP leo. Chagua tarehe baada ya leo."
                                    : "No PrEP supplied today. Choose a date after today.",
                            field(form, PrEPSuppliedAppointment.GUIDANCE_FIELD).getString("text"));
                }
                assertNull(field(fresh, CONFIRM));
                assertNull(field(restored, CONFIRM));
                assertFalse(shown(fresh, DATE, List.of("other"), ""));
                assertFalse(shown(fresh, DATE, List.of("other"), "   "));
                assertFalse(shown(fresh, DATE, List.of("other", "none"), PREFILL));
                assertFalse(shown(fresh, DATE, List.of("none"), PREFILL));
                assertTrue(shown(fresh, DATE, List.of("other"), PREFILL));
                assertTrue(shown(restored, DATE, List.of("other"), PREFILL));
            }
        }
    }

    @Test
    public void ordinaryNativeFormShowsDateForFreshAndUnchangedPrefilledReferrals() throws Exception {
        assertTrue(android.os.SystemClock.setCurrentTimeMillis(
                java.time.Instant.parse("2026-11-29T10:06:00Z").toEpochMilli()));
        for (String lang : List.of("en", "sw")) {
            JSONObject fresh = form(decision(saved(null), true), null, lang, lang);
            try (var controller = PrEPPreferredTypeFormTest.open(fresh)) {
                var activity = controller.get();
                var appointment = PrEPPreferredTypeFormTest.widget(activity, android.widget.EditText.class, DATE, null);
                assertFalse("Date before referral", appointment.isShown());
                selectOther(activity);
                var specify = PrEPPreferredTypeFormTest.widget(activity, android.widget.EditText.class, OTHER, null);
                specify.setText(PREFILL);
                settle(activity);
                assertTrue("Date after actual referral", appointment.isShown());
                assertTrue(appointment.getText().toString().isEmpty());
                PrEPPreferredTypeFormTest.select(activity, "condoms_given", "no");
                PrEPPreferredTypeFormTest.chooseDate(activity, DATE, java.time.LocalDate.of(2026, 11, 30));
                PrEPOtherServicesRequiredFormTest.assertRejected(activity, "services",
                        field(fresh, "services").getJSONObject("v_required").getString("err"));
                PrEPOtherServicesRequiredFormTest.choose(activity, "services", "none");
                JSONObject returned = PrEPPreferredTypeFormTest.save(activity);
                assertEquals(FUTURE, field(returned, DATE).getString("value"));
                assertEquals(PREFILL, field(returned, OTHER).getString("value"));
            }
            Event draft = saved(PREFILL);
            String original = new com.google.gson.Gson().toJson(draft);
            JSONObject restored = form(decision(draft, true), PREFILL, lang, lang);
            assertNull(field(restored, CONFIRM));
            try (var controller = PrEPPreferredTypeFormTest.open(restored)) {
                var activity = controller.get();
                settle(activity);
                var appointment = PrEPPreferredTypeFormTest.widget(activity, android.widget.EditText.class, DATE, null);
                assertTrue(appointment.isShown());
                assertTrue(appointment.getText().toString().isEmpty());
                activity.onBackPressed();
                settle(activity);
                var result = org.robolectric.shadow.api.Shadow.<org.robolectric.shadows.ShadowActivity>extract(activity);
                assertEquals(android.app.Activity.RESULT_CANCELED, result.getResultCode());
                assertNull(result.getResultIntent());
                assertEquals(original, new com.google.gson.Gson().toJson(draft));
            }
            JSONObject review = form(decision(draft, true), PREFILL, lang, lang);
            try (var controller = PrEPPreferredTypeFormTest.open(review)) {
                var activity = controller.get();
                PrEPPreferredTypeFormTest.select(activity, "condoms_given", "no");
                PrEPOtherServicesRequiredFormTest.choose(activity, "services", "none");
                PrEPPreferredTypeFormTest.chooseDate(activity, DATE, java.time.LocalDate.of(2026, 11, 30));
                JSONObject returned = PrEPPreferredTypeFormTest.save(activity);
                assertEquals(PREFILL, field(returned, OTHER).getString("value"));
                assertEquals(FUTURE, field(returned, DATE).getString("value"));
                assertNull(field(returned, CONFIRM));
            }
        }
    }

    private static void selectOther(org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity activity) throws Exception {
        var other = PrEPPreferredTypeFormTest.widget(activity, android.widget.CheckBox.class, REFERRAL, "other");
        assertTrue(other.isShown());
        other.performClick();
        settle(activity);
    }

    private static void settle(org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity activity) throws Exception {
        for (int i = 0; i < 2; i++) {
            var queued = new java.util.concurrent.CountDownLatch(1);
            activity.getAppExecutors().diskIO().execute(queued::countDown);
            assertTrue(queued.await(5, java.util.concurrent.TimeUnit.SECONDS));
            org.robolectric.shadows.ShadowLooper.shadowMainLooper().idle();
        }
    }

    @Test
    public void savesBothProofsAtomicallyAndRejectsInvalidValuesWithoutMutatingTheCard() throws Exception {
        Event draft = saved(PREFILL);
        PrEPSuppliedAppointment decision = decision(draft, true);
        JSONObject form = form(decision, PREFILL, "en", "sw");
        assertNull(decision.getVerifiedSavedAppointment());
        expectRejected(form, decision, card(null, null, FUTURE), PrEPLenStockOut.OtherServicesError.REFERRAL);
        Event none = card(null, null, FUTURE);
        add(none, REFERRAL, "none");
        add(none, OTHER, PREFILL);
        expectRejected(form, decision, none, PrEPLenStockOut.OtherServicesError.REFERRAL);
        for (String detail : List.of("", "   ")) {
            expectRejected(form, decision, card(detail, null, FUTURE), PrEPLenStockOut.OtherServicesError.REFERRAL);
        }
        Event malformed = card(PREFILL, null, FUTURE);
        add(malformed, OTHER, "duplicate");
        expectRejected(form, decision, malformed, PrEPLenStockOut.OtherServicesError.REFERRAL);
        for (String date : Arrays.asList(null, "28-11-2026", "29-11-2026")) {
            expectRejected(form, decision, card(PREFILL, null, date), PrEPLenStockOut.OtherServicesError.DATE);
        }
        for (String date : List.of(FUTURE, "01-07-2027")) {
            Event card = card(PREFILL, null, date);
            Event replacement = merge(draft, form, decision, card);
            assertEquals(date, value(replacement, DATE));
            assertEquals(date, value(replacement, DATE_PROOF));
            assertEquals(PREFILL, value(replacement, REFERRAL_PROOF));
            assertNull(value(replacement, CONFIRM));
            assertTrue(decision(replacement, true).hasSavedDate());

            Event changed = merge(replacement, form(decision(replacement, true), PREFILL, "sw", "en"),
                    decision(replacement, true), card("Actual replacement", null, date));
            assertEquals("Actual replacement", value(changed, REFERRAL_PROOF));
            Event repeated = merge(changed, form(decision(changed, true), "Actual replacement", "sw", "en"),
                    decision(changed, true), card("Actual replacement", null, date));
            assertTrue(decision(repeated, true).hasSavedDate());
        }
        Event fresh = saved(null);
        assertTrue(decision(merge(fresh, form(decision(fresh, true), null, "en", "en"),
                decision(fresh, true), card(PREFILL, null, FUTURE)), true).hasSavedDate());
    }

    @Test
    public void staleOrMissingDetailsDoNotTurnPrefillIntoProofOrReuseTheDate() throws Exception {
        Event draft = saved(PREFILL);
        Event complete = merge(draft, form(decision(draft, true), PREFILL, "en", "en"),
                decision(draft, true), card(PREFILL, null, FUTURE));
        Visit visit = snapshot(complete);
        visit.getVisitDetails().get(REFERRAL_PROOF).get(0).setVisitId("some-other-visit");
        PrEPSuppliedAppointment unverified = evaluate(visit, complete, true);
        assertEquals(PrEPSuppliedAppointment.Decision.STOCK_OUT_REFERRAL_PENDING, unverified.getDecision());
        assertNull(unverified.getVerifiedSavedAppointment());
        assertTrue(decision(merge(complete, form(unverified, PREFILL, "en", "en"), unverified,
                card(PREFILL, null, FUTURE)), true).hasSavedDate());
        visit = snapshot(complete);
        visit.getVisitDetails().remove(DATE_PROOF);
        assertFalse(evaluate(visit, complete, true).hasSavedDate());
        visit = snapshot(complete);
        visit.getVisitDetails().get(PrEPLenStockOut.STOCK).get(0).setJsonDetails("{}");
        assertEquals(PrEPSuppliedAppointment.Decision.INCOMPLETE_STOCK_OUT, evaluate(visit, complete, true).getDecision());
        assertEquals(PrEPSuppliedAppointment.Decision.INCOMPLETE_STOCK_OUT, decision(complete, false).getDecision());
    }

    @Test
    public void legacyAnswersAreRetainedWithoutGatingReopenSaveOrHistory() throws Exception {
        for (String oldAnswer : Arrays.asList(null, "yes", "no")) {
            Event draft = saved(PREFILL);
            if (oldAnswer != null) {
                add(draft, CONFIRM, oldAnswer);
            }
            var pending = decision(draft, true);
            assertFalse(pending.hasSavedDate());
            JSONObject review = form(pending, PREFILL, "sw", "en");
            assertNull(field(review, CONFIRM));
            assertTrue(shown(review, DATE, List.of("other"), PREFILL));
            Event saved = merge(draft, review, pending, card(PREFILL, "old form value", FUTURE));
            assertEquals(oldAnswer, value(saved, CONFIRM));
            var reopened = decision(saved, true);
            assertTrue(reopened.hasSavedDate());
            assertEquals(FUTURE, field(form(reopened, PREFILL, "en", "sw"), DATE).getString("value"));
            PrEPLenStockOut.requireVerified(saved, true, DAY, snapshot(saved).getVisitDetails());
            JSONObject history = new JSONObject().put("step2", new JSONObject().put("fields", new org.json.JSONArray()));
            PrEPLenStockOut.showHistory(history, saved, RuntimeEnvironment.getApplication());
            String notice = getFieldJSONObject(history.getJSONObject("step2").getJSONArray("fields"),
                    "prep_len_stock_out_history").getString("text");
            assertTrue(notice.contains(PREFILL));
            assertTrue(notice.contains(FUTURE));
        }
    }

    private static void expectRejected(JSONObject prepared, PrEPSuppliedAppointment decision,
                                       Event card, PrEPLenStockOut.OtherServicesError error) {
        int count = card.getObs().size();
        Set<String> changed = new HashSet<>();
        assertEquals(error, assertThrows(PrEPLenStockOut.OtherServicesValidation.class,
                () -> PrEPLenStockOut.prepareOtherServicesSave(card, prepared, changed, decision, DAY)).error);
        assertEquals(count, card.getObs().size());
        assertTrue(changed.isEmpty());
    }

    private static Event merge(Event prior, JSONObject prepared, PrEPSuppliedAppointment decision, Event card)
            throws Exception {
        Set<String> changed = new HashSet<>(List.of(REFERRAL, OTHER));
        if (value(card, CONFIRM) != null) {
            changed.add(CONFIRM);
        }
        PrEPLenStockOut.prepareOtherServicesSave(card, prepared, changed, decision, DAY);
        Event replacement = new com.google.gson.Gson().fromJson(new com.google.gson.Gson().toJson(prior), Event.class);
        replacement.getObs().removeIf(obs -> changed.contains(obs.getFormSubmissionField()));
        replacement.getObs().addAll(card.getObs());
        replacement.setFormSubmissionId("next-synthetic-submission");
        return replacement;
    }

    private static JSONObject form(PrEPSuppliedAppointment decision, String referral, String app, String device)
            throws Exception {
        RuntimeEnvironment.setQualifiers(device);
        Application context = RuntimeEnvironment.getApplication();
        PreferenceManager.getDefaultSharedPreferences(context).edit().putString("locale", app).commit();
        JSONObject form;
        try (InputStream formAsset = asset("json.form/prep_other_services.json")) {
            form = new JSONObject(NativeFormLangUtils.getTranslatedString(
                    new String(formAsset.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8), context));
        }
        if (referral != null) {
            field(form, OTHER).put("value", referral);
            JSONObject choice = field(form, REFERRAL);
            choice.put("value", new org.json.JSONArray(List.of("other")));
            org.json.JSONArray options = choice.getJSONArray("options");
            for (int i = 0; i < options.length(); i++) {
                JSONObject option = options.getJSONObject(i);
                option.put("value", "other".equals(option.getString("key")));
            }
        }
        PrEPOtherServicesActionHelper helper = new PrEPOtherServicesActionHelper(true, false, decision);
        helper.onJsonFormLoaded(form.toString(), context, Collections.emptyMap());
        form = new JSONObject(helper.getPreProcessed());
        decision.prepareOtherServices(form);
        PrEPLenStockOut.prepareReferral(form);
        return form;
    }

    private static boolean shown(JSONObject form, String field, List<String> reasons, String text)
            throws Exception {
        Map<String, Object> facts = new HashMap<>();
        JSONObject global = form.getJSONObject("global");
        facts.put("global_prep_stock_out_referral_active", global.get("prep_stock_out_referral_active"));
        facts.put("step1_" + REFERRAL, reasons);
        facts.put("step1_" + OTHER, text);
        try (InputStream file = asset("rule/prep_other_services_stock_out_relevance.yml")) {
            for (Object item : new Yaml().loadAll(file)) {
                Map<?, ?> rule = (Map<?, ?>) item;
                if (("step1_" + field).equals(rule.get("name"))) {
                    return Boolean.TRUE.equals(MVEL.eval((String) rule.get("condition"), facts));
                }
            }
        }
        throw new AssertionError(field);
    }

    private static InputStream asset(String path) throws Exception {
        String root = System.getProperty("transfer.assets", "src/main/assets");
        return java.nio.file.Files.newInputStream(java.nio.file.Path.of(root, path));
    }

    private static JSONObject field(JSONObject form, String key) throws Exception {
        return getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), key);
    }

    private static Event saved(String referral) {
        Event event = card(referral, null, null);
        event.setBaseEntityId("client");
        event.setEventType(org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT);
        event.setFormSubmissionId("submission");
        event.setEventDate(java.util.Date.from(java.time.Instant.parse("2026-11-29T10:00:00Z")));
        add(event, "prep_status", "continuing");
        add(event, PrEPLenStockOut.STOCK, "yes");
        add(event, PrEPLenStockOut.NO_SUPPLY, "yes");
        return event;
    }

    private static Event card(String referral, String legacyAnswer, String date) {
        Event event = new Event();
        if (referral != null) {
            add(event, REFERRAL, "other");
            add(event, OTHER, referral);
        }
        if (legacyAnswer != null) add(event, CONFIRM, legacyAnswer);
        if (date != null) add(event, DATE, date);
        return event;
    }

    private static void add(Event event, String field, String value) {
        event.addObs(new Obs("concept", "text", field, "", List.of(value), Collections.emptyList(), null, field));
    }

    private static String value(Event event, String field) {
        return event.getObs().stream().filter(obs -> field.equals(obs.getFormSubmissionField())).findFirst()
                .map(obs -> (String) obs.getValues().get(0)).orElse(null);
    }

    private static Visit snapshot(Event event) throws Exception {
        KvpLibrary.init(null, null, 67, 32);
        Visit visit = NCUtil.eventToVisit(event, "visit");
        visit.setPreProcessedJson(new com.google.gson.Gson().toJson(event));
        return visit;
    }

    private static PrEPSuppliedAppointment decision(Event event, boolean accepted) throws Exception {
        return evaluate(snapshot(event), event, accepted);
    }

    private static PrEPSuppliedAppointment evaluate(Visit visit, Event event, boolean accepted) {
        var details = visit.getVisitDetails();
        return PrEPSuppliedAppointment.evaluateSavedDraft(visit, details, "client", "visit", visit.getFormSubmissionId(),
                DAY, PrEPLenStockOut.evidence(visit, event, details, accepted, DAY));
    }
}
