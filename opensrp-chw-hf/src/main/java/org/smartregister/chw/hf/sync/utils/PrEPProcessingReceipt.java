package org.smartregister.chw.hf.sync.utils;

import android.content.ContentValues;
import android.database.Cursor;

import com.google.gson.Gson;
import org.joda.time.LocalDate;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitialScreeningReasons;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.util.JsonFormUtils;
import org.json.JSONException;
import org.json.JSONObject;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDirectHivStop;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPLenStockOut;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPMedicineAdmission;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningInjectableRestriction;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.repository.VisitRepository.PrEPVisitDay;
import org.smartregister.chw.kvp.repository.PrEPSubmitProof;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.PrEPVisitsUtil;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.chw.kvp.util.TimeUtils;
import org.smartregister.domain.db.EventClient;
import org.smartregister.repository.BaseRepository;
import org.smartregister.sync.ClientProcessorForJava;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.smartregister.chw.kvp.domain.VisitDetail;

import timber.log.Timber;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_CLIENT_NOT_ELIGIBLE;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

public final class PrEPProcessingReceipt implements PrEPVisitsUtil.ProcessingReceipt {
    private static final String TABLE = "prep_processing_receipt";
    private static final String EXACT_VISIT = "v.visit_id = r.visit_id AND v.base_entity_id = r.client_id"
            + " AND v.visit_type = r.encounter AND v.form_submission_id = r.primary_id";
    private static final String CURRENT = "EXISTS (SELECT 1 FROM " + VisitRepository.VISIT_TABLE
            + " v WHERE " + EXACT_VISIT + ")";
    private static final String SCOPE = "r.client_id = ? AND r.encounter = ? AND r.visit_id = ? AND r.primary_id = ?";
    private static final String PENDING_SCOPE = "SELECT r.item_id FROM " + TABLE + " r WHERE " + SCOPE
            + " AND r.succeeded = 0 AND " + CURRENT + " ORDER BY r.position";

    private static final ThreadLocal<String> EXPLICIT_PROCESS = new ThreadLocal<>();
    private static final ThreadLocal<String> ATOMIC_COLLECTION = new ThreadLocal<>();

    public static void processSelectedVisit(Visit selected) throws Exception {
        EXPLICIT_PROCESS.set(selected.getFormSubmissionId());
        try {
            processVisit(KvpLibrary.getInstance().visitRepository(), selected);
        } finally {
            EXPLICIT_PROCESS.remove();
        }
    }

    private static boolean createsSpecimen(String json) throws JSONException {
        if (json == null || json.isEmpty()) {
            return false;
        }
        JSONObject event = new JSONObject(json);
        return event.has("obs") && PrEPCreatinineRegistration.createsSpecimen(event);
    }

    public static boolean isProcessingCollection() {
        return ATOMIC_COLLECTION.get() != null;
    }

    private static void processVisit(VisitRepository repository, Visit visit) throws Exception {
        if (Boolean.TRUE.equals(visit.getProcessed())
                && "positive".equals(PrEPCreatinineRegistration.answer(new JSONObject(visit.getJson()), "prep_hiv_result"))
                && !createsSpecimen(visit.getJson()) && unfinishedPrEPVisits(repository.getReadableDatabase(),
                        visit.getBaseEntityId()).contains(visit.getFormSubmissionId())) {
            synchronized (NCUtil.getClientProcessorForJava()) {
                recoverQueuedVisit(repository.getReadableDatabase(), visit);
            }
            return;
        }
        if (PrEPInitialScreeningReasons.completedPositiveScreening(visit)) {
            processPositiveScreening(repository, visit);
            return;
        }
        if (!createsSpecimen(visit.getJson())) {
            PrEPVisitsUtil.manualProcessVisit(visit);
            return;
        }
        SQLiteDatabase db = repository.getWritableDatabase();
        synchronized (NCUtil.getClientProcessorForJava()) {
            Visit current = repository.getPrEPVisit(visit.getBaseEntityId(), visit.getVisitId(), visit.getFormSubmissionId());
            if (current == null || !visit.getJson().equals(current.getJson())) {
                throw new IllegalStateException("The selected creatinine visit changed");
            }
            try {
                // Hold the same write transaction through KVP enqueue, all projections and their receipts.
                processCollection(db, current, () -> {
                    if (current.getProcessed()) {
                        recoverQueuedVisit(db, current);
                    } else {
                        PrEPVisitsUtil.manualProcessVisit(current);
                    }
                });
            } catch (PrEPCreatinineCollectionDay refusal) {
                if (!reopenRefusedCollection(db, current) && current.getProcessed()) {
                    throw new PrEPCreatinineCollectionDay(PrEPCreatinineCollectionDay.Reason.PARTLY_PROCESSED);
                }
                throw refusal;
            }
        }
    }

