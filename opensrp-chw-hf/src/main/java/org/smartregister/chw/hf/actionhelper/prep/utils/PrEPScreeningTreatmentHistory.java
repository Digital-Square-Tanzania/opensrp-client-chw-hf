package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import android.database.Cursor;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.kvp.repository.PrEPSubmitProof;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import timber.log.Timber;

/** Read-only option selection for one condition in the PrEP Screening card. */
public final class PrEPScreeningTreatmentHistory {
    private static final String VISITS = VisitRepository.VISIT_TABLE;
    private static final String DETAILS = VisitDetailsRepository.VISIT_DETAILS_TABLE;
    private static final String STATE = "prep_visit_state";
    private static final String REPLACED_SUBMISSIONS = "kituoniPrepSupersededSubmissions";
    private static final List<Treatment> ALL = Collections.unmodifiableList(Arrays.asList(Treatment.values()));
    private static final List<Treatment> CAN_START = Collections.unmodifiableList(Arrays.asList(
            Treatment.STARTED, Treatment.REFERRED, Treatment.NOT_STARTED));
    private static final List<Treatment> ON_TREATMENT = Collections.unmodifiableList(Arrays.asList(
            Treatment.CONTINUING, Treatment.DISCONTINUED, Treatment.REFERRED));

    public enum Condition {
        DIABETES("diabetes", "not_diabetic"),
        HYPERTENSION("blood_pressure", "normal"),
        KIDNEY_DISEASE("kidney_disease", "no_disease");

        private final String legacyField;
        private final String legacyNegative;

        Condition(String legacyField, String legacyNegative) {
            this.legacyField = legacyField;
            this.legacyNegative = legacyNegative;
        }
    }

    public enum ConditionContext { DOES_NOT_APPLY, NEWLY_DETECTED, ALREADY_KNOWN }

    public enum Treatment { STARTED, CONTINUING, DISCONTINUED, REFERRED, NOT_STARTED }

    public enum EvidenceState {
        NOT_APPLICABLE, NO_EARLIER_ANSWER, VERIFIED_ANSWER, VERIFIED_LEGACY, LEGACY_KIDNEY_NEGATIVE_UNTIMED, UNVERIFIED
    }

    // Count a proven negative when deciding whether the exceptional legacy answer stands alone.
    private static final Result NEGATIVE = withoutChoices(EvidenceState.NO_EARLIER_ANSWER);

    /** Binds one condition to the consumer's dedicated coded observation and normalized detail key. */
    public static final class TreatmentField {
        private final Condition condition;
        private final String field;
        private final String concept;
        private final Map<String, Treatment> codes;

        public TreatmentField(Condition condition, String field, String concept, Map<String, Treatment> codes) {
            this.condition = Objects.requireNonNull(condition);
            this.field = field;
            this.concept = concept;
            this.codes = new HashMap<>(codes);
            for (Condition legacy : Condition.values()) {
                if (legacy.legacyField.equals(field) || legacy.legacyField.equals(concept)) {
                    throw new IllegalArgumentException("Treatment requires a dedicated field and concept");
                }
            }
            if (StringUtils.isAnyBlank(field, concept) || this.codes.size() != Treatment.values().length
                    || this.codes.containsKey("treated") || this.codes.containsKey("not_treated")
                    || this.codes.keySet().stream().anyMatch(StringUtils::isBlank) || this.codes.containsValue(null)
                    || !EnumSet.copyOf(this.codes.values()).equals(EnumSet.allOf(Treatment.class))) {
                throw new IllegalArgumentException("Treatment requires a distinct code for every answer");
            }
        }
    }

    public static final class Result {
        public final EvidenceState evidence;
        public final List<Treatment> choices;
        public final Treatment previousAnswer;
        public final String legacyCode;
        public final String sourceSubmissionId;

        private Result(EvidenceState evidence, List<Treatment> choices, Treatment previousAnswer,
                       String legacyCode, String sourceSubmissionId) {
            this.evidence = evidence;
            this.choices = choices;
            this.previousAnswer = previousAnswer;
            this.legacyCode = legacyCode;
            this.sourceSubmissionId = sourceSubmissionId;
        }
    }

    private PrEPScreeningTreatmentHistory() {
    }

