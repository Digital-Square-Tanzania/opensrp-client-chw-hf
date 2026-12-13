package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesRequiredFormTest.choose;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.chooseDate;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.field;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.next;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.open;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.save;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.select;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.translatedForm;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.widget;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPSuppliedAppointmentTest.evidence;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment.DATE_FIELD;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment.GUIDANCE_FIELD;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.app.Application;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.widget.DatePicker;
import android.widget.EditText;

import com.vijay.jsonwizard.customviews.DatePickerDialog;
import com.vijay.jsonwizard.fragments.JsonFormFragment;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.fakes.RoboMenuItem;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowLooper;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.hf.actionhelper.prep.PrEPSuppliedAppointmentTest.Fixture;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPSuppliedAppointmentFormTest {
    @Test
    public void elapsedWindowShowsOriginalBoundsAndRequiresABlankStartFutureChoiceInBothLocales() throws Exception {
        assertTrue(android.os.SystemClock.setCurrentTimeMillis(Instant.parse("2026-12-15T10:06:00Z").toEpochMilli()));
        org.joda.time.LocalDate clinicDay = new org.joda.time.LocalDate(2026, 12, 15);
        for (String language : List.of("en", "sw")) {
            Fixture fixture = new Fixture("len", "10-11-2026", "30", null);
            JSONObject prepared = prepareOtherServices(language, fixture, fixture.evaluate(clinicDay, null));
            JSONObject appointment = otherField(prepared, DATE_FIELD);
            String guidance = language.equals("sw")
                    ? "Muda wa awali wa hudhurio (07-12-2026 hadi 13-12-2026) umepita. Chagua tarehe mpya baada ya leo."
                    : "The original appointment window (07-12-2026 to 13-12-2026) has passed. Choose a new date after today.";
            assertEquals(guidance, otherField(prepared, GUIDANCE_FIELD).getString("text"));
            assertFalse(appointment.has("value"));
            assertEquals("16-12-2026", appointment.getString("min_date"));
            assertFalse(appointment.has("max_date"));

            String required = appointment.getJSONObject("v_required").getString("err");
            String future = language.equals("sw") ? "Chagua tarehe baada ya leo" : "Choose a date after today";
            for (LocalDate date : List.of(LocalDate.of(2026, 12, 16), LocalDate.of(2027, 1, 14))) {
                try (ActivityController<KvpJsonWizardFormActivity> controller = open(prepared)) {
                    KvpJsonWizardFormActivity activity = controller.get();
                    assertTrue(widget(activity, EditText.class, DATE_FIELD, null).getText().toString().isEmpty());
                    completeOtherServices(activity, "none");
                    assertDateRejected(activity, required);
                    assertPickerBounds(activity, LocalDate.of(2026, 12, 16), null);
                    chooseDate(activity, DATE_FIELD, date);
                    String selected = otherField(save(activity), DATE_FIELD).getString("value");
                    assertEquals(date.format(java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy")), selected);
                    Fixture retained = new Fixture("len", "10-11-2026", "30", selected);
                    JSONObject reopened = prepareOtherServices(language, retained, retained.evaluate(clinicDay, null));
                    assertEquals(selected, otherField(reopened, DATE_FIELD).getString("value"));
                    assertEquals(guidance, otherField(reopened, GUIDANCE_FIELD).getString("text"));
                }
            }
            for (String invalid : List.of("14-12-2026", "15-12-2026")) {
                JSONObject restored = new JSONObject(prepared.toString());
                otherField(restored, DATE_FIELD).put("value", invalid);
                try (ActivityController<KvpJsonWizardFormActivity> controller = open(restored)) {
                    KvpJsonWizardFormActivity activity = controller.get();
                    completeOtherServices(activity, "none");
                    settle(activity);
                    assertDateRejected(activity, restoredDateError(activity, required, future));
                }
            }
        }
    }

    @Test
    public void ordinaryStockOutStartsBlankAndNativeSaveRequiresAFutureClinicDate() throws Exception {
        assertTrue(android.os.SystemClock.setCurrentTimeMillis(Instant.parse("2026-11-29T10:06:00Z").toEpochMilli()));
        org.joda.time.LocalDate clinicDay = new org.joda.time.LocalDate(2026, 11, 29);
        for (String language : List.of("en", "sw")) {
            Fixture fixture = Fixture.stockOut("continuing", "sti", null);
            PrEPSuppliedAppointment result = fixture.evaluate(clinicDay, evidence("sti"));
            JSONObject prepared = prepareOtherServices(language, fixture, result);
            JSONObject appointment = otherField(prepared, DATE_FIELD);
            assertFalse(appointment.has("value"));
            assertFalse(appointment.has("max_date"));
            assertEquals("30-11-2026", appointment.getString("min_date"));
            String required = language.equals("sw") ? "Tafadhali weka tarehe ya hudhurio lijalo"
                    : "Please enter the next visit date";
            String future = language.equals("sw") ? "Chagua tarehe baada ya leo" : "Choose a date after today";
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(prepared)) {
                KvpJsonWizardFormActivity activity = controller.get();
                assertTrue(widget(activity, EditText.class, DATE_FIELD, null).getText().toString().isEmpty());
                completeOtherServices(activity, "sti");
                assertDateRejected(activity, required);
                assertPickerBounds(activity, LocalDate.of(2026, 11, 30), null);
                chooseDate(activity, DATE_FIELD, LocalDate.of(2026, 11, 30));
                assertEquals("30-11-2026", otherField(save(activity), DATE_FIELD).getString("value"));
            }
            for (String invalid : List.of("28-11-2026", "29-11-2026")) {
                appointment.put("value", invalid);
                try (ActivityController<KvpJsonWizardFormActivity> controller = open(prepared)) {
                    KvpJsonWizardFormActivity activity = controller.get();
                    completeOtherServices(activity, "sti");
                    settle(activity);
                    assertDateRejected(activity, restoredDateError(activity, required, future));
                }
            }

            Fixture retained = Fixture.stockOut("continuing", "sti", "01-07-2027");
            JSONObject reopened = prepareOtherServices(language, retained,
                    retained.evaluate(clinicDay, evidence("sti", "01-07-2027")));
            assertEquals("01-07-2027", otherField(reopened, DATE_FIELD).getString("value"));
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(reopened)) {
                KvpJsonWizardFormActivity activity = controller.get();
                completeOtherServices(activity, "sti");
                assertEquals("01-07-2027", otherField(save(activity), DATE_FIELD).getString("value"));
            }
        }
    }

    @Test
    public void ordinaryEarlierSupplyUsesItsActualDateInBothLocalesAndNativeSaveEnforcesBounds() throws Exception {
        assertTrue(android.os.SystemClock.setCurrentTimeMillis(Instant.parse("2026-11-12T10:06:00Z").toEpochMilli()));
        org.joda.time.LocalDate clinicDay = new org.joda.time.LocalDate(2026, 11, 12);
        for (String language : List.of("en", "sw")) {
            Fixture fixture = new Fixture("len", "10-11-2026", "30", null);
            JSONObject prepared = prepareOtherServices(language, fixture, fixture.evaluate(clinicDay, null));
            JSONObject appointment = otherField(prepared, DATE_FIELD);
            assertEquals("10-12-2026", appointment.getString("value"));
            assertEquals("07-12-2026", appointment.getString("min_date"));
            assertEquals("13-12-2026", appointment.getString("max_date"));
            String guidance = otherField(prepared, GUIDANCE_FIELD).getString("text");
            assertTrue(guidance, guidance.startsWith(language.equals("sw") ? "Hudhurio lijalo" : "Suggested next visit"));
            assertTrue(guidance, guidance.contains("10-11-2026"));
            String range = language.equals("sw") ? "Chagua tarehe ndani ya muda unaoruhusiwa."
                    : "Choose a date within the allowed range.";
            String required = appointment.getJSONObject("v_required").getString("err");
            assertEquals(range, appointment.getJSONArray("constraints").getJSONObject(0).getString("err"));
            assertEquals(range, appointment.getJSONArray("constraints").getJSONObject(1).getString("err"));
            for (String invalid : List.of("06-12-2026", "14-12-2026")) {
                appointment.put("value", invalid);
                try (ActivityController<KvpJsonWizardFormActivity> controller = open(prepared)) {
                    KvpJsonWizardFormActivity activity = controller.get();
                    completeOtherServices(activity, "none");
                    settle(activity);
                    assertDateRejected(activity, restoredDateError(activity, required, range));
                }
            }
            for (LocalDate valid : List.of(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13))) {
                appointment.put("value", "10-12-2026");
                try (ActivityController<KvpJsonWizardFormActivity> controller = open(prepared)) {
                    completeOtherServices(controller.get(), "none");
                    assertPickerBounds(controller.get(), LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13));
                    chooseDate(controller.get(), DATE_FIELD, valid);
                    assertEquals(valid.format(java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy")),
                            otherField(save(controller.get()), DATE_FIELD).getString("value"));
                }
            }
        }
    }

    @Test
    public void unresolvedSupplyShowsCorrectionAndStockOutCanCollectReferralAndDate() throws Exception {
        org.joda.time.LocalDate clinicDay = new org.joda.time.LocalDate(2026, 11, 29);
        for (String language : List.of("en", "sw")) {
            Fixture missing = new Fixture("len", null, "30", "27-12-2026");
            Fixture referralMissing = Fixture.stockOut("continuing", null, "27-12-2026");
            PrEPSuppliedAppointment correction = missing.evaluate(clinicDay, null);
            PrEPSuppliedAppointment needsReferral = referralMissing.evaluate(clinicDay, evidence("sti"));
            JSONObject supplyForm = prepareOtherServices(language, missing, correction);
            JSONObject referralForm = prepareOtherServices(language, referralMissing, needsReferral);
            assertNull(otherField(supplyForm, DATE_FIELD));
            assertFalse(otherField(referralForm, DATE_FIELD).has("value"));
            assertTrue(otherField(supplyForm, GUIDANCE_FIELD).getString("text")
                    .startsWith(language.equals("sw") ? "Rudi kwenye" : "Return to PrEP Initiation"));
            assertEquals(language.equals("sw") ? "Hakupewa PrEP leo. Chagua tarehe baada ya leo."
                            : "No PrEP supplied today. Choose a date after today.",
                    otherField(referralForm, GUIDANCE_FIELD).getString("text"));
            assertFalse(needsReferral.hasSavedDate());

            Fixture quit = Fixture.stockOut("discontinued_quit", "sti", "27-12-2026");
            JSONObject quitForm = prepareOtherServices(language, quit, quit.evaluate(clinicDay, evidence("sti")));
            assertNull(otherField(quitForm, DATE_FIELD));
            assertNull(otherField(quitForm, GUIDANCE_FIELD));

            PrEPOtherServicesActionHelper helper = new PrEPOtherServicesActionHelper(true, false, correction);
            JSONObject forged = translatedOtherServices(language);
            otherField(forged, "condoms_given").put("value", "no");
            otherField(forged, DATE_FIELD).put("value", "27-12-2026");
            helper.onJsonFormLoaded(forged.toString(), null, missing.details);
            helper.onPayloadReceived(forged.toString());
            assertFalse(correction.allows("27-12-2026"));
            assertEquals(BaseKvpVisitAction.Status.PENDING, helper.evaluateStatusOnPayload());
        }
    }

    private static JSONObject prepareOtherServices(String language, Fixture fixture, PrEPSuppliedAppointment result)
            throws Exception {
        JSONObject form = translatedOtherServices(language);
        PrEPOtherServicesActionHelper helper = new PrEPOtherServicesActionHelper(true, false, result);
        helper.onJsonFormLoaded(form.toString(), RuntimeEnvironment.getApplication(), fixture.details);
        return new JSONObject(helper.getPreProcessed());
    }

    private static JSONObject translatedOtherServices(String language) throws Exception {
        RuntimeEnvironment.setQualifiers(language);
        Application application = RuntimeEnvironment.getApplication();
        PreferenceManager.getDefaultSharedPreferences(application).edit().putString("locale", language).commit();
        try (InputStream input = application.getAssets().open("json.form/prep_other_services.json")) {
            String raw = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            return new JSONObject(NativeFormLangUtils.getTranslatedString(raw, application));
        }
    }

    private static JSONObject otherField(JSONObject form, String key) throws Exception {
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        return getFieldJSONObject(fields, key);
    }

    private static void completeOtherServices(KvpJsonWizardFormActivity activity, String referral) {
        select(activity, "condoms_given", "no");
        choose(activity, "services", "none");
        choose(activity, "services_and_referral", referral);
    }

    private static String restoredDateError(KvpJsonWizardFormActivity activity, String required, String constraint) {
        return widget(activity, EditText.class, DATE_FIELD, null).getText().toString().isEmpty()
                ? required : constraint;
    }

    private static void assertPickerBounds(KvpJsonWizardFormActivity activity, LocalDate min, LocalDate max)
            throws Exception {
        settle(activity);
        widget(activity, EditText.class, DATE_FIELD, null).performClick();
        Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
        DatePickerDialog dialog = (DatePickerDialog) activity.getFragmentManager().findFragmentByTag("DatePickerFactory");
        DatePicker picker = dialog.getDatePicker();
        ZoneId zone = ZoneId.systemDefault();
        assertEquals(min, Instant.ofEpochMilli(picker.getMinDate()).atZone(zone).toLocalDate());
        if (max != null) {
            assertEquals(max, Instant.ofEpochMilli(picker.getMaxDate()).atZone(zone).toLocalDate());
        }
        dialog.dismiss();
        Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
    }

    private static void assertDateRejected(KvpJsonWizardFormActivity activity, String message) {
        JsonFormFragment fragment = (JsonFormFragment) activity.getSupportFragmentManager().findFragmentById(R.id.container);
        fragment.onOptionsItemSelected(new RoboMenuItem(R.id.action_save));
        Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
        assertNull(Shadow.<ShadowActivity>extract(activity).getResultIntent());
        assertTrue("Expected " + message + ", observed " + fragment.getPresenter().getInvalidFields().values()
                        .stream().map(status -> status.getErrorMessage()).collect(java.util.stream.Collectors.toList()),
                fragment.getPresenter().getInvalidFields().entrySet().stream()
                        .anyMatch(entry -> entry.getKey().endsWith(":" + DATE_FIELD)
                                && message.equals(entry.getValue().getErrorMessage())));
        assertEquals(1, fragment.getPresenter().getInvalidFields().size());
    }

    @Test
    public void ordinaryInitiationKeepsAppointmentInOtherServicesWhenDispensingDayChanges() throws Exception {
        TimeZone original = TimeZone.getDefault();
        long instant = Instant.parse("2026-11-29T10:06:00Z").toEpochMilli();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
            assertTrue(android.os.SystemClock.setCurrentTimeMillis(instant));
            checkInitiationDispensingDates(instant);
        } finally {
            TimeZone.setDefault(original);
        }
    }

    private void checkInitiationDispensingDates(long instant) throws Exception {
        for (String language : List.of("en", "sw")) {
            for (String medicine : List.of("tdf_ftc", "len")) {
                var clinicDay = PrEPScreeningHivHistory.clinicDay(instant);
                LocalDate today = LocalDate.parse(clinicDay.toString());
                JSONObject form = translatedForm(language);
                form.getJSONObject("global").put(PrEPSuppliedAppointment.CLINIC_DAY,
                        PrEPSuppliedAppointment.format(clinicDay));
                try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                    KvpJsonWizardFormActivity activity = controller.get();
                    select(activity, "prep_status_not_discontinued", "initiated");
                    next(activity);
                    select(activity, "prep_preferred_type", "oral_prep");
                    select(activity, PrEPDispensing.DRUG, medicine);
                    chooseDate(activity, PrEPDispensing.DATE, today);
                    settle(activity);
                    EditText appointment = widget(activity, EditText.class, PrEPSuppliedAppointment.DATE_FIELD, null);
                    String scenario = language + " " + medicine;
                    assertEquals(scenario, PrEPSuppliedAppointment.format(clinicDay),
                            field(activity.getmJSONObject(), PrEPDispensing.DATE).getString("value"));
                    assertFalse(scenario + " before duration", appointment.isShown());
                    widget(activity, EditText.class, PrEPDispensing.DAYS, null).setText("30");
                    settle(activity);
                    assertFalse(scenario + " with same-day supply", appointment.isShown());
                    chooseDate(activity, PrEPDispensing.DATE, today.minusDays(1));
                    settle(activity);
                    JSONObject answers = activity.getmJSONObject();
                    assertEquals(scenario, PrEPSuppliedAppointment.format(clinicDay.minusDays(1)),
                            field(answers, PrEPDispensing.DATE).getString("value"));
                    assertEquals(scenario, "30", field(answers, PrEPDispensing.DAYS).getString("value"));
                    assertEquals(scenario, medicine, field(answers, PrEPDispensing.DRUG).getString("value"));
                    assertFalse(scenario + " with earlier-day supply", appointment.isShown());
                }
            }
        }
    }

    private static void settle(KvpJsonWizardFormActivity activity) throws Exception {
        for (int i = 0; i < 2; i++) {
            CountDownLatch queued = new CountDownLatch(1);
            activity.getAppExecutors().diskIO().execute(queued::countDown);
            assertTrue(queued.await(5, TimeUnit.SECONDS));
            Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
        }
    }
}