    // The shared KVP completion check requires a diabetes answer. This shorter path has
    // only a primary event and, for an existing client, its linked HIV closure.
    private static void processPositiveScreening(VisitRepository repository, Visit visit) throws Exception {
        SQLiteDatabase db = repository.getWritableDatabase();
        List<String> ids = new ArrayList<>();
        boolean consumed = repository.processPrEPVisit(visit, current -> {
            if (!PrEPInitialScreeningReasons.completedPositiveScreening(current) || createsSpecimen(current.getJson())) {
                throw new IllegalStateException("The selected positive Screening changed");
            }
            Gson gson = new Gson();
            Event primary = gson.fromJson(current.getPreProcessedJson(), Event.class);
            primary.setEventDate(current.getDate());
            primary.addDetails(Constants.KVP_VISIT_GROUP, UUID.randomUUID().toString());
            List<Event> events = new ArrayList<>();
            events.add(primary);
            if (PrEPDirectHivStop.isRecorded(current)) {
                Event closure = gson.fromJson(current.getJson(), Event.class);
                closure.setFormSubmissionId(UUID.nameUUIDFromBytes(("prep:closure:" + current.getFormSubmissionId())
                        .getBytes(StandardCharsets.UTF_8)).toString());
                closure.setEventId(null);
                closure.setEventType(PrEP_CLIENT_NOT_ELIGIBLE);
                events.add(closure);
            }
            for (Event item : events) {
                KvpJsonFormUtils.tagEvent(KvpLibrary.getInstance().context().allSharedPreferences(), item);
                JSONObject json = new JSONObject(JsonFormUtils.gson.toJson(item));
                json.put("eventDate", new DateTime(current.getDate().getTime(), DateTimeZone.UTC).toString());
                NCUtil.getSyncHelper().addEvent(item.getBaseEntityId(), json);
                PrEPCreatinineRegistration.storedEvent(db, item.getFormSubmissionId(), item.getBaseEntityId(), item.getEventType());
                ids.add(item.getFormSubmissionId());
            }
            new PrEPProcessingReceipt().record(db, current, events);
        });
        if (!consumed) {
            throw new IllegalStateException("The positive PrEP Screening is no longer available");
        }
        ClientProcessorForJava processor = NCUtil.getClientProcessorForJava();
        synchronized (processor) {
            processItems(processor, ids);
        }
    }

    static void processCollection(SQLiteDatabase db, Visit visit, Projection process) throws Exception {
        db.beginTransactionNonExclusive();
        ATOMIC_COLLECTION.set(visit.getFormSubmissionId());
        try {
            if (!visit.getProcessed() || PrEPCreatinineSpecimens.find(db, visit.getBaseEntityId(),
                    visit.getVisitId(), visit.getFormSubmissionId(), visit.getVisitId() + "-crcl") == null) {
                PrEPCreatinineRegistration.validateCollectionBeforeProcess(db, visit, new JSONObject(visit.getJson()));
            }
            process.run();
            db.setTransactionSuccessful();
        } finally {
            ATOMIC_COLLECTION.remove();
            db.endTransaction();
        }
    }

    private static void recoverQueuedVisit(SQLiteDatabase db, Visit visit) throws Exception {
        List<String> pending = new ArrayList<>();
        String[] scope = scope(visit);
        try (Cursor rows = db.rawQuery(PENDING_SCOPE, scope)) {
            while (rows.moveToNext()) {
                pending.add(rows.getString(0));
            }
        }
        if (pending.isEmpty()) {
            if (completed(db, scope)) {
                return;
            }
            throw new IllegalStateException("The selected visit has no pending events");
        }
        processItems(NCUtil.getClientProcessorForJava(), pending);
        try (Cursor rows = db.rawQuery(PENDING_SCOPE, scope)) {
            if (rows.moveToFirst()) {
                throw new IllegalStateException("The selected visit still has unfinished processing");
            }
        }
    }

