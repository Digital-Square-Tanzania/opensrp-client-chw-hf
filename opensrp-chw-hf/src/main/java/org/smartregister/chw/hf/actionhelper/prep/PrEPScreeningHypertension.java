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

import java.math.BigInteger;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PrEPScreeningHypertension {
    private static final String STATUS = "hypertension_screening";
    private static final String LEGACY = "blood_pressure";
    private static final List<String> LEGACY_CODES = Arrays.asList("treated", "not_treated", "normal");
    private static final String MODE = "prep_hypertension_mode";
    private static final String EVIDENCE = "prep_hypertension_evidence";
    private static final String TREATMENT = "hypertension_treatment";
    private static final Map<String, Treatment> CODES = new HashMap<>();
    private static final TreatmentField TREATMENT_FIELD;

    static {
        CODES.put("started", Treatment.STARTED);
        CODES.put("continuing", Treatment.CONTINUING);
        CODES.put("discontinued", Treatment.DISCONTINUED);
        CODES.put("referred", Treatment.REFERRED);
        CODES.put("not_started", Treatment.NOT_STARTED);
        TREATMENT_FIELD = new TreatmentField(Condition.HYPERTENSION, TREATMENT, TREATMENT, CODES);
    }

    private PrEPScreeningHypertension() {
    }

    static void prepare(JSONObject form, Map<String, List<VisitDetail>> details, boolean ordinary,
                        VisitRepository visits, String clientId, String visitId, String submissionId,
                        long asOf) throws JSONException {
        JSONObject global = form.getJSONObject("global");
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        if (!ordinary) {
            boolean retained = !savedValue(details, STATUS).isEmpty();
            global.put(MODE, retained ? "retained" : "legacy");
            for (int i = fields.length() - 1; i >= 0; i--) {
                String key = fields.getJSONObject(i).getString("key");
                if (key.startsWith("hypertension_") || (retained && LEGACY.equals(key))) {
                    fields.remove(i);
                }
            }
            return;
        }
        // Exclude the legacy field from the prepared card so the writer retains any saved observation.
        removeField(fields, LEGACY);
        global.put(MODE, "ordinary");
        String status = savedValue(details, STATUS);
        restoreReading(fields, details, status, "hypertension_systolic");
        restoreReading(fields, details, status, "hypertension_diastolic");
        String hold = PrEPScreeningLegacyEvidence.currentHold(visits, clientId, visitId, submissionId,
                details == null ? null : details.get(LEGACY), LEGACY, LEGACY_CODES);
        if (hold != null) {
            global.put(EVIDENCE, hold);
            removeField(fields, TREATMENT);
            return;
        }

        Result result = PrEPScreeningTreatmentHistory.select(visits, clientId, visitId, submissionId, asOf,
                ConditionContext.NEWLY_DETECTED, TREATMENT_FIELD);
        if (result.evidence == EvidenceState.UNVERIFIED) {
            global.put(EVIDENCE, "unverified");
            // A withheld transition cannot replace a previously saved treatment observation.
            removeField(fields, TREATMENT);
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
            alreadyKnown.put("options", new JSONArray(verifiedOptions.toString()));
        }

        String saved = savedValue(details, TREATMENT);
        JSONObject branch = "already_has_hypertension".equals(status) ? alreadyKnown : newlyDetected;
        JSONArray options = branch.getJSONArray("options");
        for (int i = 0; i < options.length(); i++) {
            if (saved.equals(options.getJSONObject(i).getString("key"))) {
                branch.put("value", saved);
                break;
            }
        }
    }

    private static void restoreReading(JSONArray fields, Map<String, List<VisitDetail>> details,
                                       String status, String key) throws JSONException {
        String value = savedValue(details, key);
        if (!value.isEmpty() && ("screened".equals(status) || "already_has_hypertension".equals(status))) {
            String suffix = "screened".equals(status) ? "_screened" : "_known";
            getFieldJSONObject(fields, key + suffix).put("value", value);
        }
    }

    private static String savedValue(Map<String, List<VisitDetail>> details, String key) {
        List<VisitDetail> values = details == null ? null : details.get(key);
        if (values == null || values.size() != 1 || values.get(0).getDetails() == null) {
            return "";
        }
        return values.get(0).getDetails();
    }

    private static void removeField(JSONArray fields, String key) throws JSONException {
        for (int i = fields.length() - 1; i >= 0; i--) {
            if (key.equals(fields.getJSONObject(i).getString("key"))) {
                fields.remove(i);
            }
        }
    }

    /** Called by Native Form relevance rules, which may pass either numbers or strings. */
    public static String screenedResult(Object systolic, Object diastolic) {
        String upper = systolic == null ? "" : systolic.toString();
        String lower = diastolic == null ? "" : diastolic.toString();
        if (!upper.matches("[0-9]+") || !lower.matches("[0-9]+")) {
            return "";
        }
        return new BigInteger(upper).compareTo(BigInteger.valueOf(140)) > 0
                || new BigInteger(lower).compareTo(BigInteger.valueOf(90)) > 0 ? "high" : "normal";
    }
}
