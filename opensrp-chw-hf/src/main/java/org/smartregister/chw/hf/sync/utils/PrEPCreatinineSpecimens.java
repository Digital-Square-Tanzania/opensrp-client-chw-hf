package org.smartregister.chw.hf.sync.utils;

import static org.smartregister.chw.kvp.util.Constants.TABLES.PREP_HEPATITIS_AND_CRCL_TEST_RESULTS;

import android.content.ContentValues;
import android.database.Cursor;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.LocalDate;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult;
import org.smartregister.chw.hf.dao.PrepCreatinineResults;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitRepository;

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
            + " result_recorded_at, result_outcome, prior_revision, typed_result, collection_proof";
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

        Selection next(String operation) {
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
        final String previousRevision;
        final PrepCreatinineResults.CollectionProvenance collectionProof;

        private State(Selection selection, Status status, String collectionDay, String method, String clearance,
                      String replacesSpecimen, ResultSource resultSource, String previousRevision,
                      PrepCreatinineResults.CollectionProvenance collectionProof) {
            this.selection = selection;
            this.status = status;
            this.collectionDay = collectionDay;
            this.method = method;
            this.clearance = clearance;
            this.replacesSpecimen = replacesSpecimen;
            this.resultSource = resultSource;
            this.previousRevision = previousRevision;
            this.collectionProof = collectionProof;
        }
    }

    static final class ResultSource {
        final String visitId;
        final String submissionId;
        final long recordedAt;
        final String outcome;

        final PrepCreatinineResults.Result input;

        ResultSource(String visitId, String submissionId, long recordedAt, String outcome) {
            this(visitId, submissionId, recordedAt, outcome, null);
        }

        ResultSource(String visitId, String submissionId, long recordedAt, String outcome,
                     PrepCreatinineResults.Result input) {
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
            this.input = input;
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

    static State forProjection(SQLiteDatabase db, String clientId, String specimenId) {
        return hasTable(db) ? one(db, "client_id = ? AND specimen_id = ?", new String[]{clientId, specimenId}) : null;
    }

    static Selection original(String clientId, String visitId, String sourceSubmission, String specimenId) {
        return new Selection(clientId, visitId, sourceSubmission, specimenId, "registration").next("register");
    }

    public static List<State> pending(SQLiteDatabase db, String clientId) {
        return latest(db, clientId, Status.PENDING);
    }

    /** Legacy waits without a ledger revision still occupy the pending slot. */
    static boolean hasUntrackedPending(SQLiteDatabase db, String client, String exceptProjection) {
        try (Cursor table = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
                new String[]{PREP_HEPATITIS_AND_CRCL_TEST_RESULTS})) {
            if (!table.moveToFirst()) {
                return false;
            }
        }
        String withoutLedger = hasTable(db) ? " AND NOT EXISTS (SELECT 1 FROM " + TABLE
                + " r WHERE r.client_id = t.entity_id AND r.specimen_id = t.base_entity_id)" : "";
        try (Cursor row = db.rawQuery("SELECT 1 FROM " + PREP_HEPATITIS_AND_CRCL_TEST_RESULTS + " t"
                + " WHERE t.entity_id = ? AND t.test_type = 'crcl' AND COALESCE(t.is_closed, 0) = 0"
                + " AND COALESCE(TRIM(t.test_results), '') = ''"
                + (exceptProjection == null ? "" : " AND COALESCE(t.base_entity_id, '') != ?")
                + withoutLedger + " LIMIT 1",
                exceptProjection == null ? new String[]{client} : new String[]{client, exceptProjection})) {
            return row.moveToFirst();
        }
    }

    /** Require the original processed visit and its own open result, never a later or unrelated row. */
    static boolean hasEarlierProfileWait(SQLiteDatabase db, Visit selected) {
        String sql = "SELECT v.form_submission_id, t.form_submission_id FROM " + VisitRepository.VISIT_TABLE + " v"
                + " JOIN prep_visit_state s ON s.visit_id = v.visit_id AND s.submitted = 1"
                + " JOIN " + PREP_HEPATITIS_AND_CRCL_TEST_RESULTS + " t ON t.entity_id = v.base_entity_id"
                + " AND t.base_entity_id = v.visit_id || '-crcl' AND t.test_type = 'crcl'"
                + " AND COALESCE(t.is_closed, 0) = 0 AND COALESCE(TRIM(t.test_results), '') = ''"
                + " WHERE v.base_entity_id = ? AND v.visit_type = ? AND v.processed = 1 AND v.visit_id != ?"
                + " AND v.visit_date < ? AND v.form_submission_id IS NOT NULL";
        try (Cursor rows = db.rawQuery(sql, new String[]{selected.getBaseEntityId(), selected.getVisitType(),
                selected.getVisitId(), Long.toString(selected.getDate().getTime())})) {
            while (rows.moveToNext()) {
                if (PrEPCreatinineRegistration.derivedCompanion(rows.getString(0)).equals(rows.getString(1))) {
                    return true;
                }
            }
        }
        return false;
    }

    static void requireNoPending(SQLiteDatabase db, String client) {
        requireNoOtherPending(db, client, null, null);
    }

    private static void requireNoOtherPending(SQLiteDatabase db, String client, String exceptSpecimen,
                                              String exceptProjection) {
        if (pending(db, client).stream().anyMatch(state -> !state.selection.specimenId.equals(exceptSpecimen))
                || hasUntrackedPending(db, client, exceptProjection)) {
            throw new PrEPCreatinineCollectionDay(PrEPCreatinineCollectionDay.Reason.PENDING_EXISTS);
        }
    }

    static State requireSinglePending(SQLiteDatabase db, String client, String revision) {
        List<State> waiting = pending(db, client);
        if (waiting.size() != 1 || !waiting.get(0).selection.revision.equals(revision)
                || hasUntrackedPending(db, client, null)) {
            throw new IllegalStateException("Pending creatinine specimens changed while the form was open");
        }
        return waiting.get(0);
    }

    public static List<State> results(SQLiteDatabase db, String clientId) {
        return latest(db, clientId, Status.RESULT);
    }

    /** Each result belongs to the submission that recorded it, even after a later specimen revision. */
    static State recordedBy(SQLiteDatabase db, String clientId, String visitId, String submissionId) {
        if (!hasTable(db)) {
            return null;
        }
        try (Cursor rows = db.rawQuery("SELECT " + COLUMNS + " FROM " + TABLE
                + " WHERE client_id = ? AND result_visit = ? AND result_submission = ? AND status = ? LIMIT 2",
                new String[]{clientId, visitId, submissionId, Status.RESULT.name()})) {
            if (!rows.moveToFirst()) {
                return null;
            }
            State state = read(rows);
            return rows.moveToNext() ? null : state;
        }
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
        return register(db, clientId, visitId, sourceSubmission, specimenId, collectionDay, false);
    }

    static State register(SQLiteDatabase db, String clientId, String visitId, String sourceSubmission,
                          String specimenId, String collectionDay, boolean localCollection) {
        return transaction(db, () -> register(db, clientId, visitId, sourceSubmission, specimenId,
                day(collectionDay), null, localCollection, null, false));
    }

    /** Adopt a verified, already existing projection when replaying its original registration. */
    static State registerFromProjection(SQLiteDatabase db, Selection selection, String collectionDay,
                                        boolean resolvingInSameTransaction) {
        if (resolvingInSameTransaction && !db.inTransaction()) {
            throw new IllegalStateException("Reconciliation requires a write transaction");
        }
        return transaction(db, () -> {
            PrEPCreatinineMutation.requireProjection(db, selection);
            return register(db, selection.clientId, selection.sourceVisitId, selection.sourceSubmissionId,
                    selection.specimenId, day(collectionDay), null, false, selection.specimenId, resolvingInSameTransaction);
        });
    }

    private static State register(SQLiteDatabase db, String clientId, String visitId, String sourceSubmission,
                                  String specimenId, String collectionDay, String replaces, boolean localCollection,
                                  String existingProjection, boolean resolvingInSameTransaction) {
        Selection selected = original(clientId, visitId, sourceSubmission, specimenId);
        State state = new State(selected, Status.PENDING, collectionDay, null, null, replaces, null, null, collectionDay == null ? null
                        : PrepCreatinineResults.CollectionProvenance.EXPLICITLY_RECORDED);
        State existing = exactRevision(db, selected);
        if (existing != null) {
            return verifyReplay(existing, state);
        }
        if (one(db, "specimen_id = ?", new String[]{specimenId}) != null) {
            throw new IllegalStateException("The creatinine specimen ID already belongs to a registration");
        }
        if (localCollection) {
            requireFreeCollectionDay(db, clientId, collectionDay, null);
        }
        if (!resolvingInSameTransaction) {
            requireNoOtherPending(db, clientId, null, existingProjection);
        }
        insert(db, state, null);
        return state;
    }

    static void requireFreeCollectionDay(SQLiteDatabase db, String clientId, String collectionDay) {
        requireFreeCollectionDay(db, clientId, collectionDay, null);
    }

    private static void requireFreeCollectionDay(SQLiteDatabase db, String clientId, String collectionDay,
                                                 String originalSpecimen) {
        if (collectionDay == null || !hasTable(db)) {
            return;
        }
        // Documentary evidence survives result, loss and replacement. A first proof on an
        // existing specimen also occupies the day, without changing that historical collection.
        try (Cursor row = db.rawQuery("SELECT 1 FROM " + TABLE + " WHERE client_id = ? AND collection_day = ?"
                + " AND status IN ('PENDING', 'RESULT', 'LOST')"
                + " AND collection_proof IN ('PROVIDER_DOCUMENTED', 'EXPLICITLY_RECORDED')"
                + " AND specimen_id != ? LIMIT 1",
                new String[]{clientId, collectionDay, originalSpecimen == null ? "" : originalSpecimen})) {
            if (row.moveToFirst()) {
                throw new PrEPCreatinineCollectionDay(PrEPCreatinineCollectionDay.Reason.OCCUPIED);
            }
        }
    }

    static void validateLocalReplacement(SQLiteDatabase db, State source, String visit, String submission,
                                         String collectionDay, boolean sameDayAsOriginalAllowed) {
        String client = source.selection.clientId;
        State existing = visit == null ? null : exactRevision(db, original(client, visit, submission, visit + "-crcl"));
        if (existing != null) {
            if (!source.selection.specimenId.equals(existing.replacesSpecimen)
                    || !collectionDay.equals(existing.collectionDay)) {
                throw new IllegalStateException("A different creatinine operation already used this revision");
            }
            // The writer still verifies every component of exact replay, including the link and day.
            return;
        }
        if (source.collectionProof != null && source.collectionDay != null
                && LocalDate.parse(collectionDay).isBefore(LocalDate.parse(source.collectionDay))) {
            throw new PrEPCreatinineCollectionDay(PrEPCreatinineCollectionDay.Reason.REPLACEMENT_BEFORE_ORIGINAL);
        }
        requireFreeCollectionDay(db, client, collectionDay,
                sameDayAsOriginalAllowed ? source.selection.specimenId : null);
        requireNoOtherPending(db, client, source.selection.specimenId, null);
        if (one(db, "replaces_specimen = ?", new String[]{source.selection.specimenId}) != null) {
            throw new IllegalStateException("The original creatinine specimen already has a replacement");
        }
    }

    public static State recordResult(SQLiteDatabase db, Selection selected, String documentedCollectionDay,
                                     String method, String canonicalClearance) {
        return recordResult(db, selected, documentedCollectionDay, method, canonicalClearance, null, false, null);
    }

    static State recordProcessedResult(SQLiteDatabase db, Selection selected, String documentedCollectionDay,
                                       String method, String canonicalClearance, ResultSource source,
                                       boolean requiresSinglePending) {
        return recordResult(db, selected, documentedCollectionDay, method, canonicalClearance,
                Objects.requireNonNull(source), requiresSinglePending, null);
    }

    static State recordProfileResult(SQLiteDatabase db, Selection selected, String documentedCollectionDay,
                                     ResultSource source, PrepCreatinineResults.CollectionProvenance proof) {
        Objects.requireNonNull(source.input);
        return recordResult(db, selected, documentedCollectionDay, source.input.method, source.input.clearanceMlMin,
                source, false, Objects.requireNonNull(proof));
    }

    private static State recordResult(SQLiteDatabase db, Selection selected, String documentedCollectionDay,
                                      String method, String canonicalClearance, ResultSource resultSource,
                                      boolean requiresSinglePending, PrepCreatinineResults.CollectionProvenance suppliedProof) {
        if (!"lab".equals(method) && !PrEPScreeningCreatinineResult.isSerum(method)) {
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
            PrepCreatinineResults.CollectionProvenance proof = source.collectionProof;
            if (proof == null && collectionDay != null) {
                proof = suppliedProof != null ? suppliedProof : PrepCreatinineResults.CollectionProvenance.EXPLICITLY_RECORDED;
            }
            if (suppliedProof != null && (suppliedProof != proof || collectionDay == null)) {
                throw new IllegalArgumentException("Collection provenance does not match the selected specimen");
            }
            // An unchanged Save does not create a result revision.
            if (source.status == Status.RESULT && Objects.equals(source.collectionDay, collectionDay)
                    && method.equals(source.method) && numeric.equals(source.clearance)
                    && (resultSource == null || resultSource.input == null
                        || source.resultSource != null && Objects.equals(resultSource.input, source.resultSource.input))
                    && isCurrent(db, selected)) {
                return source;
            }
            State next = new State(selected.next("result"), Status.RESULT, collectionDay, method, numeric,
                    source.replacesSpecimen, resultSource, selected.revision, proof);
            if (requiresSinglePending && exactRevision(db, next.selection) == null) {
                requireSinglePending(db, selected.clientId, selected.revision);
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
                    null, null, source.replacesSpecimen, null, selected.revision, source.collectionProof));
        });
    }

    /** The caller supplies a distinct registration identity for the documented replacement collection. */
    static State collectReplacement(SQLiteDatabase db, Selection lost, String visitId, String sourceSubmission,
                                    String specimenId, String documentedCollectionDay, boolean sameDayAsOriginalAllowed) {
        String collectionDay = day(required(documentedCollectionDay));
        if (lost.specimenId.equals(specimenId) || lost.sourceVisitId.equals(visitId)) {
            throw new IllegalArgumentException("A replacement requires a distinct specimen and subsequent visit");
        }
        return transaction(db, () -> {
            State source = exactRevision(db, lost);
            if (source == null || source.status != Status.LOST || !isCurrent(db, lost)) {
                throw new IllegalStateException("The original lost creatinine specimen changed");
            }
            validateLocalReplacement(db, source, visitId, sourceSubmission, collectionDay, sameDayAsOriginalAllowed);
            return register(db, lost.clientId, visitId, sourceSubmission, specimenId, collectionDay,
                    lost.specimenId, false, null, false);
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
                || existing.collectionProof != next.collectionProof
                || !Objects.equals(existing.previousRevision, next.previousRevision)
                || !sameResultSource(existing.resultSource, next.resultSource)) {
            throw new IllegalStateException("A different creatinine operation already used this revision");
        }
        return existing;
    }

    private static boolean sameResultSource(ResultSource first, ResultSource second) {
        return first == second || first != null && second != null && first.visitId.equals(second.visitId)
                && first.submissionId.equals(second.submissionId) && first.recordedAt == second.recordedAt
                && first.outcome.equals(second.outcome) && Objects.equals(first.input, second.input);
    }

    static boolean isCurrent(SQLiteDatabase db, Selection selected) {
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
                : new ResultSource(row.getString(10), row.getString(11), row.getLong(12), row.getString(13),
                        PrEPCreatinineResultPayload.decode(row.getString(15)));
        return new State(selected, Status.valueOf(row.getString(5)), row.getString(6), row.getString(7),
                row.getString(8), row.getString(9), resultSource, row.getString(14),
                row.isNull(16) ? null : PrepCreatinineResults.CollectionProvenance.valueOf(row.getString(16)));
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
        if (state.collectionProof != null) {
            row.put("collection_proof", state.collectionProof.name());
        }
        if (state.resultSource != null) {
            row.put("result_visit", state.resultSource.visitId);
            row.put("result_submission", state.resultSource.submissionId);
            row.put("result_recorded_at", state.resultSource.recordedAt);
            row.put("result_outcome", state.resultSource.outcome);
            row.put("typed_result", PrEPCreatinineResultPayload.encode(state.resultSource.input));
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
                    + " result_visit TEXT, result_submission TEXT, result_recorded_at INTEGER, result_outcome TEXT,"
                    + " typed_result TEXT, collection_proof TEXT)");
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