    private static String[] scope(Visit visit) {
        return new String[]{visit.getBaseEntityId(), PrEP_FOLLOWUP_VISIT, visit.getVisitId(), visit.getFormSubmissionId()};
    }

    static boolean reopenRefusedCollection(SQLiteDatabase db, Visit visit) {
        String[] scope = scope(visit);
        db.beginTransactionNonExclusive();
        try {
            try (Cursor rows = db.rawQuery("SELECT v.processed, v.visit_json FROM " + VisitRepository.VISIT_TABLE
                    + " v JOIN prep_visit_state s ON s.visit_id = v.visit_id AND s.submitted = 1"
                    + " WHERE v.base_entity_id = ? AND v.visit_type = ? AND v.visit_id = ? AND v.form_submission_id = ?",
                    scope)) {
                if (!rows.moveToFirst() || !visit.getJson().equals(rows.getString(1))) {
                    return false;
                }
                if (rows.getInt(0) == 1 && !discardUnprojectedCollection(db, scope)) {
                    // An older build may have committed projections already. Keep their receipts and data intact.
                    return false;
                }
            }
            ContentValues draft = new ContentValues();
            draft.put("submitted", 0);
            if (PrEPSubmitProof.hasStateMarker(db)) {
                draft.putNull(PrEPSubmitProof.STATE_MARKER);
            }
            if (db.update("prep_visit_state", draft, "visit_id = ? AND submitted = 1",
                    new String[]{visit.getVisitId()}) != 1) {
                throw new IllegalStateException("Could not reopen the refused creatinine visit");
            }
            db.setTransactionSuccessful();
            return true;
        } finally {
            db.endTransaction();
        }
    }

    private static boolean discardUnprojectedCollection(SQLiteDatabase db, String[] scope) {
        if (!hasTable(db)) {
            return false;
        }
        List<String[]> pending = new ArrayList<>();
        try (Cursor rows = db.rawQuery("SELECT r.item_id, r.event_type, r.succeeded, e.syncStatus FROM "
                + TABLE + " r LEFT JOIN event e ON e.formSubmissionId = r.item_id"
                + " AND e.baseEntityId = r.client_id AND e.eventType = r.event_type WHERE " + SCOPE
                + " ORDER BY r.position", scope)) {
            while (rows.moveToNext()) {
                if (rows.getInt(2) != 0 || !BaseRepository.TYPE_Unprocessed.equals(rows.getString(3))) {
                    return false;
                }
                pending.add(new String[]{rows.getString(0), scope[0], rows.getString(1), BaseRepository.TYPE_Unprocessed});
            }
        }
        if (pending.size() < 2 || !scope[3].equals(pending.get(0)[0])
                || !PrEP_FOLLOWUP_VISIT.equals(pending.get(0)[2])
                || pending.stream().noneMatch(event -> PrEPCreatinineRegistration.derivedCompanion(scope[3]).equals(event[0]))) {
            return false;
        }
        for (String[] event : pending) {
            if (db.delete("event", "formSubmissionId = ? AND baseEntityId = ? AND eventType = ? AND syncStatus = ?",
                    event) != 1) {
                throw new IllegalStateException("Could not discard the unprojected creatinine queue");
            }
        }
        // Leave cancelled receipt identities so an already loaded event cannot go through the generic projector.
        ContentValues cancelled = new ContentValues();
        cancelled.put("succeeded", -1);
        if (db.update(TABLE, cancelled, "client_id = ? AND encounter = ? AND visit_id = ? AND primary_id = ?"
                + " AND succeeded = 0", scope) != pending.size()) {
            throw new IllegalStateException("Could not cancel the unprojected creatinine receipts");
        }
        ContentValues visit = new ContentValues();
        visit.put("processed", 0);
        if (db.update(VisitRepository.VISIT_TABLE, visit, "base_entity_id = ? AND visit_type = ? AND visit_id = ?"
                + " AND form_submission_id = ? AND processed = 1", scope) != 1) {
            throw new IllegalStateException("Could not reopen the unprojected creatinine visit");
        }
        return true;
    }

