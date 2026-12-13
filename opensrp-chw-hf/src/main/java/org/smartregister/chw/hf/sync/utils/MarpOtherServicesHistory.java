package org.smartregister.chw.hf.sync.utils;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT;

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
import java.util.Date;
import java.util.List;
import java.util.Map;

/** Keeps one current projection for an exact Other Services History correction. */
public final class MarpOtherServicesHistory {
    private static final String PREDECESSORS = "kituoniMarpOtherServicesPredecessors";
    private static final String SERVICE_INSTANT = "kituoniMarpOtherServicesServiceInstant";
    private static final String WIRE_INSTANT = "kituoniMarpOtherServicesWireInstant";
    private static final String ROOT_WIRE_INSTANT = "kituoniMarpOtherServicesRootWireInstant";
    private static final String RETIRED = "marp_other_services_superseded_submission";
    private static final String VISIT_KEY = "base_entity_id = ? AND visit_type = ? AND form_submission_id = ?";
    private static final String SERVICE_TABLE = "ec_kvp_other_services";
    private static final String SERVICE_KEY = "entity_id = ? AND base_entity_id = ?";

    private MarpOtherServicesHistory() {
    }

    public static void linkCorrection(Event correction, Event previous, Visit selected) {
        if (previous == null || previous.getEventDate() == null || selected.getDate() == null
                || !KVP_OTHER_SERVICE_VISIT.equals(selected.getVisitType())
                || !selected.getVisitType().equals(previous.getEventType())
                || !selected.getVisitType().equals(correction.getEventType())
                || !selected.getBaseEntityId().equals(previous.getBaseEntityId())
                || !selected.getBaseEntityId().equals(correction.getBaseEntityId())
                || !selected.getFormSubmissionId().equals(previous.getFormSubmissionId())
                || !selected.getDate().equals(correction.getEventDate())
                || StringUtils.isBlank(correction.getFormSubmissionId())) {
            throw new IllegalStateException("The correction does not match the selected Other Services submission");
        }
        long instant = selected.getDate().getTime();
        JsonElement retained = JsonParser.parseString(selected.getJson()).getAsJsonObject().get("eventDate");
        JsonElement canonicalWire = JsonFormUtils.gson.toJsonTree(selected.getDate());
        long retainedWire = parseWireInstant(retained);
        if (!sameSecond(instant, previous.getEventDate().getTime())
                && !canonicalWire.equals(retained)) {
            throw new IllegalStateException("The selected Other Services service instant does not match its payload");
        }

        List<String> chain = predecessors(previous.getDetails(), previous.getFormSubmissionId());
        long rootWire = chain.isEmpty() ? retainedWire : detailInstant(previous.getDetails(), ROOT_WIRE_INSTANT);
        if (!chain.isEmpty() && detailInstant(previous.getDetails(), SERVICE_INSTANT) != instant) {
            throw new IllegalStateException("An Other Services correction cannot move its service instant");
        }
        chain.add(previous.getFormSubmissionId());
        JsonArray encoded = new JsonArray();
        chain.forEach(encoded::add);
        correction.addDetails(PREDECESSORS, encoded.toString());
        correction.addDetails(SERVICE_INSTANT, Long.toString(instant));
        correction.addDetails(WIRE_INSTANT, Long.toString(parseWireInstant(canonicalWire)));
        correction.addDetails(ROOT_WIRE_INSTANT, Long.toString(rootWire));
    }

    /** Called inside the card transaction, together with writing the new details. */
    public static void stage(SQLiteDatabase db, VisitRepository repository, Visit selected,
                             Visit replacement, Event correction) {
        List<String> chain = predecessors(correction.getDetails(), correction.getFormSubmissionId());
        long instant = selected.getDate().getTime();
        if (!selected.getVisitId().equals(findVisit(db, selected.getBaseEntityId(),
                selected.getFormSubmissionId(), instant, instant))) {
            throw new IllegalStateException("The selected Other Services row is ambiguous");
        }
        createRetirementTable(db);
        recordPredecessors(db, correction.getBaseEntityId(), correction.getFormSubmissionId(), chain, instant,
                detailInstant(correction.getDetails(), ROOT_WIRE_INSTANT),
                detailInstant(correction.getDetails(), WIRE_INSTANT));
        // Keep the existing classified service available until the correction projects successfully.
        removeVisit(db, selected.getBaseEntityId(), selected.getFormSubmissionId(), selected.getVisitId());
        repository.addVisit(replacement, db);
        Visit saved = repository.getVisitByVisitId(db, replacement.getVisitId());
        if (saved == null || !correction.getFormSubmissionId().equals(saved.getFormSubmissionId())
                || !replacement.getDate().equals(saved.getDate()) || !replacement.getJson().equals(saved.getJson())) {
            throw new IllegalStateException("The corrected Other Services row could not be saved");
        }
    }

