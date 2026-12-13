package org.smartregister.chw.hf.sync.utils;

import android.app.Application;
import android.content.ContentValues;
import android.database.Cursor;

import com.google.gson.Gson;

import net.zetetic.database.DatabaseErrorHandler;
import net.zetetic.database.sqlcipher.SQLiteDatabase;
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook;

import org.joda.time.DateTimeUtils;
import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDirectHivStop;
import org.smartregister.chw.hf.sync.intent.ProcessVisitsIntentService;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.PrEPVisitsUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.domain.db.EventClient;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.repository.BaseRepository;
import org.smartregister.repository.Repository;
import org.smartregister.sync.ClientProcessorForJava;
import org.smartregister.sync.helper.ECSyncHelper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_CLIENT_NOT_ELIGIBLE;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class, shadows = PrEPDirectHivStopTest.HostCipher.class)
public class PrEPDirectHivStopTest {
    private static final DateTimeZone CLINIC = DateTimeZone.forID("Africa/Dar_es_Salaam");
    private static final LocalDate TODAY = new LocalDate(2026, 12, 2);
    private static final long START = TODAY.toDateTimeAtStartOfDay(CLINIC).plusHours(9).getMillis();
    private static final String CLIENT = "synthetic-returning";
    private static final String ID = "synthetic-current";
    private static final String SUBMISSION = "synthetic-current-submission";
    private static final String CLOSURE = UUID.nameUUIDFromBytes(("prep:closure:" + SUBMISSION)
            .getBytes(StandardCharsets.UTF_8)).toString();
    private static final Gson GSON = new Gson();
    private final Map<String, List<VisitDetail>> details = new LinkedHashMap<>();
    private android.database.sqlite.SQLiteDatabase sqlite;
    private SQLiteDatabase db;

    @Before
    public void setUp() {
        DateTimeUtils.setCurrentMillisFixed(START + 1000);
        sqlite = android.database.sqlite.SQLiteDatabase.create(null);
        db = ReflectionHelpers.callConstructor(SQLiteDatabase.class, from(String.class, ":memory:"),
                from(byte[].class, new byte[0]), from(int.class, 0), from(SQLiteDatabase.CursorFactory.class, null),
                from(DatabaseErrorHandler.class, null), from(SQLiteDatabaseHook.class, null));
        ((HostCipher) Shadow.extract(db)).sqlite = sqlite;
        sqlite.execSQL("CREATE TABLE visits (visit_id TEXT, base_entity_id TEXT, visit_type TEXT,"
                + " form_submission_id TEXT, visit_date INTEGER, visit_json TEXT, pre_processed TEXT, processed INTEGER)");
        sqlite.execSQL("CREATE TABLE visit_details (visit_id TEXT, visit_key TEXT, details TEXT, json_details TEXT, created_at INTEGER)");
        sqlite.execSQL("CREATE TABLE prep_visit_state (visit_id TEXT PRIMARY KEY, submitted INTEGER, saved_at INTEGER)");
        sqlite.execSQL("CREATE TABLE prep_processing_receipt (item_id TEXT PRIMARY KEY, client_id TEXT, "
                + "encounter TEXT, visit_id TEXT, primary_id TEXT, event_type TEXT, position INTEGER, succeeded INTEGER)");
    }

    @After
    public void tearDown() {
        DateTimeUtils.setCurrentMillisSystem();
        sqlite.close();
    }

    @Test
    public void requiresExactReturningPositiveAndPriorProcessedSupply() throws Exception {
        Visit draft = visit("returning_client", "positive", "no");
        assertNull(admission(draft));
        seedSupply("wrong-client", "foreign", true, true);
        seedSupply(CLIENT, "unprocessed", false, true);
        assertNull(admission(draft));
        sqlite.execSQL("DELETE FROM prep_visit_state WHERE visit_id = 'unprocessed'");
        seedSupply(CLIENT, "prior", true, true);
        assertNotNull(admission(draft));
        assertNull(admission(visit("new_client", "positive", "no")));
        assertNull(admission(visit("transfer_in", "positive", "no")));
        assertNull(admission(visit("returning_client", "negative", "no")));
        assertNull(admission(visit("returning_client", "positive", "yes")));

        draft = visit("returning_client", "positive", "no");
        details.get("prep_hiv_result").get(0).setVisitId("another-visit");
        assertNull(admission(draft));
        draft = visit("returning_client", "positive", "no");
        details.get("prep_hiv_result").get(0).setCreatedAt(new Date(START - 1));
        assertNull(admission(draft));
        draft = visit("returning_client", "positive", "no");
        draft.setPreProcessedJson(draft.getPreProcessedJson().replace("positive", "negative"));
        assertNull(admission(draft));
        draft = visit("returning_client", "positive", "no");
        draft.setFormSubmissionId("wrong-submission");
        assertNull(admission(draft));
        draft = visit("returning_client", "positive", "no");
        details.get("prep_hiv_test_date").get(0).setDetails("2026-12-03");
        assertNull(admission(draft));
    }