    public static void processScheduledVisits() throws Exception {
        VisitRepository repository = KvpLibrary.getInstance().visitRepository();
        List<Visit> overdue = new ArrayList<>();
        boolean requiresIndividualProcessing = false;
        for (Visit visit : repository.getAllUnSynced()) {
            if (PrEP_FOLLOWUP_VISIT.equalsIgnoreCase(visit.getVisitType()) && TimeUtils.getElapsedDays(visit.getUpdatedAt()) > 1
                    && repository.canProcessPrEPVisit(visit)) {
                if (PrEPDirectHivStop.isRecorded(visit)) {
                    requiresIndividualProcessing = true;
                } else {
                    overdue.add(visit);
                    requiresIndividualProcessing |= createsSpecimen(visit.getJson())
                            || PrEPInitialScreeningReasons.completedPositiveScreening(visit);
                }
            }
        }
        recoverQueuedCollections(repository);
        if (!requiresIndividualProcessing) {
            PrEPVisitsUtil.processVisits();
            return;
        }
        // Keep scheduled processing and recovery available to ordinary visits while an
        // overdue direct stop waits for the provider to press Process.
        for (Visit visit : overdue) {
            if (PrEPInitialScreeningReasons.completedPositiveScreening(visit)
                    || PrEPVisitsUtil.Complete.equals(PrEPVisitsUtil.getPrEPVisitStatus(visit, repository))) {
                try {
                    processVisit(repository, visit);
                } catch (Exception retryLater) {
                    Timber.w(retryLater);
                }
            }
        }
        recoverQueuedVisits(repository.getReadableDatabase());
    }

    private static void recoverQueuedCollections(VisitRepository repository) {
        SQLiteDatabase db = repository.getReadableDatabase();
        if (!hasTable(db)) {
            return;
        }
        List<Visit> collections = new ArrayList<>();
        try (Cursor rows = db.rawQuery("SELECT v.base_entity_id, v.visit_id, v.form_submission_id, v.visit_json"
                + " FROM " + VisitRepository.VISIT_TABLE + " v WHERE v.processed = 1 AND v.visit_type = ?"
                + " AND EXISTS (SELECT 1 FROM " + TABLE + " r WHERE " + EXACT_VISIT + " AND r.succeeded = 0)"
                + " ORDER BY v.rowid", new String[]{PrEP_FOLLOWUP_VISIT})) {
            while (rows.moveToNext()) {
                try {
                    if (createsSpecimen(rows.getString(3))) {
                        Visit visit = repository.getPrEPVisit(rows.getString(0), rows.getString(1), rows.getString(2));
                        if (visit != null) {
                            collections.add(visit);
                        }
                    }
                } catch (JSONException invalid) {
                    Timber.w(invalid);
                }
            }
        }
        for (Visit visit : collections) {
            try {
                processVisit(repository, visit);
            } catch (Exception retryLater) {
                Timber.w(retryLater);
            }
        }
    }

    private static void recoverQueuedVisits(SQLiteDatabase db) throws Exception {
        ClientProcessorForJava processor = NCUtil.getClientProcessorForJava();
        synchronized (processor) {
            Set<String> pending = new LinkedHashSet<>(unfinishedItems(db));
            try (Cursor rows = db.rawQuery("SELECT formSubmissionId FROM event WHERE syncStatus = ?"
                    + " AND eventType IN (?, ?, ?) AND formSubmissionId <> '' ORDER BY rowid",
                    new String[]{BaseRepository.TYPE_Unprocessed, PrEP_FOLLOWUP_VISIT,
                            PrEPVisitsUtil.TEST_RESULTS_EVENT, PrEP_CLIENT_NOT_ELIGIBLE})) {
                while (rows.moveToNext()) {
                    pending.add(rows.getString(0));
                }
            }
            List<String> submissions = new ArrayList<>(pending);
            for (int offset = 0; offset < submissions.size(); offset += 100) {
                List<String> batch = submissions.subList(offset, Math.min(offset + 100, submissions.size()));
                processItems(processor, batch);
            }
        }
    }