    // Fresh submissions keep the existing processor path. The processor monitor also protects local staging.
    public static boolean projectIfTracked(SQLiteDatabase db, EventClient eventClient, Classification classify) throws Exception {
        org.smartregister.domain.Event event = eventClient.getEvent();
        String client = event.getBaseEntityId();
        String submission = event.getFormSubmissionId();
        List<String> chain = predecessors(event.getDetails(), submission);
        if (chain.isEmpty() && (!hasRetirementTable(db) || !isRetired(db, client, submission))) {
            return false;
        }
        if (!KVP_OTHER_SERVICE_VISIT.equals(event.getEventType()) || StringUtils.isAnyBlank(client, submission)
                || event.getEventDate() == null) {
            throw new IllegalStateException("An Other Services correction requires an exact client, submission and date");
        }
        DateTime receivedDate = event.getEventDate();
        db.beginTransactionNonExclusive();
        try {
            createRetirementTable(db);
            if (!verifyRetired(db, client, submission, receivedDate.getMillis())) {
                long instant = detailInstant(event.getDetails(), SERVICE_INSTANT);
                long wire = detailInstant(event.getDetails(), WIRE_INSTANT);
                long rootWire = detailInstant(event.getDetails(), ROOT_WIRE_INSTANT);
                if (chain.isEmpty() || (!sameSecond(receivedDate.getMillis(), instant)
                        && !sameSecond(receivedDate.getMillis(), wire))) {
                    throw new IllegalStateException("The correction changed the Other Services service instant");
                }
                event.setEventDate(receivedDate.withMillis(instant));
                projectCurrent(db, eventClient, classify, client, submission, chain, instant, wire, rootWire);
            }
            db.setTransactionSuccessful();
        } finally {
            event.setEventDate(receivedDate);
            db.endTransaction();
        }
        return true;
    }

    private static void projectCurrent(SQLiteDatabase db, EventClient eventClient, Classification classify,
                                       String client, String submission, List<String> chain, long instant,
                                       long wire, long rootWire) throws Exception {
        String retainedVisit = findVisit(db, client, submission, instant, instant);
        recordPredecessors(db, client, submission, chain, instant, rootWire, wire);
        NCUtils.processHomeVisit(eventClient, db);
        String projected = findVisit(db, client, submission, instant, instant);
        if (projected == null || !Boolean.TRUE.equals(classify.run())
                || !exists(db, "SELECT 1 FROM " + SERVICE_TABLE + " WHERE " + SERVICE_KEY, client, submission)) {
            throw new IllegalStateException("The corrected Other Services submission could not be projected");
        }
        for (int i = chain.size() - 1; i >= 0; i--) {
            String predecessor = chain.get(i);
            String previousVisit = findVisit(db, client, predecessor, instant, i == 0 ? rootWire : wire);
            if (previousVisit != null) {
                removeVisit(db, client, predecessor, previousVisit);
                if (retainedVisit == null) {
                    retainedVisit = previousVisit;
                }
            }
            db.delete(SERVICE_TABLE, SERVICE_KEY, new String[]{client, predecessor});
        }
        if (retainedVisit != null && !retainedVisit.equals(projected)) {
            db.execSQL("UPDATE visits SET visit_id = ? WHERE visit_id = ? AND " + VISIT_KEY,
                    new Object[]{retainedVisit, projected, client, KVP_OTHER_SERVICE_VISIT, submission});
            db.execSQL("UPDATE visit_details SET visit_id = ? WHERE visit_id = ?", new Object[]{retainedVisit, projected});
        }
    }

    private static List<String> predecessors(Map<String, String> details, String submission) {
        List<String> chain = new ArrayList<>();
        String encoded = details == null ? null : details.get(PREDECESSORS);
        if (encoded == null) {
            return chain;
        }
        JsonElement parsed = JsonParser.parseString(encoded);
        if (!parsed.isJsonArray() || parsed.getAsJsonArray().size() == 0) {
            throw new IllegalArgumentException("Invalid Other Services correction lineage");
        }
        for (JsonElement predecessor : parsed.getAsJsonArray()) {
            if (!predecessor.isJsonPrimitive() || !predecessor.getAsJsonPrimitive().isString()) {
                throw new IllegalArgumentException("Invalid Other Services predecessor");
            }
            String id = predecessor.getAsString();
            if (StringUtils.isBlank(id) || id.equals(submission) || chain.contains(id)) {
                throw new IllegalArgumentException("Invalid Other Services predecessor identity");
            }
            chain.add(id);
        }
        return chain;
    }