    /**
     * Pass both current IDs from the exact selected row, or both null before a visit exists.
     * The selected row's original creation time is the exclusive cutoff on draft and submitted reopens.
     * Otherwise the supplied asOf instant (epoch milliseconds) is the exclusive cutoff.
     */
    public static Result select(VisitRepository repository, String client, String selectedVisit,
                                String selectedSubmission, long asOf, ConditionContext context,
                                TreatmentField treatmentField) {
        if (context == ConditionContext.DOES_NOT_APPLY) {
            return withoutChoices(EvidenceState.NOT_APPLICABLE);
        }
        if (context == null || treatmentField == null || StringUtils.isBlank(client) || asOf <= 0
                || (selectedVisit == null) != (selectedSubmission == null)
                || (selectedVisit != null && StringUtils.isAnyBlank(selectedVisit, selectedSubmission))) {
            return withoutChoices(EvidenceState.UNVERIFIED);
        }
        try {
            SQLiteDatabase db = repository.getReadableDatabase();
            boolean kidney = treatmentField.condition == Condition.KIDNEY_DISEASE;
            long schemaBefore = kidney ? schemaVersion(db) : 0;
            Result result = read(db, client, selectedVisit, selectedSubmission, asOf, context, treatmentField);
            // The first opted-in Submit may install the receipt schema between our read statements.
            return !kidney || schemaBefore >= 0 && schemaBefore == schemaVersion(db)
                    ? result : withoutChoices(EvidenceState.UNVERIFIED);
        } catch (JSONException | RuntimeException e) {
            Timber.d("PrEP Screening treatment history unavailable (%s)", e.getClass().getSimpleName());
            return withoutChoices(EvidenceState.UNVERIFIED);
        }
    }

    /** An unavailable reader cannot corroborate a historic hidden-treatment decision. */
    static boolean hasUnverifiedStoredHistory(VisitRepository repository, String client, String visit,
                                              String submission, long asOf, TreatmentField treatment) {
        try {
            return read(repository.getReadableDatabase(), client, visit, submission, asOf,
                    ConditionContext.NEWLY_DETECTED, treatment).evidence == EvidenceState.UNVERIFIED;
        } catch (JSONException | RuntimeException unavailable) {
            return false;
        }
    }

