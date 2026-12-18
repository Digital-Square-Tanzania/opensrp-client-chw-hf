package org.smartregister.chw.hf.interactor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;
import static org.smartregister.chw.hf.utils.MarpEnrollmentDate.observation;
import static org.smartregister.chw.hf.utils.MarpPregnancyStatus.FIELD;
import static org.smartregister.chw.hf.utils.MarpPregnancyStatus.NEITHER;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.fragments.JsonFormFragment;
import com.vijay.jsonwizard.utils.Utils;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.ParameterizedRobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.fakes.RoboMenuItem;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.CoreLibrary;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningWeightCriterion;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.hf.activity.PrEPVisitActivity;
import org.smartregister.chw.hf.actionhelper.prep.PrEPPreviousStartFormTest;
import org.smartregister.chw.hf.dao.HfKvpDao;
import org.smartregister.chw.hf.utils.MarpVisitStatus;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.contract.BaseKvpVisitContract;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.interactor.BaseKvpVisitInteractor;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.AppExecutors;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.repository.AllSharedPreferences;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(application = Application.class, sdk = 34, shadows = {
        PrEPPreviousStartFormTest.StockForms.class,
        PrEPPreviousStartFormTest.MemberLookup.class, PrEPVisitTypeSaveFormTest.NewPrEPClientDao.class})
public class PrEPVisitTypeSaveFormTest {
    private static final String CLIENT = "synthetic-marp-to-prep";
    private static final String PLACE = "place";
    private static final String TYPE = "visit_type";
    private final Locale previousLocale = Locale.getDefault();
    private final String app;
    private final String deviceLanguage;
    private SQLiteDatabase sqlite;
    private VisitRepository visits;
    private Visit biomedical;

    public PrEPVisitTypeSaveFormTest(String app, String deviceLanguage) {
        this.app = app;
        this.deviceLanguage = deviceLanguage;
    }

    @ParameterizedRobolectricTestRunner.Parameters(name = "app={0}, Android={1}")
    public static Object[][] languages() {
        return new Object[][]{{"en", "en"}, {"en", "sw"}, {"sw", "en"}, {"sw", "sw"}};
    }

    @Before
    public void configure() {
        RuntimeEnvironment.setQualifiers(deviceLanguage);
        Locale.setDefault(Locale.forLanguageTag(deviceLanguage));
        Application application = RuntimeEnvironment.getApplication();
        PreferenceManager.getDefaultSharedPreferences(application).edit().putString("locale", app).commit();
        assertEquals(deviceLanguage, application.getResources().getConfiguration().getLocales().get(0).getLanguage());
    }

    @After
    public void restore() {
        Locale.setDefault(previousLocale);
        if (sqlite != null) {
            ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", null);
            ReflectionHelpers.setStaticField(CoreLibrary.class, "instance", null);
            ReflectionHelpers.setStaticField(org.smartregister.util.FormUtils.class, "instance", null);
            sqlite.close();
        }
    }

