package org.smartregister.chw.hf.sync;

import android.content.ContentValues;
import android.database.Cursor;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.LocalDate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Exact PrEP specimen revisions. Legacy test-result projections are separate from this ledger. */
public final class PrEPCreatinineSpecimens {
    private static final String TABLE = "prep_creatinine_specimen_revision";
    private static final String COLUMNS = "client_id, source_visit, source_submission, specimen_id, revision,"
            + " status, collection_day, method, clearance, replaces_specimen, result_visit, result_submission,"
            + " result_recorded_at, result_outcome";
    private static final String SPECIMEN = "client_id = ? AND source_visit = ? AND source_submission = ?"
            + " AND specimen_id = ?";
    private static final String CREATININE_DECIMAL = "[0-9]+(?:\\.[0-9]+)?";

    private PrEPCreatinineSpecimens() {
    }

    public enum Status {
        PENDING, RESULT, LOST
    }

    public static final class Selection {
        public final String clientId;
        public final String sourceVisitId;
        public final String sourceSubmissionId;
        public final String specimenId;
        public final String revision;

        public Selection(String clientId, String sourceVisitId, String sourceSubmissionId,
                         String specimenId, String revision) {
            this.clientId = required(clientId);
            this.sourceVisitId = required(sourceVisitId);
            this.sourceSubmissionId = required(sourceSubmissionId);
            this.specimenId = required(specimenId);
            this.revision = required(revision);
        }

        private String[] keys() {
            return new String[]{clientId, sourceVisitId, sourceSubmissionId, specimenId};
        }

        private Selection next(String operation) {
            return new Selection(clientId, sourceVisitId, sourceSubmissionId, specimenId, revisionId(operation, this));
        }
    }

    public static final class State {
        public final Selection selection;
        public final Status status;
        public final String collectionDay;
        public final String method;
        public final String clearance;
        public final String replacesSpecimen;
        final ResultSource resultSource;

        private State(Selection selection, Status status, String collectionDay, String method, String clearance,
                      String replacesSpecimen, ResultSource resultSource) {
            this.selection = selection;
            this.status = status;
            this.collectionDay = collectionDay;
            this.method = method;
            this.clearance = clearance;
            this.replacesSpecimen = replacesSpecimen;
            this.resultSource = resultSource;
        }
    }

    static final class ResultSource {
        final String visitId;
        final String submissionId;
        final long recordedAt;
        final String outcome;

        ResultSource(String visitId, String submissionId, long recordedAt, String outcome) {
            this.visitId = required(visitId);
            this.submissionId = required(submissionId);
            if (recordedAt <= 0) {
                throw new IllegalArgumentException("Missing creatinine result recording instant");
            }
            this.recordedAt = recordedAt;
            if (!"at_least_60".equals(outcome) && !"below_60".equals(outcome)) {
                throw new IllegalArgumentException("Missing or invalid exact creatinine outcome");
            }
            this.outcome = outcome;
        }
    }

    public static State find(SQLiteDatabase db, String clientId, String sourceVisitId, String sourceSubmissionId,
                             String specimenId) {
        if (!hasTable(db)) {
            return null;
        }
        return one(db, SPECIMEN, new String[]{clientId, sourceVisitId, sourceSubmissionId, specimenId});
    }

    public static State revision(SQLiteDatabase db, Selection selection) {
        return hasTable(db) ? exactRevision(db, selection) : null;
    }

    static State revision(SQLiteDatabase db, String clientId, String opaqueRevision) {
        return hasTable(db) ? one(db, "client_id = ? AND revision = ?", new String[]{clientId, opaqueRevision}) : null;
    }

    public static List<State> pending(SQLiteDatabase db, String clientId) {
        return latest(db, clientId, Status.PENDING);
    }

    public static List<State> results(SQLiteDatabase db, String clientId) {
        return latest(db, clientId, Status.RESULT);
    }

    private static List<State> latest(SQLiteDatabase db, String clientId, Status status) {
        List<State> states = new ArrayList<>();
        if (hasTable(db)) {
            try (Cursor rows = db.rawQuery("SELECT " + COLUMNS + " FROM " + TABLE
                    + " r WHERE client_id = ? AND status = ? AND NOT EXISTS (SELECT 1 FROM "
                    + TABLE + " newer WHERE newer.specimen_id = r.specimen_id AND newer.rowid > r.rowid)"
                    + " ORDER BY rowid", new String[]{required(clientId), status.name()})) {
                while (rows.moveToNext()) {
                    states.add(read(rows));
                }
            }
        }
        return states;
    }

    /**
     * Only call with a verified original registration event and source submission. A retry never
     * reopens a specimen whose state has since changed.
     */
    static State register(SQLiteDatabase db, String clientId, String visitId, String sourceSubmission,
                          String specimenId, String collectionDay) {
        return transaction(db, () -> register(db, clientId, visitId, sourceSubmission, specimenId,
                day(collectionDay), null));
    }

