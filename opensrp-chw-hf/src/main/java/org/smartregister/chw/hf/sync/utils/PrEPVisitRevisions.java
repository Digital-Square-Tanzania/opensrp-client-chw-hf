package org.smartregister.chw.hf.sync.utils;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import android.content.ContentValues;
import android.database.Cursor;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.anc.util.NCUtils;
import org.smartregister.chw.hf.utils.PrEPProfileVisitState;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.PrEPSubmitProof;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.domain.db.EventClient;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TimeZone;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class PrEPVisitRevisions {
    private static final String ANCESTORS = "kituoniPrepSupersededSubmissions";
    private static final String REOPENED_ANCESTORS = "kituoniPrepReopenedScreeningAncestors";
    private static final String REFUSED_COLLECTION_ANCESTORS = "kituoniPrepRefusedCollectionAncestors";
    private static final String RETIRED = "prep_superseded_submission";
    private static final String EXACT_VISIT = "base_entity_id = ? AND visit_type = ? AND form_submission_id = ?";
    private static final Gson GSON = new Gson();

    private PrEPVisitRevisions() {
    }

    public static void linkReplacement(Event event, String previousSubmissionId) {
        if (StringUtils.isBlank(previousSubmissionId) || !previousSubmissionId.equals(event.getFormSubmissionId())) {
            throw new IllegalArgumentException("A PrEP edit requires an exact predecessor");
        }
        JsonArray chain = new JsonArray();
        ancestors(event.getDetails(), previousSubmissionId).forEach(chain::add);
        chain.add(previousSubmissionId);
        event.addDetails(ANCESTORS, chain.toString());
    }

    // The first submission identifies the logical encounter. Every successor carries the full
    // chain so a device can skip any obsolete delivery without first receiving the intervening events.
    static List<String> ancestors(Map<String, String> details, String submissionId) {
        String encoded = details == null ? null : details.get(ANCESTORS);
        if (encoded == null) {
            return Collections.emptyList();
        }
        JsonElement chain = JsonParser.parseString(encoded);
        if (!chain.isJsonArray() || chain.getAsJsonArray().size() == 0) {
            throw new IllegalArgumentException("Invalid PrEP revision chain");
        }
        Set<String> ids = new LinkedHashSet<>();
        for (JsonElement entry : chain.getAsJsonArray()) {
            if (!entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isString()
                    || StringUtils.isBlank(entry.getAsString()) || entry.getAsString().equals(submissionId)
                    || !ids.add(entry.getAsString())) {
                throw new IllegalArgumentException("Invalid PrEP revision chain");
            }
        }
        return new ArrayList<>(ids);
    }

    public static void replace(VisitRepository repository, Visit previous, Visit replacement) {
        replace(repository, previous, replacement, false, db -> { });
    }

    public static void reopenForInitiation(VisitRepository repository, Visit previous, Visit replacement,
                                           Date now, TimeZone zone) {
        if (!Boolean.TRUE.equals(previous.getProcessed()) || !Boolean.FALSE.equals(replacement.getProcessed())) {
            throw new IllegalArgumentException("A PrEP correction must reopen a completed visit as a draft");
        }
        replace(repository, previous, replacement, true, db -> {
            ContentValues draft = new ContentValues();
            draft.put("submitted", 0);
            if (PrEPSubmitProof.hasStateMarker(db)) {
                draft.putNull(PrEPSubmitProof.STATE_MARKER);
            }
            if (db.update("prep_visit_state", draft, "visit_id = ? AND submitted <> 0",
                    new String[]{replacement.getVisitId()}) != 1) {
                throw new IllegalStateException("Could not reopen the corrected PrEP visit");
            }
            PrEPProfileVisitState profile = PrEPProfileVisitState.read(
                    repository, replacement.getBaseEntityId(), now, zone, true);
            if (profile.action != PrEPProfileVisitState.Action.CONTINUE || profile.visit == null
                    || !replacement.getVisitId().equals(profile.visit.getVisitId())
                    || !replacement.getFormSubmissionId().equals(profile.visit.getFormSubmissionId())) {
                throw new IllegalStateException("The corrected PrEP draft is not the current visit");
            }
        });
    }

    public static boolean isReopenedScreening(Event event) {
        return event != null && event.getDetails() != null && event.getDetails().containsKey(REOPENED_ANCESTORS);
    }

    public static boolean isRefusedCollectionDraft(Visit draft) {
        if (draft == null) {
            return false;
        }
        Map<String, String> details = GSON.fromJson(draft.getJson(), Event.class).getDetails();
        return details != null && details.containsKey(REFUSED_COLLECTION_ANCESTORS);
    }

    /**
     * Earlier Process refusal cleared the submitted state but left its wire revision key in the draft.
     * Move that key to a local draft key only after verifying the exact original specimen and lineage.
     */
    public static Visit recoverRefusedCollectionDraft(VisitRepository repository, Visit draft) throws JSONException {
        if (draft == null) {
            return null;
        }
        JSONObject source = new JSONObject(draft.getJson());
        JSONObject routing = source.optJSONObject("details");
        if (routing == null || !routing.has(ANCESTORS)) {
            return draft;
        }
        SQLiteDatabase db = repository.getWritableDatabase();
        String visit = draft.getVisitId();
        String client = draft.getBaseEntityId();
        String submission = draft.getFormSubmissionId();
        if (routing.has(REFUSED_COLLECTION_ANCESTORS) || routing.has(REOPENED_ANCESTORS)
                || !sameDraftSnapshots(draft)) {
            throw new IllegalStateException("The refused PrEP selection has inconsistent revision snapshots");
        }
        db.beginTransactionNonExclusive();
        try {
            String scope = "visit_id = ? AND base_entity_id = ? AND visit_type = ? AND form_submission_id = ?"
                    + " AND processed = 0 AND visit_json = ? AND pre_processed = ?"
                    + " AND EXISTS (SELECT 1 FROM prep_visit_state s WHERE s.visit_id = ? AND s.submitted = 0)";
            String[] arguments = {visit, client, PrEP_FOLLOWUP_VISIT, submission, draft.getJson(),
                    draft.getPreProcessedJson(), visit};
            try (Cursor rows = db.query(VisitRepository.VISIT_TABLE, new String[]{"visit_id"},
                    scope, arguments, null, null, null)) {
                if (rows.getCount() != 1) {
                    throw new IllegalStateException("The refused PrEP draft changed");
                }
            }
            requireUnqueued(db, submission);
            verifyRefusedCollection(db, draft);
            ContentValues values = new ContentValues();
            values.put("visit_json", reopenSnapshot(draft.getJson(), REFUSED_COLLECTION_ANCESTORS));
            values.put("pre_processed", reopenSnapshot(draft.getPreProcessedJson(), REFUSED_COLLECTION_ANCESTORS));
            if (db.update(VisitRepository.VISIT_TABLE, values, scope, arguments) != 1) {
                throw new IllegalStateException("The refused PrEP draft changed during recovery");
            }
            Visit current = repository.getPrEPVisit(client, visit, submission);
            if (current == null) {
                throw new IllegalStateException("The recovered PrEP draft is unavailable");
            }
            db.setTransactionSuccessful();
            return current;
        } finally {
            db.endTransaction();
        }
    }

    private static boolean sameDraftSnapshots(Visit draft) {
        JsonElement saved = JsonParser.parseString(draft.getJson());
        JsonElement staged = JsonParser.parseString(draft.getPreProcessedJson());
        if (!saved.isJsonObject() || !staged.isJsonObject()) {
            return false;
        }
        for (String key : new String[]{"baseEntityId", "formSubmissionId", "eventType", "eventDate", "details", "obs"}) {
            if (!Objects.equals(saved.getAsJsonObject().get(key), staged.getAsJsonObject().get(key))) {
                return false;
            }
        }
        return true;
    }

    static JSONObject unqueuedSnapshot(SQLiteDatabase db, String client, String submission) throws JSONException {
        if (hasFollowup(db, client, submission) || PrEPProcessingReceipt.hasReceipt(db, client, submission)) {
            return null;
        }
        requireUnqueued(db, submission);
        try (Cursor row = db.rawQuery("SELECT visit_json FROM " + RETIRED
                + " WHERE client_id = ? AND submission_id = ?", new String[]{client, submission})) {
            return row.moveToFirst() && !row.isNull(0) ? new JSONObject(row.getString(0)) : null;
        }
    }

    private static void requireUnqueued(SQLiteDatabase db, String submission) {
        try (Cursor queued = db.rawQuery("SELECT 1 FROM event WHERE formSubmissionId IN (?, ?) LIMIT 1",
                new String[]{submission, PrEPCreatinineRegistration.derivedCompanion(submission)})) {
            if (queued.moveToFirst()) {
                throw new IllegalStateException("The PrEP submission already has a queued event");
            }
        }
    }

    public static void verifyRefusedCollectionWrite(SQLiteDatabase db, Visit previous, Visit replacement)
            throws JSONException {
        try (Cursor selected = db.query(VisitRepository.VISIT_TABLE, new String[]{"visit_id"},
                "base_entity_id = ? AND visit_type = ? AND visit_id = ? AND form_submission_id = ?"
                        + " AND processed = 0 AND visit_json = ? AND pre_processed = ?",
                new String[]{previous.getBaseEntityId(), PrEP_FOLLOWUP_VISIT, previous.getVisitId(), previous.getFormSubmissionId(),
                        previous.getJson(), previous.getPreProcessedJson()}, null, null, null)) {
            if (selected.getCount() != 1) {
                throw new IllegalStateException("The recovered PrEP draft changed before Save");
            }
        }
        requireUnqueued(db, previous.getFormSubmissionId());
        if (!sameDraftSnapshots(replacement)) {
            throw new IllegalStateException("The recovered PrEP replacement does not match its staged snapshot");
        }
        verifyRefusedCollection(db, replacement);
    }

    private static void verifyRefusedCollection(SQLiteDatabase db, Visit visit) throws JSONException {
        JSONObject source = new JSONObject(visit.getJson());
        Event event = GSON.fromJson(visit.getJson(), Event.class);
        restoreReopenedAncestry(event, () -> db);
        List<String> lineage = ancestors(event.getDetails(), visit.getFormSubmissionId());
        if (lineage.isEmpty() || lineage.stream().anyMatch(id -> !isRetired(db, visit.getBaseEntityId(), id))) {
            throw new IllegalStateException("The refused PrEP draft lacks its original local revision chain");
        }
        source.getJSONObject("details").put(ANCESTORS, event.getDetails().get(ANCESTORS));
        if (PrEPCreatinineRegistration.retainedHistoryResult(db, visit, source) == null) {
            throw new IllegalStateException("The refused PrEP draft lacks an unchanged verified creatinine result");
        }
    }

    public static void restoreReopenedAncestry(VisitRepository repository, Event event) {
        restoreReopenedAncestry(event, () -> repository.getReadableDatabase());
    }

    private static void restoreReopenedAncestry(Event event, Supplier<SQLiteDatabase> readableDatabase) {
        Map<String, String> details = event == null ? null : event.getDetails();
        if (details == null) {
            return;
        }
        String key = details.containsKey(REFUSED_COLLECTION_ANCESTORS) ? REFUSED_COLLECTION_ANCESTORS : REOPENED_ANCESTORS;
        if (!details.containsKey(key)) {
            return;
        }
        String lineage = details.get(key);
        List<String> chain = ancestors(Collections.singletonMap(ANCESTORS, lineage), event.getFormSubmissionId());
        if (details.containsKey(ANCESTORS)
                || (details.containsKey(REOPENED_ANCESTORS) && details.containsKey(REFUSED_COLLECTION_ANCESTORS))
                || chain.isEmpty()) {
            throw new IllegalStateException("The reopened PrEP visit has unverified revision history");
        }
        SQLiteDatabase db = readableDatabase.get();
        if (chain.stream().anyMatch(id -> !isRetired(db, event.getBaseEntityId(), id))) {
            throw new IllegalStateException("The reopened PrEP visit has unverified revision history");
        }
        details.remove(key);
        event.addDetails(ANCESTORS, lineage);
    }

    private static String reopenSnapshot(String payload, String draftKey) {
        try {
            JSONObject event = new JSONObject(payload);
            JSONObject details = event.getJSONObject("details");
            details.put(draftKey, details.getString(ANCESTORS));
            details.remove(ANCESTORS);
            return event.toString();
        } catch (JSONException e) {
            throw new IllegalArgumentException("The reopened PrEP visit has invalid revision history", e);
        }
    }

    private static void replace(VisitRepository repository, Visit previous, Visit replacement,
                                boolean reopen, Consumer<SQLiteDatabase> afterReplacement) {
        Event event = GSON.fromJson(replacement.getJson(), Event.class);
        List<String> chain = ancestors(event.getDetails(), replacement.getFormSubmissionId());
        if (chain.isEmpty() || !chain.get(chain.size() - 1).equals(previous.getFormSubmissionId())
                || !previous.getBaseEntityId().equals(replacement.getBaseEntityId())
                || !previous.getDate().equals(replacement.getDate())) {
            throw new IllegalArgumentException("The PrEP replacement does not match its predecessor");
        }
        if (reopen) {
            // The shared draft readers reserve the submitted-revision key for submitted rows.
            // Retain the ancestry in the local draft and restore its wire key at final Submit.
            replacement.setJson(reopenSnapshot(replacement.getJson(), REOPENED_ANCESTORS));
            replacement.setPreProcessedJson(reopenSnapshot(replacement.getPreProcessedJson(), REOPENED_ANCESTORS));
        }
        SQLiteDatabase database = repository.getWritableDatabase();
        database.beginTransactionNonExclusive();
        try {
            createTable(database);
            String client = previous.getBaseEntityId();
            if (isRetired(database, client, previous.getFormSubmissionId())) {
                throw new IllegalStateException("The selected PrEP submission has been superseded");
            }
            for (String submission : chain) {
                retireVisit(database, client, submission, previous.getVisitId());
            }
            // The KVP writer checks the previous client, visit and submission again in the
            // transaction. The revision chain now replaces its target-only Delete Event.
            PrEPCreatinineRegistration.correctHistoryResult(database, previous, replacement);
            repository.replacePrEPHistoryVisit(previous, replacement, () -> afterReplacement.accept(database));
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    public static void project(SQLiteDatabase database, EventClient eventClient, Projection classify,
                        Runnable completeObsoleteEvent) throws Exception {
        org.smartregister.domain.Event event = eventClient.getEvent();
        String client = event.getBaseEntityId();
        String submission = event.getFormSubmissionId();
        if (StringUtils.isAnyBlank(client, submission)) {
            throw new IllegalArgumentException("A PrEP projection requires a client and submission");
        }
        List<String> chain = ancestors(event.getDetails(), submission);
        database.beginTransactionNonExclusive();
        try {
            createTable(database);
            if (isRetired(database, client, submission)) {
                // The primary event stays in the sync repository as an audit record.
                completeObsoleteEvent.run();
            } else {
                NCUtils.processHomeVisit(eventClient, database);
                if (!hasVisit(database, client, submission)) {
                    throw new IllegalStateException("Could not project the selected PrEP submission");
                }
                Boolean classified = classify.run();
                if (classified == null) {
                    throw new IllegalStateException("Could not classify the selected PrEP submission");
                }
                if (classified && !chain.isEmpty() && !hasFollowup(database, client, submission)) {
                    throw new IllegalStateException("Could not create the corrected PrEP follow-up");
                }
                for (String ancestor : chain) {
                    retireVisit(database, client, ancestor, null);
                    if (classified) {
                        database.delete("ec_prep_followup", "entity_id = ? AND base_entity_id = ?",
                                new String[]{client, ancestor});
                    }
                }
            }
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    @FunctionalInterface
    public interface Projection {
        Boolean run() throws Exception;
    }

    private static void createTable(SQLiteDatabase database) {
        database.execSQL("CREATE TABLE IF NOT EXISTS " + RETIRED
                + " (client_id TEXT NOT NULL, submission_id TEXT NOT NULL, visit_json TEXT,"
                + " PRIMARY KEY (client_id, submission_id))");
    }

    private static boolean isRetired(SQLiteDatabase database, String client, String submission) {
        try (Cursor cursor = database.query(RETIRED, new String[]{"submission_id"},
                "client_id = ? AND submission_id = ?", new String[]{client, submission}, null, null, null, "1")) {
            return cursor.moveToFirst();
        }
    }

    private static boolean hasVisit(SQLiteDatabase database, String client, String submission) {
        try (Cursor cursor = database.query(VisitRepository.VISIT_TABLE, new String[]{"visit_id"},
                EXACT_VISIT, visitKey(client, submission), null, null, null, "1")) {
            return cursor.moveToFirst();
        }
    }

    private static boolean hasFollowup(SQLiteDatabase database, String client, String submission) {
        try (Cursor cursor = database.query("ec_prep_followup", new String[]{"base_entity_id"},
                "entity_id = ? AND base_entity_id = ?", new String[]{client, submission}, null, null, null, "1")) {
            return cursor.moveToFirst();
        }
    }

    private static void retireVisit(SQLiteDatabase database, String client, String submission, String keepVisitId) {
        String[] key = visitKey(client, submission);
        List<String> visitIds = new ArrayList<>();
        String archivedJson = null;
        try (Cursor cursor = database.query(VisitRepository.VISIT_TABLE, new String[]{"visit_id", "visit_json"},
                EXACT_VISIT, key, null, null, null)) {
            while (cursor.moveToNext()) {
                if (archivedJson == null) {
                    archivedJson = cursor.getString(1);
                }
                if (!cursor.getString(0).equals(keepVisitId)) {
                    visitIds.add(cursor.getString(0));
                }
            }
        }
        database.execSQL("INSERT OR IGNORE INTO " + RETIRED + " (client_id, submission_id, visit_json) VALUES (?, ?, ?)",
                new Object[]{client, submission, archivedJson});
        for (String visitId : visitIds) {
            database.delete("visit_details", "visit_id = ?", new String[]{visitId});
            database.delete(VisitRepository.VISIT_TABLE, "visit_id = ? AND " + EXACT_VISIT,
                    new String[]{visitId, client, PrEP_FOLLOWUP_VISIT, submission});
            // Local IDs are regenerated by ANC. A day lock belongs only to the removed projection.
            try (Cursor cursor = database.rawQuery(
                    "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'prep_visit_state'", null)) {
                if (cursor.moveToFirst()) {
                    database.delete("prep_visit_state", "visit_id = ?", new String[]{visitId});
                }
            }
        }
    }

    private static String[] visitKey(String client, String submission) {
        return new String[]{client, PrEP_FOLLOWUP_VISIT, submission};
    }
}
