package org.smartregister.chw.hf.sync;

import android.app.Application;
import android.database.Cursor;

import net.zetetic.database.DatabaseErrorHandler;
import net.zetetic.database.sqlcipher.SQLiteDatabase;
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook;

import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.repository.BaseRepository;

import com.google.gson.Gson;

import java.time.Instant;
import java.util.Date;
import java.util.HashSet;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.kvp.util.PrEPVisitsUtil.TEST_RESULTS_EVENT;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class, shadows = PrEPDirectHivStopTest.HostCipher.class)
public class PrEPCreatinineCollectionDayTest {
    private static final String CLIENT = "fictional-renal-client";
    private static final LocalDate TODAY = new LocalDate(2026, 12, 3);
    private static final Instant EARLIER = Instant.parse("2026-12-01T21:15:00Z");
    private static final Instant NOW = Instant.parse("2026-12-02T21:15:00Z");
    private static final Gson GSON = new Gson();
    private android.database.sqlite.SQLiteDatabase sqlite;
    private SQLiteDatabase db;

    @Before
    public void setUp() {
        sqlite = android.database.sqlite.SQLiteDatabase.create(null);
        db = ReflectionHelpers.callConstructor(SQLiteDatabase.class, from(String.class, ":memory:"),
                from(byte[].class, new byte[0]), from(int.class, 0), from(SQLiteDatabase.CursorFactory.class, null),
                from(DatabaseErrorHandler.class, null), from(SQLiteDatabaseHook.class, null));
        Shadow.<PrEPDirectHivStopTest.HostCipher>extract(db).sqlite = sqlite;
        sqlite.execSQL("CREATE TABLE visits (visit_id TEXT PRIMARY KEY, base_entity_id TEXT, visit_type TEXT,"
                + " form_submission_id TEXT, visit_json TEXT, processed INTEGER)");
        sqlite.execSQL("CREATE TABLE prep_visit_state (visit_id TEXT PRIMARY KEY, submitted INTEGER)");
        sqlite.execSQL("CREATE TABLE event (formSubmissionId TEXT PRIMARY KEY, baseEntityId TEXT,"
                + " eventType TEXT, syncStatus TEXT, json TEXT)");
        sqlite.execSQL("CREATE TABLE visit_details (visit_id TEXT, visit_key TEXT, details TEXT)");
        sqlite.execSQL("CREATE TABLE prep_processing_receipt (item_id TEXT PRIMARY KEY, client_id TEXT,"
                + " encounter TEXT, visit_id TEXT, primary_id TEXT, event_type TEXT, position INTEGER, succeeded INTEGER)");
        sqlite.execSQL("CREATE TABLE projection (item TEXT PRIMARY KEY)");
    }

    @After
    public void tearDown() {
        sqlite.close();
    }

    @Test
    public void provedPendingResultAndReplacedLostDaysStayOccupiedForOnlyThatClient() {
        var original = register(CLIENT, "first", "2026-11-29", true);
        assertOccupied("2026-11-29");
        PrEPCreatinineSpecimens.recordResult(db, original.selection, null, "lab", "68");
        assertOccupied("2026-11-29");
        var lost = PrEPCreatinineSpecimens.markLost(db, register(CLIENT, "second", "2026-11-30", true).selection);
        PrEPCreatinineSpecimens.collectReplacement(db, lost.selection, "next", "next-submission",
                "next-crcl", "2026-12-01", true);
        assertOccupied("2026-11-30");
        assertOccupied("2026-12-01");
        assertEquals(5, count("SELECT count(*) FROM prep_creatinine_specimen_revision"));
        assertEquals("2026-11-30", PrEPCreatinineSpecimens.revision(db, lost.selection).collectionDay);
        register("other-client", "different", "2026-11-29", true);
        register(CLIENT, "free", "2026-12-02", true);
    }

    @Test
    public void firstDocumentaryProofCanRevealHistoricalOverlapWithoutBlockingReplay() {
        var prior = register(CLIENT, "proved", "2026-12-01", true);
        var unknown = register(CLIENT, "unknown", null, true);
        var completed = PrEPCreatinineSpecimens.recordResult(db, unknown.selection, "2026-12-01", "lab", "72");
        register(CLIENT, "imported", "2026-12-01", false);
        assertNull(PrEPCreatinineSpecimens.revision(db, unknown.selection).collectionDay);
        assertEquals("2026-12-01", completed.collectionDay);
        assertEquals(prior.selection.revision, register(CLIENT, "proved", "2026-12-01", true).selection.revision);
        assertEquals(unknown.selection.revision, register(CLIENT, "unknown", null, true).selection.revision);
        assertEquals(completed.selection.revision, PrEPCreatinineSpecimens
                .recordResult(db, completed.selection, "2026-12-01", "lab", "72").selection.revision);
        assertThrows(IllegalStateException.class, () -> register(CLIENT, "proved", "2026-12-02", true));
        assertOccupied("2026-12-01");
        assertEquals(4, count("SELECT count(*) FROM prep_creatinine_specimen_revision"));
    }

