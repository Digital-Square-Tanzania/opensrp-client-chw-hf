package org.smartregister.chw.hf.actionhelper.prep.utils;

import static com.vijay.jsonwizard.constants.JsonFormConstants.ERR;
import static com.vijay.jsonwizard.constants.JsonFormConstants.VALUE;
import static com.vijay.jsonwizard.constants.JsonFormConstants.V_MAX_LENGTH;
import static com.vijay.jsonwizard.constants.JsonFormConstants.V_REGEX;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.database.Cursor;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Condition;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.ConditionContext;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.EvidenceState;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Result;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Treatment;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.TreatmentField;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.PrEPDiabetesScreening;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

public final class PrEPScreeningDiabetes {
    public static final String STATUS = PrEPDiabetesScreening.STATUS;
    public static final String GLUCOSE = PrEPDiabetesScreening.GLUCOSE;
    public static final String SCREENED_GLUCOSE = PrEPDiabetesScreening.SCREENED_GLUCOSE;
    public static final String KNOWN_GLUCOSE = PrEPDiabetesScreening.KNOWN_GLUCOSE;
    public static final String TREATMENT = PrEPDiabetesScreening.TREATMENT;

    public static final String RECORDED_SCREENED_GLUCOSE = "prep_recorded_screened_glucose";

    private static final int MAX_ENTRY_LENGTH = 5;
    private static final BigDecimal MIN_SCREENED_GLUCOSE = new BigDecimal("0.6");
    private static final BigDecimal MAX_SCREENED_GLUCOSE = new BigDecimal("35");
    private static final String LEGACY_HIGH = "prep_verified_legacy_hidden_high";
    private static final String RECORDED_PREFIX = "saved:";
    private static final String LEGACY = "diabetes";
    private static final String MODE = "prep_diabetes_mode";
    private static final String EVIDENCE = "prep_diabetes_evidence";
    private static final String HOLD_UNVERIFIED = "unverified";
    private static final String SCREENED = "screened";
    private static final String KNOWN = "already_has_diabetes";
    private static final List<String> LEGACY_CODES = Arrays.asList("treated", "not_treated", "not_diabetic");
    private static final Map<String, Treatment> CODES = new HashMap<>();
    private static final TreatmentField TREATMENT_FIELD;

    static {
        CODES.put("started", Treatment.STARTED);
        CODES.put("continuing", Treatment.CONTINUING);
        CODES.put("discontinued", Treatment.DISCONTINUED);
        CODES.put("referred", Treatment.REFERRED);
        CODES.put("not_started", Treatment.NOT_STARTED);
        TREATMENT_FIELD = new TreatmentField(Condition.DIABETES, TREATMENT, TREATMENT, CODES);
    }

    private PrEPScreeningDiabetes() {
    }

    public static void prepare(JSONObject form, Map<String, List<VisitDetail>> details, boolean ordinary,
                        VisitRepository visits, String clientId, String visitId, String submissionId,
                        long asOf) throws JSONException {
        JSONObject global = form.getJSONObject("global");
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        if (!ordinary) {
            prepareHistoricalFields(global, fields, details);
            return;
        }

        // Fields omitted from the prepared card are preserved by the ordinary writer.
        removeField(fields, LEGACY);
        global.put(MODE, "ordinary");
        String status = savedValue(details, STATUS);
        String glucose = savedValue(details, KNOWN.equals(status) ? KNOWN_GLUCOSE : SCREENED_GLUCOSE);
        String hold = PrEPScreeningLegacyEvidence.currentHold(visits, clientId, visitId, submissionId,
                details == null ? null : details.get(LEGACY), LEGACY, LEGACY_CODES);
        Result result = hold == null ? PrEPScreeningTreatmentHistory.select(visits, clientId, visitId, submissionId, asOf,
                ConditionContext.NEWLY_DETECTED, TREATMENT_FIELD) : null;
        boolean historicalHold = result != null && result.evidence == EvidenceState.UNVERIFIED;
        String recordedGlucose = retainScreenedReading(fields, global, visits, clientId, visitId, submissionId,
                status, glucose, details, historicalHold, asOf);
        global.put(RECORDED_SCREENED_GLUCOSE, recordedGlucose);
        if (hold != null || historicalHold) {
            global.put(EVIDENCE, historicalHold ? HOLD_UNVERIFIED : hold);
            restoreKnownTreatment(fields, details, status);
            return;
        }

        prepareTreatment(global, fields, result, details, status, glucose, recordedGlucose);
    }

