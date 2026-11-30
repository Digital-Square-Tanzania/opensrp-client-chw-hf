package org.smartregister.chw.hf.interactor;

import android.app.Activity;
import android.app.Application;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;

import com.google.gson.Gson;
import com.vijay.jsonwizard.fragments.JsonFormFragment;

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
import org.smartregister.chw.hf.activity.KvpBioMedicalServiceActivity;
import org.smartregister.chw.hf.activity.KvpStructuralServiceActivity;
import org.smartregister.chw.hf.listener.KvpServiceActionHandler;
import org.smartregister.chw.hf.schedulers.HfScheduleTaskExecutor;
import org.smartregister.chw.hf.sync.HfClientProcessor;
import org.smartregister.chw.hf.utils.MarpPep;
import org.smartregister.chw.hf.utils.MarpVisitStatus;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.activity.BaseKvpVisitActivity;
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
import org.smartregister.clientandeventmodel.Event;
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
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.robolectric.Shadows.shadowOf;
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
    private SQLiteDatabase db;
    private android.database.sqlite.SQLiteDatabase hostDb;
    private Locale originalLocale;
    private VisitRepository repository;
    private HfClientProcessor processor;

    @Before public void bindFixture() throws Exception {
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
        for (String table : List.of(BIO_TABLE, STRUCTURAL_TABLE)) {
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
            String table = BIO.equals(event.getEventType()) ? BIO_TABLE : STRUCTURAL_TABLE;
            db.execSQL("INSERT OR REPLACE INTO " + table + " VALUES (?, ?)",
                    new Object[]{event.getFormSubmissionId(), event.getBaseEntityId()});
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
        shadowOf(Looper.getMainLooper()).idle();
        if (hostDb != null) hostDb.close();
        selectLanguage(originalLocale.getLanguage());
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
        answer(card, R.string.kvp_client_status, "client_status", "new_client");
        JSONObject hts = new JSONObject(card.action(R.string.kvp_hts).getJsonPayload());
        field(hts, "tested_hiv").put("value", "no");
        field(hts, "kits_distributed").put("value", "no");
        card.result(R.string.kvp_hts, Activity.RESULT_OK, new Intent().putExtra("json", hts.toString()));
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
        assertEquals(1, count("SELECT COUNT(*) FROM event WHERE formSubmissionId = ?", visit.getFormSubmissionId()));
        assertEquals(1, count("SELECT COUNT(*) FROM " + projectionTable + " WHERE base_entity_id = ? AND entity_id = ?",
                visit.getFormSubmissionId(), CLIENT));
        KvpVisitsUtil.manualProcessVisit(visit);
        assertEquals(1, count("SELECT COUNT(*) FROM event WHERE formSubmissionId = ?", visit.getFormSubmissionId()));
    }
    private void insertAudit(Event event, Gson writer) {
        db.execSQL("INSERT INTO event VALUES (?, ?, ?, ?, ?)",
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
        @Implementation protected static MemberObject getKvpMember(String id) {
            MemberObject member = new MemberObject();
            member.setBaseEntityId(id);
            member.setGender(Constants.MALE);
            return member;
        }

        @Implementation protected static String getDominantKVPGroup(String id) { return ""; }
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
