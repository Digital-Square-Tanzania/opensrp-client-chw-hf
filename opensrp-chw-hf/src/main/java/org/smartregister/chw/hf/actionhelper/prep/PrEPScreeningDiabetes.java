package org.smartregister.chw.hf.actionhelper.prep;

import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningTreatmentHistory.Condition;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningTreatmentHistory.ConditionContext;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningTreatmentHistory.EvidenceState;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningTreatmentHistory.Result;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningTreatmentHistory.Treatment;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningTreatmentHistory.TreatmentField;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.PrEPDiabetesScreening;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PrEPScreeningDiabetes {
    public static final String STATUS = PrEPDiabetesScreening.STATUS;
    public static final String GLUCOSE = PrEPDiabetesScreening.GLUCOSE;
    public static final String SCREENED_GLUCOSE = PrEPDiabetesScreening.SCREENED_GLUCOSE;
    public static final String KNOWN_GLUCOSE = PrEPDiabetesScreening.KNOWN_GLUCOSE;
    public static final String TREATMENT = PrEPDiabetesScreening.TREATMENT;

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

    static void prepare(JSONObject form, Map<String, List<VisitDetail>> details, boolean ordinary,
                        VisitRepository visits, String clientId, String visitId, String submissionId,
                        long asOf) throws JSONException {
        JSONObject global = form.getJSONObject("global");
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        if (!ordinary) {
            boolean retained = details != null && details.containsKey(STATUS);
            global.put(MODE, retained ? "retained" : "legacy");
            for (int i = fields.length() - 1; i >= 0; i--) {
                String key = fields.getJSONObject(i).getString("key");
                if (key.startsWith("diabetes_") || (retained && LEGACY.equals(key))) {
                    fields.remove(i);
                }
            }
            return;
        }

        // Fields omitted from the prepared card are preserved by the ordinary writer.
        removeField(fields, LEGACY);
        global.put(MODE, "ordinary");
        String status = savedValue(details, STATUS);
        String glucose = savedValue(details, KNOWN.equals(status) ? KNOWN_GLUCOSE : SCREENED_GLUCOSE);

        String hold = PrEPScreeningLegacyEvidence.currentHold(visits, clientId, visitId, submissionId,
                details == null ? null : details.get(LEGACY), LEGACY, LEGACY_CODES);
        if (hold != null) {
            holdTreatment(fields, global, hold);
            return;
        }
        Result result = PrEPScreeningTreatmentHistory.select(visits, clientId, visitId, submissionId, asOf,
                ConditionContext.NEWLY_DETECTED, TREATMENT_FIELD);
        if (result.evidence == EvidenceState.UNVERIFIED) {
            holdTreatment(fields, global, HOLD_UNVERIFIED);
            return;
        }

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

        if (Boolean.TRUE.equals(diabetesContext(status, glucose))) {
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

    static String legacyHold(String json, String clientId, String visitId, String submissionId,
                             List<VisitDetail> rows) throws JSONException {
        return PrEPScreeningLegacyEvidence.inEvent(json, clientId, visitId, submissionId, rows, LEGACY, LEGACY_CODES);
    }

    private static void holdTreatment(JSONArray fields, JSONObject global, String evidence) throws JSONException {
        global.put(EVIDENCE, evidence);
        removeField(fields, TREATMENT);
    }

    /** Uses the history decision from the prepared card supplied by the visit activity. */
    public static boolean treatmentHiddenByHistory(JSONObject prepared) throws JSONException {
        JSONObject global = prepared.getJSONObject("global");
        String evidence = global.optString(EVIDENCE);
        return "ordinary".equals(global.optString(MODE))
                && (HOLD_UNVERIFIED.equals(evidence) || "legacy".equals(evidence))
                && getFieldJSONObject(prepared.getJSONObject("step1").getJSONArray("fields"), TREATMENT) == null;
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
        String glucose = reading == null ? "" : reading.toString();
        Boolean positive = glucose.length() > 5 ? null : PrEPDiabetesScreening.screenedContext(glucose);
        return positive == null ? "" : positive ? "positive" : "absent";
    }

    /** Apply to verified current Part 9 answers. True is positive, false is confirmed absent, null is unknown. */
    public static Boolean diabetesContext(String status, Object glucose) {
        if (KNOWN.equals(status)) {
            return true;
        }
        if (SCREENED.equals(status)) {
            String result = screenedResult(glucose);
            if (!result.isEmpty()) {
                return "positive".equals(result);
            }
        }
        return null;
    }
}