    @Test
    public void linkedNewVisitPersistsItsSourceAndRefreshesARevisedPregnancy() throws Exception {
        setUpProvider(NEITHER);
        Event source = MarpPepVisitInteractor.readEvent(biomedical);
        source.addObs(fixtureObservation("client_status", "new_client"));
        source.addObs(fixtureObservation("tested_hiv", "yes"));
        source.addObs(fixtureObservation("hiv_status", "negative"));
        biomedical.setJson(new com.google.gson.Gson().toJson(source));
        writeBiomedicalRevision();
        MarpPrEPLink link = MarpPrEPLink.read(visits, CLIENT);
        assertEquals(MarpPrEPLink.State.OPEN, link.state);
        assertFalse(link.permits(null));
        Activity launcher = Robolectric.buildActivity(Activity.class).get();
        launcher.setIntent(new Intent().putExtra(MarpPrEPLink.DAY, link.day.toString()));
        PrEPVisitActivity.startPrEPVisitActivity(launcher, CLIENT, false);
        ProviderVisit visit = provider(shadowOf(launcher).getNextStartedActivity());
        try (var controller = open(visit.open(org.smartregister.chw.hf.R.string.prep_visit_type).intent)) {
            KvpJsonWizardFormActivity wizard = controller.get();
            assertTrue(option(wizard, TYPE, "new_client").isChecked());
            assertFalse(option(wizard, TYPE, "returning_client").isEnabled());
            pressSave(wizard);
            visit.returnFromWizard(shadowOf(wizard).getResultIntent());
        }
        assertNull(visit.error);
        String id = visit.getIntent().getStringExtra("prep_visit_id");
        String submission = visit.getIntent().getStringExtra("prep_expected_submission_id");
        Visit draft = visits.getPrEPDraft(CLIENT, id, submission, new Date(), TimeZone.getDefault());
        assertNotNull(draft);
        assertEquals(link.day.toString(), MarpPepVisitInteractor.readEvent(draft).getDetails().get(MarpPrEPLink.DAY));
        assertTrue(MarpPrEPLink.read(visits, CLIENT).permits(link.day.toString()));
        source.getObs().removeIf(obs -> FIELD.equals(obs.getFormSubmissionField()));
        source.addObs(fixtureObservation(FIELD, "breastfeeding"));
        biomedical.setJson(new com.google.gson.Gson().toJson(source));
        writeBiomedicalRevision();
        try (var controller = open(visit.open(org.smartregister.chw.hf.R.string.prep_visit_type).intent)) {
            assertTrue(option(controller.get(), FIELD, "breastfeeding").isChecked());
            assertFalse(option(controller.get(), FIELD, NEITHER).isEnabled());
        }
        JSONObject savedType = new JSONObject(visit.open(org.smartregister.chw.hf.R.string.prep_visit_type)
                .intent.getStringExtra(org.smartregister.family.util.Constants.JSON_FORM_EXTRA.JSON));
        assertEquals(List.of("breastfeeding"), LinkedMarpAnswers.history(visits,
                MarpPepVisitInteractor.readEvent(draft), java.util.Map.of(
                        org.smartregister.chw.kvp.util.Constants.PrEP_FOLLOWUP_FORMS.VISIT_TYPE,
                        savedType.getJSONObject("step1").getJSONArray("fields")), launcher).get(FIELD));
        assertEquals(NEITHER, observation(MarpPepVisitInteractor.readEvent(draft), FIELD));
        sqlite.execSQL("UPDATE prep_visit_state SET submitted = 1 WHERE visit_id = ?", new Object[]{id});
        assertEquals(MarpPrEPLink.State.SAVED, MarpPrEPLink.read(visits, CLIENT).state);
    }

    @Test
    public void linkedNewAndPregnancyAreReadOnlyButStillSave() throws Exception {
        JSONObject form = prepared(NEITHER);
        Event source = new Event();
        source.addObs(fixtureObservation("client_status","new_client"));
        source.addObs(fixtureObservation("testing_site","facility"));
        new LinkedMarpAnswers(form, null, RuntimeEnvironment.getApplication()).visitType(source, NEITHER);
        LinkedMarpAnswers.notice(form, RuntimeEnvironment.getApplication());
        try (var controller = open(form)) {
            KvpJsonWizardFormActivity wizard = controller.get();
            assertFalse(option(wizard, TYPE, "returning_client").isEnabled());
            assertFalse(option(wizard, FIELD, NEITHER).isEnabled());
            assertTrue(option(wizard, PLACE, "facility").isEnabled());
            pressSave(wizard);
            assertEquals("new_client", field(saved(wizard), TYPE).getString("value"));
        }
    }

    @Test
    public void transferShowsRequiredHistoryAndNewHidesIt() throws Exception {
        JSONObject form = prepared(NEITHER);
        form.getJSONObject("global").put("ask_transfer_history", true).put("ask_return_history", false);
        try (var controller = open(form)) {
            KvpJsonWizardFormActivity wizard = controller.get();
            choose(wizard, TYPE, "transfer_in");
            assertTrue(option(wizard,"prep_prior_type","len").isShown());
            choose(wizard, "prep_prior_type", "len");
            assertTrue(wizard.getFormDataView("step1:prep_prior_injection").isShown());
            assertFalse(wizard.getFormDataView("step1:prep_prior_days").isShown());
            choose(wizard, TYPE, "new_client");
            assertFalse(option(wizard,"prep_prior_type","len").isShown());
        }
    }