    private static State register(SQLiteDatabase db, String clientId, String visitId, String sourceSubmission,
                                  String specimenId, String collectionDay, String replaces) {
        Selection origin = new Selection(clientId, visitId, sourceSubmission, specimenId, "registration");
        Selection selected = origin.next("register");
        State state = new State(selected, Status.PENDING, collectionDay, null, null, replaces, null);
        State existing = exactRevision(db, selected);
        if (existing != null) {
            return verifyReplay(existing, state);
        }
        if (one(db, "specimen_id = ?", new String[]{specimenId}) != null) {
            throw new IllegalStateException("The creatinine specimen ID already belongs to a registration");
        }
        insert(db, state, null);
        return state;
    }

    public static State recordResult(SQLiteDatabase db, Selection selected, String documentedCollectionDay,
                                     String method, String canonicalClearance) {
        return recordResult(db, selected, documentedCollectionDay, method, canonicalClearance, null, false);
    }

    static State recordProcessedResult(SQLiteDatabase db, Selection selected, String documentedCollectionDay,
                                       String method, String canonicalClearance, ResultSource source,
                                       boolean requiresSinglePending) {
        return recordResult(db, selected, documentedCollectionDay, method, canonicalClearance,
                Objects.requireNonNull(source), requiresSinglePending);
    }

    private static State recordResult(SQLiteDatabase db, Selection selected, String documentedCollectionDay,
                                      String method, String canonicalClearance, ResultSource resultSource,
                                      boolean requiresSinglePending) {
        if (!"lab".equals(method) && !"serum".equals(method)) {
            throw new IllegalArgumentException("Missing creatinine result method");
        }
        String numeric = numeric(canonicalClearance);
        String suppliedDay = day(documentedCollectionDay);
        return transaction(db, () -> {
            State source = exactRevision(db, selected);
            if (source == null || source.status == Status.LOST) {
                throw new IllegalStateException("The selected creatinine specimen cannot accept a result");
            }
            String collectionDay = source.collectionDay;
            if (suppliedDay != null) {
                if (collectionDay != null && !collectionDay.equals(suppliedDay)) {
                    throw new IllegalArgumentException("The documented collection day conflicts with the exact specimen");
                }
                collectionDay = suppliedDay;
            }
            // An unchanged Save does not create a result revision.
            if (source.status == Status.RESULT && Objects.equals(source.collectionDay, collectionDay)
                    && method.equals(source.method) && numeric.equals(source.clearance)
                    && isCurrent(db, selected)) {
                return source;
            }
            State next = new State(selected.next("result"), Status.RESULT, collectionDay, method, numeric,
                    source.replacesSpecimen, resultSource);
            if (requiresSinglePending && exactRevision(db, next.selection) == null) {
                List<State> pending = pending(db, selected.clientId);
                if (pending.size() != 1 || !pending.get(0).selection.revision.equals(selected.revision)) {
                    throw new IllegalStateException("Pending creatinine specimens changed before result processing");
                }
            }
            return advance(db, selected, next);
        });
    }

    /** The caller must verify explicit laboratory confirmation on an ordinary subsequent visit. */
    static State markLost(SQLiteDatabase db, Selection selected) {
        return transaction(db, () -> {
            State source = exactRevision(db, selected);
            if (source == null || source.status != Status.PENDING) {
                throw new IllegalStateException("The selected creatinine specimen is not pending");
            }
            return advance(db, selected, new State(selected.next("loss"), Status.LOST, source.collectionDay,
                    null, null, source.replacesSpecimen, null));
        });
    }

    /** The caller supplies a distinct registration identity for the documented replacement collection. */
    static State collectReplacement(SQLiteDatabase db, Selection lost, String visitId, String sourceSubmission,
                                    String specimenId, String documentedCollectionDay) {
        String collectionDay = day(required(documentedCollectionDay));
        if (lost.specimenId.equals(specimenId) || lost.sourceVisitId.equals(visitId)) {
            throw new IllegalArgumentException("A replacement requires a distinct specimen and subsequent visit");
        }
        return transaction(db, () -> {
            State source = exactRevision(db, lost);
            if (source == null || source.status != Status.LOST || !isCurrent(db, lost)) {
                throw new IllegalStateException("The original lost creatinine specimen changed");
            }
            return register(db, lost.clientId, visitId, sourceSubmission, specimenId, collectionDay, lost.specimenId);
        });
    }

    private static State advance(SQLiteDatabase db, Selection selected, State next) {
        State existing = exactRevision(db, next.selection);
        if (existing != null) {
            return verifyReplay(existing, next);
        }
        if (!isCurrent(db, selected)) {
            throw new IllegalStateException("The selected creatinine specimen revision changed");
        }
        insert(db, next, selected.revision);
        return next;
    }

    private static State verifyReplay(State existing, State next) {
        if (existing.status != next.status || !Objects.equals(existing.collectionDay, next.collectionDay)
                || !Objects.equals(existing.method, next.method) || !Objects.equals(existing.clearance, next.clearance)
                || !Objects.equals(existing.replacesSpecimen, next.replacesSpecimen)
                || !sameResultSource(existing.resultSource, next.resultSource)) {
            throw new IllegalStateException("A different creatinine operation already used this revision");
        }
        return existing;
    }

