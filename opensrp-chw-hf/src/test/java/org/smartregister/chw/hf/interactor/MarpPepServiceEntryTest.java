package org.smartregister.chw.hf.interactor;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.google.gson.Gson;
import com.vijay.jsonwizard.fragments.JsonFormFragment;

import io.github.softmedtanzania.MaskedEditText;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.CoreLibrary;
import org.smartregister.chw.anc.AncLibrary;
import org.smartregister.chw.core.sync.CoreClientProcessor;
import org.smartregister.chw.hf.HealthFacilityApplication;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.kvp.KvpHealthEducationHelper;
import org.smartregister.chw.hf.activity.KvpBioMedicalServiceActivity;
import org.smartregister.chw.hf.activity.KvpProfileActivity;
import org.smartregister.chw.hf.activity.KvpServiceActivity;
import org.smartregister.chw.hf.activity.KvpStructuralServiceActivity;
import org.smartregister.chw.hf.activity.MarpHtsFormActivity;
import org.smartregister.chw.hf.activity.PrEPRegisterActivity;
import org.smartregister.chw.hf.dao.HfKvpDao;
import org.smartregister.chw.hf.listener.KvpServiceActionHandler;
import org.smartregister.chw.hf.schedulers.HfScheduleTaskExecutor;
import org.smartregister.chw.hf.sync.HfClientProcessor;
import org.smartregister.chw.hf.utils.MarpBiomedicalCompletion;
import org.smartregister.chw.hf.utils.MarpEnrollmentDate;
import org.smartregister.chw.hf.utils.MarpHts;
import org.smartregister.chw.hf.utils.MarpPep;
import org.smartregister.chw.hf.utils.MarpPrepRegistrationEntry;
import org.smartregister.chw.hf.utils.MarpPrepRegistrationReadback;
import org.smartregister.chw.hf.utils.MarpPregnancyScreening;
import org.smartregister.chw.hf.utils.MarpPregnancyStatus;
import org.smartregister.chw.hf.utils.MarpVisitCategories;
import org.smartregister.chw.hf.utils.MarpVisitStatus;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.activity.BaseKvpVisitActivity;
import org.smartregister.chw.kvp.adapter.BaseServiceCardAdapter;
import org.smartregister.chw.kvp.dao.KvpDao;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.domain.ServiceCard;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.AppExecutors;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.KvpVisitsUtil;
import org.smartregister.chw.kvp.util.MarpVisitProcessing;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.domain.Client;
import org.smartregister.domain.db.EventClient;
import org.smartregister.domain.jsonmapping.ClientClassification;
import org.smartregister.domain.jsonmapping.Table;
import org.smartregister.family.FamilyLibrary;
import org.smartregister.family.activity.FamilyWizardFormActivity;
import org.smartregister.family.domain.FamilyMetadata;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.repository.BaseRepository;
import org.smartregister.repository.EventClientRepository;
import org.smartregister.repository.Repository;
import org.smartregister.sync.helper.ECSyncHelper;
import org.smartregister.util.Cache;
import org.smartregister.util.JsonFormUtils;
import org.smartregister.util.LangUtils;
import org.smartregister.view.activity.DrishtiApplication;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.robolectric.Shadows.shadowOf;
import static org.smartregister.chw.hf.utils.MarpPregnancyStatus.BREASTFEEDING;
import static org.smartregister.chw.hf.utils.MarpPregnancyStatus.NEITHER;
import static org.smartregister.chw.hf.utils.MarpPregnancyStatus.PREGNANT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.*;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, manifest = Config.NONE, sdk = 28, shadows = {
        MarpPepScreeningAdmissionTest.DaoRows.class, MarpPepServiceEntryTest.MemberData.class,
        MarpPepScreeningAdmissionTest.CloudantStore.class, MarpPepScreeningAdmissionTest.StockForms.class,
        MarpPepServiceEntryTest.HostDatabase.class, MarpPepServiceEntryTest.InlineExecutors.class
})
public class MarpPepServiceEntryTest {
    private static final String CLIENT = "synthetic-shared-pep";
    private static final String BIO = KVP_BIO_MEDICAL_SERVICE_VISIT;
    private static final String STRUCTURAL = KVP_STRUCTURAL_SERVICE_VISIT;
    private static final String BIO_TABLE = "ec_kvp_bio_medical_services";
    private static final String STRUCTURAL_TABLE = "ec_kvp_structural_services";
    private static final String BEHAVIORAL_TABLE = "ec_kvp_behavioral_services";
    private static final String OTHER_TABLE = "ec_kvp_other_services";
    private static final String CTC_ID = "99-99-9999-999999";
    private static final String CTC_ENROLLED = "ctc_enrolled";
    private static final String CTC_WITH_ART = "enrolled_and_on_arv";
    private static final String CTC_WITHOUT_ART = "enrolled_but_not_on_arv";
    private SQLiteDatabase db;
    private android.database.sqlite.SQLiteDatabase hostDb;
    private Locale originalLocale;
    private VisitRepository repository;
    private HfClientProcessor processor;
    private KvpLibrary previousKvpLibrary;