    private static Result read(SQLiteDatabase db, String client, String visit, String submission, long asOf,
                               ConditionContext context, TreatmentField field) throws JSONException {
        boolean hasState = hasTable(db, STATE);
        boolean kidney = field.condition == Condition.KIDNEY_DISEASE;
        boolean hasMarker = kidney && hasState && PrEPSubmitProof.hasStateMarker(db);
        boolean hasProof = kidney && hasTable(db, PrEPSubmitProof.TABLE);
        // Keep rows with missing state or malformed chronology visible so they cannot become false absence.
        String states = hasState ? STATE : "(SELECT NULL AS visit_id, NULL AS saved_at, NULL AS submitted WHERE 0)";
        String proof = (hasMarker ? "s." + PrEPSubmitProof.STATE_MARKER : "NULL") + " AS proof_marker, "
                + (hasProof ? "p.submission_id AS proof_submission, p.client_id AS proof_client, "
                        + "p.encounter AS proof_encounter, p.version AS proof_version, p.valid AS proof_valid, "
                        + "p.clinic_lock AS proof_lock, p.captured_at AS proof_at, p.event_sha AS proof_event, "
                        + "p.visit_created AS proof_created, p.visit_updated AS proof_updated, "
                        + "p.legacy_sha AS proof_legacy, p.treatment_sha AS proof_treatment, "
                        + "(SELECT COUNT(*) FROM " + PrEPSubmitProof.TABLE + " q WHERE q.visit_id = p.visit_id "
                        + "AND q.submission_id = p.submission_id) AS proof_count, " : "NULL AS proof_submission, ");
        String sql = "WITH input(client, encounter, selected_visit, selected_submission, as_of, treatment, legacy) AS "
                + "(VALUES (?, ?, ?, ?, CAST(? AS INTEGER), ?, ?)), "
                + "bounds AS (SELECT i.*, c.visit_json AS current_event, "
                + "CASE WHEN selected_visit = '' THEN as_of ELSE c.created_at END AS cutoff "
                + "FROM input i LEFT JOIN " + VISITS + " c ON c.base_entity_id = client AND c.visit_type = encounter "
                + "AND c.visit_id = selected_visit AND c.form_submission_id = selected_submission "
                + "AND typeof(c.created_at) = 'integer' AND typeof(c.updated_at) = 'integer' "
                + "AND c.created_at > 0 AND c.updated_at BETWEEN c.created_at AND as_of "
                + "AND " + uniqueIds("c") + ") "
                + "SELECT cutoff, current_event, v.rowid AS candidate, v.form_submission_id AS submission, "
                + "v.visit_id AS visit, v.visit_json AS event, v.pre_processed AS pending, v.processed, "
                + "v.created_at, v.updated_at, s.saved_at, s.submitted, " + uniqueIds("v") + " AS unique_ids, " + proof
                + "t.visit_key AS treatment_key, t.json_details AS treatment_json, t.details AS treatment_value, "
                + "t.created_at AS treatment_created, t.updated_at AS treatment_updated, "
                + "t.visit_details_id AS treatment_id, t.parent_code AS treatment_parent, "
                + "l.visit_key AS legacy_key, l.json_details AS legacy_json, l.details AS legacy_value, "
                + "l.created_at AS legacy_created, l.updated_at AS legacy_updated, "
                + "l.visit_details_id AS legacy_id, l.parent_code AS legacy_parent, "
                + "EXISTS (SELECT 1 FROM " + DETAILS + " d WHERE d.visit_id = v.visit_id "
                + "AND ((d.visit_key = treatment AND d.rowid <> t.rowid) OR (d.visit_key = legacy AND d.rowid <> l.rowid))) "
                + "AS duplicate_details, "
                + "EXISTS (SELECT 1 FROM " + DETAILS + " d WHERE d.visit_id = v.visit_id "
                + "AND d.visit_key IN (treatment, legacy) AND d.updated_at > s.saved_at) AS legacy_late_details "
                + "FROM bounds LEFT JOIN " + VISITS + " v ON v.base_entity_id = bounds.client AND v.visit_type = bounds.encounter "
                + "AND (selected_visit = '' OR (v.visit_id IS NOT selected_visit "
                + "AND v.form_submission_id IS NOT selected_submission)) "
                + "LEFT JOIN " + states + " s ON s.visit_id = v.visit_id "
                + "LEFT JOIN " + DETAILS + " t ON t.visit_id = v.visit_id AND t.visit_key = treatment "
                + "LEFT JOIN " + DETAILS + " l ON l.visit_id = v.visit_id AND l.visit_key = legacy"
                + (hasProof ? " LEFT JOIN " + PrEPSubmitProof.TABLE + " p ON p.visit_id = v.visit_id "
                        + "AND p.submission_id = v.form_submission_id" : "");
        String[] args = {client, PrEP_FOLLOWUP_VISIT, visit == null ? "" : visit, submission == null ? "" : submission,
                Long.toString(asOf), field.field, field.condition.legacyField};
        try (Cursor rows = db.rawQuery(sql, args)) {
            if (!rows.moveToFirst()) {
                return withoutChoices(EvidenceState.UNVERIFIED);
            }
            long cutoff = integer(rows, "cutoff");
            JSONObject selected = visit == null ? null : exactEvent(text(rows, "current_event"), client, submission);
            if (cutoff <= 0 || (visit != null && selected == null)) {
                return withoutChoices(EvidenceState.UNVERIFIED);
            }
            Result latest = new Result(EvidenceState.NO_EARLIER_ANSWER,
                    context == ConditionContext.NEWLY_DETECTED ? CAN_START : ALL, null, null, null);
            long latestSubmit = 0;
            boolean returningKidney = kidney && isOrdinaryReturning(selected);
            Result untimedNegative = null;
            boolean untimedWithoutOrder = false;
            int kidneyEvidenceRows = 0;
            do {
                if (rows.isNull(rows.getColumnIndexOrThrow("candidate"))) {
                    break;
                }
                boolean prospective = text(rows, "proof_marker") != null || text(rows, "proof_submission") != null;
                long submitted = integer(rows, "submitted");
                if (!prospective && submitted == 0 && integer(rows, "processed") == 0) {
                    continue; // An explicit ordinary draft has no submission to consider.
                }
                long created = integer(rows, "created_at");
                long saved = integer(rows, "saved_at");
                long updated = integer(rows, "updated_at");
                long submissionTime = saved;
                if (prospective) {
                    submissionTime = verifiedCapture(rows, client, created, saved, updated, submitted);
                    if (submissionTime <= 0) {
                        if (selected != null && isIndependentlyLater(rows, client, cutoff, asOf, created, saved,
                                updated, submitted)) {
                            continue;
                        }
                        return withoutChoices(EvidenceState.UNVERIFIED);
                    }
                }
                boolean ordered = prospective || created > 0 && created <= saved && saved <= updated;
                if (ordered && submissionTime >= cutoff) {
                    continue;
                }
                Result result = evidence(rows, client, field, ordered && updated < cutoff && submitted == 1,
                        submissionTime, prospective, returningKidney ? cutoff : 0);
                if (result == null) {
                    continue; // This event has no earlier answer for this condition.
                }
                kidneyEvidenceRows++;
                if (result == NEGATIVE) {
                    continue;
                }
                if (result.evidence == EvidenceState.LEGACY_KIDNEY_NEGATIVE_UNTIMED) {
                    untimedNegative = result;
                    if (!ordered) {
                        untimedWithoutOrder = true;
                        continue;
                    }
                    result = withoutChoices(EvidenceState.UNVERIFIED);
                }
                if (!ordered) {
                    return withoutChoices(EvidenceState.UNVERIFIED); // Cannot establish its place in history.
                }
                if (submissionTime == latestSubmit) {
                    latest = withoutChoices(EvidenceState.UNVERIFIED); // No proven order between tied rows.
                } else if (submissionTime > latestSubmit) {
                    latest = result;
                    latestSubmit = submissionTime;
                }
            } while (rows.moveToNext());
            if (untimedNegative != null && kidneyEvidenceRows == 1) {
                return untimedNegative;
            }
            return untimedWithoutOrder ? withoutChoices(EvidenceState.UNVERIFIED) : latest;
        }
    }

