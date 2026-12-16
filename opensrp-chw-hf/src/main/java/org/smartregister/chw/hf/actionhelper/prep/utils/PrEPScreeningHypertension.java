package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import com.vijay.jsonwizard.utils.Utils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Condition;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.ConditionContext;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.EvidenceState;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Result;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Treatment;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.TreatmentField;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.clientandeventmodel.Event;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PrEPScreeningHypertension {
    static final String STATUS = "hypertension_screening";
    static final String SYSTOLIC = "hypertension_systolic";
    static final String DIASTOLIC = "hypertension_diastolic";
    private static final String LEGACY = "blood_pressure";
    private static final List<String> LEGACY_CODES = Arrays.asList("treated", "not_treated", "normal");
    private static final String MODE = "prep_hypertension_mode";
    private static final String EVIDENCE = "prep_hypertension_evidence";
    static final String TREATMENT = "hypertension_treatment";
    private static final String NEW_TREATMENT = TREATMENT + "_new";
    private static final String KNOWN_TREATMENT = TREATMENT + "_known";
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

    public static void prepare(JSONObject form, Map<String, List<VisitDetail>> details, boolean ordinary,
                        VisitRepository visits, String clientId, String visitId, String submissionId,
                        long asOf) throws JSONException {
        JSONObject global = form.getJSONObject("global");
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        if (!ordinary) {
            prepareHistoricalFields(global, fields, details);
            return;
        }
        // Exclude the legacy field from the prepared card so the writer retains any saved observation.
        removeField(fields, LEGACY);
        global.put(MODE, "ordinary");
        String status = savedValue(details, STATUS);
        restoreReading(fields, details, status, SYSTOLIC);
        restoreReading(fields, details, status, DIASTOLIC);
        String hold = PrEPScreeningLegacyEvidence.currentHold(visits, clientId, visitId, submissionId,
                details == null ? null : details.get(LEGACY), LEGACY, LEGACY_CODES);
        Result result = hold == null ? PrEPScreeningTreatmentHistory.select(visits, clientId, visitId, submissionId,
                asOf, ConditionContext.NEWLY_DETECTED, TREATMENT_FIELD) : null;
        if (hold != null || result.evidence == EvidenceState.UNVERIFIED) {
            global.put(EVIDENCE, hold == null ? "unverified" : hold);
            String saved = savedValue(details, TREATMENT);
            if ("already_has_hypertension".equals(status) && CODES.containsKey(saved)) {
                getFieldJSONObject(fields, KNOWN_TREATMENT).put("value", saved);
            }
            return;
        }

        prepareTreatment(global, fields, result, details, status);
    }

    private static void prepareHistoricalFields(JSONObject global, JSONArray fields,
                                                Map<String, List<VisitDetail>> details) throws JSONException {
        boolean retained = !savedValue(details, STATUS).isEmpty();
        global.put(MODE, retained ? "retained" : "legacy");
        for (int i = fields.length() - 1; i >= 0; i--) {
            String key = fields.getJSONObject(i).getString("key");
            if (key.startsWith("hypertension_") || (retained && LEGACY.equals(key))) {
                fields.remove(i);
            }
        }
    }

    private static void prepareTreatment(JSONObject global, JSONArray fields, Result result,
                                         Map<String, List<VisitDetail>> details, String status) throws JSONException {
        boolean noHistory = result.evidence == EvidenceState.NO_EARLIER_ANSWER;
        global.put(EVIDENCE, noHistory ? "no_history" : "verified");
        JSONObject newlyDetected = getFieldJSONObject(fields, NEW_TREATMENT);
        JSONObject alreadyKnown = getFieldJSONObject(fields, KNOWN_TREATMENT);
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
        String branchKey = treatmentBranch(status, savedValue(details, SYSTOLIC), savedValue(details, DIASTOLIC));
        JSONObject branch = branchKey == null ? null : getFieldJSONObject(fields, branchKey);
        if (isOffered(branch, saved)) {
            branch.put("value", saved);
        }
    }

    /** The live notice follows the provider's active radio choice, not the hidden calculated value. */
    static String activeTreatment(JSONObject form) {
        JSONObject global = form.optJSONObject("global");
        if (global == null || !"ordinary".equals(global.optString(MODE))) {
            return null;
        }
        String evidence = global.optString(EVIDENCE);
        JSONArray fields = form.optJSONObject("step1").optJSONArray("fields");
        if (!"already_has_hypertension".equals(formValue(fields, STATUS))
                && !"no_history".equals(evidence) && !"verified".equals(evidence)) {
            return null;
        }
        String key = treatmentBranch(formValue(fields, STATUS), formValue(fields, SYSTOLIC + "_screened"),
                formValue(fields, DIASTOLIC + "_screened"));
        JSONObject branch = key == null ? null : getFieldJSONObject(fields, key);
        String choice = branch == null ? null : Utils.getValueAfterTranslation(branch);
        return isOffered(branch, choice) ? choice : null;
    }

    static String treatmentBranch(String status, String systolic, String diastolic) {
        if ("already_has_hypertension".equals(status)) {
            return KNOWN_TREATMENT;
        }
        return "screened".equals(status) && "high".equals(screenedResult(systolic, diastolic))
                ? NEW_TREATMENT : null;
    }

    /** A held transition can omit the calculated field, so explicitly retire an inactive current answer. */
    public static void discardInactiveTreatment(Event card, JSONObject prepared, Set<String> changed) {
        JSONObject global = prepared.optJSONObject("global");
        if (global == null || !"ordinary".equals(global.optString(MODE))) {
            return;
        }
        String status = PrEPScreeningInjectableRestriction.singleCodedAnswer(card, STATUS);
        if ("not_screened".equals(status) || "screened".equals(status) && "normal".equals(screenedResult(
                PrEPScreeningInjectableRestriction.singleCodedAnswer(card, SYSTOLIC),
                PrEPScreeningInjectableRestriction.singleCodedAnswer(card, DIASTOLIC)))) {
            changed.add(TREATMENT);
            card.getObs().removeIf(obs -> TREATMENT.equals(obs.getFormSubmissionField()));
        }
    }

    private static String formValue(JSONArray fields, String key) {
        JSONObject field = getFieldJSONObject(fields, key);
        return field == null ? null : Utils.getValueAfterTranslation(field);
    }

    private static boolean isOffered(JSONObject field, String choice) {
        return field != null && choice != null && !choice.isEmpty()
                && getFieldJSONObject(field.optJSONArray("options"), choice) != null;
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

    public static boolean validSystolic(Object reading) {
        return inRange(reading, 60, 260);
    }

    public static boolean validDiastolic(Object reading) {
        return inRange(reading, 40, 200);
    }

    private static boolean inRange(Object reading, int minimum, int maximum) {
        if (reading == null || !reading.toString().matches("[0-9]{1,3}")) {
            return false;
        }
        int value = Integer.parseInt(reading.toString());
        return value >= minimum && value <= maximum;
    }

    public static boolean invertedPair(Object systolic, Object diastolic) {
        return validSystolic(systolic) && validDiastolic(diastolic)
                && Integer.parseInt(diastolic.toString()) > Integer.parseInt(systolic.toString());
    }

    /** Called by Native Form relevance rules, which may pass either numbers or strings. */
    public static String screenedResult(Object systolic, Object diastolic) {
        if (!validSystolic(systolic) || !validDiastolic(diastolic) || invertedPair(systolic, diastolic)) {
            return "";
        }
        return Integer.parseInt(systolic.toString()) > 140 || Integer.parseInt(diastolic.toString()) > 90
                ? "high" : "normal";
    }
}