    @Test
    public void savedStopHasSoleHivAndNoSupplyOrAppointmentAndBindsToScreening() throws Exception {
        Visit draft = visit("returning_client", "positive", "no");
        seedSupply(CLIENT, "prior", true, true);
        assertFalse(PrEPDirectHivStop.isRecorded(draft)); // Screening and Cancel leave the decision absent.
        draft = stop(draft);
        assertTrue(PrEPDirectHivStop.matchesSaved(draft, details, TODAY.plusDays(2))); // Reopen and delayed Process.
        draft.setProcessed(true);
        draft.setPreProcessedJson("");
        assertTrue(PrEPDirectHivStop.matchesSaved(draft, details, TODAY.plusDays(2))); // Exact processed History.
        details.get("prep_hiv_result").get(0).setVisitDetailsId("superseded-screening");
        assertFalse(PrEPDirectHivStop.matchesSaved(draft, details, TODAY));
        draft = stop(visit("returning_client", "positive", "no"));
        Event saved = GSON.fromJson(draft.getJson(), Event.class);
        saved.addObs(observation("next_visit_date", "03-12-2026"));
        update(draft, saved);
        assertFalse(PrEPDirectHivStop.matchesSaved(draft, details, TODAY));
        saved.getObs().removeIf(obs -> "next_visit_date".equals(obs.getFieldCode()));
        saved.getObs().stream().filter(obs -> PrEPDirectHivStop.REASON.equals(obs.getFieldCode())).findFirst().get()
                .setValues(List.of("hiv_positive", "kidney_problem"));
        update(draft, saved);
        assertFalse(PrEPDirectHivStop.matchesSaved(draft, details, TODAY));
        PrEPDirectHivStop.clear(saved);
        assertFalse(PrEPDirectHivStop.isRecorded(saved));
        assertTrue(saved.getObs().stream().anyMatch(obs -> "prep_hiv_result".equals(obs.getFieldCode())));
    }

    @Test
    public void requiresExplicitProcessAndOneCorrectlyLinkedClosure() throws Exception {
        seedSupply(CLIENT, "prior", true, true);
        Visit submitted = stop(visit("returning_client", "positive", "no"));
        Event primary = GSON.fromJson(submitted.getJson(), Event.class);
        Event closure = event(CLIENT, PrEP_CLIENT_NOT_ELIGIBLE, CLOSURE, START);
        List<Event> ordered = List.of(primary, closure);
        assertThrows(IllegalStateException.class,
                () -> PrEPProcessingReceipt.verifyDirectStop(submitted, ordered, details, null));
        assertThrows(IllegalStateException.class,
                () -> PrEPProcessingReceipt.verifyDirectStop(submitted, ordered, details, "stale-submission"));
        assertThrows(IllegalStateException.class,
                () -> PrEPProcessingReceipt.verifyDirectStop(submitted, List.of(primary), details, SUBMISSION));
        assertThrows(IllegalStateException.class,
                () -> PrEPProcessingReceipt.verifyDirectStop(submitted, List.of(primary, closure, closure), details, SUBMISSION));
        closure.setBaseEntityId("foreign");
        assertThrows(IllegalStateException.class,
                () -> PrEPProcessingReceipt.verifyDirectStop(submitted, ordered, details, SUBMISSION));
        closure.setBaseEntityId(CLIENT);
        PrEPProcessingReceipt.verifyDirectStop(submitted, ordered, details, SUBMISSION);
    }