    @Test
    public void captureSaveSubmitAndEnqueueRejectBackdatedResultForNewAndReturning() throws Exception {
        var existing = register(CLIENT, "previous", "2026-12-01", true);
        PrEPCreatinineSpecimens.recordResult(db, existing.selection, null, "lab", "68");
        JSONObject prepared = new JSONObject().put("global", new JSONObject().put("prep_crcl_numeric", true));
        for (String type : List.of("new_client", "returning_client")) {
            Event event = capture(type, "01-12-2026");
            assertRefusal(PrEPCreatinineCollectionDay.Reason.OCCUPIED,
                    () -> PrEPCreatinineCapture.prepareSave(event, prepared, new HashSet<>(), TODAY, db));
            assertRefusal(PrEPCreatinineCollectionDay.Reason.OCCUPIED,
                    () -> PrEPCreatinineCapture.validateSubmitted(db, event, TODAY));
            Visit submitted = seedVisit(type, event, false);
            assertRefusal(PrEPCreatinineCollectionDay.Reason.OCCUPIED,
                    () -> PrEPCreatinineRegistration.prepareCompanion(db, submitted, new Event()));
        }
        assertEquals(0, count("SELECT count(*) FROM event"));
        assertEquals(0, count("SELECT count(*) FROM prep_processing_receipt"));
        assertEquals(2, count("SELECT count(*) FROM prep_creatinine_specimen_revision"));
        Event free = capture("resume", "03-12-2026");
        PrEPCreatinineCapture.prepareSave(free, prepared, new HashSet<>(), TODAY, db);
        PrEPCreatinineCapture.validateSubmitted(db, free, TODAY);
        assertEquals("03-12-2026", PrEPCreatinineCapture.answer(free, PrEPCreatinineCapture.COLLECTION_DAY));
    }

    @Test
    public void lossOnlyAndBothReplacementRoutesKeepExactCollectionAndChronology() throws Exception {
        var original = register(CLIENT, "original", "2026-12-02", true);
        storeEvent(event("original-submission", EARLIER), "Synced");
        var occupied = register(CLIENT, "other", "2026-12-03", true);
        String revision = original.selection.revision;
        Event combined = event("combined-submission", NOW);
        add(combined, PrEPCreatinineLoss.LOST, revision);
        add(combined, PrEPCreatinineLoss.REPLACE, revision);
        add(combined, PrEPCreatinineLoss.DAY, "01-12-2026");
        JSONArray fields = new JSONArray();
        for (String key : List.of(PrEPCreatinineLoss.LOST, PrEPCreatinineLoss.REPLACE)) {
            fields.put(new JSONObject().put("key", key)
                    .put("options", new JSONArray().put(new JSONObject().put("key", revision))));
        }
        JSONObject form = new JSONObject().put("step1", new JSONObject().put("fields", fields));
        assertRefusal(PrEPCreatinineCollectionDay.Reason.REPLACEMENT_BEFORE_ORIGINAL,
                () -> PrEPCreatinineLoss.prepareSave(combined, form, new HashSet<>(), db, TODAY));
        assertRefusal(PrEPCreatinineCollectionDay.Reason.REPLACEMENT_BEFORE_ORIGINAL,
                () -> PrEPCreatinineLoss.validateSubmitted(db, combined, TODAY));
        assertRefusal(PrEPCreatinineCollectionDay.Reason.REPLACEMENT_BEFORE_ORIGINAL,
                () -> PrEPCreatinineLoss.apply(db, CLIENT, "combined", "combined-submission", TODAY,
                        revision, revision, "01-12-2026", true));
        assertRefusal(PrEPCreatinineCollectionDay.Reason.OCCUPIED,
                () -> PrEPCreatinineLoss.apply(db, CLIENT, "combined", "combined-submission", TODAY,
                        revision, revision, "03-12-2026", true));
        assertEquals(2, count("SELECT count(*) FROM prep_creatinine_specimen_revision"));
        assertTrue(PrEPCreatinineLoss.apply(db, CLIENT, "loss", "loss-submission", TODAY,
                revision, null, null, true));
        var lost = PrEPCreatinineSpecimens.find(db, CLIENT, "original", "original-submission", "original-crcl");
        assertEquals(PrEPCreatinineSpecimens.Status.LOST, lost.status);
        assertRefusal(PrEPCreatinineCollectionDay.Reason.OCCUPIED,
                () -> PrEPCreatinineLoss.apply(db, CLIENT, "replacement", "new-submission", TODAY,
                        null, lost.selection.revision, "03-12-2026", true));
        LocalDate later = TODAY.plusDays(1);
        assertFalse(PrEPCreatinineLoss.apply(db, CLIENT, "replacement", "new-submission", later,
                null, lost.selection.revision, "04-12-2026", true));
        var replacement = PrEPCreatinineSpecimens.find(db, CLIENT, "replacement", "new-submission", "replacement-crcl");
        assertEquals("2026-12-04", replacement.collectionDay);
        assertEquals(lost.selection.specimenId, replacement.replacesSpecimen);
        assertEquals("2026-12-03", PrEPCreatinineSpecimens.revision(db, occupied.selection).collectionDay);
        assertFalse(PrEPCreatinineLoss.apply(db, CLIENT, "replacement", "new-submission", later,
                null, lost.selection.revision, "04-12-2026", true));
        assertEquals(4, count("SELECT count(*) FROM prep_creatinine_specimen_revision"));
    }