    private static void processItems(ClientProcessorForJava processor, List<String> submissions) throws Exception {
        Map<String, EventClient> events = new HashMap<>();
        for (EventClient event : NCUtil.getSyncHelper().getEvents(submissions)) {
            if (event.getEvent() != null) {
                events.put(event.getEvent().getFormSubmissionId(), event);
            }
        }
        List<EventClient> ordered = new ArrayList<>();
        for (String id : submissions) {
            if (!events.containsKey(id)) {
                throw new IllegalStateException("Could not load the queued PrEP event");
            }
            ordered.add(events.get(id));
        }
        processor.processClient(ordered);
    }

    @Override
    public void record(SQLiteDatabase db, Visit visit, List<org.smartregister.clientandeventmodel.Event> events) {
        // Called within the transaction that persists the queued events and consumes the stage.
        org.smartregister.clientandeventmodel.Event primary = events.get(0);
        try {
            if (createsSpecimen(visit.getJson()) && !visit.getFormSubmissionId().equals(ATOMIC_COLLECTION.get())) {
                throw new IllegalStateException("Local creatinine collections require an atomic PrEP Process");
            }
        } catch (JSONException invalid) {
            throw new IllegalStateException("Cannot read the local PrEP visit", invalid);
        }
        boolean stockOut = PrEPLenStockOut.claimsNoSupply(primary);
        boolean elapsed = PrEPSuppliedAppointment.hasElapsedAdmissionMarker(primary)
                || PrEPSuppliedAppointment.hasElapsedAdmissionMarker(
                        new com.google.gson.Gson().fromJson(visit.getJson(), org.smartregister.clientandeventmodel.Event.class));
        Map<String, List<VisitDetail>> details = KvpLibrary.getInstance().visitDetailsRepository()
                .getPrEPVisitDetails(visit.getVisitId()).stream().collect(java.util.stream.Collectors.groupingBy(
                        VisitDetail::getVisitKey));
        if (PrEPDirectHivStop.isRecorded(visit) || PrEPDirectHivStop.isRecorded(primary)) {
            verifyDirectStop(visit, events, details, EXPLICIT_PROCESS.get());
        }
        PrEPMedicineAdmission admission = PrEPMedicineAdmission.read(visit, primary, details);
        if (elapsed) {
            PrEPSuppliedAppointment.verifyElapsedProcessing(visit, details, primary);
        }
        if (stockOut) {
            LocalDate day = admission == null
                    ? PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime()) : admission.clinicDay;
            boolean accepted = admission == null ? PrEPScreeningInjectableRestriction.verifiedReasons(
                    KvpLibrary.getInstance().visitRepository(), visit, details, visit.getBaseEntityId(),
                    visit.getVisitId(), visit.getFormSubmissionId(), day).contains(
                            PrEPScreeningInjectableRestriction.Reason.LOW_CLEARANCE) : admission.injectableOnly;
            PrEPLenStockOut.requireVerified(primary, accepted, day, details);
            PrEPSuppliedAppointment appointment = PrEPSuppliedAppointment.evaluateSavedDraft(visit, details,
                    visit.getBaseEntityId(), visit.getVisitId(), visit.getFormSubmissionId(), day,
                    PrEPLenStockOut.evidence(visit, primary, details, accepted, day));
            if (appointment == null || !appointment.hasSavedDate()) {
                throw new IllegalStateException("The submitted stock-out referral or appointment changed");
            }
        }
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE + " (item_id TEXT PRIMARY KEY NOT NULL,"
                + " client_id TEXT NOT NULL, encounter TEXT NOT NULL, visit_id TEXT NOT NULL,"
                + " primary_id TEXT NOT NULL, event_type TEXT NOT NULL, position INTEGER NOT NULL,"
                + " succeeded INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE INDEX IF NOT EXISTS prep_processing_receipt_visit ON " + TABLE
                + " (client_id, encounter, visit_id, primary_id, position)");
        int position = 0;
        for (org.smartregister.clientandeventmodel.Event event : events) {
            ContentValues values = new ContentValues();
            values.put("item_id", event.getFormSubmissionId());
            values.put("client_id", visit.getBaseEntityId());
            values.put("encounter", visit.getVisitType());
            values.put("visit_id", visit.getVisitId());
            values.put("primary_id", visit.getFormSubmissionId());
            values.put("event_type", event.getEventType());
            values.put("position", position++);
            db.insertOrThrow(TABLE, null, values);
        }
    }

    static void verifyDirectStop(Visit visit, List<org.smartregister.clientandeventmodel.Event> events,
                                 Map<String, List<VisitDetail>> details, String explicitSubmission) {
        String submission = visit.getFormSubmissionId();
        if (!submission.equals(explicitSubmission)
                || !PrEPDirectHivStop.matchesSaved(visit, details, PrEPScreeningHivHistory.clinicDay())) {
            throw new IllegalStateException("Process requires the exact submitted PrEP stop");
        }
        String closureId = UUID.nameUUIDFromBytes(("prep:closure:" + submission)
                .getBytes(StandardCharsets.UTF_8)).toString();
        long closures = events.stream().filter(event -> PrEP_CLIENT_NOT_ELIGIBLE.equals(event.getEventType())).count();
        org.smartregister.clientandeventmodel.Event closure = events.get(events.size() - 1);
        if (closures != 1 || !PrEP_CLIENT_NOT_ELIGIBLE.equals(closure.getEventType())
                || !closureId.equals(closure.getFormSubmissionId())
                || !visit.getBaseEntityId().equals(closure.getBaseEntityId())) {
            throw new IllegalStateException("The PrEP stop closure does not match its primary submission");
        }
    }

    @Override
    public boolean hasCreatinineTransition(Visit visit) {
        try {
            return PrEPCreatinineLoss.hasAction(new org.json.JSONObject(visit.getJson()));
        } catch (org.json.JSONException e) {
            throw new IllegalStateException("Cannot read the selected creatinine actions", e);
        }
    }

    @Override
    public org.smartregister.clientandeventmodel.Event prepareCreatinineCompanion(SQLiteDatabase db, Visit visit,
            org.smartregister.clientandeventmodel.Event companion) {
        return PrEPCreatinineRegistration.prepareCompanion(db, visit, companion);
    }

    @Override
    public List<String> unfinished(SQLiteDatabase db) {
        return unfinishedItems(db);
    }

    private static List<String> unfinishedItems(SQLiteDatabase db) {
        List<String> ids = new ArrayList<>();
        if (hasTable(db)) {
            try (Cursor rows = db.rawQuery("SELECT item_id FROM " + TABLE
                    + " r WHERE r.succeeded = 0 AND " + CURRENT + " ORDER BY r.rowid", null)) {
                while (rows.moveToNext()) {
                    ids.add(rows.getString(0));
                }
            }
        }
        return ids;
    }

    public static Set<String> unfinishedPrEPVisits(SQLiteDatabase db, String clientId) {
        Set<String> submissions = new HashSet<>();
        if (hasTable(db)) {
            try (Cursor rows = db.rawQuery("SELECT DISTINCT primary_id FROM " + TABLE
                    + " r WHERE r.client_id = ? AND r.encounter = ? AND r.succeeded = 0 AND " + CURRENT,
                    new String[]{clientId, PrEP_FOLLOWUP_VISIT})) {
                while (rows.moveToNext()) {
                    submissions.add(rows.getString(0));
                }
            }
        }
        return submissions;
    }

    public static boolean isComplete(SQLiteDatabase db, String clientId, PrEPVisitDay selected) {
        if (selected.getVisitId() == null || selected.getFormSubmissionId() == null || !hasTable(db)) {
            return false;
        }
        return completed(db, new String[]{clientId, PrEP_FOLLOWUP_VISIT, selected.getVisitId(),
                selected.getFormSubmissionId()});
    }

    private static boolean completed(SQLiteDatabase db, String[] scope) {
        try (Cursor row = db.rawQuery("SELECT MIN(succeeded) FROM " + TABLE + " r WHERE "
                + SCOPE + " AND " + CURRENT, scope)) {
            return row.moveToFirst() && row.getInt(0) == 1;
        }
    }

    public static boolean process(SQLiteDatabase db, org.smartregister.domain.Event event, Projection project,
                                  Runnable acknowledge) throws Exception {
        if (event.getFormSubmissionId() == null || !hasTable(db)) {
            return false;
        }
        db.beginTransactionNonExclusive();
        try {
            boolean alreadyAppliedOrReplaced;
            boolean waitsForEarlierItem;
            try (Cursor row = db.rawQuery("SELECT r.client_id, r.event_type, r.succeeded, " + CURRENT
                    + ", EXISTS (SELECT 1 FROM " + TABLE + " earlier WHERE earlier.client_id = r.client_id"
                    + " AND earlier.encounter = r.encounter AND earlier.visit_id = r.visit_id"
                    + " AND earlier.primary_id = r.primary_id AND earlier.position < r.position"
                    + " AND earlier.succeeded = 0), r.primary_id,"
                    + " (SELECT v.visit_json FROM " + VisitRepository.VISIT_TABLE + " v WHERE " + EXACT_VISIT + ")"
                    + " FROM " + TABLE + " r WHERE r.item_id = ?",
                    new String[]{event.getFormSubmissionId()})) {
                if (!row.moveToFirst()) {
                    db.setTransactionSuccessful();
                    return false;
                }
                if (!row.getString(0).equals(event.getBaseEntityId()) || !row.getString(1).equals(event.getEventType())) {
                    throw new IllegalStateException("The event does not match its PrEP processing receipt");
                }
                if (isCancelledOrAwaitingAtomicCollection(row)) {
                    db.setTransactionSuccessful();
                    return true;
                }
                alreadyAppliedOrReplaced = row.getInt(2) == 1 || row.getInt(3) == 0;
                waitsForEarlierItem = row.getInt(4) != 0;
            }
            if (alreadyAppliedOrReplaced) {
                acknowledge.run();
            } else if (!waitsForEarlierItem) {
                project.run();
                ContentValues success = new ContentValues();
                success.put("succeeded", 1);
                if (db.update(TABLE, success, "item_id = ?", new String[]{event.getFormSubmissionId()}) != 1) {
                    throw new IllegalStateException("Could not record successful PrEP processing");
                }
            }
            db.setTransactionSuccessful();
            return true;
        } finally {
            db.endTransaction();
        }
    }

    private static boolean isCancelledOrAwaitingAtomicCollection(Cursor row) throws JSONException {
        return row.getInt(2) < 0 || row.getInt(2) == 0 && row.getInt(3) == 1
                && !row.getString(5).equals(ATOMIC_COLLECTION.get()) && createsSpecimen(row.getString(6));
    }

    public static boolean hasProjection(SQLiteDatabase db, org.smartregister.domain.Event event, String table) {
        String client = event.getBaseEntityId();
        if (Constants.TABLES.PrEP_REGISTER.equals(table)) {
            try (Cursor row = db.rawQuery("SELECT 1 FROM " + table + " WHERE base_entity_id = ? AND is_closed = 1",
                    new String[]{client})) {
                return row.moveToFirst();
            }
        }
        String submissionColumn = "ec_prep_followup".equals(table) ? "base_entity_id" : "form_submission_id";
        try (Cursor row = db.rawQuery("SELECT 1 FROM " + table + " WHERE entity_id = ? AND " + submissionColumn + " = ?",
                new String[]{client, event.getFormSubmissionId()})) {
            return row.moveToFirst();
        }
    }

    @FunctionalInterface
    public interface Projection {
        void run() throws Exception;
    }

    static boolean hasReceipt(SQLiteDatabase db, String client, String submission) {
        if (!hasTable(db)) {
            return false;
        }
        try (Cursor row = db.rawQuery("SELECT 1 FROM " + TABLE + " WHERE client_id = ? AND primary_id = ? LIMIT 1",
                new String[]{client, submission})) {
            return row.moveToFirst();
        }
    }

    private static boolean hasTable(SQLiteDatabase db) {
        try (Cursor row = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
                new String[]{TABLE})) {
            return row.moveToFirst();
        }
    }
}