    @Before public void bindFixture() throws Exception {
        previousKvpLibrary = ReflectionHelpers.getStaticField(KvpLibrary.class, "instance");
        MemberData.gender = Constants.MALE;
        MemberData.group = "";
        originalLocale = Locale.getDefault();
        selectLanguage("en");
        MarpPepScreeningAdmissionTest.DaoRows.hivResult = "";
        hostDb = android.database.sqlite.SQLiteDatabase.create(null);
        db = Shadow.newInstanceOf(SQLiteDatabase.class);
        ((HostDatabase) Shadow.extract(db)).database = hostDb;
        VisitRepository.createTable(db);
        VisitDetailsRepository.createTable(db);
        db.execSQL(VisitRepository.ADD_VISIT_GROUP_COLUMN);
        db.execSQL("CREATE TABLE event (formSubmissionId TEXT PRIMARY KEY, baseEntityId TEXT, eventType TEXT, syncStatus TEXT, json TEXT)");
        for (String table : List.of(BIO_TABLE, STRUCTURAL_TABLE, BEHAVIORAL_TABLE, OTHER_TABLE)) {
            db.execSQL("CREATE TABLE " + table + " (base_entity_id TEXT PRIMARY KEY, entity_id TEXT)");
        }
        db.execSQL("CREATE TABLE ec_family_member (dob TEXT)");
        repository = new VisitRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return db; }
            @Override public SQLiteDatabase getWritableDatabase() { return db; }
        };
        VisitDetailsRepository details = new VisitDetailsRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return db; }
            @Override public SQLiteDatabase getWritableDatabase() { return db; }
        };

        org.smartregister.Context core = mock(org.smartregister.Context.class);
        AllSharedPreferences prefs = mock(AllSharedPreferences.class);
        when(prefs.fetchRegisteredANM()).thenReturn("synthetic-provider");
        when(prefs.fetchDefaultLocalityId(anyString())).thenReturn("synthetic-facility");
        when(core.allSharedPreferences()).thenReturn(prefs);
        when(core.updateApplicationContext(any())).thenReturn(core);
        when(core.typefaceCache()).thenReturn(new Cache<>());
        when(core.applicationContext()).thenReturn(RuntimeEnvironment.getApplication());
        EventClientRepository events = mock(EventClientRepository.class);
        doAnswer(call -> {
            db.execSQL("UPDATE event SET syncStatus = ? WHERE formSubmissionId = ? AND syncStatus = ?",
                    new Object[]{BaseRepository.TYPE_Unsynced, call.getArgument(0), BaseRepository.TYPE_Unprocessed});
            return null;
        }).when(events).markEventAsProcessed(anyString());
        when(core.getEventClientRepository()).thenReturn(events);
        CoreLibrary.reset(core);
        FamilyLibrary.init(core, new FamilyMetadata(FamilyWizardFormActivity.class,
                FamilyWizardFormActivity.class, null, "", false), 67, 32);
        set(HfScheduleTaskExecutor.class, null, "scheduleTaskExecutor", mock(HfScheduleTaskExecutor.class));

        ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", null);
        KvpLibrary.init(core, null, 67, 32);
        KvpLibrary.getInstance().setSubmitOnSave(false);
        set(KvpLibrary.class, KvpLibrary.getInstance(), "visitRepository", repository);
        set(KvpLibrary.class, KvpLibrary.getInstance(), "visitDetailsRepository", details);
        AncLibrary.init(core, null, 67, 32);
        var ancVisits = new org.smartregister.chw.anc.repository.VisitRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return db; }
            @Override public SQLiteDatabase getWritableDatabase() { return db; }
        };
        var ancDetails = new org.smartregister.chw.anc.repository.VisitDetailsRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return db; }
            @Override public SQLiteDatabase getWritableDatabase() { return db; }
        };
        set(AncLibrary.class, AncLibrary.getInstance(), "visitRepository", ancVisits);
        set(AncLibrary.class, AncLibrary.getInstance(), "visitDetailsRepository", ancDetails);

        Repository appRepository = mock(Repository.class);
        when(appRepository.getWritableDatabase()).thenAnswer(call -> db);
        when(appRepository.getReadableDatabase()).thenAnswer(call -> db);
        HealthFacilityApplication app = mock(HealthFacilityApplication.class);
        when(app.getRepository()).thenReturn(appRepository);
        set(DrishtiApplication.class, null, "mInstance", app);

        var constructor = HfClientProcessor.class.getDeclaredConstructor(Context.class);
        constructor.setAccessible(true);
        processor = spy(constructor.newInstance(RuntimeEnvironment.getApplication()));
        set(CoreClientProcessor.class, processor, "classification", new ClientClassification());
        set(CoreClientProcessor.class, processor, "vaccineTable", new Table());
        set(CoreClientProcessor.class, processor, "serviceTable", new Table());
        set(CoreClientProcessor.class, processor, "serviceTables", Collections.emptyMap());
        doNothing().when(processor).replayRetainedCreatinineMutations();
        doAnswer(call -> {
            org.smartregister.domain.Event event = call.getArgument(0);
            processor.completeProcessing(event); // client-core may acknowledge before classification
            if (PrEP_REGISTRATION.equals(event.getEventType())) {
                db.execSQL("INSERT INTO ec_prep_register VALUES (?, ?)", new Object[]{event.getBaseEntityId(), "yes"});
            } else {
                db.execSQL("INSERT OR REPLACE INTO " + projectionTable(event.getEventType()) + " VALUES (?, ?)",
                        new Object[]{event.getFormSubmissionId(), event.getBaseEntityId()});
            }
            return true;
        }).when(processor).processEvent(any(), any(), any());
        KvpLibrary.getInstance().setClientProcessorForJava(processor);
        ECSyncHelper lookup = mock(ECSyncHelper.class);
        when(lookup.getEvents(anyList())).thenAnswer(call -> {
            List<String> ids = call.getArgument(0);
            return Collections.singletonList(readEvent(ids.get(0)));
        });
        doAnswer(call -> {
            JSONObject json = call.getArgument(1);
            insertAudit(JsonFormUtils.gson.fromJson(json.toString(), Event.class), JsonFormUtils.gson);
            return null;
        }).when(lookup).addEvent(anyString(), any(JSONObject.class));
        doAnswer(call -> {
            JSONObject json = call.getArgument(1);
            insertAudit(JsonFormUtils.gson.fromJson(json.toString(), Event.class), JsonFormUtils.gson);
            return null;
        }).when(lookup).addEvent(anyString(), any(JSONObject.class), eq(BaseRepository.TYPE_Unprocessed));
        when(lookup.getEvents(any(Date.class), eq(BaseRepository.TYPE_Unprocessed))).thenAnswer(call -> {
            List<EventClient> pending = new ArrayList<>();
            try (Cursor rows = db.rawQuery("SELECT formSubmissionId FROM event WHERE syncStatus = ?",
                    new String[]{BaseRepository.TYPE_Unprocessed})) {
                while (rows.moveToNext()) pending.add(readEvent(rows.getString(0)));
            }
            return pending;
        });
        set(KvpLibrary.class, KvpLibrary.getInstance(), "syncHelper", lookup);

        org.smartregister.util.FormUtils forms = mock(org.smartregister.util.FormUtils.class);
        when(forms.getFormJson(anyString())).thenAnswer(call -> new JSONObject(Files.readString(
                Path.of("src/main/assets/json.form", call.getArgument(0) + ".json"))));
        set(org.smartregister.util.FormUtils.class, null, "instance", forms);
    }

    @After public void closeFixture() throws Exception {
        try {
            shadowOf(Looper.getMainLooper()).idle();
            if (hostDb != null) hostDb.close();
            selectLanguage(originalLocale.getLanguage());
        } finally {
            ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", previousKvpLibrary);
        }
    }

    @Test public void laterBiomedicalHtsSavesKitYesInEnglishAndKeepsOriginalPositive() throws Exception {
        assertKitOnlyVisit("en", "yes", "positive");
    }

    @Test public void laterBiomedicalHtsSavesKitNoInKiswahiliAfterAnInterveningBlankVisit() throws Exception {
        assertKitOnlyVisit("sw", "no", "known_positive");
    }

    @Test public void confirmedPositiveStartsAtCtcEnrollmentAndAsksAgainAfterNo() throws Exception {
        configureBiomedical407();
        storeHtsEvidence(htsEvent(CLIENT, BIO, "no-ctc-enrollment", 3, Map.of(
                "hiv_status", "positive", MarpHts.CTC_NUMBER, CTC_ID)), true, true);
        MarpPepScreeningAdmissionTest.DaoRows.hivResult = "positive";
        try (Card card = ordinary(BIO, null); var wizard = openHts(card)) {
            MarpHtsFormActivity form = wizard.get();
            assertCtcEnrollmentEntry(form, "Has the client been enrolled in CTC services?");
            assertFalse(form.getFormDataView("step1:ctc_number").isShown());
            selectHts(form, CTC_ENROLLED, "yes");
            assertSingleKitQuestion(form);
            selectHts(form, MarpHts.CTC_SERVICES, CTC_WITH_ART);
            enterCtcNumber(form);
            selectHts(form, CTC_ENROLLED, "no");
            assertFalse(form.getFormDataView("step1:ctc_number").isShown());
            assertSingleKitQuestion(form);
            selectHts(form, MarpHts.KITS_DISTRIBUTED, "yes");
            saveHts(card, form);
            submitHts(card);
        }
        Visit saved = processHtsFollowUp("yes");
        Event event = MarpPepVisitInteractor.readEvent(saved);
        assertEquals(List.of("no"), observations(event, CTC_ENROLLED));
        assertEquals(List.of(), observations(event, MarpHts.CTC_SERVICES));
        assertEquals(List.of(), observations(event, MarpHts.CTC_NUMBER));
        try (Card card = history(saved); var wizard = openHts(card)) {
            assertTrue(radio(wizard.get(), CTC_ENROLLED, "no").isChecked());
            assertTrue(radio(wizard.get(), MarpHts.KITS_DISTRIBUTED, "yes").isChecked());
        }

        moveHtsToYesterday(saved);
        try (Card card = ordinary(BIO, null); var wizard = openHts(card)) {
            assertCtcEnrollmentEntry(wizard.get(), "Has the client been enrolled in CTC services?");
        }
    }

    @Test public void confirmedPositiveCanRecordCtcEnrollmentAndNumberWithoutRepeatingHivTesting() throws Exception {
        selectLanguage("sw");
        configureBiomedical407();
        storeHtsEvidence(htsEvent(CLIENT, BIO, "pending-ctc", 3, Map.of("hiv_status", "known_positive")), true, true);
        try (Card card = ordinary(BIO, null); var wizard = openHts(card)) {
            MarpHtsFormActivity form = wizard.get();
            assertCtcEnrollmentEntry(form, "Je, mteja ameandikishwa katika huduma za CTC?");
            selectHts(form, CTC_ENROLLED, "yes");
            assertSingleKitQuestion(form);
            selectHts(form, MarpHts.CTC_SERVICES, CTC_WITHOUT_ART);
            enterCtcNumber(form);
            selectHts(form, MarpHts.KITS_DISTRIBUTED, "no");
            saveHts(card, form);
            submitHts(card);
        }
        Visit saved = processHtsFollowUp("no");
        Event event = MarpPepVisitInteractor.readEvent(saved);
        assertEquals(List.of("yes"), observations(event, CTC_ENROLLED));
        assertEquals(List.of(CTC_WITHOUT_ART), observations(event, MarpHts.CTC_SERVICES));
        assertEquals(List.of(CTC_ID), observations(event, MarpHts.CTC_NUMBER));
        moveHtsToYesterday(saved);
        try (Card card = ordinary(BIO, null); var wizard = openHts(card)) {
            assertKitQuestion(wizard.get(), "sw");
        }
    }

    @Test public void enrolledClientStartsAtCtcNumberAndNextVisitIsKitOnly() throws Exception {
        configureBiomedical407();
        Visit original = storeHtsEvidence(htsEvent(CLIENT, BIO, "blank-ctc-number", 3, Map.of(
                "hiv_status", "positive", MarpHts.CTC_SERVICES, CTC_WITH_ART, MarpHts.CTC_NUMBER, "  ")),
                true, true);
        try (Card card = ordinary(BIO, null); var wizard = openHts(card)) {
            MarpHtsFormActivity form = wizard.get();
            assertEquals(MarpHts.CTC_NUMBER, firstHtsField(form));
            assertNull(form.getFormDataView("step1:ctc_enrolled"));
            assertNull(form.getFormDataView("step1:hiv_status"));
            assertSingleKitQuestion(form);
            selectHts(form, MarpHts.KITS_DISTRIBUTED, "no");
            htsStep(form).save(false);
            assertEquals(Activity.RESULT_CANCELED, shadowOf(form).getResultCode());
            enterCtcNumber(form);
            saveHts(card, form);
            submitHts(card);
        }
        Visit saved = processHtsFollowUp("no");
        Event event = MarpPepVisitInteractor.readEvent(saved);
        assertEquals(List.of(), observations(event, CTC_ENROLLED));
        assertEquals(List.of(), observations(event, MarpHts.CTC_SERVICES));
        assertEquals(List.of(CTC_ID), observations(event, MarpHts.CTC_NUMBER));
        assertEquals(original.getJson(), repository.getVisitByVisitId(original.getVisitId()).getJson());
        try (Card card = history(saved); var wizard = openHts(card)) {
            assertEquals(CTC_ID, ((MaskedEditText) wizard.get().getFormDataView("step1:ctc_number")).getText().toString());
            assertTrue(radio(wizard.get(), MarpHts.KITS_DISTRIBUTED, "no").isChecked());
        }
        moveHtsToYesterday(saved);
        try (Card card = ordinary(BIO, null); var wizard = openHts(card)) {
            assertKitQuestion(wizard.get(), "en");
        }
    }

    private static void assertCtcEnrollmentEntry(MarpHtsFormActivity form, String label) throws Exception {
        assertEquals(CTC_ENROLLED, firstHtsField(form));
        assertEquals(label, field(form.getmJSONObject(), CTC_ENROLLED).getString("label"));
        assertTrue(radio(form, CTC_ENROLLED, "yes").isShown());
        assertTrue(radio(form, CTC_ENROLLED, "no").isShown());
        assertNull(form.getFormDataView("step1:tested_hiv"));
        assertNull(form.getFormDataView("step1:hiv_status"));
        assertSingleKitQuestion(form);
    }

    private static String firstHtsField(MarpHtsFormActivity form) throws Exception {
        return form.getmJSONObject().getJSONObject("step1").getJSONArray("fields").getJSONObject(0).getString("key");
    }

    private static void assertSingleKitQuestion(MarpHtsFormActivity form) throws Exception {
        JSONArray fields = form.getmJSONObject().getJSONObject("step1").getJSONArray("fields");
        int occurrences = 0;
        for (int i = 0; i < fields.length(); i++) {
            if (MarpHts.KITS_DISTRIBUTED.equals(fields.getJSONObject(i).getString("key"))) {
                occurrences++;
            }
        }
        assertEquals(1, occurrences);
        assertTrue(radio(form, MarpHts.KITS_DISTRIBUTED, "yes").isShown());
        assertTrue(radio(form, MarpHts.KITS_DISTRIBUTED, "no").isShown());
    }

    private static void enterCtcNumber(MarpHtsFormActivity form) throws Exception {
        MaskedEditText number = (MaskedEditText) form.getFormDataView("step1:ctc_number");
        assertTrue(number.isShown());
        number.requestFocus();
        number.onCreateInputConnection(new EditorInfo()).commitText(CTC_ID.replace("-", ""), 1);
        settleHts(form);
        assertEquals(CTC_ID, number.getText().toString());
    }

    private static void selectHts(MarpHtsFormActivity form, String field, String value) throws Exception {
        RadioButton choice = radio(form, field, value);
        assertTrue(field, choice.isShown());
        choice.performClick();
        settleHts(form);
    }

    private static void saveHts(Card card, MarpHtsFormActivity form) throws Exception {
        JsonFormFragment step = htsStep(form);
        step.save(false);
        assertEquals(step.getPresenter().getInvalidFields().keySet().toString(),
                Activity.RESULT_OK, shadowOf(form).getResultCode());
        card.result(R.string.kvp_hts, Activity.RESULT_OK, shadowOf(form).getResultIntent());
    }

    private void submitHts(Card card) throws Exception {
        assertEquals(BaseKvpVisitAction.Status.COMPLETED, card.action(R.string.kvp_hts).getActionStatus());
        JSONObject status = new JSONObject(card.action(R.string.kvp_client_status).getJsonPayload());
        field(status, "client_status").put("value", "return");
        field(status, MarpEnrollmentDate.ENROLLMENT_DATE).put("value", "01-01-2020");
        field(status, MarpPregnancyStatus.FIELD).put("value", PREGNANT);
        card.result(R.string.kvp_client_status, Activity.RESULT_OK, new Intent().putExtra("json", status.toString()));
        assertEquals(BaseKvpVisitAction.Status.COMPLETED, card.action(R.string.kvp_client_status).getActionStatus());
        card.submit(Activity.RESULT_OK);
    }

    private Visit processHtsFollowUp(String kitAnswer) throws Exception {
        Visit saved = repository.getLatestVisit(CLIENT, BIO);
        assertTrue(KvpVisitsUtil.isBiomedicalComplete(saved));
        process(saved, BIO_TABLE);
        Visit processed = repository.getVisitByVisitId(saved.getVisitId());
        assertEquals(MarpVisitProcessing.Outcome.LOCAL_SUCCESS, MarpVisitProcessing.getLocalOutcome(processed));
        Event event = MarpPepVisitInteractor.readEvent(processed);
        assertEquals(List.of(kitAnswer), observations(event, MarpHts.KITS_DISTRIBUTED));
        assertEquals(List.of(), observations(event, "hiv_status"));
        assertEquals(List.of(), observations(event, "tested_hiv"));
        assertEquals(0, count("SELECT COUNT(*) FROM event WHERE eventType = ?", "HIV Registration"));
        return processed;
    }

    private void moveHtsToYesterday(Visit visit) {
        Calendar yesterday = Calendar.getInstance();
        yesterday.add(Calendar.DATE, -1);
        db.execSQL("UPDATE visits SET visit_date = ? WHERE visit_id = ?",
                new Object[]{yesterday.getTimeInMillis(), visit.getVisitId()});
    }

    @Test public void interviewPositiveAndAnotherClientsBiomedicalPositiveLeaveNormalHts() throws Exception {
        Event screening = htsEvent(CLIENT, KVP_REGISTRATION, "screening", 3,
                Map.of("hiv_status_on_screening", "positive"));
        insertAudit(screening, new Gson());
        db.execSQL("ALTER TABLE event ADD COLUMN eventDate INTEGER");
        db.execSQL("ALTER TABLE event ADD COLUMN dateCreated INTEGER");
        db.execSQL("UPDATE event SET eventDate = ? WHERE formSubmissionId = ?",
                new Object[]{screening.getEventDate().getTime(), screening.getFormSubmissionId()});
        assertTrue(MarpPrepRegistrationReadback.hasPositiveEnrollmentScreening(repository, CLIENT));
        storeHtsEvidence(htsEvent("another-synthetic-client", BIO, "other-client", 2,
                Map.of("tested_hiv", "yes", "hiv_status", "positive", MarpHts.CTC_SERVICES, CTC_WITH_ART,
                        MarpHts.CTC_NUMBER, CTC_ID)), true, true);
        try (Card card = ordinary(BIO, null); var wizard = openHts(card)) {
            assertTrue(radio(wizard.get(), "tested_hiv", "yes").isShown());
            assertSingleKitQuestion(wizard.get());
        }
        storeHtsEvidence(htsEvent(CLIENT, BIO, "negative", 1,
                Map.of("tested_hiv", "yes", "hiv_status", "negative", MarpHts.CTC_SERVICES, CTC_WITH_ART,
                        MarpHts.CTC_NUMBER, CTC_ID)), true, true);
        try (Card card = ordinary(BIO, null)) {
            assertNotNull(field(new JSONObject(card.action(R.string.kvp_hts).getJsonPayload()), "tested_hiv"));
        }
    }

    @Test public void draftFailedAndNondefinitiveBiomedicalEvidenceLeaveNormalHts() throws Exception {
        Map<String, String> positive = Map.of("hiv_status", "positive",
                MarpHts.CTC_SERVICES, CTC_WITH_ART, MarpHts.CTC_NUMBER, CTC_ID);
        Event draft = htsEvent(CLIENT, BIO, "draft", 4, positive);
        draft.setFormSubmissionId(null);
        storeHtsEvidence(draft, false, false);
        Event failed = htsEvent(CLIENT, BIO, "failed", 3, positive);
        Visit failedVisit = storeHtsEvidence(failed, true, false);
        db.execSQL("CREATE TABLE marp_visit_projection_failure (visit_id TEXT, submission_id TEXT)");
        db.execSQL("INSERT INTO marp_visit_projection_failure VALUES (?, ?)",
                new Object[]{failedVisit.getVisitId(), failed.getFormSubmissionId()});
        assertEquals(MarpVisitProcessing.Outcome.PROJECTION_FAILED, MarpVisitProcessing.getLocalOutcome(failedVisit));
        storeHtsEvidence(htsEvent(CLIENT, BIO, "inconclusive", 2, Map.of("hiv_status", "inconclusive",
                MarpHts.CTC_SERVICES, CTC_WITH_ART, MarpHts.CTC_NUMBER, CTC_ID)),
                true, true);
        Event mismatched = htsEvent(CLIENT, BIO, "mismatched", 1, positive);
        Visit invalid = storeHtsEvidence(mismatched, true, true);
        db.execSQL("UPDATE visits SET visit_json = ? WHERE visit_id = ?", new Object[]{
                invalid.getJson().replace(CLIENT, "another-synthetic-client"), invalid.getVisitId()});
        assertEquals(MarpVisitProcessing.Outcome.UNVERIFIED, MarpVisitProcessing.getLocalOutcome(invalid));
        try (Card card = ordinary(BIO, null)) {
            assertNotNull(field(new JSONObject(card.action(R.string.kvp_hts).getJsonPayload()), "tested_hiv"));
        }
    }

    private void assertKitOnlyVisit(String language, String selection, String confirmed) throws Exception {
        selectLanguage(language);
        configureBiomedical407();
        String ctcStatus = "known_positive".equals(confirmed) ? CTC_WITH_ART : CTC_WITHOUT_ART;
        Visit original = storeHtsEvidence(htsEvent(CLIENT, BIO, "confirmed", 3, Map.of(
                "tested_hiv", "yes", "previous_hiv_testing_method", "hiv_cv_test",
                "testing_site", "facility", "hiv_status", confirmed, "kits_distributed", "no",
                MarpHts.CTC_SERVICES, ctcStatus, MarpHts.CTC_NUMBER, CTC_ID)), true, true);
        assertEquals(MarpVisitProcessing.Outcome.LOCAL_SUCCESS, MarpVisitProcessing.getLocalOutcome(original));
        String originalAudit = audit(original.getFormSubmissionId());
        try (Card history = history(original)) {
            JSONObject payload = new JSONObject(history.action(R.string.kvp_hts).getJsonPayload());
            assertEquals(confirmed, field(payload, "hiv_status").getString("value"));
            assertEquals("facility", field(payload, "testing_site").getString("value"));
            assertEquals(ctcStatus, field(payload, MarpHts.CTC_SERVICES).getString("value"));
            assertEquals(CTC_ID, field(payload, MarpHts.CTC_NUMBER).getString("value"));
        }
        if ("known_positive".equals(confirmed)) {
            storeHtsEvidence(htsEvent(CLIENT, BIO, "intervening", 1, Map.of("client_status", "return")),
                    true, true);
            Visit peer = NCUtil.eventToVisit(htsEvent(CLIENT, STRUCTURAL, "same-day-peer", 0,
                    Map.of("gbv_screening", "sexual_violence")), "same-day-peer");
            repository.addVisit(peer);
        } else {
            MarpPepScreeningAdmissionTest.DaoRows.hivResult = confirmed;
        }

        try (Card later = ordinary(BIO, null)) {
            if ("known_positive".equals(confirmed)) {
                later.pep(); // The existing PEP update still runs when HTS has no testing answers.
            }
            try (var wizard = openHts(later)) {
                MarpHtsFormActivity form = wizard.get();
                assertKitQuestion(form, language);
                JsonFormFragment step = htsStep(form);
                step.save(false);
                assertEquals("Kit provision is required", Activity.RESULT_CANCELED, shadowOf(form).getResultCode());
                radio(form, "kits_distributed", selection).performClick();
                settleHts(form);
                step.save(false);
                assertEquals(step.getPresenter().getInvalidFields().keySet().toString(),
                        Activity.RESULT_OK, shadowOf(form).getResultCode());
                later.result(R.string.kvp_hts, Activity.RESULT_OK, shadowOf(form).getResultIntent());
            }
            submitHts(later);
        }
        Visit submitted = repository.getLatestVisit(CLIENT, BIO);
        assertNotEquals(original.getVisitId(), submitted.getVisitId());
        Event saved = MarpPepVisitInteractor.readEvent(submitted);
        assertEquals(List.of(selection), observations(saved, "kits_distributed"));
        for (String field : List.of("tested_hiv", "previous_hiv_testing_method", "testing_site", "hiv_status",
                "ctc_services", "ctc_number", "prompt_for_hivst")) {
            assertEquals(field, List.of(), observations(saved, field));
        }
        assertTrue("Kit-only Biomedical cards can be processed", KvpVisitsUtil.isBiomedicalComplete(submitted));
        process(submitted, BIO_TABLE);
        Visit processed = repository.getVisitByVisitId(submitted.getVisitId());
        assertEquals(MarpVisitProcessing.Outcome.LOCAL_SUCCESS, MarpVisitProcessing.getLocalOutcome(processed));
        assertEquals(0, count("SELECT COUNT(*) FROM event WHERE eventType = ?", "HIV Registration"));
        assertEquals(original.getJson(), repository.getVisitByVisitId(original.getVisitId()).getJson());
        assertEquals(originalAudit, audit(original.getFormSubmissionId()));

        int writes = count("SELECT total_changes()");
        try (Card history = history(processed); var wizard = openHts(history)) {
            assertKitQuestion(wizard.get(), language);
            assertTrue(radio(wizard.get(), "kits_distributed", selection).isChecked());
        }
        assertEquals(writes, count("SELECT total_changes()"));
    }

    private static void assertKitQuestion(MarpHtsFormActivity form, String language) throws Exception {
        assertNull("The testing question must not be mounted", form.getFormDataView("step1:tested_hiv"));
        assertNull(form.getFormDataView("step1:previous_hiv_testing_method"));
        assertNull(form.getFormDataView("step1:testing_site"));
        assertNull(form.getFormDataView("step1:hiv_status"));
        assertNull(form.getFormDataView("step1:ctc_number"));
        JSONArray fields = form.getmJSONObject().getJSONObject("step1").getJSONArray("fields");
        assertEquals(2, fields.length());
        assertEquals("kits_distributed", fields.getJSONObject(0).getString("key"));
        assertEquals("prompt_for_hivst", fields.getJSONObject(1).getString("key"));
        assertEquals("toaster_notes", fields.getJSONObject(1).getString("type"));
        assertEquals("sw".equals(language) ? "Amepewa kitepe cha JIPIME" : "Received HIV Self-Testing (HIVST) Kit",
                fields.getJSONObject(0).getString("label"));
        assertTrue(radio(form, "kits_distributed", "yes").isShown());
        assertTrue(radio(form, "kits_distributed", "no").isShown());
        assertEquals("sw".equals(language) ? "Ndiyo" : "Yes", radio(form, "kits_distributed", "yes").getText());
        assertEquals("sw".equals(language) ? "Hapana" : "No", radio(form, "kits_distributed", "no").getText());
    }

    private static JsonFormFragment htsStep(MarpHtsFormActivity form) {
        JsonFormFragment step = (JsonFormFragment) form.getSupportFragmentManager()
                .findFragmentById(com.vijay.jsonwizard.R.id.container);
        assertNotNull(step);
        return step;
    }

    private static ActivityController<MarpHtsFormActivity> openHts(Card card) throws InterruptedException {
        card.activity.startForm(card.action(R.string.kvp_hts));
        Intent intent = shadowOf(card.activity).getNextStartedActivityForResult().intent;
        assertEquals(MarpHtsFormActivity.class.getName(), intent.getComponent().getClassName());
        ActivityController<MarpHtsFormActivity> controller = Robolectric.buildActivity(MarpHtsFormActivity.class, intent);
        controller.get().setTheme(R.style.HFTheme_NoActionBar);
        controller.setup();
        settleHts(controller.get());
        return controller;
    }

    private static void settleHts(FamilyWizardFormActivity form) throws InterruptedException {
        for (int i = 0; i < 2; i++) {
            CountDownLatch queued = new CountDownLatch(1);
            form.getAppExecutors().diskIO().execute(queued::countDown);
            assertTrue("HTS wizard tasks finished", queued.await(5, TimeUnit.SECONDS));
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private static Event htsEvent(String client, String type, String id, int daysAgo, Map<String, String> answers) {
        Calendar date = Calendar.getInstance();
        date.add(Calendar.DATE, -daysAgo);
        Event event = new Event();
        event.setBaseEntityId(client);
        event.setEventType(type);
        event.setEventDate(date.getTime());
        event.setFormSubmissionId("hts-" + id);
        answers.forEach((key, value) -> event.addObs(new Obs("concept", "text", key, "",
                List.of(value), List.of(value), null, key)));
        return event;
    }

    private Visit storeHtsEvidence(Event event, boolean accepted, boolean projected) throws Exception {
        Visit visit = NCUtil.eventToVisit(event, "visit-" + (event.getFormSubmissionId() == null
                ? "hts-draft" : event.getFormSubmissionId()));
        visit.setProcessed(accepted);
        repository.addVisit(visit);
        visit.getVisitDetails().values().forEach(details ->
                details.forEach(KvpLibrary.getInstance().visitDetailsRepository()::addVisitDetails));
        if (accepted) {
            insertAudit(event, new Gson());
        }
        if (projected) {
            db.execSQL("INSERT INTO " + BIO_TABLE + " VALUES (?, ?)",
                    new Object[]{event.getFormSubmissionId(), event.getBaseEntityId()});
            db.execSQL("UPDATE event SET syncStatus = ? WHERE formSubmissionId = ?",
                    new Object[]{BaseRepository.TYPE_Unsynced, event.getFormSubmissionId()});
        }
        return repository.getVisitByVisitId(visit.getVisitId());
    }

    @Test public void biomedical407OrdinarySubmitOffersProcessForTheSameOptionalCard() throws Exception {
        configureBiomedical407();
        Calendar today = Calendar.getInstance();
        KvpServiceActionHandler handler = new KvpServiceActionHandler();
        assertNull(MarpVisitStatus.findProcessableCard(repository, CLIENT, BIO, today, true));
        try (Card card = ordinary(BIO, null)) {
            JSONObject status = new JSONObject(card.action(R.string.kvp_client_status).getJsonPayload());
            field(status, "client_status").put("value", "new_client");
            field(status, MarpPregnancyStatus.FIELD).put("value", PREGNANT);
            card.result(R.string.kvp_client_status, Activity.RESULT_OK, new Intent().putExtra("json", status.toString()));
            JSONObject hts = new JSONObject(card.action(R.string.kvp_hts).getJsonPayload());
            field(hts, "tested_hiv").put("value", "yes");
            field(hts, "previous_hiv_testing_method").put("value", "hiv_cv_test");
            field(hts, "hiv_status").put("value", "negative");
            field(hts, "testing_site").put("value", "facility");
            field(hts, "kits_distributed").put("value", "no");
            card.result(R.string.kvp_hts, Activity.RESULT_OK, new Intent().putExtra("json", hts.toString()));
            card.submit(Activity.RESULT_OK);
        }
        Visit submitted = current(BIO);
        assertNotNull(submitted.getFormSubmissionId());
        assertFalse(submitted.getProcessed());
        assertNull(ordinaryIntent(BIO));
        assertEquals(0, count("SELECT COUNT(*) FROM event"));
        assertEquals(0, count("SELECT COUNT(*) FROM " + BIO_TABLE));
        Visit selected = MarpVisitStatus.findProcessableCard(repository, CLIENT, BIO, today, false);
        assertTrue("Process is offered for the submitted card", handler.canOfferProcessVisit(selected));
        assertEquals(submitted.getVisitId(), selected.getVisitId());
        assertEquals(submitted.getFormSubmissionId(), selected.getFormSubmissionId());
        assertEquals(submitted.getDate(), selected.getDate());
        try (var overview = Robolectric.buildActivity(Activity.class).setup()) {
            handler.confirmProcessVisit(overview.get(), CLIENT, selected, today, false);
            AlertDialog dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(dialog);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals(1, count("SELECT COUNT(*) FROM event"));
        assertEquals(1, count("SELECT COUNT(*) FROM " + BIO_TABLE + " WHERE base_entity_id = ? AND entity_id = ?",
                submitted.getFormSubmissionId(), CLIENT));
        assertFalse(handler.canOfferProcessVisit(MarpVisitStatus.findProcessableCard(repository, CLIENT, BIO, today, false)));
        KvpVisitsUtil.manualProcessVisit(selected);
        assertEquals(1, count("SELECT COUNT(*) FROM event"));
        Visit processed = current(BIO);
        assertEquals(submitted.getVisitId(), processed.getVisitId());
        assertEquals(submitted.getFormSubmissionId(), processed.getFormSubmissionId());
        assertEquals(submitted.getDate(), processed.getDate());
        Event saved = JsonFormUtils.gson.fromJson(audit(processed.getFormSubmissionId()), Event.class);
        assertEquals(List.of("new_visit"), observations(saved, "client_status"));
        assertEquals(List.of("negative"), observations(saved, "hiv_status"));
        assertEquals(List.of(PREGNANT), observations(saved, MarpPregnancyStatus.FIELD));
        for (String omitted : List.of("condoms_given", "tb_screening", "hep_b_testing", "hep_c_testing",
                "family_planning_service", "cervical_cancer_screening")) {
            assertTrue(omitted, observations(saved, omitted).isEmpty());
        }
    }

    @Test public void freshWhrHistoryNeedsBothApplicableServicesBeforeRegistration() throws Exception {
        assertEquals(MarpPrepRegistrationEntry.REGISTERED, freshWhrRegistration(false));
    }

    @Test public void completeWhrHistoryEditKeepsProcessAndUsesTheNewSubmission() throws Exception {
        assertEquals(MarpPrepRegistrationEntry.REGISTERED, freshWhrRegistration(true));
    }

    private MarpPrepRegistrationEntry freshWhrRegistration(boolean originalComplete) throws Exception {
        selectLanguage("en");
        configureBiomedical407();
        MemberData.group = "whr";
        set(KvpLibrary.class, KvpLibrary.getInstance(), "behavioralCompletion",
                (KvpLibrary.BehavioralCompletion) KvpHealthEducationHelper::isSavedEducationComplete);
        db.execSQL("ALTER TABLE event ADD COLUMN eventDate INTEGER");
        db.execSQL("ALTER TABLE event ADD COLUMN dateCreated INTEGER");
        db.execSQL("CREATE TABLE ec_prep_register (base_entity_id TEXT PRIMARY KEY, agreed_to_use_prep TEXT)");
        Event screening = htsEvent(CLIENT, KVP_REGISTRATION, "screening", 0,
                Map.of("hiv_status_on_screening", "positive"));
        insertAudit(screening, JsonFormUtils.gson);
        long registeredAt = screening.getEventDate().getTime();
        db.execSQL("UPDATE event SET syncStatus = ?, eventDate = ?, dateCreated = ? WHERE formSubmissionId = ?",
                new Object[]{BaseRepository.TYPE_Unsynced, registeredAt, registeredAt, screening.getFormSubmissionId()});
        assertTrue(MarpPrepRegistrationReadback.hasPositiveEnrollmentScreening(repository, CLIENT));

        try (Card card = ordinary(BIO, null)) {
            JSONObject status = new JSONObject(card.action(R.string.kvp_client_status).getJsonPayload());
            field(status, "client_status").put("value", "new_client");
            MarpVisitCategories.setSelection(field(status, "other_kvp_category"), Set.of("none"));
            card.result(R.string.kvp_client_status, Activity.RESULT_OK, new Intent().putExtra("json", status.toString()));
            if (originalComplete) {
                recordFamilyPlanning(card);
                recordCervicalScreening(card);
            }
            card.submit(Activity.RESULT_OK);
        }
        Visit original = current(BIO);
        List<Visit> others = List.of(
                stageWhrService(KVP_BEHAVIORAL_SERVICE_VISIT, "health_education_provided", "none"),
                stageWhrService(STRUCTURAL, "gbv_screening", "none"),
                stageWhrService(KVP_OTHER_SERVICE_VISIT, "other_services_referrals_provided", "none"));
        Calendar today = Calendar.getInstance();
        assertTrue(MarpVisitStatus.read(repository, CLIENT, today).isCompleteToday());
        for (Visit card : others) {
            process(card, projectionTable(card.getVisitType()));
        }
        if (originalComplete) {
            process(original, BIO_TABLE);
        } else {
            assertWhrUnprocessed(original, today);
        }

        saveWhrNegativeHts(original);
        Visit edited = current(BIO);
        assertEquals(MarpVisitProcessing.Outcome.STALE_OR_INVALID, MarpVisitProcessing.getLocalOutcome(original));
        assertWhrNegativeRevision(original, edited);
        try (Card card = history(edited); var wizard = openHts(card)) {
            assertTrue(radio(wizard.get(), "hiv_status", "negative").isChecked());
        }
        assertEquals(MarpVisitProcessing.Outcome.NOT_ENQUEUED, MarpVisitProcessing.getLocalOutcome(edited));
        assertEquals(MarpPrepRegistrationEntry.HIDDEN, MarpPrepRegistrationReadback.read(repository, CLIENT, 28, today));
        Calendar nextDay = (Calendar) today.clone();
        nextDay.add(Calendar.DATE, 1);
        assertEquals(MarpPrepRegistrationEntry.HIDDEN, MarpPrepRegistrationReadback.read(repository, CLIENT, 28, nextDay));

        if (!originalComplete) {
            edited = completeRemainingWhrServices(edited, today);
        }

        Event complete = MarpPepVisitInteractor.readEvent(edited);
        assertEquals(List.of("none"), observations(complete, "family_planning_service"));
        assertEquals(List.of("not_provided"), observations(complete, "cervical_cancer_screening"));
        assertTrue(KvpVisitsUtil.isBiomedicalComplete(edited));
        assertEquals(edited.getFormSubmissionId(), MarpVisitStatus.findProcessableCard(
                repository, CLIENT, BIO, today, true).getFormSubmissionId());
        processCompletedWhrVisit(originalComplete, original, edited, others);

        assertEquals(MarpPrepRegistrationEntry.PENDING,
                MarpPrepRegistrationReadback.read(repository, CLIENT, 28, nextDay));
        try (var relaunched = whrProfile()) {
            relaunched.get().refresh();
            assertEquals(View.VISIBLE, relaunched.get().registrationButton().getVisibility());
            relaunched.get().clickRegistration();
            Intent registration = nextRegistration(relaunched.get());
            assertNotNull(registration);
            assertEquals(CLIENT, registration.getStringExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID));
            saveWhrRegistration();
            relaunched.get().refresh();
            assertEquals(View.GONE, relaunched.get().registrationButton().getVisibility());
            relaunched.get().clickRegistration();
            assertNull(nextRegistration(relaunched.get()));
            return MarpPrepRegistrationReadback.read(repository, CLIENT, 28, nextDay);
        }
    }

    private void saveWhrNegativeHts(Visit original) throws Exception {
        try (Card card = history(original); var wizard = openHts(card)) {
            MarpHtsFormActivity form = wizard.get();
            radio(form, "tested_hiv", "yes").performClick();
            settleHts(form);
            radio(form, "previous_hiv_testing_method", "hiv_cv_test").performClick();
            radio(form, "testing_site", "facility").performClick();
            radio(form, "hiv_status", "negative").performClick();
            settleHts(form);
            radio(form, "kits_distributed", "no").performClick();
            settleHts(form);
            htsStep(form).save(false);
            assertEquals(Activity.RESULT_OK, shadowOf(form).getResultCode());
            card.result(R.string.kvp_hts, Activity.RESULT_OK, shadowOf(form).getResultIntent());
            card.submit(Activity.RESULT_OK);
        }
    }

    private Visit completeRemainingWhrServices(Visit edited, Calendar today) throws Exception {
        Event recorded = MarpPepVisitInteractor.readEvent(edited);
        assertTrue(observations(recorded, "family_planning_service").isEmpty());
        assertTrue(observations(recorded, "cervical_cancer_screening").isEmpty());
        assertWhrUnprocessed(edited, today);
        try (var profile = whrProfile()) {
            profile.get().refresh();
            assertEquals(View.GONE, profile.get().processButton().getVisibility());
            assertEquals(View.GONE, profile.get().registrationButton().getVisibility());
        }
        try (Card card = history(edited)) {
            recordFamilyPlanning(card);
            card.submit(Activity.RESULT_OK);
        }
        Visit familyPlanningOnly = current(BIO);
        assertWhrNegativeRevision(edited, familyPlanningOnly);
        Event planning = MarpPepVisitInteractor.readEvent(familyPlanningOnly);
        assertEquals(List.of("none"), observations(planning, "family_planning_service"));
        assertTrue(observations(planning, "cervical_cancer_screening").isEmpty());
        assertWhrUnprocessed(familyPlanningOnly, today);
        try (Card card = history(familyPlanningOnly)) {
            recordCervicalScreening(card);
            card.submit(Activity.RESULT_OK);
        }
        Visit completed = current(BIO);
        assertWhrNegativeRevision(familyPlanningOnly, completed);
        return completed;
    }

    private void processCompletedWhrVisit(boolean originalComplete, Visit original, Visit edited, List<Visit> others)
            throws Exception {
        try (var profile = whrProfile()) {
            profile.get().refresh();
            assertEquals(View.GONE, profile.get().registrationButton().getVisibility());
            assertEquals(View.VISIBLE, profile.get().processButton().getVisibility());
            assertTrue(profile.get().processButton().performClick());
            Intent intent = shadowOf(profile.get()).getNextStartedActivity();
            assertEquals(KvpServiceActivity.class.getName(), intent.getComponent().getClassName());
            try (var overview = Robolectric.buildActivity(KvpServiceActivity.class, intent)) {
                overview.get().setTheme(R.style.HFTheme_NoActionBar);
                overview.create();
                RecyclerView list = overview.get().findViewById(org.smartregister.chw.kvp.R.id.recycler_view);
                BaseServiceCardAdapter adapter = (BaseServiceCardAdapter) list.getAdapter();
                BaseServiceCardAdapter.ViewHolder first = adapter.onCreateViewHolder(list, adapter.getItemViewType(0));
                adapter.onBindViewHolder(first, 0);
                assertEquals(View.VISIBLE, first.processVisitBtn.getVisibility());
                assertTrue(first.processVisitBtn.performClick());
                AlertDialog dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
                assertNotNull(dialog);
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                shadowOf(Looper.getMainLooper()).idle();
            }
            assertProcessed(edited, BIO_TABLE, "Edited Biomedical");
            assertEquals(1, count("SELECT COUNT(*) FROM " + BIO_TABLE + " WHERE entity_id = ?", CLIENT));
            if (originalComplete) {
                assertEquals(1, count("SELECT COUNT(*) FROM event WHERE formSubmissionId = ?",
                        original.getFormSubmissionId()));
                assertEquals(0, count("SELECT COUNT(*) FROM " + BIO_TABLE + " WHERE base_entity_id = ?",
                        original.getFormSubmissionId()));
            }
            assertEquals(List.of("negative"), observations(MarpPepVisitInteractor.readEvent(current(BIO)), "hiv_status"));
            for (Visit other : others) {
                assertEquals(other.getFormSubmissionId(), current(other.getVisitType()).getFormSubmissionId());
                assertProcessed(other, projectionTable(other.getVisitType()), "Original service");
            }
            profile.get().refresh();
            assertEquals(View.GONE, profile.get().processButton().getVisibility());
            assertEquals(View.VISIBLE, profile.get().registrationButton().getVisibility());
        }
    }

    private static Intent nextRegistration(Activity profile) {
        Intent intent;
        while ((intent = shadowOf(profile).getNextStartedActivity()) != null) {
            if (intent.getComponent() != null
                    && PrEPRegisterActivity.class.getName().equals(intent.getComponent().getClassName())) {
                return intent;
            }
        }
        return null;
    }

    private void assertWhrNegativeRevision(Visit previous, Visit edited) throws Exception {
        assertEquals(previous.getVisitId(), edited.getVisitId());
        assertEquals(previous.getDate(), edited.getDate());
        assertNotEquals(previous.getFormSubmissionId(), edited.getFormSubmissionId());
        for (String payload : List.of(edited.getJson(), edited.getPreProcessedJson())) {
            JSONObject event = new JSONObject(payload);
            assertEquals(edited.getFormSubmissionId(), event.getString("formSubmissionId"));
            assertTrue(MarpBiomedicalCompletion.isComplete(edited, MemberData.gender, event.getJSONArray("obs")));
            JSONArray answers = event.getJSONArray("obs");
            List<String> hivResults = new ArrayList<>();
            for (int i = 0; i < answers.length(); i++) {
                JSONObject answer = answers.getJSONObject(i);
                if ("hiv_status".equals(answer.optString("fieldCode"))) {
                    hivResults.add(answer.getJSONArray("values").getString(0));
                }
            }
            assertEquals(List.of("negative"), hivResults);
        }
    }

    private void assertWhrUnprocessed(Visit biomedical, Calendar today) {
        assertFalse(biomedical.getProcessed());
        assertFalse(KvpVisitsUtil.isBiomedicalComplete(biomedical));
        assertNull(MarpVisitStatus.findProcessableCard(repository, CLIENT, BIO, today, true));
        assertEquals(MarpVisitProcessing.Outcome.NOT_ENQUEUED, MarpVisitProcessing.getLocalOutcome(biomedical));
        assertEquals(0, count("SELECT COUNT(*) FROM event WHERE formSubmissionId = ?", biomedical.getFormSubmissionId()));
        assertEquals(0, count("SELECT COUNT(*) FROM " + BIO_TABLE + " WHERE base_entity_id = ?", biomedical.getFormSubmissionId()));
    }

    private Visit stageWhrService(String type, String field, String value) throws Exception {
        Event event = htsEvent(CLIENT, type, type.replace(' ', '-'), 0, Map.of(field, value));
        Visit visit = NCUtil.eventToVisit(event, "visit-" + event.getFormSubmissionId());
        visit.setPreProcessedJson(new Gson().toJson(event));
        repository.addVisit(visit);
        return visit;
    }

    private void recordFamilyPlanning(Card card) throws Exception {
        recordWhrService(card, R.string.kvp_family_planning, "family_planning_service", "none");
    }

    private void recordCervicalScreening(Card card) throws Exception {
        recordWhrService(card, R.string.kvp_cervical_screening, "cervical_cancer_screening", "not_screened");
    }

    private void recordWhrService(Card card, int label, String field, String answer) throws Exception {
        card.activity.startForm(card.action(label));
        Intent intent = shadowOf(card.activity).getNextStartedActivityForResult().intent;
        try (var controller = Robolectric.buildActivity(FamilyWizardFormActivity.class, intent)) {
            FamilyWizardFormActivity wizard = controller.get();
            wizard.setTheme(R.style.HFTheme_NoActionBar);
            controller.setup();
            settleHts(wizard);
            radio(wizard, field, answer).performClick();
            settleHts(wizard);
            if (label == R.string.kvp_family_planning && wizard.getFormDataView("step1:condom_provided") != null) {
                RadioButton noCondom = radio(wizard, "condom_provided", "no");
                if (noCondom.isShown()) {
                    noCondom.performClick();
                    settleHts(wizard);
                }
            }
            JsonFormFragment fragment = (JsonFormFragment) wizard.getSupportFragmentManager()
                    .findFragmentById(com.vijay.jsonwizard.R.id.container);
            assertNotNull(fragment);
            fragment.save(false);
            assertEquals(fragment.getPresenter().getInvalidFields().keySet().toString(),
                    Activity.RESULT_OK, shadowOf(wizard).getResultCode());
            card.result(label, Activity.RESULT_OK, shadowOf(wizard).getResultIntent());
        }
    }

    private void saveWhrRegistration() throws Exception {
        JSONObject payload = new JSONObject(Files.readString(Path.of("src/main/assets/json.form/prep_registration.json")));
        payload.put("entity_id", CLIENT);
        field(payload, "agreed_to_use_prep").put("value", "yes");
        PrEPRegistrationSave save = new PrEPRegistrationSave();
        save.save(CLIENT, "synthetic-prep-enrollment", payload.toString());
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(PrEPRegistrationSave.Outcome.ENROLLED, save.outcome().getValue());
        save.save(CLIENT, "synthetic-prep-enrollment", payload.toString());
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, count("SELECT COUNT(*) FROM event WHERE eventType = ?", PrEP_REGISTRATION));
        assertEquals(1, count("SELECT COUNT(*) FROM ec_prep_register"));
    }

    private ActivityController<WhrProfile> whrProfile() {
        var controller = Robolectric.buildActivity(WhrProfile.class);
        controller.get().bind();
        return controller;
    }

    private static String projectionTable(String type) {
        if (BIO.equals(type)) {
            return BIO_TABLE;
        }
        if (KVP_BEHAVIORAL_SERVICE_VISIT.equals(type)) {
            return BEHAVIORAL_TABLE;
        }
        if (KVP_OTHER_SERVICE_VISIT.equals(type)) {
            return OTHER_TABLE;
        }
        return STRUCTURAL_TABLE;
    }

    public static class WhrProfile extends KvpProfileActivity {
        void bind() {
            setTheme(R.style.HFTheme_NoActionBar);
            profileType = Constants.PROFILE_TYPES.KVP_PROFILE;
            memberObject = KvpDao.getKvpMember(CLIENT);
            memberObject.setDob("1995-01-01");
            textViewRecordKvp = new TextView(this);
            visitInProgress = new RelativeLayout(this);
            rlLastVisit = new RelativeLayout(this);
            manualProcessVisit = new TextView(this);
            textview_register = new TextView(this);
            pendingPrEPRegistration = new RelativeLayout(this);
            LinearLayout root = new LinearLayout(this);
            root.setId(org.smartregister.chw.kvp.R.id.profile_name_layout);
            for (int id : new int[]{R.id.view_notification_and_referral_row, R.id.vViewHistory, R.id.ivViewHistoryArrow,
                    org.smartregister.chw.kvp.R.id.textview_pending_registration}) {
                TextView view = new TextView(this);
                view.setId(id);
                if (id == org.smartregister.chw.kvp.R.id.textview_pending_registration) {
                    pendingPrEPRegistration.addView(view);
                } else {
                    root.addView(view);
                }
            }
            setContentView(root);
        }

        void refresh() {
            setupKvpProfile();
            refreshMedicalHistory(true);
        }

        TextView processButton() { return manualProcessVisit; }
        TextView registrationButton() { return textview_register; }
        void clickRegistration() { startPrEPRegistration(); }
    }

    @Test public void biomedical407EachOmissionAndAllOmissionsAreEligible() throws Exception {
        configureBiomedical407();
        Visit all = biomedical407("all", PREGNANT, Map.of());
        assertEquals(KvpVisitsUtil.Complete, KvpVisitsUtil.getBioMedicalStatus(all));
        assertEquals(KvpVisitsUtil.Complete, KvpVisitsUtil.getBioMedicalStatus(biomedical407("condoms", PREGNANT,
                Map.of("tb_screening", "not_screened", "hep_b_testing", "no", "hep_c_testing", "no"))));
        assertEquals(KvpVisitsUtil.Complete, KvpVisitsUtil.getBioMedicalStatus(biomedical407("tb", PREGNANT,
                Map.of("condoms_given", "no", "hep_b_testing", "no", "hep_c_testing", "no"))));
        assertEquals(KvpVisitsUtil.Complete, KvpVisitsUtil.getBioMedicalStatus(biomedical407("hep", PREGNANT,
                Map.of("condoms_given", "no", "tb_screening", "not_presumptive"))));
    }

    @Test public void biomedical407IncompleteOrInvalidObservationsDoNotOfferProcess() throws Exception {
        configureBiomedical407();
        Calendar today = Calendar.getInstance();
        for (Map<String, String> answers : List.of(
                Map.of("client_status", ""), Map.of("other_kvp_category", ""),
                Map.of(MarpPregnancyStatus.FIELD, "unknown"), Map.of("condoms_given", "yes"),
                Map.of("condoms_given", "yes", "type_of_issued_condoms", "male_condoms",
                        "number_of_male_condoms_issued", "-1"),
                Map.of("tb_screening", ""), Map.of("tb_screening", "invalid"),
                Map.of("hep_b_testing", "yes", "hep_c_testing", "no"),
                Map.of("hep_b_testing", "yes", "hep_b_testing_given", "yes", "hep_c_testing", "no"),
                Map.of("hep_b_testing", "no", "hep_c_testing", "yes", "hep_c_testing_given", "yes",
                        "hep_c_result", "unknown"),
                Map.of("hiv_status", "negative", "kits_distributed", "yes"),
                Map.of("kits_distributed", "invalid"))) {
            Visit rejected = biomedical407("rejected", PREGNANT, answers);
            assertNotEquals(answers.toString(), KvpVisitsUtil.Complete, KvpVisitsUtil.getBioMedicalStatus(rejected));
        }
        Visit missingStatus = biomedical407("missing-status", PREGNANT, Map.of("client_status", ""));
        Visit valid = biomedical407("staged", PREGNANT, Map.of());
        valid.setPreProcessedJson(valid.getPreProcessedJson().replace("\"new_visit\"", "\"\""));
        repository.addVisit(valid);
        assertNull(MarpVisitStatus.findProcessableCard(repository, CLIENT, BIO, today, false));
        KvpVisitsUtil.manualProcessVisit(valid);
        assertEquals(0, count("SELECT COUNT(*) FROM event"));
        assertNotEquals(KvpVisitsUtil.Complete, KvpVisitsUtil.getBioMedicalStatus(missingStatus));
    }

    @Test public void biomedical407CervicalFamilyPlanningAndMaleVmmcKeepTheirEligibility() throws Exception {
        configureBiomedical407();
        for (String maternity : List.of(BREASTFEEDING, NEITHER)) {
            assertNotEquals(KvpVisitsUtil.Complete, KvpVisitsUtil.getBioMedicalStatus(biomedical407("no-cervical",
                    maternity, Map.of("family_planning_service", "none"))));
            assertNotEquals(KvpVisitsUtil.Complete, KvpVisitsUtil.getBioMedicalStatus(biomedical407("no-planning",
                    maternity, Map.of("cervical_cancer_screening", "not_screened"))));
            assertEquals(KvpVisitsUtil.Complete, KvpVisitsUtil.getBioMedicalStatus(biomedical407("eligible",
                    maternity, Map.of("family_planning_service", "none", "cervical_cancer_screening", "not_screened"))));
        }
        MemberData.group = "";
        assertNotEquals(KvpVisitsUtil.Complete, KvpVisitsUtil.getBioMedicalStatus(biomedical407("nonpregnant",
                "", Map.of("family_planning_service", "none"))));
        MemberData.gender = Constants.MALE;
        assertNotEquals(KvpVisitsUtil.Complete, KvpVisitsUtil.getBioMedicalStatus(biomedical407("no-vmmc",
                "", Map.of("family_planning_service", "none"))));
        assertEquals(KvpVisitsUtil.Complete, KvpVisitsUtil.getBioMedicalStatus(biomedical407("male",
                "", Map.of("family_planning_service", "none", "vmcc_provided", "not_provided"))));
    }

    @Test public void biomedical407ScheduledProcessingHonorsTimeClaimAndHepatitisCompanions() throws Exception {
        configureBiomedical407();
        Visit omitted = biomedical407("omitted", PREGNANT, Map.of());
        Visit performed = biomedical407("recorded", PREGNANT, Map.of(
                "condoms_given", "yes", "type_of_issued_condoms", "male_condoms",
                "number_of_male_condoms_issued", "10", "tb_screening", "presumptive",
                "hep_b_testing", "yes", "hep_b_testing_given", "no",
                "hep_c_testing", "yes", "hep_c_testing_given", "yes", "hep_c_result", "negative"));
        Date eligibleAge = new Date(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(3));
        omitted.setUpdatedAt(eligibleAge);
        performed.setUpdatedAt(eligibleAge);
        Visit draft = biomedical407("draft", PREGNANT, Map.of());
        draft.setFormSubmissionId(null);
        draft.setPreProcessedJson(null);
        draft.setUpdatedAt(eligibleAge);
        Visit recent = biomedical407("recent", PREGNANT, Map.of());
        Visit wrong = biomedical407("wrong-identity", PREGNANT, Map.of());
        wrong.setUpdatedAt(eligibleAge);
        wrong.setPreProcessedJson(wrong.getPreProcessedJson().replace(CLIENT, "other-synthetic-client"));
        for (Visit visit : List.of(omitted, performed, draft, recent, wrong)) {
            repository.addVisit(visit);
        }
        KvpVisitsUtil.processVisits();
        KvpVisitsUtil.manualProcessVisit(omitted);
        KvpVisitsUtil.processVisits();
        assertTrue(repository.getVisitByVisitId(omitted.getVisitId()).getProcessed());
        assertTrue(repository.getVisitByVisitId(performed.getVisitId()).getProcessed());
        assertFalse(repository.getVisitByVisitId(draft.getVisitId()).getProcessed());
        assertFalse(repository.getVisitByVisitId(recent.getVisitId()).getProcessed());
        assertFalse(repository.getVisitByVisitId(wrong.getVisitId()).getProcessed());
        assertEquals(4, count("SELECT COUNT(*) FROM event"));
        assertEquals(2, count("SELECT COUNT(*) FROM event WHERE eventType = ?", "Hepatitis Test Results Registration"));
        Event recorded = JsonFormUtils.gson.fromJson(audit(performed.getFormSubmissionId()), Event.class);
        assertEquals(List.of("10"), observations(recorded, "number_of_male_condoms_issued"));
        assertEquals(List.of("presumptive"), observations(recorded, "tb_screening"));
        assertEquals(List.of("negative"), observations(recorded, "hep_c_result"));
        assertTrue(observations(recorded, "hep_b_result").isEmpty());
    }

    @Test public void biomedical407ScheduledAndManualProcessingClaimTheSubmissionOnce() throws Exception {
        configureBiomedical407();
        Visit saved = biomedical407("race", PREGNANT, Map.of());
        saved.setUpdatedAt(new Date(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(3)));
        repository.addVisit(saved);
        CyclicBarrier start = new CyclicBarrier(2);
        var workers = Executors.newFixedThreadPool(2);
        try {
            var manual = workers.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                KvpVisitsUtil.manualProcessVisit(saved);
                return null;
            });
            var scheduled = workers.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                KvpVisitsUtil.processVisits();
                return null;
            });
            manual.get(10, TimeUnit.SECONDS);
            scheduled.get(10, TimeUnit.SECONDS);
        } finally {
            workers.shutdownNow();
            assertTrue(workers.awaitTermination(10, TimeUnit.SECONDS));
        }
        assertTrue(repository.getVisitByVisitId(saved.getVisitId()).getProcessed());
        assertEquals(1, count("SELECT COUNT(*) FROM event WHERE formSubmissionId = ?", saved.getFormSubmissionId()));
        assertEquals(1, count("SELECT COUNT(*) FROM " + BIO_TABLE + " WHERE base_entity_id = ? AND entity_id = ?",
                saved.getFormSubmissionId(), CLIENT));
        verify(processor, times(1)).processEvent(any(), any(), any());
    }

    private void configureBiomedical407() throws Exception {
        MemberData.gender = Constants.FEMALE;
        MemberData.group = MarpPregnancyScreening.GROUP_CODE;
        set(KvpLibrary.class, KvpLibrary.getInstance(), "familyPlanningExemption",
                (KvpLibrary.FamilyPlanningExemption) HfKvpDao::isPregnantForBiomedicalVisit);
        set(KvpLibrary.class, KvpLibrary.getInstance(), "cervicalScreeningExemption",
                (KvpLibrary.CervicalScreeningExemption) HfKvpDao::isPregnantForBiomedicalVisit);
        if (!Boolean.getBoolean("ucsw407.baseline")) {
            useFacilityBiomedicalCompletion();
        }
    }

    private void useFacilityBiomedicalCompletion() throws Exception {
        set(KvpLibrary.class, KvpLibrary.getInstance(), "biomedicalCompletion",
                (KvpLibrary.BiomedicalCompletion) MarpBiomedicalCompletion::isComplete);
    }

    private Visit biomedical407(String id, String maternity, Map<String, String> overrides) throws Exception {
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setEventType(BIO);
        event.setEventDate(new Date());
        event.setFormSubmissionId("submission-" + id);
        Map<String, String> values = new LinkedHashMap<>();
        values.put("client_status", "new_visit");
        values.put("other_kvp_category", "none");
        if (!maternity.isEmpty()) {
            values.put(MarpPregnancyStatus.FIELD, maternity);
        }
        values.putAll(overrides);
        values.forEach((key, value) -> event.addObs(new Obs("concept", "text", key, "",
                List.of(value), List.of(value), null, key)));
        Visit visit = NCUtil.eventToVisit(event, "visit-" + id);
        visit.setPreProcessedJson(new Gson().toJson(event));
        return visit;
    }

    @Test public void structuralFirstEnglishShowsReceivedAndSubmitsWithoutResave() throws Exception {
        structuralFirst("en", null);
    }

    @Test public void structuralFirstKiswahiliShowsReceivedAndClearsOutcome() throws Exception {
        structuralFirst("sw", MarpPep.NO);
    }

    @Test public void structuralFirstEnglishPersistsChangedOutcome() throws Exception {
        structuralFirst("en", MarpPep.NOT_PROVIDED);
    }

    @Test public void structuralFirstKiswahiliKeepsReceivedOnExplicitSave() throws Exception {
        structuralFirst("sw", MarpPep.PROVIDED);
    }

    private void structuralFirst(String locale, String selection) throws Exception {
        selectLanguage(locale);
        Visit draft = stageStructuralPep();
        Visit source = current(STRUCTURAL);
        int writes = count("SELECT total_changes()");
        try (Card target = ordinary(BIO, draft)) {
            prerequisites(target);
            assertMounted(target, wizard -> {
                assertReceived(wizard, locale);
                radio(wizard, MarpPep.NEED, MarpPep.NO).performClick();
            }, FormExit.CANCEL);
            assertFalse(target.activity.getEditMode());
            Intent launch = target.activity.getIntent();
            assertEquals(draft.getDate().getTime(), launch.getLongExtra("biomedical_draft_instant", -1));
            assertEquals(draft.getUpdatedAt().getTime(), launch.getLongExtra("biomedical_draft_updated_at", -1));
            assertEquals(writes, count("SELECT total_changes()"));
            assertSameDraft(draft);

            boolean clear = MarpPep.NO.equals(selection);
            if (selection != null) {
                assertMounted(target, wizard -> {
                    assertReceived(wizard, locale);
                    if (clear) {
                        radio(wizard, MarpPep.NEED, MarpPep.NO).performClick();
                    } else if (MarpPep.NOT_PROVIDED.equals(selection)) {
                        radio(wizard, MarpPep.SERVICE, selection).performClick();
                    }
                }, FormExit.SAVE);
                assertEquals(clear ? MarpPep.NO : MarpPep.YES,
                        MarpPep.payloadAnswer(target.pep().getJsonPayload(), MarpPep.NEED));
                assertEquals(clear ? "" : selection,
                        MarpPep.payloadAnswer(target.pep().getJsonPayload(), MarpPep.SERVICE));
                assertEquals(writes, count("SELECT total_changes()"));
                assertSameDraft(draft);
            }
            target.submit(Activity.RESULT_OK);
            Visit submitted = current(BIO);
            assertEquals(draft.getVisitId(), submitted.getVisitId());
            assertEquals(draft.getDate(), submitted.getDate());
            assertEquals(draft.getCreatedAt(), submitted.getCreatedAt());
            assertNotNull(submitted.getFormSubmissionId());
            String need = clear ? "no" : "yes";
            String service = clear ? "" : MarpPep.NOT_PROVIDED.equals(selection) ? "facility" : "community";
            assertAssessment(submitted, need, service);
            process(submitted, BIO_TABLE);

            Event audit = JsonFormUtils.gson.fromJson(audit(submitted.getFormSubmissionId()), Event.class);
            assertEquals(CLIENT, audit.getBaseEntityId());
            assertEquals(submitted.getFormSubmissionId(), audit.getFormSubmissionId());
            assertEquals(submitted.getDate().getTime() / 1000, audit.getEventDate().getTime() / 1000);
            assertEquals(List.of(need), observations(audit, MarpPep.NEED));
            assertEquals(clear ? List.of() : List.of(service), observations(audit, MarpPep.SERVICE));
            Visit retained = current(BIO);
            assertEquals(submitted.getVisitId(), retained.getVisitId());
            assertEquals(submitted.getDate(), retained.getDate());
            assertEquals(submitted.getFormSubmissionId(), retained.getFormSubmissionId());
            assertTrue(retained.getProcessed());
            assertEquals(source.getVisitId(), current(STRUCTURAL).getVisitId());
            assertEquals(source.getFormSubmissionId(), current(STRUCTURAL).getFormSubmissionId());
            assertEquals(1, count("SELECT COUNT(*) FROM event WHERE eventType = ?", BIO));
            assertEquals(1, count("SELECT COUNT(*) FROM " + BIO_TABLE));
            assertNull(ordinaryIntent(BIO));

            int after = count("SELECT total_changes()");
            try (Card history = history(retained)) {
                assertTrue(history.activity.getEditMode());
                assertMounted(history, wizard -> {
                    if (clear) {
                        assertTrue(radio(wizard, MarpPep.NEED, MarpPep.NO).isChecked());
                        assertFalse(radio(wizard, MarpPep.SERVICE, MarpPep.PROVIDED).isShown());
                    } else if (MarpPep.NOT_PROVIDED.equals(selection)) {
                        RadioButton outcome = radio(wizard, MarpPep.SERVICE, selection);
                        assertTrue(outcome.isShown() && outcome.isChecked());
                    } else {
                        assertReceived(wizard, locale);
                    }
                }, FormExit.CANCEL);
                assertEquals(after, count("SELECT total_changes()"));
            }
        }
    }

    @Test public void biomedicalFirstEnglishKeepsOneSubmission() throws Exception {
        biomedicalFirst("en");
    }

    @Test public void biomedicalFirstKiswahiliKeepsOneSubmission() throws Exception {
        biomedicalFirst("sw");
    }

    private void biomedicalFirst(String locale) throws Exception {
        selectLanguage(locale);
        try (Card first = ordinary(BIO, null)) {
            prerequisites(first);
            assertMounted(first, wizard -> {
                radio(wizard, MarpPep.NEED, MarpPep.YES).performClick();
                radio(wizard, MarpPep.SERVICE, MarpPep.PROVIDED).performClick();
            }, FormExit.SAVE);
            first.submit(Activity.RESULT_OK);
        }
        Visit original = current(BIO);
        process(original, BIO_TABLE);
        try (Card structural = ordinary(STRUCTURAL, null)) {
            sexualViolence(structural);
            int writes = count("SELECT total_changes()");
            assertMounted(structural, wizard -> assertReceived(wizard, locale), FormExit.CANCEL);
            assertEquals(writes, count("SELECT total_changes()"));
            structural.submit(Activity.RESULT_OK);
        }
        process(current(STRUCTURAL), STRUCTURAL_TABLE);
        assertEquals(original.getFormSubmissionId(), current(BIO).getFormSubmissionId());
        assertEquals(original.getVisitId(), current(BIO).getVisitId());
        assertEquals(original.getDate(), current(BIO).getDate());
        assertAssessment(current(BIO), "yes", "community");
        assertEquals(1, count("SELECT COUNT(*) FROM event WHERE eventType = ?", BIO));
        assertEquals(1, count("SELECT COUNT(*) FROM " + BIO_TABLE));
    }

    @Test public void requiredBlankAndIncompleteYesNeverReturnAResult() throws Exception {
        try (Card first = ordinary(BIO, null)) {
            prerequisites(first);
            int writes = count("SELECT total_changes()");
            assertMounted(first, wizard ->
                    assertFalse(radio(wizard, MarpPep.NEED, MarpPep.YES).isChecked()), FormExit.INVALID);
            assertMounted(first, wizard ->
                    radio(wizard, MarpPep.NEED, MarpPep.YES).performClick(), FormExit.INVALID);
            assertEquals(writes, count("SELECT total_changes()"));
            assertTrue(repository.getVisits(CLIENT, BIO).isEmpty());
            assertEquals("", MarpPep.payloadAnswer(first.pep().getJsonPayload(), MarpPep.NEED));
        }
    }

    @Test public void missingWrongAndStaleOrdinaryLaunchCannotHydrateOrSubmit() throws Exception {
        Visit draft = stageStructuralPep();
        Intent launch = ordinaryIntent(BIO);
        assertNotNull(launch);
        assertEquals(draft.getDate().getTime(), launch.getLongExtra("biomedical_draft_instant", -1));
        assertEquals(draft.getUpdatedAt().getTime(), launch.getLongExtra("biomedical_draft_updated_at", -1));

        Intent missing = new Intent(launch);
        missing.removeExtra("biomedical_visit_id");
        assertRejected(missing);
        assertRejected(new Intent(launch).putExtra("biomedical_visit_id", "wrong-synthetic-draft"));
        assertRejected(new Intent(launch).putExtra("biomedical_draft_instant", draft.getDate().getTime() - 1));
        assertRejected(new Intent(launch).putExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID, "other-synthetic-client"));

        hostDb.execSQL("UPDATE visits SET updated_at = ? WHERE visit_id = ?",
                new Object[]{draft.getUpdatedAt().getTime() + 1, draft.getVisitId()});
        assertRejected(launch);
        Visit revised = current(BIO);
        assertEquals(draft.getJson(), revised.getJson());
        assertEquals(draft.getVisitId(), revised.getVisitId());
        assertEquals(draft.getDate(), revised.getDate());

        try (Card opened = ordinary(BIO, revised)) {
            prerequisites(opened);
            assertMounted(opened, wizard -> assertReceived(wizard, "en"), FormExit.SAVE);
            hostDb.execSQL("UPDATE visits SET updated_at = ? WHERE visit_id = ?",
                    new Object[]{revised.getUpdatedAt().getTime() + 1, revised.getVisitId()});
            int changed = count("SELECT total_changes()");
            opened.submit(Activity.RESULT_CANCELED);
            assertEquals(changed, count("SELECT total_changes()"));
            assertEquals(draft.getJson(), current(BIO).getJson());
        }
    }

    @Test public void wrongOrBlankHistorySubmissionCannotReenterThePendingDraft() throws Exception {
        Visit draft = stageStructuralPep();
        assertRejected(historyIntent(draft.getVisitId(), null));
        assertRejected(historyIntent(draft.getVisitId(), "wrong-synthetic-submission"));
        assertRejected(historyIntent(null, null));
        assertSameDraft(draft);

        Intent launch = ordinaryIntent(BIO);
        hostDb.execSQL("UPDATE visits SET form_submission_id = ?, processed = 1 WHERE visit_id = ?",
                new Object[]{"synthetic-submitted-after-launch", draft.getVisitId()});
        assertNull(ordinaryIntent(BIO));
        assertRejected(launch);
    }

    private void assertRejected(Intent launch) throws Exception {
        int writes = count("SELECT total_changes()");
        try (Card card = new Card(Robolectric.buildActivity(KvpBioMedicalServiceActivity.class, launch))) {
            prerequisites(card);
            assertEquals("", MarpPep.payloadAnswer(card.pep().getJsonPayload(), MarpPep.NEED));
            card.submit(Activity.RESULT_CANCELED);
        }
        assertEquals(writes, count("SELECT total_changes()"));
    }

    private Visit stageStructuralPep() throws Exception {
        try (Card source = ordinary(STRUCTURAL, null)) {
            sexualViolence(source);
            assertMounted(source, wizard -> {
                assertFalse(radio(wizard, MarpPep.NEED, MarpPep.YES).isChecked());
                radio(wizard, MarpPep.NEED, MarpPep.YES).performClick();
                radio(wizard, MarpPep.SERVICE, MarpPep.PROVIDED).performClick();
            }, FormExit.SAVE);
            source.submit(Activity.RESULT_OK);
        }
        Visit submittedSource = current(STRUCTURAL);
        process(submittedSource, STRUCTURAL_TABLE);
        assertTrue(current(STRUCTURAL).getProcessed());
        Visit draft = current(BIO);
        assertEquals(CLIENT, draft.getBaseEntityId());
        assertTrue(MarpVisitStatus.isOnDate(draft.getDate(), Calendar.getInstance()));
        assertEquals(submittedSource.getDate(), draft.getDate());
        assertNotNull(draft.getUpdatedAt());
        assertNull(draft.getFormSubmissionId());
        assertFalse(draft.getProcessed());
        assertAssessment(draft, "yes", "community");
        assertEquals(0, count("SELECT COUNT(*) FROM event WHERE eventType = ?", BIO));
        assertEquals(0, count("SELECT COUNT(*) FROM " + BIO_TABLE));
        return draft;
    }

    private void assertSameDraft(Visit draft) {
        Visit retained = current(BIO);
        assertEquals(draft.getVisitId(), retained.getVisitId());
        assertEquals(draft.getDate(), retained.getDate());
        assertEquals(draft.getUpdatedAt(), retained.getUpdatedAt());
        assertEquals(draft.getJson(), retained.getJson());
        assertNull(retained.getFormSubmissionId());
    }

    private void prerequisites(Card card) throws Exception {
        useFacilityBiomedicalCompletion();
        JSONObject status = new JSONObject(card.action(R.string.kvp_client_status).getJsonPayload());
        field(status, "client_status").put("value", "new_client");
        MarpVisitCategories.setSelection(field(status, "other_kvp_category"), Set.of(MarpVisitCategories.NONE));
        card.result(R.string.kvp_client_status, Activity.RESULT_OK, new Intent().putExtra("json", status.toString()));

        JSONObject hts = new JSONObject(card.action(R.string.kvp_hts).getJsonPayload());
        field(hts, "tested_hiv").put("value", "no");
        field(hts, "kits_distributed").put("value", "no");
        card.result(R.string.kvp_hts, Activity.RESULT_OK, new Intent().putExtra("json", hts.toString()));
        answer(card, R.string.kvp_family_planning, "family_planning_service", "none");
        answer(card, R.string.kvp_vmmc, "vmcc_provided", "not_provided");
    }

    private enum FormExit { SAVE, CANCEL, INVALID }

    private static void assertReceived(FamilyWizardFormActivity wizard, String locale) {
        RadioButton yes = radio(wizard, MarpPep.NEED, MarpPep.YES);
        assertTrue("Need Yes is checked", yes.isChecked());
        assertEquals("sw".equals(locale) ? "Ndio" : "Yes", yes.getText().toString());
        RadioButton received = radio(wizard, MarpPep.SERVICE, MarpPep.PROVIDED);
        assertTrue("Received outcome is shown and checked", received.isShown() && received.isChecked());
        assertEquals("sw".equals(locale) ? "Amepewa PEP" : "Received PEP", received.getText().toString());
    }

    private void assertMounted(Card card, Consumer<FamilyWizardFormActivity> interact, FormExit result) throws Exception {
        card.activity.startForm(card.pep());
        var launch = shadowOf(card.activity).getNextStartedActivityForResult();
        assertNotNull(launch);
        assertEquals(Constants.REQUEST_CODE_GET_JSON, launch.requestCode);
        Intent intent = launch.intent;
        assertEquals(FamilyWizardFormActivity.class.getName(), intent.getComponent().getClassName());
        try (var controller = Robolectric.buildActivity(FamilyWizardFormActivity.class, intent)) {
            FamilyWizardFormActivity wizard = controller.get();
            wizard.setTheme(R.style.HFTheme_NoActionBar);
            controller.setup();
            shadowOf(Looper.getMainLooper()).idle();
            JsonFormFragment step = (JsonFormFragment) wizard.getSupportFragmentManager()
                    .findFragmentById(com.vijay.jsonwizard.R.id.container);
            assertNotNull(step);
            interact.accept(wizard);
            shadowOf(Looper.getMainLooper()).idle();
            if (result == FormExit.SAVE) {
                assertTrue(step.save(false));
                assertEquals(Activity.RESULT_OK, shadowOf(wizard).getResultCode());
            } else if (result == FormExit.CANCEL) {
                wizard.onBackPressed();
                shadowOf(Looper.getMainLooper()).idle();
                assertNull(shadowOf(wizard).getResultIntent());
            } else {
                step.save(false);
                assertEquals(Activity.RESULT_CANCELED, shadowOf(wizard).getResultCode());
                assertNull(shadowOf(wizard).getResultIntent());
                return;
            }
            card.result(R.string.kvp_pep_assesment, shadowOf(wizard).getResultCode(),
                    shadowOf(wizard).getResultIntent());
        }
    }

    private static RadioButton radio(FamilyWizardFormActivity wizard, String field, String option) {
        View container = wizard.getFormDataView("step1:" + field);
        RadioButton radio = findRadio(container, option);
        assertNotNull("Native radio " + field + "/" + option, radio);
        return radio;
    }

    private static RadioButton findRadio(View view, String option) {
        if (view instanceof RadioButton && option.equals(view.getTag(com.vijay.jsonwizard.R.id.childKey))) {
            return (RadioButton) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                RadioButton match = findRadio(group.getChildAt(i), option);
                if (match != null) return match;
            }
        }
        return null;
    }

    private Card ordinary(String type, Visit draft) {
        Intent intent = ordinaryIntent(type);
        assertNotNull("Ordinary service card launches its activity", intent);
        assertEquals(CLIENT, intent.getStringExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID));
        if (BIO.equals(type)) {
            assertEquals(KvpBioMedicalServiceActivity.class.getName(), intent.getComponent().getClassName());
            assertEquals(draft == null ? null : draft.getVisitId(), intent.getStringExtra("biomedical_visit_id"));
            assertNull(intent.getStringExtra("biomedical_submission_id"));
            return new Card(Robolectric.buildActivity(KvpBioMedicalServiceActivity.class, intent));
        }
        return new Card(Robolectric.buildActivity(KvpStructuralServiceActivity.class, intent));
    }

    private Intent ordinaryIntent(String type) {
        try (var launcher = Robolectric.buildActivity(Activity.class).create()) {
            Activity overview = launcher.get();
            View card = new View(overview);
            card.setId(org.smartregister.chw.kvp.R.id.card_layout);
            card.setTag(org.smartregister.chw.kvp.R.id.BASE_ENTITY_ID, CLIENT);
            ServiceCard service = new ServiceCard();
            service.setId(BIO.equals(type) ? Constants.SERVICES.KVP_BIO_MEDICAL : Constants.SERVICES.KVP_STRUCTURAL);
            service.setEventServiceName(type);
            card.setTag(service);
            new KvpServiceActionHandler().onClick(card);
            String expectedClass = BIO.equals(type) ? KvpBioMedicalServiceActivity.class.getName()
                    : KvpStructuralServiceActivity.class.getName();
            Intent started;
            while ((started = shadowOf(overview).getNextStartedActivity()) != null) {
                if (started.getComponent() != null && expectedClass.equals(started.getComponent().getClassName())) {
                    return started;
                }
            }
            return null;
        }
    }

    private Card history(Visit selection) {
        Intent intent = historyIntent(selection.getVisitId(), selection.getFormSubmissionId());
        assertEquals(selection.getFormSubmissionId(), intent.getStringExtra("biomedical_submission_id"));
        return new Card(Robolectric.buildActivity(KvpBioMedicalServiceActivity.class, intent));
    }

    private Intent historyIntent(String visitId, String submissionId) {
        try (var launcher = Robolectric.buildActivity(Activity.class).create()) {
            KvpBioMedicalServiceActivity.startKvpBioMedicalServiceActivity(launcher.get(), CLIENT, visitId, submissionId);
            return shadowOf(launcher.get()).getNextStartedActivity();
        }
    }

    private static void selectLanguage(String language) {
        Locale.setDefault(Locale.forLanguageTag(language));
        RuntimeEnvironment.setQualifiers(language);
        LangUtils.saveLanguage(RuntimeEnvironment.getApplication(), language);
    }

    private void answer(Card card, int label, String key, String value) throws Exception {
        JSONObject form = new JSONObject(card.action(label).getJsonPayload());
        field(form, key).put("value", value);
        card.result(label, Activity.RESULT_OK, new Intent().putExtra("json", form.toString()));
    }

    private void sexualViolence(Card card) throws Exception {
        JSONObject form = new JSONObject(card.action(R.string.kvp_gbv_analysis).getJsonPayload());
        JSONObject screening = field(form, "gbv_screening").put("value", new JSONArray(List.of("sexual_violence")));
        JSONArray options = screening.getJSONArray("options");
        for (int i = 0; i < options.length(); i++) {
            JSONObject option = options.getJSONObject(i);
            option.put("value", "sexual_violence".equals(option.getString("key")));
        }
        field(form, "post_gbv_care_provision").put("value", "yes");
        card.result(R.string.kvp_gbv_analysis, Activity.RESULT_OK, new Intent().putExtra("json", form.toString()));
    }

    private static JSONObject field(JSONObject form, String key) throws Exception {
        return JsonFormUtils.getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), key);
    }

    private static final class Card implements AutoCloseable {
        final ActivityController<? extends BaseKvpVisitActivity> controller;
        final BaseKvpVisitActivity activity;

        Card(ActivityController<? extends BaseKvpVisitActivity> controller) {
            this.controller = controller;
            activity = controller.get();
            activity.setTheme(R.style.HFTheme_NoActionBar);
            controller.create();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(activity.getIntent().getBooleanExtra(Constants.ACTIVITY_PAYLOAD.EDIT_MODE, false),
                    activity.getEditMode());
        }

        BaseKvpVisitAction action(int label) {
            BaseKvpVisitAction action = activity.getKvpVisitActions().get(activity.getString(label));
            assertNotNull(activity.getString(label), action);
            return action;
        }

        BaseKvpVisitAction pep() {
            return action(R.string.kvp_pep_assesment);
        }

        void result(int label, int code, Intent result) throws Exception {
            set(BaseKvpVisitActivity.class, activity, "current_action", activity.getString(label));
            ReflectionHelpers.callInstanceMethod(activity, "onActivityResult",
                    ReflectionHelpers.ClassParameter.from(int.class, Constants.REQUEST_CODE_GET_JSON),
                    ReflectionHelpers.ClassParameter.from(int.class, code),
                    ReflectionHelpers.ClassParameter.from(Intent.class, result));
        }

        void submit(int expectedResult) {
            activity.findViewById(org.smartregister.chw.kvp.R.id.customFontTextViewSubmit).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(expectedResult, shadowOf(activity).getResultCode());
        }

        @Override public void close() {
            controller.destroy();
        }
    }

    private Visit current(String type) {
        List<Visit> visits = repository.getVisits(CLIENT, type);
        assertEquals(1, visits.size());
        return visits.get(0);
    }

    private static void assertAssessment(Visit visit, String need, String raw) {
        Event event = MarpPepVisitInteractor.readEvent(visit);
        assertEquals(List.of(need), observations(event, MarpPep.NEED));
        assertEquals(raw.isEmpty() ? List.of() : List.of(raw), observations(event, MarpPep.SERVICE));
    }

    private static List<Object> observations(Event event, String field) {
        return event.getObs().stream().filter(obs -> field.equals(obs.getFormSubmissionField()))
                .flatMap(obs -> obs.getValues().stream()).collect(Collectors.toList());
    }

    private void process(Visit visit, String projectionTable) throws Exception {
        KvpVisitsUtil.manualProcessVisit(visit);
        assertProcessed(visit, projectionTable, "Process");
        String submitted = audit(visit.getFormSubmissionId());
        KvpVisitsUtil.manualProcessVisit(visit);
        assertProcessed(visit, projectionTable, "Process retry");
        assertEquals("Retry must preserve the submitted event", submitted, audit(visit.getFormSubmissionId()));
    }

    private void assertProcessed(Visit visit, String projectionTable, String operation) {
        String phase = operation + " for " + visit.getVisitType();
        assertEquals(phase + " must retain one exact submitted event", 1,
                count("SELECT COUNT(*) FROM event WHERE formSubmissionId = ? AND baseEntityId = ? AND eventType = ?",
                        visit.getFormSubmissionId(), CLIENT, visit.getVisitType()));
        assertEquals(phase + " must retain one exact service projection", 1,
                count("SELECT COUNT(*) FROM " + projectionTable + " WHERE base_entity_id = ? AND entity_id = ?",
                        visit.getFormSubmissionId(), CLIENT));
        assertEquals(phase, MarpVisitProcessing.Outcome.LOCAL_SUCCESS, MarpVisitProcessing.getLocalOutcome(visit));
    }

    private void insertAudit(Event event, Gson writer) {
        db.execSQL("INSERT INTO event (formSubmissionId, baseEntityId, eventType, syncStatus, json) VALUES (?, ?, ?, ?, ?)",
                new Object[]{event.getFormSubmissionId(), event.getBaseEntityId(), event.getEventType(),
                        BaseRepository.TYPE_Unprocessed, writer.toJson(event)});
    }

    private EventClient readEvent(String id) {
        org.smartregister.domain.Event domainEvent = JsonFormUtils.gson.fromJson(audit(id), org.smartregister.domain.Event.class);
        Client client = new Client() { };
        client.setBaseEntityId(domainEvent.getBaseEntityId());
        return new EventClient(domainEvent, client);
    }

    private String audit(String id) {
        try (Cursor cursor = db.rawQuery("SELECT json FROM event WHERE formSubmissionId = ?", new String[]{id})) {
            assertTrue(cursor.moveToFirst());
            return cursor.getString(0);
        }
    }

    private int count(String sql, String... args) {
        try (Cursor cursor = db.rawQuery(sql, args)) {
            assertTrue(cursor.moveToFirst());
            return cursor.getInt(0);
        }
    }

    private static void set(Class<?> type, Object target, String field, Object value) throws Exception {
        Field declared = type.getDeclaredField(field);
        declared.setAccessible(true);
        declared.set(target, value);
    }

    @Implements(KvpDao.class)
    public static class MemberData {
        static String gender;
        static String group;

        @Implementation protected static MemberObject getKvpMember(String id) {
            MemberObject member = new MemberObject();
            member.setBaseEntityId(id);
            member.setGender(gender);
            member.setFirstName("Synthetic");
            member.setLastName("MARP");
            return member;
        }

        @Implementation protected static String getDominantKVPGroup(String id) { return group; }
        @Implementation protected static String getKvpVmmcServices(String id) { return ""; }
        @Implementation protected static MemberObject getPrEPMember(String id) { return null; }
    }

    @Implements(AppExecutors.class)
    public static class InlineExecutors {
        @Implementation protected Executor diskIO() { return Runnable::run; }
        @Implementation protected Executor mainThread() { return Runnable::run; }
    }

    /** Host substitutes Android SQLite for SQLCipher while retaining the real repositories and SQL. */
    @Implements(SQLiteDatabase.class)
    public static class HostDatabase {
        private android.database.sqlite.SQLiteDatabase database;

        @Implementation protected void execSQL(String sql) { database.execSQL(sql); }
        @Implementation protected void execSQL(String sql, Object[] args) { database.execSQL(sql, args); }
        @Implementation protected boolean inTransaction() { return database.inTransaction(); }
        @Implementation protected void beginTransaction() { database.beginTransaction(); }
        @Implementation protected void beginTransactionNonExclusive() { database.beginTransactionNonExclusive(); }
        @Implementation protected void setTransactionSuccessful() { database.setTransactionSuccessful(); }
        @Implementation protected void endTransaction() { database.endTransaction(); }
        @Implementation protected Cursor rawQuery(String sql, String[] args) { return database.rawQuery(sql, args); }

        @Implementation protected long insert(String table, String nullColumn, ContentValues values) {
            return database.insert(table, nullColumn, values);
        }

        @Implementation protected long insertWithOnConflict(String table, String nullColumn,
                                                           ContentValues values, int conflict) {
            return database.insertWithOnConflict(table, nullColumn, values, conflict);
        }

        @Implementation protected int delete(String table, String where, String[] args) {
            return database.delete(table, where, args);
        }

        @Implementation protected int update(String table, ContentValues values, String where, String[] args) {
            return database.update(table, values, where, args);
        }

        @Implementation protected Cursor query(String table, String[] columns, String where, String[] args,
                                               String group, String having, String order) {
            return database.query(table, columns, where, args, group, having, order);
        }

        @Implementation protected Cursor query(String table, String[] columns, String where, String[] args,
                                               String group, String having, String order, String limit) {
            return database.query(table, columns, where, args, group, having, order, limit);
        }
    }
}