    private static boolean isOrdinaryReturning(JSONObject event) {
        try {
            return event != null && ordinarySnapshot(event) && "returning_client".equals(
                    answer(event, "visit_type", "visit_type"));
        } catch (JSONException e) {
            return false;
        }
    }

    private static boolean isIndependentlyLater(Cursor row, String client, long cutoff, long asOf,
                                                long created, long saved, long updated, long submitted)
            throws JSONException {
        String submission = text(row, "submission");
        if (created < cutoff || saved < cutoff || updated < Math.max(saved, created) || updated > asOf
                || submitted != 1 || StringUtils.isAnyBlank(text(row, "visit"), submission)
                || !submission.equals(text(row, "proof_marker"))
                || integer(row, "unique_ids") != 1 || integer(row, "duplicate_details") != 0) {
            return false;
        }
        // Both the persisted visit origin and its local clinic lock must clear the selected cutoff.
        // A surviving receipt must corroborate that origin, even when its contents have been retired.
        if (text(row, "proof_submission") != null && (integer(row, "proof_count") != 1
                || integer(row, "proof_version") != PrEPSubmitProof.VERSION
                || integer(row, "proof_created") != created || integer(row, "proof_lock") != saved
                || integer(row, "proof_at") < Math.max(created, saved)
                || !client.equals(text(row, "proof_client"))
                || !PrEP_FOLLOWUP_VISIT.equals(text(row, "proof_encounter")))) {
            return false;
        }
        JSONObject event = exactEvent(text(row, "event"), client, submission);
        return event != null && ordinarySnapshot(event);
    }

    private static long schemaVersion(SQLiteDatabase db) {
        try (Cursor schema = db.rawQuery("PRAGMA schema_version", null)) {
            return schema.moveToFirst() ? integer(schema, "schema_version") : -1;
        }
    }