    @Test
    public void combinedLossPlusLaterCollectionCanReplayAfterAnImportedOverlap() throws Exception {
        var original = register(CLIENT, "original", "2026-12-02", true);
        storeEvent(event("original-submission", EARLIER), "Synced");
        String revision = original.selection.revision;
        assertFalse(PrEPCreatinineLoss.apply(db, CLIENT, "combined", "combined-submission", TODAY,
                revision, revision, "03-12-2026", true));
        register(CLIENT, "imported-overlap", "2026-12-03", false);
        assertFalse(PrEPCreatinineLoss.apply(db, CLIENT, "combined", "combined-submission", TODAY,
                revision, revision, "03-12-2026", true));
        var replacement = PrEPCreatinineSpecimens.find(db, CLIENT, "combined", "combined-submission", "combined-crcl");
        assertEquals("2026-12-03", replacement.collectionDay);
        assertEquals("original-crcl", replacement.replacesSpecimen);
        assertEquals("2026-12-02", PrEPCreatinineSpecimens.revision(db, original.selection).collectionDay);
        assertEquals(4, count("SELECT count(*) FROM prep_creatinine_specimen_revision"));
    }

    @Test
    public void interruptedProcessRollsBackQueueLedgerAndProjectionsAndRetries() throws Exception {
        Visit selected = seedVisit("selected", capture("approved", "03-12-2026"), false);
        assertThrows(IllegalStateException.class, () -> PrEPProcessingReceipt.processCollection(db, selected,
                () -> enqueueAndProject(selected, true)));
        assertEquals(0, count("SELECT count(*) FROM event"));
        assertEquals(0, count("SELECT count(*) FROM prep_processing_receipt"));
        assertEquals(0, count("SELECT count(*) FROM projection"));
        assertEquals(0, count("SELECT processed FROM visits WHERE visit_id = 'selected'"));
        assertNull(PrEPCreatinineSpecimens.find(db, CLIENT, "selected", "approved", "selected-crcl"));
        PrEPProcessingReceipt.processCollection(db, selected, () -> enqueueAndProject(selected, false));
        assertEquals(2, count("SELECT count(*) FROM event"));
        assertEquals(2, count("SELECT count(*) FROM prep_processing_receipt WHERE succeeded = 1"));
        assertEquals(2, count("SELECT count(*) FROM projection"));
        assertEquals(1, count("SELECT processed FROM visits WHERE visit_id = 'selected'"));
        assertEquals("2026-12-03", PrEPCreatinineSpecimens.find(db, CLIENT, "selected", "approved", "selected-crcl").collectionDay);
    }