    @Test
    public void savesWithFacilityPrefilledAndNoSiteToggle() throws Exception {
        JSONObject form = prepared(NEITHER);
        try (var controller = open(form)) {
            KvpJsonWizardFormActivity wizard = controller.get();
            boolean facilityChecked = option(wizard, PLACE, "facility").isChecked();
            boolean newShown = option(wizard, TYPE, "new_client").isShown();
            boolean pregnancyShown = option(wizard, FIELD, NEITHER).isShown();
            System.out.printf("Visit Type %s/%s Facility checked=%s New visible=%s pregnancy visible=%s%n",
                    app, deviceLanguage, facilityChecked, newShown, pregnancyShown);
            choose(wizard, TYPE, "new_client");
            JsonFormFragment fragment = pressSave(wizard);
            System.out.println("Invalid fields: " + fragment.getPresenter().getInvalidFields().keySet());
            assertTrue("Facility was checked on mount", facilityChecked);
            assertTrue("New was visible on mount", newShown);
            assertTrue("Eligible pregnancy question was visible on mount", pregnancyShown);
            JSONObject saved = saved(wizard);
            assertEquals("facility", field(saved, PLACE).getString("value"));
            assertEquals("new_client", field(saved, TYPE).getString("value"));
            assertEquals(NEITHER, field(saved, FIELD).getString("value"));
        }
    }

    @Test
    public void refusesMissingEligiblePregnancyAndSavesOnlyAfterAnswer() throws Exception {
        try (var controller = open(prepared(null))) {
            KvpJsonWizardFormActivity wizard = controller.get();
            choose(wizard, TYPE, "new_client");
            var invalid = pressSave(wizard).getPresenter().getInvalidFields();
            assertNull(shadowOf(wizard).getResultIntent());
            assertEquals(invalid.keySet().toString(), 1, invalid.size());
            assertTrue(invalid.keySet().iterator().next().endsWith(":" + FIELD));
            boolean pregnancyInViewport = option(wizard, FIELD, NEITHER).getGlobalVisibleRect(new Rect());
            System.out.println("Missing " + app + "/" + deviceLanguage + " " + invalid.keySet()
                    + " pregnancy in viewport=" + pregnancyInViewport);
            assertEquals(app.equals("sw") ? "Tafadhali chagua jibu" : "Please select an answer",
                    invalid.values().iterator().next().getErrorMessage());
            assertFalse(option(wizard, FIELD, NEITHER).isChecked());
            choose(wizard, FIELD, "breastfeeding");
            pressSave(wizard);
            assertEquals("breastfeeding", field(saved(wizard), FIELD).getString("value"));
            assertTrue("Save should reveal the required pregnancy question", pregnancyInViewport);
        }
    }

    @Test
    public void savesDraftAndContinuesToTheNormalScreeningAction() throws Exception {
        setUpProvider(NEITHER);
        Activity launcher = Robolectric.buildActivity(Activity.class).get();
        PrEPVisitActivity.startPrEPVisitActivity(launcher, CLIENT, false);
        ProviderVisit activity = provider(shadowOf(launcher).getNextStartedActivity());
        try (var controller = open(activity.open(org.smartregister.chw.hf.R.string.prep_visit_type).intent)) {
            KvpJsonWizardFormActivity wizard = controller.get();
            assertTrue(option(wizard, PLACE, "facility").isChecked());
            choose(wizard, TYPE, "new_client");
            pressSave(wizard);
            saved(wizard);
            activity.returnFromWizard(shadowOf(wizard).getResultIntent());
        }
        assertNull(activity.error);
        String id = activity.getIntent().getStringExtra("prep_visit_id");
        String submission = activity.getIntent().getStringExtra("prep_expected_submission_id");
        assertNotNull(id);
        assertNotNull(submission);
        Visit draft = visits.getPrEPDraft(CLIENT, id, submission, new Date(), TimeZone.getDefault());
        assertNotNull(draft);
        Event saved = MarpPepVisitInteractor.readEvent(draft);
        assertEquals("facility", observation(saved, PLACE));
        assertEquals("new_client", observation(saved, TYPE));
        assertEquals(NEITHER, observation(saved, FIELD));
        assertEquals("", observation(saved, "marp_prefill_prompt"));

        PrEPVisitActivity.continuePrEPVisitActivity(launcher, CLIENT, id, submission);
        ProviderVisit reopened = provider(shadowOf(launcher).getNextStartedActivity());
        try (var controller = open(reopened.open(org.smartregister.chw.hf.R.string.prep_visit_type).intent)) {
            KvpJsonWizardFormActivity wizard = controller.get();
            assertTrue(option(wizard, PLACE, "facility").isChecked());
            assertTrue(option(wizard, TYPE, "new_client").isChecked());
            assertTrue(option(wizard, FIELD, NEITHER).isChecked());
        }
        var screening = reopened.open(org.smartregister.chw.hf.R.string.prep_screening);
        assertNull(reopened.error);
        assertNotNull(screening);
        assertEquals(KvpJsonWizardFormActivity.class.getName(), screening.intent.getComponent().getClassName());
        String payload = screening.intent.getStringExtra(org.smartregister.family.util.Constants.JSON_FORM_EXTRA.JSON);
        assertNotNull("The launched Screening wizard must receive its prepared form", payload);
        JSONObject screeningForm = new JSONObject(payload);
        assertEquals("PrEP Screening", screeningForm.getString("encounter_type"));
        assertEquals("first_screening", screeningForm.getJSONObject("global")
                .getString("prep_screening_history_disposition"));
        try (var controller = open(screening.intent)) {
            assertNotNull("The normal Screening form mounted", controller.get()
                    .getFormDataView("step1:" + PrEPScreeningWeightCriterion.FIELD));
        }
        assertEquals(submission, reopened.getIntent().getStringExtra("prep_expected_submission_id"));
        System.out.println("Draft Save → Continue → mounted Screening " + app + "/" + deviceLanguage);
    }