    private static long parseWireInstant(JsonElement date) {
        return JsonFormUtils.gson.fromJson(date, DateTime.class).getMillis();
    }

    private static long detailInstant(Map<String, String> details, String key) {
        return Long.parseLong(details.get(key));
    }

    private static boolean sameSecond(long first, long second) {
        // Older Other Services event JSON may store its timestamp only to seconds.
        return Math.floorDiv(first, 1000) == Math.floorDiv(second, 1000);
    }

    private static void createRetirementTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + RETIRED
                + " (client_id TEXT NOT NULL, submission_id TEXT NOT NULL, successor_id TEXT NOT NULL,"
                + " service_instant INTEGER NOT NULL, wire_instant INTEGER NOT NULL,"
                + " PRIMARY KEY (client_id, submission_id))");
    }

    private static boolean hasRetirementTable(SQLiteDatabase db) {
        return exists(db, "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", RETIRED);
    }

    private static boolean isRetired(SQLiteDatabase db, String client, String submission) {
        return StringUtils.isNoneBlank(client, submission) && exists(db,
                "SELECT 1 FROM " + RETIRED + " WHERE client_id = ? AND submission_id = ?", client, submission);
    }

    private static boolean verifyRetired(SQLiteDatabase db, String client, String submission, long received) {
        try (Cursor cursor = db.rawQuery("SELECT service_instant, wire_instant FROM " + RETIRED
                + " WHERE client_id = ? AND submission_id = ?", new String[]{client, submission})) {
            if (!cursor.moveToFirst()) {
                return false;
            }
            if (!sameSecond(received, cursor.getLong(0)) && !sameSecond(received, cursor.getLong(1))) {
                throw new IllegalStateException("The retired Other Services payload has a different service instant");
            }
            return true;
        }
    }

    private static void recordPredecessors(SQLiteDatabase db, String client, String submission,
                                           List<String> chain, long instant, long rootWire, long wire) {
        for (int i = 0; i < chain.size(); i++) {
            String predecessor = chain.get(i);
            long expected = i == 0 ? rootWire : wire;
            try (Cursor cursor = db.rawQuery("SELECT successor_id, service_instant, wire_instant FROM " + RETIRED
                    + " WHERE client_id = ? AND submission_id = ?", new String[]{client, predecessor})) {
                if (cursor.moveToFirst()) {
                    String successor = cursor.getString(0);
                    if ((!submission.equals(successor) && !chain.subList(i + 1, chain.size()).contains(successor))
                            || cursor.getLong(1) != instant || cursor.getLong(2) != expected) {
                        throw new IllegalStateException("Conflicting Other Services corrections require reconciliation");
                    }
                }
            }
            db.execSQL("INSERT OR REPLACE INTO " + RETIRED + " VALUES (?, ?, ?, ?, ?)",
                    new Object[]{client, predecessor, submission, instant, expected});
        }
    }

    private static String findVisit(SQLiteDatabase db, String client, String submission, long instant, long wire) {
        try (Cursor cursor = db.rawQuery("SELECT visit_id, visit_date FROM visits WHERE " + VISIT_KEY,
                new String[]{client, KVP_OTHER_SERVICE_VISIT, submission})) {
            if (!cursor.moveToFirst()) {
                return null;
            }
            String id = cursor.getString(0);
            long stored = cursor.getLong(1);
            if (StringUtils.isBlank(id) || (!sameSecond(stored, instant) && !sameSecond(stored, wire))
                    || cursor.moveToNext()) {
                throw new IllegalStateException("The Other Services submission has an ambiguous visit identity");
            }
            return id;
        }
    }

    private static void removeVisit(SQLiteDatabase db, String client, String submission, String visitId) {
        if (db.delete("visits", "visit_id = ? AND " + VISIT_KEY
                        + " AND (SELECT count(*) FROM visits WHERE visit_id = ?) = 1",
                new String[]{visitId, client, KVP_OTHER_SERVICE_VISIT, submission, visitId}) != 1) {
            throw new IllegalStateException("The exact Other Services predecessor row could not be removed");
        }
        db.delete("visit_details", "visit_id = ?", new String[]{visitId});
    }

    private static boolean exists(SQLiteDatabase db, String sql, String... args) {
        try (Cursor cursor = db.rawQuery(sql, args)) {
            return cursor.moveToFirst();
        }
    }

    @FunctionalInterface
    public interface Classification {
        Boolean run() throws Exception;
    }
}
