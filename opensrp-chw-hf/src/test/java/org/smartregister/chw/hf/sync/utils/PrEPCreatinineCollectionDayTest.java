package org.smartregister.chw.hf.sync.utils;

import android.app.Application;
import android.database.Cursor;

import net.zetetic.database.DatabaseErrorHandler;
import net.zetetic.database.sqlcipher.SQLiteDatabase;
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook;

import org.joda.time.LocalDate;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult;
import org.smartregister.chw.hf.dao.PrepCreatinineResults;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.chw.kvp.util.PrEPDiabetesScreening;
import org.smartregister.chw.kvp.util.PrEPVisitsUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.domain.db.EventClient;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.repository.BaseRepository;
import org.smartregister.repository.Repository;
import org.smartregister.sync.ClientProcessorForJava;
import org.smartregister.sync.helper.ECSyncHelper;

import com.google.gson.Gson;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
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
        VisitRepository.createTable(db);
        db.execSQL(VisitRepository.ADD_VISIT_GROUP_COLUMN);
        sqlite.execSQL("CREATE TABLE prep_visit_state (visit_id TEXT PRIMARY KEY, submitted INTEGER, saved_at INTEGER)");
        sqlite.execSQL("CREATE TABLE event (formSubmissionId TEXT PRIMARY KEY, baseEntityId TEXT,"
                + " eventType TEXT, syncStatus TEXT, json TEXT)");
        VisitDetailsRepository.createTable(db);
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
                "next-crcl", "2026-12-01", false);
        assertOccupied("2026-11-30");
        assertOccupied("2026-12-01");
        assertEquals(5, count("SELECT count(*) FROM prep_creatinine_specimen_revision"));
        assertEquals("2026-11-30", PrEPCreatinineSpecimens.revision(db, lost.selection).collectionDay);
        register("other-client", "different", "2026-11-29", true);
        assertRefusal(PrEPCreatinineCollectionDay.Reason.PENDING_EXISTS,
                () -> register(CLIENT, "free", "2026-12-02", true));
    }

    @Test
    public void firstDocumentaryProofCanRevealHistoricalOverlapWithoutBlockingReplay() {
        var prior = register(CLIENT, "proved", "2026-12-01", true);
        var unknown = historicalPending(CLIENT, "unknown", null);
        var completed = PrEPCreatinineSpecimens.recordResult(db, unknown.selection, "2026-12-01", "lab", "72");
        historicalPending(CLIENT, "imported", "2026-12-01");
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
    public void distinctDayIsBlockedAtSaveSubmitEnqueueAndRegistrationUntilResolution() throws Exception {
        JSONObject prepared = new JSONObject().put("global", new JSONObject().put("prep_crcl_numeric", true));
        Visit draft = seedVisit("next", capture("next-submission", "03-12-2026"), false);
        assertNotNull(PrEPCreatinineRegistration.prepareCompanion(db, draft, new Event()));
        var original = register(CLIENT, "first", "2026-12-01", true);
        Event stale = capture("next-submission", "03-12-2026");
        assertRefusal(PrEPCreatinineCollectionDay.Reason.PENDING_EXISTS,
                () -> PrEPCreatinineCapture.prepareSave(stale, prepared, new HashSet<>(), TODAY, db));
        assertRefusal(PrEPCreatinineCollectionDay.Reason.PENDING_EXISTS,
                () -> PrEPCreatinineCapture.validateSubmitted(db, stale, TODAY));
        for (int attempt = 0; attempt < 2; attempt++) {
            assertRefusal(PrEPCreatinineCollectionDay.Reason.PENDING_EXISTS,
                    () -> PrEPCreatinineRegistration.prepareCompanion(db, draft, new Event()));
        }
        assertRefusal(PrEPCreatinineCollectionDay.Reason.PENDING_EXISTS,
                () -> register(CLIENT, "next", TODAY.toString(), false));
        assertEquals(original.selection.revision, register(CLIENT, "first", "2026-12-01", false).selection.revision);
        PrEPCreatinineSpecimens.recordResult(db, original.selection, null, "lab", "65");
        assertNotNull(PrEPCreatinineRegistration.prepareCompanion(db, draft, new Event()));
        var next = register(CLIENT, "next", TODAY.toString(), true);
        assertEquals(original.selection.revision, register(CLIENT, "first", "2026-12-01", false).selection.revision);
        assertEquals(next.selection.revision, PrEPCreatinineSpecimens.pending(db, CLIENT).get(0).selection.revision);
    }

    @Test
    public void downloadedRegistrationBlocksDistinctDayAndRetriesWithoutReopeningOriginal() throws Exception {
        sqlite.execSQL("CREATE TABLE ec_prep_hepatitis_and_crcl_test_results (base_entity_id TEXT,"
                + " entity_id TEXT, form_submission_id TEXT, test_type TEXT, test_date TEXT, test_results TEXT, is_closed INTEGER)");
        var existing = register(CLIENT, "active", "2026-12-01", true);
        Event primary = capture("device-submission", "03-12-2026");
        primary.addDetails(PrEPCreatinineRegistration.LINK_VISIT, "device");
        storeEvent(primary, "Synced");
        var download = queuedEvent(PrEPCreatinineRegistration.derivedCompanion(primary.getFormSubmissionId()),
                TEST_RESULTS_EVENT);
        download.addDetails(PrEPCreatinineRegistration.LINK_VISIT, "device");
        download.addDetails("prep_crcl_capture_submission_v1", primary.getFormSubmissionId());
        download.setEntityType("ec_prep_hepatitis_and_crcl_test_results");
        addDomain(download, "visit_id", "device-crcl");
        addDomain(download, "test_type", "crcl");
        assertRefusal(PrEPCreatinineCollectionDay.Reason.PENDING_EXISTS,
                () -> PrEPCreatinineRegistration.applyDownloaded(db, download, null));
        assertEquals(existing.selection.revision, PrEPCreatinineSpecimens.pending(db, CLIENT).get(0).selection.revision);
        PrEPCreatinineRegistration.deferCollection(db, download);
        PrEPCreatinineRegistration.deferCollection(db, download);
        assertEquals(List.of(download.getFormSubmissionId()), PrEPCreatinineRegistration.deferredCollections(db));
        PrEPCreatinineSpecimens.recordResult(db, existing.selection, null, "lab", "65");
        assertFalse(PrEPCreatinineRegistration.applyDownloaded(db, download, null));
        assertFalse(PrEPCreatinineRegistration.applyDownloaded(db, download, null));
        assertEquals(1, PrEPCreatinineSpecimens.pending(db, CLIENT).size());
        assertEquals("device-crcl", PrEPCreatinineSpecimens.pending(db, CLIENT).get(0).selection.specimenId);
        assertTrue(PrEPCreatinineRegistration.clearDeferredCollection(db, download));
        assertTrue(PrEPCreatinineRegistration.deferredCollections(db).isEmpty());
    }

    @Test
    public void unlinkedLegacyWaitBlocksNewProjectionButAllowsExactReplay() {
        sqlite.execSQL("CREATE TABLE ec_prep_hepatitis_and_crcl_test_results (base_entity_id TEXT,"
                + " entity_id TEXT, form_submission_id TEXT, test_type TEXT, test_date TEXT, test_results TEXT, is_closed INTEGER)");
        sqlite.execSQL("INSERT INTO ec_prep_hepatitis_and_crcl_test_results VALUES (?, ?, ?, 'crcl', ?, NULL, 0)",
                new Object[]{"legacy-crcl", CLIENT, "legacy-companion", "01-12-2026"});
        var replay = queuedEvent("legacy-companion", TEST_RESULTS_EVENT);
        replay.setEntityType("ec_prep_hepatitis_and_crcl_test_results");
        addDomain(replay, "visit_id", "legacy-crcl");
        addDomain(replay, "test_type", "crcl");
        addDomain(replay, "test_date", "01-12-2026");
        assertFalse(PrEPCreatinineRegistration.shouldProjectLegacy(db, replay));

        var another = queuedEvent("new-unlinked-companion", TEST_RESULTS_EVENT);
        another.setEntityType("ec_prep_hepatitis_and_crcl_test_results");
        addDomain(another, "visit_id", "second-crcl");
        addDomain(another, "test_type", "crcl");
        addDomain(another, "test_date", "03-12-2026");
        assertRefusal(PrEPCreatinineCollectionDay.Reason.PENDING_EXISTS,
                () -> PrEPCreatinineRegistration.shouldProjectLegacy(db, another));
        assertRefusal(PrEPCreatinineCollectionDay.Reason.PENDING_EXISTS,
                () -> register(CLIENT, "next", TODAY.toString(), true));
        assertEquals(1, count("SELECT count(*) FROM ec_prep_hepatitis_and_crcl_test_results"));

        sqlite.execSQL("UPDATE ec_prep_hepatitis_and_crcl_test_results SET test_results = 'less_than_60'");
        var row = org.smartregister.chw.hf.dao.PrepTestResults.find(db, CLIENT, "legacy-crcl", "crcl");
        Event correction = new Event();
        correction.setEventType(row.eventType());
        correction.setEntityType("ec_prep_hepatitis_and_crcl_test_results");
        var linked = row.linkResult(correction, "greater_than_60");
        var oldEdit = GSON.fromJson(GSON.toJson(linked), org.smartregister.domain.Event.class);
        assertTrue(PrEPCreatinineRegistration.shouldProjectLegacy(db, oldEdit));
        sqlite.execSQL("UPDATE ec_prep_hepatitis_and_crcl_test_results SET form_submission_id = 'newer-category'");
        assertThrows(IllegalStateException.class, () -> PrEPCreatinineRegistration.shouldProjectLegacy(db, oldEdit));
    }

    @Test
    public void explicitLossWithoutReplacementCannotBeRebuiltAsALaterReplacement() throws Exception {
        var original = register(CLIENT, "only", "2026-12-01", true);
        storeEvent(event("only-submission", EARLIER), "Synced");
        String revision = original.selection.revision;
        assertTrue(PrEPCreatinineLoss.apply(db, CLIENT, "loss", "loss-submission", TODAY,
                revision, null, null, true));
        assertTrue(PrEPCreatinineLoss.apply(db, CLIENT, "loss", "loss-submission", TODAY,
                revision, null, null, true));
        assertThrows(IllegalStateException.class, () -> PrEPCreatinineLoss.apply(db, CLIENT, "loss", "different-submission",
                TODAY, revision, revision, "03-12-2026", true));
        assertThrows(IllegalStateException.class, () -> PrEPCreatinineLoss.apply(db, CLIENT, "loss", "loss-submission",
                TODAY, revision, revision, "03-12-2026", true));
        var lost = PrEPCreatinineSpecimens.find(db, CLIENT, "only", "only-submission", "only-crcl");
        assertThrows(IllegalStateException.class, () -> PrEPCreatinineLoss.apply(db, CLIENT, "old-client-replacement",
                "old-client-submission", TODAY.plusDays(1), null, lost.selection.revision, "04-12-2026"));
        assertTrue(PrEPCreatinineSpecimens.pending(db, CLIENT).isEmpty());
        assertNotNull(register(CLIENT, "fresh", TODAY.toString(), true));
    }

    private static void addDomain(org.smartregister.domain.Event event, String key, String value) {
        event.addObs(GSON.fromJson(GSON.toJson(new Obs("concept", "text", key, "", List.of(value),
                List.of(), null, key)), org.smartregister.domain.Obs.class));
    }

    @Test
    public void explicitSameDayReplacementAllowsOnlyTheOriginalToShareItsDay() throws Exception {
        var original = register(CLIENT, "same-day", TODAY.toString(), true);
        storeEvent(event("same-day-submission", NOW), "Synced");
        var occupied = historicalPending(CLIENT, "other-collection", TODAY.toString());
        PrEPCreatinineSpecimens.recordResult(db, occupied.selection, null, "lab", "65");
        String revision = original.selection.revision;
        assertRefusal(PrEPCreatinineCollectionDay.Reason.OCCUPIED,
                () -> PrEPCreatinineLoss.apply(db, CLIENT, "replacement", "replacement-submission", TODAY,
                        revision, revision, "03-12-2026", true));
        assertEquals(PrEPCreatinineSpecimens.Status.PENDING, PrEPCreatinineSpecimens.pending(db, CLIENT).get(0).status);

        String alternate = "separate-client";
        var otherSource = register(alternate, "same-day-only", TODAY.toString(), true);
        Event primary = event("same-day-only-submission", NOW);
        primary.setBaseEntityId(alternate);
        storeEvent(primary, "Synced");
        String exact = otherSource.selection.revision;
        assertFalse(PrEPCreatinineLoss.apply(db, alternate, "new-collection", "replacement-submission", TODAY,
                exact, exact, "03-12-2026", true));
        assertFalse(PrEPCreatinineLoss.apply(db, alternate, "new-collection", "replacement-submission", TODAY,
                exact, exact, "03-12-2026", true));
        var pending = PrEPCreatinineSpecimens.pending(db, alternate);
        assertEquals(1, pending.size());
        assertEquals(TODAY.toString(), pending.get(0).collectionDay);
        assertEquals(otherSource.selection.specimenId, pending.get(0).replacesSpecimen);
    }

    @Test
    public void lossOnlyAndBothReplacementRoutesKeepExactCollectionAndChronology() throws Exception {
        var original = register(CLIENT, "original", "2026-12-02", true);
        storeEvent(event("original-submission", EARLIER), "Synced");
        var occupied = historicalPending(CLIENT, "other", "2026-12-03");
        PrEPCreatinineSpecimens.recordResult(db, occupied.selection, null, "lab", "65");
        String revision = original.selection.revision;
        Event combined = event("combined-submission", NOW);
        add(combined, PrEPCreatinineLoss.LOST, revision);
        add(combined, PrEPCreatinineLoss.REPLACE, revision);
        add(combined, PrEPCreatinineLoss.DAY, "01-12-2026");
        assertRefusal(PrEPCreatinineCollectionDay.Reason.REPLACEMENT_BEFORE_ORIGINAL,
                () -> PrEPCreatinineLoss.validateSubmitted(db, combined, TODAY));
        assertRefusal(PrEPCreatinineCollectionDay.Reason.REPLACEMENT_BEFORE_ORIGINAL,
                () -> PrEPCreatinineLoss.apply(db, CLIENT, "combined", "combined-submission", TODAY,
                        revision, revision, "01-12-2026"));
        assertRefusal(PrEPCreatinineCollectionDay.Reason.OCCUPIED,
                () -> PrEPCreatinineLoss.apply(db, CLIENT, "combined", "combined-submission", TODAY,
                        revision, revision, "03-12-2026"));
        assertEquals(3, count("SELECT count(*) FROM prep_creatinine_specimen_revision"));
        assertTrue(PrEPCreatinineLoss.apply(db, CLIENT, "loss", "loss-submission", TODAY,
                revision, null, null));
        var lost = PrEPCreatinineSpecimens.find(db, CLIENT, "original", "original-submission", "original-crcl");
        assertEquals(PrEPCreatinineSpecimens.Status.LOST, lost.status);
        assertRefusal(PrEPCreatinineCollectionDay.Reason.OCCUPIED,
                () -> PrEPCreatinineLoss.apply(db, CLIENT, "replacement", "new-submission", TODAY,
                        null, lost.selection.revision, "03-12-2026"));
        LocalDate later = TODAY.plusDays(1);
        assertFalse(PrEPCreatinineLoss.apply(db, CLIENT, "replacement", "new-submission", later,
                null, lost.selection.revision, "04-12-2026"));
        var replacement = PrEPCreatinineSpecimens.find(db, CLIENT, "replacement", "new-submission", "replacement-crcl");
        assertEquals("2026-12-04", replacement.collectionDay);
        assertEquals(lost.selection.specimenId, replacement.replacesSpecimen);
        assertEquals("2026-12-03", PrEPCreatinineSpecimens.revision(db, occupied.selection).collectionDay);
        assertFalse(PrEPCreatinineLoss.apply(db, CLIENT, "replacement", "new-submission", later,
                null, lost.selection.revision, "04-12-2026"));
        assertEquals(5, count("SELECT count(*) FROM prep_creatinine_specimen_revision"));
    }

    @Test
    public void combinedLossPlusLaterCollectionCanReplayAfterAnImportedOverlap() throws Exception {
        var original = register(CLIENT, "original", "2026-12-02", true);
        storeEvent(event("original-submission", EARLIER), "Synced");
        String revision = original.selection.revision;
        assertFalse(PrEPCreatinineLoss.apply(db, CLIENT, "combined", "combined-submission", TODAY,
                revision, revision, "03-12-2026"));
        historicalPending(CLIENT, "imported-overlap", "2026-12-03");
        assertFalse(PrEPCreatinineLoss.apply(db, CLIENT, "combined", "combined-submission", TODAY,
                revision, revision, "03-12-2026"));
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

    @Test
    public void correctedSerumIsReusableOnlyWithTheOriginalSpecimenAndVerifiedCorrection() throws Exception {
        String id = "screening";
        Event source = capture("new_client", "03-12-2026");
        source.addDetails(PrEPCreatinineRegistration.LINK_VISIT, id);
        source.getObs().removeIf(obs -> "crcl_result_given".equals(obs.getFormSubmissionField()));
        add(source, "crcl_result_given", "yes");
        add(source, "prep_crcl_method", "serum_cg");
        add(source, "prep_crcl_serum_unit", "umol_l");
        add(source, "prep_crcl_serum_umol_l", "150");
        add(source, "client_weight", "61");
        add(source, "prep_crcl_result_age", "28");
        add(source, "prep_crcl_result_sex", "Female");
        String initial = PrEPScreeningCreatinineResult.canonicalClearance("serum_cg", null,
                "28", "Female", "61", "umol_l", "150", null);
        String corrected = PrEPScreeningCreatinineResult.canonicalClearance("serum_cg", null,
                "28", "Female", "61", "umol_l", "80", null);
        add(source, PrEPCreatinineCapture.CLEARANCE, initial);
        add(source, PrEPCreatinineCapture.OUTCOME, "below_60");
        createCreatinineProjectionTable();
        processOriginalSpecimen(seedVisit(id, source, false));
        var store = new PrEPCreatinineProfileStore(db, event -> storeEvent(event, "Synced"),
                () -> NOW.toEpochMilli() + 1000);
        var selected = store.read(PrepTestResults.find(db, CLIENT, id + "-crcl", PrepTestResults.CRCL));
        var result = new PrepCreatinineResults.Result("serum_cg", "umol_l", "80", "61", "28", "Female",
                corrected, "at_least_60");
        store.complete(PrepCreatinineResults.Submission.correction(selected, result));

        PrEPVisitRevisions.linkReplacement(source, source.getFormSubmissionId());
        source.setFormSubmissionId("amended");
        source.getObs().removeIf(obs -> List.of("prep_crcl_serum_umol_l", PrEPCreatinineCapture.CLEARANCE,
                PrEPCreatinineCapture.OUTCOME).contains(obs.getFormSubmissionField()));
        add(source, "prep_crcl_serum_umol_l", "80");
        add(source, PrEPCreatinineCapture.CLEARANCE, corrected);
        add(source, PrEPCreatinineCapture.OUTCOME, "at_least_60");
        for (String table : List.of("visits", "visit_details", "prep_visit_state")) {
            sqlite.delete(table, "visit_id = ?", new String[]{id});
        }
        seedVisit(id, source, true);
        VisitRepository repository = new VisitRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return db; }
        };
        long cutoff = NOW.plusSeconds(86400).toEpochMilli();
        var latest = PrEPCreatinineReuse.latest(repository, CLIENT, "follow-up", cutoff, TODAY.plusDays(1));
        assertNotNull("Corrected result must survive a History amendment", latest);
        assertEquals(corrected, latest.clearanceMlMin);
        assertEquals(TODAY, latest.resultDay);
        sqlite.delete("event", "formSubmissionId = ?", new String[]{latest.specimenRevision});
        assertNull(PrEPCreatinineReuse.latest(repository, CLIENT, "follow-up", cutoff, TODAY.plusDays(1)));
    }

    @Test
    public void processedSpecimenSurvivesReasonOnlyHistoryReplacement() throws Exception {
        String id = "screening";
        String sourceId = "processed-screening";
        String revisedId = "reason-edit";
        Event source = capture(sourceId, "03-12-2026");
        source.addDetails(PrEPCreatinineRegistration.LINK_VISIT, id);
        source.getObs().removeIf(obs -> "crcl_result_given".equals(obs.getFormSubmissionField()));
        add(source, "crcl_result_given", "yes");
        add(source, "prep_crcl_method", "lab");
        add(source, "prep_crcl_lab_ml_min", "80");
        add(source, PrEPCreatinineCapture.CLEARANCE, "80");
        add(source, PrEPCreatinineCapture.OUTCOME, "at_least_60");
        add(source, "prep_status", "not_initiated");
        source.getObs().removeIf(obs -> "diabetes".equals(obs.getFormSubmissionField()));
        PrEPVisitsUtil.markCondomCompletionRule(source);
        add(source, "diabetes_screening", "screened");
        source.addObs(new Obs("concept", "text", "diabetes_glucose", "", List.of("11.0"), List.of(),
                null, "diabetes_glucose_screened"));
        addReasons(source, "not_ready_to_start");
        add(source, "other_reason_not_initiating_prep", "Original note");
        Visit original = seedVisit(id, source, false);
        createCreatinineProjectionTable();
        processOriginalSpecimen(original);

        Event replacement = GSON.fromJson(original.getJson(), Event.class);
        PrEPVisitRevisions.linkReplacement(replacement, sourceId);
        replacement.setFormSubmissionId(revisedId);
        replacement.getObs().removeIf(obs -> List.of("reasons_not_initiating_prep",
                "other_reason_not_initiating_prep").contains(obs.getFormSubmissionField()));
        addReasons(replacement, "continue_with_counselling");
        add(replacement, "other_reason_not_initiating_prep", "Revised note");
        sqlite.delete("visits", "visit_id = ?", new String[]{id});
        sqlite.delete("visit_details", "visit_id = ?", new String[]{id});
        sqlite.delete("prep_visit_state", "visit_id = ?", new String[]{id});
        Visit revised = seedVisit(id, replacement, false);

        String companionId = PrEPCreatinineRegistration.derivedCompanion(sourceId);
        String originalEvent = PrEPCreatinineRegistration.storedEvent(db, sourceId, CLIENT, PrEP_FOLLOWUP_VISIT).toString();
        PrEPCreatinineSpecimens.State originalResult = PrEPCreatinineSpecimens.recordedBy(db, CLIENT, id, sourceId);
        assertEquals("80", originalResult.clearance);
        assertEquals(2, count("SELECT COUNT(*) FROM prep_creatinine_specimen_revision"));

        VisitRepository repository = new VisitRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return db; }
            @Override public SQLiteDatabase getWritableDatabase() { return db; }
        };
        var priorLibrary = ReflectionHelpers.getStaticField(KvpLibrary.class, "instance");
        PrEPVisitsUtil.ProcessingReceipt priorReceipt = ReflectionHelpers.getStaticField(PrEPVisitsUtil.class, "processingReceipt");
        AtomicBoolean interrupt = new AtomicBoolean(true);
        try {
            ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", processLibrary(repository, interrupt));
            PrEPVisitsUtil.setProcessingReceipt(new PrEPProcessingReceipt());

            // An identity-mismatched companion must not authorize skipping a second collection.
            sqlite.execSQL("UPDATE event SET baseEntityId = 'another-client' WHERE formSubmissionId = ?",
                    new Object[]{companionId});
            assertThrows(IllegalStateException.class, () -> PrEPProcessingReceipt.processSelectedVisit(revised));
            sqlite.execSQL("UPDATE event SET baseEntityId = ? WHERE formSubmissionId = ?",
                    new Object[]{CLIENT, companionId});

            // A changed detail must also fail closed, even though the replacement still claims the same specimen.
            sqlite.execSQL("UPDATE visit_details SET details = '81' WHERE visit_id = ? AND visit_key = 'prep_crcl_lab_ml_min'",
                    new Object[]{id});
            assertThrows(IllegalStateException.class, () -> PrEPProcessingReceipt.processSelectedVisit(revised));
            sqlite.execSQL("UPDATE visit_details SET details = '80' WHERE visit_id = ? AND visit_key = 'prep_crcl_lab_ml_min'",
                    new Object[]{id});

            assertThrows(IllegalStateException.class, () -> PrEPProcessingReceipt.processSelectedVisit(revised));
            assertFalse(repository.getPrEPVisit(CLIENT, id, revisedId).getProcessed());
            assertEquals(2, count("SELECT COUNT(*) FROM event"));
            assertEquals(0, count("SELECT COUNT(*) FROM projection"));

            PrEPProcessingReceipt.processSelectedVisit(revised);
            Visit processed = repository.getPrEPVisit(CLIENT, id, revisedId);
            assertTrue(processed.getProcessed());
            String payload = PrEPCreatinineRegistration.storedEvent(db, revisedId, CLIENT, PrEP_FOLLOWUP_VISIT).toString();
            Event processedEvent = GSON.fromJson(payload, Event.class);
            assertEquals(List.of("continue_with_counselling", "other"), processedEvent.getObs().stream()
                    .filter(obs -> "reasons_not_initiating_prep".equals(obs.getFormSubmissionField()))
                    .findFirst().orElseThrow().getValues());
            assertEquals("11.0", PrEPDiabetesScreening.readSubmitted(repository, processed).glucose);
            assertEquals("Revised note", PrEPCreatinineRegistration.answer(
                    new JSONObject(payload), "other_reason_not_initiating_prep"));
            assertEquals(1, count("SELECT COUNT(*) FROM event WHERE formSubmissionId = 'reason-edit' AND syncStatus = 'Unsynced'"));
            assertEquals(1, count("SELECT COUNT(*) FROM prep_processing_receipt WHERE primary_id = 'reason-edit' AND succeeded = 1"));
            assertEquals(1, count("SELECT COUNT(*) FROM projection WHERE item = 'reason-edit'"));
            assertEquals(1, count("SELECT COUNT(*) FROM ec_prep_hepatitis_and_crcl_test_results"));
            assertEquals(2, count("SELECT COUNT(*) FROM prep_creatinine_specimen_revision"));
            assertEquals(originalEvent, PrEPCreatinineRegistration.storedEvent(db, sourceId, CLIENT, PrEP_FOLLOWUP_VISIT).toString());
            assertEquals(2, count("SELECT COUNT(*) FROM event WHERE syncStatus = 'Synced'"));
            assertNull(PrEPCreatinineSpecimens.recordedBy(db, CLIENT, id, revisedId));
            assertEquals(originalResult.selection.revision, PrEPCreatinineRestrictionEvidence.selectedHistory(
                    repository, CLIENT, id, revisedId, processed.getDate().getTime()).specimenRevision);
            assertEquals(originalResult.selection.revision, PrEPCreatinineRestrictionEvidence.selectedHistory(
                    repository, CLIENT, id, sourceId, original.getDate().getTime()).specimenRevision);

            PrEPProcessingReceipt.processSelectedVisit(processed);
            assertEquals(3, count("SELECT COUNT(*) FROM event"));
            assertEquals(1, count("SELECT COUNT(*) FROM projection"));
            assertEquals(2, count("SELECT COUNT(*) FROM prep_creatinine_specimen_revision"));

            Event ordinary = event("no-specimen-edit", NOW);
            add(ordinary, "diabetes", "no");
            add(ordinary, "place", "facility");
            PrEPProcessingReceipt.processSelectedVisit(seedVisit("no-specimen", ordinary, false));
            assertTrue(repository.getPrEPVisit(CLIENT, "no-specimen", "no-specimen-edit").getProcessed());
            assertEquals(2, count("SELECT COUNT(*) FROM event WHERE syncStatus = 'Unsynced'"));
            assertEquals(2, count("SELECT COUNT(*) FROM prep_creatinine_specimen_revision"));
        } finally {
            PrEPVisitsUtil.setProcessingReceipt(priorReceipt);
            ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", priorLibrary);
        }
    }

    @Test
    public void processesSelectedScreeningAmendmentWithoutRegisteringItsDatedPendingSpecimenAgain() throws Exception {
        String id = "initial-with-pending";
        String originId = "new_client";
        String amendedId = "edited-hypertension";
        String specimen = id + "-crcl";
        Event initial = capture(originId, "03-12-2026");
        initial.addDetails(PrEPCreatinineRegistration.LINK_VISIT, id);
        add(initial, "hypertension_screening", "screened");
        add(initial, "hypertension_systolic", "120");
        add(initial, "hypertension_diastolic", "80");
        initial.getObs().removeIf(obs -> "diabetes".equals(obs.getFormSubmissionField()));
        PrEPVisitsUtil.markCondomCompletionRule(initial);
        add(initial, "diabetes_screening", "screened");
        initial.addObs(new Obs("concept", "text", "diabetes_glucose", "", List.of("6.4"), List.of(),
                null, "diabetes_glucose_screened"));
        add(initial, "should_initiate", "yes");
        add(initial, "prep_status", "initiated");
        add(initial, "condoms_given", "no");
        add(initial, "prep_hiv_result", "negative");
        add(initial, "client_weight", "35");
        createCreatinineProjectionTable();
        processOriginalSpecimen(seedVisit(id, initial, false));

        VisitRepository repository = new VisitRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return db; }
            @Override public SQLiteDatabase getWritableDatabase() { return db; }
        };
        Visit original = repository.getPrEPVisit(CLIENT, id, originId);
        PrEPCreatinineSpecimens.Selection registered = PrEPCreatinineSpecimens.pending(db, CLIENT).get(0).selection;
        assertTrue(original.getProcessed());

        // The selected History writer retains the original capture while replacing the clinical revision.
        Event amendment = GSON.fromJson(original.getJson(), Event.class);
        PrEPVisitRevisions.linkReplacement(amendment, originId);
        amendment.setFormSubmissionId(amendedId);
        amendment.getObs().removeIf(obs -> List.of("hypertension_screening", "hypertension_systolic",
                "hypertension_diastolic").contains(obs.getFormSubmissionField()));
        add(amendment, "hypertension_screening", "not_screened");
        Visit replacement = NCUtil.eventToVisit(amendment, id);
        replacement.setCreatedAt(original.getCreatedAt());
        String snapshot = new JSONObject(replacement.getJson()).put("eventDate", NOW.toString()).toString();
        replacement.setJson(snapshot);
        replacement.setPreProcessedJson(snapshot);
        PrEPVisitRevisions.replace(repository, original, replacement);

        var priorLibrary = ReflectionHelpers.getStaticField(KvpLibrary.class, "instance");
        PrEPVisitsUtil.ProcessingReceipt priorReceipt = ReflectionHelpers.getStaticField(
                PrEPVisitsUtil.class, "processingReceipt");
        try {
            ReflectionHelpers.setStaticField(KvpLibrary.class, "instance",
                    processLibrary(repository, new AtomicBoolean(false)));
            PrEPVisitsUtil.setProcessingReceipt(new PrEPProcessingReceipt());
            Visit submitted = repository.getPrEPVisit(CLIENT, id, amendedId);
            assertEquals("6.4", PrEPDiabetesScreening.readSubmitted(repository, submitted).glucose);

            String companionId = PrEPCreatinineRegistration.derivedCompanion(originId);
            sqlite.execSQL("UPDATE event SET baseEntityId = 'another-client' WHERE formSubmissionId = ?",
                    new Object[]{companionId});
            assertThrows(IllegalStateException.class, () -> PrEPProcessingReceipt.processSelectedVisit(submitted));
            assertFalse(repository.getPrEPVisit(CLIENT, id, amendedId).getProcessed());
            sqlite.execSQL("UPDATE event SET baseEntityId = ? WHERE formSubmissionId = ?",
                    new Object[]{CLIENT, companionId});
            sqlite.execSQL("UPDATE visit_details SET details = '02-12-2026' WHERE visit_id = ? AND visit_key = ?",
                    new Object[]{id, PrEPCreatinineCapture.COLLECTION_DAY});
            assertThrows(IllegalStateException.class, () -> PrEPProcessingReceipt.processSelectedVisit(submitted));
            sqlite.execSQL("UPDATE visit_details SET details = '03-12-2026' WHERE visit_id = ? AND visit_key = ?",
                    new Object[]{id, PrEPCreatinineCapture.COLLECTION_DAY});
            assertFalse(repository.getPrEPVisit(CLIENT, id, amendedId).getProcessed());

            PrEPProcessingReceipt.processSelectedVisit(submitted);
            Visit processed = repository.getPrEPVisit(CLIENT, id, amendedId);
            assertTrue(processed.getProcessed());
            assertNull(repository.getPrEPVisit(CLIENT, id, originId));
            JSONObject amended = new JSONObject(processed.getJson());
            assertEquals("not_screened", PrEPCreatinineRegistration.answer(amended, "hypertension_screening"));
            assertNull(PrEPCreatinineRegistration.answer(amended, "hypertension_systolic"));
            assertNull(PrEPCreatinineRegistration.answer(amended, "hypertension_diastolic"));
            assertEquals("6.4", PrEPCreatinineRegistration.answer(amended, "diabetes_glucose_screened"));
            assertEquals("negative", PrEPCreatinineRegistration.answer(amended, "prep_hiv_result"));
            assertEquals("35", PrEPCreatinineRegistration.answer(amended, "client_weight"));
            JSONObject retained = PrEPCreatinineRegistration.storedEvent(db, originId, CLIENT, PrEP_FOLLOWUP_VISIT);
            assertEquals("120", PrEPCreatinineRegistration.answer(retained, "hypertension_systolic"));

            for (int attempt = 0; attempt < 2; attempt++) {
                PrEPProcessingReceipt.processSelectedVisit(processed);
                assertEquals(1, count("SELECT COUNT(*) FROM prep_creatinine_specimen_revision"));
                var pending = PrEPCreatinineSpecimens.pending(db, CLIENT);
                assertEquals(1, pending.size());
                assertEquals(registered.revision, pending.get(0).selection.revision);
                assertEquals(specimen, pending.get(0).selection.specimenId);
                assertEquals("2026-12-03", pending.get(0).collectionDay);
                assertEquals(1, count("SELECT COUNT(*) FROM ec_prep_hepatitis_and_crcl_test_results"));
                assertEquals(1, count("SELECT COUNT(*) FROM projection WHERE item = 'edited-hypertension'"));
                assertEquals(1, count("SELECT COUNT(*) FROM prep_processing_receipt WHERE primary_id = 'edited-hypertension' AND succeeded = 1"));
                assertEquals(3, count("SELECT COUNT(*) FROM event"));
            }
        } finally {
            PrEPVisitsUtil.setProcessingReceipt(priorReceipt);
            ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", priorLibrary);
        }
    }

    private KvpLibrary processLibrary(VisitRepository repository, AtomicBoolean interrupt) throws Exception {
        KvpLibrary library = mock(KvpLibrary.class);
        when(library.visitRepository()).thenReturn(repository);
        when(library.visitDetailsRepository()).thenReturn(mock(VisitDetailsRepository.class));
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
            JSONObject json = call.getArgument(1);
            sqlite.execSQL("INSERT INTO event VALUES (?, ?, ?, ?, ?)", new Object[]{
                    json.getString("formSubmissionId"), json.getString("baseEntityId"), json.getString("eventType"),
                    BaseRepository.TYPE_Unprocessed, json.toString()});
            return null;
        }).when(sync).addEvent(anyString(), any(JSONObject.class));
        when(sync.getEvents(anyList())).thenAnswer(call -> {
            List<EventClient> entries = new ArrayList<>();
            for (String id : call.<List<String>>getArgument(0)) {
                try (Cursor row = sqlite.rawQuery("SELECT eventType FROM event WHERE formSubmissionId = ?", new String[]{id})) {
                    if (row.moveToFirst()) {
                        entries.add(new EventClient(queuedEvent(id, row.getString(0)), null));
                    }
                }
            }
            return entries;
        });
        ClientProcessorForJava processor = mock(ClientProcessorForJava.class);
        when(library.getClientProcessorForJava()).thenReturn(processor);
        doAnswer(call -> {
            for (EventClient item : call.<List<EventClient>>getArgument(0)) {
                org.smartregister.domain.Event event = item.getEvent();
                assertTrue(PrEPProcessingReceipt.process(db, event, () -> {
                    if (interrupt.getAndSet(false)) {
                        throw new IllegalStateException("Synthetic local projection interruption");
                    }
                    project(event.getFormSubmissionId());
                    sqlite.execSQL("UPDATE event SET syncStatus = 'Unsynced' WHERE formSubmissionId = ?",
                            new Object[]{event.getFormSubmissionId()});
                }, () -> {}));
            }
            return null;
        }).when(processor).processClient(anyList());
        return library;
    }

    private void createCreatinineProjectionTable() {
        sqlite.execSQL("CREATE TABLE ec_prep_hepatitis_and_crcl_test_results (base_entity_id TEXT,"
                + " entity_id TEXT, form_submission_id TEXT, test_type TEXT, test_date TEXT, test_results TEXT,"
                + " is_closed INTEGER)");
    }

    private void processOriginalSpecimen(Visit visit) throws Exception {
        PrEPProcessingReceipt.processCollection(db, visit, () -> {
            Event companion = event(PrEPCreatinineRegistration.derivedCompanion(visit.getFormSubmissionId()), NOW);
            companion.setEventType(TEST_RESULTS_EVENT);
            companion.setEntityType("ec_prep_hepatitis_and_crcl_test_results");
            add(companion, "visit_id", visit.getVisitId() + "-crcl");
            add(companion, "test_type", "crcl");
            PrEPCreatinineRegistration.prepareCompanion(db, visit, companion);
            Event primary = GSON.fromJson(visit.getJson(), Event.class);
            storeEvent(primary, "Synced");
            storeEvent(companion, "Synced");
            sqlite.execSQL("UPDATE visits SET processed = 1 WHERE visit_id = ?", new Object[]{visit.getVisitId()});
            sqlite.execSQL("INSERT INTO prep_processing_receipt VALUES (?, ?, ?, ?, ?, ?, 1, 1)",
                    new Object[]{companion.getFormSubmissionId(), CLIENT, PrEP_FOLLOWUP_VISIT, visit.getVisitId(),
                            visit.getFormSubmissionId(), TEST_RESULTS_EVENT});
            var projected = queuedEvent(companion.getFormSubmissionId(), TEST_RESULTS_EVENT);
            projected.setEntityType(companion.getEntityType());
            projected.setDetails(companion.getDetails());
            for (Obs obs : companion.getObs()) {
                projected.addObs(GSON.fromJson(GSON.toJson(obs), org.smartregister.domain.Obs.class));
            }
            assertFalse(PrEPCreatinineRegistration.apply(db, projected));
            boolean result = "yes".equals(PrEPCreatinineRegistration.answer(new JSONObject(visit.getJson()), "crcl_result_given"));
            sqlite.execSQL("INSERT INTO ec_prep_hepatitis_and_crcl_test_results VALUES (?, ?, ?, 'crcl', ?, ?, 0)",
                    new Object[]{visit.getVisitId() + "-crcl", CLIENT, companion.getFormSubmissionId(), "03-12-2026",
                            result ? "normal" : null});
        });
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
        visit.setPreProcessedJson(processed ? "" : json);
        sqlite.execSQL("INSERT INTO visits (visit_id, base_entity_id, visit_type, form_submission_id, visit_json,"
                        + " processed, pre_processed, visit_date, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                new Object[]{id, CLIENT, PrEP_FOLLOWUP_VISIT, event.getFormSubmissionId(), json, processed ? 1 : 0,
                        visit.getPreProcessedJson(), NOW.toEpochMilli(), NOW.toEpochMilli(), NOW.toEpochMilli()});
        sqlite.execSQL("INSERT INTO prep_visit_state VALUES (?, 1, ?)", new Object[]{id, NOW.toEpochMilli()});
        for (Obs obs : event.getObs()) {
            String field = obs.getFormSubmissionField();
            sqlite.execSQL("INSERT INTO visit_details (visit_id, visit_key, details, json_details,"
                            + " visit_details_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    new Object[]{id, field, obs.getValues().get(0), GSON.toJson(obs), id + "-" + field,
                            NOW.toEpochMilli(), NOW.toEpochMilli()});
        }
        return visit;
    }

    private void storeEvent(Event event, String status) throws Exception {
        sqlite.execSQL("INSERT INTO event VALUES (?, ?, ?, ?, ?)",
                new Object[]{event.getFormSubmissionId(), event.getBaseEntityId(), event.getEventType(), status,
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

    private static void addReasons(Event event, String code) {
        String field = "reasons_not_initiating_prep";
        event.addObs(new Obs("concept", "text", field, "", List.of(code, "other"), List.of(), null, field));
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

    private PrEPCreatinineSpecimens.State historicalPending(String client, String id, String day) {
        var selection = PrEPCreatinineSpecimens.original(client, id, id + "-submission", id + "-crcl");
        sqlite.execSQL("INSERT INTO prep_creatinine_specimen_revision (client_id, source_visit, source_submission,"
                        + " specimen_id, revision, status, collection_day, collection_proof) VALUES (?, ?, ?, ?, ?, 'PENDING', ?, ?)",
                new Object[]{client, id, selection.sourceSubmissionId, selection.specimenId, selection.revision, day,
                        day == null ? null : "EXPLICITLY_RECORDED"});
        return PrEPCreatinineSpecimens.revision(db, selection);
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