    @Test
    public void ordinaryScreeningCarriesExplicitHepatitisAnswers() throws Exception {
        setUpProvider(NEITHER);
        var clinicDay = PrEPOtherServicesCodedReferralPrefill.referralDay(biomedical.getDate());
        assertTrue(MarpVisitStatus.read(visits, CLIENT, clinicDay).isCompleteToday());
        assertNotNull("The four saved MARP cards form a completed source",
                PrEPOtherServicesCodedReferralPrefill.latestCompletedBiomedical(
                        type -> visits.getVisits(CLIENT, type), CLIENT, clinicDay));
        Event encounter = MarpPepVisitInteractor.readEvent(biomedical);
        JSONObject hepatitis = asset("kvp_hepatitis");
        for (String[] answer : new String[][]{{"hep_b_testing", "no"}, {"hep_c_testing", "yes"},
                {"hep_c_result_given", "yes"}, {"hep_c_result", "negative"}}) {
            JSONObject input = field(hepatitis, answer[0]);
            input.put("value", answer[1]);
            org.smartregister.util.JsonFormUtils.addObservation(encounter, input);
        }
        // Keep the visit's exact date encoding when replacing its saved answers.
        encounter.setEventDate(biomedical.getDate());
        biomedical.setJson(NCUtil.eventToVisit(encounter, biomedical.getVisitId()).getJson());
        writeBiomedicalRevision();
        assertEquals("no", observation(encounter, "hep_b_testing"));
        assertEquals("negative", observation(encounter, "hep_c_result"));
        assertNotNull("Complete source before PrEP launch",
                PrEPOtherServicesCodedReferralPrefill.latestCompletedBiomedical(
                        type -> visits.getVisits(CLIENT, type), CLIENT,
                        clinicDay));
        var nextDay = (Calendar) clinicDay.clone();
        nextDay.add(Calendar.DATE, 1);
        assertNull("The saved source must not carry into another clinic day",
                PrEPOtherServicesCodedReferralPrefill.latestCompletedBiomedical(
                        type -> visits.getVisits(CLIENT, type), CLIENT, nextDay));

        Activity launcher = Robolectric.buildActivity(Activity.class).get();
        PrEPVisitActivity.startPrEPVisitActivity(launcher, CLIENT, false);
        ProviderVisit activity = provider(shadowOf(launcher).getNextStartedActivity());
        try (var controller = open(activity.open(org.smartregister.chw.hf.R.string.prep_visit_type).intent)) {
            KvpJsonWizardFormActivity wizard = controller.get();
            assertTrue(option(wizard, FIELD, NEITHER).isChecked());
            choose(wizard, TYPE, "new_client");
            pressSave(wizard);
            activity.returnFromWizard(shadowOf(wizard).getResultIntent());
        }
        var screening = activity.open(org.smartregister.chw.hf.R.string.prep_screening);
        assertNotNull(screening);
        JSONObject payload = new JSONObject(screening.intent.getStringExtra(
                org.smartregister.family.util.Constants.JSON_FORM_EXTRA.JSON));
        assertEquals("Not tested and a completed result must carry",
                List.of("no", "yes", "negative"), List.of(
                        field(payload, "tested_hbv").optString("value"),
                        field(payload, "tested_hcv").optString("value"),
                        field(payload, "hcv_results").optString("value")));
    }

