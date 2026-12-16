package org.smartregister.chw.hf.dao;

import android.content.Context;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult;

import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** Exact profile selection and the boundary to the shared creatinine writer. */
public final class PrepCreatinineResults {
    private static final String PREFIX = "prep_crcl_";
    private static final String DATE = PREFIX + "collection_day";
    private static final String DOCUMENTED = PREFIX + "collection_documented";
    private static final String SPECIMEN = PREFIX + "specimen";
    private static final String METHOD = PREFIX + "method";
    private static final String UNIT = PREFIX + "serum_unit";
    private static final String LAB = PREFIX + "lab_ml_min";
    private static final String UMOL = PREFIX + "serum_umol_l";
    private static final String MG = PREFIX + "serum_mg_dl";
    private static final String WEIGHT = PREFIX + "weight_kg";
    private static final DateTimeFormatter FORM_DATE = DateTimeFormat.forPattern("dd-MM-yyyy");

    private PrepCreatinineResults() {
    }

    /** Lane 1 provides the one transactional writer and committed reader at application startup. */
    public interface StoreProvider {
        Store creatinineResults();
    }

    public interface Store {
        /** Return verified state for this exact projection, or null if no canonical state exists. */
        Selection read(PrepTestResults.Row row);

        /** Apply the conditional operation atomically. Return its committed revision, or null on refusal. */
        String complete(Submission submission);
    }

    public enum CollectionProvenance {
        PROVIDER_DOCUMENTED, EXPLICITLY_RECORDED
    }

    public enum SpecimenStatus {
        PENDING, COMPLETED, LOST
    }

