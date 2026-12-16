package org.smartregister.chw.hf.actionhelper.kvp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.smartregister.chw.hf.utils.MarpEnrollmentDate.ENROLLMENT_DATE;
import static org.smartregister.chw.hf.utils.MarpEnrollmentDate.EVENT_DETAIL;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_REGISTRATION;

import android.app.Application;
import android.content.ContentValues;
import android.database.Cursor;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.chw.hf.activity.KvpRegisterActivity;
import org.smartregister.chw.hf.dao.HfKvpDao;
import org.smartregister.chw.hf.sync.HfClientProcessor;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.contract.KvpRegisterContract;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.commonregistry.CommonPersonObject;
import org.smartregister.commonregistry.CommonRepository;
import org.smartregister.domain.Event;
import org.smartregister.domain.jsonmapping.Column;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.repository.BaseRepository;
import org.smartregister.repository.EventClientRepository;
import org.smartregister.sync.helper.ECSyncHelper;
import org.smartregister.util.JsonFormUtils;
import org.smartregister.clientandeventmodel.FormEntityConstants;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28, shadows = BehavioralDatabase.CipherDatabase.class)
public class MarpEnrollmentProjectionTest {
    private static final String CLIENT = "synthetic-enrollment";
    private static final String WIRE_DATE = "2026-12-02T22:02:10.000Z";
    private static final String SRC = "src/main/assets/";
    private final HfClientProcessor processor = mock(HfClientProcessor.class, CALLS_REAL_METHODS);
    private final ECSyncHelper sync = mock(ECSyncHelper.class);
    private TimeZone previousZone;
    private KvpLibrary previousLibrary;
    private BehavioralDatabase storage;

    @Before
    public void configureSyntheticStorage() {
        previousZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
        previousLibrary = ReflectionHelpers.getStaticField(KvpLibrary.class, "instance");
        storage = new BehavioralDatabase();
        storage.database.execSQL("CREATE TABLE ec_kvp_register (base_entity_id TEXT PRIMARY KEY, enrollment_date TEXT)");
        storage.database.execSQL("CREATE TABLE ec_family_member (base_entity_id TEXT PRIMARY KEY, sync_location_id TEXT)");

        KvpLibrary library = mock(KvpLibrary.class);
        org.smartregister.Context context = mock(org.smartregister.Context.class);
        AllSharedPreferences preferences = mock(AllSharedPreferences.class);
        CommonRepository clients = mock(CommonRepository.class);
        when(library.context()).thenReturn(context);
        when(library.getEcSyncHelper()).thenReturn(sync);
        when(library.visitRepository()).thenReturn(storage.visits);
        when(context.allSharedPreferences()).thenReturn(preferences);
        when(preferences.fetchRegisteredANM()).thenReturn("synthetic-provider");
        when(context.commonrepository(Constants.TABLES.FAMILY_MEMBER_TABLE)).thenReturn(clients);
        CommonPersonObject client = new CommonPersonObject(CLIENT, null, Map.of(), "synthetic");
        client.setColumnmaps(Map.of("first_name", "Sample", "last_name", "Enrollment", "gender", "Male",
                "dob", "1990-01-01T00:00:00.000Z"));
        when(clients.findByBaseEntityId(CLIENT)).thenReturn(client);
        ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", library);
        doNothing().when(processor).completeProcessing(any(Event.class));
    }

    @After
    public void restoreDefaults() {
        storage.close();
        ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", previousLibrary);
        TimeZone.setDefault(previousZone);
    }

    @Test
    public void ordinaryLateEatEnrollmentProjectsTheActualClinicDay() throws Exception {
        JSONObject form = new JSONObject(Files.readString(Path.of(SRC + "json.form/kvp_screening_male.json")));
        form.put("entity_id", CLIENT);
        form.getJSONObject("metadata").put("encounter_location", "synthetic-clinic");
        // On the host, java.util.Date uses the machine clock even under Robolectric. Use
        // the event factory's supported encounter-time input to stage this synthetic instant.
        FormEntityConstants.Encounter encounterDate = FormEntityConstants.Encounter.encounter_date;
        form.getJSONObject("step1").getJSONArray("fields").put(new JSONObject()
                .put("key", "encounter_date").put("type", "hidden")
                .put("openmrs_entity", encounterDate.entity())
                .put("openmrs_entity_id", encounterDate.entityId())
                .put("value", "2026-12-02 22:02:10"));
        for (String key : new String[]{"should_enroll", "client_group", "birth_region"}) {
            JSONObject field = JsonFormUtils.getFieldJSONObject(
                    org.smartregister.chw.kvp.util.KvpJsonFormUtils.kvpFormFields(form), key);
            field.put("value", Map.of("should_enroll", "yes", "client_group", "fisherfolk",
                    "birth_region", "Arusha").get(key));
        }

        EnrollmentActivity activity = mock(EnrollmentActivity.class, CALLS_REAL_METHODS);
        activity.initializeForTest();
        KvpRegisterContract.Interactor writer = ReflectionHelpers.getField(activity.presenter(), "interactor");
        CountDownLatch queued = new CountDownLatch(1);
        doAnswer(invocation -> {
            storage.sync.addEvent(CLIENT, invocation.getArgument(1), BaseRepository.TYPE_Unprocessed);
            queued.countDown();
            return null;
        }).when(sync).addEvent(eq(CLIENT), any(JSONObject.class), eq(BaseRepository.TYPE_Unprocessed));
        writer.saveRegistration(form.toString(), () -> { });

        assertTrue("ordinary registration did not enqueue an event", queued.await(5, TimeUnit.SECONDS));
        JSONObject raw;
        try (Cursor rows = storage.database.rawQuery("SELECT json FROM event WHERE baseEntityId = ?", new String[]{CLIENT})) {
            assertTrue(rows.moveToFirst());
            raw = new JSONObject(rows.getString(0));
            assertFalse(rows.moveToNext());
        }
        assertEquals(KVP_REGISTRATION, raw.getString("eventType"));
        assertEquals(WIRE_DATE, raw.getString("eventDate"));
        assertEquals("02-12-2026", projectAndRead(raw));
    }