    @Test
    public void conflictingOldQueueReopensExactDraftWithoutProjectingLoadedEvents() throws Exception {
        Visit queued = seedVisit("queued", capture("queued-submission", "01-12-2026"), true);
        queue(queued);
        register(CLIENT, "winner", "2026-12-01", true);
        var primary = queuedEvent(queued.getFormSubmissionId(), PrEP_FOLLOWUP_VISIT);
        assertTrue(PrEPProcessingReceipt.process(db, primary, () -> fail("Projected outside the atomic Process"), () -> {}));
        assertRefusal(PrEPCreatinineCollectionDay.Reason.OCCUPIED, () -> PrEPProcessingReceipt.processCollection(db,
                queued, () -> fail("Conflicting queued visit reached projection")));
        assertTrue(PrEPProcessingReceipt.reopenRefusedCollection(db, queued));
        assertEquals(0, count("SELECT processed FROM visits WHERE visit_id = 'queued'"));
        assertEquals(0, count("SELECT submitted FROM prep_visit_state WHERE visit_id = 'queued'"));
        assertEquals(0, count("SELECT count(*) FROM event"));
        assertEquals(2, count("SELECT count(*) FROM prep_processing_receipt WHERE succeeded = -1"));
        assertTrue(PrEPProcessingReceipt.process(db, primary, () -> fail("Projected cancelled event"),
                () -> fail("Acknowledged a removed event")));
        assertEquals(0, count("SELECT count(*) FROM projection"));
        assertEquals(1, count("SELECT count(*) FROM prep_creatinine_specimen_revision"));
    }

    @Test
    public void rejectedSubmittedVisitReturnsToDraftAndPreservesLegacyProjectedReceipts() throws Exception {
        Visit submitted = seedVisit("submitted", capture("submitted-id", "01-12-2026"), false);
        register(CLIENT, "winner", "2026-12-01", true);
        assertRefusal(PrEPCreatinineCollectionDay.Reason.OCCUPIED, () -> PrEPProcessingReceipt.processCollection(db,
                submitted, () -> fail("Refused visit reached enqueue")));
        assertTrue(PrEPProcessingReceipt.reopenRefusedCollection(db, submitted));
        assertEquals(0, count("SELECT submitted FROM prep_visit_state WHERE visit_id = 'submitted'"));
        assertEquals(0, count("SELECT count(*) FROM event"));
        assertEquals(0, count("SELECT count(*) FROM prep_processing_receipt"));

        Visit legacy = seedVisit("legacy", capture("legacy-id", "01-12-2026"), true);
        queue(legacy);
        project(legacy.getFormSubmissionId());
        sqlite.execSQL("UPDATE prep_processing_receipt SET succeeded = 1 WHERE item_id = 'legacy-id'");
        sqlite.execSQL("UPDATE event SET syncStatus = 'Synced' WHERE formSubmissionId = 'legacy-id'");
        assertRefusal(PrEPCreatinineCollectionDay.Reason.OCCUPIED, () -> PrEPProcessingReceipt.processCollection(db,
                legacy, () -> fail("Legacy conflict reached companion projection")));
        assertFalse(PrEPProcessingReceipt.reopenRefusedCollection(db, legacy));
        assertEquals(1, count("SELECT submitted FROM prep_visit_state WHERE visit_id = 'legacy'"));
        assertEquals(1, count("SELECT processed FROM visits WHERE visit_id = 'legacy'"));
        assertEquals(1, count("SELECT count(*) FROM projection"));
        assertEquals(2, count("SELECT count(*) FROM event"));
        assertEquals(1, count("SELECT count(*) FROM prep_processing_receipt WHERE succeeded = 0"));
        assertEquals(1, count("SELECT count(*) FROM prep_creatinine_specimen_revision"));
    }

    private void enqueueAndProject(Visit visit, boolean interrupt) throws Exception {
        queue(visit);
        sqlite.execSQL("UPDATE visits SET processed = 1 WHERE visit_id = ?", new Object[]{visit.getVisitId()});
        var primary = queuedEvent(visit.getFormSubmissionId(), PrEP_FOLLOWUP_VISIT);
        var companion = queuedEvent(PrEPCreatinineRegistration.derivedCompanion(visit.getFormSubmissionId()), TEST_RESULTS_EVENT);
        PrEPProcessingReceipt.process(db, primary, () -> project(primary.getFormSubmissionId()), () -> {});
        PrEPProcessingReceipt.process(db, companion, () -> {
            PrEPCreatinineSpecimens.register(db, CLIENT, visit.getVisitId(), visit.getFormSubmissionId(),
                    visit.getVisitId() + "-crcl", "2026-12-03", true);
            if (interrupt) {
                throw new IllegalStateException("synthetic projection interruption");
            }
            project(companion.getFormSubmissionId());
        }, () -> {});
    }

