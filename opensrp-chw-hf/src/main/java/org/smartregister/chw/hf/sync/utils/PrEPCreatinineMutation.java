package org.smartregister.chw.hf.sync.utils;

import android.content.ContentValues;
import android.database.Cursor;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.domain.Event;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import timber.log.Timber;

import static org.smartregister.chw.kvp.util.Constants.TABLES.PREP_HEPATITIS_AND_CRCL_TEST_RESULTS;
import static org.smartregister.chw.kvp.util.PrEPVisitsUtil.TEST_RESULTS_EVENT;

/** Mutations use a distinct encounter so legacy generic classification cannot project them. */
public final class PrEPCreatinineMutation {
    public static final String EVENT_TYPE = "PrEP Creatinine Specimen Mutation v1";
    public static final String TARGET = "prep_crcl_original_specimen_v1";
    private static final String APPLIED = "prep_creatinine_mutation_applied";

    private PrEPCreatinineMutation() {
    }

    public static String detail(Event event, String name) {
        Map<String, String> details = event.getDetails();
        return details == null ? null : details.get(name);
    }

    static JSONObject identity(PrEPCreatinineSpecimens.Selection selected, String committed) throws JSONException {
        return new JSONObject().put("client", selected.clientId)
                .put("visit", selected.sourceVisitId).put("source", selected.sourceSubmissionId)
                .put("row", selected.specimenId).put("expected", selected.revision).put("committed", committed)
                .put("projection", PrEPCreatinineRegistration.derivedCompanion(selected.sourceSubmissionId));
    }

    static void requireTarget(Event event, JSONObject expected) throws JSONException {
        JSONObject actual = new JSONObject(detail(event, TARGET));
        for (java.util.Iterator<String> keys = expected.keys(); keys.hasNext();) {
            String key = keys.next();
            if (!actual.has(key) || !Objects.equals(actual.opt(key), expected.get(key))) {
                throw new IllegalStateException("The mutation target differs from the exact saved specimen");
            }
        }
        if (actual.length() != expected.length()) {
            throw new IllegalStateException("Unexpected additional creatinine mutation evidence");
        }
    }

    static void requireProjection(SQLiteDatabase db, PrEPCreatinineSpecimens.Selection selected) {
        PrepTestResults.Row row = PrepTestResults.find(db, selected.clientId, selected.specimenId, PrepTestResults.CRCL);
        if (row == null || !PrEPCreatinineRegistration.derivedCompanion(selected.sourceSubmissionId).equals(row.submissionId)) {
            throw new IllegalStateException("The original creatinine projection does not match the selected specimen");
        }
    }

    static void recoverLinkedRegistration(SQLiteDatabase db, String client, String originalSource, Decoder decode)
            throws JSONException {
        recoverLinkedRegistration(db, client, originalSource, decode, false);
    }

    static void recoverLinkedRegistration(SQLiteDatabase db, String client, String originalSource, Decoder decode,
                                          boolean resolvingInSameTransaction) throws JSONException {
        String projection = PrEPCreatinineRegistration.derivedCompanion(originalSource);
        JSONObject event = PrEPCreatinineRegistration.storedEvent(db, projection, client, TEST_RESULTS_EVENT);
        Event registration = decode.read(event);
        if (registration == null || !PrEPCreatinineRegistration.isLinked(registration)
                || PrEPCreatinineRegistration.applyDownloaded(db, registration, null, resolvingInSameTransaction)) {
            throw new IllegalStateException("The retained creatinine registration could not be verified");
        }
    }

