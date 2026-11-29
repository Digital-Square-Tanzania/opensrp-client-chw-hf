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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PrEPScreeningKidneyTreatment {
    public static final String FIELD = "kidney_disease_treatment";
    public static final String KNOWN = FIELD + "_known";
    public static final String NEW = FIELD + "_new";
    private static final String EVIDENCE = "prep_kidney_treatment_evidence";
    private static final Map<String, Treatment> CODES = new HashMap<>();
    private static final TreatmentField TREATMENT;

    static {
        CODES.put("started", Treatment.STARTED);
        CODES.put("continuing", Treatment.CONTINUING);
        CODES.put("discontinued", Treatment.DISCONTINUED);
        CODES.put("referred", Treatment.REFERRED);
        CODES.put("not_started", Treatment.NOT_STARTED);
        TREATMENT = new TreatmentField(Condition.KIDNEY_DISEASE, FIELD, FIELD, CODES);
    }

    private PrEPScreeningKidneyTreatment() {
    }

    /**
     * Prepares the two transient ordinary controls on a fresh form. Supply the exact current visit and submission IDs
     * and that card's details. Supply savedContext only if the selected card's saved condition was verified.
     */
    public static void prepare(JSONObject form, boolean ordinary, VisitRepository repository, String clientId,
                               String visitId, String submissionId, long asOf, List<VisitDetail> savedTreatment,
                               ConditionContext savedContext) throws JSONException {
        JSONObject global = form.getJSONObject("global");
        if (!ordinary) {
            global.put(EVIDENCE, "off");
            return;
        }
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        JSONObject known = getFieldJSONObject(fields, KNOWN);
        JSONObject newlyDetected = getFieldJSONObject(fields, NEW);
        known.remove("value");
        newlyDetected.remove("value");
        Result history = PrEPScreeningTreatmentHistory.select(repository, clientId, visitId, submissionId, asOf,
                ConditionContext.NEWLY_DETECTED, TREATMENT);
        global.put(EVIDENCE, "unverified");
        if (history.choices.isEmpty()) {
            return;
        }

        JSONArray options = filter(known.getJSONArray("options"), history.choices);
        newlyDetected.put("options", options);
        if (history.evidence != EvidenceState.NO_EARLIER_ANSWER) {
            known.put("options", new JSONArray(options.toString()));
        }

        // Reuse the exact coded event/detail check for the current answer, separately from earlier history.
        String current = PrEPScreeningLegacyEvidence.currentHold(repository, clientId, visitId, submissionId,
                savedTreatment, FIELD, new ArrayList<>(CODES.keySet()));
        if (current != null) {
            JSONObject active = savedContext == ConditionContext.ALREADY_KNOWN ? known
                    : savedContext == ConditionContext.NEWLY_DETECTED ? newlyDetected : null;
            if (!"legacy".equals(current) || active == null) {
                return;
            }
            String code = savedTreatment.get(0).getDetails();
            if (!contains(active.getJSONArray("options"), code)) {
                return;
            }
            active.put("value", code);
        }
        global.put(EVIDENCE, "verified");
    }

    /** The existing ordinary radio explicitly reports disease for either of its positive codes. */
    public static boolean hasKnownDisease(Object currentKidneyAnswer) {
        return "treated".equals(currentKidneyAnswer) || "not_treated".equals(currentKidneyAnswer);
    }

    private static JSONArray filter(JSONArray stock, List<Treatment> allowed) throws JSONException {
        JSONArray filtered = new JSONArray();
        for (int i = 0; i < stock.length(); i++) {
            JSONObject option = stock.getJSONObject(i);
            if (allowed.contains(CODES.get(option.getString("key")))) {
                filtered.put(option);
            }
        }
        return filtered;
    }

    private static boolean contains(JSONArray options, String code) throws JSONException {
        for (int i = 0; i < options.length(); i++) {
            if (code.equals(options.getJSONObject(i).getString("key"))) {
                return true;
            }
        }
        return false;
    }
}
