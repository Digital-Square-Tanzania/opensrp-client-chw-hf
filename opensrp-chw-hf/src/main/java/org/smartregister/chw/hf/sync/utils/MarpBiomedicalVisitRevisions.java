package org.smartregister.chw.hf.sync.utils;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;

import android.database.Cursor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTime;
import org.smartregister.chw.anc.util.NCUtils;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.domain.db.EventClient;
import org.smartregister.util.JsonFormUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class MarpBiomedicalVisitRevisions {
    private static final String ANCESTORS = "kituoniMarpBiomedicalSupersededSubmissions";
    private static final String VISIT_INSTANT = "kituoniMarpBiomedicalVisitInstant";
    private static final String WIRE_INSTANT = "kituoniMarpBiomedicalWireInstant";
    private static final String ROOT_WIRE_INSTANT = "kituoniMarpBiomedicalRootWireInstant";
    private static final String RETIRED = "marp_biomedical_superseded_submission";
    private static final String VISIT_KEY = "base_entity_id = ? AND visit_type = ? AND form_submission_id = ?";
    private static final String SERVICE_TABLE = "ec_kvp_bio_medical_services";
    private static final String SERVICE_KEY = "entity_id = ? AND base_entity_id = ?";

    private MarpBiomedicalVisitRevisions() {
    }

    public static void linkReplacement(Event replacement, Event previous, Visit selected) {
        if (previous == null || selected == null || !matchesIdentity(selected, previous)
                || !matchesRetainedInstant(selected, previous)
                || !replacement.getBaseEntityId().equals(selected.getBaseEntityId())
                || !KVP_BIO_MEDICAL_SERVICE_VISIT.equals(replacement.getEventType())
                || !Objects.equals(selected.getDate(), replacement.getEventDate())) {
            throw new IllegalStateException("The Biomedical edit does not match the selected submission");
        }
        long instant = selected.getDate().getTime();
        List<String> predecessors = ancestors(previous.getDetails(), selected.getFormSubmissionId());
        JsonArray chain = new JsonArray();
        predecessors.forEach(chain::add);
        chain.add(selected.getFormSubmissionId());
        long rootWireInstant = predecessors.isEmpty() ? previous.getEventDate().getTime()
                : dateDetail(previous.getDetails(), ROOT_WIRE_INSTANT, instant);
        replacement.addDetails(ANCESTORS, chain.toString());
        replacement.addDetails(VISIT_INSTANT, Long.toString(instant));
        replacement.addDetails(WIRE_INSTANT, Long.toString(wireInstant(wireDate(selected.getDate()))));
        replacement.addDetails(ROOT_WIRE_INSTANT, Long.toString(rootWireInstant));
    }

    private static boolean matchesIdentity(Visit selected, Event previous) {
        return StringUtils.isNotBlank(selected.getFormSubmissionId())
                && selected.getFormSubmissionId().equals(previous.getFormSubmissionId())
                && selected.getBaseEntityId().equals(previous.getBaseEntityId())
                && KVP_BIO_MEDICAL_SERVICE_VISIT.equals(selected.getVisitType())
                && selected.getVisitType().equals(previous.getEventType());
    }

    private static boolean matchesRetainedInstant(Visit selected, Event previous) {
        if (selected.getDate() == null || previous.getEventDate() == null) {
            return false;
        }
        long parsed = previous.getEventDate().getTime();
        if (sameWireInstant(selected.getDate().getTime(), parsed)) {
            return true;
        }
        if (StringUtils.isBlank(selected.getJson())) {
            return false;
        }

        // KVP's local Visit writer formats a local wall-clock Date with a literal Z.
        // Accept that representation only when it is the exact value in this retained row.
        JsonElement expected = wireDate(selected.getDate());
        JsonElement retained = JsonParser.parseString(selected.getJson()).getAsJsonObject().get("eventDate");
        return expected.equals(retained) && wireInstant(expected) == parsed;
    }

    private static JsonElement wireDate(Date date) {
        return JsonFormUtils.gson.toJsonTree(date);
    }

    private static long wireInstant(JsonElement date) {
        return JsonFormUtils.gson.fromJson(date, DateTime.class).getMillis();
    }

    private static long dateDetail(Map<String, String> details, String key, long fallback) {
        String value = details == null ? null : details.get(key);
        return value == null ? fallback : Long.parseLong(value);
    }

    private static boolean sameWireInstant(long first, long second) {
        // The existing MARP pre-processed form JSON can serialize dates at second precision.
        return Math.floorDiv(first, 1000) == Math.floorDiv(second, 1000);
    }

    // The first submission is the stable logical visit ID. Carry the full chain so a
    // device can recognize older versions even when it missed an intervening edit.
    static List<String> ancestors(Map<String, String> details, String submission) {
        String encoded = details == null ? null : details.get(ANCESTORS);
        if (encoded == null) {
            return Collections.emptyList();
        }
        JsonElement parsed = JsonParser.parseString(encoded);
        Set<String> chain = new LinkedHashSet<>();
        if (!parsed.isJsonArray() || parsed.getAsJsonArray().size() == 0) {
            throw new IllegalArgumentException("Invalid Biomedical revision chain");
        }
        for (JsonElement value : parsed.getAsJsonArray()) {
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                    || StringUtils.isBlank(value.getAsString()) || value.getAsString().equals(submission)
                    || !chain.add(value.getAsString())) {
                throw new IllegalArgumentException("Invalid Biomedical revision chain");
            }
        }
        return new ArrayList<>(chain);
    }

    public static void replaceLocal(VisitRepository repository, Visit selected, Visit replacement, Event event) {
        SQLiteDatabase db = repository.getWritableDatabase();
        // The card transaction also writes and verifies the replacement's visit details.
        Visit persisted = repository.getVisitByVisitId(db, selected.getVisitId());
        List<String> chain = ancestors(event.getDetails(), replacement.getFormSubmissionId());
        if (persisted == null || !selected.getVisitId().equals(replacement.getVisitId())
                || !matchesIdentity(replacement, event) || !Objects.equals(replacement.getDate(), event.getEventDate())
                || !persisted.getBaseEntityId().equals(selected.getBaseEntityId())
                || !persisted.getVisitType().equals(selected.getVisitType())
                || !persisted.getFormSubmissionId().equals(selected.getFormSubmissionId())
                || !Objects.equals(persisted.getDate(), selected.getDate())
                || !Objects.equals(persisted.getJson(), selected.getJson())
                || !Objects.equals(persisted.getProcessed(), selected.getProcessed())
                || chain.isEmpty() || !chain.get(chain.size() - 1).equals(persisted.getFormSubmissionId())) {
            throw new IllegalStateException("The selected Biomedical visit changed before submit");
        }

        String client = replacement.getBaseEntityId();
        createRetirementTable(db);
        if (successor(db, client, selected.getFormSubmissionId()) != null) {
            throw new IllegalStateException("The selected Biomedical submission has already been replaced");
        }
        markAncestors(db, client, replacement.getFormSubmissionId(), chain);
        // Keep the last processed report row until the replacement has projected successfully.
        removeVisit(db, client, persisted.getFormSubmissionId(), persisted.getVisitId());
        repository.addVisit(replacement, db);
        Visit saved = repository.getVisitByVisitId(db, replacement.getVisitId());
        if (saved == null || !saved.getFormSubmissionId().equals(replacement.getFormSubmissionId())
                || !Objects.equals(saved.getJson(), replacement.getJson())) {
            throw new IllegalStateException("Could not save the corrected Biomedical visit");
        }
    }

    public static void project(SQLiteDatabase db, EventClient eventClient, Classification classify) throws Exception {
        org.smartregister.domain.Event event = eventClient.getEvent();
        String client = event.getBaseEntityId();
        String submission = event.getFormSubmissionId();
        if (StringUtils.isAnyBlank(client, submission) || event.getEventDate() == null) {
            throw new IllegalArgumentException("A Biomedical projection requires a client, submission and date");
        }
        List<String> chain = ancestors(event.getDetails(), submission);
        DateTime receivedDate = event.getEventDate();
        long instant = receivedDate.getMillis();
        long rootWireInstant = instant;
        if (!chain.isEmpty()) {
            instant = Long.parseLong(event.getDetails().get(VISIT_INSTANT));
            long expectedWireInstant = dateDetail(event.getDetails(), WIRE_INSTANT, instant);
            if (!sameWireInstant(receivedDate.getMillis(), instant)
                    && !sameWireInstant(receivedDate.getMillis(), expectedWireInstant)) {
                throw new IllegalArgumentException("A Biomedical correction cannot change the visit instant");
            }
            rootWireInstant = dateDetail(event.getDetails(), ROOT_WIRE_INSTANT, instant);
        }
        db.beginTransactionNonExclusive();
        try {
            createRetirementTable(db);
            if (successor(db, client, submission) == null) {
                // Apply the verified instant to derived rows. Leave the received audit payload intact.
                event.setEventDate(receivedDate.withMillis(instant));
                projectCurrent(db, eventClient, classify, client, submission, instant, rootWireInstant, chain);
            }
            db.setTransactionSuccessful();
        } finally {
            event.setEventDate(receivedDate);
            db.endTransaction();
        }
    }

    private static void projectCurrent(SQLiteDatabase db, EventClient eventClient, Classification classify,
                                       String client, String submission, long instant, long rootWireInstant,
                                       List<String> chain)
            throws Exception {
        if (chain.isEmpty()) {
            // Existing submissions use the normal visit and classification behavior.
            NCUtils.processHomeVisit(eventClient, db);
            classify.run();
            return;
        }

        String retainedVisit = findVisit(db, client, submission, instant, instant);
        markAncestors(db, client, submission, chain);
        NCUtils.processHomeVisit(eventClient, db);
        String projectedVisit = findVisit(db, client, submission, instant, instant);
        if (projectedVisit == null || !Boolean.TRUE.equals(classify.run()) || !hasService(db, client, submission)) {
            throw new IllegalStateException("Could not project the corrected Biomedical visit");
        }

        // Prefer the existing local ID. On re-ingest, transfer the nearest predecessor's
        // local ID so existing in-device references continue to point at this visit.
        for (int i = chain.size() - 1; i >= 0; i--) {
            String ancestor = chain.get(i);
            // An unlinked root reconstructed by ANC can still carry its original wire instant.
            String previousVisit = findVisit(db, client, ancestor, instant, i == 0 ? rootWireInstant : instant);
            if (previousVisit != null) {
                removeVisit(db, client, ancestor, previousVisit);
                if (retainedVisit == null) {
                    retainedVisit = previousVisit;
                }
            }
            db.delete(SERVICE_TABLE, SERVICE_KEY, new String[]{client, ancestor});
        }
        String visitId = retainedVisit == null ? projectedVisit : retainedVisit;
        db.execSQL("UPDATE visits SET visit_id = ?, visit_date = ? WHERE visit_id = ? AND " + VISIT_KEY,
                new Object[]{visitId, instant, projectedVisit, client, KVP_BIO_MEDICAL_SERVICE_VISIT, submission});
        if (!visitId.equals(projectedVisit)) {
            db.execSQL("UPDATE visit_details SET visit_id = ? WHERE visit_id = ?",
                    new Object[]{visitId, projectedVisit});
        }
    }

    @FunctionalInterface
    public interface Classification {
        Boolean run() throws Exception;
    }

    private static void createRetirementTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + RETIRED
                + " (client_id TEXT NOT NULL, submission_id TEXT NOT NULL,"
                + " successor_id TEXT NOT NULL, PRIMARY KEY (client_id, submission_id))");
    }

    private static void markAncestors(SQLiteDatabase db, String client, String submission,
                                      List<String> chain) {
        for (int i = 0; i < chain.size(); i++) {
            String ancestor = chain.get(i);
            String successor = successor(db, client, ancestor);
            if (successor != null && !submission.equals(successor)
                    && !chain.subList(i + 1, chain.size()).contains(successor)) {
                throw new IllegalStateException("Conflicting Biomedical revisions require reconciliation");
            }
            db.execSQL("INSERT OR REPLACE INTO " + RETIRED + " VALUES (?, ?, ?)",
                    new Object[]{client, ancestor, submission});
        }
    }

    private static String successor(SQLiteDatabase db, String client, String submission) {
        try (Cursor cursor = db.rawQuery("SELECT successor_id FROM " + RETIRED
                + " WHERE client_id = ? AND submission_id = ?",
                new String[]{client, submission})) {
            return cursor.moveToFirst() ? cursor.getString(0) : null;
        }
    }

    private static String findVisit(SQLiteDatabase db, String client, String submission, long instant, long wireInstant) {
        try (Cursor cursor = db.rawQuery("SELECT visit_id, visit_date FROM visits WHERE " + VISIT_KEY,
                new String[]{client, KVP_BIO_MEDICAL_SERVICE_VISIT, submission})) {
            if (!cursor.moveToFirst()) {
                return null;
            }
            String visitId = cursor.getString(0);
            long persistedInstant = cursor.getLong(1);
            if (StringUtils.isBlank(visitId) || (!sameWireInstant(instant, persistedInstant)
                    && !sameWireInstant(wireInstant, persistedInstant)) || cursor.moveToNext()) {
                throw new IllegalStateException("Biomedical submission has an ambiguous visit identity");
            }
            return visitId;
        }
    }

    private static void removeVisit(SQLiteDatabase db, String client, String submission, String visitId) {
        if (db.delete("visits", "visit_id = ? AND " + VISIT_KEY
                        + " AND (SELECT count(*) FROM visits WHERE visit_id = ?) = 1",
                new String[]{visitId, client, KVP_BIO_MEDICAL_SERVICE_VISIT, submission, visitId}) != 1) {
            throw new IllegalStateException("Could not remove the exact Biomedical predecessor projection");
        }
        db.delete("visit_details", "visit_id = ?", new String[]{visitId});
    }

    private static boolean hasService(SQLiteDatabase db, String client, String submission) {
        try (Cursor cursor = db.rawQuery("SELECT 1 FROM " + SERVICE_TABLE + " WHERE " + SERVICE_KEY,
                new String[]{client, submission})) {
            return cursor.moveToFirst();
        }
    }
}
