package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.select;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.widget;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.kvp.util.Constants.PrEP_FOLLOWUP_FORMS.SCREENING;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.app.Activity;
import android.app.Application;
import android.database.Cursor;
import android.content.Intent;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.TextView;

import com.google.gson.Gson;
import com.vijay.jsonwizard.customviews.DatePickerDialog;
import com.vijay.jsonwizard.customviews.ToasterLinearLayout;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.DateTime;
import org.joda.time.DateTimeUtils;
import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.smartregister.CoreLibrary;
import org.smartregister.chw.hf.HealthFacilityApplication;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDirectHivStop;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitialScreeningReasons;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitiationRestrictionNotice;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPMedicineAdmission;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningDiabetes;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningInjectableRestriction;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningPresentationTest;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningWeightCriterion;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningPriorSupply;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.hf.activity.PrEPProfileActivity;
import org.smartregister.chw.hf.activity.PrEPVisitActivity;
import org.smartregister.chw.hf.dao.PrEPOverdueQuery;
import org.smartregister.chw.hf.dao.PrEPSavedFollowUp;
import org.smartregister.chw.hf.dao.PrepCreatinineResults;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.hf.interactor.PrEPVisitInteractor;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineLoss;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineProfileStore;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineRegistration;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineFollowUp;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineRestrictionEvidence;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineScreeningAlerts;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineSpecimens;
import org.smartregister.chw.hf.sync.utils.PrEPProcessingReceipt;
import org.smartregister.chw.hf.sync.utils.PrEPVisitRevisions;
import org.smartregister.chw.hf.utils.PrEPProfileVisitState;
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
import org.smartregister.chw.kvp.util.PrEPDiabetesScreening;
import org.smartregister.chw.kvp.util.PrEPVisitsUtil;
import org.smartregister.chw.kvp.util.VisitUtils;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.repository.Repository;
import org.smartregister.util.FormUtils;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPCreatininePendingFormTest {
    private static final String CLIENT = "synthetic-pending-screening";
    private static final String OPENED_REVISION = "prep_crcl_opened_pending_revision";
    private static final String TARGET = "prep_crcl_exact_pending_revision";
    private static final String GIVEN = "crcl_result_given";
    private static final String DISPOSITION = "prep_crcl_pending_disposition";
    private static final String REPLACEMENT = "prep_crcl_new_sample_today";
    private static final String RESULT_DATE = "prep_crcl_result_day";
    private static final String COLLECTION_DAY = PrEPCreatinineCapture.COLLECTION_DAY;
    private static final String FUTURE_COLLECTION_EN = "The collection date cannot be in the future";
    private static final String FUTURE_COLLECTION_SW = "Tarehe ya kuchukua sampuli haiwezi kuwa ya baadaye";
    private static final String PENDING_QUESTION = "What happened to the creatinine sample?";
    private static final String LOST = "prep_crcl_confirmed_lost";
    private static final String REPLACE = "prep_crcl_replacement_collected";
    private static final String REPLACEMENT_DAY = "prep_crcl_replacement_day";
    private static final Gson GSON = new Gson();

    private SQLiteDatabase db;
    private VisitRepository visits;
    private VisitDetailsRepository details;

    @Before
    public void setUp() throws Exception {
        assumeTrue("Use the host SQLite adapter via the focused runner",
                Boolean.getBoolean("prep.renal.restriction.host"));
        clock("2026-12-03T10:15:00.550Z");
        Class.forName("org.sqlite.JDBC");
        db = SQLiteDatabase.openDatabase(":memory:", "", null, 0, null);
        visits = new VisitRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return db; }
            @Override public SQLiteDatabase getWritableDatabase() { return db; }
        };
        details = new VisitDetailsRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return db; }
            @Override public SQLiteDatabase getWritableDatabase() { return db; }
        };
        VisitRepository.createTable(db);
        db.execSQL(VisitRepository.ADD_VISIT_GROUP_COLUMN);
        VisitDetailsRepository.createTable(db);
        db.execSQL("CREATE TABLE event(formSubmissionId TEXT PRIMARY KEY, baseEntityId TEXT, eventType TEXT, "
                + "syncStatus TEXT, json TEXT)");
        db.execSQL("CREATE TABLE ec_prep_register(base_entity_id TEXT PRIMARY KEY, prep_status TEXT, is_closed INTEGER, "
                + "prep_initiation_date TEXT, crcl_results TEXT, crcl_test_date TEXT, hcv_test_date TEXT, hbv_test_date TEXT,"
                + " kvp_test_date TEXT)");
        db.execSQL("INSERT INTO ec_prep_register(base_entity_id, is_closed) VALUES (?, 0)", new Object[]{CLIENT});
        db.execSQL("CREATE TABLE ec_prep_hepatitis_and_crcl_test_results(entity_id TEXT, "
                + "base_entity_id TEXT PRIMARY KEY, form_submission_id TEXT, test_results TEXT, test_date TEXT, test_type TEXT, id TEXT, is_closed INTEGER DEFAULT 0, last_interacted_with INTEGER)");
        db.execSQL("CREATE TABLE ec_family_member(base_entity_id TEXT PRIMARY KEY, unique_id TEXT, relational_id TEXT, "
                + "dob TEXT, first_name TEXT, middle_name TEXT, last_name TEXT, gender TEXT, phone_number TEXT,"
                + " other_phone_number TEXT, first_name_normalized TEXT)");
        db.execSQL("INSERT INTO ec_family_member(base_entity_id, dob, gender, relational_id)"
                        + " VALUES (?, '2000-01-01', 'Male', 'synthetic-family')",
                new Object[]{CLIENT});
        db.execSQL("CREATE TABLE ec_family(base_entity_id TEXT PRIMARY KEY, first_name TEXT, primary_caregiver TEXT, "
                + "family_head TEXT, village_town TEXT)");
        db.execSQL("INSERT INTO ec_family(base_entity_id) VALUES ('synthetic-family')");
        db.execSQL("CREATE TABLE ec_anc_register(base_entity_id TEXT, is_closed INTEGER)");
        db.execSQL("CREATE TABLE ec_pregnancy_outcome(base_entity_id TEXT, is_closed INTEGER)");
        db.execSQL("CREATE TABLE ec_prep_followup(base_entity_id TEXT PRIMARY KEY, entity_id TEXT)");
        addSavedFollowUpColumns();

        FormUtils forms = mock(FormUtils.class);
        when(forms.getFormJson(anyString())).thenAnswer(call -> {
            try (var asset = RuntimeEnvironment.getApplication().getAssets()
                    .open("json.form/" + call.getArgument(0) + ".json")) {
                return new JSONObject(new String(asset.readAllBytes(), StandardCharsets.UTF_8));
            }
        });
        inject(FormUtils.class, null, "instance", forms);
        org.smartregister.Context context = mock(org.smartregister.Context.class);
        AllSharedPreferences preferences = mock(AllSharedPreferences.class);
        when(preferences.fetchRegisteredANM()).thenReturn("synthetic-provider");
        when(preferences.fetchDefaultLocalityId(anyString())).thenReturn("synthetic-location");
        when(context.allSharedPreferences()).thenReturn(preferences);
        when(context.applicationContext()).thenReturn(RuntimeEnvironment.getApplication());
        Repository repository = mock(Repository.class);
        when(repository.getReadableDatabase()).thenAnswer(call -> db);
        when(repository.getWritableDatabase()).thenAnswer(call -> db);
        inject(org.smartregister.dao.AbstractDao.class, null, "repository", repository);
        HealthFacilityApplication application = mock(HealthFacilityApplication.class);
        when(application.getRepository()).thenReturn(repository);
        inject(org.smartregister.view.activity.DrishtiApplication.class, null, "mInstance", application);
        CoreLibrary.reset(context);
        org.smartregister.family.FamilyLibrary.init(context, null, 67, 32);
        KvpLibrary.init(context, null, 67, 32);
        inject(KvpLibrary.class, KvpLibrary.getInstance(), "visitRepository", visits);
        inject(KvpLibrary.class, KvpLibrary.getInstance(), "visitDetailsRepository", details);
    }

    @After
    public void tearDown() {
        DateTimeUtils.setCurrentMillisSystem();
        if (db != null) db.close();
    }

    @Test
    public void ucsw452KnownUnverifiedAt11_1() throws Exception {
        glucoseSubmit("already_has_diabetes", "11.1", "unverified", true, "referred", "en");
    }

    @Test
    public void ucsw452KnownUnverifiedAt11_0() throws Exception {
        glucoseSubmit("already_has_diabetes", "11.0", "unverified", true, null, "sw");
    }

    @Test
    public void ucsw452ScreenedHighUnverified() throws Exception {
        glucoseSubmit("screened", "11.1", "unverified", false, null, "sw");
    }

    @Test
    public void ucsw452ScreenedLowUnverified() throws Exception {
        glucoseSubmit("screened", "11.0", "unverified", false, null, "en");
    }

    @Test
    public void ucsw452VerifiedChoiceSavesAndReopens() throws Exception {
        glucoseSubmit("already_has_diabetes", "11.1", "verified", true, "continuing", "en");
    }

    @Test
    public void ucsw452HighScreenedVisibleChoiceRejectsBlank() throws Exception {
        glucoseSubmit("screened", "11.1", "no_history", true, null, "en");
    }

    @Test
    public void ucsw452HighScreenedVisibleChoiceSaves() throws Exception {
        glucoseSubmit("screened", "11.1", "no_history", true, "referred", "sw");
    }

    @Test
    public void ucsw452ScreenedLowWithoutHistory() throws Exception {
        glucoseSubmit("screened", "7.5", "no_history", false, null, "sw");
    }

    @Test
    public void fiveCharacterGlucoseRetainsTrailingZeroThroughSaveAndProcess() throws Exception {
        glucoseSubmit("screened", "11.10", "no_history", true, "referred", "en");
    }

    private void glucoseSubmit(String status, String glucose, String evidence, boolean treatmentShown,
                               String treatment, String language) throws Exception {
        boolean known = status.equals("already_has_diabetes");
        boolean aboveThreshold = new BigDecimal(glucose).compareTo(new BigDecimal("11.0")) > 0;
        String readingKey = known ? "diabetes_glucose_known" : "diabetes_glucose_screened";
        String branch = known ? "diabetes_treatment_known" : "diabetes_treatment_new";
        long today = Instant.now().toEpochMilli();
        if (!"no_history".equals(evidence)) {
            // An earlier exact coded answer, or the same evidence with an unverified state.
            DateTimeUtils.setCurrentMillisFixed(today - TimeUnit.DAYS.toMillis(1));
            Visit prior = draft("prior", "returning_client");
            var priorObs = obs("diabetes_treatment", "continuing");
            var priorEvent = GSON.fromJson(prior.getJson(), Event.class);
            priorEvent.addObs(priorObs);
            db.execSQL("UPDATE visits SET visit_json = ?, pre_processed = '', processed = 1 WHERE visit_id = ?",
                    new Object[]{GSON.toJson(priorEvent), prior.getVisitId()});
            db.execSQL("UPDATE prep_visit_state SET submitted = ? WHERE visit_id = ?",
                    new Object[]{"verified".equals(evidence) ? 1 : 2, prior.getVisitId()});
            db.execSQL("INSERT INTO visit_details (visit_id, visit_key, details, json_details,"
                            + " visit_details_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    new Object[]{prior.getVisitId(), "diabetes_treatment", "continuing", GSON.toJson(priorObs),
                            "prior-treatment-detail", prior.getCreatedAt().getTime(), prior.getCreatedAt().getTime()});
        }
        assertTrue(SystemClock.setCurrentTimeMillis(today));
        // Advance through the actual Submit transaction and keep the attestation after the database writes.
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());

        // Complete the two unrelated cards in the synthetic draft so local Process can run.
        Visit initial = draft("screening-submit", "returning_client",
                obs("prep_status", "discontinued_quit"), obs("condoms_given", "no"));
        String scenario = language + " " + status + " " + glucose + " " + evidence;
        Visit saved;
        try (Screening screening = launch(initial, "returning_client", language)) {
            var form = screening.form();
            assertEquals(evidence, form.getmJSONObject().getJSONObject("global").getString("prep_diabetes_evidence"));
            answerNegativeHivTest(form);
            chooseGlucoseFixture(form, "diabetes_screening", status);
            EditText reading = widget(form, EditText.class, readingKey, null);
            assertTrue(reading.isShown());
            reading.setText(glucose);
            settleGlucoseRules(form);
            assertEquals(scenario, treatmentShown, widget(form, View.class, branch, null).isShown());
            if (known && "unverified".equals(evidence)) {
                assertEquals(5, field(form.getmJSONObject(), branch).getJSONArray("options").length());
                assertNull(field(form.getmJSONObject(), "diabetes_unverified_treatment"));
            }
            assertEquals(aboveThreshold,
                    widget(form, View.class, "diabetes_high", null).isShown());
            if (treatment != null) {
                chooseGlucoseFixture(form, branch, treatment);
            }
            chooseGlucoseFixture(form, "hypertension_screening", "not_screened");
            chooseGlucoseFixture(form, "prep_known_kidney_disease", "no");
            chooseGlucoseFixture(form, "nephrotoxic_drugs", "no");
            for (String field : List.of("tested_hbv", "tested_hcv", "tested_crcl")) {
                if (widget(form, RadioButton.class, field, "no").isShown()) {
                    chooseGlucoseFixture(form, field, "no");
                }
            }
            widget(form, EditText.class, "client_weight", null).setText("60");
            settleGlucoseRules(form);
            if (widget(form, RadioButton.class, "acute_hiv", "no").isShown()) {
                chooseGlucoseFixture(form, "acute_hiv", "no");
            }
            chooseGlucoseFixture(form, "health_edu_sti_provided", "no");
            chooseGlucoseFixture(form, "sti_rti_screening", "not_screened");

            if (treatmentShown && treatment == null) {
                var fragment = (com.vijay.jsonwizard.fragments.JsonFormFragment)
                        form.getSupportFragmentManager().findFragmentById(com.vijay.jsonwizard.R.id.container);
                fragment.onOptionsItemSelected(new org.robolectric.fakes.RoboMenuItem(com.vijay.jsonwizard.R.id.action_save));
                idle();
                assertNull(Shadow.<ShadowActivity>extract(form).getResultIntent());
                assertTrue(fragment.getPresenter().getInvalidFields().keySet().toString(),
                        fragment.getPresenter().getInvalidFields().keySet().stream()
                                .anyMatch(key -> key.endsWith(":" + branch)));
                assertTrue(visits.isPrEPVisitDraft(initial.getVisitId()));
                assertEquals(initial.getFormSubmissionId(), screening.submission());
                System.out.println(scenario + " | visible unanswered treatment blocks native form Save");
                return;
            }

            var returned = PrEPPreferredTypeFormTest.save(form);
            assertEquals(status, field(returned, "diabetes_screening").getString("value"));
            assertEquals(glucose, field(returned, readingKey).getString("value"));
            var canonical = field(returned, "diabetes_treatment");
            if (treatment != null) {
                assertEquals(treatment, canonical.getString("value"));
            }
            screening.host.deliver(Shadow.<ShadowActivity>extract(form).getResultIntent());
            idle();
            assertNull(screening.host.error, screening.host.error);
            saved = visits.getPrEPVisit(CLIENT, initial.getVisitId(), screening.submission());
            assertNotNull(saved);
        }

        assertEquals(status, answer(saved, "diabetes_screening"));
        assertEquals(glucose, answer(saved, readingKey));
        assertNull(answer(saved, known ? "diabetes_glucose_screened" : "diabetes_glucose_known"));
        assertEquals(treatment, answer(saved, "diabetes_treatment"));
        var treatmentDetails = details.getPrEPVisitDetails(saved.getVisitId()).stream()
                .filter(row -> "diabetes_treatment".equals(row.getVisitKey())).collect(java.util.stream.Collectors.toList());
        assertEquals(treatment == null ? 0 : 1, treatmentDetails.size());
        if (treatment != null) {
            assertEquals(treatment, treatmentDetails.get(0).getDetails());
        }
        String key = PrEPDiabetesScreening.HIDDEN_TREATMENT_EVIDENCE;
        JSONObject snapshot = new JSONObject(saved.getJson());
        JSONObject eventDetails = snapshot.getJSONObject("details");
        boolean intentionallyHidden = "unverified".equals(evidence) && !known && aboveThreshold;
        if (intentionallyHidden) {
            String expected = status + "|" + glucose;
            assertEquals(expected, eventDetails.getString(key));
            // The same exact clinical observations cannot supply the missing evidence on their own.
            eventDetails.remove(key);
            assertNull(PrEPDiabetesScreening.readDraft(visits, replaceScreeningSnapshots(saved, snapshot)));
            eventDetails.put(key, status + "|12.0");
            assertNull(PrEPDiabetesScreening.readDraft(visits, replaceScreeningSnapshots(saved, snapshot)));
            eventDetails.put(key, expected);
            saved = replaceScreeningSnapshots(saved, snapshot);
        } else {
            assertFalse(eventDetails.has(key));
        }
        var assessment = PrEPDiabetesScreening.readDraft(visits, saved);
        assertNotNull(scenario, assessment);
        assertEquals(treatment, assessment.treatment);
        assertEquals(known || aboveThreshold, assessment.diabetesContext);
        try (Screening reopened = launch(saved, "returning_client", language)) {
            var form = reopened.form();
            settleGlucoseRules(form);
            assertEquals(glucose, widget(form, EditText.class, readingKey, null).getText().toString());
            assertEquals(scenario + " reopened visibility", treatmentShown, widget(form, View.class, branch, null).isShown());
            if (treatment != null) {
                assertTrue(widget(form, RadioButton.class, branch, treatment).isChecked());
            }
            var visitType = mock(BaseKvpVisitAction.class);
            when(visitType.getActionStatus()).thenReturn(BaseKvpVisitAction.Status.COMPLETED);
            reopened.host.addVisitType(visitType);
            reopened.host.submitVisit();
            assertTrue(scenario + " Submit toast " + reopened.host.error, reopened.host.closedAfterSubmit);
            assertFalse(visits.isPrEPVisitDraft(saved.getVisitId()));
        }

        Visit submitted = visits.getLatestPrEPVisitOutsideDrafts(CLIENT);
        assertEquals(saved.getVisitId(), submitted.getVisitId());
        assertNotEquals(saved.getFormSubmissionId(), submitted.getFormSubmissionId());
        assertEquals(treatment, PrEPDiabetesScreening.readSubmitted(visits, submitted).treatment);
        assertEquals(PrEPVisitsUtil.Complete, PrEPVisitsUtil.getPrEPVisitStatus(submitted, visits));
        processGlucoseFixture(submitted);
        Visit processed = visits.getPrEPVisit(CLIENT, submitted.getVisitId(), submitted.getFormSubmissionId());
        assertTrue(processed.getProcessed());
        assertEquals(glucose, answer(processed, readingKey));
        assertEquals(treatment, PrEPDiabetesScreening.readSubmitted(visits, processed).treatment);
        System.out.println(scenario + " | visible=" + treatmentShown + " | saved and reopened reading=" + glucose
                + " treatment=" + treatment + " | Submit and local Process passed");
    }

    private Visit replaceScreeningSnapshots(Visit visit, JSONObject snapshot) {
        String json = snapshot.toString();
        db.execSQL("UPDATE visits SET visit_json = ?, pre_processed = ? WHERE visit_id = ?",
                new Object[]{json, json, visit.getVisitId()});
        return visits.getPrEPVisit(CLIENT, visit.getVisitId(), visit.getFormSubmissionId());
    }

    private void processGlucoseFixture(Visit visit) throws Exception {
        assertEquals(List.of(visit.getFormSubmissionId()), processPrEPFixture(visit));
    }

    private List<Object> processPrEPFixture(Visit visit) throws Exception {
        if (PrEPInitialScreeningReasons.completedPositiveScreening(visit)) {
            List<Object> ids = new ArrayList<>();
            bindLocalProcessProjection(ids);
            PrEPProcessingReceipt.processSelectedVisit(visit);
            return ids;
        }
        // Use the local manual-Process path with a SQLite queue and a projection boundary recorder.
        Class<?> writerType = Class.forName(PrEPVisitsUtil.class.getName() + "$EventWriter");
        Class<?> processorType = Class.forName(PrEPVisitsUtil.class.getName() + "$PendingProcessor");
        var writer = Proxy.newProxyInstance(writerType.getClassLoader(), new Class<?>[]{writerType},
                (proxy, method, args) -> {
                    Event event = (Event) args[0];
                    db.execSQL("INSERT INTO event (formSubmissionId, baseEntityId, eventType, syncStatus, json)"
                                    + " VALUES (?, ?, ?, ?, ?)",
                            new Object[]{event.getFormSubmissionId(), event.getBaseEntityId(), event.getEventType(),
                                    org.smartregister.repository.BaseRepository.TYPE_Unprocessed, GSON.toJson(event)});
                    return null;
                });
        var projected = new ArrayList<>();
        var processor = Proxy.newProxyInstance(processorType.getClassLoader(), new Class<?>[]{processorType},
                (proxy, method, args) -> {
                    projected.addAll((List<?>) args[0]);
                    return null;
                });
        var process = PrEPVisitsUtil.class.getDeclaredMethod("manualProcessVisit",
                VisitRepository.class, Visit.class, writerType, processorType);
        process.setAccessible(true);
        process.invoke(null, visits, visit, writer, processor);
        return projected;
    }

    private static void chooseGlucoseFixture(KvpJsonWizardFormActivity form, String key, String answer)
            throws Exception {
        select(form, key, answer);
        settleGlucoseRules(form);
    }

    private static void settleGlucoseRules(KvpJsonWizardFormActivity form) throws Exception {
        for (int i = 0; i < 2; i++) {
            var settled = new java.util.concurrent.CountDownLatch(1);
            form.getAppExecutors().diskIO().execute(settled::countDown);
            assertTrue(settled.await(5, java.util.concurrent.TimeUnit.SECONDS));
            idle();
        }
    }

    @Test
    public void englishStillWaitingSavesReopensAndUsesSameSpecimenOnNextVisit() throws Exception {
        stillWaiting("en", PENDING_QUESTION, "Still waiting at the lab",
                "Follow up with the laboratory for the pending creatinine result");
    }

    @Test
    public void kiswahiliStillWaitingSavesReopensAndUsesSameSpecimenOnNextVisit() throws Exception {
        stillWaiting("sw", "Nini kimetokea kwa sampuli ya creatinine?", "Bado inasubiriwa maabara",
                "Fuatilia maabara kupata majibu ya creatinine yanayosubiriwa");
    }

    @Test
    public void linkedDueHepatitisSurvivesRenalEditsAndReopenWithoutDuplicationInEnglish() throws Exception {
        linkedDueHepatitisSurvivesRenalEdits("en");
    }

    @Test
    public void linkedDueHepatitisSurvivesRenalEditsAndReopenWithoutDuplicationInKiswahili() throws Exception {
        linkedDueHepatitisSurvivesRenalEdits("sw");
    }

    private void linkedDueHepatitisSurvivesRenalEdits(String language) throws Exception {
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        String type = Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
        String marpVisit = "marp-same-day";
        String marpSubmission = "marp-same-day-submission";
        Event marp = new Event();
        marp.setEventType(type);
        marp.setBaseEntityId(CLIENT);
        marp.setFormSubmissionId(marpSubmission);
        marp.setEventDate(new Date());
        marp.addObs(obs("hep_b_testing", "no"));
        marp.addObs(obs("hep_c_testing", "yes"));
        marp.addObs(obs("hep_c_result_given", "no"));
        String storedDay = marp.getEventDate().toInstant().toString();
        db.execSQL("CREATE TABLE ec_kvp_hepatitis_test_results(base_entity_id TEXT PRIMARY KEY, entity_id TEXT,"
                + " test_type TEXT, form_submission_id TEXT, test_date TEXT, test_results TEXT, is_closed INTEGER)");
        db.execSQL("INSERT INTO visits(visit_id, base_entity_id, visit_type, form_submission_id, visit_json,"
                        + " pre_processed, processed, visit_date, created_at, updated_at) VALUES (?, ?, ?, ?, ?, '', 1, ?, ?, ?)",
                new Object[]{marpVisit, CLIENT, type, marpSubmission, GSON.toJson(marp), marp.getEventDate().getTime(),
                        marp.getEventDate().getTime(), marp.getEventDate().getTime()});
        db.execSQL("INSERT INTO event VALUES (?, ?, ?, 'Synced', ?, NULL)",
                new Object[]{marpSubmission, CLIENT, type, GSON.toJson(marp)});
        for (String companion : List.of(Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT,
                Constants.EVENT_TYPE.KVP_STRUCTURAL_SERVICE_VISIT, Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT)) {
            Event card = new Event().withBaseEntityId(CLIENT).withEventType(companion)
                    .withFormSubmissionId(companion + "-submitted").withEventDate(marp.getEventDate());
            card.addObs(obs("fixture_completed_card", "yes"));
            db.execSQL("INSERT INTO visits(visit_id, base_entity_id, visit_type, form_submission_id, visit_json,"
                            + " pre_processed, processed, visit_date, created_at, updated_at) VALUES (?, ?, ?, ?, ?, '', 1, ?, ?, ?)",
                    new Object[]{companion + "-visit", CLIENT, companion, card.getFormSubmissionId(), GSON.toJson(card),
                            marp.getEventDate().getTime(), marp.getEventDate().getTime(), marp.getEventDate().getTime()});
        }

        Visit selected = draft("linked-hepatitis", "returning_client");
        for (String result : List.of("negative", "positive")) {
            String revision = marpSubmission + "-" + result;
            marp.setFormSubmissionId(revision);
            marp.setDateEdited(new Date());
            marp.getObs().removeIf(answer -> List.of("hep_c_result_given", "hep_c_result")
                    .contains(answer.getFormSubmissionField()));
            marp.addObs(obs("hep_c_result_given", "yes"));
            marp.addObs(obs("hep_c_result", result));
            db.execSQL("UPDATE visits SET form_submission_id = ?, visit_json = ? WHERE visit_id = ?",
                    new Object[]{revision, GSON.toJson(marp), marpVisit});
            db.execSQL("INSERT INTO event VALUES (?, ?, ?, 'Synced', ?, NULL)",
                    new Object[]{revision, CLIENT, type, GSON.toJson(marp)});
            String virus = "hep_c";
            String row = marpVisit + "-" + virus;
            String registrationId = java.util.UUID.nameUUIDFromBytes(
                    ("marp:" + virus + ":" + marpVisit + ":" + revision)
                            .getBytes(StandardCharsets.UTF_8)).toString();
            Event registration = new Event();
            registration.setBaseEntityId(CLIENT);
            registration.setFormSubmissionId(registrationId);
            registration.setEventType("Hepatitis Test Results Registration");
            registration.setEventDate(marp.getEventDate());
            registration.addDetails("marp_parent_visit_id", marpVisit);
            registration.addDetails("marp_parent_submission_id", revision);
            registration.addObs(obs("visit_id", row));
            registration.addObs(obs("test_type", virus));
            registration.addObs(obs("test_date", storedDay));
            registration.addObs(obs("test_results", result));
            db.execSQL("INSERT INTO event VALUES (?, ?, ?, 'Synced', ?, NULL)",
                    new Object[]{registrationId, CLIENT, registration.getEventType(), GSON.toJson(registration)});
            db.execSQL("INSERT OR REPLACE INTO ec_kvp_hepatitis_test_results VALUES (?, ?, ?, ?, ?, ?, 0)",
                    new Object[]{row, CLIENT, virus, registrationId, storedDay, result});
            boolean providerOverride = "positive".equals(result);
            try (Screening screening = launch(selected, "returning_client", language)) {
                var form = screening.form();
                PrEPScreeningPresentationTest.settle(form);
                assertTrue(widget(form, RadioButton.class, "tested_hbv", "no").isChecked());
                assertTrue(widget(form, RadioButton.class, "hcv_results", result).isChecked());
                select(form, "diabetes_screening", "not_screened");
                select(form, "hypertension_screening", "not_screened");
                for (String field : List.of("prep_known_kidney_disease", "nephrotoxic_drugs", "tested_crcl")) {
                    if (widget(form, RadioButton.class, field, "no").isShown()) {
                        select(form, field, "no");
                    }
                }
                if (providerOverride) {
                    select(form, "tested_hcv", "no");
                }
                answerNegativeHivTest(form);
                widget(form, EditText.class, "client_weight", null).setText("60");
                if (widget(form, RadioButton.class, "acute_hiv", "no").isShown()) {
                    select(form, "acute_hiv", "no");
                }
                select(form, "health_edu_sti_provided", "no");
                select(form, "sti_rti_screening", "not_screened");
                selected = screening.save();
            }
            assertEquals("no", answer(selected, "tested_hbv"));
            assertEquals(providerOverride ? "no" : "yes", answer(selected, "tested_hcv"));
            var saved = GSON.fromJson(selected.getJson(), Event.class);
            assertEquals(providerOverride ? null : row + ":" + registrationId, saved.getDetails().get(
                    org.smartregister.chw.kvp.util.PrEPMarpHepatitis.key(virus)));
            try (var rows = db.rawQuery("SELECT COUNT(*) FROM ec_prep_hepatitis_and_crcl_test_results", null)) {
                assertTrue(rows.moveToFirst());
                assertEquals(0, rows.getInt(0));
            }
        }
        try (Screening screening = launch(selected, "returning_client", language)) {
            PrEPScreeningPresentationTest.settle(screening.form());
            assertTrue(widget(screening.form(), RadioButton.class, "tested_hcv", "no").isChecked());
        }
    }

    @Test
    public void legacyLossPrefillRequiresNewDispositionAndWaitingClearsIt() throws Exception {
        var original = pending("old-selection", "2026-12-01");
        var current = draft("preselected", "returning_client", obs(LOST, original.selection.revision));
        try (Screening screening = launch(current, "returning_client", "en")) {
            var form = screening.form();
            assertNull(field(form.getmJSONObject(), LOST));
            assertNull(field(form.getmJSONObject(), REPLACE));
            for (String option : List.of("returned", "waiting", "lost")) {
                assertFalse(widget(form, RadioButton.class, DISPOSITION, option).isChecked());
            }
            answerRenalPrerequisites(form);
            finishEligibleAnswers(form);
            PrEPPreferredTypeFormTest.assertRejected(form, DISPOSITION, "Please select an answer");
            assertEquals(current.getFormSubmissionId(), screening.submission());

            select(form, DISPOSITION, "lost");
            assertFalse(widget(form, RadioButton.class, REPLACEMENT, "yes").isChecked());
            assertFalse(widget(form, RadioButton.class, REPLACEMENT, "no").isChecked());
            PrEPPreferredTypeFormTest.assertRejected(form, REPLACEMENT, "Please select an answer");
            select(form, REPLACEMENT, "yes");
            select(form, DISPOSITION, "waiting");
            Visit saved = screening.save();
            assertWaitingSave(saved, original);
            assertNull(answer(saved, LOST));
            assertNull(answer(saved, REPLACE));
            assertNull(answer(saved, REPLACEMENT));
            assertNull(answer(saved, REPLACEMENT_DAY));
        }
    }

    @Test
    public void lossWithoutReplacementPersistsAndShowsTheBilingualReminder() throws Exception {
        var original = pending("original-loss", "2026-12-01");
        Visit saved;
        try (Screening screening = launch(draft("loss", "returning_client"), "returning_client", "sw")) {
            var form = screening.form();
            answerRenalPrerequisites(form);
            select(form, DISPOSITION, "lost");
            assertTrue(visibleText(form, "Sampuli mpya imechukuliwa leo?"));
            assertOptionCaption(form, REPLACEMENT, "yes", "Ndio");
            assertOptionCaption(form, REPLACEMENT, "no", "Hapana");
            select(form, REPLACEMENT, "no");
            assertTrue(visibleText(form, "Chukua sampuli mpya ya creatinine katika hudhurio lijalo"));
            finishEligibleAnswers(form);
            saved = screening.save();
        }
        assertSpecimenAction(saved, original, true, false);
        try (Screening reopened = launch(saved, "returning_client", "en")) {
            assertTrue(widget(reopened.form(), RadioButton.class, DISPOSITION, "lost").isChecked());
            assertTrue(widget(reopened.form(), RadioButton.class, REPLACEMENT, "no").isChecked());
            assertTrue(visibleText(reopened.form(), "Collect a new creatinine sample at the next visit"));
        }
        applyAndReplay(saved);
        assertEquals(PrEPCreatinineSpecimens.Status.LOST, latest(original).status);
        assertTrue(PrEPCreatinineSpecimens.pending(db, CLIENT).isEmpty());
        assertEquals(1, count("ec_prep_hepatitis_and_crcl_test_results"));
        JSONObject history = new JSONObject().put("step1", new JSONObject().put("fields", new JSONArray()));
        PrEPCreatinineLoss.showHistory(history, db, saved, GSON.fromJson(saved.getJson(), Event.class),
                RuntimeEnvironment.getApplication());
        assertTrue(field(history, LOST + "_history").getString("text").endsWith(original.selection.specimenId));
        markProcessed(saved);
        assertHistoryPreservesDisposition(saved);
    }

    @Test
    public void replacementUsesClinicDayAndOnlyClosesTheMatchedSpecimen() throws Exception {
        var original = pending("old", "2026-12-02");
        Visit saved;
        try (Screening screening = launch(draft("replacement", "returning_client"), "returning_client", "en")) {
            var form = screening.form();
            answerRenalPrerequisites(form);
            select(form, DISPOSITION, "lost");
            select(form, REPLACEMENT, "yes");
            assertNull(field(form.getmJSONObject(), REPLACEMENT_DAY));
            finishEligibleAnswers(form);
            saved = screening.save();
        }
        assertSpecimenAction(saved, original, true, true);
        applyAndReplay(saved, original);
        var replacement = PrEPCreatinineSpecimens.pending(db, CLIENT).get(0);
        assertEquals("2026-12-03", replacement.collectionDay);
        assertEquals(original.selection.specimenId, replacement.replacesSpecimen);
        assertEquals(PrEPCreatinineSpecimens.Status.LOST, latest(original).status);
        assertEquals(2, count("ec_prep_hepatitis_and_crcl_test_results"));
        markProcessed(saved);
        clock("2026-12-04T10:15:00.550Z");
        try (Screening next = launch(draft("next-after-loss", "returning_client"), "returning_client", "en")) {
            assertEquals(replacement.selection.revision, next.openedRevision());
            assertFalse(widget(next.form(), RadioButton.class, DISPOSITION, "lost").isChecked());
            assertTrue(visibleText(next.form(),
                    "A creatinine specimen is awaiting results. Specimen collection date: 03-12-2026"));
        }
    }

    private PrEPCreatinineSpecimens.State latest(PrEPCreatinineSpecimens.State original) {
        return PrEPCreatinineSpecimens.find(db, CLIENT, original.selection.sourceVisitId,
                original.selection.sourceSubmissionId, original.selection.specimenId);
    }

    private void markProcessed(Visit saved) {
        db.execSQL("UPDATE prep_visit_state SET submitted = 1 WHERE visit_id = ?", new Object[]{saved.getVisitId()});
        db.execSQL("UPDATE visits SET processed = 1 WHERE visit_id = ?", new Object[]{saved.getVisitId()});
    }

    private void assertHistoryPreservesDisposition(Visit saved) throws Exception {
        Event revised = GSON.fromJson(saved.getJson(), Event.class);
        PrEPVisitRevisions.linkReplacement(revised, saved.getFormSubmissionId());
        revised.setFormSubmissionId("history-" + saved.getVisitId());
        Visit history = NCUtil.eventToVisit(revised, saved.getVisitId());
        int revisions = count("prep_creatinine_specimen_revision");
        assertNull(preparedCompanion(history));
        assertEquals(revisions, count("prep_creatinine_specimen_revision"));
    }

    private void applyAndReplay(Visit saved) throws Exception {
        applyAndReplay(saved, null);
    }

    private void applyAndReplay(Visit saved, PrEPCreatinineSpecimens.State interruptReplacement) throws Exception {
        applyAndReplay(saved, interruptReplacement, true);
    }

    private void applyAndReplay(Visit saved, PrEPCreatinineSpecimens.State interruptReplacement, boolean mutation)
            throws Exception {
        Event companion = preparedCompanion(saved);
        Event primary = GSON.fromJson(saved.getJson(), Event.class);
        var identifier = PrEPCreatinineRegistration.class.getDeclaredMethod("derivedCompanion", String.class);
        identifier.setAccessible(true);
        companion.setBaseEntityId(CLIENT);
        companion.setEntityType("ec_prep_hepatitis_and_crcl_test_results");
        if (!mutation) {
            companion.setEventType(PrEPVisitsUtil.TEST_RESULTS_EVENT);
        }
        companion.setFormSubmissionId((String) identifier.invoke(null, saved.getFormSubmissionId()));
        companion.setEventDate(saved.getDate());
        companion.addObs(obs("visit_id", saved.getVisitId() + "-crcl"));
        companion.addObs(obs("test_type", "crcl"));
        for (Event event : List.of(primary, companion)) {
            db.execSQL("INSERT INTO event (formSubmissionId, baseEntityId, eventType, syncStatus, json)"
                    + " VALUES (?, ?, ?, 'Synced', ?)", new Object[]{event.getFormSubmissionId(),
                    CLIENT, event.getEventType(), historyFixtureJson(event, saved.getDate().getTime())});
        }
        var apply = PrEPCreatinineRegistration.class.getDeclaredMethod("applyDownloaded", SQLiteDatabase.class,
                org.smartregister.domain.Event.class,
                Class.forName("org.smartregister.chw.hf.sync.utils.PrEPCreatinineMutation$Decoder"));
        apply.setAccessible(true);
        JSONObject wire = new JSONObject(GSON.toJson(companion));
        wire.remove("eventDate");
        var downloaded = GSON.fromJson(wire.toString(), org.smartregister.domain.Event.class);
        if (interruptReplacement != null) {
            db.execSQL("CREATE TRIGGER interrupt_replacement BEFORE INSERT ON ec_prep_hepatitis_and_crcl_test_results"
                    + " BEGIN SELECT RAISE(ABORT, 'synthetic projection failure'); END");
            try {
                org.junit.Assert.assertThrows(java.lang.reflect.InvocationTargetException.class,
                        () -> apply.invoke(null, db, downloaded, null));
                assertSamePending(interruptReplacement);
            } finally {
                db.execSQL("DROP TRIGGER interrupt_replacement");
            }
        }
        db.beginTransactionNonExclusive();
        try {
            assertEquals(mutation, apply.invoke(null, db, downloaded, null));
            if (!mutation) {
                // An ordinary companion returns to the existing client processor for projection.
                String category = "below_60".equals(answer(saved, "prep_crcl_exact_outcome")) ? "less_than_60" : "normal";
                db.execSQL("INSERT INTO ec_prep_hepatitis_and_crcl_test_results"
                                + " (entity_id, base_entity_id, form_submission_id, test_results, test_date, test_type)"
                                + " VALUES (?, ?, ?, ?, ?, 'crcl')",
                        new Object[]{CLIENT, saved.getVisitId() + "-crcl", companion.getFormSubmissionId(), category,
                                answer(saved, "prep_crcl_collection_day")});
            }
            int revisions = count("prep_creatinine_specimen_revision");
            assertEquals(mutation, apply.invoke(null, db, downloaded, null));
            assertEquals(revisions, count("prep_creatinine_specimen_revision"));
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private void assertSpecimenAction(Visit saved, PrEPCreatinineSpecimens.State source,
                                      boolean lost, boolean replacement) throws Exception {
        String revision = source.selection.revision;
        assertEquals(lost ? revision : null, answer(saved, LOST));
        assertEquals(replacement ? revision : null, answer(saved, REPLACE));
        assertEquals(replacement ? "03-12-2026" : null, answer(saved, REPLACEMENT_DAY));
        Event companion = preparedCompanion(saved);
        assertEquals("PrEP Creatinine Specimen Mutation v1", companion.getEventType());
        JSONObject target = new JSONObject(companion.getDetails().get("prep_crcl_original_specimen_v1"));
        assertEquals(source.selection.sourceVisitId, target.getString("visit"));
        assertEquals(source.selection.sourceSubmissionId, target.getString("source"));
        assertEquals(source.selection.specimenId, target.getString("row"));
        assertEquals(revision, target.getString("expected"));
        assertEquals(source.collectionDay, target.getString("collection"));
        assertEquals(lost, target.getBoolean("loss"));
        assertEquals(replacement ? "2026-12-03" : "", target.optString("replacementDay"));
    }

    private static void assertOptionCaption(KvpJsonWizardFormActivity form, String selector, String revision,
                                            String expected) {
        RadioButton option = widget(form, RadioButton.class, selector, revision);
        assertTrue(option.isShown());
        assertEquals(expected, option.getText().toString());
        var node = option.createAccessibilityNodeInfo();
        try {
            assertEquals(expected, node.getText().toString());
            assertNull(node.getContentDescription());
        } finally {
            node.recycle();
        }
    }

    private static void assertOptions(KvpJsonWizardFormActivity form, String key, String... expected) throws Exception {
        JSONArray fields = form.getmJSONObject().getJSONObject("step1").getJSONArray("fields");
        JSONArray options = getFieldJSONObject(fields, key).getJSONArray("options");
        assertEquals(expected.length, options.length());
        for (int i = 0; i < expected.length; i++) {
            JSONObject option = options.getJSONObject(i);
            assertEquals(expected[i], option.getString("key"));
            assertEquals("concept", option.getString("openmrs_entity"));
            assertEquals(expected[i], option.getString("openmrs_entity_id"));
        }
    }

    private void stillWaiting(String language, String question, String noCaption, String reminder) throws Exception {
        PrEPCreatinineSpecimens.State original = pending("original", "2026-12-01");
        Visit draft = draft("return", "returning_client");
        Visit saved;
        try (Screening screening = launch(draft, "returning_client", language)) {
            assertEquals(original.selection.revision, screening.openedRevision());
            answerRenalPrerequisites(screening.form());
            PrEPScreeningPresentationTest.assertInfoNotice(screening.form(), "prep_crcl_single_pending",
                    "sw".equals(language) ? "Sampuli ya kreatinini inasubiri majibu. Tarehe ya kuchukua sampuli: 01-12-2026"
                            : "A creatinine specimen is awaiting results. Specimen collection date: 01-12-2026");
            assertTrue("Missing " + question, visibleText(screening.form(), question));
            assertFalse(widget(screening.form(), RadioButton.class, "tested_crcl", "no").isShown());
            assertFalse(visibleText(screening.form(), reminder));
            assertOptionCaption(screening.form(), DISPOSITION, "waiting", noCaption);
            assertOptionCaption(screening.form(), DISPOSITION, "returned",
                    "sw".equals(language) ? "Majibu yamerudi" : "Result returned");
            assertOptionCaption(screening.form(), DISPOSITION, "lost",
                    "sw".equals(language) ? "Sampuli imepotea au imekataliwa" : "Sample lost or rejected");
            select(screening.form(), DISPOSITION, "waiting");
            PrEPScreeningPresentationTest.assertWarningNotice(screening.form(),
                    "prep_crcl_pending_lab_reminder", reminder);
            assertFalse(widget(screening.form(), EditText.class, "prep_crcl_lab_ml_min", null).isShown());
            finishEligibleAnswers(screening.form());
            saved = screening.save();
        }
        assertWaitingSave(saved, original);
        try (Screening reopened = launch(saved, "returning_client", language)) {
            assertTrue(widget(reopened.form(), RadioButton.class, DISPOSITION, "waiting").isChecked());
            assertTrue(visibleText(reopened.form(), reminder));
            assertEquals(original.selection.revision, reopened.openedRevision());
        }
        // Simulate the processed checkpoint after checking the actual companion decision.
        assertNull(preparedCompanion(saved));
        db.execSQL("UPDATE prep_visit_state SET submitted = 1 WHERE visit_id = ?", new Object[]{saved.getVisitId()});
        db.execSQL("UPDATE visits SET processed = 1 WHERE visit_id = ?", new Object[]{saved.getVisitId()});
        clock("2026-12-04T10:15:00.550Z");
        try (Screening next = launch(draft("next", "returning_client"), "returning_client", language)) {
            answerRenalPrerequisites(next.form());
            assertTrue(visibleText(next.form(), question));
            assertEquals(original.selection.revision, next.openedRevision());
            assertFalse(widget(next.form(), RadioButton.class, DISPOSITION, "waiting").isChecked());
            assertFalse(visibleText(next.form(), reminder));
        }
        assertSamePending(original);
    }

    @Test
    public void medicinesReminderAllowsSaveWithoutAcknowledgmentInEnglish() throws Exception {
        checkKidneyReminderAndOralSave("en", false);
    }

    @Test
    public void medicinesReminderAllowsSaveWithoutAcknowledgmentInKiswahili() throws Exception {
        checkKidneyReminderAndOralSave("sw", false);
    }

    @Test
    public void knownKidneyDiseaseRemindsAndAllowsOralSaveAndSubmitInEnglish() throws Exception {
        checkKidneyReminderAndOralSave("en", true);
    }

    @Test
    public void knownKidneyDiseaseRemindsAndAllowsOralSaveAndSubmitInKiswahili() throws Exception {
        checkKidneyReminderAndOralSave("sw", true);
    }

    @Test
    public void measuredLowClearanceBlocksOralSaveAndSubmitInEnglish() throws Exception {
        checkMeasuredLowClearanceHandoff("en", ISSUE_352_SCREENING_EN, ISSUE_352_INITIATION_EN);
    }

    @Test
    public void measuredLowClearanceBlocksOralSaveAndSubmitInKiswahili() throws Exception {
        checkMeasuredLowClearanceHandoff("sw", ISSUE_352_SCREENING_SW, ISSUE_352_INITIATION_SW);
    }

    @Test
    public void currentHypertensionFreshNotScreenedIsUnrestrictedInEnglish() throws Exception {
        checkFreshNotScreened("en");
    }

    @Test
    public void currentHypertensionFreshNotScreenedIsUnrestrictedInKiswahili() throws Exception {
        checkFreshNotScreened("sw");
    }

    private void checkFreshNotScreened(String language) throws Exception {
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        Visit initial = draft("fresh-not-screened", "returning_client");
        Visit saved;
        try (Screening screening = launch(initial, "returning_client", language)) {
            answerRenalPrerequisites(screening.form());
            finishHypertensionScreening(screening.form());
            assertHypertensionNotice(screening.form(), null);
            saved = screening.save();
            assertEquals("not_screened", answer(saved, "hypertension_screening"));
            assertNull(answer(saved, "hypertension_treatment"));
            assertTrue(hypertensionRestrictionReadback(saved).isEmpty());
        }
        try (Screening reopened = launch(saved, "returning_client", language)) {
            assertHypertensionNotice(reopened.form(), null);
            assertHypertensionInitiationOptions(reopened, language, false);
        }
    }

    @Test
    public void currentHypertensionReferralAdvisesAndAllowsOralSaveAndSubmit() throws Exception {
        checkHypertensionRestrictionHandoff();
    }

    @Test
    public void currentHypertensionClearsSavedReferralAndRestoresOralOptionsInEnglish() throws Exception {
        checkHypertensionChange("en", "referred", false);
    }

    @Test
    public void currentHypertensionClearsSavedDiscontinuationAndRestoresOralOptionsInKiswahili() throws Exception {
        checkHypertensionChange("sw", "discontinued", false);
    }

    @Test
    public void currentHypertensionClearsOnlyHypertensionWhenMeasuredLowClearanceStillApplies() throws Exception {
        checkHypertensionChange("sw", "referred", true);
    }

    @Test
    public void currentHypertensionReadbackIgnoresInconsistentSavedNotScreenedTreatment() throws Exception {
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        Visit stale = hypertensionDraft("not_screened", "referred");
        assertEquals("referred", answer(stale, "hypertension_treatment"));
        assertTrue(hypertensionRestrictionReadback(stale).isEmpty());
        try (Screening screening = launch(stale, "returning_client", "sw")) {
            assertHypertensionNotice(screening.form(), null);
            assertHypertensionInitiationOptions(screening, "sw", false);
        }
    }

    @Test
    public void currentHypertensionSaveClearsStaleCanonicalTreatmentWhenChoicesAreHeld() throws Exception {
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        Visit stale = draft("held-hypertension", "returning_client", obs("blood_pressure", "treated"),
                obs("hypertension_treatment", "referred"));
        try (Screening screening = launch(stale, "returning_client", "en")) {
            var form = screening.form();
            assertEquals("legacy", form.getmJSONObject().getJSONObject("global").getString("prep_hypertension_evidence"));
            assertNull(field(form.getmJSONObject(), "hypertension_treatment"));
            answerRenalPrerequisites(form);
            finishHypertensionScreening(form);
            Visit saved = screening.save();
            assertEquals("treated", answer(saved, "blood_pressure"));
            assertEquals("not_screened", answer(saved, "hypertension_screening"));
            assertNull(answer(saved, "hypertension_treatment"));
            assertFalse(details.getPrEPVisitDetails(saved.getVisitId()).stream()
                    .anyMatch(detail -> "hypertension_treatment".equals(detail.getVisitKey())));
        }
    }

    private Visit hypertensionDraft(String status, String treatment) throws Exception {
        return draft("current-hypertension", "returning_client",
                obs("prep_status", "discontinued_quit"), obs("condoms_given", "no"),
                obs("prep_hiv_testing", "tested_received_results"), obs("prep_hiv_result", "negative"),
                obs("client_weight", "60"), obs("acute_hiv", "no"), obs("diabetes_screening", "not_screened"),
                obs("kidney_disease", "no_disease"),
                obs("hypertension_screening", status), obs("hypertension_treatment", treatment),
                obs("hypertension_systolic", "140"), obs("hypertension_diastolic", "90"));
    }

    private void checkHypertensionChange(String language, String previousTreatment, boolean renal) throws Exception {
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        Visit initial = hypertensionDraft("already_has_hypertension", previousTreatment);
        var hypertension = PrEPScreeningInjectableRestriction.Reason.HYPERTENSION_TREATMENT;
        var kidney = PrEPScreeningInjectableRestriction.Reason.LOW_CLEARANCE;
        var withHypertension = renal ? java.util.Set.of(hypertension, kidney) : java.util.Set.of(hypertension);
        var withoutHypertension = renal ? java.util.Set.of(kidney) : java.util.Set.<PrEPScreeningInjectableRestriction.Reason>of();
        if (renal) {
            // Use the normal writer to produce the exact renal event/date and linked details.
            try (Screening screening = launch(initial, "returning_client", language)) {
                finishHypertensionScreening(screening.form());
                captureFreshSerum(screening.form(), "tested_crcl", PrEPScreeningHivHistory.clinicDay(), "2.5");
                initial = screening.save();
            }
        }
        assertEquals(withHypertension, hypertensionRestrictionReadback(initial));
        Visit cleared;
        try (Screening screening = launch(initial, "returning_client", language)) {
            var form = screening.form();
            if (!renal) {
                finishHypertensionScreening(form);
            }
            assertHypertensionNotice(form, withHypertension);
            select(form, "hypertension_screening", "not_screened");
            assertHypertensionNotice(form, withoutHypertension);
            cleared = screening.save();
        }
        assertNotEquals(initial.getFormSubmissionId(), cleared.getFormSubmissionId());
        assertEquals("not_screened", answer(cleared, "hypertension_screening"));
        assertNull(answer(cleared, "hypertension_treatment"));
        assertEquals(withoutHypertension, hypertensionRestrictionReadback(cleared));
        try (Screening reopened = launch(cleared, "returning_client", language)) {
            assertHypertensionNotice(reopened.form(), withoutHypertension);
            assertHypertensionInitiationOptions(reopened, language, renal);
        }
        Visit referred;
        try (Screening screening = launch(cleared, "returning_client", language)) {
            var form = screening.form();
            select(form, "hypertension_screening", "screened");
            widget(form, EditText.class, "hypertension_systolic_screened", null).setText("141");
            widget(form, EditText.class, "hypertension_diastolic_screened", null).setText("90");
            PrEPScreeningPresentationTest.settle(form);
            select(form, "hypertension_treatment_new", "referred");
            assertHypertensionNotice(form, withHypertension);
            referred = screening.save();
        }
        assertEquals("referred", answer(referred, "hypertension_treatment"));
        assertEquals(withHypertension, hypertensionRestrictionReadback(referred));
        Visit saved;
        try (Screening reopened = launch(referred, "returning_client", language)) {
            var form = reopened.form();
            assertHypertensionNotice(form, withHypertension);
            widget(form, EditText.class, "hypertension_systolic_screened", null).setText("140");
            assertHypertensionNotice(form, withoutHypertension);
            select(form, "hypertension_screening", "not_screened");
            assertHypertensionNotice(form, withoutHypertension);
            saved = reopened.save();
        }
        assertEquals("not_screened", answer(saved, "hypertension_screening"));
        assertNull(answer(saved, "hypertension_treatment"));
        assertFalse(details.getPrEPVisitDetails(saved.getVisitId()).stream()
                .anyMatch(detail -> "hypertension_treatment".equals(detail.getVisitKey())));
        assertEquals(withoutHypertension, hypertensionRestrictionReadback(saved));
        try (Screening reopened = launch(saved, "returning_client", language)) {
            assertHypertensionNotice(reopened.form(), withoutHypertension);
            assertHypertensionInitiationOptions(reopened, language, renal);
        }
        if (!renal) {
            // Exercise the Submit guard against the formerly stale restriction.
            Event event = GSON.fromJson(saved.getJson(), Event.class);
            event.addObs(obs("prep_preferred_type", "oral_prep"));
            saved = replaceScreeningSnapshots(saved, new JSONObject(GSON.toJson(event)));
            try (Screening reopened = launch(saved, "returning_client", language)) {
                var visitType = mock(BaseKvpVisitAction.class);
                when(visitType.getActionStatus()).thenReturn(BaseKvpVisitAction.Status.COMPLETED);
                reopened.host.addVisitType(visitType);
                reopened.host.submitVisit();
                idle();
                assertTrue(reopened.host.error, reopened.host.closedAfterSubmit);
                assertFalse(visits.isPrEPVisitDraft(saved.getVisitId()));
            }
            Visit submitted = visits.getLatestPrEPVisitOutsideDrafts(CLIENT);
            assertEquals("oral_prep", answer(submitted, "prep_preferred_type"));
            assertNull(answer(submitted, "hypertension_treatment"));
        }
    }

    private static void finishHypertensionScreening(KvpJsonWizardFormActivity form) throws Exception {
        if (widget(form, RadioButton.class, "prep_known_kidney_disease", "no").isShown()) {
            var noDisease = widget(form, RadioButton.class, "prep_known_kidney_disease", "no");
            var disease = widget(form, RadioButton.class, "prep_known_kidney_disease", "yes");
            if (!noDisease.isChecked() && !disease.isChecked()) {
                select(form, "prep_known_kidney_disease",
                        widget(form, RadioButton.class, "kidney_disease", "not_treated").isChecked() ? "yes" : "no");
            }
            select(form, "nephrotoxic_drugs", "no");
            if (widget(form, RadioButton.class, "tested_crcl", "no").isShown()) {
                select(form, "tested_crcl", "no");
            }
        } else if (widget(form, RadioButton.class, "kidney_disease", "no_disease").isShown()
                && !widget(form, RadioButton.class, "kidney_disease", "not_treated").isChecked()) {
            select(form, "kidney_disease", "no_disease");
            select(form, "nephrotoxic_drugs", "no");
            if (widget(form, RadioButton.class, "tested_crcl", "no").isShown()) {
                select(form, "tested_crcl", "no");
            }
        }
        if (widget(form, RadioButton.class, "kidney_disease_treatment_known", "not_started").isShown()) {
            select(form, "kidney_disease_treatment_known", "not_started");
        }
        finishEligibleAnswers(form);
        PrEPScreeningPresentationTest.settle(form);
    }

    private java.util.Set<PrEPScreeningInjectableRestriction.Reason> hypertensionRestrictionReadback(Visit visit) {
        return PrEPScreeningInjectableRestriction.verifiedReasons(visits, visit,
                VisitUtils.getVisitGroups(details.getPrEPVisitDetails(visit.getVisitId())), CLIENT,
                visit.getVisitId(), visit.getFormSubmissionId(), PrEPScreeningHivHistory.clinicDay());
    }

    private static void assertHypertensionNotice(KvpJsonWizardFormActivity form,
            java.util.Set<PrEPScreeningInjectableRestriction.Reason> reasons) throws Exception {
        PrEPScreeningPresentationTest.settle(form);
        var lowClearance = PrEPScreeningInjectableRestriction.Reason.LOW_CLEARANCE;
        if (reasons != null && reasons.contains(lowClearance)) {
            assertIssue352Warning(form, "prep_crcl_estimated", "prep_crcl_low_clearance", ISSUE_352_SCREENING_SW);
        }
        if (reasons != null && !reasons.contains(lowClearance) && reasons.contains(PrEPScreeningInjectableRestriction.Reason.HYPERTENSION_TREATMENT)) {
            assertRenalReason(form, PrEPScreeningInjectableRestriction.Reason.HYPERTENSION_TREATMENT);
        } else {
            assertFalse(widget(form, View.class, PrEPInitiationRestrictionNotice.SCREENING_NOTICE, null).isShown());
        }
    }

    private void assertHypertensionInitiationOptions(Screening screening, String language, boolean blocked)
            throws Exception {
        var host = screening.host;
        var interactor = (PrEPVisitInteractor) read(PrEPVisitActivity.class, host, "visitInteractor");
        var context = RuntimeEnvironment.getApplication();
        var evaluate = PrEPVisitInteractor.class.getDeclaredMethod("evaluatePrEPInitiation", Map.class, String.class);
        evaluate.setAccessible(true);
        evaluate.invoke(interactor, VisitUtils.getVisitGroups(details.getPrEPVisitDetails(screening.visitId)),
                "returning_client");
        var actions = (Map<?, ?>) read(BaseKvpVisitInteractor.class, interactor, "actionList");
        var action = (BaseKvpVisitAction) actions.get(context.getString(R.string.prep_initiation));
        assertNotNull(action);
        host.open(interactor, action);
        var request = Shadow.<ShadowActivity>extract(host).getNextStartedActivityForResult();
        assertNotNull(host.error, request);
        assertEquals(Constants.REQUEST_CODE_GET_JSON, request.requestCode);
        var form = new JSONObject(request.intent.getStringExtra(Constants.JSON_FORM_EXTRA.JSON));
        var fields = form.getJSONObject("step2").getJSONArray("fields");
        assertEquals(!blocked, getFieldJSONObject(getFieldJSONObject(fields, "prep_preferred_type")
                .getJSONArray("options"), "oral_prep") != null);
        assertEquals(!blocked, getFieldJSONObject(getFieldJSONObject(fields, "prep_drug_offered")
                .getJSONArray("options"), "tdf_ftc") != null);
        String previousStatus = form.getJSONObject("global").getString("prep_status");
        var controller = Robolectric.buildActivity(KvpJsonWizardFormActivity.class, request.intent);
        controller.get().setTheme(R.style.HFTheme_NoActionBar);
        try (var mounted = controller.setup()) {
            var activity = mounted.get();
            PrEPScreeningPresentationTest.settle(activity);
            if ("discontinued_quit".equals(previousStatus)) {
                selectRestart(activity);
            } else {
                select(activity, "prep_status_not_discontinued", "continuing");
            }
            PrEPScreeningPresentationTest.settle(activity);
            String priorDate = "original_prep_initiation_date_for_continuing_clients";
            if (widget(activity, EditText.class, priorDate, null).isShown()) {
                PrEPPreferredTypeFormTest.chooseDate(activity, priorDate,
                        java.time.LocalDate.parse(PrEPScreeningHivHistory.clinicDay().minusMonths(1).toString()));
            }
            PrEPPreferredTypeFormTest.next(activity);
            PrEPScreeningPresentationTest.settle(activity);
            assertTrue(widget(activity, RadioButton.class, "prep_preferred_type", "len_injection").isShown());
            if (!blocked) {
                var oral = widget(activity, RadioButton.class, "prep_preferred_type", "oral_prep");
                assertTrue(oral.isShown() && oral.isEnabled());
                assertEquals("sw".equals(language) ? "PrEP ya Vidonge" : "Oral PrEP (tablets)",
                        oral.getText().toString());
                select(activity, "prep_preferred_type", "oral_prep");
                assertTrue(oral.isChecked());
                assertTrue(widget(activity, RadioButton.class, "prep_drug_offered", "tdf_ftc").isShown());
            }
        }
    }

    @Test
    public void screeningReopensWithTheSavedEligibilityDecisionInEnglish() throws Exception {
        checkScreeningEligibilityReopen("en", "Not eligible: symptoms of acute HIV infection");
    }

    @Test
    public void screeningReopensWithTheSavedEligibilityDecisionInKiswahili() throws Exception {
        checkScreeningEligibilityReopen("sw", "Hastahili: dalili za maambukizi mapya ya VVU");
    }

    @Test
    public void issue368SavesAndPostsVisitTypePregnancyInEnglish() throws Exception {
        verifyIssue368Pregnancy("en", "pregnant");
    }

    @Test
    public void issue368SavesAndPostsVisitTypePregnancyInKiswahili() throws Exception {
        verifyIssue368Pregnancy("sw", "breastfeeding");
    }

    private void verifyIssue368Pregnancy(String language, String pregnancy) throws Exception {
        String visitType = "returning_client";
        String authoritative = "pregnancy_breastfeeding_status";
        String historical = "pregnancy_breast_feeding_status";
        String binding = "prep_visit_type_pregnancy";
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        db.execSQL("UPDATE ec_family_member SET gender = 'Female' WHERE base_entity_id = ?", new Object[]{CLIENT});
        Visit draft = draft("issue368-old-draft", visitType, obs(historical, "none"),
                obs("client_weight", "60"), obs("diabetes", "not_diabetic"), obs("acute_hiv", "no"),
                obs("prep_hiv_testing", "tested_received_results"), obs("prep_hiv_result", "negative"),
                obs("condoms_given", "no"));

        long beforeOpen = totalChanges();
        try (Screening visit = launch(draft, visitType, language)) {
            openInitiation(visit, visitType);
            try (var card = mountScreening(visit.host)) {
                assertEquals("", card.get().getmJSONObject().getJSONObject("global").getString(binding));
            }
        }
        assertEquals(beforeOpen, totalChanges());
        assertEquals(draft.getJson(), visits.getPrEPVisit(
                CLIENT, draft.getVisitId(), draft.getFormSubmissionId()).getJson());
        assertNull(answer(draft, authoritative));

        var visitTypeForm = new JSONObject().put("encounter_type", "PrEP Visit Type")
                .put("metadata", new JSONObject())
                .put("step1", new JSONObject().put("fields", new JSONArray()
                        .put(visitTypeObservation("visit_type", visitType))
                        .put(visitTypeObservation("place", "facility"))
                        .put(visitTypeObservation(authoritative, pregnancy))));
        var outcome = new AtomicReference<PrEPVisitInteractor.SaveOutcome>();
        var revision = new AtomicReference<String>();
        draftInteractor(draft).saveCard(Constants.PrEP_FOLLOWUP_FORMS.VISIT_TYPE,
                visitTypeForm.toString(), visitTypeForm.toString(), (result, visitId, submission) -> {
                    outcome.set(result);
                    revision.set(submission);
                });
        assertEquals("Visit Type Save", PrEPVisitInteractor.SaveOutcome.SAVED, outcome.get());
        Visit edited = visits.getPrEPVisit(CLIENT, draft.getVisitId(), revision.get());
        assertEquals(pregnancy, answer(edited, authoritative));
        assertEquals("none", answer(edited, historical));

        LocalDate clinicDay = PrEPScreeningHivHistory.clinicDay();
        java.time.LocalDate today = java.time.LocalDate.parse(clinicDay.toString());
        Visit saved;
        try (Screening visit = launch(edited, visitType, language)) {
            openInitiation(visit, visitType);
            try (var card = mountScreening(visit.host)) {
                var form = card.get();
                assertEquals(pregnancy, form.getmJSONObject().getJSONObject("global").getString(binding));
                PrEPOralDispensingFormTest.startOral(form, "continuing", today);
                PrEPOralDispensingFormTest.change(form, "prep_days_supplied", "30");
                PrEPOralDispensingFormTest.chooseAppointment(form, today.plusDays(29));
                PrEPPreferredTypeFormTest.save(form);
                visit.host.deliver(Shadow.<ShadowActivity>extract(form).getResultIntent());
                idle();
                assertNull(visit.host.error, visit.host.error);
                saved = visits.getPrEPVisit(CLIENT, draft.getVisitId(), visit.submission());
            }
        }
        assertNotEquals(edited.getFormSubmissionId(), saved.getFormSubmissionId());
        assertEquals("none", answer(saved, historical));
        assertEquals(pregnancy, answer(saved, authoritative));
        assertEquals("tdf_ftc", answer(saved, "prep_drug_offered"));
        try (Screening reopened = launch(saved, visitType, language)) {
            openInitiation(reopened, visitType);
            try (var card = mountScreening(reopened.host)) {
                assertEquals(pregnancy, card.get().getmJSONObject().getJSONObject("global").getString(binding));
            }
        }
        saved = saveOtherServicesWithoutReplacingInitiationAppointment(saved);
        assertEquals("Submit", PrEPVisitInteractor.SaveOutcome.SAVED, submitDraft(saved));
        Visit posted = visits.getLatestPrEPVisitOutsideDrafts(CLIENT);
        assertEquals(draft.getVisitId(), posted.getVisitId());
        processGlucoseFixture(posted);
        try (Cursor cursor = db.rawQuery("SELECT json FROM event WHERE formSubmissionId = ?",
                new String[]{posted.getFormSubmissionId()})) {
            assertTrue(cursor.moveToFirst());
            Event queued = GSON.fromJson(cursor.getString(0), Event.class);
            assertEquals(pregnancy, org.smartregister.chw.hf.utils.MarpEnrollmentDate.observation(queued, authoritative));
            assertEquals("none", org.smartregister.chw.hf.utils.MarpEnrollmentDate.observation(queued, historical));
        }
    }

    @Test
    public void issue363CarriesAndPostsTheDocumentedHivDateInEnglish() throws Exception {
        assertIssue363HivDate("en", false);
    }

    @Test
    public void issue363RetainsTheProvidersHivDateInKiswahili() throws Exception {
        assertIssue363HivDate("sw", true);
    }

    private void assertIssue363HivDate(String language, boolean override) throws Exception {
        String label = override ? "Tarehe halisi ya kupima VVU" : "Actual HIV test date";
        String error = override ? "Tarehe ya kupima VVU haiwezi kuwa ya baadaye"
                : "The HIV test date cannot be in the future";
        clock(Instant.now().toString());
        LocalDate clinicDay = PrEPScreeningHivHistory.clinicDay();
        String today = clinicDay.toString("dd-MM-yyyy");
        String yesterday = clinicDay.minusDays(1).toString("dd-MM-yyyy");
        String tomorrow = clinicDay.plusDays(1).toString("dd-MM-yyyy");
        Date now = new Date(DateTimeUtils.currentTimeMillis());
        Date older = Date.from(now.toInstant().minusSeconds(86400L));
        String biomedical = Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
        saveIssue363MarpCard("old-synced-today", biomedical, older, now, CLIENT, yesterday,
                obs("tested_hiv", "yes"), obs("hiv_status", "negative"), obs("hiv_test_date", yesterday));
        saveIssue363MarpCard("other-client", biomedical, now, now, "unrelated", today,
                obs("tested_hiv", "yes"), obs("hiv_status", "positive"), obs("hiv_test_date", today));
        Visit draft = draft("prep-issue-363", "new_client", false);
        try (Screening noMatch = launch(draft, "new_client", language)) {
            KvpJsonWizardFormActivity form = noMatch.form();
            assertFalse(widget(form, RadioButton.class, "prep_hiv_result_source", "marp").isShown());
            select(form, "prep_hiv_testing", "tested_received_results");
            select(form, "prep_hiv_result", "negative");
            EditText date = widget(form, EditText.class, "prep_hiv_actual_test_date", null);
            assertTrue(date.isShown());
            assertEquals("", date.getText().toString());
            PrEPPreferredTypeFormTest.chooseDate(form, "prep_hiv_actual_test_date",
                    java.time.LocalDate.parse(clinicDay.plusDays(1).toString()));
            assertEquals("", date.getText().toString());
            assertEquals("", date.getTag(com.vijay.jsonwizard.R.id.locale_independent_value));
            assertEquals(error, date.getError());
            PrEPPreferredTypeFormTest.assertRejected(form, "prep_hiv_actual_test_date", error);
        }

        saveIssue363MarpCard("undated-copy", biomedical, now, Date.from(now.toInstant().minusSeconds(2)), CLIENT, today,
                obs("tested_hiv", "yes"), obs("hiv_status", "negative"));
        try (Screening incomplete = launch(draft, "new_client", language)) {
            EditText date = widget(incomplete.form(), EditText.class, "prep_hiv_actual_test_date", null);
            assertTrue(date.isShown());
            assertEquals("", date.getText().toString());
            assertTrue(widget(incomplete.form(), RadioButton.class, "prep_hiv_result_source", "marp").isChecked());
        }

        saveIssue363MarpCard("corrected", biomedical, now, now, CLIENT, today,
                obs("tested_hiv", "yes"), obs("hiv_status", "positive"), obs("hiv_test_date", today));
        for (String type : List.of(Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT,
                Constants.EVENT_TYPE.KVP_STRUCTURAL_SERVICE_VISIT, Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT)) {
            saveIssue363MarpCard(type, type, now, now, CLIENT, today, obs("synthetic_card_answer", "yes"));
        }
        Visit saved;
        String expected = override ? yesterday : today;
        try (Screening screening = launch(draft, "new_client", language)) {
            KvpJsonWizardFormActivity form = screening.form();
            EditText date = widget(form, EditText.class, "prep_hiv_actual_test_date", null);
            assertTrue(date.isShown());
            assertEquals(label + " *", date.getHint().toString());
            assertEquals(today, date.getText().toString());
            assertTrue(widget(form, RadioButton.class, "prep_hiv_result_source", "marp").isChecked());
            assertTrue(widget(form, RadioButton.class, "prep_hiv_result", "positive").isChecked());
            // A positive suggestion ends Screening at CTC and the actual test date (#394).
            assertFalse(widget(form, RadioButton.class, "diabetes_screening", "not_screened").isShown());
            select(form, "prep_ctc_enrolled", "no");

            long changes = totalChanges();
            PrEPPreferredTypeFormTest.chooseDate(form, "prep_hiv_actual_test_date",
                    java.time.LocalDate.parse(clinicDay.plusDays(1).toString()));
            assertEquals(today, date.getText().toString());
            assertEquals(today, date.getTag(com.vijay.jsonwizard.R.id.locale_independent_value));
            assertEquals(error, date.getError());
            PrEPPreferredTypeFormTest.assertRejected(form, "prep_hiv_actual_test_date", error);

            date.setText(tomorrow);
            date.setTag(com.vijay.jsonwizard.R.id.locale_independent_value, tomorrow);
            PrEPPreferredTypeFormTest.assertRejected(form, "prep_hiv_actual_test_date", error);
            assertEquals(changes, totalChanges());
            assertEquals(draft.getFormSubmissionId(), screening.submission());

            PrEPPreferredTypeFormTest.chooseDate(form, "prep_hiv_actual_test_date",
                    java.time.LocalDate.parse((override ? clinicDay.minusDays(1) : clinicDay).toString()));
            saved = screening.save();
            assertEquals(expected, answer(saved, "prep_hiv_test_date"));
            assertEquals("marp", answer(saved, "prep_hiv_result_source"));
            assertNull(answer(saved, "prep_hiv_actual_test_date"));
            assertEquals("no", answer(saved, "prep_ctc_enrolled"));
        }
        saveIssue363MarpCard("subsequent-marp-change", biomedical, now,
                Date.from(now.toInstant().plusSeconds(1)), CLIENT, today, obs("tested_hiv", "no"));
        try (Screening reopened = launch(saved, "new_client", language)) {
            assertEquals(expected, widget(reopened.form(), EditText.class, "prep_hiv_actual_test_date", null)
                    .getText().toString());
            assertTrue(widget(reopened.form(), RadioButton.class, "prep_hiv_result_source", "marp").isChecked());
        }
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, submitDraft(saved));
        Visit posted = visits.getLatestPrEPVisitOutsideDrafts(CLIENT);
        processGlucoseFixture(posted);
        Visit processed = visits.getPrEPVisit(CLIENT, posted.getVisitId(), posted.getFormSubmissionId());
        assertTrue(processed.getProcessed());
        assertEquals(expected, answer(processed, "prep_hiv_test_date"));
        assertEquals("marp", answer(processed, "prep_hiv_result_source"));
        try (Cursor cursor = db.rawQuery("SELECT json FROM event WHERE formSubmissionId = ?",
                new String[]{processed.getFormSubmissionId()})) {
            assertTrue(cursor.moveToFirst());
            Event queued = GSON.fromJson(cursor.getString(0), Event.class);
            assertEquals(List.of(expected), queued.getObs().stream()
                    .filter(obs -> "prep_hiv_test_date".equals(obs.getFormSubmissionField()))
                    .findFirst().orElseThrow().getValues());
            assertEquals(List.of("marp"), queued.getObs().stream()
                    .filter(obs -> "prep_hiv_result_source".equals(obs.getFormSubmissionField()))
                    .findFirst().orElseThrow().getValues());
        }
    }

    private void saveIssue363MarpCard(String id, String type, Date service, Date edited, String client, String day,
                                      Obs... answers) throws Exception {
        Event event = new Event();
        event.setBaseEntityId(client);
        event.setEventType(type);
        event.setFormSubmissionId(id + "-submission");
        event.setEventDate(service);
        event.setDateEdited(edited);
        event.addObs(obs("kvp_visit_date", day));
        for (Obs observation : answers) {
            event.addObs(observation);
        }
        Visit visit = NCUtil.eventToVisit(event, id);
        visit.setDate(service);
        visit.setProcessed(true);
        visits.addVisit(visit);
        visit.getVisitDetails().values().forEach(rows -> rows.forEach(details::addVisitDetails));
    }

    @Test
    public void requiredHivDeclineSavesWithoutOpeningRefillCards() throws Exception {
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        Visit selected = draft("required-hiv-decline", "returning_client",
                obs("prep_status", "continuing"), obs("next_visit_date", "31-12-2027"));
        try (Screening screening = launch(selected, "returning_client", "en")) {
            fillScreeningForHivTest(screening.form());
            for (String answer : List.of("not_tested", "refused_testing", "refused_results")) {
                select(screening.form(), "prep_hiv_testing", answer);
                assertTrue(visibleText(screening.form(), "Not eligible: HIV test is required at this visit"));
            }
            Visit saved = screening.save();
            assertEquals("refused_results", answer(saved, "prep_hiv_testing"));
            assertNull(answer(saved, "prep_status"));
            assertNull(answer(saved, "next_visit_date"));
            assertScreeningOnlyActions(screening, true);
            assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, submitDraft(saved));
            Visit submitted = visits.getLatestPrEPVisitOutsideDrafts(CLIENT);
            assertEquals(PrEPVisitsUtil.Complete, PrEPVisitsUtil.getPrEPVisitStatus(submitted, visits));
            processGlucoseFixture(submitted);
            Visit processed = visits.getPrEPVisit(CLIENT, submitted.getVisitId(), submitted.getFormSubmissionId());
            assertTrue(processed.getProcessed());
            assertEquals("yes", GSON.fromJson(processed.getJson(), Event.class).getDetails()
                    .get("kituoniPrepRequiredTestDeclined"));
        }
    }

    @Test
    public void requiredHivButtonSubmitsNotTestedInEnglish() throws Exception {
        requiredHivButtonSubmits("en", "not_tested");
    }

    @Test
    public void requiredHivButtonSubmitsRefusedTestingInEnglish() throws Exception {
        requiredHivButtonSubmits("en", "refused_testing");
    }

    @Test
    public void requiredHivButtonSubmitsRefusedResultsInEnglish() throws Exception {
        requiredHivButtonSubmits("en", "refused_results");
    }

    @Test
    public void requiredHivButtonSubmitsNotTestedInKiswahili() throws Exception {
        requiredHivButtonSubmits("sw", "not_tested");
    }

    @Test
    public void requiredHivButtonSubmitsRefusedTestingInKiswahili() throws Exception {
        requiredHivButtonSubmits("sw", "refused_testing");
    }

    @Test
    public void requiredHivButtonSubmitsRefusedResultsInKiswahili() throws Exception {
        requiredHivButtonSubmits("sw", "refused_results");
    }

    private void requiredHivButtonSubmits(String language, String choice) throws Exception {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        seedPriorOralSupply(today.minusDays(100), today.minusDays(5));
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        Visit saved;
        assertEquals(today.minusDays(100), PrEPSavedFollowUp.read(db, CLIENT, today).latestTestDay);
        try (Screening screening = launch(draft("required-decline-ui", "returning_client"), "returning_client", language)) {
            assertEquals("required prior supply fixture", "required", screening.form().getmJSONObject()
                    .getJSONObject("global").optString("prep_hiv_follow_up_timing"));
            fillScreeningForHivTest(screening.form());
            select(screening.form(), "prep_hiv_testing", choice);
            assertTrue(visibleText(screening.form(), "sw".equals(language)
                    ? "Hastahili: kipimo cha VVU kinahitajika katika hudhurio hili"
                    : "Not eligible: HIV test is required at this visit"));
            saved = screening.save();
            assertScreeningOnlyActions(screening, true);
        }
        assertEquals(0, activeFollowUpCount(today, true));
        assertEquals(1, activeFollowUpCount(today, false));
        try (Screening reopened = launch(saved, "returning_client", language)) {
            assertTrue(widget(reopened.form(), RadioButton.class, "prep_hiv_testing", choice).isChecked());
            clickOrdinarySubmit(reopened);
        }
        Visit submitted = visits.getLatestPrEPVisitOutsideDrafts(CLIENT);
        assertEquals(saved.getVisitId(), submitted.getVisitId());
        assertFalse(visits.isPrEPVisitDraft(saved.getVisitId()));
        assertEquals(PrEPVisitsUtil.Complete, PrEPVisitsUtil.getPrEPVisitStatus(submitted, visits));
        bindLocalProcessProjection();
        PrEPVisitsUtil.ProcessingReceipt prior = org.robolectric.util.ReflectionHelpers.getStaticField(
                PrEPVisitsUtil.class, "processingReceipt");
        Visit processed;
        try {
            PrEPVisitsUtil.setProcessingReceipt(new PrEPProcessingReceipt());
            PrEPProcessingReceipt.processSelectedVisit(submitted);
            processed = visits.getPrEPVisit(CLIENT, submitted.getVisitId(), submitted.getFormSubmissionId());
            assertTrue(processed.getProcessed());
            assertThrows(IllegalStateException.class, () -> PrEPProcessingReceipt.processSelectedVisit(processed));
        } finally {
            PrEPVisitsUtil.setProcessingReceipt(prior);
        }
        assertEquals(1, count("event"));
        assertEquals(1, count("ec_prep_followup"));
        assertEquals(choice, answer(processed, "prep_hiv_testing"));
        assertNull(answer(processed, "prep_hiv_result"));
        assertNull(answer(processed, "next_visit_date"));
        assertNull(answer(processed, "prep_pills_number"));
        assertNull(answer(processed, "prep_status"));
        assertEquals("yes", GSON.fromJson(processed.getJson(), Event.class).getDetails()
                .get(PrEPSavedFollowUp.REQUIRED_TEST_DECLINED));
        assertEquals("continuing", PrEPSavedFollowUp.read(db, CLIENT, today).status);
        assertEquals(1, activeFollowUpCount(today, true));
        assertEquals(0, activeFollowUpCount(today, false));
        if ("not_tested".equals(choice)) {
            var nextVisit = today.plusDays(1).toDateTimeAtStartOfDay(DateTimeZone.forID("Africa/Dar_es_Salaam"))
                    .plusHours(10);
            clock(Instant.ofEpochMilli(nextVisit.getMillis()).toString());
            assertEquals(PrEPProfileVisitState.Action.PROVIDE,
                    PrEPProfileVisitState.read(visits, CLIENT, nextVisit.toDate(), TimeZone.getDefault(), true).action);
            try (Screening next = launch(draft("later-hiv-test", "returning_client"), "returning_client", language)) {
                fillScreeningForHivTest(next.form());
                answerNegativeHivTest(next.form());
                Visit result = next.save();
                assertEquals("negative", answer(result, "prep_hiv_result"));
                assertEquals(today.plusDays(1).toString("dd-MM-yyyy"), answer(result, "prep_hiv_test_date"));
                assertNull(GSON.fromJson(result.getJson(), Event.class).getDetails()
                        .get(PrEPSavedFollowUp.REQUIRED_TEST_DECLINED));
                assertEquals("yes", answer(result, "should_initiate"));
            }
        }
    }

    @Test
    public void datedNegativeCorrectionThenOrdinaryStopInEnglish() throws Exception {
        correctRequiredDeclineAndStop("en");
    }

    @Test
    public void datedNegativeCorrectionThenOrdinaryStopInKiswahili() throws Exception {
        correctRequiredDeclineAndStop("sw");
    }

    @Test
    public void issue395OptionalNegativeSavesNewTestDateAndReopensThisVisitOnly() throws Exception {
        var today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        seedPriorOralSupply(today.minusDays(1), today.plusDays(29));
        clock(Instant.now().toString());
        try (Screening screening = launch(draft("optional-negative", "returning_client"), "returning_client", "en")) {
            fillScreeningForHivTest(screening.form());
            Visit saved = screening.save();
            assertEquals("yes", answer(saved, "prep_hiv_test_done_today"));
            assertEquals("negative", answer(saved, "prep_hiv_result"));
            assertEquals(today.toString("dd-MM-yyyy"), answer(saved, "prep_hiv_test_date"));
            try (Screening reopened = launch(saved, "returning_client", "en")) {
                assertTrue(widget(reopened.form(), RadioButton.class, "prep_hiv_test_done_today", "yes").isChecked());
                assertTrue(widget(reopened.form(), RadioButton.class, "prep_hiv_result", "negative").isChecked());
            }
        }
    }

    @Test
    public void issue395OptionalPositiveEndsAfterCtc() throws Exception {
        var today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        seedPriorOralSupply(today.minusDays(1), today.plusDays(29));
        clock(Instant.now().toString());
        try (Screening screening = launch(draft("optional-positive", "returning_client"), "returning_client", "en")) {
            var form = screening.form();
            select(form, "prep_hiv_test_done_today", "yes");
            select(form, "prep_hiv_testing", "tested_received_results");
            select(form, "prep_hiv_result", "positive");
            PrEPPreferredTypeFormTest.chooseDate(form, "prep_hiv_actual_test_date", java.time.LocalDate.parse(today.toString()));
            select(form, "prep_ctc_enrolled", "no");
            assertFalse(widget(form, RadioButton.class, "diabetes_screening", "not_screened").isShown());
            Visit saved = screening.save();
            assertEquals("positive", answer(saved, "prep_hiv_result"));
            assertEquals("no", answer(saved, "prep_ctc_enrolled"));
            assertScreeningOnlyActions(screening, false);
        }
    }

    @Test
    public void issue395DayNinetyRequiresAllFourTestingChoices() throws Exception {
        var today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        seedPriorOralSupply(today.minusDays(90), today.minusDays(60));
        clock(Instant.now().toString());
        try (Screening screening = launch(draft("required-ninety", "returning_client"), "returning_client", "en")) {
            var form = screening.form();
            assertTrue(visibleText(form, "HIV testing is required today."));
            assertFalse(widget(form, RadioButton.class, "prep_hiv_test_done_today", "yes").isShown());
            assertEquals(4, field(form.getmJSONObject(), "prep_hiv_testing").getJSONArray("options").length());
        }
    }

    @Test
    public void issue395OptionalTestStartsBlankAndCanRecordRefusedResults() throws Exception {
        var today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        seedPriorOralSupply(today.minusDays(20), today.plusDays(10));
        clock(Instant.now().toString());
        try (Screening screening = launch(draft("optional-refused", "returning_client"), "returning_client", "sw")) {
            var form = screening.form();
            assertTrue(visibleText(form, "Je, kipimo cha VVU kimefanyika leo?"));
            assertFalse(visibleText(form, "Kitahitajika kuanzia"));
            assertFalse(widget(form, RadioButton.class, "prep_hiv_test_done_today", "yes").isChecked());
            assertFalse(widget(form, RadioButton.class, "prep_hiv_test_done_today", "no").isChecked());
            assertFalse(widget(form, RadioButton.class, "prep_hiv_testing", "tested_received_results").isShown());
            assertFalse(widget(form, RadioButton.class, "prep_hiv_result", "negative").isChecked());
            select(form, "prep_hiv_test_done_today", "yes");
            var choices = field(form.getmJSONObject(), "prep_hiv_testing").getJSONArray("options");
            assertEquals(2, choices.length());
            assertNotNull(getFieldJSONObject(choices, "tested_received_results"));
            assertNotNull(getFieldJSONObject(choices, "refused_results"));
            fillScreeningForHivTest(form);
            select(form, "prep_hiv_testing", "refused_results");
            Visit saved = screening.save();
            assertEquals("yes", answer(saved, "should_initiate"));
            assertEquals("refused_results", answer(saved, "prep_hiv_testing"));
            assertNull(answer(saved, "prep_hiv_result"));
            assertNull(answer(saved, "prep_hiv_test_date"));
            assertNull(answer(saved, "prep_ctc_enrolled"));
        }
    }

    @Test
    public void historyEditOptionalNoReopensAndSavesWithoutRetesting() throws Exception {
        editOptionalFollowUp(false);
    }

    @Test
    public void historyEditOptionalNoCorrectedToPositiveSubmitsWithoutWeight() throws Exception {
        editOptionalFollowUp(true);
    }

    private void editOptionalFollowUp(boolean positive) throws Exception {
        var today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        seedPriorOralSupply(today.minusDays(20), today.plusDays(10));
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        Visit saved;
        try (Screening screening = launch(draft("optional-history", "returning_client"), "returning_client", "en")) {
            select(screening.form(), "prep_hiv_test_done_today", "yes");
            fillScreeningForHivTest(screening.form());
            select(screening.form(), "prep_hiv_test_done_today", "no");
            saved = screening.save();
        }
        assertEquals("no", answer(saved, "prep_hiv_test_done_today"));
        markProcessed(saved);
        db.execSQL("INSERT INTO event VALUES (?, ?, ?, 'Synced', ?, ?)",
                new Object[]{saved.getFormSubmissionId(), CLIENT, PrEP_FOLLOWUP_VISIT, saved.getJson(),
                        saved.getDate().toInstant().toString()});
        Visit selected = visits.getPrEPVisit(CLIENT, saved.getVisitId(), saved.getFormSubmissionId());
        try (Screening history = launch(selected, "returning_client", "en", true)) {
            var form = history.form();
            var no = widget(form, RadioButton.class, "prep_hiv_test_done_today", "no");
            assertTrue("Gate visible", no.isShown());
            assertTrue("No restored", no.isChecked());
            assertFalse(widget(form, RadioButton.class, "prep_hiv_testing", "tested_received_results").isShown());
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(visibleText(form, "This client is eligible for PrEP"));
            if (positive) {
                select(form, "prep_hiv_test_done_today", "yes");
                select(form, "prep_hiv_testing", "tested_received_results");
                select(form, "prep_hiv_result", "positive");
                PrEPPreferredTypeFormTest.chooseDate(form, "prep_hiv_actual_test_date",
                        java.time.LocalDate.parse(today.toString()));
                select(form, "prep_ctc_enrolled", "no");
                assertFalse(widget(form, EditText.class, "client_weight", null).isShown());
                assertFalse(visibleText(form, "This client is eligible for PrEP"));
            }
            Visit corrected = submitScreeningEdit(history, selected);
            assertEquals(answer(saved, "client_weight"), answer(corrected, "client_weight"));
            assertEquals(positive ? "no" : "yes", answer(corrected, "should_initiate"));
            assertEquals(positive ? "yes" : "no", answer(corrected, "prep_hiv_test_done_today"));
            assertEquals(positive ? "positive" : null, answer(corrected, "prep_hiv_result"));
            assertEquals(positive ? "no" : null, answer(corrected, "prep_ctc_enrolled"));
            assertEquals(positive ? today.toString("dd-MM-yyyy") : null, answer(corrected, "prep_hiv_test_date"));
            if (positive) {
                assertEquals("discontinued_quit", answer(corrected, "prep_status"));
                assertEquals("hiv_positive", answer(corrected, "reasons_stopping_prep"));
                assertNull(answer(corrected, "next_visit_date"));
                assertTrue(PrEPDirectHivStop.matchesSaved(corrected,
                        VisitUtils.getVisitGroups(details.getPrEPVisitDetails(corrected.getVisitId())), today));
                List<Object> projected = new ArrayList<>();
                bindLocalProcessProjection(projected, true);
                PrEPVisitsUtil.ProcessingReceipt prior = org.robolectric.util.ReflectionHelpers.getStaticField(
                        PrEPVisitsUtil.class, "processingReceipt");
                try {
                    PrEPVisitsUtil.setProcessingReceipt(new PrEPProcessingReceipt());
                    PrEPProcessingReceipt.processSelectedVisit(corrected);
                } finally {
                    PrEPVisitsUtil.setProcessingReceipt(prior);
                }
                String primary = corrected.getFormSubmissionId();
                String closure = UUID.nameUUIDFromBytes(("prep:closure:" + primary)
                        .getBytes(StandardCharsets.UTF_8)).toString();
                assertEquals(List.of(primary, closure), projected);
                assertTrue(visits.getPrEPVisit(CLIENT, corrected.getVisitId(), primary).getProcessed());
                assertEquals("discontinued_quit", PrEPSavedFollowUp.read(db, CLIENT, today).status);
            }
        }
    }

    private Visit submitScreeningEdit(Screening history, Visit selected) throws Exception {
        PrEPPreferredTypeFormTest.save(history.form());
        history.host.deliver(Shadow.<ShadowActivity>extract(history.form()).getResultIntent());
        idle();
        assertNull(history.host.error);
        var interactor = (PrEPVisitInteractor) read(PrEPVisitActivity.class, history.host, "visitInteractor");
        var outcome = new AtomicReference<PrEPVisitInteractor.SaveOutcome>();
        var revision = new AtomicReference<String>();
        interactor.submitSelectedVisit((result, visitId, successor) -> {
            outcome.set(result);
            revision.set(successor);
        });
        assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, outcome.get());
        return visits.getPrEPVisit(CLIENT, selected.getVisitId(), revision.get());
    }

    @Test
    public void issue395OptionalNoClearsTestAndStillAllowsOrdinaryStop() throws Exception {
        var today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        seedPriorOralSupply(today.minusDays(20), today.plusDays(10));
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        try (Screening screening = launch(draft("optional-hiv-ui", "returning_client"), "returning_client", "en")) {
            assertTrue(visibleText(screening.form(), "Was an HIV test done today?"));
            select(screening.form(), "prep_hiv_test_done_today", "yes");
            fillScreeningForHivTest(screening.form());
            select(screening.form(), "prep_hiv_test_done_today", "no");
            assertFalse(widget(screening.form(), RadioButton.class, "prep_hiv_result", "negative").isShown());
            assertFalse(visibleText(screening.form(), "Not eligible: HIV test is required at this visit"));
            PrEPScreeningPresentationTest.settle(screening.form());
            assertTrue(visibleText(screening.form(), "This client is eligible for PrEP"));
            Visit saved = screening.save();
            assertNull(GSON.fromJson(saved.getJson(), Event.class).getDetails()
                    .get(PrEPSavedFollowUp.REQUIRED_TEST_DECLINED));
            Visit stopped = saveOrdinaryStop(screening);
            assertNull(answer(stopped, "prep_hiv_testing"));
            assertNull(answer(stopped, "prep_hiv_result"));
            assertNull(answer(stopped, "prep_hiv_test_date"));
            assertEquals("yes", answer(saved, "should_initiate"));
            assertEquals("discontinued_quit", answer(stopped, "prep_status"));
        }
    }

    private void correctRequiredDeclineAndStop(String language) throws Exception {
        var today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        seedPriorOralSupply(today.minusDays(100), today.minusDays(5));
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        Visit decline;
        try (Screening screening = launch(draft("correct-decline-ui", "returning_client"), "returning_client", language)) {
            assertTrue(visibleText(screening.form(), "Was an HIV test done today?"));
            select(screening.form(), "prep_hiv_test_done_today", "yes");
            fillScreeningForHivTest(screening.form());
            select(screening.form(), "prep_hiv_test_done_today", "no");
            assertFalse(widget(screening.form(), RadioButton.class, "prep_hiv_result", "negative").isShown());
            decline = screening.save();
            assertScreeningOnlyActions(screening, true);
        }
        Visit corrected;
        try (Screening correction = launch(decline, "returning_client", language)) {
            var interactor = (PrEPVisitInteractor) read(PrEPVisitActivity.class, correction.host, "visitInteractor");
            redrawActivityActions(correction, interactor);
            assertScreeningOnlyActions(correction, true);
            answerNegativeHivTest(correction.form());
            PrEPPreferredTypeFormTest.chooseDate(correction.form(), PrEPScreeningHivHistory.ACTUAL_TEST_DATE,
                    java.time.LocalDate.parse(today.toString()));
            corrected = correction.save();
            assertEquals("negative", answer(corrected, "prep_hiv_result"));
            assertEquals(today.toString("dd-MM-yyyy"), answer(corrected, "prep_hiv_test_date"));
            assertNull(GSON.fromJson(corrected.getJson(), Event.class).getDetails().get(PrEPSavedFollowUp.REQUIRED_TEST_DECLINED));
            Visit stopped = saveOrdinaryStop(correction);
            assertEquals("discontinued_quit", answer(stopped, "prep_status"));
            assertEquals("negative", answer(stopped, "prep_hiv_result"));
            assertEquals(today.toString("dd-MM-yyyy"), answer(stopped, "prep_hiv_test_date"));
            assertNull(GSON.fromJson(stopped.getJson(), Event.class).getDetails().get(PrEPSavedFollowUp.REQUIRED_TEST_DECLINED));
            assertNoRequiredDeclineCards(correction.host);
            try (Screening reopened = launch(stopped, "returning_client", language)) {
                var reopenedInteractor = (PrEPVisitInteractor) read(PrEPVisitActivity.class, reopened.host, "visitInteractor");
                redrawActivityActions(reopened, reopenedInteractor);
                assertNoRequiredDeclineCards(reopened.host);
                assertTrue(widget(reopened.form(), RadioButton.class, "prep_hiv_result", "negative").isChecked());
            }
        }
    }

    private void assertNoRequiredDeclineCards(ScreeningHostActivity host) {
        for (BaseKvpVisitAction action : host.getKvpVisitActions().values()) {
            assertNotEquals(host.getString(R.string.prep_hiv_required_not_needed), action.getDisabledMessage());
        }
    }

    private Visit saveOrdinaryStop(Screening screening) throws Exception {
        var interactor = (PrEPVisitInteractor) read(PrEPVisitActivity.class, screening.host, "visitInteractor");
        redrawActivityActions(screening, interactor);
        var action = screening.host.getKvpVisitActions().get(screening.host.getString(R.string.prep_initiation));
        assertNotNull(action);
        assertTrue(action.isEnabled());
        screening.host.open(interactor, action);
        var request = nextWizard(screening.host);
        var controller = Robolectric.buildActivity(KvpJsonWizardFormActivity.class, request.intent);
        controller.get().setTheme(R.style.HFTheme_NoActionBar);
        try (var mounted = controller.setup()) {
            var form = mounted.get();
            select(form, "prep_status_not_discontinued", "discontinued_quit");
            var initial = widget(form, EditText.class, "original_prep_initiation_date_for_continuing_clients", null);
            if (initial.isShown()) {
                PrEPPreferredTypeFormTest.chooseDate(form, "original_prep_initiation_date_for_continuing_clients",
                        java.time.LocalDate.parse(PrEPScreeningHivHistory.clinicDay().minusDays(110).toString()));
            }
            PrEPPreferredTypeFormTest.next(form);
            select(form, "prep_adherence", "good");
            widget(form, CheckBox.class, "prep_side_effects", "no_side_effects").performClick();
            if (widget(form, RadioButton.class, "prep_medicine_allergy", "no").isShown()) {
                select(form, "prep_medicine_allergy", "no");
            }
            widget(form, CheckBox.class, "reasons_stopping_prep", "client_decision").performClick();
            PrEPPreferredTypeFormTest.save(form);
            screening.host.deliver(Shadow.<ShadowActivity>extract(form).getResultIntent());
            idle();
            assertNull(screening.host.error);
        }
        return visits.getPrEPVisit(CLIENT, screening.visitId, screening.submission());
    }

    private void seedPriorOralSupply(LocalDate day, LocalDate appointment) throws Exception {
        var previous = day.toDateTimeAtStartOfDay(DateTimeZone.forID("Africa/Dar_es_Salaam")).plusHours(10);
        DateTimeUtils.setCurrentMillisFixed(previous.getMillis());
        Visit prior = draft("prior-hiv-supply", "returning_client", obs("prep_status", "continuing"),
                obs("prep_hiv_testing", "tested_received_results"), obs("prep_hiv_result", "negative"),
                obs("prep_hiv_test_date", day.toString("dd-MM-yyyy")),
                obs("prep_drug_offered", "tdf_ftc"), obs("prep_pills_number", "30"),
                obs("prep_days_supplied", "30"), obs("prep_dispensing_date", day.toString("dd-MM-yyyy")),
                obs("next_visit_date", appointment.toString("dd-MM-yyyy")));
        String json = new JSONObject(prior.getJson()).put("eventDate",
                previous.withZone(DateTimeZone.UTC).toString("yyyy-MM-dd'T'HH:mm:ss.SSSZZ")).toString();
        db.execSQL("UPDATE visits SET visit_json = ?, pre_processed = '', processed = 1 WHERE visit_id = ?",
                new Object[]{json, prior.getVisitId()});
        db.execSQL("UPDATE prep_visit_state SET submitted = 1 WHERE visit_id = ?", new Object[]{prior.getVisitId()});
    }

    private void clickOrdinarySubmit(Screening screening) throws Exception {
        var host = screening.host;
        var interactor = (PrEPVisitInteractor) read(PrEPVisitActivity.class, host, "visitInteractor");
        redrawActivityActions(screening, interactor);
        assertScreeningOnlyActions(screening, true);
        host.mountSubmitControl();
        TextView button = host.tvSubmitForTest();
        assertTrue(button.isEnabled());
        assertTrue("Redrawn Submit must have a working click handler", button.performClick());
        idle();
        assertTrue(host.error, host.closedAfterSubmit);
    }

    private void redrawActivityActions(Screening screening, PrEPVisitInteractor interactor) throws Exception {
        redrawActivityActions(screening.host, interactor);
    }

    private void redrawActivityActions(ScreeningHostActivity host, PrEPVisitInteractor interactor) throws Exception {
        var member = (MemberObject) read(BaseKvpVisitInteractor.class, interactor, "memberObject");
        var callback = mock(BaseKvpVisitContract.InteractorCallBack.class);
        org.mockito.Mockito.doAnswer(call -> {
            host.initializeActions(call.getArgument(0));
            return null;
        }).when(callback).preloadActions(org.mockito.ArgumentMatchers.any());
        interactor.calculateActions(host, member, callback);
        idle();
    }

    @Test
    public void initialScreeningBackKeepsEnglishDraftAndAllowsDatedPositiveRecovery() throws Exception {
        initialScreeningBackKeepsDraft("en", false);
    }

    @Test
    public void initialScreeningBackKeepsKiswahiliDraftAndAllowsDatedPositiveRecovery() throws Exception {
        initialScreeningBackKeepsDraft("sw", true);
    }

    @Test
    public void directSubmitCannotPublishAVisitTypeOnlyInitialDraft() throws Exception {
        ScreeningHostActivity host = openFirstFacilityDraft("en");
        Visit draft = readSelectedDraft(host);
        assertEquals(PrEPVisitInteractor.SaveOutcome.SCREENING_REQUIRED, submitDraft(draft));
        assertInitialDraftUnpublished(draft);
    }

    private void initialScreeningBackKeepsDraft(String language, boolean ctcEnrolled) throws Exception {
        ScreeningHostActivity host = openFirstFacilityDraft(language);
        Visit draft = readSelectedDraft(host);
        assertEquals("facility", answer(draft, "place"));
        assertEquals("new_client", answer(draft, "visit_type"));
        assertNull(answer(draft, "client_weight"));

        host.reopenScreening();
        try (var mounted = mountScreening(host)) {
            var form = mounted.get();
            var fragment = (com.vijay.jsonwizard.fragments.JsonFormFragment)
                    form.getSupportFragmentManager().findFragmentById(com.vijay.jsonwizard.R.id.container);
            fragment.onOptionsItemSelected(new org.robolectric.fakes.RoboMenuItem(com.vijay.jsonwizard.R.id.action_save));
            idle();
            assertTrue(fragment.getPresenter().getInvalidFields().keySet().stream()
                    .anyMatch(key -> key.endsWith(":client_weight")));
            assertNull(Shadow.<ShadowActivity>extract(form).getResultIntent());
            form.onBackPressed();
            idle();
            assertEquals(Activity.RESULT_CANCELED, Shadow.<ShadowActivity>extract(form).getResultCode());
            host.onCancelled();
        }
        TextView submit = host.tvSubmitForTest();
        boolean enabledAfterBack = submit.isEnabled();
        boolean handledAfterBack = submit.performClick();
        idle();
        assertInitialDraftUnpublished(draft);
        assertFalse("Submit stays disabled after backing out of unsaved Screening", enabledAfterBack);
        assertFalse("The disabled Submit has no click handler", handledAfterBack);

        host.reopenScreening();
        String ctc = ctcEnrolled ? "yes" : "no";
        String ctcId = "01-02-0304-000123";
        LocalDate clinicDay = PrEPScreeningHivHistory.clinicDay();
        try (var mounted = mountScreening(host)) {
            var form = mounted.get();
            fillScreeningForHivTest(form);
            select(form, "prep_hiv_result", "positive");
            select(form, "prep_ctc_enrolled", ctc);
            if (ctcEnrolled) {
                widget(form, EditText.class, "prep_ctc_id", null).setText(ctcId);
            }
            PrEPPreferredTypeFormTest.chooseDate(form, PrEPScreeningHivHistory.ACTUAL_TEST_DATE,
                    java.time.LocalDate.parse(clinicDay.toString()));
            PrEPPreferredTypeFormTest.save(form);
            host.deliver(Shadow.<ShadowActivity>extract(form).getResultIntent());
            idle();
        }
        assertNull(host.error);
        Visit screened = readSelectedDraft(host);
        assertEquals(draft.getVisitId(), screened.getVisitId());
        assertNotEquals(draft.getFormSubmissionId(), screened.getFormSubmissionId());
        assertEquals("positive", answer(screened, "prep_hiv_result"));
        assertEquals(ctc, answer(screened, "prep_ctc_enrolled"));
        assertEquals(clinicDay.toString("dd-MM-yyyy"), answer(screened, "prep_hiv_test_date"));
        String staged = screened.getPreProcessedJson();
        String stale = new JSONObject(staged).put("formSubmissionId", draft.getFormSubmissionId()).toString();
        db.execSQL("UPDATE visits SET pre_processed = ? WHERE visit_id = ?", new Object[]{stale, screened.getVisitId()});
        try {
            assertEquals(PrEPVisitInteractor.SaveOutcome.SCREENING_REQUIRED, submitDraft(readSelectedDraft(host)));
            assertNull(visits.getLatestPrEPVisitOutsideDrafts(CLIENT));
            assertEquals(0, count("event"));
        } finally {
            db.execSQL("UPDATE visits SET pre_processed = ? WHERE visit_id = ?", new Object[]{staged, screened.getVisitId()});
        }
        assertTrue(submit.isEnabled());
        assertTrue(submit.performClick());
        idle();
        assertTrue(host.error, host.closedAfterSubmit);

        Visit submitted = visits.getLatestPrEPVisitOutsideDrafts(CLIENT);
        assertEquals(draft.getVisitId(), submitted.getVisitId());
        assertFalse(visits.isPrEPVisitDraft(submitted.getVisitId()));
        assertTrue(PrEPInitialScreeningReasons.completedPositiveScreening(submitted));
        processGlucoseFixture(submitted);
        Visit processed = visits.getPrEPVisit(CLIENT, submitted.getVisitId(), submitted.getFormSubmissionId());
        assertTrue(processed.getProcessed());
        assertEquals("not_initiated", answer(processed, "prep_status"));
        assertEquals(ctc, answer(processed, "prep_ctc_enrolled"));
        if (ctcEnrolled) {
            assertEquals(ctcId.replace("-", ""), answer(processed, "prep_ctc_id").replace("-", ""));
        } else {
            assertNull(answer(processed, "prep_ctc_id"));
        }
        assertNull(answer(processed, "prep_pills_number"));
        assertNull(answer(processed, "next_visit_date"));
        assertEquals(1, count("event"));
    }

    private ScreeningHostActivity openFirstFacilityDraft(String language) throws Exception {
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        var context = RuntimeEnvironment.getApplication();
        new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(context)).saveLanguagePreference(language);
        Activity launcher = Robolectric.buildActivity(Activity.class).get();
        PrEPVisitActivity.startPrEPVisitActivity(launcher, CLIENT, false);
        Intent intent = Shadow.<ShadowActivity>extract(launcher).getNextStartedActivity();
        var host = Robolectric.buildActivity(ScreeningHostActivity.class, intent).get();
        var interactor = new PrEPVisitInteractor(intent.getStringExtra("prep_opened_day"), false, null, null);
        MemberObject member = mock(MemberObject.class);
        when(member.getBaseEntityId()).thenReturn(CLIENT);
        when(member.getGender()).thenReturn("Male");
        inject(BaseKvpVisitInteractor.class, interactor, "memberObject", member);
        inject(BaseKvpVisitInteractor.class, interactor, "appExecutors",
                new AppExecutors(Runnable::run, Runnable::run, Runnable::run));
        inject(PrEPVisitActivity.class, host, "visitInteractor", interactor);
        redrawActivityActions(host, interactor);
        host.mountSubmitControl();
        var type = host.getKvpVisitActions().get(host.getString(R.string.prep_visit_type));
        host.open(interactor, type);
        try (var mounted = mountScreening(host)) {
            if (!widget(mounted.get(), RadioButton.class, "place", "facility").isChecked()) {
                select(mounted.get(), "place", "facility");
            }
            select(mounted.get(), "visit_type", "new_client");
            PrEPPreferredTypeFormTest.save(mounted.get());
            host.deliver(Shadow.<ShadowActivity>extract(mounted.get()).getResultIntent());
            idle();
        }
        assertNull(host.error);
        return host;
    }

    private Visit readSelectedDraft(ScreeningHostActivity host) {
        Visit draft = visits.getPrEPDraft(CLIENT, host.getIntent().getStringExtra("prep_visit_id"),
                host.getIntent().getStringExtra("prep_expected_submission_id"),
                new Date(DateTimeUtils.currentTimeMillis()), TimeZone.getDefault());
        assertNotNull(draft);
        return draft;
    }

    private void assertInitialDraftUnpublished(Visit draft) {
        assertNull("A Visit Type-only row must never be visible in History",
                visits.getLatestPrEPVisitOutsideDrafts(CLIENT));
        Visit retained = visits.getPrEPDraft(CLIENT, draft.getVisitId(), draft.getFormSubmissionId(),
                new Date(DateTimeUtils.currentTimeMillis()), TimeZone.getDefault());
        assertNotNull(retained);
        assertEquals(draft.getJson(), retained.getJson());
        assertNull(answer(retained, "prep_status"));
        assertNull(answer(retained, "prep_pills_number"));
        assertNull(answer(retained, "next_visit_date"));
        assertEquals(0, count("event"));
        assertEquals(0, count("ec_prep_followup"));
    }

    @Test
    public void issue394PositiveClearsPriorResponsesBeforeReturningToNegative() throws Exception {
        clock(Instant.now().toString());
        try (Screening screening = launch(draft("positive-toggle", "new_client"), "new_client", "en")) {
            var form = screening.form();
            fillScreeningForHivTest(form);
            select(form, "prep_hiv_result", "positive");
            PrEPScreeningPresentationTest.settle(form);
            var weight = widget(form, EditText.class, "client_weight", null);
            var diabetes = widget(form, RadioButton.class, "diabetes_screening", "not_screened");
            assertFalse("Weight", weight.isShown());
            assertFalse("Diabetes", diabetes.isShown());
            assertFalse(widget(form, RadioButton.class, "acute_hiv", "no").isShown());
            assertFalse(widget(form, RadioButton.class, "tested_hbv", "no").isShown());
            assertFalse(widget(form, RadioButton.class, "health_edu_sti_provided", "no").isShown());
            assertTrue(widget(form, RadioButton.class, "prep_ctc_enrolled", "no").isShown());
            select(form, "prep_hiv_result", "negative");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(weight.isShown());
            assertTrue(diabetes.isShown());
            assertFalse(diabetes.isChecked());
            assertEquals("", weight.getText().toString());
        }
    }

    @Test
    public void firstConfirmedHivPositiveSavesCtcAndNoAppointment() throws Exception {
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        try (Screening screening = launch(draft("positive-first", "new_client"), "new_client", "sw")) {
            select(screening.form(), "prep_hiv_testing", "tested_received_results");
            select(screening.form(), "prep_hiv_result", "positive");
            PrEPPreferredTypeFormTest.chooseDate(screening.form(), "prep_hiv_actual_test_date",
                    java.time.LocalDate.parse(PrEPScreeningHivHistory.clinicDay().toString()));
            select(screening.form(), "prep_ctc_enrolled", "no");
            Visit saved = screening.save();
            assertEquals("not_initiated", answer(saved, "prep_status"));
            assertEquals("positive", answer(saved, "prep_hiv_result"));
            assertEquals("no", answer(saved, "prep_ctc_enrolled"));
            assertNull(answer(saved, "next_visit_date"));
            assertNull(answer(saved, "client_weight"));
            assertNull(answer(saved, "diabetes_screening"));
            assertNull(answer(saved, "tested_crcl"));
            assertNull(answer(saved, "acute_hiv"));
            assertEquals("no", answer(saved, "should_initiate"));
            assertScreeningOnlyActions(screening, false);
            assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, submitDraft(saved));
            Visit submitted = visits.getLatestPrEPVisitOutsideDrafts(CLIENT);
            assertTrue(PrEPInitialScreeningReasons.completedPositiveScreening(submitted));
            processGlucoseFixture(submitted);
            Visit processed = visits.getPrEPVisit(CLIENT, submitted.getVisitId(), submitted.getFormSubmissionId());
            assertTrue(processed.getProcessed());
            assertEquals("positive", answer(processed, "prep_hiv_result"));
        }
    }

    @Test
    public void issue394StaleRestartDraftCannotResumeOrSubmitAfterSyncedHivStop() throws Exception {
        clock("2026-12-16T08:00:00Z");
        Visit restart = draft("stale-restart", "returning_client", obs("prep_status", "re_start"));
        var interactor = draftInteractor(restart);
        var select = PrEPVisitInteractor.class.getDeclaredMethod("resolveSelection", Date.class, TimeZone.class);
        select.setAccessible(true);
        Date now = new Date(DateTimeUtils.currentTimeMillis());
        assertNotNull(select.invoke(interactor, now, TimeZone.getDefault()));
        db.execSQL("INSERT INTO ec_prep_followup(base_entity_id,entity_id,kvp_visit_date,prep_status,reasons_stopping_prep)"
                + " VALUES ('stop', ?, '20-04-2027', 'discontinued_quit', 'hiv_positive')", new Object[]{CLIENT});
        assertEquals("discontinued_quit", PrEPSavedFollowUp.read(db, CLIENT, PrEPScreeningHivHistory.clinicDay()).status);
        var blocked = assertThrows(java.lang.reflect.InvocationTargetException.class,
                () -> select.invoke(interactor, now, TimeZone.getDefault()));
        assertTrue(blocked.getCause() instanceof IllegalStateException);
        assertEquals(PrEPVisitInteractor.SaveOutcome.FAILED, submitDraft(restart));
        assertTrue(visits.isPrEPVisitDraft(restart.getVisitId()));
        assertEquals(restart.getJson(), visits.getPrEPVisit(CLIENT, restart.getVisitId(), restart.getFormSubmissionId()).getJson());
    }

    @Test
    public void activeConfirmedHivPositiveSavesClosureAndProcessesItsLinkedEvent() throws Exception {
        activePositiveCloseOut("en", false, true);
    }

    @Test
    public void ordinarySubmitClosesActivePositiveWithCtcEnrollmentInKiswahili() throws Exception {
        activePositiveCloseOut("sw", true, false);
    }

    @Test
    public void ordinarySubmitClosesActivePositiveWithoutCtcEnrollmentInEnglish() throws Exception {
        activePositiveCloseOut("en", false, false);
    }

    private void activePositiveCloseOut(String language, boolean ctcEnrolled, boolean explicitStop) throws Exception {
        Instant now = Instant.now();
        Instant previousDay = now.minusSeconds(86400);
        clock(previousDay.toString());
        var clinicDay = PrEPScreeningHivHistory.clinicDay(now.toEpochMilli());
        String priorDate = PrEPScreeningHivHistory.clinicDay(previousDay.toEpochMilli()).toString("dd-MM-yyyy");
        Visit prior = draft("active-prior-supply", "returning_client", obs("prep_status", "continuing"),
                obs("prep_drug_offered", "tdf_ftc"), obs("prep_pills_number", "30"),
                obs("prep_days_supplied", "30"), obs("prep_dispensing_date", priorDate),
                obs("next_visit_date", clinicDay.toString("dd-MM-yyyy")));
        String priorJson = new JSONObject(prior.getJson()).put("eventDate",
                new DateTime(previousDay.toEpochMilli(), DateTimeZone.UTC).toString("yyyy-MM-dd'T'HH:mm:ss.SSSZZ"))
                .toString();
        db.execSQL("UPDATE visits SET visit_json = ?, pre_processed = '', processed = 1 WHERE visit_id = ?",
                new Object[]{priorJson, prior.getVisitId()});
        db.execSQL("UPDATE prep_visit_state SET submitted = 1 WHERE visit_id = ?", new Object[]{prior.getVisitId()});

        clock(now.toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        String ctc = ctcEnrolled ? "yes" : "no";
        String ctcId = ctcEnrolled ? "01-02-0304-000123" : null;
        try (Screening screening = launch(draft("positive-active", "returning_client"), "returning_client", language)) {
            fillScreeningForHivTest(screening.form());
            select(screening.form(), "prep_hiv_result", "positive");
            select(screening.form(), "prep_ctc_enrolled", ctc);
            if (ctcEnrolled) {
                widget(screening.form(), EditText.class, "prep_ctc_id", null).setText(ctcId);
            }
            Visit screened = screening.save();
            assertEquals("positive", answer(screened, "prep_hiv_result"));
            assertNull(answer(screened, "prep_status"));
            assertScreeningOnlyActions(screening, false);
            assertEquals(clinicDay.toString(), activeAppointment(clinicDay));
            assertEquals(1, activeFollowUpCount(clinicDay, true));
            assertEquals(1, activeFollowUpCount(clinicDay.plusDays(1), false));

            var interactor = (PrEPVisitInteractor) read(PrEPVisitActivity.class, screening.host, "visitInteractor");
            var actions = (Map<?, ?>) read(BaseKvpVisitInteractor.class, interactor, "actionList");
            var stop = actions.values().stream().map(BaseKvpVisitAction.class::cast)
                    .filter(action -> PrEPDirectHivStop.CARD.equals(action.getFormName()))
                    .findFirst().orElse(null);
            assertNotNull("The explicit closure action is still available after Screening", stop);
            Visit draftToSubmit = screened;
            if (explicitStop) {
                var outcome = new AtomicReference<PrEPVisitInteractor.SaveOutcome>();
                var revision = new AtomicReference<String>();
                interactor.saveDirectHivStop(stop, screened.getVisitId(), screened.getFormSubmissionId(),
                        (result, visitId, submissionId) -> {
                            outcome.set(result);
                            revision.set(submissionId);
                        });
                assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, outcome.get());
                draftToSubmit = visits.getPrEPVisit(CLIENT, screened.getVisitId(), revision.get());
                assertEquals("discontinued_quit", answer(draftToSubmit, "prep_status"));
            }

            assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, submitDraft(draftToSubmit));
            Visit submitted = visits.getLatestPrEPVisitOutsideDrafts(CLIENT);
            assertEquals(screened.getVisitId(), submitted.getVisitId());
            String primary = submitted.getFormSubmissionId();
            String closure = UUID.nameUUIDFromBytes(("prep:closure:" + primary)
                    .getBytes(StandardCharsets.UTF_8)).toString();
            List<Object> projected = processPrEPFixture(submitted);
            Visit processed = visits.getPrEPVisit(CLIENT, submitted.getVisitId(), primary);
            assertTrue(processed.getProcessed());
            assertEquals("Ordinary Process must leave the active Positive client discontinued",
                    "discontinued_quit", PrEPSavedFollowUp.read(db, CLIENT, clinicDay).status);
            PrEPSavedFollowUp.Snapshot rollback = PrEPSavedFollowUp.read(db, CLIENT, clinicDay.minusDays(1));
            assertEquals("discontinued_quit", rollback.status);
            assertTrue(rollback.hivPositive);
            assertEquals("hiv_positive", answer(processed, "reasons_stopping_prep"));
            assertEquals("positive", answer(processed, "prep_hiv_result"));
            assertEquals(clinicDay.toString("dd-MM-yyyy"), answer(processed, "prep_hiv_test_date"));
            assertEquals(ctc, answer(processed, "prep_ctc_enrolled"));
            assertEquals(answer(screened, "prep_ctc_id"), answer(processed, "prep_ctc_id"));
            if (ctcEnrolled) {
                assertEquals(ctcId.replace("-", ""), answer(processed, "prep_ctc_id").replace("-", ""));
            } else {
                assertNull(answer(processed, "prep_ctc_id"));
            }
            assertNull(answer(processed, "next_visit_date"));
            assertNull(answer(processed, "prep_pills_number"));
            assertNull(answer(processed, "prep_drug_offered"));
            assertNull(activeAppointment(clinicDay));
            assertEquals(0, activeFollowUpCount(clinicDay, true));
            assertEquals(0, activeFollowUpCount(clinicDay.plusDays(1), false));
            assertEquals(List.of(primary, closure), projected);
        }
    }

    private String activeAppointment(LocalDate clinicDay) {
        String saved = PrEPSavedFollowUp.select(db, clinicDay);
        try (var row = db.rawQuery("SELECT appointment_day FROM (" + saved + ") WHERE entity_id = ?",
                new String[]{CLIENT})) {
            assertTrue(row.moveToFirst());
            return row.getString(0);
        }
    }

    private int activeFollowUpCount(LocalDate day, boolean due) {
        String saved = PrEPSavedFollowUp.select(db, day);
        String predicate = due ? PrEPOverdueQuery.isDue("s", day)
                : PrEPOverdueQuery.isOverdue("s", day);
        try (var row = db.rawQuery("SELECT count(*) FROM (" + saved + ") s WHERE s.entity_id = ? AND " + predicate,
                new String[]{CLIENT})) {
            assertTrue(row.moveToFirst());
            return row.getInt(0);
        }
    }

    private void assertScreeningOnlyActions(Screening screening, boolean showDisabledCards) throws Exception {
        var interactor = (PrEPVisitInteractor) read(PrEPVisitActivity.class, screening.host, "visitInteractor");
        var actions = (Map<?, ?>) read(BaseKvpVisitInteractor.class, interactor, "actionList");
        var context = (android.content.Context) read(BaseKvpVisitInteractor.class, interactor, "context");
        for (int title : new int[]{R.string.prep_initiation, R.string.other_services}) {
            var action = (BaseKvpVisitAction) actions.get(context.getString(title));
            if (showDisabledCards) {
                assertNotNull(screening.host.error + " " + actions.keySet(), action);
                assertFalse(action.isEnabled());
                assertEquals(context.getString(R.string.prep_hiv_required_not_needed), action.getDisabledMessage());
            } else {
                assertNull(action);
            }
        }
    }

    private void addSavedFollowUpColumns() {
        db.execSQL("ALTER TABLE event ADD COLUMN eventDate TEXT");
        for (String field : List.of("kvp_visit_date", "next_visit_date", "prep_status", "reasons_stopping_prep",
                "prep_pills_number", "last_interacted_with")) {
            db.execSQL("ALTER TABLE ec_prep_followup ADD COLUMN " + field + " TEXT");
        }
    }

    private void fillScreeningForHivTest(KvpJsonWizardFormActivity form) {
        select(form, "diabetes_screening", "not_screened");
        select(form, "hypertension_screening", "not_screened");
        if (widget(form, RadioButton.class, "prep_known_kidney_disease", "no").isShown()) {
            select(form, "prep_known_kidney_disease", "no");
        }
        if (widget(form, RadioButton.class, "nephrotoxic_drugs", "no").isShown()) {
            select(form, "nephrotoxic_drugs", "no");
        }
        finishEligibleAnswers(form);
        if (widget(form, RadioButton.class, "tested_crcl", "no").isShown()) {
            select(form, "tested_crcl", "no");
        }
    }

    @Test
    public void measuredScreeningReplacesConflictingLegacyCodeAndProcessesInEnglish() throws Exception {
        verifyMeasuredScreeningHandoff("en");
    }

    @Test
    public void measuredScreeningReplacesConflictingLegacyCodeAndProcessesInKiswahili() throws Exception {
        verifyMeasuredScreeningHandoff("sw");
    }

    private void verifyMeasuredScreeningHandoff(String language) throws Exception {
        String weight = PrEPScreeningWeightCriterion.FIELD;
        String legacyWeight = PrEPScreeningWeightCriterion.LEGACY_FIELD;
        String boundary = "sw".equals(language) ? "35.0" : "35";
        String requestTest = "sw".equals(language)
                ? "Omba kipimo cha serum creatinine kwa mteja huyu ili kulinda figo"
                : "Request a serum creatinine test for this client to protect the kidneys";
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        Visit initial = draft("measured-screening", "returning_client", obs(weight, "35.0"),
                obs(legacyWeight, "no"), obs("prep_status", "discontinued_quit"), obs("condoms_given", "no"));
        Visit below;
        try (Screening screening = launch(initial, "returning_client", language)) {
            var form = screening.form();
            EditText input = widget(form, EditText.class, weight, null);
            assertEquals("35.0", input.getText().toString());
            select(form, "diabetes_screening", "not_screened");
            select(form, "hypertension_screening", "not_screened");
            assertTrue(widget(form, RadioButton.class, "prep_known_kidney_disease", "no").isShown());
            select(form, "prep_known_kidney_disease", "no");
            select(form, "nephrotoxic_drugs", "no");
            for (String field : List.of("tested_hbv", "tested_hcv", "tested_crcl")) {
                if (widget(form, RadioButton.class, field, "no").isShown()) {
                    chooseGlucoseFixture(form, field, "no");
                }
            }
            finishEligibleAnswers(form);
            for (String passing : List.of("35", "35.0", "35.1")) {
                input.setText(passing);
                settleGlucoseRules(form);
                assertEquals(passing, "yes", field(form.getmJSONObject(), "should_initiate").getString("value"));
                assertTrue(passing, visibleText(form, requestTest));
            }
            input.setText(boundary);
            settleGlucoseRules(form);
            chooseGlucoseFixture(form, "acute_hiv", "yes");
            assertEquals("no", field(form.getmJSONObject(), "should_initiate").getString("value"));
            assertFalse(visibleText(form, requestTest));
            chooseGlucoseFixture(form, "acute_hiv", "no");
            input.setText("34.9");
            settleGlucoseRules(form);
            assertEquals("no", field(form.getmJSONObject(), "should_initiate").getString("value"));
            assertFalse(visibleText(form, requestTest));
            assertTrue(widget(form, RadioButton.class, "tested_crcl", "no").isShown());
            below = screening.save();
        }
        assertEquals("34.9", answer(below, weight));
        assertEquals("no", answer(below, "should_initiate"));
        assertNull(answer(below, legacyWeight));
        assertTrue(details.getPrEPVisitDetails(below.getVisitId()).stream()
                .noneMatch(row -> legacyWeight.equals(row.getVisitKey())));

        Visit atMinimum;
        try (Screening screening = launch(below, "returning_client", language)) {
            var form = screening.form();
            EditText input = widget(form, EditText.class, weight, null);
            assertEquals("34.9", input.getText().toString());
            var fragment = (com.vijay.jsonwizard.fragments.JsonFormFragment)
                    form.getSupportFragmentManager().findFragmentById(com.vijay.jsonwizard.R.id.container);
            for (String invalid : List.of("", "9", "301", "3..5")) {
                input.setText(invalid);
                settleGlucoseRules(form);
                fragment.onOptionsItemSelected(new org.robolectric.fakes.RoboMenuItem(com.vijay.jsonwizard.R.id.action_save));
                idle();
                assertNull(invalid, Shadow.<ShadowActivity>extract(form).getResultIntent());
                assertTrue(invalid, fragment.getPresenter().getInvalidFields().keySet().stream()
                        .anyMatch(key -> key.endsWith(":" + weight)));
                assertEquals(below.getFormSubmissionId(), screening.submission());
            }
            input.setText(boundary);
            settleGlucoseRules(form);
            chooseGlucoseFixture(form, "acute_hiv", "no");
            atMinimum = screening.save();
        }
        assertEquals(boundary, answer(atMinimum, weight));
        assertEquals("yes", answer(atMinimum, "should_initiate"));
        assertNull(answer(atMinimum, legacyWeight));
        try (Screening screening = launch(atMinimum, "returning_client", language)) {
            assertEquals(boundary, widget(screening.form(), EditText.class, weight, null).getText().toString());
            settleGlucoseRules(screening.form());
            assertTrue(visibleText(screening.form(), requestTest));
            screening.cancel();
            var visitType = mock(BaseKvpVisitAction.class);
            when(visitType.getActionStatus()).thenReturn(BaseKvpVisitAction.Status.COMPLETED);
            screening.host.addVisitType(visitType);
            screening.host.submitVisit();
            idle();
            assertTrue(screening.host.error, screening.host.closedAfterSubmit);
        }
        Visit submitted = visits.getLatestPrEPVisitOutsideDrafts(CLIENT);
        assertEquals(atMinimum.getVisitId(), submitted.getVisitId());
        assertNotEquals(atMinimum.getFormSubmissionId(), submitted.getFormSubmissionId());
        assertEquals(PrEPVisitsUtil.Complete, PrEPVisitsUtil.getPrEPVisitStatus(submitted, visits));
        processGlucoseFixture(submitted);
        Visit processed = visits.getPrEPVisit(CLIENT, submitted.getVisitId(), submitted.getFormSubmissionId());
        assertTrue(processed.getProcessed());
        assertEquals(boundary, answer(processed, weight));
        assertEquals("yes", answer(processed, "should_initiate"));
        assertNull(answer(processed, legacyWeight));
    }

    private static String kidneyReminder(String language, boolean knownKidney) {
        if ("sw".equals(language)) {
            return (knownKidney ? "Mteja ana ugonjwa wa figo unaojulikana" : "Mteja anatumia dawa zinazoathiri figo")
                    + ": pima serum creatinine kabla ya kumpa PrEP ya vidonge.";
        }
        return (knownKidney ? "Client has known kidney disease" : "Client uses medicines that affect the kidneys")
                + ": check serum creatinine before giving oral PrEP.";
    }

    private void checkKidneyReminderAndOralSave(String language, boolean knownKidney) throws Exception {
        String reminder = kidneyReminder(language, knownKidney);
        try (Screening screening = openIssue348Screening(language, knownKidney ? "yes" : "no")) {
            var form = screening.form();
            assertFalse(widget(form, RadioButton.class, "kidney_disease", "not_treated").isShown());
            select(form, "nephrotoxic_drugs", knownKidney ? "no" : "yes");
            select(form, "tested_crcl", "no");
            assertTrue(visibleText(form, reminder));
            var beforeSave = ShadowDialog.getLatestDialog();
            Visit saved = screening.save();
            assertEquals(beforeSave, ShadowDialog.getLatestDialog());
            assertEquals("yes", answer(saved, "should_initiate"));
            assertEquals("yes", answer(saved, knownKidney ? "prep_known_kidney_disease" : "nephrotoxic_drugs"));
            assertTrue(hypertensionRestrictionReadback(saved).isEmpty());
            try (Screening reopened = launch(saved, "returning_client", language)) {
                assertTrue(visibleText(reopened.form(), reminder));
                assertFalse(widget(reopened.form(), View.class, "prep_crcl_low_clearance", null).isShown());
            }
            Visit oral = assertIssue348OralSave(screening, knownKidney ? "not_screened" : "medicines_not_screened",
                    knownKidney ? "prep_known_kidney_check" : "prep_crcl_medicines_check", reminder);
            Visit complete = saveOtherServicesWithoutReplacingInitiationAppointment(oral);
            assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, submitDraft(complete));
            assertEquals("tdf_ftc", answer(visits.getLatestPrEPVisitOutsideDrafts(CLIENT), "prep_drug_offered"));
        }
    }

    private void checkScreeningEligibilityReopen(String language, String ineligible) throws Exception {
        Visit saved;
        try (Screening screening = openIssue348Screening(language, "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "yes");
            select(form, "tested_crcl", "no");
            saved = screening.save();
        }
        assertEquals("yes", answer(saved, "should_initiate"));
        try (Screening screening = launch(saved, "returning_client", language)) {
            var form = screening.form();
            assertTrue(visibleText(form, kidneyReminder(language, false)));
            select(form, "acute_hiv", "yes");
            PrEPScreeningPresentationTest.assertProblemNotice(form, "prompt_for_prep_ineligibility_acute_hiv", ineligible);
            saved = screening.save();
        }
        assertEquals("no", answer(saved, "should_initiate"));
        assertEquals("yes", answer(saved, "nephrotoxic_drugs"));
        try (Screening screening = launch(saved, "returning_client", language)) {
            PrEPScreeningPresentationTest.assertProblemNotice(screening.form(),
                    "prompt_for_prep_ineligibility_acute_hiv", ineligible);
            assertFalse(widget(screening.form(), View.class, PrEPInitiationRestrictionNotice.SCREENING_NOTICE, null).isShown());
        }
    }

    private static void captureFreshSerum(KvpJsonWizardFormActivity form, String testQuestion,
                                          LocalDate collectionDay, String raw) throws Exception {
        select(form, testQuestion, "yes");
        if ("prep_crcl_clinician_requested".equals(testQuestion)) {
            select(form, "tested_crcl", "yes");
        }
        select(form, "prep_crcl_collection_documented", "yes");
        PrEPPreferredTypeFormTest.chooseDate(form, COLLECTION_DAY, java.time.LocalDate.parse(collectionDay.toString()));
        select(form, GIVEN, "yes");
        select(form, "prep_crcl_serum_unit", "mg_dl");
        widget(form, EditText.class, "prep_crcl_serum_mg_dl", null).setText(raw);
        PrEPScreeningPresentationTest.settle(form);
    }

    private void checkMeasuredLowClearanceHandoff(String language, String warning, String note) throws Exception {
        try (Screening screening = openIssue348Screening(language, "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "no");
            captureFreshSerum(form, "tested_crcl", PrEPScreeningHivHistory.clinicDay(), "1.8");
            assertIssue352Warning(form, "prep_crcl_estimated", "prep_crcl_low_clearance", warning);
            Visit saved = screening.save();
            assertEquals("1.8", answer(saved, "prep_crcl_serum_mg_dl"));
            assertEquals("below_60", answer(saved, "prep_crcl_exact_outcome"));
            assertEquals("yes", answer(saved, "should_initiate"));
            try (Screening reopened = launch(saved, "returning_client", language)) {
                var request = openIssue348Initiation(reopened);
                try (var initiation = openIssue352RestrictedRoute(request, note)) {
                    assertTrue(widget(initiation.get(), RadioButton.class, "prep_preferred_type", "len_injection").isShown());
                }
                JSONObject prepared = new JSONObject(request.intent.getStringExtra(Constants.JSON_FORM_EXTRA.JSON));
                JSONObject stale = new JSONObject(prepared.toString());
                stale.getJSONObject("step1").put("fields", new JSONArray());
                stale.getJSONObject("step2").put("fields", new JSONArray().put(
                        visitTypeObservation("prep_preferred_type", "oral_prep").put("is_visible", true)));
                var outcome = new AtomicReference<PrEPVisitInteractor.SaveOutcome>();
                draftInteractor(saved).saveCard(Constants.PrEP_FOLLOWUP_FORMS.INITIATION,
                        prepared.toString(), stale.toString(), (result, visit, revision) -> outcome.set(result));
                assertEquals("Stale oral selection", PrEPVisitInteractor.SaveOutcome.INJECTABLE_ONLY, outcome.get());
            }
            Event oldOral = GSON.fromJson(saved.getJson(), Event.class);
            oldOral.addObs(obs("prep_preferred_type", "oral_prep"));
            saved = replaceScreeningSnapshots(saved, new JSONObject(GSON.toJson(oldOral)));
            assertEquals(PrEPVisitInteractor.SaveOutcome.INJECTABLE_ONLY, submitDraft(saved));
            assertTrue(visits.isPrEPVisitDraft(saved.getVisitId()));
        }
    }

    private void checkHypertensionRestrictionHandoff() throws Exception {
        try (Screening screening = openIssue348Screening("en", "no")) {
            var form = screening.form();
            select(form, "hypertension_screening", "already_has_hypertension");
            widget(form, EditText.class, "hypertension_systolic_known", null).setText("140");
            widget(form, EditText.class, "hypertension_diastolic_known", null).setText("90");
            select(form, "hypertension_treatment_known", "referred");
            select(form, "nephrotoxic_drugs", "no");
            select(form, "tested_crcl", "no");
            PrEPScreeningPresentationTest.settle(form);
            String advice = "Not on BP treatment: check creatinine before oral PrEP.";
            PrEPScreeningPresentationTest.assertWarningNotice(form, PrEPInitiationRestrictionNotice.SCREENING_NOTICE, advice);
            Visit saved = screening.save();
            assertEquals("referred", answer(saved, "hypertension_treatment"));
            Visit oral = assertIssue348OralSave(screening, "", "prep_treatment_notice", advice);
            assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED,
                    submitDraft(saveOtherServicesWithoutReplacingInitiationAppointment(oral)));
        }
    }

    @Test
    public void issue402ShowsWhyTheOralRestrictionChangesAcrossSixty() throws Exception {
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        LocalDate day = PrEPScreeningHivHistory.clinicDay();
        db.execSQL("UPDATE ec_family_member SET gender = ?, dob = ? WHERE base_entity_id = ?",
                new Object[]{"Female", day.minusYears(36).minusMonths(1).toString(), CLIENT});
        savePriorStop();
        try (Screening screening = launch(draft("crcl-boundary", "returning_client", obs("condoms_given", "no")),
                "returning_client", "en")) {
            var form = screening.form();
            select(form, "diabetes_screening", "not_screened");
            select(form, "hypertension_screening", "not_screened");
            finishEligibleAnswers(form);
            select(form, "prep_known_kidney_disease", "no");
            widget(form, EditText.class, "client_weight", null).setText("65");
            select(form, "nephrotoxic_drugs", "no");
            captureFreshSerum(form, "tested_crcl", day, "1.34");
            View estimate = widget(form, View.class, "prep_crcl_estimated", null);
            assertTrue(visibleText(estimate, "59.56 mL/min"));
            assertTrue(visibleText(form, ISSUE_352_SCREENING_EN));

            var reading = widget(form, EditText.class, "prep_crcl_serum_mg_dl", null);
            reading.setText("1.3301");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(visibleText(estimate, "<60 mL/min"));
            assertTrue(visibleText(form, ISSUE_352_SCREENING_EN));

            reading.setText("1.33");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(visibleText(estimate, "60.00 mL/min"));
            assertFalse(visibleText(form, ISSUE_352_SCREENING_EN));
            Visit saved = screening.save();
            assertEquals("at_least_60", answer(saved, "prep_crcl_exact_outcome"));
            assertIssue352OralAvailable(openIssue348Initiation(screening));
        }
    }

    @Test
    public void issue402ReusedResultJustBelowSixtyKeepsItsWarningAndRestriction() throws Exception {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        savedIssue349Result("prior-near-60", today.minusDays(7), "mg_dl", "1.3443");
        try (Screening screening = openIssue348Screening("sw", "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "no");
            select(form, "prep_crcl_clinician_requested", "no");
            PrEPScreeningPresentationTest.settle(form);
            var note = widget(form, ToasterLinearLayout.class, "prep_crcl_last_result", null);
            TextView caption = note.findViewById(com.vijay.jsonwizard.R.id.toaster_notes_text);
            assertTrue(caption.getText().toString(), visibleText(note, "<60 mL/min"));
            assertTrue(visibleText(form, ISSUE_352_SCREENING_SW));
            screening.save();
            var request = openIssue348Initiation(screening);
            var opened = new JSONObject(request.intent.getStringExtra(Constants.JSON_FORM_EXTRA.JSON));
            assertNoOralChoice(opened, "prep_preferred_type", "oral_prep");
            assertNoOralChoice(opened, "prep_drug_offered", "tdf_ftc");
        }
    }

    @Test
    public void issue402BothReferralsWithNormalClearanceLinkToClinicsAndAllowOral() throws Exception {
        try (Screening screening = openIssue348Screening("en", "no")) {
            var form = screening.form();
            select(form, "diabetes_screening", "already_has_diabetes");
            widget(form, EditText.class, "diabetes_glucose_known", null).setText("11");
            select(form, "diabetes_treatment_known", "referred");
            select(form, "hypertension_screening", "already_has_hypertension");
            widget(form, EditText.class, "hypertension_systolic_known", null).setText("140");
            widget(form, EditText.class, "hypertension_diastolic_known", null).setText("90");
            select(form, "hypertension_treatment_known", "referred");
            select(form, "nephrotoxic_drugs", "no");
            captureFreshSerum(form, "tested_crcl", PrEPScreeningHivHistory.clinicDay(), "0.8");
            PrEPScreeningPresentationTest.settle(form);
            String advice = "Not on diabetes treatment: link client to diabetes clinic.\n"
                    + "Not on BP treatment: link client to BP clinic.";
            PrEPScreeningPresentationTest.assertWarningNotice(form, PrEPInitiationRestrictionNotice.SCREENING_NOTICE, advice);
            screening.save();
            Visit oral = assertIssue348OralSave(screening, "", "prep_treatment_notice", advice);
            assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED,
                    submitDraft(saveOtherServicesWithoutReplacingInitiationAppointment(oral)));
        }
    }

    private static void assertNoOralChoice(JSONObject initiation, String key, String oralCode) throws Exception {
        JSONObject field = getFieldJSONObject(initiation.getJSONObject("step2").getJSONArray("fields"), key);
        JSONArray options = field.getJSONArray("options");
        assertTrue(options.length() > 0);
        assertNull(getFieldJSONObject(options, oralCode));
    }

    @Test
    public void unknownDateAllowsWaitingAndReturnedOpensSerumInput() throws Exception {
        PrEPCreatinineSpecimens.State original = pending("undated", null);
        try (Screening screening = launch(draft("unknown", "returning_client"), "returning_client", "en")) {
            var form = screening.form();
            answerRenalPrerequisites(form);
            assertTrue(visibleText(form, "Specimen collection date is unknown."));
            assertTrue("Missing returned-result question", visibleText(form, PENDING_QUESTION));
            select(form, DISPOSITION, "returned");
            assertTrue(widget(form, RadioButton.class, "prep_crcl_serum_unit", "umol_l").isShown());
            assertTrue(widget(form, RadioButton.class, "prep_crcl_collection_documented", "no").isShown());
            select(form, "prep_crcl_serum_unit", "umol_l");
            widget(form, EditText.class, "prep_crcl_serum_umol_l", null).setText("90");
            idle();
            assertTrue(widget(form, EditText.class, "prep_crcl_serum_umol_l", null).isShown());
            select(form, DISPOSITION, "waiting");
            assertFalse(widget(form, RadioButton.class, "prep_crcl_collection_documented", "no").isShown());
            assertFalse(widget(form, EditText.class, "prep_crcl_serum_umol_l", null).isShown());
            assertTrue(visibleText(form, "Follow up with the laboratory for the pending creatinine result"));
            finishEligibleAnswers(form);
            assertWaitingSave(screening.save(), original);
        }
    }

    @Test
    public void staleSingleSelectionFailsAndMultiplePendingDirectsToProfile() throws Exception {
        PrEPCreatinineSpecimens.State original = pending("first", "2026-12-01");
        Visit draft = draft("stale", "returning_client");
        try (Screening screening = launch(draft, "returning_client", "en")) {
            answerRenalPrerequisites(screening.form());
            assertTrue("Missing returned-result question",
                    visibleText(screening.form(), PENDING_QUESTION));
            select(screening.form(), DISPOSITION, "waiting");
            finishEligibleAnswers(screening.form());
            historicalPending("second", "2026-12-02");
            screening.returnResult();
            assertNotNull(screening.host.error);
            assertEquals(draft.getFormSubmissionId(), screening.submission());
            assertNotNull(visits.getPrEPVisit(CLIENT, draft.getVisitId(), draft.getFormSubmissionId()));
            assertEquals(2, PrEPCreatinineSpecimens.pending(db, CLIENT).size());
        }
        try (Screening multiple = launch(draft, "returning_client", "en")) {
            answerRenalPrerequisites(multiple.form());
            assertTrue(visibleText(multiple.form(), "More than one creatinine specimen is awaiting results"));
            assertFalse(widget(multiple.form(), RadioButton.class, DISPOSITION, "waiting").isShown());
            assertFalse(widget(multiple.form(), RadioButton.class, "tested_crcl", "no").isShown());
            assertTrue(multiple.openedRevision().isEmpty());
        }
        assertEquals(2, count("prep_creatinine_specimen_revision"));
        assertEquals(original.selection.revision, PrEPCreatinineSpecimens.find(db, CLIENT,
                original.selection.sourceVisitId, original.selection.sourceSubmissionId,
                original.selection.specimenId).selection.revision);
    }

    @Test
    public void firstVisitKeepsRoutineQuestionAndInitialSamplePendingChoice() throws Exception {
        try (Screening screening = launch(draft("new", "new_client"), "new_client", "en")) {
            var form = screening.form();
            answerRenalPrerequisites(form);
            assertTrue(visibleText(form, "Kidney screening"));
            assertFalse(visibleText(form, PENDING_QUESTION));
            select(form, "tested_crcl", "yes");
            assertEquals("Tested: sample taken, waiting for result",
                    widget(form, RadioButton.class, GIVEN, "no").getText().toString());
            assertTrue(screening.openedRevision().isEmpty());
        }
    }

    @Test
    public void noResultWidgetResetsSeverityAcrossStagesAndReopenInBothLanguages() throws Exception {
        for (String language : List.of("en", "sw")) {
            boolean sw = "sw".equals(language);
            JSONObject prepared = PrEPScreeningPresentationTest.screening(language);
            JSONObject global = prepared.getJSONObject("global");
            // This notice belongs to previously prepared direct-CrCl forms.
            global.put("prep_crcl_numeric", true).put("prep_crcl_ordinary", true).put("prep_crcl_serum_screening", false);
            global.put("prep_crcl_no_result_due_day", "03-03-2027");
            for (String stage : List.of("before_start", "due_by", "overdue", "before_start")) {
                global.put("prep_crcl_no_result_stage", stage);
                PrEPCreatinineScreeningAlerts.prepare(prepared, db, CLIENT, "severity",
                        DateTimeUtils.currentTimeMillis(), RuntimeEnvironment.getApplication());
                String key = "prep_crcl_no_result_alert";
                try (var controller = PrEPPreferredTypeFormTest.open(prepared)) {
                    var form = controller.get();
                    select(form, "diabetes_screening", "not_screened");
                    select(form, "hypertension_screening", "not_screened");
                    select(form, "kidney_disease", "no_disease");
                    select(form, "nephrotoxic_drugs", "no");
                    select(form, "tested_crcl", "no");
                    PrEPScreeningPresentationTest.settle(form);
                    if ("before_start".equals(stage)) {
                        PrEPScreeningPresentationTest.assertInfoNotice(form, key, sw
                                ? "Mteja huyu hana kipimo cha creatinine. Chukua sampuli leo au ndani ya miezi 3 tangu kuanza PrEP. PrEP haicheleweshwi."
                                : "This client has no creatinine test. Take a sample today or within 3 months of starting PrEP. PrEP is not delayed.");
                    } else {
                        String due = sw ? "Bado hana kipimo cha creatinine. Kipimo kinatakiwa kufikia 03-03-2027. Chukua sampuli leo ikiwezekana. PrEP haicheleweshwi."
                                : "No creatinine test yet. The test is due by 03-03-2027. Take a sample today if possible. PrEP is not delayed.";
                        String overdue = sw ? "Kipimo cha creatinine kimechelewa (kilitakiwa kufikia 03-03-2027). Chukua sampuli leo. PrEP haisitishwi, lakini tahadhari hii itaonekana kila hudhurio hadi mteja apimwe."
                                : "Creatinine test is overdue (was due by 03-03-2027). Take a sample today. PrEP is not stopped, but this alert shows at every visit until the client is tested.";
                        PrEPScreeningPresentationTest.assertWarningNotice(form, key, "due_by".equals(stage) ? due : overdue);
                    }
                }
            }
        }
    }

    @Test
    public void liveRenalReasonsFollowTheReturnedResultAndReopenInEnglish() throws Exception {
        liveRenalReasonsFollowTheReturnedResultAndReopen("en");
    }

    @Test
    public void liveRenalReasonsFollowTheReturnedResultAndReopenInKiswahili() throws Exception {
        liveRenalReasonsFollowTheReturnedResultAndReopen("sw");
    }

    @Test
    public void issue346DerivesTheReminderFromTheSavedScreeningState() {
        Event screening = new Event();
        screening.addObs(obs("prep_known_kidney_disease", "yes"));
        screening.addObs(obs("tested_crcl", "no"));
        assertEquals("not_screened", PrEPCreatinineCapture.oralReminder(screening));

        screening.getObs().removeIf(observation -> "tested_crcl".equals(observation.getFormSubmissionField()));
        screening.addObs(obs("tested_crcl", "yes"));
        screening.addObs(obs(GIVEN, "no"));
        assertEquals("pending", PrEPCreatinineCapture.oralReminder(screening));

        screening.getObs().removeIf(observation -> GIVEN.equals(observation.getFormSubmissionField()));
        screening.addObs(obs(GIVEN, "yes"));
        screening.addObs(obs("prep_crcl_canonical_ml_min", "94"));
        assertEquals("", PrEPCreatinineCapture.oralReminder(screening));

        Event noDisease = new Event();
        noDisease.addObs(obs("prep_known_kidney_disease", "no"));
        noDisease.addObs(obs("tested_crcl", "no"));
        assertEquals("", PrEPCreatinineCapture.oralReminder(noDisease));
    }

    @Test
    public void issue348NotScreenedReopensAndOralSavesSubmitsAndProcesses() throws Exception {
        String check = "Client uses medicines that affect the kidneys: check serum creatinine before giving oral PrEP.";
        try (Screening screening = openIssue348Screening("en", "no")) {
            var form = screening.form();
            var fields = form.getmJSONObject().getJSONObject("step1").getJSONArray("fields");
            int kidneyIndex = 0;
            while (!"prep_known_kidney_disease".equals(fields.getJSONObject(kidneyIndex).getString("key"))) {
                kidneyIndex++;
            }
            assertEquals("nephrotoxic_drugs", fields.getJSONObject(kidneyIndex + 1).getString("key"));
            select(form, "nephrotoxic_drugs", "no");
            select(form, "tested_crcl", "no");
            assertTrue(widget(form, View.class, "prep_crcl_request_test", null).isShown());
            select(form, "nephrotoxic_drugs", "yes");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(widget(form, RadioButton.class, "tested_crcl", "no").isChecked());
            assertTrue(visibleText(form, check));
            assertFalse(widget(form, View.class, "prep_crcl_request_test", null).isShown());
            Visit saved = screening.save();
            assertEquals("yes", answer(saved, "nephrotoxic_drugs"));
            assertEquals("no", answer(saved, "tested_crcl"));
            try (Screening reopened = launch(saved, "returning_client", "en")) {
                assertTrue(widget(reopened.form(), RadioButton.class, "nephrotoxic_drugs", "yes").isChecked());
                assertTrue(widget(reopened.form(), RadioButton.class, "tested_crcl", "no").isChecked());
                assertTrue(visibleText(reopened.form(), check));
            }
            Visit oral = assertIssue348OralSave(screening, "medicines_not_screened", "prep_crcl_medicines_check", check);
            Visit appointment = saveOtherServicesWithoutReplacingInitiationAppointment(oral);
            assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, submitDraft(appointment));
            Visit submitted = visits.getLatestPrEPVisitOutsideDrafts(CLIENT);
            assertEquals(oral.getVisitId(), submitted.getVisitId());
            var admission = PrEPMedicineAdmission.read(submitted, GSON.fromJson(submitted.getJson(), Event.class),
                    VisitUtils.getVisitGroups(details.getPrEPVisitDetails(submitted.getVisitId())));
            assertNotNull(admission);
            assertFalse(admission.injectableOnly);
            processWithLocalReceipt(submitted);
            Visit processed = visits.getPrEPVisit(CLIENT, submitted.getVisitId(), submitted.getFormSubmissionId());
            assertTrue(processed.getProcessed());
            assertEquals("oral_prep", answer(processed, "prep_preferred_type"));
            assertEquals("tdf_ftc", answer(processed, "prep_drug_offered"));
            try (var projection = db.rawQuery("SELECT count(*) FROM ec_prep_followup WHERE base_entity_id = ?",
                    new String[]{processed.getFormSubmissionId()})) {
                assertTrue(projection.moveToFirst());
                assertEquals(1, projection.getInt(0));
            }
        }
    }

    @Test
    public void issue348PendingOffersAndSavesOralWithTheKiswahiliReminder() throws Exception {
        try (Screening screening = openIssue348Screening("sw", "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "yes");
            assertTrue(widget(form, RadioButton.class, "tested_crcl", "yes").isShown());
            select(form, "tested_crcl", "no");
            String check = "Mteja anatumia dawa zinazoathiri figo: pima serum creatinine kabla ya kumpa PrEP ya vidonge.";
            assertTrue(visibleText(form, check));
            select(form, "tested_crcl", "yes");
            assertFalse(visibleText(form, check));
            select(form, "prep_crcl_collection_documented", "yes");
            PrEPPreferredTypeFormTest.chooseDate(form, "prep_crcl_collection_day",
                    java.time.LocalDate.parse(PrEPScreeningHivHistory.clinicDay().toString()));
            select(form, GIVEN, "no");
            Visit saved = screening.save();
            assertEquals("yes", answer(saved, "tested_crcl"));
            assertEquals("no", answer(saved, GIVEN));
            assertIssue348OralSave(screening, "medicines_pending", "prep_crcl_medicines_pending",
                    "Mteja anatumia dawa zinazoathiri figo na majibu ya creatinine bado yanasubiriwa: fuatilia majibu maabara.");
        }
    }

    @Test
    public void issue348OralSavePreservesTheWaitingSpecimenAndUsesTheKnownDiseaseReminder() throws Exception {
        var original = pending("issue-348-original", "2026-12-02");
        try (Screening screening = openIssue348Screening("en", "yes")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "yes");
            assertFalse(widget(form, RadioButton.class, "tested_crcl", "yes").isShown());
            select(form, DISPOSITION, "waiting");
            Visit saved = screening.save();
            assertEquals(original.selection.revision, answer(saved, TARGET));
            assertEquals("pending", PrEPCreatinineCapture.oralReminder(GSON.fromJson(saved.getJson(), Event.class)));
            assertNull(preparedCompanion(saved));
            assertSamePending(original);
            assertIssue348OralSave(screening, "pending", "prep_known_kidney_pending",
                    "Client has known kidney disease and the creatinine result is still pending: follow up the result with the laboratory.");
            assertSamePending(original);
        }
    }

    @Test
    public void issue348SufficientCreatinineReopensAndOralSavesWithoutAReminder() throws Exception {
        try (Screening screening = openIssue348Screening("en", "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "yes");
            assertTrue(widget(form, RadioButton.class, "tested_crcl", "yes").isShown());
            select(form, "tested_crcl", "yes");
            select(form, "prep_crcl_collection_documented", "yes");
            PrEPPreferredTypeFormTest.chooseDate(form, "prep_crcl_collection_day",
                    java.time.LocalDate.parse(PrEPScreeningHivHistory.clinicDay().toString()));
            select(form, GIVEN, "yes");
            select(form, "prep_crcl_serum_unit", "umol_l");
            var reading = widget(form, EditText.class, "prep_crcl_serum_umol_l", null);
            reading.setText("2001");
            PrEPScreeningPresentationTest.settle(form);
            assertFalse(widget(form, View.class, "prep_crcl_estimated", null).isShown());
            PrEPPreferredTypeFormTest.assertRejected(form, "prep_crcl_serum_umol_l",
                    "Enter a creatinine result between 27 and 2000 µmol/L");
            reading.setText("90");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(visibleText(form, "93.48 mL/min"));
            assertFalse(widget(form, EditText.class, "prep_crcl_lab_ml_min", null).isShown());
            Visit saved = screening.save();
            assertEquals("yes", answer(saved, "tested_crcl"));
            assertEquals("yes", answer(saved, GIVEN));
            assertEquals("umol_l", answer(saved, "prep_crcl_serum_unit"));
            assertEquals("90", answer(saved, "prep_crcl_serum_umol_l"));
            var renal = PrEPCreatinineRestrictionEvidence.evaluate(visits, saved, GSON.fromJson(saved.getJson(), Event.class),
                    VisitUtils.getVisitGroups(details.getPrEPVisitDetails(saved.getVisitId())),
                    PrEPScreeningHivHistory.clinicDay());
            assertNotNull(renal.numericKidneyEvidence);
            assertEquals("93.48", renal.numericKidneyEvidence.result.displayedClearance());
            try (Screening reopened = launch(saved, "returning_client", "en")) {
                assertTrue(visibleText(reopened.form(), "93.48 mL/min"));
            }
            assertIssue348OralSave(screening, "", "", "");
        }
    }

    @Test
    public void issue348MedicinesDoNotOverrideIndependentlyVerifiedLowClearance() throws Exception {
        try (Screening screening = openIssue348Screening("en", "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "yes");
            select(form, "tested_crcl", "yes");
            select(form, "prep_crcl_collection_documented", "yes");
            PrEPPreferredTypeFormTest.chooseDate(form, "prep_crcl_collection_day",
                    java.time.LocalDate.parse(PrEPScreeningHivHistory.clinicDay().toString()));
            select(form, GIVEN, "yes");
            select(form, "prep_crcl_serum_unit", "umol_l");
            widget(form, EditText.class, "prep_crcl_serum_umol_l", null).setText("150");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(visibleText(form, "56.09 mL/min"));
            assertTrue(widget(form, ToasterLinearLayout.class, "prep_crcl_low_clearance", null).isShown());
            Visit saved = screening.save();
            assertEquals("below_60", answer(saved, "prep_crcl_exact_outcome"));
            assertEquals(java.util.Set.of(PrEPScreeningInjectableRestriction.Reason.LOW_CLEARANCE),
                    hypertensionRestrictionReadback(saved));
            var request = openIssue348Initiation(screening);
            var offered = new JSONObject(request.intent.getStringExtra(Constants.JSON_FORM_EXTRA.JSON));
            assertNoOralChoice(offered, "prep_preferred_type", "oral_prep");
            assertNoOralChoice(offered, "prep_drug_offered", "tdf_ftc");
        }
    }

    @Test
    public void issue352English() throws Exception {
        assertIssue352ReusedClearance("en", ISSUE_352_SCREENING_EN, ISSUE_352_INITIATION_EN);
    }

    @Test
    public void issue352Kiswahili() throws Exception {
        assertIssue352ReusedClearance("sw", ISSUE_352_SCREENING_SW, ISSUE_352_INITIATION_SW);
    }

    private static final String ISSUE_352_SCREENING_EN =
            "Injectable PrEP only: CrCl below 60 mL/min.";
    private static final String ISSUE_352_INITIATION_EN =
            "Injectable PrEP only: CrCl below 60 mL/min.";
    private static final String ISSUE_352_SCREENING_SW =
            "PrEP ya sindano pekee: CrCl chini ya 60 mL/min.";
    private static final String ISSUE_352_INITIATION_SW =
            "PrEP ya sindano pekee: CrCl chini ya 60 mL/min.";

    private void assertIssue352ReusedClearance(String language, String warning, String note) throws Exception {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        var prior = savedIssue349Result("issue-352-low", today.minusMonths(2), "umol_l", "150");
        try (Screening screening = openIssue348Screening(language, "no")) {
            var form = screening.form();
            widget(form, EditText.class, "client_weight", null).setText("35.0");
            select(form, "nephrotoxic_drugs", "no");
            assertTrue(visibleText(form, warning));
            select(form, "prep_crcl_clinician_requested", "no");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(visibleText(form, "47.37 mL/min"));
            assertIssue352Warning(form, "prep_crcl_last_result", "prep_crcl_reused_low_clearance", warning);
            select(form, "prep_crcl_clinician_requested", "yes");
            select(form, "tested_crcl", "yes");
            select(form, "prep_crcl_collection_documented", "yes");
            select(form, GIVEN, "no");
            PrEPScreeningPresentationTest.settle(form);
            assertFalse(visibleText(form, warning));
            select(form, GIVEN, "yes");
            select(form, "prep_crcl_serum_unit", "mg_dl");
            var raw = widget(form, EditText.class, "prep_crcl_serum_mg_dl", null);
            raw.setText("0.8");
            select(form, "prep_crcl_clinician_requested", "no");
            PrEPScreeningPresentationTest.settle(form);
            assertFalse(raw.isShown());
            assertIssue352Warning(form, "prep_crcl_last_result", "prep_crcl_reused_low_clearance", warning);
            Visit saved = screening.save();
            assertEquals("yes", answer(saved, "should_initiate"));
            assertEquals(prior.selection.revision, answer(saved, "prep_crcl_reused_result_revision"));
            assertNull(answer(saved, "prep_crcl_serum_mg_dl"));
            try (var reopened = launch(saved, "returning_client", language)) {
                assertIssue352Warning(reopened.form(), "prep_crcl_last_result", "prep_crcl_reused_low_clearance", warning);
                try (var route = openIssue352RestrictedRoute(openIssue348Initiation(reopened), note)) {
                    select(route.get(), "prep_preferred_type", "len_injection");
                    assertTrue(widget(route.get(), RadioButton.class, "prep_preferred_type", "len_injection").isChecked());
                }
            }
        }
    }

    @Test
    public void issue352FreshEnglish() throws Exception {
        assertIssue352FreshClearance("en", ISSUE_352_SCREENING_EN, ISSUE_352_INITIATION_EN,
                "This client is eligible for PrEP");
    }

    @Test
    public void issue352FreshKiswahili() throws Exception {
        assertIssue352FreshClearance("sw", ISSUE_352_SCREENING_SW, ISSUE_352_INITIATION_SW,
                "Mteja huyu anastahili kupewa PrEP.");
    }

    private void assertIssue352FreshClearance(String language, String warning, String note, String eligible)
            throws Exception {
        final String route = "prep_preferred_type";
        Visit oral;
        Visit waiting;
        try (Screening screening = openIssue348Screening(language, "no")) {
            var form = screening.form();
            widget(form, EditText.class, "client_weight", null).setText("35");
            select(form, "nephrotoxic_drugs", "no");
            select(form, "tested_crcl", "yes");
            select(form, "prep_crcl_collection_documented", "yes");
            PrEPPreferredTypeFormTest.chooseDate(form, COLLECTION_DAY,
                    java.time.LocalDate.parse(PrEPScreeningHivHistory.clinicDay().toString()));
            select(form, GIVEN, "no");
            PrEPScreeningPresentationTest.settle(form);
            assertFalse(visibleText(form, warning));
            waiting = screening.save();
            assertEquals("no", answer(waiting, GIVEN));
            try (var reopened = launch(waiting, "returning_client", language)) {
                assertFalse(visibleText(reopened.form(), warning));
                assertIssue352OralAvailable(openIssue348Initiation(reopened));
            }
        }
        try (var screening = launch(waiting, "returning_client", language)) {
            var form = screening.form();
            select(form, GIVEN, "yes");
            select(form, "prep_crcl_serum_unit", "umol_l");
            widget(form, EditText.class, "prep_crcl_serum_umol_l", null).setText("44.2");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(visibleText(form, "111.03 mL/min"));
            assertTrue(visibleText(form, eligible));
            assertFalse(visibleText(form, warning));
            screening.save();
            oral = assertIssue348OralSave(screening, "", "", "");
        }

        Visit injectable;
        try (var screening = launch(oral, "returning_client", language)) {
            var form = screening.form();
            var reading = widget(form, EditText.class, "prep_crcl_serum_umol_l", null);
            reading.setText("2001");
            PrEPScreeningPresentationTest.settle(form);
            assertFalse(visibleText(form, warning));
            reading.setText("104.4");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(visibleText(form, "47.01 mL/min"));
            assertIssue352Warning(form, "prep_crcl_estimated", "prep_crcl_low_clearance", warning);
            assertTrue(visibleText(form, eligible));
            assertFalse(visibleText(form, "kidney disease (CrCl below 60 mL/min or known)"));
            Visit low = screening.save();
            assertEquals("below_60", answer(low, "prep_crcl_exact_outcome"));
            assertEquals(answer(oral, "prep_status"), answer(low, "prep_status"));
            assertNull(answer(low, route));
            assertNull(answer(low, "prep_drug_offered"));
            assertNull(answer(low, "prep_pills_number"));
            assertTrue(details.getPrEPVisitDetails(low.getVisitId()).stream()
                    .noneMatch(row -> route.equals(row.getVisitKey())));
            var request = openIssue348Initiation(screening);
            var candidate = new JSONObject(request.intent.getStringExtra(Constants.JSON_FORM_EXTRA.JSON));
            var stale = new JSONObject(candidate.toString());
            stale.getJSONObject("step1").put("fields", new JSONArray());
            stale.getJSONObject("step2").put("fields",
                    new JSONArray().put(visitTypeObservation(route, "oral_prep").put("is_visible", true)));
            AtomicReference<PrEPVisitInteractor.SaveOutcome> outcome = new AtomicReference<>();
            draftInteractor(low).saveCard(Constants.PrEP_FOLLOWUP_FORMS.INITIATION, candidate.toString(), stale.toString(),
                    (result, visit, submission) -> outcome.set(result));
            assertEquals("Stale oral selection", PrEPVisitInteractor.SaveOutcome.INJECTABLE_ONLY, outcome.get());
            assertEquals("Incomplete route", PrEPVisitInteractor.SaveOutcome.INJECTABLE_ONLY, submitDraft(low));
            assertTrue(visits.isPrEPVisitDraft(low.getVisitId()));
            try (var initiation = openIssue352RestrictedRoute(request, note)) {
                var step = initiation.get();
                select(step, route, "len_injection");
                select(step, "prep_medicine_allergy", "no");
                select(step, "prep_drug_offered", "len");
                widget(step, EditText.class, "prep_days_supplied", null).setText("30");
                PrEPScreeningPresentationTest.settle(step);
                var dispensingDay = java.time.LocalDate.parse(PrEPScreeningHivHistory.clinicDay().toString());
                PrEPPreferredTypeFormTest.chooseDate(step, "prep_dispensing_date", dispensingDay);
                PrEPOralDispensingFormTest.chooseAppointment(step, dispensingDay.plusDays(29));
                PrEPPreferredTypeFormTest.save(step);
                screening.host.deliver(Shadow.<ShadowActivity>extract(step).getResultIntent());
                idle();
                assertNull(screening.host.error);
                assertNotEquals(low.getFormSubmissionId(), screening.submission());
                injectable = visits.getPrEPVisit(CLIENT, low.getVisitId(), screening.submission());
                assertEquals("len_injection", answer(injectable, route));
                assertEquals("len", answer(injectable, "prep_drug_offered"));
            }
        }
        try (var screening = launch(injectable, "returning_client", language)) {
            var reopened = openIssue348Initiation(screening);
            var json = new JSONObject(reopened.intent.getStringExtra(Constants.JSON_FORM_EXTRA.JSON));
            assertEquals("len_injection", getFieldJSONObject(json.getJSONObject("step2").getJSONArray("fields"), route)
                    .getString("value"));
        }
        try (var screening = launch(injectable, "returning_client", language)) {
            var form = screening.form();
            assertIssue352Warning(form, "prep_crcl_estimated", "prep_crcl_low_clearance", warning);
            widget(form, EditText.class, "prep_crcl_serum_umol_l", null).setText("81.795");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(visibleText(form, "60.00 mL/min"));
            assertFalse(visibleText(form, warning));
            Visit sufficient = screening.save();
            assertEquals("60", answer(sufficient, "prep_crcl_canonical_ml_min"));
            assertIssue352OralAvailable(openIssue348Initiation(screening));
        }
    }

    @Test
    public void issue352ReturnFromAmendedPendingInitialRestrictsContinuingInEnglish() throws Exception {
        assertIssue352ReturnedClearance("en", ISSUE_352_SCREENING_EN, ISSUE_352_INITIATION_EN);
    }

    @Test
    public void issue352ReturnFromAmendedPendingInitialRestrictsContinuingInKiswahili() throws Exception {
        assertIssue352ReturnedClearance("sw", ISSUE_352_SCREENING_SW, ISSUE_352_INITIATION_SW);
    }

    private void assertIssue352ReturnedClearance(String language, String warning, String note) throws Exception {
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        LocalDate today = PrEPScreeningHivHistory.clinicDay();
        PrEPCreatinineSpecimens.State original = processedAmendedPendingInitial(today.minusDays(30));
        db.execSQL("UPDATE ec_family_member SET dob = ? WHERE base_entity_id = ?",
                new Object[]{today.minusYears(46).toString(), CLIENT});
        String route = "prep_preferred_type";
        String drug = "prep_drug_offered";
        String reading = "prep_crcl_serum_mg_dl";
        Visit low;
        Visit draft = draft("return-exact-sample", "returning_client", obs("condoms_given", "no"),
                obs("prep_status", "continuing"), obs("prep_status_not_discontinued", "continuing"),
                obs(route, "oral_prep"), obs(drug, "tdf_ftc"), obs("prep_pills_number", "30"),
                obs("prep_days_supplied", "30"), obs("prep_dispensing_date", today.toString("dd-MM-yyyy")));
        try (Screening screening = launch(draft, "returning_client", language)) {
            var form = screening.form();
            answerRenalPrerequisites(form);
            finishEligibleAnswers(form);
            widget(form, EditText.class, "client_weight", null).setText("65");
            select(form, DISPOSITION, "waiting");
            PrEPScreeningPresentationTest.settle(form);
            assertFalse(visibleText(form, warning));
            select(form, DISPOSITION, "returned");
            select(form, "prep_crcl_serum_unit", "mg_dl");
            widget(form, EditText.class, reading, null).setText("1.7");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(visibleText(form, "49.92 mL/min"));
            assertIssue352Warning(form, "prep_crcl_estimated", "prep_crcl_low_clearance", warning);
            low = screening.save();
        }
        assertEquals("below_60", answer(low, "prep_crcl_exact_outcome"));
        assertEquals(original.selection.revision, answer(low, TARGET));
        assertEquals(today.minusDays(30).toString("dd-MM-yyyy"), answer(low, COLLECTION_DAY));
        assertNull(answer(low, route));
        assertNull(answer(low, drug));
        assertNull(answer(low, "prep_pills_number"));
        assertNull(answer(low, "prep_days_supplied"));
        assertNull(answer(low, "prep_dispensing_date"));
        assertSamePending(original);
        try (Screening screening = launch(low, "returning_client", language)) {
            assertEquals("1.7", widget(screening.form(), EditText.class, reading, null).getText().toString());
            assertIssue352Warning(screening.form(), "prep_crcl_estimated", "prep_crcl_low_clearance", warning);
            var request = openIssue348Initiation(screening);
            var prepared = new JSONObject(request.intent.getStringExtra(Constants.JSON_FORM_EXTRA.JSON));
            mountContinuingChoice(request, false, note);

            var forged = new JSONObject(prepared.toString());
            forged.getJSONObject("step1").put("fields", new JSONArray());
            forged.getJSONObject("step2").put("fields", new JSONArray()
                    .put(visitTypeObservation(route, "oral_prep").put("is_visible", true))
                    .put(visitTypeObservation(drug, "tdf_ftc").put("is_visible", true)));
            var saveOutcome = new AtomicReference<PrEPVisitInteractor.SaveOutcome>();
            draftInteractor(low).saveCard(Constants.PrEP_FOLLOWUP_FORMS.INITIATION, prepared.toString(), forged.toString(),
                    (outcome, id, submission) -> saveOutcome.set(outcome));
            assertEquals(PrEPVisitInteractor.SaveOutcome.INJECTABLE_ONLY, saveOutcome.get());

            var stale = new JSONObject(low.getJson());
            Event staleEvent = GSON.fromJson(stale.toString(), Event.class);
            staleEvent.addObs(obs(route, "oral_prep"));
            staleEvent.addObs(obs(drug, "tdf_ftc"));
            Visit unsafe = replaceScreeningSnapshots(low,
                    new JSONObject(GSON.toJson(staleEvent)).put("eventDate", stale.getString("eventDate")));
            assertEquals(PrEPVisitInteractor.SaveOutcome.INJECTABLE_ONLY, submitDraft(unsafe));
            assertTrue(visits.isPrEPVisitDraft(low.getVisitId()));
            replaceScreeningSnapshots(low, stale);
        }

        try (Screening screening = launch(low, "returning_client", language)) {
            widget(screening.form(), EditText.class, reading, null).setText("0.9");
            PrEPScreeningPresentationTest.settle(screening.form());
            assertTrue(visibleText(screening.form(), "94.29 mL/min"));
            assertFalse(visibleText(screening.form(), warning));
            Visit recovered = screening.save();
            assertEquals(original.selection.revision, answer(recovered, TARGET));
            assertEquals("at_least_60", answer(recovered, "prep_crcl_exact_outcome"));
            mountContinuingChoice(openIssue348Initiation(screening), true, note);
            assertSamePending(original);
            applyAndReplay(recovered);
            markProcessed(recovered);
            assertTrue(PrEPCreatinineSpecimens.pending(db, CLIENT).isEmpty());
            var recorded = latest(original);
            assertEquals(original.selection.specimenId, recorded.selection.specimenId);
            assertEquals(original.collectionDay, recorded.collectionDay);
            var measurement = PrEPCreatinineRestrictionEvidence.selectedHistory(visits, CLIENT,
                    recovered.getVisitId(), recovered.getFormSubmissionId(), recovered.getDate().getTime());
            assertNotNull(measurement);
            assertEquals("0.9 mg/dL", measurement.result.serumReading());
            assertEquals(today.minusDays(30), measurement.resultDay);
            assertEquals(1, count("ec_prep_hepatitis_and_crcl_test_results"));
        }
    }

    private static void mountContinuingChoice(ShadowActivity.IntentForResult request, boolean oral, String note)
            throws Exception {
        var controller = Robolectric.buildActivity(KvpJsonWizardFormActivity.class, request.intent);
        controller.get().setTheme(R.style.HFTheme_NoActionBar);
        try (var mounted = controller.setup()) {
            var form = mounted.get();
            select(form, "prep_status_not_discontinued", "continuing");
            PrEPScreeningPresentationTest.settle(form);
            String originalDate = "original_prep_initiation_date_for_continuing_clients";
            if (widget(form, EditText.class, originalDate, null).isShown()) {
                PrEPPreferredTypeFormTest.chooseDate(form, originalDate,
                        java.time.LocalDate.parse(PrEPScreeningHivHistory.clinicDay().minusDays(30).toString()));
            }
            PrEPPreferredTypeFormTest.next(form);
            var step2 = form.getmJSONObject().getJSONObject("step2").getJSONArray("fields");
            var routeOptions = getFieldJSONObject(step2, "prep_preferred_type").getJSONArray("options");
            var drugOptions = getFieldJSONObject(step2, "prep_drug_offered").getJSONArray("options");
            assertNotNull(getFieldJSONObject(routeOptions, "other"));
            assertNotNull(getFieldJSONObject(drugOptions, "other_drugs"));
            assertEquals("Continuing Oral option", oral, getFieldJSONObject(routeOptions, "oral_prep") != null);
            assertEquals("Continuing TDF/FTC option", oral, getFieldJSONObject(drugOptions, "tdf_ftc") != null);
            assertTrue(widget(form, RadioButton.class, "prep_preferred_type", "len_injection").isShown());
            if (oral) {
                select(form, "prep_preferred_type", "oral_prep");
                select(form, "prep_medicine_allergy", "no");
                assertTrue(widget(form, RadioButton.class, "prep_drug_offered", "tdf_ftc").isShown());
            } else {
                assertIssue352Warning(form, "prep_preferred_type", "prep_crcl_initiation_low_clearance", note);
            }
        }
    }

    private PrEPCreatinineSpecimens.State processedAmendedPendingInitial(LocalDate day) throws Exception {
        var clinic = org.joda.time.DateTimeZone.forID("Africa/Dar_es_Salaam");
        long service = day.toDateTimeAtStartOfDay(clinic).plusHours(10).getMillis();
        var original = pending("original-pending-initial", day.toString(), Instant.ofEpochMilli(service).toString());
        var selected = original.selection;
        Visit prior = visits.getPrEPVisit(CLIENT, selected.sourceVisitId, selected.sourceSubmissionId);
        Event initial = GSON.fromJson(prior.getJson(), Event.class);
        initial.addObs(obs("visit_type", "new_client"));
        initial.addObs(obs("prep_status", "initiated"));
        initial.addObs(obs("hypertension_screening", "screened"));
        String wire = historyFixtureJson(initial, service);
        db.execSQL("UPDATE event SET json = ? WHERE formSubmissionId = ?", new Object[]{wire, selected.sourceSubmissionId});
        PrEPVisitRevisions.linkReplacement(initial, selected.sourceSubmissionId);
        initial.setFormSubmissionId("processed-bp-amendment");
        initial.getObs().removeIf(obs -> "hypertension_screening".equals(obs.getFormSubmissionField()));
        initial.addObs(obs("hypertension_screening", "not_screened"));
        Visit replacement = NCUtil.eventToVisit(initial, selected.sourceVisitId);
        replacement.setCreatedAt(prior.getCreatedAt());
        replacement.setJson(historyFixtureJson(initial, service));
        replacement.setPreProcessedJson(replacement.getJson());
        PrEPVisitRevisions.replace(visits, prior, replacement);
        db.execSQL("UPDATE visits SET processed = 1, pre_processed = '' WHERE visit_id = ?",
                new Object[]{selected.sourceVisitId});
        db.execSQL("INSERT INTO ec_prep_followup (base_entity_id, entity_id, prep_status, kvp_visit_date)"
                        + " VALUES (?, ?, 'initiated', ?)",
                new Object[]{replacement.getFormSubmissionId(), CLIENT, day.toString("dd-MM-yyyy")});
        return original;
    }

    @Test
    public void issue352StaleLowDoesNotRestrictOral() throws Exception {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        savedIssue349Result("issue-352-stale-low", today.minusMonths(13), "umol_l", "150");
        try (Screening screening = openIssue348Screening("sw", "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "no");
            select(form, "tested_crcl", "no");
            PrEPScreeningPresentationTest.settle(form);
            assertFalse(visibleText(form, ISSUE_352_SCREENING_SW));
            assertFalse(widget(form, RadioButton.class, "prep_crcl_clinician_requested", "no").isShown());
            Visit saved = screening.save();
            assertNull(answer(saved, "prep_crcl_reused_result_revision"));
            assertIssue352OralAvailable(openIssue348Initiation(screening));
        }
    }

    private static void assertIssue352OralAvailable(ShadowActivity.IntentForResult request) throws Exception {
        var opened = new JSONObject(request.intent.getStringExtra(Constants.JSON_FORM_EXTRA.JSON));
        var fields = opened.getJSONObject("step2").getJSONArray("fields");
        var route = getFieldJSONObject(fields, "prep_preferred_type");
        assertNotNull(getFieldJSONObject(route.getJSONArray("options"), "oral_prep"));
        assertNotEquals("oral_prep", route.optString("value"));
        assertFalse(opened.getJSONObject("global").getBoolean("prep_crcl_initiation_low_clearance"));
    }

    private static ActivityController<KvpJsonWizardFormActivity> openIssue352RestrictedRoute(
            ShadowActivity.IntentForResult request, String note) throws Exception {
        var opened = new JSONObject(request.intent.getStringExtra(Constants.JSON_FORM_EXTRA.JSON));
        var fields = opened.getJSONObject("step2").getJSONArray("fields");
        var route = getFieldJSONObject(fields, "prep_preferred_type");
        var options = route.getJSONArray("options");
        assertEquals(2, options.length());
        assertEquals("len_injection", options.getJSONObject(0).getString("key"));
        assertEquals("other", options.getJSONObject(1).getString("key"));
        var controller = Robolectric.buildActivity(KvpJsonWizardFormActivity.class, request.intent);
        controller.get().setTheme(R.style.HFTheme_NoActionBar);
        controller.setup();
        try {
            var form = controller.get();
            selectRestart(form);
            PrEPScreeningPresentationTest.settle(form);
            var priorDate = "original_prep_initiation_date_for_continuing_clients";
            var date = widget(form, EditText.class, priorDate, null);
            if (date.isShown() && date.getText().length() == 0) {
                PrEPPreferredTypeFormTest.chooseDate(form, priorDate, java.time.LocalDate.now().minusMonths(1));
            }
            PrEPPreferredTypeFormTest.next(form);
            assertIssue352Warning(form, "prep_preferred_type", "prep_crcl_initiation_low_clearance", note);
            var injectable = widget(form, RadioButton.class, "prep_preferred_type", "len_injection");
            assertTrue(injectable.isShown());
            assertFalse(injectable.isChecked());
            return controller;
        } catch (Exception | AssertionError failure) {
            controller.close();
            throw failure;
        }
    }

    private static void assertIssue352Warning(KvpJsonWizardFormActivity form, String anchor, String key, String text)
            throws Exception {
        var note = widget(form, ToasterLinearLayout.class, key, null);
        assertTrue(note.isShown());
        var panel = note.findViewById(com.vijay.jsonwizard.R.id.toaster_notes_layout);
        var icon = (ImageView) note.findViewById(com.vijay.jsonwizard.R.id.toaster_notes_image);
        assertEquals(com.vijay.jsonwizard.R.drawable.toaster_notes_warning,
                Shadows.shadowOf(panel.getBackground()).getCreatedFromResId());
        assertEquals(com.vijay.jsonwizard.R.drawable.ic_icon_warning,
                Shadows.shadowOf(icon.getDrawable()).getCreatedFromResId());
        assertTrue(visibleText(form, text));
        String step = "prep_preferred_type".equals(anchor) ? "step2" : "step1";
        var fields = form.getmJSONObject().getJSONObject(step).getJSONArray("fields");
        for (int index = 1; index < fields.length(); index++) {
            if (key.equals(fields.getJSONObject(index).getString("key"))) {
                assertEquals(anchor, fields.getJSONObject(index - 1).getString("key"));
                return;
            }
        }
        throw new AssertionError("Warning missing from " + step);
    }

    @Test
    public void issue351OrdinaryCollectionDateEnglish() throws Exception {
        assertIssue351CollectionDate("en", false, FUTURE_COLLECTION_EN);
    }

    @Test
    public void issue351OrdinaryCollectionDateKiswahili() throws Exception {
        assertIssue351CollectionDate("sw", false, FUTURE_COLLECTION_SW);
    }

    @Test
    public void issue351ClinicianYesCollectionDateEnglish() throws Exception {
        assertIssue351CollectionDate("en", true, FUTURE_COLLECTION_EN);
    }

    @Test
    public void issue351ClinicianYesCollectionDateKiswahili() throws Exception {
        assertIssue351CollectionDate("sw", true, FUTURE_COLLECTION_SW);
    }

    private void assertIssue351CollectionDate(String language, boolean recent, String futureError) throws Exception {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        LocalDate yesterday = today.minusDays(1);
        String tomorrow = today.plusDays(1).toString("dd-MM-yyyy");
        if (recent) {
            savedIssue349Result("prior-for-351", today.minusMonths(2), "umol_l", "110");
        }
        Visit saved;
        LocalDate collectionDay = "en".equals(language) ? today : yesterday;
        try (Screening screening = openIssue348Screening(language, "no")) {
            var form = screening.form();
            enterIssue351Capture(form, recent);
            var date = widget(form, EditText.class, COLLECTION_DAY, null);
            assertTrue(date.isShown());
            date.performClick();
            idle();
            var dialog = (DatePickerDialog) form.getFragmentManager().findFragmentByTag("DatePickerFactory");
            assertNotNull(dialog);
            var zone = org.joda.time.DateTimeZone.forTimeZone(TimeZone.getDefault());
            assertEquals(today, new LocalDate(dialog.getDatePicker().getMaxDate(), zone));
            dialog.dismiss();
            idle();

            PrEPPreferredTypeFormTest.chooseDate(form, COLLECTION_DAY, java.time.LocalDate.parse(today.toString()));
            assertEquals(today.toString("dd-MM-yyyy"), date.getText().toString());
            PrEPPreferredTypeFormTest.chooseDate(form, COLLECTION_DAY, java.time.LocalDate.parse(yesterday.toString()));
            assertEquals(yesterday.toString("dd-MM-yyyy"), date.getText().toString());
            long changes = totalChanges();
            date.setText(tomorrow);
            PrEPPreferredTypeFormTest.assertRejected(form, COLLECTION_DAY, futureError);
            assertEquals(futureError, date.getError().toString());
            date.setText(yesterday.toString("dd-MM-yyyy"));
            date.setTag(com.vijay.jsonwizard.R.id.locale_independent_value, tomorrow);
            PrEPPreferredTypeFormTest.assertRejected(form, COLLECTION_DAY, futureError);
            assertEquals(futureError, date.getError().toString());
            assertEquals(changes, totalChanges());

            PrEPPreferredTypeFormTest.chooseDate(form, COLLECTION_DAY,
                    java.time.LocalDate.parse(collectionDay.toString()));
            saved = screening.save();
            assertEquals(collectionDay.toString("dd-MM-yyyy"), answer(saved, COLLECTION_DAY));
            assertNull(answer(saved, RESULT_DATE));
        }
        try (Screening reopened = launch(saved, "returning_client", language)) {
            assertEquals(collectionDay.toString("dd-MM-yyyy"),
                    widget(reopened.form(), EditText.class, COLLECTION_DAY, null).getText().toString());
            assertNull(getFieldJSONObject(reopened.form().getmJSONObject().getJSONObject("step1").getJSONArray("fields"), RESULT_DATE));
        }
    }

    @Test
    public void issue351SaveKeepsTheOpenedVisitDayAcrossClinicMidnight() throws Exception {
        TimeZone original = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try {
            clock("2026-12-03T20:59:00Z");
            try (Screening screening = openIssue348ScreeningAtCurrentClock("en", "no")) {
                var form = screening.form();
                enterIssue351Capture(form, false);
                clock("2026-12-03T21:01:00Z");
                assertEquals(new LocalDate(2026, 12, 4), PrEPScreeningHivHistory.clinicDay());
                widget(form, EditText.class, COLLECTION_DAY, null).setText("04-12-2026");
                PrEPPreferredTypeFormTest.assertRejected(form, COLLECTION_DAY, FUTURE_COLLECTION_EN);
                PrEPPreferredTypeFormTest.chooseDate(form, COLLECTION_DAY, java.time.LocalDate.parse("2026-12-03"));
                assertEquals("03-12-2026", answer(screening.save(), COLLECTION_DAY));
            }
        } finally {
            TimeZone.setDefault(original);
        }
    }

    private static void enterIssue351Capture(KvpJsonWizardFormActivity form, boolean recent) throws Exception {
        select(form, "nephrotoxic_drugs", "no");
        if (recent) {
            select(form, "prep_crcl_clinician_requested", "yes");
        }
        select(form, "tested_crcl", "yes");
        select(form, "prep_crcl_collection_documented", "yes");
        select(form, GIVEN, "yes");
        select(form, "prep_crcl_serum_unit", "mg_dl");
        widget(form, EditText.class, "prep_crcl_serum_mg_dl", null).setText("0.9");
        PrEPScreeningPresentationTest.settle(form);
    }

    @Test
    public void issue392UnchangedFollowUpWithMedicinesAndWaitingSpecimenKeepsAllTiles() throws Exception {
        checkHistoryTiles("returning_client", true, "yes", false);
    }

    @Test
    public void issue392UnchangedInitialWithMedicinesKeepsAllTiles() throws Exception {
        checkHistoryTiles("new_client", false, "yes", false);
    }

    @Test
    public void issue392WaitingRestoresDocumentedDateWithoutMedicines() throws Exception {
        checkHistoryTiles("returning_client", true, "no", false);
    }

    @Test
    public void issue392ActualSymptomChangeStillRemovesInitiation() throws Exception {
        checkHistoryTiles("returning_client", false, "yes", true);
    }

    private void checkHistoryTiles(String type, boolean waiting, String medicines, boolean editSymptoms) throws Exception {
        if (waiting) {
            pending("original-pending", "2026-12-02");
        }
        Visit saved;
        try (Screening screening = launch(draft("saved-" + type, type, obs("prep_status", "initiated"),
                obs("condoms_given", "no"), obs("services_and_referral", "none")), type, "en")) {
            var form = screening.form();
            select(form, "diabetes_screening", "not_screened");
            select(form, "hypertension_screening", "not_screened");
            finishEligibleAnswers(form);
            select(form, "prep_known_kidney_disease", "no");
            select(form, "nephrotoxic_drugs", medicines);
            if (waiting) {
                select(form, DISPOSITION, "waiting");
            } else {
                select(form, "tested_crcl", "no");
            }
            PrEPScreeningPresentationTest.settle(form);
            select(form, "acute_hiv", "no");
            saved = screening.save();
        }
        markProcessed(saved);
        try (Screening history = launch(saved, type, "en", true, true)) {
            var host = history.host;
            var actions = host.tiles();
            assertCompletedTiles(host);
            if (waiting) {
                assertTrue(widget(history.form(), RadioButton.class, "tested_crcl", "yes").isChecked());
                assertTrue(widget(history.form(), RadioButton.class, GIVEN, "no").isChecked());
                assertTrue(widget(history.form(), RadioButton.class, "prep_crcl_collection_documented", "yes").isChecked());
                assertEquals("02-12-2026", widget(history.form(), EditText.class, COLLECTION_DAY, null).getText().toString());
            }
            if (editSymptoms) {
                select(history.form(), "acute_hiv", "yes");
                PrEPScreeningPresentationTest.settle(history.form());
            }
            history.returnResult();
            assertNull(host.error);
            var screening = actions.get(host.getString(R.string.prep_screening));
            assertEquals(editSymptoms ? "no" : "yes",
                    field(new JSONObject(screening.getJsonPayload()), "should_initiate").getString("value"));
            if (editSymptoms) {
                assertEquals(BaseKvpVisitAction.Status.PARTIALLY_COMPLETED, screening.getActionStatus());
                assertFalse(actions.containsKey(host.getString(R.string.prep_initiation)));
            } else {
                assertCompletedTiles(host);
            }
            assertEquals(saved.getJson(),
                    visits.getPrEPVisit(CLIENT, saved.getVisitId(), saved.getFormSubmissionId()).getJson());
        }
    }

    private static void assertCompletedTiles(ScreeningHostActivity host) {
        for (int title : List.of(R.string.prep_visit_type, R.string.prep_screening,
                R.string.prep_initiation, R.string.other_services)) {
            var tile = host.tiles().get(host.getString(title));
            assertNotNull(host.getString(title), tile);
            assertEquals(host.getString(title), BaseKvpVisitAction.Status.COMPLETED, tile.getActionStatus());
        }
    }

    @Test
    public void issue392ExistingProfileWaitDoesNotRequireAnotherKidneyScreening() throws Exception {
        existingWaitWithOlderResult(false);
    }

    @Test
    public void issue392ExistingLinkedWaitDoesNotRequestAnotherSpecimen() throws Exception {
        existingWaitWithOlderResult(true);
    }

    private void existingWaitWithOlderResult(boolean linked) throws Exception {
        savedIssue349Result("prior-low", LocalDate.parse("2026-10-17"), "mg_dl", "1.65");
        var prior = pending("earlier-wait", "2028-06-12", "2028-06-12T10:15:00Z");
        if (!linked) {
            // Imported Profile rows can occupy the pending slot without a local revision.
            db.execSQL("DELETE FROM prep_creatinine_specimen_revision WHERE revision = ?",
                    new Object[]{prior.selection.revision});
        }
        clock("2028-06-15T10:15:00Z");
        Visit saved;
        try (Screening screening = launch(draft("existing-wait", "returning_client", obs("prep_status", "continuing"),
                obs("condoms_given", "no"), obs("services_and_referral", "none")), "returning_client", "en")) {
            var form = screening.form();
            select(form, "diabetes_screening", "not_screened");
            select(form, "hypertension_screening", "not_screened");
            finishEligibleAnswers(form);
            select(form, "prep_known_kidney_disease", "no");
            select(form, "nephrotoxic_drugs", "no");
            assertTrue(visibleText(form, "A creatinine specimen is awaiting results."));
            if (linked) {
                select(form, DISPOSITION, "waiting");
            }
            select(form, "acute_hiv", "no");
            saved = screening.save();
        }
        markProcessed(saved);
        int revisions = count("prep_creatinine_specimen_revision");
        try (Screening history = launch(saved, "returning_client", "en", true, true)) {
            var form = history.form();
            if (!linked) {
                assertFalse("Unexpected Kidney screening", widget(form, RadioButton.class, "tested_crcl", "yes").isShown());
                assertTrue(visibleText(form, "A creatinine specimen is awaiting results."));
            }
            assertFalse("Stale reminder", visibleText(form, "The last creatinine result is too old."));
            history.returnResult();
            assertNull(history.host.error);
            assertCompletedTiles(history.host);
            assertEquals(saved.getJson(), visits.getPrEPVisit(CLIENT, saved.getVisitId(), saved.getFormSubmissionId()).getJson());
            assertEquals(revisions, count("prep_creatinine_specimen_revision"));
        }
    }

    @Test
    public void issue392LaterProfileWaitDoesNotHideEarlierKidneyQuestion() throws Exception {
        savedIssue349Result("prior-low", LocalDate.parse("2026-10-17"), "mg_dl", "1.65");
        clock("2028-06-15T10:15:00Z");
        Visit original = draft("before-wait", "returning_client", obs("prep_known_kidney_disease", "no"),
                obs("nephrotoxic_drugs", "no"), obs("client_weight", "60"),
                obs("diabetes_screening", "not_screened"), obs("hypertension_screening", "not_screened"));
        markProcessed(original);
        pending("later-wait", "2028-06-16", "2028-06-16T10:15:00Z");
        clock("2028-06-17T10:15:00Z");
        try (Screening history = launch(original, "returning_client", "en", true)) {
            var form = history.form();
            assertTrue(visibleText(form, "The last creatinine result is too old."));
            assertTrue(widget(form, RadioButton.class, "tested_crcl", "yes").isShown());
            assertFalse(visibleText(form, "A creatinine specimen is awaiting results."));
        }
    }

    @Test
    public void issue392WaitingNeverBorrowsAnotherSpecimensDate() throws Exception {
        pending("unrelated", "2026-12-02");
        Visit original = draft("missing-link", "returning_client", obs("prep_known_kidney_disease", "no"),
                obs("nephrotoxic_drugs", "no"), obs("tested_crcl", "yes"), obs(GIVEN, "no"),
                obs(DISPOSITION, "waiting"), obs(TARGET, "missing-revision"), obs(COLLECTION_DAY, "02-12-2026"),
                obs("client_weight", "61"), obs("diabetes_screening", "not_screened"),
                obs("hypertension_screening", "not_screened"));
        markProcessed(original);
        try (Screening history = launch(original, "returning_client", "en", true)) {
            var form = history.form();
            assertFalse(widget(form, RadioButton.class, "prep_crcl_collection_documented", "yes").isChecked());
            assertFalse(widget(form, EditText.class, COLLECTION_DAY, null).isShown());
        }
    }

    @Test
    public void issue392NotScreenedWithKidneyMedicines() throws Exception {
        Visit original = draft("history-medicines", "returning_client", obs("prep_known_kidney_disease", "no"),
                obs("nephrotoxic_drugs", "yes"), obs("tested_crcl", "no"), obs("client_weight", "61"),
                obs("diabetes_screening", "not_screened"), obs("hypertension_screening", "not_screened"));
        markProcessed(original);
        try (Screening screening = launch(original, "returning_client", "en", true)) {
            var form = screening.form();
            assertTrue(widget(form, RadioButton.class, "tested_crcl", "no").isChecked());
            assertTrue(widget(form, RadioButton.class, "nephrotoxic_drugs", "yes").isChecked());
            assertTrue(visibleText(form, "medicines that affect the kidneys"));
        }
    }

    @Test
    public void issue392HistoryRestoresAndRecalculatesSerum() throws Exception {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        var state = savedIssue349Result("history-low", today.minusDays(2), "umol_l", "150",
                obs("diabetes_screening", "not_screened"), obs("hypertension_screening", "not_screened"),
                obs("prep_known_kidney_disease", "yes"), obs("nephrotoxic_drugs", "no"));
        clock(Instant.now().toString());
        Visit visit = visits.getPrEPVisit(CLIENT, "history-low", state.selection.sourceSubmissionId);
        try (Screening screening = launch(visit, "returning_client", "en", true)) {
            var form = screening.form();
            var reading = widget(form, EditText.class, "prep_crcl_serum_umol_l", null);
            PrEPScreeningPresentationTest.settle(form);
            for (String key : List.of("prep_known_kidney_disease", "tested_crcl", GIVEN, "prep_crcl_serum_unit")) {
                var option = widget(form, RadioButton.class, key, key.endsWith("unit") ? "umol_l" : "yes");
                assertTrue(key + " visible", option.isShown());
                assertTrue(key + " selected", option.isChecked());
            }
            assertTrue("Serum reading", reading.isShown());
            assertEquals("150", reading.getText().toString());
            assertTrue("Original CrCl", visibleText(form, "47.37 mL/min"));
            assertTrue("Low warning", visibleText(form, ISSUE_352_SCREENING_EN));
            reading.setText("80");
            PrEPScreeningPresentationTest.settle(form);
            assertFalse("Cleared warning", visibleText(form, ISSUE_352_SCREENING_EN));
            assertTrue("Corrected CrCl", visibleText(form, "88.82 mL/min"));
        }
    }

    @Test
    public void issue349ResultWithoutSeparateDateUsesCollectionDay() throws Exception {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        savedResult("without-result-date", today.minusMonths(6), today.minusDays(1), false, "umol_l", "150");
        try (Screening screening = openIssue348Screening("en", "no")) {
            assertTrue(visibleText(screening.form(), "47.37 mL/min on " + today.minusMonths(6).toString("dd-MM-yyyy")));
        }
    }

    @Test
    public void issue349RecentLowResultSurvivesScreeningSaveAndReopenWithoutCopyingItsInputs() throws Exception {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        savedIssue349Result("older-high", today.minusMonths(3), "mg_dl", "0.8");
        var low = savedIssue349Result("latest-low", today.minusMonths(2), "umol_l", "150");
        String priorObservation = readFixtureEvent(low.selection.sourceSubmissionId);
        try (Screening screening = openIssue348Screening("en", "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "no");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(visibleText(form, "Last creatinine result: CrCl 47.37 mL/min on "
                    + today.minusMonths(2).toString("dd-MM-yyyy")));
            assertFalse(widget(form, RadioButton.class, "tested_crcl", "yes").isShown());
            select(form, "prep_crcl_clinician_requested", "yes");
            select(form, "tested_crcl", "yes");
            select(form, "prep_crcl_collection_documented", "yes");
            var collectionDate = widget(form, EditText.class, COLLECTION_DAY, null);
            assertTrue(collectionDate.isShown());
            String tomorrow = today.plusDays(1).toString("dd-MM-yyyy");
            collectionDate.setText(tomorrow);
            collectionDate.setTag(com.vijay.jsonwizard.R.id.locale_independent_value, tomorrow);
            select(form, GIVEN, "yes");
            select(form, "prep_crcl_serum_unit", "mg_dl");
            widget(form, EditText.class, "prep_crcl_serum_mg_dl", null).setText("1.7");
            select(form, "prep_crcl_clinician_requested", "no");
            PrEPScreeningPresentationTest.settle(form);
            assertFalse(widget(form, EditText.class, "prep_crcl_collection_day", null).isShown());
            assertFalse(widget(form, EditText.class, "prep_crcl_serum_mg_dl", null).isShown());
            Visit saved = screening.save();
            assertEquals("no", answer(saved, "prep_crcl_clinician_requested"));
            assertEquals(low.selection.revision, answer(saved, "prep_crcl_reused_result_revision"));
            assertNull(answer(saved, "prep_crcl_serum_mg_dl"));
            assertNull(answer(saved, COLLECTION_DAY));
            assertNull(answer(saved, "prep_crcl_documented_specimen"));
            assertNull(answer(saved, "tested_crcl"));
            assertEquals(2, PrEPCreatinineSpecimens.results(db, CLIENT).size());
            assertEquals(priorObservation, readFixtureEvent(low.selection.sourceSubmissionId));

            try (Screening reopened = launch(saved, "returning_client", "sw")) {
                PrEPScreeningPresentationTest.settle(reopened.form());
                assertTrue(visibleText(reopened.form(), "Majibu ya mwisho ya creatinine: CrCl 47.37 mL/min tarehe "
                        + today.minusMonths(2).toString("dd-MM-yyyy")));
                assertTrue(widget(reopened.form(), RadioButton.class, "prep_crcl_clinician_requested", "no").isChecked());
            }
            var request = openIssue348Initiation(screening);
            var offered = new JSONObject(request.intent.getStringExtra(Constants.JSON_FORM_EXTRA.JSON));
            assertNoOralChoice(offered, "prep_preferred_type", "oral_prep");
            assertNoOralChoice(offered, "prep_drug_offered", "tdf_ftc");
        }
    }

    @Test
    public void issue349DiabetesAnswerChangesTheWindowAndAllowsOralWithTheStaleReminder() throws Exception {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        savedIssue349Result("seven-month-result", today.minusMonths(7), "mg_dl", "0.8");
        try (Screening screening = openIssue348Screening("sw", "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "no");
            assertTrue(widget(form, RadioButton.class, "prep_crcl_clinician_requested", "no").isShown());
            select(form, "prep_crcl_clinician_requested", "no");
            select(form, "diabetes_screening", "screened");
            widget(form, EditText.class, "diabetes_glucose_screened", null).setText("12");
            PrEPScreeningPresentationTest.settle(form);
            assertFalse(widget(form, RadioButton.class, "prep_crcl_clinician_requested", "no").isShown());
            assertTrue(widget(form, RadioButton.class, "tested_crcl", "no").isShown());
            select(form, "diabetes_screening", "already_has_diabetes");
            PrEPScreeningPresentationTest.settle(form);
            assertFalse(widget(form, RadioButton.class, "prep_crcl_clinician_requested", "no").isShown());
            assertTrue(visibleText(form, "Mteja ana kisukari na majibu ya mwisho ya creatinine ni ya zamani: "
                    + "pima serum creatinine kabla ya kumpa PrEP ya vidonge."));
            select(form, "diabetes_treatment_known", "started");
            select(form, "hypertension_screening", "not_screened");
            select(form, "tested_crcl", "no");
            Visit saved = screening.save();
            assertNull(answer(saved, "prep_crcl_reused_result_revision"));
            assertNull(answer(saved, "prep_crcl_clinician_requested"));
            assertEquals("no", answer(saved, "tested_crcl"));
            assertIssue348OralSave(screening, "diabetes_stale", "prep_crcl_diabetes_stale",
                    "Mteja ana kisukari na majibu ya mwisho ya creatinine ni ya zamani: pima serum creatinine kabla ya kumpa PrEP ya vidonge.");
        }
    }

    @Test
    public void issue349ClinicianYesSavesAndReopensTheNewSpecimenWithCollectionDate() throws Exception {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        savedIssue349Result("prior-for-new-capture", today.minusMonths(2), "umol_l", "110");
        try (Screening screening = openIssue348Screening("en", "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "no");
            select(form, "prep_crcl_clinician_requested", "yes");
            select(form, "tested_crcl", "yes");
            select(form, "prep_crcl_collection_documented", "yes");
            PrEPPreferredTypeFormTest.chooseDate(form, "prep_crcl_collection_day",
                    java.time.LocalDate.parse(today.minusDays(1).toString()));
            select(form, GIVEN, "yes");
            select(form, "prep_crcl_serum_unit", "mg_dl");
            widget(form, EditText.class, "prep_crcl_serum_mg_dl", null).setText("0.9");
            PrEPScreeningPresentationTest.settle(form);
            Visit saved = screening.save();
            assertEquals("yes", answer(saved, "prep_crcl_clinician_requested"));
            assertEquals("yes", answer(saved, "tested_crcl"));
            assertEquals("mg_dl", answer(saved, "prep_crcl_serum_unit"));
            assertEquals("0.9", answer(saved, "prep_crcl_serum_mg_dl"));
            assertNull(answer(saved, RESULT_DATE));
            assertEquals(today.minusDays(1).toString("dd-MM-yyyy"), answer(saved, "prep_crcl_collection_day"));
            assertNull(answer(saved, "prep_crcl_reused_result_revision"));
            try (Screening reopened = launch(saved, "returning_client", "sw")) {
                PrEPScreeningPresentationTest.settle(reopened.form());
                assertTrue(widget(reopened.form(), RadioButton.class, "prep_crcl_clinician_requested", "yes").isChecked());
                assertNull(getFieldJSONObject(reopened.form().getmJSONObject().getJSONObject("step1").getJSONArray("fields"), RESULT_DATE));
            }
        }
    }

    @Test
    public void issue349PriorDiabetesStaleWithOneNewWaitingSpecimenKeepsOral() throws Exception {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        savedIssue349Result("prior-diabetes-result", today.minusMonths(7), "umol_l", "95",
                obs("diabetes_screening", "already_has_diabetes"), obs("diabetes_treatment", "started"));
        try (Screening screening = openIssue348Screening("en", "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "no");
            assertFalse(widget(form, RadioButton.class, "prep_crcl_clinician_requested", "yes").isShown());
            assertTrue(visibleText(form, "Client has diabetes and the last creatinine result is too old: "
                    + "check serum creatinine before giving oral PrEP."));
            select(form, "tested_crcl", "yes");
            select(form, "prep_crcl_collection_documented", "yes");
            PrEPPreferredTypeFormTest.chooseDate(form, "prep_crcl_collection_day",
                    java.time.LocalDate.parse(today.toString()));
            select(form, GIVEN, "no");
            Visit saved = screening.save();
            assertEquals("no", answer(saved, GIVEN));
            assertNull(answer(saved, "prep_crcl_reused_result_revision"));
            assertIssue348OralSave(screening, "diabetes_pending", "prep_crcl_diabetes_pending",
                    "Client has diabetes and the creatinine result is still pending: follow up the result with the laboratory.");
        }
    }

    @Test
    public void issue349RecentPriorResultDoesNotRemoveTheExactWaitingSpecimenQuestion() throws Exception {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        var result = savedIssue349Result("prior-with-pending", today.minusMonths(2), "mg_dl", "1");
        var waiting = pending("independent-wait", today.minusDays(1).toString(),
                today.minusDays(1) + "T11:00:00Z");
        try (Screening screening = openIssue348Screening("sw", "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "no");
            select(form, "prep_crcl_clinician_requested", "no");
            assertTrue(widget(form, RadioButton.class, DISPOSITION, "waiting").isShown());
            assertFalse(widget(form, RadioButton.class, DISPOSITION, "waiting").isChecked());
            select(form, DISPOSITION, "waiting");
            Visit saved = screening.save();
            assertEquals(result.selection.revision, answer(saved, "prep_crcl_reused_result_revision"));
            assertEquals(waiting.selection.revision, answer(saved, TARGET));
            assertEquals(1, PrEPCreatinineSpecimens.pending(db, CLIENT).size());
        }
    }

    @Test
    public void issue349ThirteenMonthResultShowsTheGeneralReminderAndKidneyScreening() throws Exception {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        savedIssue349Result("old-result", today.minusMonths(13), "mg_dl", "1");
        try (Screening screening = openIssue348Screening("en", "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "no");
            assertTrue(visibleText(form, "The last creatinine result is too old. A new test is needed."));
            assertTrue(widget(form, RadioButton.class, "tested_crcl", "no").isShown());
            assertFalse(widget(form, RadioButton.class, "prep_crcl_clinician_requested", "yes").isShown());
        }
    }

    @Test
    public void issue350TypedProfileReadsOnlyTheExactSavedResultDayInBothUnits() throws Exception {
        // The result day is independently attested by the primary event. The projection date is different.
        LocalDate resultDay = LocalDate.parse("2026-11-26");
        var store = new PrEPCreatinineProfileStore(db);
        for (String unit : List.of("umol_l", "mg_dl")) {
            String id = "profile-result-" + unit;
            String raw = "umol_l".equals(unit) ? "150" : "1.7";
            LocalDate documentedDay = "umol_l".equals(unit) ? resultDay : resultDay.plusDays(1);
            var state = savedIssue349Result(id, documentedDay, unit, raw);
            String source = state.selection.sourceSubmissionId;
            String projection = java.util.UUID.nameUUIDFromBytes(("prep:crcl:" + source)
                    .getBytes(StandardCharsets.UTF_8)).toString();
            db.execSQL("INSERT INTO ec_prep_hepatitis_and_crcl_test_results "
                            + "(entity_id, base_entity_id, form_submission_id, test_date, test_results, test_type)"
                            + " VALUES (?, ?, ?, ?, 'less_than_60', 'crcl')",
                    new Object[]{CLIENT, state.selection.specimenId, projection, "2026-11-28T11:00:00Z"});
            var row = PrepTestResults.find(db, CLIENT, state.selection.specimenId, PrepTestResults.CRCL);
            assertNotNull(row);
            var typed = store.read(row);
            assertEquals(state.selection.revision, typed.revision);
            assertEquals(unit, typed.result.unit);
            assertEquals(raw, typed.result.raw);
            assertEquals("umol_l".equals(unit) ? "47.37" : "47.44", typed.result.displayedClearance());
            assertEquals(documentedDay.toString("dd-MM-yyyy"), typed.resultDateLabel());

            Visit sourceVisit = visits.getPrEPVisit(CLIENT, id, source);
            Event undated = GSON.fromJson(sourceVisit.getJson(), Event.class);
            undated.getObs().removeIf(item -> RESULT_DATE.equals(item.getFormSubmissionField()));
            String undatedJson = new JSONObject(sourceVisit.getJson())
                    .put("obs", new JSONArray(GSON.toJson(undated.getObs()))).toString();
            db.execSQL("UPDATE visits SET visit_json = ? WHERE visit_id = ?", new Object[]{undatedJson, id});
            db.execSQL("UPDATE event SET json = ? WHERE formSubmissionId = ?", new Object[]{undatedJson, source});
            var reopened = store.read(row);
            assertEquals(state.selection.revision, reopened.revision);
            assertEquals(raw, reopened.result.raw);
            assertNull("Do not substitute the projection, visit, or collection date", reopened.resultDateLabel());
        }
    }

    private PrEPCreatinineSpecimens.State savedIssue349Result(String id, LocalDate day, String unit, String raw, Obs... extra)
            throws Exception {
        return savedIssue349Result(id, day, day, unit, raw, extra);
    }

    private PrEPCreatinineSpecimens.State savedIssue349Result(String id, LocalDate collectionDay, LocalDate resultDay,
                                                              String unit, String raw, Obs... extra) throws Exception {
        return savedResult(id, collectionDay, resultDay, true, unit, raw, extra);
    }

    private PrEPCreatinineSpecimens.State savedResult(String id, LocalDate collectionDay, LocalDate resultDay,
            boolean includeResultDate, String unit, String raw, Obs... extra) throws Exception {
        return savedResultWithWeight(id, collectionDay, resultDay, includeResultDate, unit, raw, "61", extra);
    }

    private PrEPCreatinineSpecimens.State savedResultWithWeight(String id, LocalDate collectionDay, LocalDate resultDay,
            boolean includeResultDate, String unit, String raw, String weight, Obs... extra) throws Exception {
        long recorded = resultDay.toDateTimeAtStartOfDay(org.joda.time.DateTimeZone.forID("Africa/Dar_es_Salaam"))
                .plusHours(11).getMillis();
        DateTimeUtils.setCurrentMillisFixed(recorded);
        String method = "serum_cg";
        String clearance = org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult
                .canonicalClearance(method, null, "28", "Female", weight, unit, raw, raw);
        String outcome = org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult
                .outcome(method, null, "28", "Female", weight, unit, raw, raw);
        var answers = new ArrayList<>(List.of(obs("client_weight", weight), obs("tested_crcl", "yes"),
                obs(GIVEN, "yes"), obs("prep_crcl_documented_specimen", "yes"),
                obs("prep_crcl_collection_documented", "yes"), obs(COLLECTION_DAY, collectionDay.toString("dd-MM-yyyy")),
                obs(RESULT_DATE, resultDay.toString("dd-MM-yyyy")), obs("prep_crcl_method", method), obs("prep_crcl_serum_unit", unit),
                obs("prep_crcl_serum_" + unit, raw), obs("prep_crcl_result_age", "28"), obs("prep_crcl_result_sex", "Female"),
                obs("prep_crcl_canonical_ml_min", clearance), obs("prep_crcl_exact_outcome", outcome)));
        if (!includeResultDate) {
            answers.removeIf(obs -> RESULT_DATE.equals(obs.getFormSubmissionField()));
        }
        answers.addAll(List.of(extra));
        Visit original = draft(id, "returning_client", answers.toArray(new Obs[0]));
        String submission = original.getFormSubmissionId();
        Event source = GSON.fromJson(original.getJson(), Event.class);
        source.addDetails(PrEPCreatinineRegistration.LINK_VISIT, id);
        String saved = historyFixtureJson(source, recorded);
        db.execSQL("UPDATE visits SET visit_json = ?, pre_processed = '', processed = 1 WHERE visit_id = ?",
                new Object[]{saved, id});
        db.execSQL("UPDATE prep_visit_state SET submitted = 1 WHERE visit_id = ?", new Object[]{id});
        db.execSQL("INSERT INTO event VALUES (?, ?, ?, 'Synced', ?, NULL)",
                new Object[]{submission, CLIENT, PrEP_FOLLOWUP_VISIT, saved});
        String companionId = java.util.UUID.nameUUIDFromBytes(("prep:crcl:" + submission)
                .getBytes(StandardCharsets.UTF_8)).toString();
        var companion = new org.smartregister.domain.Event().withBaseEntityId(CLIENT)
                .withFormSubmissionId(companionId).withEventType(PrEPVisitsUtil.TEST_RESULTS_EVENT)
                .withEntityType("ec_prep_hepatitis_and_crcl_test_results");
        companion.addDetails(PrEPCreatinineRegistration.LINK_VISIT, id);
        companion.addDetails("prep_crcl_capture_submission_v1", submission);
        for (Obs observation : List.of(obs("visit_id", id + "-crcl"), obs("test_type", "crcl"))) {
            companion.addObs(GSON.fromJson(GSON.toJson(observation), org.smartregister.domain.Obs.class));
        }
        db.execSQL("INSERT INTO event VALUES (?, ?, ?, 'Synced', ?, NULL)",
                new Object[]{companionId, CLIENT, PrEPVisitsUtil.TEST_RESULTS_EVENT, GSON.toJson(companion)});
        var apply = PrEPCreatinineRegistration.class.getDeclaredMethod("applyDownloaded", SQLiteDatabase.class,
                org.smartregister.domain.Event.class,
                Class.forName("org.smartregister.chw.hf.sync.utils.PrEPCreatinineMutation$Decoder"));
        apply.setAccessible(true);
        apply.invoke(null, db, companion, null);
        var result = PrEPCreatinineSpecimens.find(db, CLIENT, id, submission, id + "-crcl");
        assertNotNull(result);
        assertEquals(clearance, result.clearance);
        return result;
    }

    private Screening openIssue348Screening(String language, String kidneyDisease) throws Exception {
        // Align the fixture with the real clock used by the repository for same-day Screening details.
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        return openIssue348ScreeningAtCurrentClock(language, kidneyDisease);
    }

    private Screening openIssue348ScreeningAtCurrentClock(String language, String kidneyDisease) throws Exception {
        return openIssue348ScreeningAtCurrentClock(language, kidneyDisease, obs("condoms_given", "no"));
    }

    private Screening openIssue348ScreeningAtCurrentClock(String language, String kidneyDisease, Obs... answers)
            throws Exception {
        db.execSQL("UPDATE ec_family_member SET dob = ? WHERE base_entity_id = ?",
                new Object[]{PrEPScreeningHivHistory.clinicDay().minusYears(26).toString(), CLIENT});
        savePriorStop();
        Screening screening = launch(draft("issue-348", "returning_client", answers),
                "returning_client", language);
        var form = screening.form();
        select(form, "diabetes_screening", "not_screened");
        select(form, "hypertension_screening", "not_screened");
        finishEligibleAnswers(form);
        select(form, "prep_known_kidney_disease", kidneyDisease);
        PrEPScreeningPresentationTest.settle(form);
        return screening;
    }

    @Test
    public void issue367SubmitsNewNotInitiatedWithoutOtherServicesInEnglish() throws Exception {
        assertNotInitiatedVisitCompletes("new_client", "prep_status_not_discontinued", "en");
    }

    @Test
    public void issue367SubmitsRestartNotInitiatedWithoutOtherServicesInKiswahili() throws Exception {
        savePriorStop();
        assertNotInitiatedVisitCompletes("returning_client", "prep_status_was_discontinued", "sw");
    }

    private void savePriorStop() {
        db.execSQL("INSERT INTO ec_prep_followup (base_entity_id, entity_id, prep_status, kvp_visit_date)"
                + " VALUES ('prior-stop', ?, 'discontinued_quit', ?)",
                new Object[]{CLIENT, PrEPScreeningHivHistory.clinicDay().minusDays(1).toString("dd-MM-yyyy")});
    }

    private void assertNotInitiatedVisitCompletes(String visitType, String statusField, String language)
            throws Exception {
        // The library uses wall-clock timestamps for detail updates and compares them on Submit.
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        Visit draft = draft("not-initiated", visitType, obs("client_weight", "60"), obs("diabetes", "not_diabetic"),
                obs("prep_hiv_testing", "tested_received_results"), obs("prep_hiv_result", "negative"),
                obs("acute_hiv", "no"));
        try (Screening visit = launch(draft, visitType, language)) {
            openInitiation(visit, visitType);
            try (var card = mountScreening(visit.host)) {
                var form = card.get();
                assertTrue("Expected status selector: " + form.getmJSONObject().getJSONObject("global"),
                        widget(form, RadioButton.class, statusField, "not_initiated").isShown());
                select(form, statusField, "not_initiated");
                widget(form, CheckBox.class, "reasons_not_initiating_prep", "out_of_stock").performClick();
                PrEPPreferredTypeFormTest.next(form);
                PrEPScreeningPresentationTest.settle(form);
                assertEquals(Activity.RESULT_OK, Shadow.<ShadowActivity>extract(form).getResultCode());
                visit.host.deliver(Shadow.<ShadowActivity>extract(form).getResultIntent());
                idle();
                assertNull(visit.host.error);
            }
            Visit saved = visits.getPrEPVisit(CLIENT, visit.visitId, visit.submission());
            assertNotEquals(draft.getFormSubmissionId(), saved.getFormSubmissionId());
            assertEquals("not_initiated", answer(saved, "prep_status"));
            assertEquals("out_of_stock", answer(saved, "reasons_not_initiating_prep"));
            assertNull(answer(saved, "next_visit_date"));

            try (Screening reopened = launch(saved, visitType, language)) {
                openInitiation(reopened, visitType);
                try (var card = mountScreening(reopened.host)) {
                    var form = card.get();
                    assertTrue(widget(form, RadioButton.class, statusField, "not_initiated").isChecked());
                    assertTrue(widget(form, CheckBox.class, "reasons_not_initiating_prep", "out_of_stock").isChecked());
                    assertEquals(Boolean.FALSE, form.findViewById(com.vijay.jsonwizard.R.id.next)
                            .getTag(com.vijay.jsonwizard.R.id.NEXT_STATE));
                }
                var interactor = (PrEPVisitInteractor) read(PrEPVisitActivity.class, reopened.host, "visitInteractor");
                // Restore the Continue checklist so Submit runs the Returning completion gate as well.
                var rebuild = PrEPVisitInteractor.class.getDeclaredMethod("rebuildActions", Visit.class,
                        Date.class, TimeZone.class);
                rebuild.setAccessible(true);
                rebuild.invoke(interactor, saved, new Date(DateTimeUtils.currentTimeMillis()), TimeZone.getDefault());
                var actions = (Map<?, ?>) read(BaseKvpVisitInteractor.class, interactor, "actionList");
                var context = RuntimeEnvironment.getApplication();
                assertTrue(actions.containsKey(context.getString(R.string.other_services)));
                var outcome = new AtomicReference<PrEPVisitInteractor.SaveOutcome>();
                interactor.submitSelectedVisit((result, id, submission) -> outcome.set(result));
                assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, outcome.get());
            }
        }
        Visit submitted = visits.getLatestPrEPVisitOutsideDrafts(CLIENT);
        assertEquals("not_initiated", answer(submitted, "prep_status"));
        assertEquals("out_of_stock", answer(submitted, "reasons_not_initiating_prep"));
        assertNull(answer(submitted, "condoms_given"));
        assertNull(answer(submitted, "next_visit_date"));
        assertNull(answer(submitted, "prep_preferred_type"));
    }

    @Test
    public void issue371SavesAndReopensTheExactOralSupplyInEnglish() throws Exception {
        assertIssue371SavedSupply("en");
    }

    @Test
    public void issue371SavesAndReopensTheExactOralSupplyInKiswahili() throws Exception {
        assertIssue371SavedSupply("sw");
    }

    @Test
    public void issue406PendingHepatitisReplacesFreshQuestions() throws Exception {
        for (String type : List.of("hep_b", "hep_c")) {
            db.execSQL("INSERT INTO ec_prep_hepatitis_and_crcl_test_results "
                    + "(entity_id, base_entity_id, form_submission_id, test_type, test_date) VALUES (?, ?, ?, ?, ?)",
                    new Object[]{CLIENT, "original-" + type, "revision-" + type, type, "2026-12-15"});
        }
        clock("2027-06-15T10:00:00Z");
        try (Screening screening = openIssue348ScreeningAtCurrentClock("en", "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "no");
            for (String virus : List.of("hbv", "hcv")) {
                assertFalse(widget(form, RadioButton.class, "tested_" + virus, "no").isShown());
                assertTrue(widget(form, RadioButton.class, virus + "_follow_up", "waiting").isShown());
                select(form, virus + "_follow_up", "yes");
                assertTrue(widget(form, RadioButton.class, virus + "_results", "negative").isShown());
                select(form, virus + "_follow_up", "lost");
                assertTrue(widget(form, RadioButton.class, "tested_" + virus, "no").isShown());
                select(form, virus + "_follow_up", "waiting");
                assertFalse(widget(form, RadioButton.class, "tested_" + virus, "no").isShown());
            }
            select(form, "hbv_follow_up", "yes");
            select(form, "hbv_results", "negative");
            select(form, "tested_crcl", "no");
            Visit visit = screening.save();
            assertEquals("yes", answer(visit, "hbv_follow_up"));
            assertEquals("negative", answer(visit, "hbv_results"));
            assertNull(answer(visit, "tested_hbv"));
            assertEquals("waiting", answer(visit, "hcv_follow_up"));
            assertTrue(visit.getJson().contains("original-hep_b"));
            assertTrue(visit.getJson().contains("original-hep_c"));
        }
    }

    @Test
    public void issue399LenDateBelongsToInitiationThroughSubmit() throws Exception {
        var today = java.time.LocalDate.parse(PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli()).toString());
        Visit saved;
        try (Screening screening = openIssue348Screening("en", "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "no");
            select(form, "tested_crcl", "no");
            screening.save();
            var request = openIssue348Initiation(screening);
            var controller = Robolectric.buildActivity(KvpJsonWizardFormActivity.class, request.intent);
            controller.get().setTheme(R.style.HFTheme_NoActionBar);
            try (var card = controller.setup()) {
                var initiation = card.get();
                PrEPOralDispensingFormTest.startOral(initiation, "re_start", today);
                select(initiation, "prep_preferred_type", "len_injection");
                select(initiation, "prep_drug_offered", "len");
                PrEPOralDispensingFormTest.change(initiation, "prep_days_supplied", "180");
                PrEPOralDispensingFormTest.chooseAppointment(initiation, today.plusDays(176));
                PrEPPreferredTypeFormTest.save(initiation);
                screening.host.deliver(Shadow.<ShadowActivity>extract(initiation).getResultIntent());
                idle();
                assertNull(screening.host.error);
                saved = visits.getPrEPVisit(CLIENT, screening.visitId, screening.submission());
                assertEquals("len", answer(saved, "prep_drug_offered"));
                assertEquals("initiation", GSON.fromJson(saved.getJson(), Event.class).getDetails().get("kituoniPrepAppointmentOwner"));
            }
        }
        var complete = saveOtherServicesWithoutReplacingInitiationAppointment(saved);
        assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, submitDraft(complete));
        assertEquals(today.plusDays(176).format(java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy")),
                answer(visits.getLatestPrEPVisitOutsideDrafts(CLIENT), "next_visit_date"));
    }

    @Test
    public void issue400LateLenRequiresRestartUntilSupersededByBridging() throws Exception {
        Instant now = Instant.now();
        var zone = DateTimeZone.forID("Africa/Dar_es_Salaam");
        for (int offset : List.of(197, 10)) {
            var when = now.minusSeconds(offset * 86400L);
            DateTimeUtils.setCurrentMillisFixed(when.toEpochMilli());
            var prior = draft("len-" + offset, "returning_client", obs("prep_status", "continuing"),
                    obs("prep_drug_offered", "len"), obs("prep_days_supplied", offset == 197 ? "180" : "30"),
                    obs("prep_dispensing_date", new LocalDate(when.toEpochMilli(), zone).toString("dd-MM-yyyy")));
            String json = new JSONObject(prior.getJson()).put("eventDate",
                    new DateTime(when.toEpochMilli(), DateTimeZone.UTC).toString("yyyy-MM-dd'T'HH:mm:ss.SSSZZ")).toString();
            db.execSQL("UPDATE visits SET visit_json = ?, pre_processed = '', processed = 1 WHERE visit_id = ?",
                    new Object[]{json, prior.getVisitId()});
            db.execSQL("UPDATE prep_visit_state SET submitted = 1 WHERE visit_id = ?", new Object[]{prior.getVisitId()});
            clock(now.toString());
            var current = draft("return-" + offset, "returning_client");
            String canonical = new JSONObject(current.getJson()).put("eventDate",
                    new DateTime(current.getDate().getTime(), DateTimeZone.UTC).toString("yyyy-MM-dd'T'HH:mm:ss.SSSZZ")).toString();
            db.execSQL("UPDATE visits SET visit_json = ?, pre_processed = ? WHERE visit_id = ?",
                    new Object[]{canonical, canonical, current.getVisitId()});
            var previous = PrEPScreeningPriorSupply.read(visits.getReadableDatabase(), CLIENT, current.getVisitId(),
                    current.getFormSubmissionId(), now.toEpochMilli(), zone);
            assertNotNull(previous.requiredFrom());
            assertEquals(offset == 197, previous.requiresLenRestart(new LocalDate(now.toEpochMilli(), zone)));
            db.execSQL("DELETE FROM prep_visit_state WHERE visit_id = ?", new Object[]{current.getVisitId()});
            db.execSQL("DELETE FROM visits WHERE visit_id = ?", new Object[]{current.getVisitId()});
        }
    }

    private void assertIssue371SavedSupply(String language) throws Exception {
        Instant now = Instant.now();
        Instant last = now.minusSeconds(29 * 86400L);
        DateTimeUtils.setCurrentMillisFixed(last.toEpochMilli());
        String priorDate = PrEPSuppliedAppointment.format(PrEPScreeningHivHistory.clinicDay(last.toEpochMilli()));
        Visit prior = draft("issue370-prior", "returning_client", obs("prep_status", "continuing"),
                obs("prep_preferred_type", "oral_prep"), obs("prep_drug_offered", "tdf_ftc"),
                obs("prep_pills_number", "35"), obs("prep_days_supplied", "30"), obs("prep_dispensing_date", priorDate));
        String priorJson = new JSONObject(prior.getJson()).put("eventDate",
                new DateTime(last.toEpochMilli(), DateTimeZone.UTC).toString("yyyy-MM-dd'T'HH:mm:ss.SSSZZ")).toString();
        db.execSQL("UPDATE visits SET visit_json = ?, pre_processed = '', processed = 1 WHERE visit_id = ?",
                new Object[]{priorJson, prior.getVisitId()});
        db.execSQL("UPDATE prep_visit_state SET submitted = 1 WHERE visit_id = ?", new Object[]{prior.getVisitId()});

        clock(now.toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        var day = PrEPScreeningHivHistory.clinicDay();
        var today = java.time.LocalDate.parse(day.toString());
        var draft = draft("issue370-selected", "returning_client", obs("client_weight", "60"),
                obs("diabetes", "not_diabetic"), obs("prep_hiv_testing", "tested_received_results"),
                obs("prep_hiv_result", "negative"), obs("acute_hiv", "no"), obs("condoms_given", "no"));
        SQLiteDatabase sql = visits.getReadableDatabase();
        String selectedJson = new JSONObject(draft.getJson()).put("eventDate",
                new DateTime(draft.getDate().getTime(), DateTimeZone.UTC).toString("yyyy-MM-dd'T'HH:mm:ss.SSSZZ")).toString();
        db.execSQL("UPDATE visits SET visit_json = ?, pre_processed = ? WHERE visit_id = ?",
                new Object[]{selectedJson, selectedJson, draft.getVisitId()});
        assertEquals(1, PrEPScreeningPriorSupply.oralPillsLeft(
                sql, CLIENT, draft.getVisitId(), draft.getFormSubmissionId(), DateTimeUtils.currentTimeMillis()));
        assertEquals(0, PrEPScreeningPriorSupply.oralPillsLeft(
                sql, CLIENT, draft.getVisitId(), prior.getFormSubmissionId(), DateTimeUtils.currentTimeMillis()));
        Event ambiguous = GSON.fromJson(priorJson, Event.class);
        ambiguous.getObs().stream().filter(obs -> "prep_preferred_type".equals(obs.getFormSubmissionField()))
                .forEach(obs -> obs.setValues(List.of("len_injection")));
        String ambiguousJson = new JSONObject(GSON.toJson(ambiguous))
                .put("eventDate", new JSONObject(priorJson).getString("eventDate")).toString();
        db.execSQL("UPDATE visits SET visit_json = ? WHERE visit_id = ?", new Object[]{ambiguousJson, prior.getVisitId()});
        assertEquals(0, PrEPScreeningPriorSupply.oralPillsLeft(
                sql, CLIENT, draft.getVisitId(), draft.getFormSubmissionId(), DateTimeUtils.currentTimeMillis()));
        db.execSQL("UPDATE visits SET visit_json = ? WHERE visit_id = ?", new Object[]{priorJson, prior.getVisitId()});

        Visit saved;
        try (Screening visit = launch(draft, "returning_client", language)) {
            openInitiation(visit, "returning_client");
            try (var card = mountScreening(visit.host)) {
                var form = card.get();
                String prepared = form.getIntent().getStringExtra(Constants.JSON_FORM_EXTRA.JSON);
                PrEPOralDispensingFormTest.startOral(form, "continuing", today);
                assertEquals("1", PrEPOralDispensingFormTest.input(form, "prep_oral_pills_left").getText().toString());
                PrEPOralDispensingFormTest.change(form, "prep_oral_pills_left", "0");
                select(form, "prep_oral_fewer_pills_reason", "other");
                PrEPOralDispensingFormTest.change(form, "prep_oral_fewer_pills_specify", "Synthetic reason");
                PrEPOralDispensingFormTest.change(form, "prep_days_supplied", "30");
                PrEPOralDispensingFormTest.chooseAppointment(form, today.plusDays(29));
                JSONObject valid = PrEPPreferredTypeFormTest.save(form);

                var interactor = (PrEPVisitInteractor) read(PrEPVisitActivity.class, visit.host, "visitInteractor");
                JSONObject invalid = new JSONObject(valid.toString());
                PrEPPreferredTypeFormTest.field(invalid, "next_visit_date")
                        .put("value", PrEPSuppliedAppointment.format(day.plusDays(30)));
                var outcome = new AtomicReference<PrEPVisitInteractor.SaveOutcome>();
                interactor.saveCard(Constants.PrEP_FOLLOWUP_FORMS.INITIATION, prepared, invalid.toString(),
                        (result, visitId, id) -> outcome.set(result));
                assertEquals(PrEPVisitInteractor.SaveOutcome.FAILED, outcome.get());
                assertEquals(draft.getFormSubmissionId(), visit.submission());

                JSONObject futureDispensing = new JSONObject(valid.toString());
                PrEPPreferredTypeFormTest.field(futureDispensing, "prep_dispensing_date")
                        .put("value", PrEPSuppliedAppointment.format(day.plusDays(1)));
                interactor.saveCard(Constants.PrEP_FOLLOWUP_FORMS.INITIATION, prepared, futureDispensing.toString(),
                        (result, visitId, id) -> outcome.set(result));
                assertEquals(PrEPVisitInteractor.SaveOutcome.DISPENSING_DETAILS_REQUIRED, outcome.get());
                assertEquals(draft.getFormSubmissionId(), visit.submission());

                visit.host.deliver(Shadow.<ShadowActivity>extract(form).getResultIntent());
                idle();
                assertNull(visit.host.error, visit.host.error);
                saved = visits.getPrEPVisit(CLIENT, visit.visitId, visit.submission());
                assertNotEquals(draft.getFormSubmissionId(), saved.getFormSubmissionId());
            }
        }
        assertEquals("0", answer(saved, "prep_oral_pills_left"));
        assertEquals("other", answer(saved, "prep_oral_fewer_pills_reason"));
        assertEquals("Synthetic reason", answer(saved, "prep_oral_fewer_pills_specify"));
        assertEquals(PrEPSuppliedAppointment.format(day.plusDays(29)), answer(saved, "next_visit_date"));
        assertEquals("initiation", GSON.fromJson(saved.getJson(), Event.class).getDetails().get("kituoniPrepAppointmentOwner"));
        var savedDetails = VisitUtils.getVisitGroups(details.getPrEPVisitDetails(saved.getVisitId()));
        for (String key : List.of("prep_oral_pills_left", "prep_oral_fewer_pills_reason", "prep_oral_fewer_pills_specify")) {
            assertEquals(answer(saved, key), savedDetails.get(key).get(0).getDetails());
        }

        try (Screening reopened = launch(saved, "returning_client", language)) {
            openInitiation(reopened, "returning_client");
            try (var card = mountScreening(reopened.host)) {
                var form = card.get();
                PrEPPreferredTypeFormTest.next(form);
                PrEPScreeningPresentationTest.settle(form);
                assertEquals("0", PrEPOralDispensingFormTest.input(form, "prep_oral_pills_left").getText().toString());
                assertTrue(widget(form, RadioButton.class, "prep_oral_fewer_pills_reason", "other").isChecked());
                assertEquals("Synthetic reason",
                        PrEPOralDispensingFormTest.input(form, "prep_oral_fewer_pills_specify").getText().toString());
                var appointment = PrEPOralDispensingFormTest.input(form, "next_visit_date");
                assertTrue(appointment.getText().toString().endsWith(", " + answer(saved, "next_visit_date")));
                assertEquals(answer(saved, "next_visit_date"), appointment.getTag(
                        com.vijay.jsonwizard.R.id.locale_independent_value));
            }
        }
        saved = saveOtherServicesWithoutReplacingInitiationAppointment(saved);
        assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, submitDraft(saved));
        Visit posted = visits.getLatestPrEPVisitOutsideDrafts(CLIENT);
        assertEquals(saved.getVisitId(), posted.getVisitId());
        assertEquals("0", answer(posted, "prep_oral_pills_left"));
        assertEquals("other", answer(posted, "prep_oral_fewer_pills_reason"));
        assertEquals("Synthetic reason", answer(posted, "prep_oral_fewer_pills_specify"));
        assertEquals(answer(saved, "next_visit_date"), answer(posted, "next_visit_date"));
        var postedDetails = VisitUtils.getVisitGroups(details.getPrEPVisitDetails(posted.getVisitId()));
        for (String key : List.of("prep_oral_pills_left", "prep_oral_fewer_pills_reason", "prep_oral_fewer_pills_specify")) {
            assertEquals(answer(posted, key), postedDetails.get(key).get(0).getDetails());
        }
        assertEquals(day.plusDays(29).toString(), postedDetails.get("next_visit_date").get(0).getDetails());
    }

    @Test
    public void historyLenRestoresAndSavesOriginalAppointment() throws Exception {
        checkLenEdit("en", "13-05-2027", "13-05-2027", 28, false);
    }

    @Test
    public void historyLenAdjustsAppointmentWhenDispensingChanges() throws Exception {
        checkLenEdit("sw", "13-05-2027", "14-05-2027", 28, true);
    }

    @Test
    public void historyLenPreservesManuallyChosenAppointment() throws Exception {
        checkLenEdit("en", "11-05-2027", "11-05-2027", 28, false);
    }

    @Test
    public void historyLenUpdatesWhenDaysSuppliedChange() throws Exception {
        checkLenEdit("en", "13-05-2027", "10-06-2027", 56, false);
    }

    private void checkLenEdit(String language, String saved, String expected, int days, boolean editDate) throws Exception {
        clock("2027-04-15T10:15:00.550Z");
        Visit visit = draft("len-history", "returning_client", obs("client_weight", "60"),
                obs("prep_status", "continuing"), obs("prep_status_not_discontinued", "continuing"),
                obs("original_prep_initiation_date_for_continuing_clients", "15-01-2026"),
                obs("prep_preferred_type", "len_injection"), obs("prep_drug_offered", "len"),
                obs("prep_medicine_allergy", "no"), obs("prep_adherence", "good"),
                obs("prep_side_effects", "no_side_effects"), obs("prep_days_supplied", "28"),
                obs("prep_dispensing_date", "15-04-2027"), obs("next_visit_date", saved));
        markProcessed(visit);
        clock("2028-06-17T10:15:00.550Z");
        try (Screening history = launch(visit, "returning_client", language, true, true)) {
            var host = history.host;
            host.startForm(host.tiles().get(host.getString(R.string.prep_initiation)));
            idle();
            try (var card = mountScreening(history.host)) {
                var form = card.get();
                PrEPPreferredTypeFormTest.next(form);
                PrEPScreeningPresentationTest.settle(form);
                var appointment = PrEPOralDispensingFormTest.input(form, "next_visit_date");
                assertEquals("28", PrEPOralDispensingFormTest.input(form, "prep_days_supplied").getText().toString());
                assertEquals("15-04-2027", PrEPOralDispensingFormTest.input(form, "prep_dispensing_date").getText().toString());
                assertEquals(saved, appointment.getText().toString());
                assertNull(appointment.getError());
                if (editDate) {
                    PrEPPreferredTypeFormTest.chooseDate(form, "prep_dispensing_date", java.time.LocalDate.parse("2027-04-16"));
                    PrEPScreeningPresentationTest.settle(form);
                    assertEquals("16-04-2027", PrEPOralDispensingFormTest.input(form, "prep_dispensing_date").getText().toString());
                } else if (days != 28) {
                    PrEPOralDispensingFormTest.change(form, "prep_days_supplied", "");
                    assertEquals("", appointment.getText().toString());
                    PrEPOralDispensingFormTest.change(form, "prep_days_supplied", Integer.toString(days));
                }
                assertEquals(expected, appointment.getText().toString());
                assertNull(appointment.getError());
                assertEquals(expected, PrEPPreferredTypeFormTest.field(
                        PrEPPreferredTypeFormTest.save(form), "next_visit_date").getString("value"));
                host.deliver(Shadow.<ShadowActivity>extract(form).getResultIntent());
                idle();
                assertNull(host.error);
            }
            host.startForm(host.tiles().get(host.getString(R.string.prep_initiation)));
            idle();
            try (var card = mountScreening(host)) {
                var form = card.get();
                PrEPPreferredTypeFormTest.next(form);
                PrEPScreeningPresentationTest.settle(form);
                var appointment = PrEPOralDispensingFormTest.input(form, "next_visit_date");
                assertEquals("Reopened local edit", expected, appointment.getText().toString());
                assertNull(appointment.getError());
                if (days != 28) {
                    // Exercise both endpoints after moving the entire picker window into June.
                    for (String boundary : List.of("2027-06-07", "2027-06-13")) {
                        java.time.LocalDate day = java.time.LocalDate.parse(boundary);
                        PrEPPreferredTypeFormTest.chooseDate(form, "next_visit_date", day);
                        PrEPScreeningPresentationTest.settle(form);
                        assertEquals(day.format(java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy")),
                                appointment.getText().toString());
                        assertNull(appointment.getError());
                    }
                }
                assertEquals("Unsubmitted edit must leave the processed visit alone", saved,
                        answer(visits.getPrEPVisit(CLIENT, visit.getVisitId(), visit.getFormSubmissionId()), "next_visit_date"));
            }
        }
    }

    @Test
    public void historyEditRestoresFirstOralAppointmentFromDispensingDay() throws Exception {
        var day = java.time.LocalDate.parse(PrEPScreeningHivHistory.clinicDay().toString());
        Visit first = draft("first-appointment", "new_client", obs("client_weight", "60"),
                obs("diabetes", "not_diabetic"), obs("prep_hiv_testing", "tested_received_results"),
                obs("prep_hiv_result", "negative"), obs("acute_hiv", "no"));
        Visit saved;
        try (Screening visit = launch(first, "new_client", "en")) {
            openInitiation(visit, "new_client");
            try (var card = mountScreening(visit.host)) {
                var form = card.get();
                PrEPOralDispensingFormTest.startOral(form, "initiated", day);
                PrEPOralDispensingFormTest.change(form, "prep_days_supplied", "30");
                PrEPOralDispensingFormTest.chooseAppointment(form, day.plusDays(27));
                PrEPPreferredTypeFormTest.save(form);
                visit.host.deliver(Shadow.<ShadowActivity>extract(form).getResultIntent());
                idle();
                assertNull(visit.host.error);
                saved = visits.getPrEPVisit(CLIENT, visit.visitId, visit.submission());
            }
        }
        String date = day.plusDays(27).format(java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy"));
        assertEquals(date, answer(saved, "next_visit_date"));
        markProcessed(saved);
        Visit selected = visits.getPrEPVisit(CLIENT, saved.getVisitId(), saved.getFormSubmissionId());
        try (Screening history = launch(selected, "new_client", "en", true)) {
            openInitiation(history, "new_client");
            try (var card = mountScreening(history.host)) {
                var form = card.get();
                PrEPPreferredTypeFormTest.next(form);
                PrEPScreeningPresentationTest.settle(form);
                var appointment = PrEPOralDispensingFormTest.input(form, "next_visit_date");
                assertTrue("Saved appointment visible", appointment.getText().toString().endsWith(date));
                assertNull(appointment.getError());
                assertEquals(date, PrEPPreferredTypeFormTest.field(
                        PrEPPreferredTypeFormTest.save(form), "next_visit_date").getString("value"));
            }
        }
    }

    @Test
    public void issue369SavesAndReopensAnOralExtensionAndManualCountInEnglish() throws Exception {
        assertOralDispensingDraft("en", true);
    }

    @Test
    public void issue369SavesAndReopensAnAutomaticOralCountInKiswahili() throws Exception {
        assertOralDispensingDraft("sw", false);
    }

    @Test
    public void initiatedInitialVisitRemainsContinuableUntilOtherServicesAreSaved() throws Exception {
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        var today = PrEPScreeningHivHistory.clinicDay();
        Visit started = saveInitialOralDraft("en", false);
        assertEquals("initiated", answer(started, "prep_status"));
        assertNull(answer(started, "condoms_given"));
        assertEquals(PrEPProfileVisitState.Action.CONTINUE, profileState().action);
        try (Screening visit = launch(started, "new_client", "en", false, true)) {
            var host = visit.host;
            host.mountSubmitControl();
            assertTrue(host.tvSubmitForTest().performClick());
            idle();
            assertEquals(host.getString(R.string.prep_save_other_services_before_submit), host.error);
            assertFalse(host.closedAfterSubmit);
        }

        PrEPProfileVisitState pending = profileState();
        assertEquals(PrEPProfileVisitState.Action.CONTINUE, pending.action);
        assertEquals(started.getVisitId(), pending.visit.getVisitId());
        assertEquals(started.getFormSubmissionId(), pending.visit.getFormSubmissionId());
        assertNull(visits.getLatestPrEPVisitOutsideDrafts(CLIENT));
        assertNull(PrEPSavedFollowUp.read(db, CLIENT, today).status);

        Visit complete = resumeAndSaveOtherServices(pending.visit, false);
        assertEquals("no", answer(complete, "condoms_given"));
        assertEquals(PrEPProfileVisitState.Action.OPEN_SUBMIT, profileState().action);
        assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, submitDraft(complete));
        PrEPProfileVisitState submitted = profileState();
        assertEquals(PrEPProfileVisitState.Action.PROCESS, submitted.action);
        assertEquals(started.getVisitId(), submitted.visit.getVisitId());
        assertEquals("initiated", PrEPSavedFollowUp.read(db, CLIENT, today).status);
        processWithLocalReceipt(submitted.visit);
        assertEquals(PrEPProfileVisitState.Action.PROCESSED_TODAY, profileState().action);
    }

    @Test
    public void earlierIncompleteSubmissionCorrectedInHistoryCanBeProcessedMonthsLater() throws Exception {
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        checkDelayedProcessing(correctBeforeFirstProcess(saveInitialOralDraft("en", false)));
        assertFalse(PrepTestResults.hasCreatinine(CLIENT));
    }

    @Test
    public void historyServicesBeforeFirstProcessKeepsUnregisteredCreatinine() throws Exception {
        Visit corrected = correctedInitialSpecimen(true);
        LocalDate day = PrEPScreeningHivHistory.clinicDay(corrected.getDate().getTime());
        checkDelayedProcessing(corrected);
        assertTrue(PrepTestResults.hasCreatinine(CLIENT));
        var row = PrepTestResults.find(db, CLIENT, corrected.getVisitId() + "-crcl", PrepTestResults.CRCL);
        var selected = PrepCreatinineResults.readSelected(new PrEPCreatinineProfileStore(db), row);
        assertEquals(corrected.getFormSubmissionId(), selected.source);
        assertEquals(day, selected.collectionDay);
        assertEquals("0.9", selected.result.raw);
        assertEquals(1, count("ec_prep_hepatitis_and_crcl_test_results"));
    }

    @Test
    public void historyServicesBeforeFirstProcessRejectsChangedArchivedSerum() throws Exception {
        Visit corrected = correctedInitialSpecimen(true);
        db.execSQL("UPDATE prep_superseded_submission SET visit_json = replace(visit_json, ?, ?)"
                + " WHERE client_id = ?", new Object[]{"\"0.9\"", "\"1.2\"", CLIENT});
        bindLocalProcessProjection();
        var failure = assertThrows(IllegalStateException.class,
                () -> PrEPProcessingReceipt.processSelectedVisit(corrected));
        assertTrue(failure.getMessage().contains("differs from the selected visit"));
        assertEquals(0, count("event"));
        assertFalse(PrepTestResults.hasCreatinine(CLIENT));
        assertEquals(PrEPProfileVisitState.Action.PROCESS, profileState().action);
    }

    @Test
    public void historyServicesBeforeFirstProcessRejectsConflictingEvidenceAndCanRetry() throws Exception {
        Visit corrected = correctedInitialSpecimen(false);
        String archived = "SELECT submission_id FROM prep_superseded_submission WHERE client_id = ?";
        String prior;
        try (var row = db.rawQuery(archived, new String[]{CLIENT})) {
            assertTrue(row.moveToFirst());
            prior = row.getString(0);
        }
        db.execSQL("INSERT INTO event (formSubmissionId, baseEntityId, eventType) VALUES (?,?,?)",
                new Object[]{prior, CLIENT, PrEP_FOLLOWUP_VISIT});
        bindLocalProcessProjection();
        var conflict = assertThrows(IllegalStateException.class,
                () -> PrEPProcessingReceipt.processSelectedVisit(corrected));
        assertTrue(conflict.getMessage().contains("queued event"));
        var profile = Robolectric.buildActivity(ProcessProfile.class).get();
        profile.pressProcess();
        assertEquals(profile.getString(R.string.prep_process_unconfirmed), profile.message);
        assertEquals(PrEPProfileVisitState.Action.PROCESS, profileState().action);
        assertFalse(PrepTestResults.hasCreatinine(CLIENT));
        assertEquals(0, count("ec_prep_followup"));

        // Remove the artificial conflict in this isolated fixture only.
        db.execSQL("DELETE FROM event WHERE formSubmissionId = ?", new Object[]{prior});
        processWithBoundProjection(corrected);
        assertEquals(PrEPProfileVisitState.Action.PROCESSED_TODAY, profileState().action);
        assertEquals(1, count("ec_prep_hepatitis_and_crcl_test_results"));
        assertEquals(1, PrEPCreatinineSpecimens.pending(db, CLIENT).size());
    }

    public static class ProcessProfile extends PrEPProfileActivity {
        private String message;

        void pressProcess() {
            memberObject = mock(MemberObject.class);
            when(memberObject.getBaseEntityId()).thenReturn(CLIENT);
            profileType = Constants.PROFILE_TYPES.PrEP_PROFILE;
            textViewRecordKvp = new TextView(this);
            textViewContinue = new TextView(this);
            manualProcessVisit = new TextView(this);
            textViewVisitDone = new TextView(this);
            textViewVisitDoneEdit = new TextView(this);
            prep_status = new TextView(this);
            visitInProgress = new android.widget.RelativeLayout(this);
            visitDone = new android.widget.RelativeLayout(this);
            rlTestResults = new android.widget.RelativeLayout(this);
            viewSeparator1 = new View(this);
            setupButtons();
            assertEquals(View.VISIBLE, manualProcessVisit.getVisibility());
            assertTrue(manualProcessVisit.performClick());
        }

        @Override public void refreshMedicalHistory(boolean hasHistory) { }
        @Override public void displayToast(int text) { message = getString(text); }
    }

    private Visit correctedInitialSpecimen(boolean resultAvailable) throws Exception {
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        Visit screened;
        try (Screening visit = launch(draft("first-specimen", "new_client", false), "new_client", "en")) {
            var form = visit.form();
            answerRenalPrerequisites(form);
            finishEligibleAnswers(form);
            if (resultAvailable) {
                captureFreshSerum(form, "tested_crcl", PrEPScreeningHivHistory.clinicDay(), "0.9");
            } else {
                select(form, "tested_crcl", "yes");
                select(form, "prep_crcl_collection_documented", "yes");
                PrEPPreferredTypeFormTest.chooseDate(form, COLLECTION_DAY,
                        java.time.LocalDate.parse(PrEPScreeningHivHistory.clinicDay().toString()));
                select(form, GIVEN, "no");
            }
            screened = visit.save();
        }
        assertEquals("yes", answer(screened, PrEPCreatinineCapture.CAPTURE));
        return correctBeforeFirstProcess(saveInitialOralDraft(screened, "en", false));
    }

    private Visit correctBeforeFirstProcess(Visit original) throws Exception {
        // Older builds allowed Submit without Other Services. Keep that row unprocessed.
        db.execSQL("UPDATE prep_visit_state SET submitted = 1 WHERE visit_id = ?", new Object[]{original.getVisitId()});
        assertEquals(PrEPProfileVisitState.Action.NONE, profileState().action);
        Visit corrected = resumeAndSaveOtherServices(original, true);
        assertNotEquals(original.getFormSubmissionId(), corrected.getFormSubmissionId());
        assertEquals(PrEPProfileVisitState.Action.PROCESS, profileState().action);
        return corrected;
    }

    private void checkDelayedProcessing(Visit corrected) throws Exception {
        clock(new DateTime(corrected.getDate()).plusMonths(7).toDate().toInstant().toString());
        var later = profileState();
        assertEquals(PrEPProfileVisitState.Action.PROCESS, later.action);
        assertEquals(corrected.getFormSubmissionId(), later.visit.getFormSubmissionId());
        processWithLocalReceipt(later.visit);
        assertEquals(PrEPProfileVisitState.Action.PROVIDE, profileState().action);
        assertEquals(1, count("ec_prep_followup"));
    }

    private Visit resumeAndSaveOtherServices(Visit draft, boolean history) throws Exception {
        try (Screening resumed = launch(draft, "new_client", "en", history)) {
            var host = resumed.host;
            var interactor = (PrEPVisitInteractor) read(PrEPVisitActivity.class, host, "visitInteractor");
            redrawActivityActions(resumed, interactor);
            var services = host.getKvpVisitActions().get(host.getString(R.string.other_services));
            assertNotNull(services);
            host.open(interactor, services);
            try (var card = mountScreening(host)) {
                var form = card.get();
                select(form, "condoms_given", "no");
                PrEPOtherServicesRequiredFormTest.choose(form, "services", "none");
                PrEPOtherServicesRequiredFormTest.choose(form, "services_and_referral", "none");
                PrEPPreferredTypeFormTest.save(form);
                host.deliver(Shadow.<ShadowActivity>extract(form).getResultIntent());
                idle();
                assertNull(host.error);
            }
            if (history) {
                host.submitVisit();
                idle();
                assertTrue(host.error, host.closedAfterSubmit);
            }
            return visits.getPrEPVisit(CLIENT, resumed.visitId, resumed.submission());
        }
    }

    private PrEPProfileVisitState profileState() {
        return PrEPProfileVisitState.read(visits, CLIENT, new Date(DateTimeUtils.currentTimeMillis()),
                TimeZone.getDefault(), true);
    }

    private Visit saveInitialOralDraft(String language, boolean manual) throws Exception {
        Visit draft = draft("oral-dispensing-" + language, "new_client", obs("client_weight", "60"),
                obs("diabetes", "not_diabetic"), obs("prep_hiv_testing", "tested_received_results"),
                obs("prep_hiv_result", "negative"), obs("acute_hiv", "no"));
        return saveInitialOralDraft(draft, language, manual);
    }

    private Visit saveInitialOralDraft(Visit draft, String language, boolean manual) throws Exception {
        Visit saved;
        String pills = manual ? "190" : "185";
        try (Screening visit = launch(draft, "new_client", language)) {
            openInitiation(visit, "new_client");
            try (var card = mountScreening(visit.host)) {
                var form = card.get();
                var clinicDate = java.time.LocalDate.parse(PrEPScreeningHivHistory.clinicDay().toString());
                PrEPOralDispensingFormTest.startOral(form, "initiated", clinicDate);
                PrEPOralDispensingFormTest.change(form, "prep_days_supplied", "185");
                select(form, "prep_oral_weekend_or_holiday", "yes");
                if (manual) {
                    PrEPOralDispensingFormTest.change(form, "prep_pills_number", pills);
                }
                if (PrEPOralDispensingFormTest.input(form, "next_visit_date").isShown()) {
                    PrEPOralDispensingFormTest.chooseAppointment(form, clinicDate.plusDays(184));
                }
                JSONObject result = PrEPPreferredTypeFormTest.save(form);
                assertEquals(clinicDate.format(java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy")),
                        PrEPPreferredTypeFormTest.field(result, "prep_dispensing_date").getString("value"));
                visit.host.deliver(Shadow.<ShadowActivity>extract(form).getResultIntent());
                idle();
                assertNull(visit.host.error);
            }
            saved = visits.getPrEPVisit(CLIENT, visit.visitId, visit.submission());
            assertNotEquals(draft.getFormSubmissionId(), saved.getFormSubmissionId());
            assertEquals("oral_prep", answer(saved, "prep_preferred_type"));
            assertEquals("tdf_ftc", answer(saved, "prep_drug_offered"));
            assertEquals("185", answer(saved, "prep_days_supplied"));
            assertEquals(pills, answer(saved, "prep_pills_number"));
            assertEquals("yes", answer(saved, "prep_oral_weekend_or_holiday"));
            assertEquals(Boolean.toString(manual), GSON.fromJson(saved.getJson(), Event.class).getDetails()
                    .get("kituoniPrepOralPillsOverridden"));
        }
        return saved;
    }

    private void assertOralDispensingDraft(String language, boolean manual) throws Exception {
        Visit saved = saveInitialOralDraft(language, manual);
        String pills = answer(saved, "prep_pills_number");
        try (Screening reopened = launch(saved, "new_client", language)) {
            openInitiation(reopened, "new_client");
            try (var card = mountScreening(reopened.host)) {
                var form = card.get();
                PrEPPreferredTypeFormTest.next(form);
                PrEPScreeningPresentationTest.settle(form);
                assertTrue(widget(form, RadioButton.class, "prep_preferred_type", "oral_prep").isChecked());
                assertTrue(widget(form, RadioButton.class, "prep_drug_offered", "tdf_ftc").isChecked());
                assertTrue(widget(form, RadioButton.class, "prep_oral_weekend_or_holiday", "yes").isChecked());
                assertEquals("185", PrEPOralDispensingFormTest.input(form, "prep_days_supplied").getText().toString());
                assertEquals(pills, PrEPOralDispensingFormTest.input(form, "prep_pills_number").getText().toString());
                PrEPOralDispensingFormTest.change(form, "prep_days_supplied", "180");
                assertEquals(manual ? pills : "180",
                        PrEPOralDispensingFormTest.input(form, "prep_pills_number").getText().toString());
                assertFalse(widget(form, RadioButton.class, "prep_oral_weekend_or_holiday", "yes").isShown());
            }
        }
    }

    private ShadowActivity.IntentForResult openIssue348Initiation(Screening screening) throws Exception {
        openInitiation(screening, "returning_client");
        return nextWizard(screening.host);
    }

    private void openInitiation(Screening screening, String visitType) throws Exception {
        var interactor = (PrEPVisitInteractor) read(PrEPVisitActivity.class, screening.host, "visitInteractor");
        var evaluate = PrEPVisitInteractor.class.getDeclaredMethod("evaluatePrEPInitiation", Map.class, String.class);
        evaluate.setAccessible(true);
        evaluate.invoke(interactor, VisitUtils.getVisitGroups(details.getPrEPVisitDetails(screening.visitId)),
                visitType);
        var actions = (Map<?, ?>) read(BaseKvpVisitInteractor.class, interactor, "actionList");
        var action = (BaseKvpVisitAction) actions.get(
                RuntimeEnvironment.getApplication().getString(R.string.prep_initiation));
        assertNotNull("Initiation action", action);
        screening.host.open(interactor, action);
    }

    private static ShadowActivity.IntentForResult nextWizard(ScreeningHostActivity host) {
        var shadow = Shadow.<ShadowActivity>extract(host);
        var request = shadow.getNextStartedActivityForResult();
        while (request != null && request.requestCode != Constants.REQUEST_CODE_GET_JSON) {
            request = shadow.getNextStartedActivityForResult();
        }
        assertNotNull("PrEP wizard launch", request);
        return request;
    }

    private Visit assertIssue348OralSave(Screening screening, String reminder, String note, String text) throws Exception {
        var request = openIssue348Initiation(screening);
        var launched = new JSONObject(request.intent.getStringExtra(Constants.JSON_FORM_EXTRA.JSON));
        assertEquals(reminder, launched.getJSONObject("global").getString("prep_crcl_oral_reminder"));
        var fields = launched.getJSONObject("step2").getJSONArray("fields");
        assertNotNull("Oral must be offered on the exact saved draft",
                getFieldJSONObject(getFieldJSONObject(fields, "prep_preferred_type").getJSONArray("options"), "oral_prep"));
        var controller = Robolectric.buildActivity(KvpJsonWizardFormActivity.class, request.intent);
        controller.get().setTheme(R.style.HFTheme_NoActionBar);
        var today = java.time.LocalDate.parse(PrEPScreeningHivHistory.clinicDay().toString());
        try (var mounted = controller.setup()) {
            var form = mounted.get();
            var priorDate = "original_prep_initiation_date_for_continuing_clients";
            selectRestart(form);
            PrEPScreeningPresentationTest.settle(form);
            if (widget(form, EditText.class, priorDate, null).isShown()) {
                PrEPPreferredTypeFormTest.chooseDate(form, priorDate, today.minusMonths(1));
            }
            PrEPPreferredTypeFormTest.next(form);
            select(form, "prep_preferred_type", "len_injection");
            PrEPScreeningPresentationTest.settle(form);
            assertIssue348Reminder(form, "", "");
            assertFalse(widget(form, View.class, "prep_treatment_notice", null).isShown());
            select(form, "prep_preferred_type", "oral_prep");
            PrEPScreeningPresentationTest.settle(form);
            if ("prep_treatment_notice".equals(note)) {
                PrEPScreeningPresentationTest.assertWarningNotice(form, note, text);
            } else {
                assertIssue348Reminder(form, note, text);
            }
            select(form, "prep_medicine_allergy", "no");
            select(form, "prep_drug_offered", "tdf_ftc");
            widget(form, EditText.class, "prep_pills_number", null).setText("30");
            widget(form, EditText.class, "prep_days_supplied", null).setText("30");
            PrEPScreeningPresentationTest.settle(form);
            PrEPPreferredTypeFormTest.chooseDate(form, "prep_dispensing_date", today);
            select(form, "prep_adherence", "good");
            var noSideEffects = widget(form, CheckBox.class, "prep_side_effects", "no_side_effects");
            assertTrue(noSideEffects.isShown() && noSideEffects.isEnabled());
            noSideEffects.performClick();
            assertTrue("No side effects was selected", noSideEffects.isChecked());
            PrEPScreeningPresentationTest.settle(form);
            if (widget(form, EditText.class, "next_visit_date", null).isShown()) {
                PrEPOralDispensingFormTest.chooseAppointment(form, today.plusDays(29));
            }
            PrEPPreferredTypeFormTest.save(form);
            String previous = screening.submission();
            Visit previousScreening = visits.getPrEPVisit(CLIENT, screening.visitId, previous);
            screening.host.deliver(Shadow.<ShadowActivity>extract(form).getResultIntent());
            idle();
            assertNull(screening.host.error);
            assertNotEquals(previous, screening.submission());
            Visit saved = visits.getPrEPVisit(CLIENT, screening.visitId, screening.submission());
            assertEquals("oral_prep", answer(saved, "prep_preferred_type"));
            assertEquals("tdf_ftc", answer(saved, "prep_drug_offered"));
            assertEquals(answer(previousScreening, "nephrotoxic_drugs"), answer(saved, "nephrotoxic_drugs"));
            return saved;
        }
    }

    private static void selectRestart(KvpJsonWizardFormActivity form) throws Exception {
        PrEPScreeningPresentationTest.settle(form);
        assertFalse(widget(form, RadioButton.class, "prep_status_not_discontinued", "continuing").isShown());
        var restart = widget(form, RadioButton.class, "prep_status_was_discontinued", "re_start");
        assertTrue("The latest saved stop must offer Re-start", restart.isShown());
        if (!restart.isChecked()) {
            select(form, "prep_status_was_discontinued", "re_start");
        }
    }

    private Visit saveOtherServicesWithoutReplacingInitiationAppointment(Visit oral) throws Exception {
        var interactor = draftInteractor(oral);
        var context = RuntimeEnvironment.getApplication();
        var savedDetails = VisitUtils.getVisitGroups(details.getPrEPVisitDetails(oral.getVisitId()));
        var day = PrEPScreeningHivHistory.clinicDay();
        var supply = PrEPSuppliedAppointment.evaluateSavedDraft(oral, savedDetails, CLIENT,
                oral.getVisitId(), oral.getFormSubmissionId(), day, null);
        assertNotNull("Exact saved supply", supply);
        assertEquals(PrEPSuppliedAppointment.Decision.SUPPLIED, supply.getDecision());
        var action = new BaseKvpVisitAction.Builder(context, context.getString(R.string.other_services))
                .withFormName(Constants.PrEP_FOLLOWUP_FORMS.OTHER_SERVICES)
                .withDetails(savedDetails)
                .withHelper(new PrEPOtherServicesActionHelper(true, false, supply)).build();
        var opened = new AtomicReference<JSONObject>();
        interactor.prepareOtherServicesLaunch(new JSONObject(action.getJsonPayload()), opened::set);
        var prepared = opened.get();
        assertNotNull(prepared);
        var returned = new JSONObject(prepared.toString());
        String appointment = answer(oral, "next_visit_date");
        var date = getFieldJSONObject(returned.getJSONObject("step1").getJSONArray("fields"), "next_visit_date");
        if (supply.initiationOwnsDate()) {
            assertNull("Initiation-owned appointment is absent from Other Services", date);
            assertNull(getFieldJSONObject(returned.getJSONObject("step1").getJSONArray("fields"),
                    "prep_appointment_guidance"));
            var condoms = getFieldJSONObject(returned.getJSONObject("step1").getJSONArray("fields"), "condoms_given");
            if (condoms != null) {
                condoms.put("value", "no").put("is_visible", true);
            }
        } else {
            assertNotNull("Legacy Other Services appointment", date);
            date.put("value", appointment).put("is_visible", true);
        }
        var outcome = new AtomicReference<PrEPVisitInteractor.SaveOutcome>();
        var submission = new AtomicReference<String>();
        interactor.saveCard(Constants.PrEP_FOLLOWUP_FORMS.OTHER_SERVICES, prepared.toString(), returned.toString(),
                (result, visitId, id) -> {
                    outcome.set(result);
                    submission.set(id);
                });
        assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, outcome.get());
        Visit saved = visits.getPrEPVisit(CLIENT, oral.getVisitId(), submission.get());
        assertEquals(appointment, answer(saved, "next_visit_date"));
        return saved;
    }

    private static void assertIssue348Reminder(KvpJsonWizardFormActivity form, String expected, String text) {
        for (String key : List.of("prep_crcl_medicines_check", "prep_crcl_medicines_pending",
                "prep_known_kidney_check", "prep_known_kidney_pending", "prep_crcl_diabetes_stale",
                "prep_crcl_diabetes_pending")) {
            View row = widget(form, View.class, key, null);
            assertEquals(key, key.equals(expected), row.isShown());
            if (key.equals(expected)) {
                TextView caption = row.findViewById(com.vijay.jsonwizard.R.id.toaster_notes_text);
                assertEquals(text, caption.getText().toString());
            }
        }
    }

    @Test
    public void issue346PreservesTheSingleWaitingSpecimen() throws Exception {
        var original = pending("issue-346-original", "2026-12-02");
        try (Screening screening = launch(draft("issue-346-waiting", "returning_client"), "returning_client", "en")) {
            var form = screening.form();
            select(form, "diabetes_screening", "not_screened");
            select(form, "hypertension_screening", "not_screened");
            finishEligibleAnswers(form);
            select(form, "prep_known_kidney_disease", "yes");
            select(form, "nephrotoxic_drugs", "no");
            select(form, DISPOSITION, "waiting");
            PrEPScreeningPresentationTest.settle(form);
            select(form, "acute_hiv", "no");
            PrEPScreeningPresentationTest.settle(form);
            assertFalse(widget(form, RadioButton.class, "tested_crcl", "yes").isShown());
            assertFalse(widget(form, RadioButton.class, "prep_crcl_serum_unit", "umol_l").isShown());
            Visit saved = screening.save();
            assertEquals(original.selection.revision, answer(saved, TARGET));
            assertEquals("pending", PrEPCreatinineCapture.oralReminder(GSON.fromJson(saved.getJson(), Event.class)));
            assertNull(preparedCompanion(saved));
            assertSamePending(original);
        }
    }

    @Test
    public void issue347RejectsOutOfRangeReturnedResultAndSavesValidBoundaryForTheSameSpecimen() throws Exception {
        var original = pending("issue-347-pending", "2026-12-02");
        String unitField = "prep_crcl_serum_unit";
        String rawField = "prep_crcl_serum_mg_dl";
        try (Screening screening = launch(draft("issue-347-returned", "returning_client"), "returning_client", "sw")) {
            var form = screening.form();
            select(form, "diabetes_screening", "not_screened");
            select(form, "hypertension_screening", "not_screened");
            finishEligibleAnswers(form);
            select(form, "prep_known_kidney_disease", "no");
            select(form, "nephrotoxic_drugs", "no");
            select(form, DISPOSITION, "returned");
            assertNull(getFieldJSONObject(form.getmJSONObject().getJSONObject("step1").getJSONArray("fields"), RESULT_DATE));
            select(form, unitField, "mg_dl");
            var reading = widget(form, EditText.class, rawField, null);
            reading.setText("22.6001");
            PrEPScreeningPresentationTest.settle(form);
            PrEPPreferredTypeFormTest.assertRejected(form, rawField,
                    "Weka majibu ya creatinine kati ya 0.3 na 22.6 mg/dL");
            assertSamePending(original);

            reading.setText("22.6");
            PrEPScreeningPresentationTest.settle(form);
            if (widget(form, RadioButton.class, "acute_hiv", "no").isShown()) {
                select(form, "acute_hiv", "no");
                PrEPScreeningPresentationTest.settle(form);
            }
            JSONObject valid = PrEPPreferredTypeFormTest.save(form);
            JSONObject invalid = new JSONObject(valid.toString());
            field(invalid, rawField).put("value", "22.6001");
            long before = totalChanges();
            screening.host.deliver(new Intent().putExtra(Constants.JSON_FORM_EXTRA.JSON, invalid.toString()));
            idle();
            assertNotNull(screening.host.error);
            assertEquals(before, totalChanges());
            assertSamePending(original);

            screening.host.error = null;
            screening.host.deliver(new Intent().putExtra(Constants.JSON_FORM_EXTRA.JSON, valid.toString()));
            idle();
            assertNull(screening.host.error, screening.host.error);
            Visit saved = visits.getPrEPVisit(CLIENT, "issue-347-returned", screening.submission());
            assertNotNull(saved);
            assertEquals("02-12-2026", answer(saved, RESULT_DATE));
            assertEquals(original.selection.revision, answer(saved, TARGET));
            assertEquals("serum_cg", answer(saved, "prep_crcl_method"));
            assertEquals("mg_dl", answer(saved, unitField));
            assertEquals("22.6", answer(saved, rawField));
            assertNull(answer(saved, "prep_crcl_serum_umol_l"));
            assertSamePending(original);

            try (Screening reopened = launch(saved, "returning_client", "sw")) {
                PrEPScreeningPresentationTest.settle(reopened.form());
                assertTrue(widget(reopened.form(), RadioButton.class, unitField, "mg_dl").isChecked());
                assertEquals("22.6", widget(reopened.form(), EditText.class, rawField, null).getText().toString());
            }
        }
    }

    @Test
    public void issue347PreservesAnExactOlderSerumReadingOnUnrelatedDraftEdit() throws Exception {
        String unitField = "prep_crcl_serum_unit";
        String rawField = "prep_crcl_serum_umol_l";
        Visit initial = draft("issue-347-recorded", "returning_client",
                obs("diabetes_screening", "not_screened"), obs("hypertension_screening", "not_screened"),
                obs("health_edu_sti_provided", "yes"),
                obs("prep_known_kidney_disease", "no"), obs("nephrotoxic_drugs", "no"),
                obs("tested_crcl", "yes"), obs(GIVEN, "yes"), obs("prep_crcl_method", "serum_cg"),
                obs("client_weight", "60"), obs(unitField, "umol_l"), obs(rawField, "21.0"),
                obs("prep_crcl_result_age", "28"), obs("prep_crcl_result_sex", "Female"),
                obs("prep_crcl_documented_specimen", "yes"), obs("prep_crcl_collection_documented", "yes"),
                obs("prep_crcl_collection_day", "02-12-2026"));
        try (Screening screening = launch(initial, "returning_client", "en")) {
            var form = screening.form();
            finishEligibleAnswers(form);
            PrEPScreeningPresentationTest.settle(form);
            var reading = widget(form, EditText.class, rawField, null);
            assertTrue(reading.isShown());
            assertEquals("21.0", reading.getText().toString());
            assertTrue(visibleText(form, "332.80 mL/min"));
            reading.setText("21.1");
            PrEPScreeningPresentationTest.settle(form);
            PrEPPreferredTypeFormTest.assertRejected(form, rawField,
                    "Enter a creatinine result between 27 and 2000 µmol/L");

            reading.setText("21.0");
            PrEPScreeningPresentationTest.settle(form);
            Visit saved = screening.save();
            assertEquals("serum_cg", answer(saved, "prep_crcl_method"));
            assertEquals("umol_l", answer(saved, unitField));
            assertEquals("21.0", answer(saved, rawField));
            assertEquals("no", answer(saved, "health_edu_sti_provided"));
        }
    }

    @Test
    public void issue346CapturesMilligramsAndReopensInEnglish() throws Exception {
        issue346Capture("en", "Female", "1998-12-03", "mg_dl", "1.7", "61", "47.44");
    }

    @Test
    public void issue346CapturesMicromolesAndReopensInKiswahili() throws Exception {
        issue346Capture("sw", "Male", "2001-12-04", "umol_l", "90", "70", "110.97");
    }

    private void issue346Capture(String language, String sex, String dob, String unit, String raw,
                                 String kilograms, String clearance) throws Exception {
        db.execSQL("UPDATE ec_family_member SET gender = ?, dob = ? WHERE base_entity_id = ?",
                new Object[]{sex, dob, CLIENT});
        String rawKey = "prep_crcl_serum_" + unit;
        Visit saved;
        try (Screening screening = launch(draft("issue-346", "returning_client"), "returning_client", language)) {
            var form = screening.form();
            select(form, "diabetes_screening", "not_screened");
            select(form, "hypertension_screening", "not_screened");
            assertFalse(widget(form, RadioButton.class, "kidney_disease", "no_disease").isShown());
            finishEligibleAnswers(form);
            widget(form, EditText.class, "client_weight", null).setText(kilograms);
            select(form, "prep_known_kidney_disease", "yes");
            select(form, "nephrotoxic_drugs", "no");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(visibleText(form, language.equals("sw")
                    ? "Mteja ana ugonjwa wa figo unaojulikana: pima serum creatinine kabla ya kumpa PrEP ya vidonge."
                    : "Client has known kidney disease: check serum creatinine before giving oral PrEP."));
            select(form, "tested_crcl", "no");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(widget(form, View.class, "prep_crcl_request_test", null).isShown());
            widget(form, EditText.class, "client_weight", null).setText("35");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(widget(form, View.class, "prep_crcl_request_test", null).isShown());
            widget(form, EditText.class, "client_weight", null).setText("34.9");
            PrEPScreeningPresentationTest.settle(form);
            assertFalse(widget(form, View.class, "prep_crcl_request_test", null).isShown());
            widget(form, EditText.class, "client_weight", null).setText(kilograms);
            select(form, "tested_crcl", "yes");
            select(form, "prep_crcl_collection_documented", "yes");
            PrEPPreferredTypeFormTest.chooseDate(form, "prep_crcl_collection_day", java.time.LocalDate.parse("2026-12-03"));
            select(form, GIVEN, "no");
            PrEPScreeningPresentationTest.settle(form);
            assertFalse(widget(form, RadioButton.class, "prep_crcl_serum_unit", unit).isShown());
            select(form, GIVEN, "yes");
            PrEPScreeningPresentationTest.settle(form);
            assertFalse(widget(form, RadioButton.class, "prep_crcl_serum_unit", unit).isChecked());
            assertFalse(widget(form, EditText.class, rawKey, null).isShown());
            select(form, "prep_crcl_serum_unit", unit);
            var result = widget(form, EditText.class, rawKey, null);
            assertTrue(result.getHint().toString().contains("umol_l".equals(unit) ? "µmol/L" : "mg/dL"));
            assertFalse(widget(form, EditText.class, "prep_crcl_lab_ml_min", null).isShown());
            result.setText(raw);
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(visibleText(form, clearance + " mL/min"));
            if (widget(form, RadioButton.class, "acute_hiv", "no").isShown()) {
                select(form, "acute_hiv", "no");
                PrEPScreeningPresentationTest.settle(form);
            }
            saved = screening.save();
        }
        assertEquals("yes", answer(saved, "prep_known_kidney_disease"));
        assertEquals("serum_cg", answer(saved, "prep_crcl_method"));
        assertEquals(unit, answer(saved, "prep_crcl_serum_unit"));
        assertEquals(raw, answer(saved, rawKey));
        assertNull(answer(saved, "umol_l".equals(unit) ? "prep_crcl_serum_mg_dl" : "prep_crcl_serum_umol_l"));
        assertEquals(sex.equals("Female") ? "28" : "24", answer(saved, "prep_crcl_result_age"));
        assertEquals("03-12-2026", answer(saved, "prep_crcl_collection_day"));
        try (Screening reopened = launch(saved, "returning_client", language)) {
            PrEPScreeningPresentationTest.settle(reopened.form());
            assertTrue(widget(reopened.form(), RadioButton.class, "prep_crcl_serum_unit", unit).isChecked());
            assertEquals(raw, widget(reopened.form(), EditText.class, rawKey, null).getText().toString());
            assertTrue(visibleText(reopened.form(), clearance + " mL/min"));
        }
        applyAndReplay(saved, null, false);
        markProcessed(saved);
        var row = PrepTestResults.find(db, CLIENT, saved.getVisitId() + "-crcl", PrepTestResults.CRCL);
        var specimen = PrepCreatinineResults.readSelected(profileStore(), row);
        assertNotNull("profile readback", specimen);
        var history = PrEPCreatinineRestrictionEvidence.selectedHistory(visits, CLIENT,
                saved.getVisitId(), saved.getFormSubmissionId(), saved.getDate().getTime());
        assertNotNull("History readback", history);
        assertEquals(history.result, specimen.result);
        assertEquals(clearance, history.result.displayedClearance());
        assertEquals(raw + ("umol_l".equals(unit) ? " µmol/L" : " mg/dL"), specimen.result.serumReading());
    }

    @Test
    public void savedMicromolesAndDerivedClearanceSurviveScreeningReopenAndWeightEdit() throws Exception {
        savedSerumStillUsesItsOriginalInputs("en", "umol_l", "prep_crcl_serum_umol_l", "88.4");
    }

    @Test
    public void savedMilligramsAndDerivedClearanceSurviveScreeningReopenAndWeightEdit() throws Exception {
        savedSerumStillUsesItsOriginalInputs("sw", "mg_dl", "prep_crcl_serum_mg_dl", "1.0");
    }

    private void savedSerumStillUsesItsOriginalInputs(String language, String unit, String field, String raw)
            throws Exception {
        Visit initial = draft("recorded-serum", "returning_client",
                obs("diabetes_screening", "not_screened"), obs("hypertension_screening", "not_screened"),
                obs("prep_known_kidney_disease", "no"), obs("nephrotoxic_drugs", "no"),
                obs("tested_crcl", "yes"), obs(GIVEN, "yes"), obs("prep_crcl_method", "serum"),
                obs("client_weight", "60"), obs("prep_crcl_serum_unit", unit), obs(field, raw),
                obs("prep_crcl_result_age", "68"), obs("prep_crcl_result_sex", "male"),
                obs("prep_crcl_documented_specimen", "yes"), obs("prep_crcl_collection_documented", "yes"),
                obs("prep_crcl_collection_day", "02-12-2026"), obs("prep_crcl_canonical_ml_min", "60"),
                obs("prep_crcl_exact_outcome", "at_least_60"));
        Visit saved;
        try (Screening screening = launch(initial, "returning_client", language)) {
            var form = screening.form();
            finishEligibleAnswers(form);
            var reading = widget(form, EditText.class, field, null);
            PrEPScreeningPresentationTest.settle(form);
            assertTrue("The saved legacy serum reading must remain editable in current Screening", reading.isShown());
            assertEquals(raw, reading.getText().toString());
            assertNull(field(form.getmJSONObject(), "prep_crcl_method"));
            var unusedLab = widget(form, EditText.class, "prep_crcl_lab_ml_min", null);
            assertFalse(unusedLab.isShown());
            assertEquals("", unusedLab.getText().toString());
            widget(form, EditText.class, "client_weight", null).setText("61");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue("Current form renders the original legacy estimate", visibleText(form, "60.00 mL/min"));
            saved = screening.save();
        }
        assertEquals("serum", answer(saved, "prep_crcl_method"));
        assertEquals(unit, answer(saved, "prep_crcl_serum_unit"));
        assertEquals(raw, answer(saved, field));
        assertEquals("60", answer(saved, "prep_crcl_canonical_ml_min"));
        assertEquals("60", answer(saved, "prep_crcl_result_weight"));
        assertEquals("61", answer(saved, "client_weight"));
        assertEquals("02-12-2026", answer(saved, "prep_crcl_collection_day"));
        assertNull(answer(saved, "prep_crcl_lab_ml_min"));
        try (Screening reopened = launch(saved, "returning_client", language)) {
            var form = reopened.form();
            PrEPScreeningPresentationTest.settle(form);
            assertEquals(raw, widget(form, EditText.class, field, null).getText().toString());
            assertTrue("Current form renders the original legacy estimate", visibleText(form, "60.00 mL/min"));
        }
    }

    private void liveRenalReasonsFollowTheReturnedResultAndReopen(String language) throws Exception {
        String warning = "sw".equals(language) ? ISSUE_352_SCREENING_SW : ISSUE_352_SCREENING_EN;
        LocalDate today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        var specimen = pending("current-renal-" + language, today.minusDays(2).toString(),
                today.minusDays(2) + "T10:15:00Z");
        Visit saved;
        try (Screening screening = openIssue348Screening(language, "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "no");
            select(form, DISPOSITION, "waiting");
            assertRenalNoticeHidden(form);
            select(form, "diabetes_screening", "already_has_diabetes");
            select(form, "diabetes_treatment_known", "started");
            PrEPScreeningPresentationTest.settle(form);
            assertRenalNoticeHidden(form);
            select(form, DISPOSITION, "returned");
            select(form, "prep_crcl_serum_unit", "mg_dl");
            var reading = widget(form, EditText.class, "prep_crcl_serum_mg_dl", null);
            reading.setText("0.8");
            PrEPScreeningPresentationTest.settle(form);
            assertTrue(widget(form, View.class, "prep_crcl_estimated", null).isShown());
            assertFalse(visibleText(form, warning));
            reading.setText("1.8");
            PrEPScreeningPresentationTest.settle(form);
            assertIssue352Warning(form, "prep_crcl_estimated", "prep_crcl_low_clearance", warning);
            select(form, DISPOSITION, "waiting");
            assertRenalNoticeHidden(form);
            saved = screening.save();
        }
        assertWaitingSave(saved, specimen);
        try (Screening reopened = launch(saved, "returning_client", language)) {
            var form = reopened.form();
            assertRenalNoticeHidden(form);
            select(form, "prep_known_kidney_disease", "yes");
            assertTrue(visibleText(form, kidneyReminder(language, true)));
            assertFalse(visibleText(form, warning));
            select(form, "prep_known_kidney_disease", "no");
            select(form, DISPOSITION, "returned");
            select(form, "prep_crcl_serum_unit", "mg_dl");
            widget(form, EditText.class, "prep_crcl_serum_mg_dl", null).setText("1.8");
            PrEPScreeningPresentationTest.settle(form);
            assertIssue352Warning(form, "prep_crcl_estimated", "prep_crcl_low_clearance", warning);
            saved = reopened.save();
        }
        assertEquals(specimen.selection.revision, answer(saved, TARGET));
        assertEquals("below_60", answer(saved, "prep_crcl_exact_outcome"));
        assertSamePending(specimen);
        try (Screening reopened = launch(saved, "returning_client", language)) {
            assertIssue352Warning(reopened.form(), "prep_crcl_estimated", "prep_crcl_low_clearance", warning);
            assertEquals("1.8", answer(saved, "prep_crcl_serum_mg_dl"));
        }
    }

    @Test
    public void verifiedHistoryAndCurrentTestRemainDistinctForDiabetesInEnglish() throws Exception {
        verifiedHistoryAndCurrentTestRemainDistinctForDiabetes("en", false);
    }

    @Test
    public void verifiedHistoryAndCurrentTestRemainDistinctForDiabetesInKiswahili() throws Exception {
        verifiedHistoryAndCurrentTestRemainDistinctForDiabetes("sw", false);
    }

    @Test
    public void verifiedHistoryAndCurrentTestRemainDistinctForDiabetesInEnglishAfterWindow() throws Exception {
        verifiedHistoryAndCurrentTestRemainDistinctForDiabetes("en", true);
    }

    @Test
    public void verifiedHistoryAndCurrentTestRemainDistinctForDiabetesInKiswahiliAfterWindow() throws Exception {
        verifiedHistoryAndCurrentTestRemainDistinctForDiabetes("sw", true);
    }

    private void verifiedHistoryAndCurrentTestRemainDistinctForDiabetes(String language, boolean expired)
            throws Exception {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        LocalDate resultDay = today.minusMonths(6);
        if (expired) {
            resultDay = resultDay.minusDays(1);
        } else if (today.isAfter(resultDay.plusMonths(6))) {
            resultDay = resultDay.plusDays(1);
        }
        var prior = savedIssue349Result("normal-history", resultDay, resultDay, "mg_dl", "0.8");
        String exactPrior = readFixtureEvent(prior.selection.sourceSubmissionId);
        String staleReminder = "sw".equals(language)
                ? "Mteja ana kisukari na majibu ya mwisho ya creatinine ni ya zamani: pima serum creatinine kabla ya kumpa PrEP ya vidonge."
                : "Client has diabetes and the last creatinine result is too old: check serum creatinine before giving oral PrEP.";
        clock(Instant.now().toString());
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        savePriorStop();
        Visit draft = draft("diabetes-window", "returning_client",
                obs("tested_crcl", "no"), obs(GIVEN, "yes"), obs("prep_crcl_lab_ml_min", "99"));
        try (Screening screening = launch(draft, "returning_client", language)) {
            var form = screening.form();
            prepareDiabeticKidneyScreening(form);
            assertEquals(!expired, widget(form, RadioButton.class, "prep_crcl_clinician_requested", "no").isShown());
            assertEquals(expired, visibleText(form, staleReminder));
            if (expired) {
                select(form, "tested_crcl", "no");
            } else {
                assertFalse(widget(form, RadioButton.class, "tested_crcl", "yes").isShown());
                select(form, "prep_crcl_clinician_requested", "no");
            }
            Visit saved = screening.save();
            assertEquals(expired ? null : prior.selection.revision, answer(saved, "prep_crcl_reused_result_revision"));
            assertNull(answer(saved, GIVEN));
            assertNull(answer(saved, "prep_crcl_lab_ml_min"));
            assertNull(answer(saved, "prep_crcl_canonical_ml_min"));
            assertIssue352OralAvailable(openIssue348Initiation(screening));
            try (Screening reopened = launch(saved, "returning_client", language)) {
                assertEquals(expired, visibleText(reopened.form(), staleReminder));
                assertFalse(widget(reopened.form(), View.class, "prep_crcl_low_clearance", null).isShown());
                if (!expired) {
                    assertTrue(widget(reopened.form(), RadioButton.class, "prep_crcl_clinician_requested", "no").isChecked());
                }
            }
        }
        assertEquals(exactPrior, readFixtureEvent(prior.selection.sourceSubmissionId));
        assertEquals(1, PrEPCreatinineSpecimens.results(db, CLIENT).size());
    }

    private static void prepareDiabeticKidneyScreening(KvpJsonWizardFormActivity form) throws Exception {
        select(form, "diabetes_screening", "already_has_diabetes");
        select(form, "diabetes_treatment_known", "started");
        select(form, "hypertension_screening", "not_screened");
        finishEligibleAnswers(form);
        select(form, "prep_known_kidney_disease", "no");
        select(form, "nephrotoxic_drugs", "no");
        PrEPScreeningPresentationTest.settle(form);
    }

    private static void assertRenalReason(KvpJsonWizardFormActivity form, PrEPScreeningInjectableRestriction.Reason reason) {
        PrEPScreeningPresentationTest.assertWarningNotice(form, PrEPInitiationRestrictionNotice.SCREENING_NOTICE,
                PrEPInitiationRestrictionNotice.acceptedScreeningMessage(java.util.Set.of(reason), form));
    }

    private static void assertRenalNoticeHidden(KvpJsonWizardFormActivity form) {
        for (String key : List.of("prep_crcl_estimated", "prep_crcl_low_clearance", "prep_crcl_reused_low_clearance",
                PrEPInitiationRestrictionNotice.SCREENING_NOTICE)) {
            assertFalse(key, widget(form, View.class, key, null).isShown());
        }
    }

    @Test
    public void returnedResultUsesOriginalPendingTargetAndCannotPrefillAnotherSpecimen() throws Exception {
        PrEPCreatinineSpecimens.State original = pending("original", "2026-12-01");
        db.execSQL("UPDATE ec_family_member SET dob = '1958-12-03' WHERE base_entity_id = ?", new Object[]{CLIENT});
        String unitField = "prep_crcl_serum_unit";
        String resultField = "prep_crcl_serum_mg_dl";
        Visit saved;
        try (Screening screening = launch(draft("result", "returning_client"), "returning_client", "en")) {
            var form = screening.form();
            answerRenalPrerequisites(form);
            assertTrue("Missing returned-result question", visibleText(form, PENDING_QUESTION));
            select(form, DISPOSITION, "returned");
            finishEligibleAnswers(form);
            select(form, unitField, "mg_dl");
            EditText result = widget(form, EditText.class, resultField, null);
            result.setText("1.0");
            result.setText("");
            PrEPPreferredTypeFormTest.assertRejected(form, resultField,
                    field(form.getmJSONObject(), resultField).getJSONObject("v_required").getString("err"));
            result.setText("1.0");
            saved = screening.save();
        }
        assertEquals("yes", answer(saved, "tested_crcl"));
        assertEquals("yes", answer(saved, GIVEN));
        assertEquals("serum_cg", answer(saved, "prep_crcl_method"));
        assertEquals("1.0", answer(saved, resultField));
        assertEquals("60", answer(saved, "prep_crcl_canonical_ml_min"));
        assertEquals("01-12-2026", answer(saved, "prep_crcl_collection_day"));
        assertEquals(original.selection.revision, answer(saved, TARGET));
        Event completion = preparedCompanion(saved);
        assertEquals("PrEP Creatinine Specimen Mutation v1", completion.getEventType());
        JSONObject target = new JSONObject(completion.getDetails().get("prep_crcl_original_specimen_v1"));
        assertEquals(original.selection.specimenId, target.getString("row"));
        assertEquals(original.selection.revision, target.getString("expected"));
        assertEquals(original.selection.sourceSubmissionId, target.getString("source"));
        assertEquals("2026-12-01", target.getString("collection"));
        assertEquals("01-12-2026", answer(saved, RESULT_DATE));
        assertSamePending(original);
        try (Screening reopened = launch(saved, "returning_client", "en")) {
            assertTrue(widget(reopened.form(), RadioButton.class, DISPOSITION, "returned").isChecked());
            assertNull(getFieldJSONObject(reopened.form().getmJSONObject().getJSONObject("step1").getJSONArray("fields"), RESULT_DATE));
        }
        applyAndReplay(saved);
        markProcessed(saved);
        var testResults = profileStore().read(PrepTestResults.find(db, CLIENT, original.selection.specimenId,
                PrepTestResults.CRCL));
        assertEquals("60", testResults.result.clearanceMlMin);
        assertEquals("01-12-2026", testResults.resultDateLabel());
        assertEquals("01-12-2026", testResults.collectionLabel("unknown"));
        var measured = PrEPCreatinineRestrictionEvidence.selectedHistory(visits, CLIENT,
                saved.getVisitId(), saved.getFormSubmissionId(), saved.getDate().getTime());
        assertNotNull(measured);
        assertEquals(LocalDate.parse("2026-12-01"), measured.resultDay);
        assertHistoryPreservesDisposition(saved);
        var revised = correctProfileResult(original, Map.of(unitField, "mg_dl", resultField, "1.2",
                "prep_crcl_weight_kg", "60"));
        assertEquals("50", revised.result.clearanceMlMin);
        assertEquals("01-12-2026", revised.resultDateLabel());
        clock("2026-12-04T10:15:00.550Z");
        try (Screening next = launch(draft("completed-next", "returning_client"), "returning_client", "en")) {
            assertFalse(widget(next.form(), RadioButton.class, DISPOSITION, "returned").isShown());
        }
        PrEPCreatinineSpecimens.State replacement = pending("different", "2026-12-01");
        try (Screening reopened = launch(visits.getPrEPVisit(CLIENT, "completed-next", "completed-next-submission"),
                "returning_client", "en")) {
            assertEquals(replacement.selection.revision, reopened.openedRevision());
            assertFalse(widget(reopened.form(), RadioButton.class, DISPOSITION, "returned").isChecked());
            assertFalse(widget(reopened.form(), EditText.class, resultField, null).isShown());
        }
    }

    @Test
    public void englishReturningPriorLowUsesTheDocumentedResultBoundary() throws Exception {
        returningPriorLow("en", ISSUE_352_SCREENING_EN, "Last creatinine result: CrCl 47.37 mL/min on 03-12-2026");
    }

    @Test
    @Config(qualifiers = "sw")
    public void kiswahiliReturningPriorLowUsesTheDocumentedResultBoundary() throws Exception {
        returningPriorLow("sw", ISSUE_352_SCREENING_SW, "Majibu ya mwisho ya creatinine: CrCl 47.37 mL/min tarehe 03-12-2026");
    }

    private void returningPriorLow(String language, String warning, String resultLabel) throws Exception {
        var prior = savedIssue349Result("prior-low", LocalDate.parse("2026-12-03"), LocalDate.parse("2026-12-06"),
                "umol_l", "150");
        String exactPrior = readFixtureEvent(prior.selection.sourceSubmissionId);
        for (int day : List.of(2, 3, 4)) {
            boolean recent = day <= 3;
            clock(String.format(java.util.Locale.ROOT, "2027-12-%02dT10:15:00.550Z", day));
            Visit draft = draft("prior-low-return-" + day, "returning_client");
            long unchanged = totalChanges();
            try (Screening screening = launch(draft, "returning_client", language)) {
                var form = screening.form();
                select(form, "diabetes_screening", "not_screened");
                select(form, "hypertension_screening", "not_screened");
                finishEligibleAnswers(form);
                select(form, "prep_known_kidney_disease", "no");
                select(form, "nephrotoxic_drugs", "no");
                assertEquals(recent, widget(form, RadioButton.class, "prep_crcl_clinician_requested", "no").isShown());
                assertEquals(!recent, widget(form, RadioButton.class, "tested_crcl", "yes").isShown());
                assertEquals(recent, visibleText(form, resultLabel));
                assertEquals(recent, visibleText(form, warning));
                if (recent) {
                    select(form, "prep_crcl_clinician_requested", "no");
                    assertIssue352Warning(form, "prep_crcl_last_result", "prep_crcl_reused_low_clearance", warning);
                }
                screening.cancel();
            }
            assertEquals(unchanged, totalChanges());
        }
        assertEquals(exactPrior, readFixtureEvent(prior.selection.sourceSubmissionId));
        var retained = PrEPCreatinineSpecimens.find(db, CLIENT, prior.selection.sourceVisitId,
                prior.selection.sourceSubmissionId, prior.selection.specimenId);
        assertEquals(prior.selection.revision, retained.selection.revision);
        assertEquals("2026-12-03", retained.collectionDay);
        assertEquals(prior.clearance, retained.clearance);
    }

    @Test
    public void historyAddsFirstSerumSpecimenToVisitThatReusedPriorResult() throws Exception {
        checkNewHistorySpecimen(LocalDate.parse("2027-01-14"), LocalDate.parse("2026-10-17"), false);
    }

    @Test
    public void processRegistersFirstHistorySpecimenWithBothProfileResults() throws Exception {
        // KVP checks detail update times against the host clock at Process.
        LocalDate day = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        checkNewHistorySpecimen(day, day.minusDays(89), true);
    }

    private void checkNewHistorySpecimen(LocalDate day, LocalDate earlier, boolean local) throws Exception {
        var prior = savedResultWithWeight("older-serum", earlier, earlier, false, "mg_dl", "1.65", "59");
        String original = readFixtureEvent(prior.selection.sourceSubmissionId);
        String priorProjection = UUID.nameUUIDFromBytes(("prep:crcl:" + prior.selection.sourceSubmissionId)
                .getBytes(StandardCharsets.UTF_8)).toString();
        db.execSQL("INSERT INTO ec_prep_hepatitis_and_crcl_test_results"
                        + " (entity_id, base_entity_id, form_submission_id, test_type) VALUES (?, ?, ?, 'crcl')",
                new Object[]{CLIENT, prior.selection.specimenId, priorProjection});
        if (local) {
            clock(Instant.now().toString());
            DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        } else {
            clock(day + "T08:00:00Z");
        }
        Visit saved;
        try (Screening screening = openIssue348ScreeningAtCurrentClock("en", "no",
                obs("condoms_given", "no"), obs("prep_status", "not_initiated"),
                obs("reasons_not_initiating_prep", "not_ready_to_start"))) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "no");
            widget(form, EditText.class, "client_weight", null).setText("49");
            select(form, "prep_crcl_clinician_requested", "no");
            saved = screening.save();
        }
        assertNotNull(answer(saved, "prep_crcl_reused_result_revision"));
        markProcessed(saved);
        db.execSQL("INSERT INTO event VALUES (?, ?, ?, 'Synced', ?, ?)",
                new Object[]{saved.getFormSubmissionId(), CLIENT, PrEP_FOLLOWUP_VISIT, saved.getJson(),
                        saved.getDate().toInstant().toString()});
        Visit selected = visits.getPrEPVisit(CLIENT, saved.getVisitId(), saved.getFormSubmissionId());
        Visit corrected;
        try (Screening history = launch(selected, "returning_client", "en", true)) {
            captureFreshSerum(history.form(), "prep_crcl_clinician_requested", day, "0.8");
            corrected = submitScreeningEdit(history, selected);
        }
        assertEquals("0.8", answer(corrected, "prep_crcl_serum_mg_dl"));
        assertEquals("yes", answer(corrected, "prep_crcl_documented_specimen"));
        assertNull(answer(corrected, "prep_crcl_reused_result_revision"));
        if (local) {
            bindLocalProcessProjection();
            PrEPVisitsUtil.ProcessingReceipt previous = org.robolectric.util.ReflectionHelpers.getStaticField(
                    PrEPVisitsUtil.class, "processingReceipt");
            try {
                PrEPVisitsUtil.setProcessingReceipt(new PrEPProcessingReceipt());
                PrEPProcessingReceipt.processSelectedVisit(corrected);
            } finally {
                PrEPVisitsUtil.setProcessingReceipt(previous);
            }
        } else {
            markProcessed(corrected);
            applyAndReplay(corrected, null, false);
        }
        var store = new PrEPCreatinineProfileStore(db);
        var row = PrepTestResults.find(db, CLIENT, corrected.getVisitId() + "-crcl", PrepTestResults.CRCL);
        var result = PrepCreatinineResults.readSelected(store, row);
        assertNotNull(result);
        assertEquals(PrepCreatinineResults.SpecimenStatus.COMPLETED, result.status);
        assertEquals(corrected.getFormSubmissionId(), result.source);
        assertEquals(day, result.collectionDay);
        assertEquals("mg_dl", result.result.unit);
        assertEquals("0.8", result.result.raw);
        assertEquals("96.98", result.result.displayedClearance());
        var older = PrepCreatinineResults.readSelected(store,
                PrepTestResults.find(db, CLIENT, prior.selection.specimenId, PrepTestResults.CRCL));
        assertNotNull(older);
        assertEquals(earlier, older.collectionDay);
        assertEquals("47.28", older.result.displayedClearance());
        assertEquals("1.65", older.result.raw);
        assertEquals(2, count("ec_prep_hepatitis_and_crcl_test_results"));
        assertEquals(2, PrEPCreatinineSpecimens.results(db, CLIENT).size());
        assertTrue(PrEPCreatinineSpecimens.pending(db, CLIENT).isEmpty());
        assertEquals(original, readFixtureEvent(prior.selection.sourceSubmissionId));
    }

    @Test
    public void earlyDocumentedResultRequiresClinicianRequestAndCanBeSaved() throws Exception {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(Instant.now().toEpochMilli());
        var prior = savedIssue349Result("early-prior-low", today.minusDays(13), "umol_l", "150");
        String exactPrior = readFixtureEvent(prior.selection.sourceSubmissionId);
        Visit continued;
        try (Screening screening = openIssue348Screening("en", "no")) {
            var form = screening.form();
            select(form, "nephrotoxic_drugs", "no");
            assertFalse(widget(form, RadioButton.class, "tested_crcl", "yes").isShown());
            select(form, "prep_crcl_clinician_requested", "no");
            continued = screening.save();
        }
        assertEquals(prior.selection.revision, answer(continued, "prep_crcl_reused_result_revision"));
        assertNull(answer(continued, "tested_crcl"));
        assertEquals("yes", answer(continued, "should_initiate"));
        try (Screening screening = launch(continued, "returning_client", "en")) {
            var form = screening.form();
            captureFreshSerum(form, "prep_crcl_clinician_requested", today.minusDays(1), "0.9");
            Visit early = screening.save();
            assertEquals(today.minusDays(1).toString("dd-MM-yyyy"), answer(early, COLLECTION_DAY));
            assertNull(answer(early, RESULT_DATE));
            assertEquals("0.9", answer(early, "prep_crcl_serum_mg_dl"));
            assertEquals("at_least_60", answer(early, "prep_crcl_exact_outcome"));
            assertNull(answer(early, "prep_crcl_reused_result_revision"));
            assertNull(answer(early, TARGET));
            assertEquals("yes", answer(early, "should_initiate"));
            assertIssue352OralAvailable(openIssue348Initiation(screening));
        }
        assertEquals(exactPrior, readFixtureEvent(prior.selection.sourceSubmissionId));
        assertEquals(1, PrEPCreatinineSpecimens.results(db, CLIENT).size());
    }

    @Test
    public void englishOccupiedDateSaveKeepsRecoverableDraft() throws Exception {
        occupiedDateSave("en", "This client already has a creatinine specimen recorded for that collection date.");
    }

    @Test
    public void kiswahiliOccupiedDateSaveKeepsRecoverableDraft() throws Exception {
        occupiedDateSave("sw", "Mteja huyu tayari ana sampuli ya kreatinini iliyorekodiwa kwa tarehe hiyo ya ukusanyaji.");
    }

    private void occupiedDateSave(String language, String refusal) throws Exception {
        RuntimeEnvironment.setQualifiers(language);
        var previous = completedPriorLow();
        clock("2026-12-16T10:15:00.550Z");
        Visit draft = draft("clinic-day", "returning_client");
        long before = totalChanges();
        try (Screening screening = launch(draft, "returning_client", language)) {
            fillDocumentedCollection(screening.form(), "2026-12-03");
            screening.returnResult();
            assertNotNull(screening.host.error);
            assertTrue(screening.host.error, screening.host.error.startsWith(refusal));
            assertEquals(draft.getFormSubmissionId(), screening.submission());
        }
        assertEquals(before, totalChanges());
        Visit saved;
        try (Screening reopened = launch(draft, "returning_client", language)) {
            fillDocumentedCollection(reopened.form(), "2026-12-15");
            saved = reopened.save();
            assertEquals("15-12-2026", answer(saved, "prep_crcl_collection_day"));
            assertNull(answer(saved, TARGET));
        }
        try (Screening reopened = launch(saved, "returning_client", language)) {
            assertEquals("15-12-2026", getFieldJSONObject(
                    reopened.form().getmJSONObject().getJSONObject("step1").getJSONArray("fields"),
                    "prep_crcl_collection_day").optString("value"));
            reopened.cancel();
        }
        var prior = PrEPCreatinineSpecimens.find(db, CLIENT, previous.visit, previous.source, previous.row);
        assertEquals(previous.revision, prior.selection.revision);
        assertEquals("2026-12-03", prior.collectionDay);
    }

    private static void fillDocumentedCollection(KvpJsonWizardFormActivity form, String day) throws Exception {
        answerRenalPrerequisites(form);
        select(form, "prep_crcl_clinician_requested", "yes");
        select(form, "tested_crcl", "yes");
        select(form, "prep_crcl_collection_documented", "yes");
        PrEPPreferredTypeFormTest.chooseDate(form, "prep_crcl_collection_day", java.time.LocalDate.parse(day));
        select(form, GIVEN, "no");
        finishEligibleAnswers(form);
    }

    @Test
    public void legacyWaitWithoutALedgerBlocksScreeningAndCanBeReconciledAlongsideAnotherWait() throws Exception {
        var tracked = pending("tracked-wait", "2026-12-01");
        var legacy = historicalPending("legacy-wait", "2026-12-02");
        db.execSQL("DELETE FROM prep_creatinine_specimen_revision WHERE revision = ?",
                new Object[]{legacy.selection.revision});
        String primaryId = legacy.selection.sourceSubmissionId;
        String companionId = java.util.UUID.nameUUIDFromBytes(("prep:crcl:" + primaryId)
                .getBytes(StandardCharsets.UTF_8)).toString();
        Event primary = GSON.fromJson(readFixtureEvent(primaryId), Event.class);
        primary.getObs().removeIf(obs -> obs.getFormSubmissionField().startsWith("prep_crcl"));
        String primaryJson = historyFixtureJson(primary, Instant.parse("2026-12-02T10:15:00.550Z").toEpochMilli());
        db.execSQL("UPDATE visits SET visit_json = ? WHERE visit_id = ?",
                new Object[]{primaryJson, legacy.selection.sourceVisitId});
        db.execSQL("UPDATE event SET json = ? WHERE formSubmissionId = ?", new Object[]{primaryJson, primaryId});
        Event companion = GSON.fromJson(readFixtureEvent(companionId), Event.class);
        companion.addObs(obs("test_date", "02-12-2026"));
        db.execSQL("UPDATE event SET json = ? WHERE formSubmissionId = ?",
                new Object[]{GSON.toJson(companion), companionId});
        db.execSQL("CREATE TABLE prep_processing_receipt (visit_id TEXT, primary_id TEXT, client_id TEXT,"
                + " item_id TEXT, encounter TEXT, event_type TEXT, succeeded INTEGER)");
        db.execSQL("INSERT INTO prep_processing_receipt VALUES (?, ?, ?, ?, ?, ?, 1)",
                new Object[]{legacy.selection.sourceVisitId, primaryId, CLIENT, companionId,
                        PrEP_FOLLOWUP_VISIT, PrEPVisitsUtil.TEST_RESULTS_EVENT});

        try (Screening screening = launch(draft("legacy-blocks-collection", "returning_client"),
                "returning_client", "en")) {
            var form = screening.form();
            answerRenalPrerequisites(form);
            assertFalse(widget(form, RadioButton.class, "tested_crcl", "yes").isShown());
            assertFalse(widget(form, RadioButton.class, DISPOSITION, "returned").isShown());
            assertTrue(visibleText(form, "More than one creatinine specimen is awaiting results"));
        }

        var row = PrepTestResults.find(db, CLIENT, legacy.selection.specimenId, PrepTestResults.CRCL);
        var store = profileStore();
        var selected = PrepCreatinineResults.readSelected(store, row);
        assertNotNull(selected);
        assertNull(selected.collectionDay);
        JSONObject input = new JSONObject().put("encounter_type", PrepTestResults.EVENT_TYPE)
                .put("step1", new JSONObject().put("fields", new JSONArray()
                        .put(new JSONObject().put("key", "prep_crcl_collection_documented").put("value", "yes"))
                        .put(new JSONObject().put("key", "prep_crcl_collection_day").put("value", "02-12-2026"))
                        .put(new JSONObject().put("key", "prep_crcl_lab_ml_min").put("value", "62.5"))));
        var saved = PrepCreatinineResults.save(store,
                (client, id) -> PrepTestResults.find(db, client, id, PrepTestResults.CRCL),
                selected, input, LocalDate.parse("2026-12-06"));
        assertEquals(legacy.selection.specimenId, saved.row);
        assertEquals("62.5", saved.result.clearanceMlMin);
        assertEquals(tracked.selection.revision, PrEPCreatinineSpecimens.pending(db, CLIENT).get(0).selection.revision);
        assertEquals(1, PrEPCreatinineSpecimens.pending(db, CLIENT).size());
    }

    private String readFixtureEvent(String submission) {
        try (var row = db.rawQuery("SELECT json FROM event WHERE formSubmissionId = ?", new String[]{submission})) {
            assertTrue(row.moveToFirst());
            return row.getString(0);
        }
    }

    @Test
    public void profileRequiresDirectClearanceAndCompletesOnlyTheSelectedSpecimenInEnglish() throws Exception {
        profileRecordsDirectLab("en", "59.9", "below_60");
    }

    @Test
    public void profileRequiresDirectClearanceAndCompletesOnlyTheSelectedSpecimenInKiswahili() throws Exception {
        profileRecordsDirectLab("sw", "60", "at_least_60");
    }

    private void profileRecordsDirectLab(String language, String value, String outcome) throws Exception {
        boolean sw = "sw".equals(language);
        RuntimeEnvironment.setQualifiers(language);
        var context = RuntimeEnvironment.getApplication();
        new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(context)).saveLanguagePreference(language);
        var intended = pending("chosen-profile-row", "2026-12-01");
        var other = historicalPending("unchanged-profile-row", "2026-12-02");
        var store = profileStore();
        var row = PrepTestResults.find(db, CLIENT, intended.selection.specimenId, PrepTestResults.CRCL);
        var selected = PrepCreatinineResults.readSelected(store, row);
        LocalDate entryDay = LocalDate.parse("2026-12-06");
        assertEquals(intended.selection.revision, selected.revision);
        JSONObject input = profileForm(context, selected, entryDay);
        assertNull(field(input, "prep_crcl_method"));
        assertNull(field(input, "prep_crcl_serum_unit"));
        JSONObject returned;
        try (var controller = PrEPPreferredTypeFormTest.open(input)) {
            var form = controller.get();
            var clearance = widget(form, EditText.class, "prep_crcl_lab_ml_min", null);
            assertTrue(clearance.isShown());
            assertEquals("", clearance.getText().toString());
            assertEquals(sw ? "Majibu ya Creatinine Clearance (mL/min) *"
                    : "Creatinine clearance result (mL/min) *", clearance.getHint().toString());
            String required = sw ? "Weka majibu ya kipimo" : "Enter the result";
            PrEPPreferredTypeFormTest.assertRejected(form, "prep_crcl_lab_ml_min", required);
            clearance.setText(value);
            clearance.setText("");
            PrEPPreferredTypeFormTest.assertRejected(form, "prep_crcl_lab_ml_min", required);
            clearance.setText(value);
            returned = PrEPPreferredTypeFormTest.save(form);
        }
        var saved = PrepCreatinineResults.save(store,
                (client, id) -> PrepTestResults.find(db, client, id, PrepTestResults.CRCL), selected, returned, entryDay);
        assertEquals(intended.selection.specimenId, saved.row);
        assertEquals(intended.selection.sourceSubmissionId, saved.source);
        assertEquals(intended.selection.revision, saved.previousRevision);
        assertEquals("lab", saved.result.method);
        assertEquals("ml_min", saved.result.unit);
        assertEquals(value, saved.result.raw);
        assertEquals(value, saved.result.clearanceMlMin);
        assertEquals(outcome, saved.result.outcome);
        var waiting = PrEPCreatinineSpecimens.pending(db, CLIENT);
        assertEquals(1, waiting.size());
        assertEquals(other.selection.revision, waiting.get(0).selection.revision);
        assertEquals(other.selection.specimenId, waiting.get(0).selection.specimenId);
        JSONObject reopened = profileForm(context, saved, entryDay);
        assertEquals(value, field(reopened, "prep_crcl_lab_ml_min").getString("value"));
        assertNull(field(reopened, "prep_crcl_method"));
    }

    private static JSONObject profileForm(android.content.Context context, PrepCreatinineResults.Selection selected,
                                          LocalDate day) throws Exception {
        try (var input = context.getAssets().open("json.form/prep_crcl_results.json")) {
            JSONObject raw = new JSONObject(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            PrepCreatinineResults.prepareForm(raw, selected, day);
            return new JSONObject(com.vijay.jsonwizard.utils.NativeFormLangUtils.getTranslatedString(raw.toString(), context));
        }
    }

    private PrepCreatinineResults.Selection completedPriorLow() throws Exception {
        return correctProfileResult(pending("prior-low", "2026-12-03", "2026-12-04T10:15:00.550Z"), "55");
    }

    private PrepCreatinineResults.Selection correctProfileResult(PrEPCreatinineSpecimens.State original, String value)
            throws Exception {
        return correctProfileResult(original, Map.of("prep_crcl_lab_ml_min", value));
    }

    private PrepCreatinineResults.Selection correctProfileResult(PrEPCreatinineSpecimens.State original,
                                                                  Map<String, String> answers) throws Exception {
        String rowId = original.selection.specimenId;
        var store = profileStore();
        var row = PrepTestResults.find(db, CLIENT, rowId, PrepTestResults.CRCL);
        JSONArray fields = new JSONArray();
        for (var entry : answers.entrySet()) {
            fields.put(new JSONObject().put("key", entry.getKey()).put("value", entry.getValue()));
        }
        JSONObject form = new JSONObject().put("encounter_type", PrepTestResults.EVENT_TYPE)
                .put("step1", new JSONObject().put("fields", fields));
        return PrepCreatinineResults.save(store, (client, id) -> PrepTestResults.find(db, client, id, PrepTestResults.CRCL),
                store.read(row), form, LocalDate.parse("2026-12-06"));
    }

    private PrEPCreatinineProfileStore profileStore() throws Exception {
        Class<?> queueType = Class.forName(PrEPCreatinineProfileStore.class.getName() + "$Queue");
        Object queue = Proxy.newProxyInstance(queueType.getClassLoader(), new Class<?>[]{queueType},
                (proxy, method, args) -> {
                    Event event = (Event) args[0];
                    String snapshot = new JSONObject(GSON.toJson(event))
                            .put("eventDate", event.getEventDate().toInstant().toString()).toString();
                    db.execSQL("INSERT INTO event VALUES (?, ?, ?, 'Synced', ?, NULL)",
                            new Object[]{event.getFormSubmissionId(), CLIENT, event.getEventType(), snapshot});
                    return null;
                });
        var constructor = PrEPCreatinineProfileStore.class.getDeclaredConstructor(
                SQLiteDatabase.class, queueType, LongSupplier.class);
        constructor.setAccessible(true);
        return constructor.newInstance(db, queue,
                (LongSupplier) () -> Instant.parse("2026-12-06T10:15:00.550Z").toEpochMilli());
    }

    private long totalChanges() {
        try (var rows = db.rawQuery("SELECT total_changes()", null)) {
            assertTrue(rows.moveToFirst());
            return rows.getLong(0);
        }
    }

    private void assertWaitingSave(Visit saved, PrEPCreatinineSpecimens.State original) {
        assertEquals("yes", answer(saved, "tested_crcl"));
        assertEquals("no", answer(saved, GIVEN));
        assertEquals("yes", answer(saved, "should_initiate"));
        assertEquals(original.selection.revision, answer(saved, TARGET));
        assertEquals(original.collectionDay == null ? null : LocalDate.parse(original.collectionDay).toString("dd-MM-yyyy"),
                answer(saved, COLLECTION_DAY));
        assertNull(answer(saved, "prep_crcl_canonical_ml_min"));
        assertNull(answer(saved, "prep_crcl_lab_ml_min"));
        assertNull(answer(saved, RESULT_DATE));
        assertEquals("waiting", answer(saved, DISPOSITION));
        assertNull(answer(saved, "prep_crcl_pending_lab_reminder"));
        assertSamePending(original);
    }

    private void assertSamePending(PrEPCreatinineSpecimens.State original) {
        var current = PrEPCreatinineSpecimens.pending(db, CLIENT);
        assertEquals(1, current.size());
        assertEquals(original.selection.sourceVisitId, current.get(0).selection.sourceVisitId);
        assertEquals(original.selection.sourceSubmissionId, current.get(0).selection.sourceSubmissionId);
        assertEquals(original.selection.specimenId, current.get(0).selection.specimenId);
        assertEquals(original.selection.revision, current.get(0).selection.revision);
        assertEquals(original.collectionDay, current.get(0).collectionDay);
        assertEquals(1, count("prep_creatinine_specimen_revision"));
        assertEquals(1, count("ec_prep_hepatitis_and_crcl_test_results"));
    }

    private Event preparedCompanion(Visit saved) throws Exception {
        var method = PrEPCreatinineRegistration.class.getDeclaredMethod(
                "prepareCompanion", SQLiteDatabase.class, Visit.class, Event.class);
        method.setAccessible(true);
        return (Event) method.invoke(null, db, saved, new Event());
    }

    private int count(String table) {
        try (var rows = db.rawQuery("SELECT count(*) FROM " + table, null)) {
            assertTrue(rows.moveToFirst());
            return rows.getInt(0);
        }
    }

    private static void answerRenalPrerequisites(KvpJsonWizardFormActivity form) {
        select(form, "diabetes_screening", "not_screened");
        select(form, "hypertension_screening", "not_screened");
        select(form, "prep_known_kidney_disease", "no");
        select(form, "nephrotoxic_drugs", "no");
    }

    private static void answerNegativeHivTest(KvpJsonWizardFormActivity form) {
        RadioButton tested = widget(form, RadioButton.class, "prep_hiv_test_done_today", "yes");
        if (tested.isShown() && !tested.isChecked()) {
            select(form, "prep_hiv_test_done_today", "yes");
        }
        if (widget(form, RadioButton.class, "prep_hiv_testing", "tested_received_results").isShown()) {
            select(form, "prep_hiv_testing", "tested_received_results");
        }
        select(form, "prep_hiv_result", "negative");
        EditText testDate = widget(form, EditText.class, "prep_hiv_actual_test_date", null);
        if (testDate.isShown() && testDate.getText().length() == 0) {
            String today = PrEPScreeningHivHistory.clinicDay().toString("dd-MM-yyyy");
            testDate.setText(today);
            testDate.setTag(com.vijay.jsonwizard.R.id.locale_independent_value, today);
            idle();
        }
    }

    private static void finishEligibleAnswers(KvpJsonWizardFormActivity form) {
        answerNegativeHivTest(form);
        if (widget(form, RadioButton.class, "tested_hbv", "no").isShown()) select(form, "tested_hbv", "no");
        if (widget(form, RadioButton.class, "tested_hcv", "no").isShown()) select(form, "tested_hcv", "no");
        widget(form, EditText.class, "client_weight", null).setText("60");
        idle();
        if (widget(form, RadioButton.class, "acute_hiv", "no").isShown()) {
            select(form, "acute_hiv", "no");
        }
        select(form, "health_edu_sti_provided", "no");
        select(form, "sti_rti_screening", "not_screened");
    }

    private PrEPCreatinineSpecimens.State pending(String id, String collectionDay) throws Exception {
        return pending(id, collectionDay, "2026-12-02T10:15:00.550Z");
    }

    private PrEPCreatinineSpecimens.State markLost(PrEPCreatinineSpecimens.State source) throws Exception {
        var method = PrEPCreatinineSpecimens.class.getDeclaredMethod("markLost", SQLiteDatabase.class,
                PrEPCreatinineSpecimens.Selection.class);
        method.setAccessible(true);
        return (PrEPCreatinineSpecimens.State) method.invoke(null, db, source.selection);
    }

    private PrEPCreatinineSpecimens.State historicalPending(String id, String day) throws Exception {
        return pending(id, day, "2026-12-02T10:15:00.550Z", true);
    }

    private PrEPCreatinineSpecimens.State pending(String id, String day, String serviceInstant) throws Exception {
        return pending(id, day, serviceInstant, false);
    }

    private PrEPCreatinineSpecimens.State pending(String id, String collectionDay, String serviceInstant,
                                                  boolean historical) throws Exception {
        var register = PrEPCreatinineSpecimens.class.getDeclaredMethod("register", SQLiteDatabase.class,
                String.class, String.class, String.class, String.class, String.class);
        register.setAccessible(true);
        String submission = id + "-submission";
        PrEPCreatinineSpecimens.State state;
        if (historical) {
            var original = PrEPCreatinineSpecimens.class.getDeclaredMethod("original",
                    String.class, String.class, String.class, String.class);
            original.setAccessible(true);
            var selection = (PrEPCreatinineSpecimens.Selection) original.invoke(null, CLIENT, id, submission, id + "-crcl");
            db.execSQL("INSERT INTO prep_creatinine_specimen_revision (client_id, source_visit, source_submission,"
                            + " specimen_id, revision, status, collection_day, collection_proof)"
                            + " VALUES (?, ?, ?, ?, ?, 'PENDING', ?, 'EXPLICITLY_RECORDED')",
                    new Object[]{CLIENT, id, submission, id + "-crcl", selection.revision, collectionDay});
            state = PrEPCreatinineSpecimens.revision(db, selection);
        } else {
            state = (PrEPCreatinineSpecimens.State) register.invoke(null, db, CLIENT, id, submission,
                    id + "-crcl", collectionDay);
        }
        Date service = Date.from(Instant.parse(serviceInstant));
        String serviceDay = org.joda.time.format.DateTimeFormat.forPattern("dd-MM-yyyy")
                .withZone(org.joda.time.DateTimeZone.forID("Africa/Dar_es_Salaam")).print(service.getTime());
        Event primary = new Event();
        primary.setBaseEntityId(CLIENT);
        primary.setEventType(PrEP_FOLLOWUP_VISIT);
        primary.setFormSubmissionId(submission);
        primary.setEventDate(service);
        primary.addDetails(PrEPCreatinineRegistration.LINK_VISIT, id);
        primary.addObs(obs("tested_crcl", "yes"));
        primary.addObs(obs(GIVEN, "no"));
        primary.addObs(obs("prep_crcl_documented_specimen", "yes"));
        if (collectionDay != null) {
            primary.addObs(obs("prep_crcl_collection_documented", "yes"));
            primary.addObs(obs("prep_crcl_collection_day",
                    org.joda.time.format.DateTimeFormat.forPattern("dd-MM-yyyy").print(LocalDate.parse(collectionDay))));
        }
        String snapshot = new JSONObject(GSON.toJson(primary)).put("eventDate", service.toInstant().toString()).toString();
        db.execSQL("INSERT INTO visits(visit_id, base_entity_id, visit_type, form_submission_id, visit_json,"
                        + " pre_processed, processed, visit_date, created_at, updated_at) VALUES (?, ?, ?, ?, ?, '', 1, ?, ?, ?)",
                new Object[]{id, CLIENT, PrEP_FOLLOWUP_VISIT, submission, snapshot,
                        service.getTime(), service.getTime(), service.getTime()});
        db.execSQL("CREATE TABLE IF NOT EXISTS prep_visit_state(visit_id TEXT PRIMARY KEY, saved_at INTEGER, submitted INTEGER)");
        db.execSQL("INSERT INTO prep_visit_state VALUES (?, ?, 1)", new Object[]{id, service.getTime()});
        db.execSQL("INSERT INTO event VALUES (?, ?, ?, 'Synced', ?, NULL)", new Object[]{
                submission, CLIENT, PrEP_FOLLOWUP_VISIT, snapshot});
        var companionId = PrEPCreatinineRegistration.class.getDeclaredMethod("derivedCompanion", String.class);
        companionId.setAccessible(true);
        String linkedCompanion = (String) companionId.invoke(null, submission);
        Event companion = new Event();
        companion.setBaseEntityId(CLIENT);
        companion.setEventType(PrEPVisitsUtil.TEST_RESULTS_EVENT);
        companion.setEntityType("ec_prep_hepatitis_and_crcl_test_results");
        companion.setFormSubmissionId(linkedCompanion);
        companion.setEventDate(service);
        companion.addDetails(PrEPCreatinineRegistration.LINK_VISIT, id);
        companion.addDetails("prep_crcl_capture_submission_v1", submission);
        companion.addObs(obs("visit_id", state.selection.specimenId));
        companion.addObs(obs("test_type", "crcl"));
        db.execSQL("INSERT INTO event VALUES (?, ?, ?, 'Synced', ?, NULL)", new Object[]{
                linkedCompanion, CLIENT, PrEPVisitsUtil.TEST_RESULTS_EVENT, GSON.toJson(companion)});
        db.execSQL("INSERT INTO ec_prep_hepatitis_and_crcl_test_results (entity_id, base_entity_id, form_submission_id, test_results, test_date, test_type) VALUES (?, ?, ?, NULL, ?, 'crcl')",
                new Object[]{CLIENT, state.selection.specimenId, linkedCompanion, serviceDay});
        return state;
    }

    private Visit draft(String id, String type, Obs... additional) throws Exception {
        return draft(id, type, true, additional);
    }

    private Visit draft(String id, String type, boolean screened, Obs... additional) throws Exception {
        Date instant = new Date(DateTimeUtils.currentTimeMillis());
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setEventType(PrEP_FOLLOWUP_VISIT);
        event.setEventDate(instant);
        event.setFormSubmissionId(id + "-submission");
        event.addObs(obs("place", "facility"));
        event.addObs(obs("visit_type", type));
        if (screened) {
            event.addObs(obs("should_initiate", "yes"));
        }
        for (Obs observation : additional) {
            event.addObs(observation);
        }
        PrEPVisitsUtil.markCondomCompletionRule(event);
        Visit visit = NCUtil.eventToVisit(event, id);
        visit.setCreatedAt(instant);
        visit.setUpdatedAt(instant);
        visit.getVisitDetails().values().forEach(rows -> rows.forEach(row -> {
            row.setCreatedAt(instant);
            row.setUpdatedAt(instant);
        }));
        visit.setPreProcessedJson(visit.getJson());
        visits.savePrEPVisit(visit, false, null, VisitRepository.PrEPVisitWrite.SAVE_DRAFT, instant,
                TimeZone.getDefault(), () -> true);
        return visit;
    }

    @Test
    public void historyHivSourceRejectsChangedMarpResultInsideScreening() throws Exception {
        Visit original = processedScreeningWithSource("marp");
        try (Screening history = launch(original, "new_client", "en", true, true)) {
            var form = history.form();
            assertTrue(widget(form, RadioButton.class, "prep_hiv_result", "negative").isChecked());
            assertTrue(widget(form, RadioButton.class, "prep_hiv_result_source", "marp").isChecked());
            select(form, "prep_hiv_result", "indeterminate");
            String message = "The HIV result differs from MARP. Restore the MARP result or record a new test "
                    + "if one was performed today.";
            PrEPPreferredTypeFormTest.assertRejected(form, "prep_hiv_result_source", message);
            assertTrue(visibleText(form, message));
            select(form, "prep_hiv_result", "negative");
            assertFalse(visibleText(form, message));
            history.returnResult();
            assertNull(history.host.error);
        }
    }

    @Test
    public void historyHivSourceReopensStagedNewTestWithoutWritingTheVisit() throws Exception {
        Visit original = processedScreeningWithSource("marp");
        try (Screening history = launch(original, "new_client", "en", true, true)) {
            var form = history.form();
            select(form, "prep_hiv_result", "indeterminate");
            select(form, "prep_hiv_result_source", "new_test");
            history.returnResult();
            assertNull(history.host.error);
            try (var reopened = history.reopen()) {
                assertTrue("Staged result", widget(reopened.get(), RadioButton.class, "prep_hiv_result", "indeterminate").isChecked());
                assertTrue("Staged source", widget(reopened.get(), RadioButton.class, "prep_hiv_result_source", "new_test").isChecked());
                JSONObject saved = PrEPPreferredTypeFormTest.save(reopened.get());
                assertEquals("new_test", field(saved, "prep_hiv_result_source").getString("value"));
                assertEquals("16-12-2026", field(saved, "prep_hiv_test_date").getString("value"));

                // Even a payload that bypassed the widget must match the original MARP result.
                String prepared = (String) read(PrEPVisitActivity.class, history.host, "preparedCard");
                field(saved, "prep_hiv_result_source").put("value", "marp");
                field(saved, "prep_hiv_actual_test_date").put("value", "16-12-2026");
                var error = assertThrows(org.json.JSONException.class, () -> PrEPScreeningHivHistory.prepareSave(
                        prepared, saved.toString(), PrEPScreeningHivHistory.clinicDay()));
                assertEquals("Invalid PrEP HIV result source", error.getMessage());
            }
            assertEquals(original.getJson(),
                    visits.getPrEPVisit(CLIENT, original.getVisitId(), original.getFormSubmissionId()).getJson());
        }
    }

    @Test
    public void historyHivSourceChecksOriginalMarpResultAfterStagingAndUsesTodayForNewTest() throws Exception {
        Visit original = processedScreeningWithSource("marp");
        clock("2026-12-17T10:00:00Z");
        try (Screening history = launch(original, "new_client", "sw", true, true)) {
            var form = history.form();
            assertEquals("16-12-2026", widget(form, EditText.class, "prep_hiv_actual_test_date", null).getText().toString());
            select(form, "prep_hiv_result", "indeterminate");
            assertTrue(visibleText(form, "Majibu ya kipimo cha VVU yanatofautiana na yale ya MARP."));
            select(form, "prep_hiv_result_source", "new_test");
            assertFalse(visibleText(form, "Majibu ya kipimo cha VVU yanatofautiana na yale ya MARP."));
            history.returnResult();
            assertNull(history.host.error);
            try (var reopened = history.reopen()) {
                var staged = reopened.get();
                assertTrue(widget(staged, RadioButton.class, "prep_hiv_result_source", "new_test").isChecked());
                assertEquals("17-12-2026", field(staged.getmJSONObject(), "prep_hiv_test_date").getString("value"));
                select(staged, "prep_hiv_result_source", "marp");
                assertTrue(visibleText(staged, "Majibu ya kipimo cha VVU yanatofautiana na yale ya MARP."));
                select(staged, "prep_hiv_result", "negative");
                assertFalse(visibleText(staged, "Majibu ya kipimo cha VVU yanatofautiana na yale ya MARP."));
            }
            assertEquals(original.getJson(),
                    visits.getPrEPVisit(CLIENT, original.getVisitId(), original.getFormSubmissionId()).getJson());
        }
    }

    @Test
    public void historyHivSourceKeepsTheOriginalDateOfAPreviouslyRecordedNewTest() throws Exception {
        Visit original = processedScreeningWithSource("new_test");
        clock("2026-12-17T10:00:00Z");
        try (Screening history = launch(original, "new_client", "en", true, true)) {
            var form = history.form();
            assertTrue(widget(form, RadioButton.class, "prep_hiv_result_source", "new_test").isChecked());
            assertEquals("16-12-2026", widget(form, EditText.class, "prep_hiv_actual_test_date", null).getText().toString());
            history.returnResult();
            assertNull(history.host.error);
            try (var reopened = history.reopen()) {
                JSONObject saved = PrEPPreferredTypeFormTest.save(reopened.get());
                assertEquals("16-12-2026", field(saved, "prep_hiv_test_date").getString("value"));
            }
        }
    }

    private Visit processedScreeningWithSource(String source) throws Exception {
        clock("2026-12-16T10:00:00Z");
        Visit original = draft("marp-hiv-source", "new_client", obs("kvp_visit_date", "16-12-2026"),
                obs("prep_hiv_testing", "tested_received_results"), obs("prep_hiv_result", "negative"),
                obs("prep_hiv_result_source", source), obs("prep_hiv_test_date", "16-12-2026"),
                obs("diabetes_screening", "not_screened"), obs("hypertension_screening", "not_screened"),
                obs("prep_known_kidney_disease", "no"), obs("nephrotoxic_drugs", "no"),
                obs("tested_crcl", "no"), obs("tested_hbv", "no"), obs("tested_hcv", "no"),
                obs("client_weight", "60"), obs("health_edu_sti_provided", "no"),
                obs("sti_rti_screening", "not_screened"), obs("acute_hiv", "no"));
        markProcessed(original);
        return original;
    }

    @Test
    public void selectedHistorySavePreservesOriginalAcuteAnswerAndCompletion() throws Exception {
        checkSelectedHistoryHivCorrection("unchanged", false, false);
    }

    @Test
    public void selectedHistorySaveKeepsExplicitlyChangedAcuteAnswer() throws Exception {
        checkSelectedHistoryHivCorrection("changed", true, false);
    }

    @Test
    public void selectedHistorySaveRevalidatesDispositionAfterWeightChange() throws Exception {
        checkSelectedHistoryHivCorrection("weight", false, true);
    }

    @Test
    public void correctingVerifiedHistoryAcceptsWeightsSavedUnderTheOldBoundary() throws Exception {
        Event original = new Event();
        original.setBaseEntityId(CLIENT);
        original.setEventType(PrEP_FOLLOWUP_VISIT);
        original.setFormSubmissionId("old-weight-boundary");
        original.setEventDate(new Date(DateTimeUtils.currentTimeMillis()));
        original.addObs(obs("visit_type", "new_client"));
        original.addObs(obs("prep_hiv_testing", "tested_received_results"));
        original.addObs(obs("prep_hiv_result", "negative"));
        original.addObs(obs("acute_hiv", "no"));
        original.addObs(obs("client_weight", "35.0"));
        original.addObs(obs("should_initiate", "no"));
        Visit previous = NCUtil.eventToVisit(original, "weight-history");
        previous.setProcessed(true);
        previous.setPreProcessedJson("");
        var historicalWeight = previous.getVisitDetails().get("client_weight").get(0);
        historicalWeight.setPreProcessedType("prep_initial_screening_disposition");
        historicalWeight.setPreProcessedJson("{\"outcome\":\"INELIGIBLE\"}");
        assertEquals(PrEPInitialScreeningReasons.Disposition.INELIGIBLE,
                PrEPInitialScreeningReasons.completedHistoryDisposition(previous, previous.getVisitDetails()));

        Event corrected = GSON.fromJson(previous.getJson(), Event.class);
        corrected.setFormSubmissionId("corrected-weight-boundary");
        corrected.getObs().removeIf(observation -> "should_initiate".equals(observation.getFormSubmissionField()));
        corrected.addObs(obs("should_initiate", "yes"));
        Visit replacement = NCUtil.eventToVisit(corrected, previous.getVisitId());
        PrEPInitialScreeningReasons.recordCorrectedHistoryDisposition(visits, previous, replacement, corrected);

        assertEquals(PrEPInitialScreeningReasons.Disposition.ELIGIBLE,
                PrEPInitialScreeningReasons.savedDisposition(replacement, replacement.getVisitDetails()));
        assertEquals("35.0", answer(replacement, "client_weight"));
        assertEquals("35.0", answer(previous, "client_weight"));
        assertEquals("no", answer(previous, "should_initiate"));
        assertEquals(PrEPInitialScreeningReasons.Disposition.INELIGIBLE,
                PrEPInitialScreeningReasons.completedHistoryDisposition(previous, previous.getVisitDetails()));
    }

    private void checkSelectedHistoryHivCorrection(String scenario, boolean changeSymptoms, boolean changeWeight)
            throws Exception {
        String id = "fictional-pe19";
        String submission = id + "-original";
        Date service = Date.from(Instant.parse("2026-11-28T17:06:40.523Z"));
        Event original = new Event();
        original.setBaseEntityId(CLIENT);
        original.setEventType(PrEP_FOLLOWUP_VISIT);
        original.setEventDate(service);
        original.setFormSubmissionId(submission);
        PrEPVisitsUtil.markCondomCompletionRule(original);
        Map.ofEntries(
                Map.entry("place", "facility"),
                Map.entry("visit_type", "new_client"),
                Map.entry("kvp_visit_date", "28-11-2026"),
                Map.entry("prep_hiv_testing", "refused_results"),
                Map.entry("client_weight", "34.9"),
                Map.entry("acute_hiv", "no"),
                Map.entry("diabetes", "not_diabetic"),
                Map.entry("blood_pressure", "normal"),
                Map.entry("health_edu_sti_provided", "no"),
                Map.entry("sti_rti_screening", "not_screened"),
                Map.entry("kidney_disease", "no_disease"),
                Map.entry("tested_crcl", "no"),
                Map.entry("tested_hbv", "no"),
                Map.entry("tested_hcv", "no"),
                Map.entry("nephrotoxic_drugs", "no"),
                Map.entry("should_initiate", "yes"),
                Map.entry("condoms_given", "no"),
                Map.entry("services", "none"),
                Map.entry("services_and_referral", "none"),
                Map.entry("next_visit_date", "05-12-2026")
        ).forEach((key, value) -> original.addObs(obs(key, value)));
        Visit predecessor = NCUtil.eventToVisit(original, id);
        String originalJson = new JSONObject(predecessor.getJson())
                .put("eventDate", service.toInstant().toString()).toString();
        predecessor.setJson(originalJson);
        predecessor.setPreProcessedJson(originalJson);
        predecessor.setProcessed(true);
        var weight = predecessor.getVisitDetails().get("client_weight").get(0);
        weight.setPreProcessedType("prep_initial_screening_disposition");
        weight.setPreProcessedJson("{\"outcome\":\"INELIGIBLE\"}");
        visits.addVisit(predecessor);
        predecessor.getVisitDetails().values().forEach(rows -> rows.forEach(details::addVisitDetails));
        db.execSQL("CREATE TABLE prep_visit_state(visit_id TEXT PRIMARY KEY, saved_at INTEGER, submitted INTEGER)");
        db.execSQL("INSERT INTO prep_visit_state VALUES (?, ?, 1)", new Object[]{id, service.getTime()});
        db.execSQL("INSERT INTO event VALUES (?, ?, ?, 'Synced', ?, NULL)",
                new Object[]{submission, CLIENT, PrEP_FOLLOWUP_VISIT, originalJson});
        assertEquals(PrEPInitialScreeningReasons.Disposition.INELIGIBLE,
                PrEPInitialScreeningReasons.savedDisposition(predecessor, predecessor.getVisitDetails()));

        DateTimeUtils.setCurrentMillisFixed(Instant.parse("2026-11-28T21:07:15.002Z").toEpochMilli());
        try (Screening history = launch(predecessor, "new_client", "en", true)) {
            var form = history.form();
            assertTrue(widget(form, RadioButton.class, "prep_hiv_testing", "refused_results").isChecked());
            JSONObject input = new JSONObject((String) read(PrEPVisitActivity.class, history.host, "preparedCard"));
            assertEquals("no", field(input, "acute_hiv").optString("value"));
            System.out.println("HISTORY " + scenario + " PREFILL " + field(input, "acute_hiv"));
            select(form, "prep_hiv_testing", "tested_received_results");
            select(form, "prep_hiv_result", "negative");
            PrEPPreferredTypeFormTest.chooseDate(form, "prep_hiv_actual_test_date", java.time.LocalDate.parse("2026-11-28"));
            if (changeWeight) {
                widget(form, EditText.class, "client_weight", null).setText("60");
                idle();
            }
            if (changeSymptoms) {
                select(form, "acute_hiv", "yes");
            }
            JSONObject emitted = PrEPPreferredTypeFormTest.save(form);
            System.out.println("HISTORY " + scenario + " EMITTED " + field(emitted, "acute_hiv"));
            long before = totalChanges();
            history.host.deliver(Shadow.<ShadowActivity>extract(form).getResultIntent());
            idle();
            assertNull(history.host.error);
            assertEquals(before, totalChanges());
            Visit stillSelected = visits.getPrEPVisit(CLIENT, id, submission);
            assertEquals(originalJson, stillSelected.getJson());
            assertEquals("no", answer(stillSelected, "acute_hiv"));
            assertEquals(PrEPInitialScreeningReasons.Disposition.INELIGIBLE,
                    PrEPInitialScreeningReasons.savedDisposition(stillSelected,
                            VisitUtils.getVisitGroups(details.getPrEPVisitDetails(id))));
            var interactor = (PrEPVisitInteractor) read(PrEPVisitActivity.class, history.host, "visitInteractor");
            var staged = ((Map<?, ?>) read(PrEPVisitInteractor.class, interactor, "historyChanges")).get(SCREENING);
            assertNotNull(staged);
            JSONObject stagedForm = new JSONObject((String) read(staged.getClass(), staged, "savedForm"));
            System.out.println("HISTORY " + scenario + " STAGED " + field(stagedForm, "acute_hiv"));
            assertEquals(field(emitted, "acute_hiv").optString("value"), field(stagedForm, "acute_hiv").optString("value"));
            String evidenceDir = System.getProperty("prep.history.evidence");
            Path evidence = evidenceDir == null ? null : Path.of(evidenceDir).resolve(scenario);
            if (evidence != null) {
                Files.createDirectories(evidence);
                Files.writeString(evidence.resolve("original.json"), originalJson);
                Files.writeString(evidence.resolve("prepared.json"), input.toString());
                Files.writeString(evidence.resolve("emitted.json"), emitted.toString());
                Files.writeString(evidence.resolve("staged.json"), stagedForm.toString());
                Files.writeString(evidence.resolve("stored-before-submit.json"), stillSelected.getPreProcessedJson());
            }
            String expected = changeSymptoms ? "yes" : "no";
            try (var reopened = history.reopen()) {
                assertTrue(widget(reopened.get(), RadioButton.class, "prep_hiv_result", "negative").isChecked());
                assertEquals("28-11-2026",
                        widget(reopened.get(), EditText.class, "prep_hiv_actual_test_date", null).getText().toString());
                if (field(emitted, "acute_hiv").has("value")) {
                    RadioButton answer = widget(reopened.get(), RadioButton.class, "acute_hiv", expected);
                    assertTrue(answer.isShown());
                    assertTrue(answer.isChecked());
                    if ("unchanged".equals(scenario)) {
                        // The supported clear is changing the testing answer, which hides result and date.
                        select(reopened.get(), "prep_hiv_testing", "refused_results");
                        JSONObject cleared = PrEPPreferredTypeFormTest.save(reopened.get());
                        assertEquals("", field(cleared, "prep_hiv_result").optString("value"));
                        assertEquals("", field(cleared, "prep_hiv_actual_test_date").optString("value"));
                        assertEquals("no", field(cleared, "acute_hiv").optString("value"));
                    }
                }
            }
            assertEquals(before, totalChanges());
            var outcome = new AtomicReference<PrEPVisitInteractor.SaveOutcome>();
            var revision = new AtomicReference<String>();
            interactor.submitSelectedVisit((result, visitId, successor) -> {
                outcome.set(result);
                revision.set(successor);
            });
            assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, outcome.get());
            Visit corrected = visits.getPrEPVisit(CLIENT, id, revision.get());
            assertNotNull(corrected);
            assertEquals(service, corrected.getDate());
            assertEquals("negative", answer(corrected, "prep_hiv_result"));
            assertEquals("28-11-2026", answer(corrected, "prep_hiv_test_date"));
            var retained = VisitUtils.getVisitGroups(details.getPrEPVisitDetails(id));
            var disposition = PrEPInitialScreeningReasons.savedDisposition(corrected, retained);
            System.out.println("HISTORY " + scenario + " SUBMITTED acute=" + answer(corrected, "acute_hiv")
                    + " disposition=" + disposition);
            if (evidence != null) {
                Files.writeString(evidence.resolve("submitted.json"), corrected.getJson());
                Files.writeString(evidence.resolve("submitted-preprocessed.json"), corrected.getPreProcessedJson());
            }
            assertEquals(expected, field(emitted, "acute_hiv").optString("value"));
            assertEquals(expected, answer(corrected, "acute_hiv"));
            assertEquals(changeWeight ? "60" : "34.9", answer(corrected, "client_weight"));
            assertEquals(changeWeight ? null : PrEPInitialScreeningReasons.Disposition.INELIGIBLE, disposition);
        }
    }

    private static JSONObject field(JSONObject form, String key) throws Exception {
        return org.smartregister.util.JsonFormUtils.getFieldJSONObject(
                form.getJSONObject("step1").getJSONArray("fields"), key);
    }

    private static Object read(Class<?> type, Object instance, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(instance);
    }

    private Screening launch(Visit draft, String visitType, String language) throws Exception {
        return launch(draft, visitType, language, false);
    }

    private Screening launch(Visit draft, String visitType, String language, boolean history) throws Exception {
        return launch(draft, visitType, language, history, false);
    }

    private Screening launch(Visit draft, String visitType, String language, boolean history, boolean rebuild) throws Exception {
        var context = RuntimeEnvironment.getApplication();
        new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(context)).saveLanguagePreference(language);
        Activity launcher = Robolectric.buildActivity(Activity.class).get();
        if (history) {
            PrEPVisitActivity.editHistoryVisit(launcher, CLIENT, draft.getVisitId(), draft.getFormSubmissionId());
        } else {
            PrEPVisitActivity.continuePrEPVisitActivity(launcher, CLIENT, draft.getVisitId(), draft.getFormSubmissionId());
        }
        Intent selection = Shadow.<ShadowActivity>extract(launcher).getNextStartedActivity();
        var host = Robolectric.buildActivity(ScreeningHostActivity.class, selection).get();
        var interactor = new PrEPVisitInteractor(PrEPVisitInteractor.deviceDay(
                new Date(DateTimeUtils.currentTimeMillis()), TimeZone.getDefault()), history,
                draft.getVisitId(), draft.getFormSubmissionId());
        MemberObject member = mock(MemberObject.class);
        when(member.getBaseEntityId()).thenReturn(CLIENT);
        when(member.getGender()).thenReturn("Male");
        inject(BaseKvpVisitInteractor.class, interactor, "memberObject", member);
        inject(BaseKvpVisitInteractor.class, interactor, "context", context);
        inject(BaseKvpVisitInteractor.class, interactor, "appExecutors",
                new AppExecutors(Runnable::run, Runnable::run, Runnable::run));
        inject(PrEPVisitInteractor.class, interactor, "clientVisitType", visitType);
        inject(PrEPVisitInteractor.class, interactor, "callBack", mock(BaseKvpVisitContract.InteractorCallBack.class));
        inject(PrEPVisitActivity.class, host, "visitInteractor", interactor);
        if (rebuild) {
            // Use the visit's real action helpers and callbacks so a form save updates every tile.
            redrawActivityActions(host, interactor);
            host.reopenScreening();
        } else {
            var helper = new PrEPScreeningActionHelper(CLIENT, !history, true);
            if (!history) {
                helper.setFollowUpSelection(draft.getVisitId(), draft.getFormSubmissionId());
            }
            var savedDetails = VisitUtils.getVisitGroups(details.getPrEPVisitDetails(draft.getVisitId()));
            if (history && savedDetails.containsKey("prep_known_kidney_disease")) {
                helper.setHistorySelection(draft.getVisitId(), draft.getFormSubmissionId(), true, true, true);
            }
            var action = new BaseKvpVisitAction.Builder(context, context.getString(R.string.prep_screening))
                    .withFormName(SCREENING).withDetails(savedDetails).withHelper(helper).build();
            host.open(interactor, action);
        }
        return new Screening(host, mountScreening(host), draft.getVisitId());
    }

    private static ActivityController<KvpJsonWizardFormActivity> mountScreening(ScreeningHostActivity host) {
        var request = Shadow.<ShadowActivity>extract(host).getNextStartedActivityForResult();
        assertNotNull(host.error, request);
        assertEquals(Constants.REQUEST_CODE_GET_JSON, request.requestCode);
        var controller = Robolectric.buildActivity(KvpJsonWizardFormActivity.class, request.intent);
        controller.get().setTheme(R.style.HFTheme_NoActionBar);
        controller.setup();
        idle();
        return controller;
    }

    private class Screening implements AutoCloseable {
        private final ScreeningHostActivity host;
        private final ActivityController<KvpJsonWizardFormActivity> controller;
        private final String visitId;

        Screening(ScreeningHostActivity host, ActivityController<KvpJsonWizardFormActivity> controller, String visitId) {
            this.host = host;
            this.controller = controller;
            this.visitId = visitId;
        }

        KvpJsonWizardFormActivity form() {
            return controller.get();
        }

        String openedRevision() throws Exception {
            return form().getmJSONObject().getJSONObject("global").optString(OPENED_REVISION);
        }

        ActivityController<KvpJsonWizardFormActivity> reopen() {
            host.reopenScreening();
            return mountScreening(host);
        }

        void returnResult() throws Exception {
            PrEPPreferredTypeFormTest.save(form());
            ShadowActivity result = Shadow.extract(form());
            host.deliver(result.getResultIntent());
            idle();
        }

        void cancel() {
            form().onBackPressed();
            idle();
            ShadowActivity result = Shadow.extract(form());
            assertEquals(Activity.RESULT_CANCELED, result.getResultCode());
            host.onCancelled();
            idle();
        }

        String submission() {
            return host.getIntent().getStringExtra("prep_expected_submission_id");
        }

        Visit save() throws Exception {
            returnResult();
            assertNull(host.error);
            Visit saved = visits.getPrEPVisit(CLIENT, visitId, submission());
            assertNotNull(saved);
            return saved;
        }

        @Override public void close() {
            controller.close();
        }
    }

    public static class ScreeningHostActivity extends PrEPVisitActivity {
        private String error;
        private boolean closedAfterSubmit;

        void addVisitType(BaseKvpVisitAction action) {
            actionList.put(getString(R.string.prep_visit_type), action);
        }

        @Override public void submittedAndClose() {
            closedAfterSubmit = true;
        }

        @SuppressWarnings("unchecked")
        void open(PrEPVisitInteractor interactor, BaseKvpVisitAction action) throws Exception {
            Field field = BaseKvpVisitInteractor.class.getDeclaredField("actionList");
            field.setAccessible(true);
            ((java.util.Map<String, BaseKvpVisitAction>) field.get(interactor)).put(action.getTitle(), action);
            actionList.put(action.getTitle(), action);
            startForm(action);
            idle();
        }

        Map<String, BaseKvpVisitAction> tiles() {
            return actionList;
        }

        void reopenScreening() {
            startForm(actionList.get(getString(R.string.prep_screening)));
            idle();
        }

        void deliver(Intent result) {
            onActivityResult(Constants.REQUEST_CODE_GET_JSON, Activity.RESULT_OK, result);
        }

        void onCancelled() {
            onActivityResult(Constants.REQUEST_CODE_GET_JSON, Activity.RESULT_CANCELED, null);
        }

        TextView tvSubmitForTest() {
            return tvSubmit;
        }

        void mountSubmitControl() {
            tvSubmit = new TextView(this);
            tvSubmit.setId(org.smartregister.chw.kvp.R.id.customFontTextViewSubmit);
            mAdapter = new org.smartregister.chw.kvp.adapter.BaseKvpVisitAdapter(
                    this, this, (java.util.LinkedHashMap<String, BaseKvpVisitAction>) actionList);
            redrawVisitUI();
        }

        @Override public void redrawVisitUI() {
            if (tvSubmit != null) {
                super.redrawVisitUI();
            }
        }
        @Override public void displayProgressBar(boolean state) { }
        @Override public void displayToast(String message) { error = message; }
    }

    private static void inject(Class<?> type, Object instance, String name, Object value) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(instance, value);
    }

    private static Obs obs(String field, String value) {
        return new Obs("concept", "text", field, "", List.of(value), List.of(), null, field);
    }

    private static String answer(Visit visit, String field) {
        return GSON.fromJson(visit.getJson(), Event.class).getObs().stream()
                .filter(obs -> field.equals(obs.getFormSubmissionField()))
                .map(obs -> (String) obs.getValues().get(0)).findFirst().orElse(null);
    }

    private static void clock(String time) {
        long milliseconds = Instant.parse(time).toEpochMilli();
        assertTrue(SystemClock.setCurrentTimeMillis(milliseconds));
        DateTimeUtils.setCurrentMillisFixed(milliseconds);
    }

    private static void idle() {
        Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
    }

    private static boolean visibleText(KvpJsonWizardFormActivity form, String text) {
        return visibleText(form.findViewById(com.vijay.jsonwizard.R.id.container), text);
    }

    private static boolean visibleText(View view, String text) {
        if (view instanceof TextView && view.isShown() && ((TextView) view).getText().toString().contains(text)) {
            return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (visibleText(group.getChildAt(i), text)) return true;
            }
        }
        return false;
    }

    @Test
    public void retainedHighWithHistoricHiddenTreatmentPassesNativeSaveAndSubmit() throws Exception {
        Visit legacy = retainedHighWithUnverifiedHistory();
        assertNull(PrEPDiabetesScreening.readDraft(visits, legacy));
        Visit saved;
        try (Screening screening = launch(legacy, "returning_client", "en")) {
            var form = screening.form();
            assertEquals("unverified", form.getmJSONObject().getJSONObject("global").getString("prep_diabetes_evidence"));
            assertFalse(widget(form, View.class, "diabetes_treatment_new", null).isShown());
            boolean referral = widget(form, View.class, "diabetes_high", null).isShown();
            if (!referral) {
                var fragment = (com.vijay.jsonwizard.fragments.JsonFormFragment)
                        form.getSupportFragmentManager().findFragmentById(com.vijay.jsonwizard.R.id.container);
                fragment.onOptionsItemSelected(new org.robolectric.fakes.RoboMenuItem(com.vijay.jsonwizard.R.id.action_save));
                idle();
                assertNotNull("Missing referral. Native Save errors: " + fragment.getPresenter().getInvalidFields(),
                        Shadow.<ShadowActivity>extract(form).getResultIntent());
            }
            finishGlucoseReopenAnswers(form);
            try {
                saved = screening.save();
            } catch (AssertionError refused) {
                throw new AssertionError("Native Save refused the unchanged historic high, referral visible=" + referral, refused);
            }
            assertTrue(referral);
        }
        assertNull(answer(saved, "diabetes_treatment"));
        assertEquals("screened|11.0001", new JSONObject(saved.getJson()).getJSONObject("details")
                .getString(PrEPDiabetesScreening.HIDDEN_TREATMENT_EVIDENCE));
        assertEquals("11.0001", answer(saved, PrEPScreeningDiabetes.SCREENED_GLUCOSE));
        try (Screening reopened = launch(saved, "returning_client", "sw")) {
            assertTrue(widget(reopened.form(), View.class, "diabetes_high", null).isShown());
            assertFalse(widget(reopened.form(), View.class, "diabetes_treatment_new", null).isShown());
        }
        assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, submitDraft(saved));
        Visit submitted = visits.getLatestPrEPVisitOutsideDrafts(CLIENT);
        processGlucoseFixture(submitted);
        Visit processed = visits.getPrEPVisit(CLIENT, submitted.getVisitId(), submitted.getFormSubmissionId());
        assertTrue(processed.getProcessed());
        assertEquals("11.0001", PrEPDiabetesScreening.readSubmitted(visits, processed).glucose);
    }

    private Visit retainedHighWithUnverifiedHistory() throws Exception {
        long now = Instant.now().toEpochMilli();
        DateTimeUtils.setCurrentMillisFixed(now - TimeUnit.DAYS.toMillis(1));
        Visit prior = draft("unverified-treatment-source", "returning_client", obs("diabetes_treatment", "continuing"));
        db.execSQL("UPDATE visits SET pre_processed = '', processed = 1 WHERE visit_id = ?", new Object[]{prior.getVisitId()});
        db.execSQL("UPDATE prep_visit_state SET submitted = 2 WHERE visit_id = ?", new Object[]{prior.getVisitId()});
        assertTrue(SystemClock.setCurrentTimeMillis(now));
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        return olderGlucoseDraft("11.0001", false);
    }

    @Test
    public void retainedHighWithoutHistoricHoldDoesNotBypassNativeLengthValidation() throws Exception {
        Visit legacy = olderGlucoseDraft("11.0001", false);
        try (Screening screening = launch(legacy, "returning_client", "en")) {
            var form = screening.form();
            assertEquals("no_history", form.getmJSONObject().getJSONObject("global").getString("prep_diabetes_evidence"));
            assertFalse(widget(form, View.class, "diabetes_high", null).isShown());
            PrEPPreferredTypeFormTest.assertRejected(form, PrEPScreeningDiabetes.SCREENED_GLUCOSE,
                    field(form.getmJSONObject(), PrEPScreeningDiabetes.SCREENED_GLUCOSE).getJSONObject("v_max_length").getString("err"));
        }
        assertNotNull(visits.getPrEPVisit(CLIENT, legacy.getVisitId(), legacy.getFormSubmissionId()));
    }

    @Test
    public void retainedHighWithChangedDetailOrStaleSubmissionDoesNotSave() throws Exception {
        Visit legacy = retainedHighWithUnverifiedHistory();
        try (Screening screening = launch(legacy, "returning_client", "en")) {
            assertTrue(widget(screening.form(), View.class, "diabetes_high", null).isShown());
            finishGlucoseReopenAnswers(screening.form());
            db.execSQL("UPDATE visit_details SET details = '11.0002' WHERE visit_id = ? AND visit_key = ?",
                    new Object[]{legacy.getVisitId(), PrEPScreeningDiabetes.SCREENED_GLUCOSE});
            screening.returnResult();
            assertNotNull(screening.host.error);
            assertEquals(legacy.getFormSubmissionId(), screening.submission());
        }
        db.execSQL("UPDATE visit_details SET details = '11.0001' WHERE visit_id = ? AND visit_key = ?",
                new Object[]{legacy.getVisitId(), PrEPScreeningDiabetes.SCREENED_GLUCOSE});
        try (Screening screening = launch(legacy, "returning_client", "en")) {
            finishGlucoseReopenAnswers(screening.form());
            db.execSQL("UPDATE visits SET form_submission_id = 'replacement-by-another-writer' WHERE visit_id = ?",
                    new Object[]{legacy.getVisitId()});
            screening.returnResult();
            assertNotNull(screening.host.error);
            assertEquals(legacy.getFormSubmissionId(), screening.submission());
        }
        assertEquals(0, count("event"));
    }

    @Test
    public void refusedHistoryReplacementSubmitsFromTheOrdinaryDraft() throws Exception {
        Visit refused = refusedHistoryDraft();
        assertTrue(visits.isPrEPVisitDraft(refused.getVisitId()));
        assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, submitDraft(refused));
        verifyRecoveredReplacementProcessesOnce(refused);
    }

    @Test
    public void refusedHistoryReplacementSubmitsAfterUnchangedVisitTypeSave() throws Exception {
        Visit refused = refusedHistoryDraft();
        var form = new JSONObject().put("encounter_type", "PrEP Visit Type")
                .put("metadata", new JSONObject())
                .put("step1", new JSONObject().put("fields", new JSONArray()
                        .put(visitTypeObservation("visit_type", "returning_client"))
                        .put(visitTypeObservation("place", "facility"))));
        AtomicReference<PrEPVisitInteractor.SaveOutcome> outcome = new AtomicReference<>();
        AtomicReference<String> changed = new AtomicReference<>();
        draftInteractor(refused).saveCard(Constants.PrEP_FOLLOWUP_FORMS.VISIT_TYPE, form.toString(), form.toString(),
                (result, visitId, submission) -> {
                    outcome.set(result);
                    changed.set(submission);
                });
        assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, outcome.get());
        assertNotEquals(refused.getFormSubmissionId(), changed.get());
        Visit revised = visits.getPrEPVisit(CLIENT, refused.getVisitId(), changed.get());
        assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, submitDraft(revised));
        verifyRecoveredReplacementProcessesOnce(refused);
    }

    @Test
    public void refusedHistoryRecoveryRejectsAlteredRenalDetailsAndForeignSource() throws Exception {
        Visit refused = refusedHistoryDraft();
        db.execSQL("UPDATE visit_details SET details = '81' WHERE visit_id = ? AND visit_key = 'prep_crcl_lab_ml_min'",
                new Object[]{refused.getVisitId()});
        assertEquals(PrEPVisitInteractor.SaveOutcome.FAILED, submitDraft(refused));
        db.execSQL("UPDATE visit_details SET details = '80' WHERE visit_id = ? AND visit_key = 'prep_crcl_lab_ml_min'",
                new Object[]{refused.getVisitId()});
        db.execSQL("UPDATE event SET baseEntityId = 'foreign-client' WHERE eventType = ?",
                new Object[]{PrEPVisitsUtil.TEST_RESULTS_EVENT});
        assertEquals(PrEPVisitInteractor.SaveOutcome.FAILED, submitDraft(refused));
        Visit unchanged = visits.getPrEPVisit(CLIENT, refused.getVisitId(), refused.getFormSubmissionId());
        assertTrue(visits.isPrEPVisitDraft(unchanged.getVisitId()));
        assertEquals(refused.getJson(), unchanged.getJson());
        assertEquals(2, count("event"));
        assertEquals(2, count("prep_creatinine_specimen_revision"));
    }

    private void verifyRecoveredReplacementProcessesOnce(Visit refused) throws Exception {
        Visit submitted = visits.getLatestPrEPVisitOutsideDrafts(CLIENT);
        assertEquals(refused.getVisitId(), submitted.getVisitId());
        assertEquals(refused.getDate(), submitted.getDate());
        assertEquals("11.0", PrEPDiabetesScreening.readSubmitted(visits, submitted).glucose);
        assertEquals(PrEPVisitInteractor.SaveOutcome.FAILED, submitDraft(refused));
        bindLocalProcessProjection();
        PrEPVisitsUtil.ProcessingReceipt prior = org.robolectric.util.ReflectionHelpers.getStaticField(
                PrEPVisitsUtil.class, "processingReceipt");
        try {
            PrEPVisitsUtil.setProcessingReceipt(new PrEPProcessingReceipt());
            PrEPProcessingReceipt.processSelectedVisit(submitted);
            Visit processed = visits.getPrEPVisit(CLIENT, submitted.getVisitId(), submitted.getFormSubmissionId());
            assertTrue(processed.getProcessed());
            assertEquals("continue_with_counselling", answer(processed, "reasons_not_initiating_prep"));
            assertEquals("80", answer(processed, "prep_crcl_canonical_ml_min"));
            assertEquals(3, count("event"));
            assertEquals(2, count("prep_creatinine_specimen_revision"));
            assertEquals(1, count("ec_prep_hepatitis_and_crcl_test_results"));
            assertEquals(1, count("ec_prep_followup"));
            try (var row = db.rawQuery("SELECT syncStatus FROM event WHERE formSubmissionId = ?",
                    new String[]{processed.getFormSubmissionId()})) {
                assertTrue(row.moveToFirst());
                assertEquals("Unsynced", row.getString(0));
            }
            PrEPProcessingReceipt.processSelectedVisit(processed);
            assertEquals(3, count("event"));
            assertEquals(1, count("ec_prep_followup"));
        } finally {
            PrEPVisitsUtil.setProcessingReceipt(prior);
        }
    }

    private void processWithLocalReceipt(Visit submitted) throws Exception {
        bindLocalProcessProjection();
        processWithBoundProjection(submitted);
    }

    private void processWithBoundProjection(Visit submitted) throws Exception {
        PrEPVisitsUtil.ProcessingReceipt prior = org.robolectric.util.ReflectionHelpers.getStaticField(
                PrEPVisitsUtil.class, "processingReceipt");
        try {
            PrEPVisitsUtil.setProcessingReceipt(new PrEPProcessingReceipt());
            PrEPProcessingReceipt.processSelectedVisit(submitted);
        } finally {
            PrEPVisitsUtil.setProcessingReceipt(prior);
        }
    }

    private void bindLocalProcessProjection() throws Exception {
        bindLocalProcessProjection(null);
    }

    private void bindLocalProcessProjection(List<Object> projected) throws Exception {
        bindLocalProcessProjection(projected, projected == null);
    }

    private void bindLocalProcessProjection(List<Object> projected, boolean recordReceipts) throws Exception {
        db.execSQL("ALTER TABLE ec_family_member ADD COLUMN sync_location_id TEXT");
        var helper = mock(org.smartregister.sync.helper.ECSyncHelper.class);
        org.mockito.Mockito.doAnswer(call -> {
            JSONObject json = call.getArgument(1);
            db.execSQL("INSERT INTO event(formSubmissionId, baseEntityId, eventType, syncStatus, json)"
                    + " VALUES (?, ?, ?, ?, ?)", new Object[]{json.getString("formSubmissionId"),
                    json.getString("baseEntityId"), json.getString("eventType"),
                    org.smartregister.repository.BaseRepository.TYPE_Unprocessed, json.toString()});
            return null;
        }).when(helper).addEvent(anyString(), org.mockito.ArgumentMatchers.any(JSONObject.class));
        when(helper.getEvents(org.mockito.ArgumentMatchers.anyList())).thenAnswer(call -> {
            List<org.smartregister.domain.db.EventClient> found = new ArrayList<>();
            for (String submission : call.<List<String>>getArgument(0)) {
                try (var row = db.rawQuery("SELECT eventType FROM event WHERE formSubmissionId = ?", new String[]{submission})) {
                    if (row.moveToFirst()) {
                        var event = new org.smartregister.domain.Event().withBaseEntityId(CLIENT)
                                .withFormSubmissionId(submission).withEventType(row.getString(0));
                        found.add(new org.smartregister.domain.db.EventClient(event, null));
                    }
                }
            }
            return found;
        });
        var processor = mock(org.smartregister.sync.ClientProcessorForJava.class);
        Class<?> projectionType = Class.forName(PrEPProcessingReceipt.class.getName() + "$Projection");
        var apply = PrEPProcessingReceipt.class.getDeclaredMethod("process", SQLiteDatabase.class,
                org.smartregister.domain.Event.class, projectionType, Runnable.class);
        apply.setAccessible(true);
        org.mockito.Mockito.doAnswer(call -> {
            for (var item : call.<List<org.smartregister.domain.db.EventClient>>getArgument(0)) {
                var event = item.getEvent();
                if (!recordReceipts) {
                    projected.add(event.getFormSubmissionId());
                    continue;
                }
                var project = Proxy.newProxyInstance(projectionType.getClassLoader(), new Class<?>[]{projectionType},
                        (proxy, method, args) -> {
                            if (projected != null) {
                                projected.add(event.getFormSubmissionId());
                            }
                            if (PrEP_FOLLOWUP_VISIT.equals(event.getEventType())) {
                                db.execSQL("INSERT INTO ec_prep_followup (base_entity_id, entity_id) VALUES (?, ?)",
                                        new Object[]{event.getFormSubmissionId(), CLIENT});
                            } else if (PrEPVisitsUtil.TEST_RESULTS_EVENT.equals(event.getEventType())) {
                                JSONObject wire = new JSONObject(readFixtureEvent(event.getFormSubmissionId()));
                                wire.remove("eventDate");
                                var companion = GSON.fromJson(wire.toString(), org.smartregister.domain.Event.class);
                                assertTrue(PrEPCreatinineRegistration.isCreatinine(companion));
                                assertFalse(PrEPCreatinineRegistration.apply(db, companion));
                                // Numeric results are read from the specimen ledger, even with a blank legacy category.
                                String specimen = companion.getDetails().get(PrEPCreatinineRegistration.LINK_VISIT) + "-crcl";
                                db.execSQL("INSERT INTO ec_prep_hepatitis_and_crcl_test_results"
                                                + " (entity_id, base_entity_id, form_submission_id, test_type)"
                                                + " VALUES (?, ?, ?, 'crcl')",
                                        new Object[]{CLIENT, specimen, companion.getFormSubmissionId()});
                            } else {
                                assertEquals(Constants.EVENT_TYPE.PrEP_CLIENT_NOT_ELIGIBLE, event.getEventType());
                            }
                            db.execSQL("UPDATE event SET syncStatus = 'Unsynced' WHERE formSubmissionId = ?",
                                    new Object[]{event.getFormSubmissionId()});
                            return null;
                        });
                assertEquals(true, apply.invoke(null, db, event, project, (Runnable) () -> {}));
            }
            return null;
        }).when(processor).processClient(org.mockito.ArgumentMatchers.anyList());
        inject(KvpLibrary.class, KvpLibrary.getInstance(), "syncHelper", helper);
        inject(KvpLibrary.class, KvpLibrary.getInstance(), "clientProcessorForJava", processor);
    }

    private static JSONObject visitTypeObservation(String field, String value) throws Exception {
        return new JSONObject().put("key", field).put("value", value).put("type", "native_radio")
                .put("openmrs_entity", "concept").put("openmrs_entity_id", field);
    }

    private PrEPVisitInteractor.SaveOutcome submitDraft(Visit draft) throws Exception {
        AtomicReference<PrEPVisitInteractor.SaveOutcome> outcome = new AtomicReference<>();
        draftInteractor(draft).submitSelectedVisit((result, visit, submission) -> outcome.set(result));
        return outcome.get();
    }

    private PrEPVisitInteractor draftInteractor(Visit draft) throws Exception {
        var interactor = new PrEPVisitInteractor(PrEPVisitInteractor.deviceDay(
                new Date(DateTimeUtils.currentTimeMillis()), TimeZone.getDefault()), false,
                draft.getVisitId(), draft.getFormSubmissionId());
        MemberObject member = mock(MemberObject.class);
        when(member.getBaseEntityId()).thenReturn(CLIENT);
        when(member.getGender()).thenReturn("Male");
        inject(BaseKvpVisitInteractor.class, interactor, "memberObject", member);
        inject(BaseKvpVisitInteractor.class, interactor, "context", RuntimeEnvironment.getApplication());
        inject(BaseKvpVisitInteractor.class, interactor, "appExecutors",
                new AppExecutors(Runnable::run, Runnable::run, Runnable::run));
        inject(PrEPVisitInteractor.class, interactor, "clientVisitType", "returning_client");
        inject(PrEPVisitInteractor.class, interactor, "callBack", mock(BaseKvpVisitContract.InteractorCallBack.class));
        return interactor;
    }

    private Visit refusedHistoryDraft() throws Exception {
        long now = Instant.now().toEpochMilli();
        assertTrue(SystemClock.setCurrentTimeMillis(now));
        long service = now - TimeUnit.DAYS.toMillis(2);
        DateTimeUtils.setCurrentMillisFixed(service);
        var zone = org.joda.time.DateTimeZone.forID("Africa/Dar_es_Salaam");
        var day = new LocalDate(service, zone);
        var dates = org.joda.time.format.DateTimeFormat.forPattern("dd-MM-yyyy");
        Visit original = draft("refused-reason-revision", "returning_client",
                obs("diabetes_screening", "screened"),
                new Obs("concept", "text", PrEPScreeningDiabetes.GLUCOSE, "", List.of("11.0"),
                        List.of(), null, PrEPScreeningDiabetes.SCREENED_GLUCOSE),
                obs("prep_status", "not_initiated"), obs("reasons_not_initiating_prep", "not_ready_to_start"),
                obs("condoms_given", "no"), obs("next_visit_date", dates.print(day.plusDays(1))),
                obs("client_weight", "60"), obs("prep_hiv_result", "negative"),
                obs("tested_crcl", "yes"), obs(GIVEN, "yes"), obs("prep_crcl_documented_specimen", "yes"),
                obs("prep_crcl_collection_documented", "yes"), obs("prep_crcl_collection_day", dates.print(day)),
                obs("prep_crcl_method", "lab"), obs("prep_crcl_lab_ml_min", "80"),
                obs("prep_crcl_canonical_ml_min", "80"), obs("prep_crcl_exact_outcome", "at_least_60"));
        String visit = original.getVisitId();
        String primary = original.getFormSubmissionId();
        String specimen = visit + "-crcl";
        Event source = GSON.fromJson(original.getJson(), Event.class);
        source.addDetails(PrEPCreatinineRegistration.LINK_VISIT, visit);
        String sourceJson = historyFixtureJson(source, service);
        db.execSQL("UPDATE visits SET visit_json = ?, pre_processed = '', processed = 1 WHERE visit_id = ?",
                new Object[]{sourceJson, visit});
        db.execSQL("UPDATE prep_visit_state SET submitted = 1 WHERE visit_id = ?", new Object[]{visit});
        db.execSQL("INSERT INTO event VALUES (?, ?, ?, 'Synced', ?, NULL)",
                new Object[]{primary, CLIENT, PrEP_FOLLOWUP_VISIT, sourceJson});
        String companionId = java.util.UUID.nameUUIDFromBytes(("prep:crcl:" + primary)
                .getBytes(StandardCharsets.UTF_8)).toString();
        var companion = new org.smartregister.domain.Event().withBaseEntityId(CLIENT)
                .withFormSubmissionId(companionId).withEventType(PrEPVisitsUtil.TEST_RESULTS_EVENT)
                .withEntityType("ec_prep_hepatitis_and_crcl_test_results");
        companion.addDetails(PrEPCreatinineRegistration.LINK_VISIT, visit);
        companion.addDetails("prep_crcl_capture_submission_v1", primary);
        for (Obs observation : List.of(obs("visit_id", specimen), obs("test_type", "crcl"))) {
            companion.addObs(GSON.fromJson(GSON.toJson(observation), org.smartregister.domain.Obs.class));
        }
        db.execSQL("INSERT INTO event VALUES (?, ?, ?, 'Synced', ?, NULL)",
                new Object[]{companionId, CLIENT, PrEPVisitsUtil.TEST_RESULTS_EVENT, GSON.toJson(companion)});
        var apply = PrEPCreatinineRegistration.class.getDeclaredMethod("applyDownloaded", SQLiteDatabase.class,
                org.smartregister.domain.Event.class,
                Class.forName("org.smartregister.chw.hf.sync.utils.PrEPCreatinineMutation$Decoder"));
        apply.setAccessible(true);
        apply.invoke(null, db, companion, null);
        db.execSQL("INSERT INTO ec_prep_hepatitis_and_crcl_test_results (entity_id, base_entity_id, form_submission_id, test_results, test_date, test_type) VALUES (?, ?, ?, ?, ?, 'crcl')",
                new Object[]{CLIENT, specimen, companionId, "normal", dates.print(day)});

        PrEPVisitRevisions.linkReplacement(source, primary);
        source.setFormSubmissionId("refused-history-replacement");
        source.getObs().removeIf(item -> "reasons_not_initiating_prep".equals(item.getFormSubmissionField()));
        source.addObs(obs("reasons_not_initiating_prep", "continue_with_counselling"));
        Visit revised = NCUtil.eventToVisit(source, visit);
        revised.setDate(new Date(service));
        revised.setCreatedAt(new Date(service));
        revised.setUpdatedAt(new Date(service));
        revised.setJson(historyFixtureJson(source, service));
        revised.setPreProcessedJson(revised.getJson());
        PrEPVisitRevisions.replace(visits, visits.getPrEPVisit(CLIENT, visit, primary), revised);
        var reopen = PrEPProcessingReceipt.class.getDeclaredMethod("reopenRefusedCollection",
                SQLiteDatabase.class, Visit.class);
        reopen.setAccessible(true);
        assertEquals(true, reopen.invoke(null, db, revised));
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        return visits.getPrEPVisit(CLIENT, visit, revised.getFormSubmissionId());
    }

    private static String historyFixtureJson(Event event, long recordedAt) throws Exception {
        String utc = new org.joda.time.DateTime(recordedAt, org.joda.time.DateTimeZone.UTC)
                .toString("yyyy-MM-dd'T'HH:mm:ss.SSSZZ");
        return new JSONObject(GSON.toJson(event)).put("eventDate", utc).toString();
    }

    @Test
    public void previouslySavedGlucoseRoundTrips() throws Exception {
        assertPreviouslySavedGlucose("11.0001", true);
    }

    @Test
    public void previouslySavedNormalGlucoseRoundTrips() throws Exception {
        assertPreviouslySavedGlucose("11.0000", false);
    }

    private void assertPreviouslySavedGlucose(String glucose, boolean high) throws Exception {
        long clinicInstant = Instant.now().toEpochMilli();
        assertTrue(SystemClock.setCurrentTimeMillis(clinicInstant));
        DateTimeUtils.setCurrentMillisProvider(() -> Instant.now().toEpochMilli());
        Visit initial = olderGlucoseDraft(glucose, high);
        String treatmentCode = high ? "referred" : null;
        var oldAssessment = PrEPDiabetesScreening.readDraft(visits,
                visits.getPrEPVisit(CLIENT, initial.getVisitId(), initial.getFormSubmissionId()));
        assertNotNull(oldAssessment);
        assertEquals(glucose, oldAssessment.glucose);
        assertEquals(high, oldAssessment.diabetesContext);

        Visit saved;
        try (Screening screening = launch(initial, "returning_client", "en")) {
            var form = screening.form();
            assertEquals(glucose, widget(form, EditText.class, PrEPScreeningDiabetes.SCREENED_GLUCOSE, null)
                    .getText().toString());
            assertTrue(widget(form, View.class, high ? "diabetes_high" : "diabetes_normal", null).isShown());
            assertEquals(high, widget(form, View.class, "diabetes_treatment_new", null).isShown());
            assertEquals(high, widget(form, RadioButton.class, "diabetes_treatment_new", "referred").isChecked());
            finishGlucoseReopenAnswers(form);
            assertCurrentRenalGlucose(form, glucose, high);
            saved = screening.save();
        }
        assertEquals(glucose, answer(saved, PrEPScreeningDiabetes.SCREENED_GLUCOSE));
        assertEquals(treatmentCode, answer(saved, "diabetes_treatment"));

        var renal = PrEPCreatinineRestrictionEvidence.evaluate(visits, saved, GSON.fromJson(saved.getJson(), Event.class),
                VisitUtils.getVisitGroups(details.getPrEPVisitDetails(saved.getVisitId())),
                PrEPScreeningHivHistory.clinicDay(clinicInstant));
        assertEquals("screened", renal.diabetesAssessmentCode);
        assertEquals(PrEPCreatinineRestrictionEvidence.Finding.ABSENT, renal.diabetesWithoutQualifyingClearance);

        try (Screening reopened = launch(saved, "returning_client", "sw")) {
            assertEquals(glucose, widget(reopened.form(), EditText.class, PrEPScreeningDiabetes.SCREENED_GLUCOSE, null)
                    .getText().toString());
            var visitType = mock(BaseKvpVisitAction.class);
            when(visitType.getActionStatus()).thenReturn(BaseKvpVisitAction.Status.COMPLETED);
            reopened.host.addVisitType(visitType);
            reopened.host.submitVisit();
            assertTrue(reopened.host.error, reopened.host.closedAfterSubmit);
        }
        Visit submitted = visits.getLatestPrEPVisitOutsideDrafts(CLIENT);
        assertEquals(saved.getVisitId(), submitted.getVisitId());
        assertEquals(glucose, PrEPDiabetesScreening.readSubmitted(visits, submitted).glucose);
        processGlucoseFixture(submitted);
        Visit processed = visits.getPrEPVisit(CLIENT, submitted.getVisitId(), submitted.getFormSubmissionId());
        assertTrue(processed.getProcessed());
        assertEquals(glucose, answer(processed, PrEPScreeningDiabetes.SCREENED_GLUCOSE));
        assertEquals(treatmentCode, answer(processed, "diabetes_treatment"));
        assertEquals(List.of(glucose), details.getPrEPVisitDetails(processed.getVisitId()).stream()
                .filter(detail -> PrEPScreeningDiabetes.SCREENED_GLUCOSE.equals(detail.getVisitKey()))
                .map(detail -> detail.getDetails()).collect(java.util.stream.Collectors.toList()));
    }

    @Test
    public void replacingOrClearingSavedGlucoseCannotUseTheOldAssessment() throws Exception {
        Visit initial = olderGlucoseDraft("11.0001", true);
        try (Screening screening = launch(initial, "returning_client", "sw")) {
            var form = screening.form();
            finishGlucoseReopenAnswers(form);
            EditText reading = widget(form, EditText.class, PrEPScreeningDiabetes.SCREENED_GLUCOSE, null);
            reading.setText("11.0002");
            settleGlucoseRules(form);
            assertFalse(widget(form, View.class, "diabetes_high", null).isShown());
            assertFalse(widget(form, View.class, "diabetes_treatment_new", null).isShown());
            PrEPPreferredTypeFormTest.assertRejected(form, PrEPScreeningDiabetes.SCREENED_GLUCOSE,
                    "Tumia herufi zisizozidi tano kwa kiwango cha sukari, pamoja na nukta ya desimali.");
            assertEquals("11.0001", answer(visits.getPrEPVisit(CLIENT, initial.getVisitId(),
                    initial.getFormSubmissionId()), PrEPScreeningDiabetes.SCREENED_GLUCOSE));

            reading.setText("");
            settleGlucoseRules(form);
            assertFalse(widget(form, View.class, "diabetes_high", null).isShown());
            assertFalse(widget(form, View.class, "diabetes_normal", null).isShown());
            reading.setText("11.0");
            settleGlucoseRules(form);
            assertTrue(widget(form, View.class, "diabetes_normal", null).isShown());
            assertFalse(widget(form, View.class, "diabetes_treatment_new", null).isShown());
            finishGlucoseReopenAnswers(form);
            assertCurrentRenalGlucose(form, "11.0", false);
            Visit changed = screening.save();
            assertEquals("11.0", answer(changed, PrEPScreeningDiabetes.SCREENED_GLUCOSE));
            assertNull(answer(changed, "diabetes_treatment"));
        }
    }

    private static void finishGlucoseReopenAnswers(KvpJsonWizardFormActivity form) {
        select(form, "hypertension_screening", "not_screened");
        select(form, "prep_known_kidney_disease", "no");
        select(form, "nephrotoxic_drugs", "no");
        finishEligibleAnswers(form);
        if (widget(form, RadioButton.class, "tested_crcl", "no").isShown()) {
            select(form, "tested_crcl", "no");
        }
    }

    private Visit olderGlucoseDraft(String glucose, boolean high) throws Exception {
        List<Obs> observations = new ArrayList<>(List.of(
                obs("prep_status", "discontinued_quit"),
                obs("condoms_given", "no"),
                obs("diabetes_screening", "screened"),
                new Obs("concept", "text", PrEPScreeningDiabetes.GLUCOSE, "", List.of(glucose),
                        List.of(), null, PrEPScreeningDiabetes.SCREENED_GLUCOSE)));
        if (high) {
            observations.add(obs("diabetes_treatment", "referred"));
        }
        return draft("earlier-reading", "returning_client", observations.toArray(new Obs[0]));
    }

    private static void assertCurrentRenalGlucose(KvpJsonWizardFormActivity form, String glucose, boolean high)
            throws Exception {
        JSONObject live = form.getmJSONObject();
        String recorded = live.getJSONObject("global").optString(PrEPScreeningDiabetes.RECORDED_SCREENED_GLUCOSE);
        assertEquals(high, PrEPCreatinineScreeningAlerts.testDue("", false, true, false,
                "screened", glucose, recorded));
        assertEquals(!high, PrEPCreatinineFollowUp.shouldOfferTest(false, true, false,
                "yes", "screened", glucose, "60", recorded));
        assertFalse(PrEPCreatinineFollowUp.shouldOfferTest(false, true, false,
                "yes", "screened", "", "60", recorded));
        assertFalse(PrEPCreatinineFollowUp.shouldOfferTest(false, true, false,
                "yes", "screened", "11.0002", "60", recorded));
        assertFalse(PrEPInitiationRestrictionNotice.activeScreeningReasons(live)
                .contains(PrEPScreeningInjectableRestriction.Reason.DIABETES_WITHOUT_QUALIFYING_CLEARANCE));
    }
}