    @Test
    public void trueUtcRegistrationWithTheSameWireValueKeepsItsDifferentClinicDay() throws Exception {
        JSONObject raw = new JSONObject().put("baseEntityId", CLIENT).put("eventType", KVP_REGISTRATION)
                .put("formSubmissionId", "synthetic-utc-registration").put("eventDate", WIRE_DATE);
        assertEquals("03-12-2026", projectAndRead(raw));
    }

    @Test
    public void processingARegistrationDoesNotOverrideAnExistingProgrammeDate() throws Exception {
        registerDay("29-02-2016");
        JSONObject raw = new JSONObject().put("baseEntityId", CLIENT).put("eventType", KVP_REGISTRATION)
                .put("formSubmissionId", "synthetic-replayed-registration").put("eventDate", WIRE_DATE)
                .put("details", new JSONObject().put("marp_registration_clinic_date", "02-12-2026"));
        Event decoded = decode(raw);
        processor.processEvent(decoded, null, null);
        assertNull(decoded.getDetails().get(EVENT_DETAIL));
        assertEquals("29-02-2016", HfKvpDao.getClientEnrollmentDate(CLIENT));
    }

    @Test
    public void prepRegistrationDoesNotUseTheMarpClinicDay() throws Exception {
        JSONObject raw = new JSONObject().put("baseEntityId", CLIENT)
                .put("eventType", Constants.EVENT_TYPE.KVP_PrEP_REGISTRATION)
                .put("formSubmissionId", "synthetic-prep-registration").put("eventDate", WIRE_DATE)
                .put("details", new JSONObject().put("marp_registration_clinic_date", "02-12-2026"));
        Event decoded = decode(raw);
        processor.processEvent(decoded, null, null);
        assertNull(decoded.getDetails().get(EVENT_DETAIL));
    }

    private String projectAndRead(JSONObject raw) throws Exception {
        Event decoded = decode(raw);
        assertEquals(raw.getString("formSubmissionId"), decoded.getFormSubmissionId());
        assertEquals(Instant.parse(WIRE_DATE).toEpochMilli(), decoded.getEventDate().getMillis());
        processor.processEvent(decoded, null, null);
        JSONObject mappings = new JSONObject(Files.readString(Path.of(SRC + "ec_client_fields.json")));
        JSONArray tables = mappings.getJSONArray("bindobjects");
        for (int i = 0; i < tables.length(); i++) {
            JSONObject table = tables.getJSONObject(i);
            if (!"ec_kvp_register".equals(table.getString("name"))) {
                continue;
            }
            JSONArray columns = table.getJSONArray("columns");
            for (int j = 0; j < columns.length(); j++) {
                JSONObject column = columns.getJSONObject(j);
                if (ENROLLMENT_DATE.equals(column.getString("column_name"))) {
                    ContentValues projection = new ContentValues();
                    processor.processCaseModel(decoded, null, JsonFormUtils.gson.fromJson(column.toString(), Column.class),
                            projection);
                    registerDay(projection.getAsString(ENROLLMENT_DATE));
                    return HfKvpDao.getClientEnrollmentDate(CLIENT);
                }
            }
        }
        throw new AssertionError("MARP register enrollment column missing");
    }

    private Event decode(JSONObject raw) {
        Event decoded = new EventClientRepository().convert(raw, Event.class);
        assertNotNull(decoded);
        return decoded;
    }

    private static class EnrollmentActivity extends KvpRegisterActivity {
        void initializeForTest() {
            initializePresenter();
        }
    }

    private void registerDay(String date) {
        ContentValues row = new ContentValues();
        row.put("base_entity_id", CLIENT);
        row.put(ENROLLMENT_DATE, date);
        storage.database.insert("ec_kvp_register", null, row);
        assertEquals(date, HfKvpDao.getStoredEnrollmentDate(CLIENT));
    }
}