    private void queue(Visit visit) throws Exception {
        int position = 0;
        Event primary = GSON.fromJson(visit.getJson(), Event.class);
        Event companion = event(PrEPCreatinineRegistration.derivedCompanion(visit.getFormSubmissionId()), NOW);
        companion.setEventType(TEST_RESULTS_EVENT);
        for (Event item : List.of(primary, companion)) {
            storeEvent(item, BaseRepository.TYPE_Unprocessed);
            sqlite.execSQL("INSERT INTO prep_processing_receipt VALUES (?, ?, ?, ?, ?, ?, ?, 0)",
                    new Object[]{item.getFormSubmissionId(), CLIENT, PrEP_FOLLOWUP_VISIT, visit.getVisitId(),
                            visit.getFormSubmissionId(), item.getEventType(), position++});
        }
    }

    private Visit seedVisit(String id, Event event, boolean processed) throws Exception {
        Visit visit = new Visit();
        visit.setVisitId(id);
        visit.setBaseEntityId(CLIENT);
        visit.setFormSubmissionId(event.getFormSubmissionId());
        visit.setVisitType(PrEP_FOLLOWUP_VISIT);
        visit.setDate(event.getEventDate());
        visit.setProcessed(processed);
        String json = new JSONObject(GSON.toJson(event)).put("eventDate", NOW.toString()).toString();
        visit.setJson(json);
        sqlite.execSQL("INSERT INTO visits VALUES (?, ?, ?, ?, ?, ?)",
                new Object[]{id, CLIENT, PrEP_FOLLOWUP_VISIT, event.getFormSubmissionId(), json, processed ? 1 : 0});
        sqlite.execSQL("INSERT INTO prep_visit_state VALUES (?, 1)", new Object[]{id});
        for (Obs obs : event.getObs()) {
            sqlite.execSQL("INSERT INTO visit_details VALUES (?, ?, ?)",
                    new Object[]{id, obs.getFormSubmissionField(), obs.getValues().get(0)});
        }
        return visit;
    }

    private void storeEvent(Event event, String status) throws Exception {
        sqlite.execSQL("INSERT INTO event VALUES (?, ?, ?, ?, ?)",
                new Object[]{event.getFormSubmissionId(), CLIENT, event.getEventType(), status,
                        new JSONObject(GSON.toJson(event)).put("eventDate", event.getEventDate().toInstant().toString()).toString()});
    }

    private static Event capture(String submission, String day) {
        Event event = event(submission, NOW);
        add(event, "diabetes", "no");
        add(event, "visit_type", "new_client".equals(submission) ? "new_client" : "returning_client");
        add(event, "place", "facility");
        add(event, "tested_crcl", "yes");
        add(event, "crcl_result_given", "no");
        add(event, PrEPCreatinineCapture.CAPTURE, "yes");
        add(event, PrEPCreatinineCapture.DOCUMENTED, "yes");
        add(event, PrEPCreatinineCapture.COLLECTION_DAY, day);
        return event;
    }

    private static Event event(String submission, Instant instant) {
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setFormSubmissionId(submission);
        event.setEventType(PrEP_FOLLOWUP_VISIT);
        event.setEventDate(Date.from(instant));
        return event;
    }

    private static void add(Event event, String key, String value) {
        event.addObs(new Obs("concept", "text", key, "", List.of(value), List.of(), null, key));
    }

    private static org.smartregister.domain.Event queuedEvent(String id, String type) {
        org.smartregister.domain.Event event = new org.smartregister.domain.Event();
        event.setBaseEntityId(CLIENT);
        event.setFormSubmissionId(id);
        event.setEventType(type);
        return event;
    }

    private PrEPCreatinineSpecimens.State register(String client, String id, String day, boolean local) {
        return PrEPCreatinineSpecimens.register(db, client, id, id + "-submission", id + "-crcl", day, local);
    }

    private void assertOccupied(String day) {
        assertRefusal(PrEPCreatinineCollectionDay.Reason.OCCUPIED, () -> register(CLIENT, "duplicate", day, true));
    }

    private static void assertRefusal(PrEPCreatinineCollectionDay.Reason reason, org.junit.function.ThrowingRunnable action) {
        assertEquals(reason, assertThrows(PrEPCreatinineCollectionDay.class, action).reason);
    }

    private void project(String item) {
        sqlite.execSQL("INSERT INTO projection VALUES (?)", new Object[]{item});
    }

    private int count(String sql) {
        try (Cursor result = sqlite.rawQuery(sql, null)) {
            assertTrue(result.moveToFirst());
            return result.getInt(0);
        }
    }
}
