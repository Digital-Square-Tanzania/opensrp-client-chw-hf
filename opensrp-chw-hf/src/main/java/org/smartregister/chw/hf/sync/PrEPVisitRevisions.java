package org.smartregister.chw.hf.sync;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import android.database.Cursor;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.smartregister.chw.anc.util.NCUtils;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.domain.db.EventClient;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PrEPVisitRevisions {
    private static final String ANCESTORS = "kituoniPrepSupersededSubmissions";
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
        Event event = GSON.fromJson(replacement.getJson(), Event.class);
        List<String> chain = ancestors(event.getDetails(), replacement.getFormSubmissionId());
        if (chain.isEmpty() || !chain.get(chain.size() - 1).equals(previous.getFormSubmissionId())
                || !previous.getBaseEntityId().equals(replacement.getBaseEntityId())
                || !previous.getDate().equals(replacement.getDate())) {
            throw new IllegalArgumentException("The PrEP replacement does not match its predecessor");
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
            repository.replacePrEPHistoryVisit(previous, replacement, () -> { });
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    static void project(SQLiteDatabase database, EventClient eventClient, Projection classify,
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
    interface Projection {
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