    private static void prepareHistoricalFields(JSONObject global, JSONArray fields,
                                                Map<String, List<VisitDetail>> details) throws JSONException {
        boolean retained = details != null && details.containsKey(STATUS);
        global.put(MODE, retained ? "retained" : "legacy");
        for (int i = fields.length() - 1; i >= 0; i--) {
            String key = fields.getJSONObject(i).getString("key");
            if (key.startsWith("diabetes_") || (retained && LEGACY.equals(key))) {
                fields.remove(i);
            }
        }
    }

    private static void prepareTreatment(JSONObject global, JSONArray fields, Result result,
                                         Map<String, List<VisitDetail>> details, String status,
                                         String glucose, String recordedGlucose) throws JSONException {
        boolean noHistory = result.evidence == EvidenceState.NO_EARLIER_ANSWER;
        global.put(EVIDENCE, noHistory ? "no_history" : "verified");
        JSONObject newlyDetected = getFieldJSONObject(fields, TREATMENT + "_new");
        JSONObject alreadyKnown = getFieldJSONObject(fields, TREATMENT + "_known");
        JSONArray allOptions = alreadyKnown.getJSONArray("options");
        JSONArray verifiedOptions = new JSONArray();
        for (int i = 0; i < allOptions.length(); i++) {
            JSONObject option = allOptions.getJSONObject(i);
            if (result.choices.contains(CODES.get(option.getString("key")))) {
                verifiedOptions.put(option);
            }
        }
        newlyDetected.put("options", verifiedOptions);
        if (!noHistory) {
            alreadyKnown.put("options", verifiedOptions);
        }

        if (Boolean.TRUE.equals(diabetesContext(status, glucose, recordedGlucose))) {
            String saved = savedValue(details, TREATMENT);
            JSONObject branch = KNOWN.equals(status) ? alreadyKnown : newlyDetected;
            JSONArray options = branch.getJSONArray("options");
            for (int i = 0; i < options.length(); i++) {
                if (saved.equals(options.getJSONObject(i).getString("key"))) {
                    branch.put("value", saved);
                    break;
                }
            }
        }
    }

    private static String retainScreenedReading(JSONArray fields, JSONObject global, VisitRepository visits,
                                                String clientId, String visitId, String submissionId, String status,
                                                String reading, Map<String, List<VisitDetail>> details,
                                                boolean historicalHold, long asOf) throws JSONException {
        if (!SCREENED.equals(status) || reading.length() <= MAX_ENTRY_LENGTH
                || visits == null || visitId == null || submissionId == null) {
            return "";
        }
        Visit selected = visits.getPrEPVisit(clientId, visitId, submissionId);
        PrEPDiabetesScreening.Assessment saved = PrEPDiabetesScreening.readDraft(visits, selected);
        if (saved == null) {
            if (!historicalHold || !legacyHighMatches(visits, selected, details, reading, asOf)) {
                return "";
            }
            global.put(LEGACY_HIGH, true);
        } else if (!SCREENED.equals(saved.status) || !reading.equals(saved.glucose)) {
            return "";
        }

        // The prepared field may keep its exact saved text. Any replacement must pass current entry validation.
        JSONObject input = getFieldJSONObject(fields, SCREENED_GLUCOSE);
        JSONObject length = input.getJSONObject(V_MAX_LENGTH);
        JSONObject numeric = input.getJSONObject(V_REGEX);
        String currentEntry = "(?=.{0," + MAX_ENTRY_LENGTH + "}$)(?:" + numeric.getString(VALUE) + ")";
        input.put(V_REGEX, new JSONObject()
                .put(VALUE, "(?:" + Pattern.quote(reading) + "|" + currentEntry + ")")
                .put(ERR, length.getString(ERR)));
        input.remove(V_MAX_LENGTH);
        // Native Form coerces numeric globals to floating point. Keep the exact text in a nonnumeric fact.
        return RECORDED_PREFIX + reading;
    }

    private static boolean legacyHighMatches(VisitRepository repository, Visit selected,
                                             Map<String, List<VisitDetail>> details, String reading, long asOf) {
        try {
            return verifyLegacyHigh(repository, selected, details, reading, asOf);
        } catch (JSONException | RuntimeException invalid) {
            return false;
        }
    }