    public static final class WriterUnavailable extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        private WriterUnavailable() {
            super("The shared creatinine writer is unavailable");
        }
    }

    @FunctionalInterface
    public interface Rows {
        PrepTestResults.Row find(String client, String row);
    }

    public static Store store(Context context) {
        Context application = context.getApplicationContext();
        return application instanceof StoreProvider ? ((StoreProvider) application).creatinineResults() : null;
    }

    public static Selection canonical(Store store, PrepTestResults.Row row) {
        if (store == null || row == null || !row.isCreatinine() || row.marpLink != null) {
            return null;
        }
        Selection state = store.read(row);
        if (state != null && !state.matches(row)) {
            throw new IllegalStateException("Creatinine readback does not match the selected row");
        }
        return state;
    }

    public static Selection readSelected(Store store, PrepTestResults.Row row) {
        Selection state = canonical(store, row);
        if (state != null) {
            return state;
        }
        if (row == null || !row.isCreatinine() || StringUtils.isNotBlank(row.result)) {
            return null;
        }
        PrepPendingCreatinine.RecordedWait wait = PrepTestResults.readRecordedCreatinineWait(row);
        return wait == null ? null : new Selection(wait.specimen, wait.sourceVisitId, wait.sourceSubmissionId,
                null, null, null, SpecimenStatus.PENDING, null, null, false);
    }

    public static Selection save(Store store, Rows rows, Selection launched, JSONObject form,
                                 LocalDate today) throws JSONException {
        if (store == null) {
            throw new WriterUnavailable();
        }
        Submission submission = parse(launched, form, today);
        Selection current = readSelected(store, rows.find(launched.client, launched.row));
        if (current != null && current.isCompletionOf(submission)) {
            return current; // The caller retried a completion that already committed.
        }
        if (current == null || !current.canEdit() || !current.matchesRenderedSelection(launched)) {
            throw new IllegalStateException("The selected creatinine specimen changed");
        }
        if (current.matchesResult(submission)) {
            return current; // An unchanged revision is a no-op.
        }
        String revision = store.complete(submission);
        if (StringUtils.isNotBlank(revision) && !revision.equals(launched.revision)) {
            Selection saved = canonical(store, rows.find(launched.client, launched.row));
            if (saved != null && revision.equals(saved.revision) && saved.isCompletionOf(submission)) {
                return saved;
            }
        }
        throw new IllegalStateException("Could not verify the persisted creatinine result");
    }

    public static void prepareForm(JSONObject form, Selection selection, LocalDate today) throws JSONException {
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        Result previous = selection == null ? null : selection.result;
        boolean serum = previous != null && PrEPScreeningCreatinineResult.isSerum(previous.method);
        for (int index = fields.length() - 1; index >= 0; index--) {
            JSONObject field = fields.getJSONObject(index);
            String key = field.getString("key");
            if (selection == null ? key.startsWith(PREFIX)
                    : !key.startsWith(PREFIX) || METHOD.equals(key)
                        || serum && LAB.equals(key)
                        || !serum && (WEIGHT.equals(key) || key.startsWith(PREFIX + "serum_"))) {
                fields.remove(index);
            }
        }
        if (selection == null) {
            return;
        }
        form.getJSONObject("step1").put("title", "{{prep_crcl_profile_title}}");
        JSONObject specimen = field(fields, SPECIMEN);
        specimen.put("text", specimen.getString("text") + " · "
                + selection.identifierLabel("{{prep_crcl_identifier_unavailable}}"));
        JSONObject date = field(fields, DATE);
        if (selection.collectionDay == null) {
            date.put("max_date", FORM_DATE.print(today));
        } else {
            date.put("type", "toaster_notes").put("toaster_type", "info")
                    .put("text", date.getString("hint") + " · " + FORM_DATE.print(selection.collectionDay));
            date.remove("hint");
            date.remove("v_required");
            date.remove("max_date");
            for (int index = 0; index < fields.length(); index++) {
                if (DOCUMENTED.equals(fields.getJSONObject(index).getString("key"))) {
                    fields.remove(index);
                    break;
                }
            }
        }
        if (previous != null) {
            if ("lab".equals(previous.method)) {
                field(fields, LAB).put("value", previous.raw);
            } else {
                field(fields, UNIT).put("value", previous.unit);
                field(fields, WEIGHT).put("value", previous.weightKg);
                field(fields, "umol_l".equals(previous.unit) ? UMOL : MG).put("value", previous.raw);
            }
        } else {
            field(fields, LAB).remove("value");
        }
    }

    static Submission parse(Selection selection, JSONObject form, LocalDate today)
            throws JSONException {
        if (!PrepTestResults.EVENT_TYPE.equals(form.optString("encounter_type"))) {
            throw new IllegalArgumentException("Unexpected creatinine form");
        }
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        LocalDate collection = selection.collectionDay;
        if (collection == null) {
            if (!"yes".equals(value(fields, DOCUMENTED))) {
                throw new IllegalArgumentException("Documented collection date is required");
            }
            String entered = value(fields, DATE);
            collection = FORM_DATE.parseLocalDate(entered);
            if (!FORM_DATE.print(collection).equals(entered)) {
                throw new IllegalArgumentException("Invalid documented collection date");
            }
        }
        if (collection.isAfter(today)) {
            throw new IllegalArgumentException("Specimen collection is in the future");
        }
        return new Submission(selection, collection,
                selection.collectionDay == null ? CollectionProvenance.PROVIDER_DOCUMENTED
                        : selection.collectionProvenance,
                readResult(fields, selection.result));
    }

    private static Result readResult(JSONArray fields, Result prior) throws JSONException {
        boolean serum = prior != null && PrEPScreeningCreatinineResult.isSerum(prior.method);
        String method = serum ? prior.method : "lab";
        JSONObject legacySelector = findField(fields, METHOD);
        if (legacySelector != null && !method.equals(legacySelector.optString("value"))) {
            throw new IllegalArgumentException("The returned creatinine method differs from the selected specimen");
        }
        String unit = serum ? value(fields, UNIT) : "ml_min";
        String weight = serum ? value(fields, WEIGHT) : null;
        String raw = value(fields, serum ? ("umol_l".equals(unit) ? UMOL : MG) : LAB);
        String age = serum ? prior.age : null;
        String sex = serum ? prior.sex : null;
        String clearance = PrEPScreeningCreatinineResult.canonicalClearance(method, raw, age, sex, weight, unit, raw, raw);
        String outcome = PrEPScreeningCreatinineResult.outcome(method, raw, age, sex, weight, unit, raw, raw);
        if (clearance == null || outcome.isEmpty()) {
            throw new IllegalArgumentException("Missing or invalid creatinine measurement");
        }
        return new Result(method, unit, raw, weight, age, sex, clearance, outcome);
    }

    private static JSONObject field(JSONArray fields, String key) throws JSONException {
        JSONObject match = findField(fields, key);
        if (match == null) {
            throw new JSONException("Missing creatinine form field");
        }
        return match;
    }

    private static JSONObject findField(JSONArray fields, String key) throws JSONException {
        JSONObject match = null;
        for (int i = 0; i < fields.length(); i++) {
            JSONObject field = fields.getJSONObject(i);
            if (key.equals(field.optString("key"))) {
                if (match != null) {
                    throw new JSONException("Duplicate creatinine form field");
                }
                match = field;
            }
        }
        return match;
    }

    private static String value(JSONArray fields, String key) throws JSONException {
        JSONObject input = field(fields, key);
        Object value = input.opt("value");
        return input.optBoolean("is_visible", true) && value instanceof String ? (String) value : "";
    }

    public static final class Selection implements Serializable {
        private static final long serialVersionUID = 1L;
        public final String client, row, visit, source, revision;
        public final String projectionSubmission, projectedDate, projectedResult, specimenIdentifier;
        public final LocalDate collectionDay;
        public final LocalDate resultDay;
        public final CollectionProvenance collectionProvenance;
        public final SpecimenStatus status;
        public final String previousRevision;
        public final Result result;
        public final boolean revisionAllowed;

        public Selection(PrepTestResults.Row projection, String visit, String source, String specimenIdentifier,
                         LocalDate collectionDay, CollectionProvenance collectionProvenance, SpecimenStatus status,
                         Result result, String previousRevision, boolean revisionAllowed) {
            this(projection, visit, source, specimenIdentifier, collectionDay, collectionProvenance, status,
                    result, projection.submissionId, previousRevision, revisionAllowed);
        }

        public Selection(PrepTestResults.Row projection, String visit, String source, String specimenIdentifier,
                         LocalDate collectionDay, CollectionProvenance collectionProvenance, SpecimenStatus status,
                         Result result, String revision, String previousRevision, boolean revisionAllowed) {
            this(projection, visit, source, specimenIdentifier, collectionDay, collectionProvenance, status,
                    result, revision, previousRevision, revisionAllowed, null);
        }

        public Selection(PrepTestResults.Row projection, String visit, String source, String specimenIdentifier,
                         LocalDate collectionDay, CollectionProvenance collectionProvenance, SpecimenStatus status,
                         Result result, String revision, String previousRevision, boolean revisionAllowed,
                         LocalDate resultDay) {
            if (!projection.isCreatinine() || projection.marpLink != null
                    || StringUtils.isAnyBlank(projection.clientId, projection.rowId, projection.submissionId, visit, source, revision)
                    || (collectionDay == null) != (collectionProvenance == null)
                    || status == null || (status == SpecimenStatus.COMPLETED) != (result != null)
                    || (status == SpecimenStatus.PENDING && StringUtils.isNotBlank(projection.result))) {
                throw new IllegalArgumentException("Incomplete creatinine specimen state");
            }
            client = projection.clientId;
            row = projection.rowId;
            this.revision = revision;
            projectionSubmission = projection.submissionId;
            projectedDate = projection.date;
            projectedResult = projection.result;
            this.visit = visit;
            this.source = source;
            this.specimenIdentifier = specimenIdentifier;
            this.collectionDay = collectionDay;
            this.resultDay = resultDay;
            this.collectionProvenance = collectionProvenance;
            this.status = status;
            this.result = result;
            this.previousRevision = previousRevision;
            this.revisionAllowed = revisionAllowed;
        }

        public boolean matches(PrepTestResults.Row projection) {
            return client.equals(projection.clientId) && row.equals(projection.rowId)
                    && projection.matchesCreatinineSelection(projectionSubmission, projectedDate, projectedResult);
        }

        public boolean canEdit() {
            return status == SpecimenStatus.PENDING || (status == SpecimenStatus.COMPLETED && revisionAllowed);
        }

        public String collectionLabel(String unknown) {
            return collectionDay == null ? unknown : FORM_DATE.print(collectionDay);
        }

        public String resultDateLabel() {
            return resultDay == null ? null : FORM_DATE.print(resultDay);
        }

        public String identifierLabel(String unknown) {
            return StringUtils.defaultIfBlank(specimenIdentifier, unknown);
        }

        private boolean sameSpecimen(Selection other) {
            return client.equals(other.client) && row.equals(other.row) && visit.equals(other.visit)
                    && source.equals(other.source) && Objects.equals(specimenIdentifier, other.specimenIdentifier);
        }

        public boolean matchesRenderedSelection(Selection other) {
            return other != null && sameSpecimen(other) && revision.equals(other.revision)
                    && projectionSubmission.equals(other.projectionSubmission) && status == other.status
                    && revisionAllowed == other.revisionAllowed
                    && Objects.equals(projectedDate, other.projectedDate)
                    && Objects.equals(projectedResult, other.projectedResult)
                    && Objects.equals(collectionDay, other.collectionDay)
                    && Objects.equals(resultDay, other.resultDay)
                    && Objects.equals(collectionProvenance, other.collectionProvenance)
                    && Objects.equals(result, other.result);
        }

        private boolean matchesResult(Submission submission) {
            return submission.collectionDay.equals(collectionDay)
                    && submission.collectionProvenance.equals(collectionProvenance)
                    && submission.result.equals(result);
        }

        private boolean isCompletionOf(Submission submission) {
            Selection initial = submission.selected;
            return sameSpecimen(initial) && !revision.equals(initial.revision)
                    && initial.revision.equals(previousRevision) && matchesResult(submission);
        }
    }

    public static final class Submission {
        public final Selection selected;
        public final LocalDate collectionDay;
        public final CollectionProvenance collectionProvenance;
        public final Result result;

        public static Submission correction(Selection selected, Result result) {
            if (selected == null || !selected.canEdit() || selected.result == null || selected.collectionDay == null) {
                throw new IllegalStateException("A documented result is required for correction");
            }
            return new Submission(selected, selected.collectionDay, selected.collectionProvenance, result);
        }

        private Submission(Selection selected, LocalDate collectionDay, CollectionProvenance collectionProvenance,
                           Result result) {
            this.selected = selected;
            this.collectionDay = collectionDay;
            this.collectionProvenance = collectionProvenance;
            this.result = result;
        }
    }

    public static final class Result implements Serializable {
        private static final long serialVersionUID = 1L;
        public final String method, unit, raw, weightKg, age, sex, clearanceMlMin, outcome;

        public Result(String method, String unit, String raw, String weightKg, String age, String sex,
                      String clearanceMlMin, String outcome) {
            this.method = method;
            this.unit = unit;
            this.raw = raw;
            this.weightKg = weightKg;
            this.age = age;
            this.sex = sex;
            this.clearanceMlMin = clearanceMlMin;
            this.outcome = outcome;
        }

        public String displayedClearance() {
            if ("lab".equals(method)) {
                return clearanceMlMin;
            }
            int places = PrEPScreeningCreatinineResult.SCREENING_SERUM.equals(method) ? 0 : 2;
            return new BigDecimal(clearanceMlMin).setScale(places, RoundingMode.HALF_UP).toPlainString();
        }

        public String serumReading() {
            if (!PrEPScreeningCreatinineResult.isSerum(method)) {
                return null;
            }
            return raw + ("umol_l".equals(unit) ? " µmol/L" : " mg/dL");
        }

        private List<String> values() {
            return Arrays.asList(method, unit, raw, weightKg, age, sex, clearanceMlMin, outcome);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Result && values().equals(((Result) other).values());
        }

        @Override
        public int hashCode() {
            return values().hashCode();
        }
    }
}