    public static void process(SQLiteDatabase db, Event event, Decoder decode, Runnable acknowledge) throws Exception {
        if (!EVENT_TYPE.equals(event.getEventType()) || !PREP_HEPATITIS_AND_CRCL_TEST_RESULTS.equals(event.getEntityType())
                || event.getFormSubmissionId() == null || event.getFormSubmissionId().trim().isEmpty()) {
            throw new IllegalStateException("Invalid creatinine mutation route");
        }
        if (PrEPProcessingReceipt.process(db, event, () -> {
            if (PrEPCreatinineProfileStore.marked(event) || !PrEPCreatinineRegistration.apply(db, event)) {
                throw new IllegalStateException("The creatinine mutation does not match its processing receipt");
            }
            recordApplied(db, event);
            acknowledge.run();
        }, acknowledge)) {
            return;
        }
        db.beginTransactionNonExclusive();
        try {
            if (PrEPCreatinineProfileStore.marked(event)) {
                if (PrEPCreatinineRegistration.isLinked(event) || detail(event, TARGET) != null
                        || PrEPCreatinineRegistration.targetsPending(event)
                        || detail(event, PrEPCreatinineLoss.ROUTE) != null) {
                    throw new IllegalStateException("Ambiguous creatinine mutation route");
                }
                PrEPCreatinineProfileStore.replay(db, event, decode);
            } else if (!PrEPCreatinineRegistration.applyDownloaded(db, event, decode)) {
                throw new IllegalStateException("A typed mutation cannot use the registration projector");
            }
            recordApplied(db, event);
            acknowledge.run();
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** Older clients can mark an unclassified event synced. Recover from retained rows, regardless of sync status. */
    public static void recoverRetained(SQLiteDatabase db, Decoder decode, java.util.function.Consumer<Event> acknowledge) {
        ensureAppliedTable(db);
        List<Retained> waiting = new ArrayList<>();
        try (Cursor rows = db.rawQuery("SELECT e.formSubmissionId, e.baseEntityId FROM event e WHERE e.eventType = ?"
                + " AND NOT EXISTS (SELECT 1 FROM " + APPLIED + " a WHERE a.item_id = e.formSubmissionId"
                + " AND a.client_id = e.baseEntityId) ORDER BY e.rowid", new String[]{EVENT_TYPE})) {
            while (rows.moveToNext()) {
                waiting.add(new Retained(rows.getString(0), rows.getString(1)));
            }
        }
        // A later revision can have been retained before its predecessor. Stop once none can advance.
        boolean progressed;
        do {
            progressed = false;
            for (java.util.Iterator<Retained> it = waiting.iterator(); it.hasNext();) {
                Retained item = it.next();
                try {
                    Event event = decode.read(PrEPCreatinineRegistration.storedEvent(db, item.id, item.client, EVENT_TYPE));
                    process(db, event, decode, () -> acknowledge.accept(event));
                    if (isApplied(db, event)) {
                        it.remove();
                        progressed = true;
                    }
                } catch (Exception unavailable) {
                    Timber.d("Retained creatinine mutation deferred (%s)", unavailable.getClass().getSimpleName());
                }
            }
        } while (progressed && !waiting.isEmpty());
    }

    private static void ensureAppliedTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + APPLIED + " (item_id TEXT NOT NULL,"
                + " client_id TEXT NOT NULL, PRIMARY KEY (item_id, client_id))");
    }

    private static boolean isApplied(SQLiteDatabase db, Event e) {
        try (Cursor rows = db.rawQuery("SELECT 1 FROM " + APPLIED + " WHERE item_id = ? AND client_id = ?",
                new String[]{e.getFormSubmissionId(), e.getBaseEntityId()})) {
            return rows.moveToFirst();
        }
    }

    private static void recordApplied(SQLiteDatabase db, Event e) {
        ensureAppliedTable(db);
        if (!isApplied(db, e)) {
            ContentValues values = new ContentValues();
            values.put("item_id", e.getFormSubmissionId());
            values.put("client_id", e.getBaseEntityId());
            db.insertOrThrow(APPLIED, null, values);
        }
    }

    public interface Decoder {
        Event read(JSONObject json) throws JSONException;
    }

    private static final class Retained {
        final String id;
        final String client;

        Retained(String id, String client) {
            this.id = id;
            this.client = client;
        }
    }
}