    @Test
    public void interruptedClosureRollsBackAndReplaysExactlyOnceAfterPrimary() throws Exception {
        sqlite.execSQL("INSERT INTO visits VALUES (?, ?, ?, ?, ?, '', '', 1)",
                new Object[]{ID, CLIENT, PrEP_FOLLOWUP_VISIT, SUBMISSION, START});
        receipt(SUBMISSION, PrEP_FOLLOWUP_VISIT, 0);
        receipt(CLOSURE, PrEP_CLIENT_NOT_ELIGIBLE, 1);
        sqlite.execSQL("CREATE TABLE projection (item TEXT)");
        org.smartregister.domain.Event primary = domainEvent(PrEP_FOLLOWUP_VISIT, SUBMISSION);
        org.smartregister.domain.Event closure = domainEvent(PrEP_CLIENT_NOT_ELIGIBLE, CLOSURE);

        assertTrue(PrEPProcessingReceipt.process(db, closure, () -> fail("Closure ran ahead of primary"), () -> {}));
        assertEquals(0, projected());
        PrEPProcessingReceipt.process(db, primary, () -> project(SUBMISSION), () -> {});
        assertThrows(IllegalStateException.class, () -> PrEPProcessingReceipt.process(db, closure, () -> {
            project(CLOSURE);
            throw new IllegalStateException("synthetic interrupted closure");
        }, () -> {}));
        assertEquals(1, projected());
        PrEPProcessingReceipt.process(db, closure, () -> project(CLOSURE), () -> {});
        PrEPProcessingReceipt.process(db, closure, () -> fail("Closure projected twice"), () -> {});
        assertEquals(2, projected());
        assertTrue(new PrEPProcessingReceipt().unfinished(db).isEmpty());
    }