    private static boolean sameResultSource(ResultSource first, ResultSource second) {
        return first == second || first != null && second != null && first.visitId.equals(second.visitId)
                && first.submissionId.equals(second.submissionId) && first.recordedAt == second.recordedAt
                && first.outcome.equals(second.outcome);
    }

    private static boolean isCurrent(SQLiteDatabase db, Selection selected) {
        State current = one(db, SPECIMEN, selected.keys());
        return current != null && current.selection.revision.equals(selected.revision);
    }

    private static State exactRevision(SQLiteDatabase db, Selection selected) {
        return one(db, SPECIMEN + " AND revision = ?", new String[]{selected.clientId, selected.sourceVisitId,
                selected.sourceSubmissionId, selected.specimenId, selected.revision});
    }

    private static State one(SQLiteDatabase db, String condition, String[] args) {
        try (Cursor row = db.rawQuery("SELECT " + COLUMNS + " FROM " + TABLE + " WHERE "
                + condition + " ORDER BY rowid DESC LIMIT 1", args)) {
            return row.moveToFirst() ? read(row) : null;
        }
    }

    private static State read(Cursor row) {
        Selection selected = new Selection(row.getString(0), row.getString(1), row.getString(2),
                row.getString(3), row.getString(4));
        ResultSource resultSource = row.isNull(10) ? null
                : new ResultSource(row.getString(10), row.getString(11), row.getLong(12), row.getString(13));
        return new State(selected, Status.valueOf(row.getString(5)), row.getString(6), row.getString(7),
                row.getString(8), row.getString(9), resultSource);
    }

    private static void insert(SQLiteDatabase db, State state, String previousRevision) {
        Selection selected = state.selection;
        ContentValues row = new ContentValues();
        row.put("client_id", selected.clientId);
        row.put("source_visit", selected.sourceVisitId);
        row.put("source_submission", selected.sourceSubmissionId);
        row.put("specimen_id", selected.specimenId);
        row.put("revision", selected.revision);
        row.put("prior_revision", previousRevision);
        row.put("status", state.status.name());
        row.put("collection_day", state.collectionDay);
        row.put("method", state.method);
        row.put("clearance", state.clearance);
        row.put("replaces_specimen", state.replacesSpecimen);
        if (state.resultSource != null) {
            row.put("result_visit", state.resultSource.visitId);
            row.put("result_submission", state.resultSource.submissionId);
            row.put("result_recorded_at", state.resultSource.recordedAt);
            row.put("result_outcome", state.resultSource.outcome);
        }
        db.insertOrThrow(TABLE, null, row);
    }

    private static State transaction(SQLiteDatabase db, Write write) {
        db.beginTransactionNonExclusive();
        try {
            db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE + " (revision TEXT PRIMARY KEY NOT NULL,"
                    + " client_id TEXT NOT NULL, source_visit TEXT NOT NULL, source_submission TEXT NOT NULL,"
                    + " specimen_id TEXT NOT NULL, prior_revision TEXT UNIQUE, status TEXT NOT NULL,"
                    + " collection_day TEXT, method TEXT, clearance TEXT, replaces_specimen TEXT,"
                    + " result_visit TEXT, result_submission TEXT, result_recorded_at INTEGER, result_outcome TEXT)");
            db.execSQL("CREATE INDEX IF NOT EXISTS prep_creatinine_specimen_identity ON " + TABLE
                    + " (specimen_id, client_id, source_visit, source_submission)");
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS prep_creatinine_single_replacement ON " + TABLE
                    + " (replaces_specimen) WHERE prior_revision IS NULL AND replaces_specimen IS NOT NULL");
            State state = write.execute();
            db.setTransactionSuccessful();
            return state;
        } finally {
            db.endTransaction();
        }
    }

    private static boolean hasTable(SQLiteDatabase db) {
        try (Cursor row = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
                new String[]{TABLE})) {
            return row.moveToFirst();
        }
    }

    private static String revisionId(String operation, Selection selected) {
        StringBuilder scope = new StringBuilder("prep-creatinine:").append(operation);
        for (String part : new String[]{selected.clientId, selected.sourceVisitId, selected.sourceSubmissionId,
                selected.specimenId, selected.revision}) {
            scope.append(':').append(part.length()).append(':').append(part);
        }
        return UUID.nameUUIDFromBytes(scope.toString().getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static String required(String value) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing creatinine specimen identity or evidence");
        }
        return value;
    }

    private static String day(String value) {
        if (value != null && (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")
                || !LocalDate.parse(value).toString().equals(value))) {
            throw new IllegalArgumentException("Invalid documented specimen collection day");
        }
        return value;
    }

    private static String numeric(String value) {
        if (value == null || !value.matches(CREATININE_DECIMAL)) {
            throw new IllegalArgumentException("Invalid canonical creatinine clearance");
        }
        BigDecimal decimal = new BigDecimal(value);
        if (decimal.signum() <= 0) {
            throw new IllegalArgumentException("Creatinine clearance must be positive");
        }
        return decimal.stripTrailingZeros().toPlainString();
    }

    @FunctionalInterface
    private interface Write {
        State execute();
    }
}
