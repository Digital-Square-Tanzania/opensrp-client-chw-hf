package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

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
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Collections;
import java.util.Set;
import org.smartregister.chw.kvp.repository.VisitRepository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PrEPScreeningKidneyTreatment {
    public static final String FIELD = "kidney_disease_treatment";
    public static final String KNOWN = FIELD + "_known";
    public static final String NEW = FIELD + "_new";
    private static final String CONTEXT_PROOF = "kituoniPrepKidneyTreatmentContextV1";
    private static final String LEGACY = "kidney_disease";
    private static final String OUTCOME = "prep_crcl_exact_outcome";
    private static final String EVIDENCE = "prep_kidney_treatment_evidence";
    private static final String LEGACY_KNOWN_ONLY = "legacy_known_only";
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

        boolean knownOnly = history.evidence == EvidenceState.LEGACY_KIDNEY_NEGATIVE_UNTIMED;
        if (!knownOnly) {
            JSONArray options = filter(known.getJSONArray("options"), history.choices);
            newlyDetected.put("options", options);
            if (history.evidence != EvidenceState.NO_EARLIER_ANSWER) {
                known.put("options", new JSONArray(options.toString()));
            }
        }

        // Reuse the exact coded event/detail check for the current answer, separately from earlier history.
        String current = PrEPScreeningLegacyEvidence.currentHold(repository, clientId, visitId, submissionId,
                savedTreatment, FIELD, new ArrayList<>(CODES.keySet()));
        if (current != null) {
            JSONObject active = savedContext == ConditionContext.ALREADY_KNOWN ? known
                    : !knownOnly && savedContext == ConditionContext.NEWLY_DETECTED ? newlyDetected : null;
            if (!"legacy".equals(current) || active == null) {
                return;
            }
            String code = savedTreatment.get(0).getDetails();
            if (!contains(active.getJSONArray("options"), code)) {
                return;
            }
            active.put("value", code);
        }
        global.put(EVIDENCE, knownOnly ? LEGACY_KNOWN_ONLY : "verified");
    }

    public static ConditionContext savedContext(Visit selected, Event event, Map<String, List<VisitDetail>> details) {
        if (selected == null || event == null) {
            return null;
        }
        try {
            if (!"legacy".equals(PrEPScreeningLegacyEvidence.inEvent(selected.getJson(),
                    selected.getBaseEntityId(), selected.getVisitId(), selected.getFormSubmissionId(),
                    details.getOrDefault(LEGACY, Collections.emptyList()), LEGACY,
                    java.util.Arrays.asList("treated", "not_treated", "no_disease")))) {
                return null;
            }
            return verifiedContext(new JSONObject(selected.getJson()), coded(event, LEGACY), coded(event, FIELD));
        } catch (JSONException | RuntimeException e) {
            return null;
        }
    }

    public static String readRecordedChoice(Visit visit) {
        if (visit == null || visit.getVisitDetails() == null) {
            return null;
        }
        try {
            Event event = new com.google.gson.Gson().fromJson(visit.getJson(), Event.class);
            if (savedContext(visit, event, visit.getVisitDetails()) == null
                    || !"legacy".equals(PrEPScreeningLegacyEvidence.inEvent(visit.getJson(),
                            visit.getBaseEntityId(), visit.getVisitId(), visit.getFormSubmissionId(),
                            visit.getVisitDetails().getOrDefault(FIELD, Collections.emptyList()),
                            FIELD, new ArrayList<>(CODES.keySet())))) {
                return null;
            }
            return coded(event, FIELD);
        } catch (JSONException | RuntimeException e) {
            return null;
        }
    }

    static ConditionContext verifiedContext(JSONObject event, String legacy, String treatment) throws JSONException {
        if (!CODES.containsKey(treatment)) {
            return null;
        }
        JSONObject details = event.optJSONObject("details");
        String proof = details == null ? "" : details.optString(CONTEXT_PROOF);
        if (hasKnownDisease(legacy) && proof.equals("known|" + legacy + "|" + treatment)) {
            return ConditionContext.ALREADY_KNOWN;
        }
        if ("no_disease".equals(legacy) && proof.equals("new|" + legacy + "|" + treatment)) {
            JSONArray observations = event.getJSONArray("obs");
            int matching = 0;
            for (int i = 0; i < observations.length(); i++) {
                JSONObject obs = observations.getJSONObject(i);
                if (OUTCOME.equals(obs.opt("formSubmissionField")) || OUTCOME.equals(obs.opt("fieldCode"))) {
                    JSONArray values = obs.optJSONArray("values");
                    if (!OUTCOME.equals(obs.opt("formSubmissionField")) || !OUTCOME.equals(obs.opt("fieldCode"))
                            || !"formsubmissionField".equals(obs.opt("fieldType")) || values == null || values.length() != 1
                            || !"below_60".equals(values.opt(0))) {
                        return null;
                    }
                    matching++;
                }
            }
            if (matching == 1) {
                return ConditionContext.NEWLY_DETECTED;
            }
        }
        return null;
    }

    /** Only this ordinary Card Save can generate the canonical choice and its current-condition proof. */
    public static void prepareSave(Event card, JSONObject prepared, JSONObject returned,
            Set<String> changed, VisitRepository repository, String client, Visit selected, long now)
            throws JSONException {
        JSONObject global = prepared.getJSONObject("global");
        String launched = global.optString(EVIDENCE);
        String known = returnedChoice(returned, KNOWN);
        String newlyDetected = returnedChoice(returned, NEW);
        if (!"verified".equals(launched) && !"unverified".equals(launched) && !LEGACY_KNOWN_ONLY.equals(launched)) {
            throw new IllegalStateException("The ordinary kidney treatment controls must be reopened");
        }
        String legacy = coded(card, LEGACY);
        boolean active = coded(card, "hypertension_screening") != null;
        boolean knownActive = active && hasKnownDisease(legacy);
        boolean newActive = active && "no_disease".equals(legacy) && global.optBoolean("prep_crcl_numeric")
                && !"multiple".equals(global.optString("prep_crcl_pending_mode"))
                && "no".equals(coded(card, "nephrotoxic_drugs"))
                && "yes".equals(coded(card, "tested_crcl")) && "yes".equals(coded(card, "crcl_result_given"))
                && "below_60".equals(coded(card, OUTCOME));
        if ((!knownActive && known != null) || (!newActive && newlyDetected != null)) {
            throw new IllegalArgumentException("An inactive kidney treatment choice was returned");
        }
        if (!knownActive && !newActive) {
            if ("no_disease".equals(legacy) && active && !"multiple".equals(global.optString("prep_crcl_pending_mode"))) {
                changed.add(FIELD);
            }
            return;
        }
        Result current = PrEPScreeningTreatmentHistory.select(repository, client,
                selected == null ? null : selected.getVisitId(), selected == null ? null : selected.getFormSubmissionId(),
                now, ConditionContext.NEWLY_DETECTED, TREATMENT);
        String choice = knownActive ? known : newlyDetected;
        boolean knownOnly = current.evidence == EvidenceState.LEGACY_KIDNEY_NEGATIVE_UNTIMED;
        if (current.choices.isEmpty() || knownOnly && !knownActive) {
            if ("verified".equals(launched) || knownActive && LEGACY_KNOWN_ONLY.equals(launched) || choice != null) {
                throw new IllegalStateException("The kidney treatment history changed. Reopen Screening.");
            }
            if (knownOnly && LEGACY_KNOWN_ONLY.equals(launched)) {
                // A change to a newly detected finding cannot retain a choice made for known disease.
                changed.add(FIELD);
            }
            return;
        }
        if (!(knownOnly ? LEGACY_KNOWN_ONLY : "verified").equals(launched)) {
            throw new IllegalStateException("The kidney treatment choices changed. Reopen Screening.");
        }
        String widget = knownActive ? KNOWN : NEW;
        JSONObject field = getFieldJSONObject(prepared.getJSONObject("step1").getJSONArray("fields"), widget);
        Treatment treatment = CODES.get(choice);
        boolean historicallyAllowed = current.choices.contains(treatment)
                || treatment != null && knownActive && current.evidence == EvidenceState.NO_EARLIER_ANSWER;
        if (!historicallyAllowed || field == null || !contains(field.getJSONArray("options"), choice)) {
            throw new IllegalArgumentException("Choose an available kidney disease treatment answer");
        }
        changed.add(FIELD);
        card.addObs(new Obs().withFormSubmissionField(FIELD).withFieldCode(FIELD)
                .withFieldType("concept").withFieldDataType("text").withParentCode("")
                .withValue(choice).withHumanReadableValues(Collections.emptyList()));
        card.addDetails(CONTEXT_PROOF, (knownActive ? "known|" : "new|") + legacy + "|" + choice);
    }

    public static void applyProof(Event visit, Event card) {
        if (visit.getDetails() != null) {
            visit.getDetails().remove(CONTEXT_PROOF);
        }
        if (card.getDetails() != null && card.getDetails().containsKey(CONTEXT_PROOF)) {
            visit.addDetails(CONTEXT_PROOF, card.getDetails().get(CONTEXT_PROOF));
        }
    }

    private static String returnedChoice(JSONObject returned, String key) throws JSONException {
        JSONArray fields = returned.getJSONObject("step1").getJSONArray("fields");
        String answer = null;
        boolean present = false;
        for (int i = 0; i < fields.length(); i++) {
            JSONObject field = fields.getJSONObject(i);
            if (key.equals(field.opt("key"))) {
                if (present) {
                    throw new IllegalArgumentException("Duplicate kidney treatment control");
                }
                present = true;
                Object value = field.opt("value");
                if (value != null && value != JSONObject.NULL && !"".equals(value)) {
                    if (!(value instanceof String) || !CODES.containsKey(value)) {
                        throw new IllegalArgumentException("Invalid kidney disease treatment answer");
                    }
                    answer = (String) value;
                }
            }
        }
        return answer;
    }

    private static String coded(Event event, String key) {
        String answer = null;
        if (event == null || event.getObs() == null) {
            return null;
        }
        String type = OUTCOME.equals(key) ? "formsubmissionField" : "concept";
        for (Obs obs : event.getObs()) {
            if (obs != null && (key.equals(obs.getFormSubmissionField()) || key.equals(obs.getFieldCode()))) {
                List<Object> values = obs.getValues();
                if (answer != null || !key.equals(obs.getFormSubmissionField()) || !key.equals(obs.getFieldCode())
                        || !type.equals(obs.getFieldType()) || values == null || values.size() != 1
                        || !(values.get(0) instanceof String) || ((String) values.get(0)).trim().isEmpty()) {
                    throw new IllegalArgumentException("Invalid current kidney Screening context");
                }
                answer = (String) values.get(0);
            }
        }
        return answer;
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