    @Test
    public void ordinaryVisitTypeRefreshesWithoutWritingAndKeepsTheProvidersSavedOverride() throws Exception {
        setUpProvider(NEITHER);
        Activity launcher = Robolectric.buildActivity(Activity.class).get();
        PrEPVisitActivity.startPrEPVisitActivity(launcher, CLIENT, false);
        ProviderVisit activity = provider(shadowOf(launcher).getNextStartedActivity());
        try (var controller = open(activity.open(org.smartregister.chw.hf.R.string.prep_visit_type).intent)) {
            KvpJsonWizardFormActivity wizard = controller.get();
            assertTrue(option(wizard, FIELD, NEITHER).isChecked());
            choose(wizard, TYPE, "new_client");
            pressSave(wizard);
            activity.returnFromWizard(shadowOf(wizard).getResultIntent());
        }
        assertNull(activity.error);
        String id = activity.getIntent().getStringExtra("prep_visit_id");
        String submission = activity.getIntent().getStringExtra("prep_expected_submission_id");

        Event corrected = MarpPepVisitInteractor.readEvent(biomedical);
        corrected.setFormSubmissionId("synthetic-biomedical-correction");
        corrected.setDateEdited(new Date());
        corrected.getObs().removeIf(obs -> FIELD.equals(obs.getFormSubmissionField()));
        corrected.addObs(fixtureObservation(FIELD, "pregnant"));
        biomedical.setFormSubmissionId(corrected.getFormSubmissionId());
        biomedical.setJson(new JSONObject(new com.google.gson.Gson().toJson(corrected))
                .put("eventDate", new JSONObject(biomedical.getJson()).getString("eventDate")).toString());
        writeBiomedicalRevision();

        PrEPVisitActivity.continuePrEPVisitActivity(launcher, CLIENT, id, submission);
        ProviderVisit reopened = provider(shadowOf(launcher).getNextStartedActivity());
        try (var controller = open(reopened.open(org.smartregister.chw.hf.R.string.prep_visit_type).intent)) {
            KvpJsonWizardFormActivity wizard = controller.get();
            assertTrue("Show the corrected pregnancy answer", option(wizard, FIELD, "pregnant").isChecked());
            Visit original = visits.getPrEPDraft(CLIENT, id, submission, new Date(), TimeZone.getDefault());
            assertNotNull("Opening the card does not write the correction", original);
            assertEquals(NEITHER, observation(MarpPepVisitInteractor.readEvent(original), FIELD));
            choose(wizard, FIELD, "breastfeeding");
            pressSave(wizard);
            reopened.returnFromWizard(shadowOf(wizard).getResultIntent());
        }
        assertNull(reopened.error);
        String override = reopened.getIntent().getStringExtra("prep_expected_submission_id");
        assertEquals("breastfeeding", observation(MarpPepVisitInteractor.readEvent(
                visits.getPrEPDraft(CLIENT, id, override, new Date(), TimeZone.getDefault())), FIELD));
        PrEPVisitActivity.continuePrEPVisitActivity(launcher, CLIENT, id, override);
        ProviderVisit afterOverride = provider(shadowOf(launcher).getNextStartedActivity());
        try (var controller = open(afterOverride.open(org.smartregister.chw.hf.R.string.prep_visit_type).intent)) {
            assertTrue(option(controller.get(), FIELD, "breastfeeding").isChecked());
        }
    }