    private static boolean hasTable(SQLiteDatabase db, String name) {
        try (Cursor table = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
                new String[]{name})) {
            return table.moveToFirst();
        }
    }

    private static long verifiedCapture(Cursor row, String client, long created, long saved, long updated,
                                        long submitted) {
        String submission = text(row, "submission");
        if (StringUtils.isBlank(submission) || !submission.equals(text(row, "proof_marker"))
                || !submission.equals(text(row, "proof_submission"))) {
            return -1;
        }
        long captured = integer(row, "proof_at");
        if (integer(row, "proof_count") != 1 || integer(row, "proof_version") != PrEPSubmitProof.VERSION
                || integer(row, "proof_valid") != 1
                || submitted != 1 || integer(row, "unique_ids") != 1 || integer(row, "duplicate_details") != 0
                || created <= 0 || updated < created || saved <= 0 || captured < Math.max(saved, updated)
                || integer(row, "proof_lock") != saved || integer(row, "proof_created") != created
                || integer(row, "proof_updated") != updated || !client.equals(text(row, "proof_client"))
                || !PrEP_FOLLOWUP_VISIT.equals(text(row, "proof_encounter"))
                || !PrEPSubmitProof.eventDigest(text(row, "event")).equals(text(row, "proof_event"))
                || !matchesProofDetail(row, "legacy", created, captured)
                || !matchesProofDetail(row, "treatment", created, captured)) {
            return -1;
        }
        String legacyId = text(row, "legacy_id");
        return legacyId != null && legacyId.equals(text(row, "treatment_id")) ? -1 : captured;
    }

    private static boolean matchesProofDetail(Cursor row, String column, long visitCreated, long captured) {
        String expected = text(row, "proof_" + column);
        String key = text(row, column + "_key");
        if (key == null) {
            return expected == null;
        }
        String id = text(row, column + "_id");
        long created = integer(row, column + "_created");
        long updated = integer(row, column + "_updated");
        return StringUtils.isNotBlank(id) && created >= visitCreated && updated >= created && updated <= captured
                && PrEPSubmitProof.detailDigest(id, key, text(row, column + "_parent"),
                        text(row, column + "_value"), text(row, column + "_json"), created, updated).equals(expected);
    }

    private static String uniqueIds(String row) {
        return "((SELECT COUNT(*) FROM " + VISITS + " d WHERE d.visit_id = " + row + ".visit_id) = 1 "
                + "AND (SELECT COUNT(*) FROM " + VISITS + " d WHERE d.form_submission_id = "
                + row + ".form_submission_id) = 1)";
    }

    private static Result evidence(Cursor row, String client, TreatmentField field, boolean submittedInTime,
                                   long detailCutoff, boolean prospective, long legacyCutoff) {
        String submission = text(row, "submission");
        String legacy = field.condition.legacyField;
        try {
            JSONObject event = exactEvent(text(row, "event"), client, submission);
            String answer = answer(event, field.field, field.concept);
            String oldAnswer = answer(event, legacy, legacy);
            String pending = text(row, "pending");
            long processed = integer(row, "processed");
            boolean ordinarySubmission = ordinarySnapshot(event);
            ConditionContext kidneyContext = field.condition == Condition.KIDNEY_DISEASE
                    ? PrEPScreeningKidneyTreatment.verifiedContext(event, oldAnswer, answer) : null;
            if (processed == 0) {
                JSONObject waiting = exactEvent(pending, client, submission);
                if (!Objects.equals(answer, answer(waiting, field.field, field.concept))
                        || !Objects.equals(oldAnswer, answer(waiting, legacy, legacy))
                        || field.condition == Condition.KIDNEY_DISEASE && kidneyContext
                                != PrEPScreeningKidneyTreatment.verifiedContext(waiting, oldAnswer, answer)) {
                    return withoutChoices(EvidenceState.UNVERIFIED);
                }
                ordinarySubmission &= ordinarySnapshot(waiting);
            } else if (processed != 1 || !"".equals(pending)) {
                return withoutChoices(EvidenceState.UNVERIFIED);
            }
            boolean hasTreatment = answer != null || text(row, "treatment_key") != null;
            boolean hasLegacy = oldAnswer != null || text(row, "legacy_key") != null;
            if (ordinarySubmission && !prospective && !hasTreatment && field.condition == Condition.KIDNEY_DISEASE
                    && field.condition.legacyNegative.equals(oldAnswer)
                    && isLegacyNegativeWithUntimedSubmit(row, legacy, oldAnswer, legacyCutoff)) {
                return new Result(EvidenceState.LEGACY_KIDNEY_NEGATIVE_UNTIMED, ALL, null, oldAnswer, submission);
            }
            if (!ordinarySubmission || integer(row, "duplicate_details") != 0
                    || !prospective && integer(row, "legacy_late_details") != 0) {
                // An edit can also remove the originally submitted observation.
                return withoutChoices(EvidenceState.UNVERIFIED);
            }
            if (!hasTreatment && !hasLegacy) {
                return null;
            }
            if (!submittedInTime || StringUtils.isBlank(text(row, "visit")) || integer(row, "unique_ids") != 1
                    || hasTreatment && hasLegacy && (kidneyContext == null
                            || !matchesDetail(row, "legacy", legacy, legacy, oldAnswer, detailCutoff))) {
                return withoutChoices(EvidenceState.UNVERIFIED);
            }
            if (hasTreatment && matchesDetail(row, "treatment", field.field, field.concept, answer, detailCutoff)) {
                Treatment previous = field.codes.get(answer);
                if (previous != null) {
                    List<Treatment> choices;
                    switch (previous) {
                        case STARTED:
                        case CONTINUING:
                            choices = ON_TREATMENT;
                            break;
                        case REFERRED:
                            choices = ALL;
                            break;
                        default: // DISCONTINUED or NOT_STARTED
                            choices = CAN_START;
                    }
                    return new Result(EvidenceState.VERIFIED_ANSWER, choices, previous, null, submission);
                }
            }
            if (hasLegacy && matchesDetail(row, "legacy", legacy, legacy, oldAnswer, detailCutoff)) {
                if ("treated".equals(oldAnswer) || "not_treated".equals(oldAnswer)) {
                    // The earlier code constrains available choices but is never today's selected answer.
                    List<Treatment> choices = "treated".equals(oldAnswer) ? ON_TREATMENT : ALL;
                    return new Result(EvidenceState.VERIFIED_LEGACY, choices, null, oldAnswer, submission);
                }
                if (field.condition.legacyNegative.equals(oldAnswer)) {
                    return NEGATIVE;
                }
            }
        } catch (JSONException e) {
            // A malformed authoritative snapshot cannot establish either an answer or absence.
        }
        return withoutChoices(EvidenceState.UNVERIFIED);
    }

    private static boolean isLegacyNegativeWithUntimedSubmit(Cursor row, String field, String answer, long cutoff)
            throws JSONException {
        long created = integer(row, "created_at");
        long updated = integer(row, "updated_at");
        long saved = integer(row, "saved_at");
        // Accept ambiguity about Submit timing only. The matching observation itself must predate this Screening.
        return created > 0 && updated >= created && updated < cutoff && saved > 0 && saved <= updated
                && (saved < created || integer(row, "legacy_updated") > saved)
                && integer(row, "submitted") == 1 && integer(row, "unique_ids") == 1
                && integer(row, "duplicate_details") == 0
                && StringUtils.isNoneBlank(text(row, "visit"), text(row, "legacy_id"))
                && matchesDetail(row, "legacy", field, field, answer, cutoff - 1);
    }

    private static boolean ordinarySnapshot(JSONObject event) {
        Object details = event.opt("details");
        return event.isNull("details") || (details instanceof JSONObject
                && !((JSONObject) details).has(REPLACED_SUBMISSIONS));
    }

    private static boolean matchesDetail(Cursor row, String column, String field, String concept, String answer,
                                         long cutoff) throws JSONException {
        long created = integer(row, column + "_created");
        long updated = integer(row, column + "_updated");
        String json = text(row, column + "_json");
        return answer != null && answer.equals(text(row, column + "_value"))
                && created >= integer(row, "created_at") && created <= updated && updated <= cutoff
                && StringUtils.isNotBlank(json) && answer.equals(codedValue(new JSONObject(json), field, concept));
    }

    private static JSONObject exactEvent(String json, String client, String submission) throws JSONException {
        if (StringUtils.isAnyBlank(json, submission)) {
            return null;
        }
        JSONObject event = new JSONObject(json);
        return client.equals(event.opt("baseEntityId")) && submission.equals(event.opt("formSubmissionId"))
                && PrEP_FOLLOWUP_VISIT.equals(event.opt("eventType")) ? event : null;
    }

    private static String answer(JSONObject event, String field, String concept) throws JSONException {
        if (event == null) {
            throw new JSONException("PrEP event identity mismatch");
        }
        JSONArray observations = event.getJSONArray("obs");
        String value = null;
        for (int i = 0; i < observations.length(); i++) {
            JSONObject item = observations.getJSONObject(i);
            if (field.equals(item.opt("formSubmissionField")) || concept.equals(item.opt("fieldCode"))) {
                if (value != null) {
                    throw new JSONException("Duplicate treatment observation");
                }
                value = codedValue(item, field, concept);
            }
        }
        return value;
    }

    private static String codedValue(JSONObject obs, String field, String concept) throws JSONException {
        JSONArray values = obs.optJSONArray("values");
        if (!field.equals(obs.opt("formSubmissionField")) || !concept.equals(obs.opt("fieldCode"))
                || !"concept".equals(obs.opt("fieldType")) || values == null || values.length() != 1
                || !(values.opt(0) instanceof String) || StringUtils.isBlank((String) values.opt(0))) {
            throw new JSONException("Invalid coded treatment observation");
        }
        return (String) values.opt(0);
    }

    private static String text(Cursor row, String column) {
        return row.getString(row.getColumnIndexOrThrow(column));
    }

    private static long integer(Cursor row, String column) {
        int index = row.getColumnIndexOrThrow(column);
        return row.getType(index) == Cursor.FIELD_TYPE_INTEGER ? row.getLong(index) : -1;
    }

    private static Result withoutChoices(EvidenceState evidence) {
        return new Result(evidence, Collections.emptyList(), null, null, null);
    }
}