    private static boolean verifyLegacyHigh(VisitRepository repository, Visit selected,
                                            Map<String, List<VisitDetail>> details, String reading, long asOf)
            throws JSONException {
        if (selected == null || !Boolean.FALSE.equals(selected.getProcessed()) || details == null
                || details.containsKey(TREATMENT) || details.containsKey(KNOWN_GLUCOSE)
                || details.containsKey(LEGACY) || details.containsKey(GLUCOSE)
                || !Boolean.TRUE.equals(PrEPDiabetesScreening.screenedContext(reading))
                || selected.getCreatedAt() == null || selected.getUpdatedAt() == null
                || selected.getCreatedAt().getTime() <= 0 || selected.getUpdatedAt().before(selected.getCreatedAt())
                || selected.getUpdatedAt().getTime() > asOf) {
            return false;
        }
        JsonObject saved = JsonParser.parseString(selected.getJson()).getAsJsonObject();
        JsonObject staged = JsonParser.parseString(selected.getPreProcessedJson()).getAsJsonObject();
        for (String key : new String[]{"baseEntityId", "formSubmissionId", "eventType", "details", "obs"}) {
            if (!Objects.equals(saved.get(key), staged.get(key))) {
                return false;
            }
        }
        JSONObject source = new JSONObject(selected.getJson());
        JSONObject routing = source.optJSONObject("details");
        if (routing == null || !"condoms".equals(routing.opt("prep_other_services_rule"))
                || routing.has(PrEPDiabetesScreening.HIDDEN_TREATMENT_EVIDENCE)
                || !selected.getBaseEntityId().equals(source.opt("baseEntityId"))
                || !selected.getFormSubmissionId().equals(source.opt("formSubmissionId"))
                || !PrEP_FOLLOWUP_VISIT.equals(source.opt("eventType"))) {
            return false;
        }
        Map<String, JSONObject> exact = new HashMap<>();
        JSONArray observations = source.getJSONArray("obs");
        for (int index = 0; index < observations.length(); index++) {
            JSONObject obs = observations.getJSONObject(index);
            String field = obs.optString("formSubmissionField");
            String concept = obs.optString("fieldCode");
            if (PrEPDiabetesScreening.isDedicatedKey(field) || PrEPDiabetesScreening.isDedicatedKey(concept)
                    || LEGACY.equalsIgnoreCase(field) || LEGACY.equalsIgnoreCase(concept)) {
                if (exact.put(field, obs) != null) {
                    return false;
                }
            }
        }
        if (exact.size() != 2 || !matchesSavedReading(selected, details, exact.get(STATUS), STATUS, STATUS, SCREENED, asOf)
                || !matchesSavedReading(selected, details, exact.get(SCREENED_GLUCOSE), SCREENED_GLUCOSE, GLUCOSE, reading, asOf)) {
            return false;
        }
        try (Cursor row = repository.getReadableDatabase().rawQuery(
                "SELECT 1 FROM visits v JOIN prep_visit_state s ON s.visit_id = v.visit_id"
                        + " WHERE v.visit_id = ? AND v.base_entity_id = ? AND v.form_submission_id = ? AND v.visit_type = ?"
                        + " AND v.visit_json = ? AND v.pre_processed = ? AND s.submitted = 0 AND v.processed = 0"
                        + " AND typeof(s.saved_at) = 'integer' AND s.saved_at > 0 AND s.saved_at <= v.updated_at"
                        + " AND NOT EXISTS (SELECT 1 FROM visits other WHERE other.rowid <> v.rowid"
                        + " AND (other.visit_id = v.visit_id OR other.form_submission_id = v.form_submission_id))"
                        + " AND NOT EXISTS (SELECT 1 FROM event e WHERE e.formSubmissionId = v.form_submission_id)",
                new String[]{selected.getVisitId(), selected.getBaseEntityId(), selected.getFormSubmissionId(),
                        PrEP_FOLLOWUP_VISIT, selected.getJson(), selected.getPreProcessedJson()})) {
            return row.getCount() == 1 && PrEPScreeningTreatmentHistory.hasUnverifiedStoredHistory(repository,
                    selected.getBaseEntityId(), selected.getVisitId(), selected.getFormSubmissionId(), asOf, TREATMENT_FIELD);
        }
    }

    private static boolean matchesSavedReading(Visit selected, Map<String, List<VisitDetail>> details,
                                               JSONObject observation, String key, String concept, String value, long asOf) {
        List<VisitDetail> rows = details.get(key);
        if (observation == null || rows == null || rows.size() != 1) {
            return false;
        }
        VisitDetail row = rows.get(0);
        JSONArray values = observation.optJSONArray("values");
        return row != null && "concept".equals(observation.opt("fieldType")) && concept.equals(observation.opt("fieldCode"))
                && values != null && values.length() == 1 && value.equals(values.opt(0))
                && key.equals(row.getVisitKey()) && value.equals(row.getDetails()) && selected.getVisitId().equals(row.getVisitId())
                && (row.getBaseEntityId() == null || selected.getBaseEntityId().equals(row.getBaseEntityId()))
                && StringUtils.isNotBlank(row.getVisitDetailsId()) && row.getCreatedAt() != null && row.getUpdatedAt() != null
                && !row.getCreatedAt().before(selected.getCreatedAt()) && !row.getUpdatedAt().before(row.getCreatedAt())
                && row.getUpdatedAt().getTime() <= asOf
                && StringUtils.isNotBlank(row.getJsonDetails())
                && JsonParser.parseString(observation.toString()).equals(JsonParser.parseString(row.getJsonDetails()));
    }