    @Test
    public void scheduledServiceHoldsOverdueDirectStopAndProcessesLaterVisitsAndQueuedWork() throws Exception {
        seedSupply(CLIENT, "prior", true, true);
        Visit held = stop(visit("returning_client", "positive", "no"));
        Event heldEvent = GSON.fromJson(held.getJson(), Event.class);
        heldEvent.addObs(observation("place", "health_facility"));
        heldEvent.addObs(observation("diabetes", "no"));
        PrEPVisitsUtil.markCondomCompletionRule(heldEvent);
        update(held, heldEvent);

        Event ordinaryEvent = event("synthetic-ordinary-client", PrEP_FOLLOWUP_VISIT, "ordinary-primary", START);
        ordinaryEvent.addObs(observation("visit_type", "returning_client"));
        ordinaryEvent.addObs(observation("place", "health_facility"));
        ordinaryEvent.addObs(observation("diabetes", "no"));
        ordinaryEvent.addObs(observation("should_initiate", "yes"));
        ordinaryEvent.addObs(observation("prep_status", "discontinued_quit"));
        ordinaryEvent.addObs(observation("reasons_stopping_prep", "kidney_problem"));
        ordinaryEvent.addObs(observation("condoms_given", "no"));
        PrEPVisitsUtil.markCondomCompletionRule(ordinaryEvent);

        // Preserve the authored order so the held stop comes before the ordinary visit in the KVP scan.
        for (String column : List.of("visit_group", "parent_visit_id", "created_at", "updated_at")) {
            sqlite.execSQL("ALTER TABLE visits ADD COLUMN " + column + " TEXT");
        }
        insertScheduledVisit(ID, heldEvent, 1, false);
        insertScheduledVisit("ordinary", ordinaryEvent, 2, false);
        Event alreadyQueued = event(CLIENT, PrEP_FOLLOWUP_VISIT, "queued-primary", START);
        insertScheduledVisit("queued", alreadyQueued, 0, true);
        sqlite.execSQL("INSERT INTO prep_processing_receipt VALUES (?, ?, ?, 'queued', ?, ?, 0, 0)",
                new Object[]{"queued-primary", CLIENT, PrEP_FOLLOWUP_VISIT, "queued-primary", PrEP_FOLLOWUP_VISIT});
        sqlite.execSQL("CREATE TABLE event (formSubmissionId TEXT PRIMARY KEY, baseEntityId TEXT, eventType TEXT, syncStatus TEXT)");
        // The receipt must recover even after the generic queue no longer marks the event unprocessed.
        sqlite.execSQL("INSERT INTO event VALUES ('queued-primary', ?, ?, 'already-acknowledged')",
                new Object[]{CLIENT, PrEP_FOLLOWUP_VISIT});
        sqlite.execSQL("CREATE TABLE projection (item TEXT)");

        VisitRepository repository = new VisitRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return db; }
            @Override public SQLiteDatabase getWritableDatabase() { return db; }
        };
        KvpLibrary priorLibrary = ReflectionHelpers.getStaticField(KvpLibrary.class, "instance");
        PrEPVisitsUtil.ProcessingReceipt priorReceipt =
                ReflectionHelpers.getStaticField(PrEPVisitsUtil.class, "processingReceipt");
        try {
            ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", scheduledLibrary(repository));
            PrEPVisitsUtil.setProcessingReceipt(new PrEPProcessingReceipt());
            assertEquals(List.of(ID, "ordinary"), repository.getAllUnSynced().stream()
                    .map(Visit::getVisitId).collect(Collectors.toList()));
            assertEquals(PrEPVisitsUtil.Complete, PrEPVisitsUtil.getPrEPVisitStatus(held, repository));

            ScheduledService service = new ScheduledService();
            service.dispatch();
            assertEquals(1, service.otherModulesInvocations);

            Visit untouched = repository.getPrEPVisit(CLIENT, ID, SUBMISSION);
            assertFalse(untouched.getProcessed());
            assertEquals(held.getPreProcessedJson(), untouched.getPreProcessedJson());
            assertEquals(1, count("SELECT COUNT(*) FROM prep_visit_state WHERE visit_id = '" + ID + "' AND submitted = 1"));
            assertEquals(0, count("SELECT COUNT(*) FROM event WHERE eventType = '" + PrEP_CLIENT_NOT_ELIGIBLE
                    + "' OR formSubmissionId = '" + SUBMISSION + "'"));
            assertEquals(0, count("SELECT COUNT(*) FROM prep_processing_receipt WHERE visit_id = '" + ID + "'"));
            assertTrue(repository.getPrEPVisit(ordinaryEvent.getBaseEntityId(), "ordinary", "ordinary-primary").getProcessed());
            assertEquals(1, count("SELECT COUNT(*) FROM projection WHERE item = 'ordinary-primary'"));
            assertEquals(1, count("SELECT COUNT(*) FROM projection WHERE item = 'queued-primary'"));
            assertTrue(new PrEPProcessingReceipt().unfinished(db).isEmpty());
        } finally {
            PrEPVisitsUtil.setProcessingReceipt(priorReceipt);
            ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", priorLibrary);
        }
    }

    private void insertScheduledVisit(String id, Event event, int order, boolean processed) {
        String json = GSON.toJson(event);
        sqlite.execSQL("INSERT INTO visits (visit_id, base_entity_id, visit_type, form_submission_id, "
                        + "visit_date, visit_json, pre_processed, processed, updated_at, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                new Object[]{id, event.getBaseEntityId(), event.getEventType(), event.getFormSubmissionId(),
                        START, json, processed ? "" : json, processed ? 1 : 0, 0, order});
        sqlite.execSQL("INSERT INTO prep_visit_state VALUES (?, 1, ?)", new Object[]{id, START});
    }

    private KvpLibrary scheduledLibrary(VisitRepository repository) throws Exception {
        KvpLibrary library = mock(KvpLibrary.class);
        when(library.visitRepository()).thenReturn(repository);
        VisitDetailsRepository visitDetails = mock(VisitDetailsRepository.class);
        when(visitDetails.getPrEPVisitDetails(ID)).thenReturn(details.values().stream()
                .flatMap(List::stream).collect(Collectors.toList()));
        when(library.visitDetailsRepository()).thenReturn(visitDetails);
        org.smartregister.Context context = mock(org.smartregister.Context.class);
        when(context.allSharedPreferences()).thenReturn(mock(AllSharedPreferences.class));
        when(library.context()).thenReturn(context);
        Repository coreRepository = mock(Repository.class);
        when(coreRepository.getReadableDatabase()).thenReturn(db);
        when(library.getRepository()).thenReturn(coreRepository);
        sqlite.execSQL("CREATE TABLE ec_family_member (base_entity_id TEXT, sync_location_id TEXT)");

        ECSyncHelper sync = mock(ECSyncHelper.class);
        when(library.getEcSyncHelper()).thenReturn(sync);
        doAnswer(call -> {
            org.json.JSONObject json = call.getArgument(1);
            sqlite.execSQL("INSERT INTO event VALUES (?, ?, ?, ?)", new Object[]{json.getString("formSubmissionId"),
                    json.getString("baseEntityId"), json.getString("eventType"), BaseRepository.TYPE_Unprocessed});
            return null;
        }).when(sync).addEvent(anyString(), any(org.json.JSONObject.class));
        when(sync.getEvents(anyList())).thenAnswer(call -> {
            List<String> ids = call.getArgument(0);
            List<EventClient> events = new ArrayList<>();
            for (String id : ids) {
                try (Cursor row = sqlite.rawQuery("SELECT baseEntityId, eventType FROM event WHERE formSubmissionId = ?",
                        new String[]{id})) {
                    if (row.moveToFirst()) {
                        org.smartregister.domain.Event event = domainEvent(row.getString(1), id);
                        event.setBaseEntityId(row.getString(0));
                        events.add(new EventClient(event, null));
                    }
                }
            }
            return events;
        });
        ClientProcessorForJava processor = mock(ClientProcessorForJava.class);
        when(library.getClientProcessorForJava()).thenReturn(processor);
        doAnswer(call -> {
            List<EventClient> events = call.getArgument(0);
            for (EventClient item : events) {
                org.smartregister.domain.Event event = item.getEvent();
                assertTrue(PrEPProcessingReceipt.process(db, event,
                        () -> project(event.getFormSubmissionId()), () -> {}));
                sqlite.execSQL("UPDATE event SET syncStatus = 'processed' WHERE formSubmissionId = ?",
                        new Object[]{event.getFormSubmissionId()});
            }
            return null;
        }).when(processor).processClient(anyList());
        return library;
    }

    private int count(String sql) {
        try (Cursor rows = sqlite.rawQuery(sql, null)) {
            rows.moveToFirst();
            return rows.getInt(0);
        }
    }

    private static class ScheduledService extends ProcessVisitsIntentService {
        private int otherModulesInvocations;

        void dispatch() { onHandleIntent(null); }

        @Override protected void processOtherVisits() { otherModulesInvocations++; }
    }

    private String admission(Visit draft) {
        return PrEPDirectHivStop.admission(db, draft, details, TODAY);
    }

    private Visit stop(Visit draft) throws Exception {
        String proof = admission(draft);
        assertNotNull(proof);
        Event event = GSON.fromJson(draft.getJson(), Event.class);
        PrEPDirectHivStop.record(event, proof);
        captureDetails(ID, event, START + 60);
        update(draft, event);
        return draft;
    }

    private Visit visit(String type, String result, String eligible) throws Exception {
        Event event = event(CLIENT, PrEP_FOLLOWUP_VISIT, SUBMISSION, START);
        event.addObs(observation("visit_type", type));
        event.addObs(observation("should_initiate", eligible));
        event.addObs(observation("prep_hiv_testing", "tested_received_results"));
        event.addObs(observation("prep_hiv_result", result));
        event.addObs(observation("prep_hiv_test_date", "02-12-2026"));
        Visit visit = new Visit();
        visit.setBaseEntityId(CLIENT);
        visit.setVisitType(PrEP_FOLLOWUP_VISIT);
        visit.setVisitId(ID);
        visit.setFormSubmissionId(SUBMISSION);
        visit.setDate(new Date(START));
        visit.setProcessed(false);
        update(visit, event);
        captureDetails(ID, event, START + 20);
        return visit;
    }

    private void captureDetails(String id, Event event, long time) {
        details.clear();
        for (Obs observation : event.getObs()) {
            String key = observation.getFieldCode();
            VisitDetail row = new VisitDetail();
            row.setVisitId(id);
            row.setVisitDetailsId(id + "-" + key);
            row.setBaseEntityId(event.getBaseEntityId());
            row.setVisitKey(key);
            row.setJsonDetails(GSON.toJson(observation));
            row.setDetails("prep_hiv_test_date".equals(key) ? "2026-12-02" : observation.getValues().get(0).toString());
            long written = "visit_type".equals(key) ? START : time;
            row.setCreatedAt(new Date(written));
            row.setUpdatedAt(new Date(written));
            details.put(key, List.of(row));
        }
    }

    private void seedSupply(String client, String id, boolean processed, boolean supplied) throws Exception {
        long time = START - 24 * 60 * 60 * 1000;
        Event event = event(client, PrEP_FOLLOWUP_VISIT, id + "-submission", time);
        event.addObs(observation("visit_type", "returning_client"));
        event.addObs(observation("prep_status", supplied ? "continuing" : "discontinued_quit"));
        if (supplied) {
            event.addObs(observation("prep_drug_offered", "tdf_ftc"));
            event.addObs(observation("prep_pills_number", "30"));
            event.addObs(observation("prep_days_supplied", "30"));
            event.addObs(observation("prep_dispensing_date", "01-12-2026"));
        }
        String json = new org.json.JSONObject(GSON.toJson(event)).put("eventDate",
                new org.joda.time.DateTime(time, DateTimeZone.UTC).toString()).toString();
        sqlite.execSQL("INSERT INTO visits VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                new Object[]{id, client, PrEP_FOLLOWUP_VISIT, event.getFormSubmissionId(), time, json,
                        processed ? "" : GSON.toJson(event), processed ? 1 : 0});
        sqlite.execSQL("INSERT INTO prep_visit_state VALUES (?, 1, ?)", new Object[]{id, time + 200});
        for (Obs obs : event.getObs()) {
            String field = obs.getFieldCode();
            String value = "prep_dispensing_date".equals(field) ? "2026-12-01" : obs.getValues().get(0).toString();
            sqlite.execSQL("INSERT INTO visit_details VALUES (?, ?, ?, ?, ?)",
                    new Object[]{id, field, value, GSON.toJson(obs), time + 100});
        }
    }

    private void receipt(String item, String type, int position) {
        sqlite.execSQL("INSERT INTO prep_processing_receipt VALUES (?, ?, ?, ?, ?, ?, ?, 0)",
                new Object[]{item, CLIENT, PrEP_FOLLOWUP_VISIT, ID, SUBMISSION, type, position});
    }

    private void project(String item) {
        sqlite.execSQL("INSERT INTO projection VALUES (?)", new Object[]{item});
    }

    private int projected() {
        return count("SELECT COUNT(*) FROM projection");
    }

    private static void update(Visit visit, Event event) {
        visit.setJson(GSON.toJson(event));
        visit.setPreProcessedJson(visit.getJson());
    }

    private static Event event(String client, String type, String id, long time) {
        Event event = new Event();
        event.setBaseEntityId(client);
        event.setEventType(type);
        event.setFormSubmissionId(id);
        event.setEventDate(new Date(time));
        return event;
    }

    private static org.smartregister.domain.Event domainEvent(String type, String id) {
        org.smartregister.domain.Event event = new org.smartregister.domain.Event();
        event.setBaseEntityId(CLIENT);
        event.setEventType(type);
        event.setFormSubmissionId(id);
        return event;
    }

    private static Obs observation(String field, String value) {
        return new Obs("concept", "text", field, "", Collections.singletonList(value),
                Collections.emptyList(), null, field);
    }

    @Implements(value = SQLiteDatabase.class, isInAndroidSdk = false)
    public static class HostCipher {
        android.database.sqlite.SQLiteDatabase sqlite;

        @Implementation protected Cursor rawQuery(String sql, String[] params) { return sqlite.rawQuery(sql, params); }
        @Implementation protected void execSQL(String sql) { sqlite.execSQL(sql); }
        @Implementation protected void execSQL(String sql, Object[] args) { sqlite.execSQL(sql, args); }
        @Implementation protected long insertOrThrow(String table, String nullColumn, ContentValues values) {
            return sqlite.insertOrThrow(table, nullColumn, values);
        }
        @Implementation protected Cursor query(String table, String[] columns, String where, String[] args,
                                                String group, String having, String order) {
            return sqlite.query(table, columns, where, args, group, having, order);
        }
        @Implementation protected Cursor query(String table, String[] columns, String where, String[] args,
                                                String group, String having, String order, String limit) {
            return sqlite.query(table, columns, where, args, group, having, order, limit);
        }
        @Implementation protected void beginTransactionNonExclusive() { sqlite.beginTransactionNonExclusive(); }
        @Implementation protected void setTransactionSuccessful() { sqlite.setTransactionSuccessful(); }
        @Implementation protected void endTransaction() { sqlite.endTransaction(); }
        @Implementation protected int update(String table, ContentValues values, String where, String[] args) {
            return sqlite.update(table, values, where, args);
        }
        @Implementation protected int delete(String table, String where, String[] args) {
            return sqlite.delete(table, where, args);
        }
    }
}