    private void setUpProvider(String pregnancy) throws Exception {
        biomedical = biomedical(Calendar.getInstance(), pregnancy);
        org.junit.Assume.assumeTrue("Run with the focused SQLite JDBC fixture",
                Boolean.getBoolean("prep.renal.restriction.host"));
        Class.forName("org.sqlite.JDBC");
        SQLiteDatabase database = SQLiteDatabase.openDatabase(":memory:", "", null, 0, null);
        sqlite = database;
        VisitRepository.createTable(database);
        sqlite.execSQL(VisitRepository.ADD_VISIT_GROUP_COLUMN);
        VisitDetailsRepository.createTable(database);
        sqlite.execSQL("CREATE TABLE event(formSubmissionId TEXT PRIMARY KEY, baseEntityId TEXT, eventType TEXT,"
                + " syncStatus TEXT, json TEXT, eventDate TEXT, dateCreated TEXT)");
        visits = new VisitRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return database; }
            @Override public SQLiteDatabase getWritableDatabase() { return database; }
        };
        visits.addVisit(biomedical);
        for (String type : companionTypes()) {
            Event card = new Event().withBaseEntityId(CLIENT).withEventType(type)
                    .withFormSubmissionId(type + "-submit").withEventDate(biomedical.getDate());
            card.addObs(fixtureObservation("fixture_completed_card", "yes"));
            Visit visit = NCUtil.eventToVisit(card, type + "-visit");
            visit.setProcessed(true);
            visits.addVisit(visit);
        }
        var details = new VisitDetailsRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return database; }
        };
        org.smartregister.Context context = mock(org.smartregister.Context.class);
        when(context.applicationContext()).thenReturn(RuntimeEnvironment.getApplication());
        when(context.allSharedPreferences()).thenReturn(mock(AllSharedPreferences.class));
        ReflectionHelpers.setStaticField(org.smartregister.util.FormUtils.class, "instance",
                PrEPPreviousStartFormTest.StockForms.assetForms());
        CoreLibrary.init(context);
        KvpLibrary.init(context, null, 67, 32);
        ReflectionHelpers.setField(KvpLibrary.getInstance(), "visitRepository", visits);
        ReflectionHelpers.setField(KvpLibrary.getInstance(), "visitDetailsRepository", details);
    }

    private void writeBiomedicalRevision() {
        sqlite.execSQL("UPDATE visits SET visit_json = ?, form_submission_id = ? WHERE visit_id = ?",
                new Object[]{biomedical.getJson(), biomedical.getFormSubmissionId(), biomedical.getVisitId()});
    }

    private static ProviderVisit provider(Intent intent) {
        ProviderVisit visit = Robolectric.buildActivity(ProviderVisit.class, intent).get();
        PrEPVisitInteractor interactor = new PrEPVisitInteractor(intent.getStringExtra("prep_opened_day"), false,
                intent.getStringExtra("prep_visit_id"), intent.getStringExtra("prep_expected_submission_id"));
        if (intent.hasExtra(MarpPrEPLink.DAY)) interactor.bindServiceDay(intent.getStringExtra(MarpPrEPLink.DAY));
        ReflectionHelpers.setField(visit, "visitInteractor", interactor);
        ReflectionHelpers.setField(BaseKvpVisitInteractor.class, interactor, "appExecutors",
                new AppExecutors(Runnable::run, Runnable::run, Runnable::run));
        MemberObject member = new MemberObject();
        member.setBaseEntityId(CLIENT);
        member.setGender("Female");
        var callback = mock(BaseKvpVisitContract.InteractorCallBack.class);
        doAnswer(call -> {
            visit.initializeActions(call.getArgument(0));
            return null;
        }).when(callback).preloadActions(any());
        interactor.calculateActions(visit, member, callback);
        assertNull(visit.error);
        return visit;
    }

    public static class ProviderVisit extends PrEPVisitActivity {
        private String error;

        @Override public void initializeActions(LinkedHashMap<String, BaseKvpVisitAction> map) {
            actionList.clear();
            actionList.putAll(map);
        }
        @Override public void redrawVisitUI() { }
        @Override public void displayProgressBar(boolean show) { }
        @Override public void displayToast(String text) { error = text; }

        org.robolectric.shadows.ShadowActivity.IntentForResult open(int resource) {
            BaseKvpVisitAction action = actionList.get(getString(resource));
            assertNotNull(getString(resource), action);
            startForm(action);
            idle();
            return shadowOf(this).getNextStartedActivityForResult();
        }

        void returnFromWizard(Intent result) {
            onActivityResult(Constants.REQUEST_CODE_GET_JSON, Activity.RESULT_OK, result);
            idle();
        }
    }

    @Implements(value = HfKvpDao.class, isInAndroidSdk = false)
    public static class NewPrEPClientDao {
        @Implementation protected static boolean hasPrepFollowup(String client) { return false; }
        @Implementation protected static Date getHbvTestDate(String client) { return null; }
        @Implementation protected static Date getHcvTestDate(String client) { return null; }
        @Implementation protected static Date getCrclTestDate(String client) { return null; }
        @Implementation protected static String getCrclResults(String client) { return null; }
    }

    private static JSONObject prepared(String pregnancy) throws Exception {
        JSONObject form = asset("prep_visit_type");
        Calendar today = Calendar.getInstance();
        VisitRepository repository = mock(VisitRepository.class);
        Visit biomedical = biomedical(today, pregnancy);
        when(repository.getVisits(CLIENT, KVP_BIO_MEDICAL_SERVICE_VISIT)).thenReturn(List.of(biomedical));
        for (String type : companionTypes()) {
            Event card = new Event().withBaseEntityId(CLIENT).withEventType(type)
                    .withFormSubmissionId(type + "-submit").withEventDate(biomedical.getDate());
            card.addObs(fixtureObservation("fixture_completed_card", "yes"));
            when(repository.getVisits(CLIENT, type)).thenReturn(List.of(NCUtil.eventToVisit(card, type + "-visit")));
        }
        PrEPVisitTypePrefill.apply(form, null, null, CLIENT, today, repository);
        return form;
    }

    private static List<String> companionTypes() {
        return List.of(Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT,
                Constants.EVENT_TYPE.KVP_STRUCTURAL_SERVICE_VISIT, Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT);
    }

    private static Visit biomedical(Calendar today, String pregnancy) throws org.json.JSONException {
        Event event = new Event().withBaseEntityId(CLIENT).withEventType(KVP_BIO_MEDICAL_SERVICE_VISIT)
                .withFormSubmissionId("synthetic-biomedical-submission").withEventDate(today.getTime());
        event.addObs(fixtureObservation("testing_site", "facility"));
        if (pregnancy != null) {
            event.addObs(fixtureObservation(FIELD, pregnancy));
        }
        Visit source = NCUtil.eventToVisit(event, "synthetic-biomedical");
        source.setProcessed(true);
        return source;
    }

    private static Obs fixtureObservation(String key, String code) {
        return new Obs().withFormSubmissionField(key).withFieldCode(key).withFieldType("concept")
                .withFieldDataType("text").withValues(new ArrayList<>(List.of(code))).withHumanReadableValues(new ArrayList<>());
    }

    private static JSONObject asset(String name) throws Exception {
        try (var stream = RuntimeEnvironment.getApplication().getAssets().open("json.form/" + name + ".json")) {
            return new JSONObject(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static ActivityController<KvpJsonWizardFormActivity> open(JSONObject form) {
        PrEPVisitActivity visit = Robolectric.buildActivity(PrEPVisitActivity.class).get();
        visit.startFormActivity(form);
        return open(shadowOf(visit).getNextStartedActivityForResult().intent);
    }

    private static ActivityController<KvpJsonWizardFormActivity> open(Intent launch) {
        var controller = Robolectric.buildActivity(KvpJsonWizardFormActivity.class, launch);
        controller.get().setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
        controller.setup();
        idle();
        View decor = controller.get().getWindow().getDecorView();
        int width = View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY);
        int height = View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY);
        decor.measure(width, height);
        decor.layout(0, 0, 360, 640);
        idle();
        return controller;
    }

    private static RadioButton option(KvpJsonWizardFormActivity wizard, String field, String code) {
        RadioGroup group = (RadioGroup) wizard.getFormDataView("step1:" + field);
        assertNotNull(field, group);
        return Utils.getRadioButtons(group).stream()
                .filter(option -> code.equals(option.getTag(R.id.childKey))).findFirst().orElseThrow();
    }

    private static void choose(KvpJsonWizardFormActivity wizard, String field, String code) {
        RadioButton radio = option(wizard, field, code);
        assertTrue(field, radio.isShown());
        radio.performClick();
        idle();
    }

    private static JsonFormFragment pressSave(KvpJsonWizardFormActivity wizard) {
        var fragment = (JsonFormFragment) wizard.getSupportFragmentManager().findFragmentById(R.id.container);
        fragment.onOptionsItemSelected(new RoboMenuItem(R.id.action_save));
        idle();
        return fragment;
    }

    private static JSONObject saved(KvpJsonWizardFormActivity wizard) throws Exception {
        assertEquals(Activity.RESULT_OK, shadowOf(wizard).getResultCode());
        assertNotNull(shadowOf(wizard).getResultIntent());
        return new JSONObject(shadowOf(wizard).getResultIntent().getStringExtra("json"));
    }

    private static JSONObject field(JSONObject form, String field) throws Exception {
        return getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), field);
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }
}