    public static void verifyLegacyHighSave(JSONObject prepared, JSONObject returned, VisitRepository repository,
                                            Visit selected, Map<String, List<VisitDetail>> details, long asOf)
            throws JSONException {
        if (!prepared.getJSONObject("global").optBoolean(LEGACY_HIGH)) {
            return;
        }
        JSONArray fields = returned.getJSONObject("step1").getJSONArray("fields");
        JSONObject reading = getFieldJSONObject(fields, SCREENED_GLUCOSE);
        String raw = reading == null ? "" : reading.optString(VALUE);
        JSONObject status = getFieldJSONObject(fields, STATUS);
        if (raw.length() > MAX_ENTRY_LENGTH && (status == null || !SCREENED.equals(status.optString(VALUE))
                || !treatmentHiddenByHistory(prepared)
                || !(RECORDED_PREFIX + raw).equals(prepared.getJSONObject("global").optString(RECORDED_SCREENED_GLUCOSE))
                || !legacyHighMatches(repository, selected, details, raw, asOf))) {
            throw new IllegalStateException("The retained high glucose or its treatment history changed");
        }
    }

    static String legacyHold(String json, String clientId, String visitId, String submissionId,
                             List<VisitDetail> rows) throws JSONException {
        return PrEPScreeningLegacyEvidence.inEvent(json, clientId, visitId, submissionId, rows, LEGACY, LEGACY_CODES);
    }

    private static void restoreKnownTreatment(JSONArray fields, Map<String, List<VisitDetail>> details,
                                              String status) throws JSONException {
        String saved = savedValue(details, TREATMENT);
        if (KNOWN.equals(status) && CODES.containsKey(saved)) {
            getFieldJSONObject(fields, TREATMENT + "_known").put(VALUE, saved);
        }
    }

    /** Uses the history decision from the prepared card supplied by the visit activity. */
    public static boolean treatmentHiddenByHistory(JSONObject prepared) throws JSONException {
        JSONObject global = prepared.getJSONObject("global");
        String evidence = global.optString(EVIDENCE);
        return "ordinary".equals(global.optString(MODE))
                && (HOLD_UNVERIFIED.equals(evidence) || "legacy".equals(evidence));
    }

    private static String savedValue(Map<String, List<VisitDetail>> details, String key) {
        List<VisitDetail> rows = details == null ? null : details.get(key);
        if (rows == null || rows.size() != 1 || rows.get(0) == null || rows.get(0).getDetails() == null) {
            return "";
        }
        return rows.get(0).getDetails();
    }

    private static void removeField(JSONArray fields, String key) throws JSONException {
        for (int i = fields.length() - 1; i >= 0; i--) {
            if (key.equals(fields.getJSONObject(i).getString("key"))) {
                fields.remove(i);
            }
        }
    }

    /**
     * The decimal validator preserves the raw text for rules and persistence. A number edit type
     * changes blank facts to zero, and a calculation would round the saved reading.
     */
    public static String screenedResult(Object reading) {
        return glucoseResult(reading, "", false);
    }

    public static String screenedResult(Object reading, Object recordedGlucose) {
        return glucoseResult(reading, recordedGlucose, true);
    }

    private static String glucoseResult(Object reading, Object recordedGlucose, boolean screened) {
        String glucose = reading == null ? "" : reading.toString();
        boolean retained = (RECORDED_PREFIX + glucose).equals(recordedGlucose);
        if (glucose.length() > MAX_ENTRY_LENGTH && !retained) {
            return "";
        }
        Boolean positive = PrEPDiabetesScreening.screenedContext(glucose);
        if (positive == null) {
            return "";
        }
        if (screened && !retained) {
            // Native Form publishes the widget text to rules during Save even if validation rejects it.
            BigDecimal value = new BigDecimal(glucose);
            if (value.compareTo(MIN_SCREENED_GLUCOSE) < 0 || value.compareTo(MAX_SCREENED_GLUCOSE) > 0) {
                return "";
            }
        }
        return positive ? "positive" : "absent";
    }

    /** True is positive, false is confirmed absent, null is unknown. */
    public static Boolean diabetesContext(String status, Object glucose) {
        return diabetesContext(status, glucose, "");
    }

    public static Boolean diabetesContext(String status, Object glucose, Object recordedGlucose) {
        if (KNOWN.equals(status)) {
            return true;
        }
        if (SCREENED.equals(status)) {
            String result = screenedResult(glucose, recordedGlucose);
            if (!result.isEmpty()) {
                return "positive".equals(result);
            }
        }
        return null;
    }
}
