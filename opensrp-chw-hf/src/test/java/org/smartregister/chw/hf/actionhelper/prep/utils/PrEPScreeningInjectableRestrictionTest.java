package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningInjectableRestriction.Reason.DIABETES_TREATMENT;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningInjectableRestriction.Reason.HYPERTENSION_TREATMENT;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningInjectableRestriction.Reason.NEPHROTOXIC_MEDICINE;

import com.google.gson.Gson;

import org.joda.time.LocalDate;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningInjectableRestriction.Reason;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class PrEPScreeningInjectableRestrictionTest {
    private static final String CLIENT = "synthetic-client";
    private static final String VISIT = "synthetic-visit";
    private static final String SUBMISSION = "synthetic-submission";
    private static final String MARKER = "prep_initial_screening_disposition";
    private static final Date SAVED = Date.from(Instant.parse("2026-11-28T21:04:00Z"));
    private static final LocalDate CLINIC_DAY = new LocalDate(2026, 11, 29);

    private final Gson gson = new Gson();
    private final Visit draft = new Visit();
    private final Event event = new Event();
    private final Map<String, List<VisitDetail>> details = new HashMap<>();

    @Before
    public void acceptedScreening() {
        draft.setBaseEntityId(CLIENT);
        draft.setVisitId(VISIT);
        draft.setFormSubmissionId(SUBMISSION);
        draft.setVisitType(PrEP_FOLLOWUP_VISIT);
        draft.setProcessed(false);
        event.setBaseEntityId(CLIENT);
        event.setEventType(PrEP_FOLLOWUP_VISIT);
        event.setFormSubmissionId(SUBMISSION);
        add("visit_type", "new_client");
        add("prep_hiv_testing", "tested_received_results");
        add("prep_hiv_result", "negative");
        add("acute_hiv", "no");
        add("client_weight", "60");
        marker("ELIGIBLE");
        stage();
    }

    @Test
    public void oralPreferenceAndDispensedMedicineAreCheckedIndependentlyFromAllergies() {
        add("prep_allergy_medicines", "tdf_ftc");
        add("prep_preferred_type", "len_injection");
        add("prep_drug_offered", "other_drugs");
        assertFalse(PrEPScreeningInjectableRestriction.hasOralInitiationChoice(event));

        replace("prep_preferred_type", "oral_prep");
        assertTrue(PrEPScreeningInjectableRestriction.hasOralInitiationChoice(event));
        replace("prep_preferred_type", "len_injection");
        replace("prep_drug_offered", "tdf_ftc");
        assertTrue(PrEPScreeningInjectableRestriction.hasOralInitiationChoice(event));
    }

    @Test
    public void verifiesEachDedicatedPositiveAndCombinesReasons() {
        add("nephrotoxic_drugs", "yes");
        stage();
        assertEquals(Set.of(NEPHROTOXIC_MEDICINE), reasons());
        for (String treatment : List.of("discontinued", "referred")) {
            replace("diabetes_treatment", treatment);
            replace("hypertension_treatment", treatment);
            stage();
            assertEquals(Set.of(DIABETES_TREATMENT, HYPERTENSION_TREATMENT, NEPHROTOXIC_MEDICINE), reasons());
        }
    }

    @Test
    public void issue348OnlyTheVerifiedSerumAnswerDisarmsTheMedicineRestriction() {
        add("nephrotoxic_drugs", "yes");
        add("hypertension_treatment", "referred");
        stage();
        var legacy = Set.of(NEPHROTOXIC_MEDICINE, HYPERTENSION_TREATMENT);
        assertEquals(legacy, reasons());

        String kidney = "prep_known_kidney_disease";
        for (String currentAnswer : List.of("no", "yes")) {
            replace(kidney, currentAnswer);
            stage();
            assertEquals(Set.of(HYPERTENSION_TREATMENT), reasons());
        }
        VisitDetail current = details.get(kidney).get(0);
        Date stale = Date.from(Instant.parse("2026-11-28T20:59:00Z"));
        current.setCreatedAt(stale);
        current.setUpdatedAt(stale);
        assertEquals(legacy, reasons());
        current.setCreatedAt(SAVED);
        current.setUpdatedAt(SAVED);
        current.setVisitId("another-visit");
        assertEquals(legacy, reasons());
        current.setVisitId(VISIT);
        current.setJsonDetails(gson.toJson(code(kidney, "no")));
        assertEquals(legacy, reasons());

        replace(kidney, "unknown");
        stage();
        assertEquals(legacy, reasons());
        replace(kidney, "yes");
        event.addObs(code(kidney, "no"));
        stage();
        assertEquals(legacy, reasons());
        assertEquals(Set.of(), read(CLIENT, VISIT, "superseded-submission", CLINIC_DAY));
    }

    @Test
    public void knownOrScreenedHighHypertensionMustMatchTheCurrentEventAndDetails() {
        add("hypertension_treatment", "referred");
        stage();
        assertEquals(Set.of(HYPERTENSION_TREATMENT), reasons()); // Treatment-only legacy draft.

        replace("hypertension_screening", "not_screened");
        replace("hypertension_systolic", "141");
        replace("hypertension_diastolic", "91");
        stage();
        assertEquals(Set.of(), reasons());

        replace("hypertension_screening", "already_has_hypertension");
        replace("hypertension_systolic", "140");
        replace("hypertension_diastolic", "90");
        stage();
        assertEquals(Set.of(HYPERTENSION_TREATMENT), reasons());

        replace("hypertension_screening", "screened");
        stage();
        assertEquals(Set.of(), reasons());
        replace("hypertension_diastolic", "91");
        stage();
        assertEquals(Set.of(HYPERTENSION_TREATMENT), reasons());

        details.get("hypertension_diastolic").get(0).setDetails("90");
        assertEquals(Set.of(), reasons());
        replace("hypertension_diastolic", "91");
        stage();
        details.remove("hypertension_screening");
        assertEquals(Set.of(), reasons());
    }

    @Test
    public void eligibleReturnWithSavedNegativeAndIndependentReasonGetsRestriction() {
        transferIn();
        replace("visit_type", "returning_client");
        add("nephrotoxic_drugs", "yes");
        stage();
        assertEquals(Set.of(NEPHROTOXIC_MEDICINE), reasons());
    }

    @Test
    public void acceptedTransferWithoutInitialMarkerUsesDedicatedCurrentAnswer() {
        transferIn();
        add("hypertension_treatment", "referred");
        stage();
        assertEquals(Set.of(HYPERTENSION_TREATMENT), reasons());
    }

    @Test
    public void transferRejectsGenericReferralIneligibleAndNonnegativeOrUnansweredHiv() {
        transferIn();
        add("treatment", "referred");
        stage();
        assertEquals(Set.of(), reasons());

        add("diabetes_treatment", "referred");
        replace("should_initiate", "no");
        stage();
        assertEquals(Set.of(), reasons());

        replace("should_initiate", "yes");
        for (String result : List.of("positive", "indeterminate", "")) {
            replace("prep_hiv_result", result);
            stage();
            assertEquals(Set.of(), reasons());
        }
        replace("prep_hiv_result", "negative");
        stage();
        assertEquals(Set.of(DIABETES_TREATMENT), reasons());
    }

    @Test
    public void transferRequiresExactCurrentEligibilityAndHivDetails() {
        transferIn();
        add("hypertension_treatment", "referred");
        stage();
        assertEquals(Set.of(), read(CLIENT, "wrong-visit", SUBMISSION, CLINIC_DAY));
        assertEquals(Set.of(), read("wrong-client", VISIT, SUBMISSION, CLINIC_DAY));
        assertEquals(Set.of(), read(CLIENT, VISIT, "old-submission", CLINIC_DAY));
        assertEquals(Set.of(), read(CLIENT, VISIT, SUBMISSION, CLINIC_DAY.plusDays(1)));

        VisitDetail decision = details.get("should_initiate").get(0);
        details.put("should_initiate", List.of(decision, decision));
        assertEquals(Set.of(), reasons());
        details.put("should_initiate", List.of(decision));
        decision.setJsonDetails(gson.toJson(code("should_initiate", "no")));
        assertEquals(Set.of(), reasons());
        decision.setJsonDetails(gson.toJson(code("should_initiate", "yes")));
        draft.setPreProcessedJson(draft.getPreProcessedJson().replace(SUBMISSION, "superseded"));
        assertEquals(Set.of(), reasons());
        stage();
        details.remove("prep_hiv_result");
        assertEquals(Set.of(), reasons());
    }

    @Test
    public void followUpRequiresScreeningSavedAfterTheCurrentVisitType() {
        transferIn();
        add("hypertension_treatment", "referred");
        stage();
        details.get("visit_type").get(0).setUpdatedAt(new Date(SAVED.getTime() + 1));
        assertEquals(Set.of(), reasons());

        replace("visit_type", "returning_client");
        details.get("visit_type").get(0).setUpdatedAt(new Date(SAVED.getTime() + 1));
        stage();
        assertEquals(Set.of(), reasons());
    }

    @Test
    public void transferWithoutHivResultRequiresTrustedPreparedOptionalDecision() throws Exception {
        transferIn();
        add("hypertension_treatment", "referred");
        replace("prep_hiv_testing", "not_tested");
        event.getObs().removeIf(obs -> "prep_hiv_result".equals(obs.getFormSubmissionField()));
        details.remove("prep_hiv_result");
        draft.setVisitDetails(details);
        stage();
        assertEquals(Set.of(), reasons());

        VisitDetail eligibility = details.get("should_initiate").get(0);
        eligibility.setPreProcessedType("prep_transfer_optional_hiv");
        eligibility.setPreProcessedJson(gson.toJson(details.get("visit_type").get(0).getVisitDetailsId()));
        assertEquals(Set.of(HYPERTENSION_TREATMENT), reasons());
        eligibility.setPreProcessedType(null);
        eligibility.setPreProcessedJson(null);

        recordFollowUpHiv(true);
        assertEquals(Set.of(), reasons());
        recordFollowUpHiv("false");
        assertEquals(Set.of(), reasons());
        recordFollowUpHiv(false);
        assertEquals(Set.of(HYPERTENSION_TREATMENT), reasons());

        // Other cards rotate the submission but retain the exact saved Screening/Visit Type details.
        event.setFormSubmissionId("rebuilt-submission");
        draft.setFormSubmissionId("rebuilt-submission");
        stage();
        assertEquals(Set.of(HYPERTENSION_TREATMENT), read(CLIENT, VISIT, "rebuilt-submission", CLINIC_DAY));

        details.get("visit_type").get(0).setVisitDetailsId("new-visit-type-detail");
        assertEquals(Set.of(), read(CLIENT, VISIT, "rebuilt-submission", CLINIC_DAY));
    }

    @Test
    public void triedAndRetainedOptionalReturnMayOmitHivOnlyWithItsSavedDecision() throws Exception {
        transferIn();
        replace("visit_type", "returning_client");
        add("diabetes_treatment", "referred");
        event.getObs().removeIf(obs -> List.of("prep_hiv_testing", "prep_hiv_result")
                .contains(obs.getFormSubmissionField()));
        details.remove("prep_hiv_testing");
        details.remove("prep_hiv_result");
        draft.setVisitDetails(details);
        stage();
        assertFalse(acceptedFollowUp());
        recordFollowUpHiv(false, "required");
        assertFalse(acceptedFollowUp());
        recordFollowUpHiv(true, "optional");
        assertFalse(acceptedFollowUp());
        recordFollowUpHiv(false, "optional");
        assertTrue(acceptedFollowUp());
        assertEquals(Set.of(DIABETES_TREATMENT), reasons());

        replace("visit_type", "transfer_in");
        stage();
        assertFalse(acceptedFollowUp());
    }

    @Test
    public void returnWithNoResultCannotBypassADueHivTest() throws Exception {
        transferIn();
        replace("visit_type", "returning_client");
        replace("prep_hiv_testing", "refused_results");
        event.getObs().removeIf(obs -> "prep_hiv_result".equals(obs.getFormSubmissionField()));
        details.remove("prep_hiv_result");
        add("hypertension_treatment", "referred");
        draft.setVisitDetails(details);
        stage();
        assertEquals(Set.of(), reasons());
        recordFollowUpHiv(false, "required");
        assertEquals(Set.of(), reasons());
        recordFollowUpHiv(false, "optional");
        assertEquals(Set.of(HYPERTENSION_TREATMENT), reasons());

        replace("prep_hiv_testing", "refused_testing");
        stage();
        assertFalse(acceptedFollowUp());
    }

    @Test
    public void cannotMakeAcuteHivOrInsufficientWeightEligibleWithPositiveReason() {
        transferIn();
        replace("visit_type", "returning_client");
        add("nephrotoxic_drugs", "yes");
        replace("acute_hiv", "yes");
        stage();
        assertFalse(acceptedFollowUp());
        assertEquals(Set.of(), reasons());
        replace("acute_hiv", "no");
        add(PrEPScreeningWeightCriterion.LEGACY_FIELD, "yes");
        replace("client_weight", "35.0");
        stage();
        assertFalse(acceptedFollowUp());
        assertEquals(Set.of(), reasons());

        replace(PrEPScreeningWeightCriterion.LEGACY_FIELD, "no");
        replace("client_weight", "35.01");
        stage();
        assertTrue(acceptedFollowUp());
        assertEquals(Set.of(NEPHROTOXIC_MEDICINE), reasons());

        for (String invalid : List.of("9", "301", "3..5", "")) {
            replace("client_weight", invalid);
            stage();
            assertFalse(acceptedFollowUp());
            assertEquals(Set.of(), reasons());
        }
    }

    @Test
    public void ordinarySaveKeepsDueHivIndependentOfRestrictionReasons() throws Exception {
        transferIn();
        replace("visit_type", "returning_client");
        replace("prep_hiv_testing", "refused_testing");
        event.getObs().removeIf(obs -> "prep_hiv_result".equals(obs.getFormSubmissionField()));
        add("nephrotoxic_drugs", "yes");
        JSONObject global = new JSONObject().put("prep_part18_ordinary_screening", true)
                .put("prep_hiv_first_test_required", false).put("prep_hiv_follow_up_timing", "required");
        PrEPScreeningInjectableRestriction.enforceHivEligibility(event, new JSONObject().put("global", global));
        assertTrue(event.getObs().stream().anyMatch(obs -> "should_initiate".equals(obs.getFormSubmissionField())
                && List.of("no").equals(obs.getValues())));
    }

    @Test
    public void acceptsLinkedScreeningOnItsOwnDayUntilExactLaterReentry() {
        returningAfterFirstSave();
        addOnNextDay("nephrotoxic_drugs", "yes");
        stage();

        assertFalse(acceptedFollowUp());
        assertFalse(acceptedFollowUp(CLINIC_DAY, CLINIC_DAY));
        assertTrue(acceptedFollowUp(CLINIC_DAY, CLINIC_DAY.plusDays(1)));
        assertTrue(acceptedFollowUp(CLINIC_DAY, CLINIC_DAY.plusDays(2)));
        assertEquals(Set.of(NEPHROTOXIC_MEDICINE), PrEPScreeningInjectableRestriction.verifiedReasons(
                null, draft, details, CLIENT, VISIT, SUBMISSION, CLINIC_DAY, CLINIC_DAY.plusDays(2)));
        details.get("nephrotoxic_drugs").get(0).setUpdatedAt(SAVED);
        assertEquals(Set.of(), PrEPScreeningInjectableRestriction.verifiedReasons(
                null, draft, details, CLIENT, VISIT, SUBMISSION, CLINIC_DAY, CLINIC_DAY.plusDays(2)));
    }

    @Test
    public void rejectsStaleMissingForeignOrIneligibleMixedDayDetails() {
        returningAfterFirstSave();
        stage();
        LocalDate later = CLINIC_DAY.plusDays(2);
        VisitDetail type = details.get("visit_type").get(0);
        type.setUpdatedAt(new Date(SAVED.getTime() + 90_000_000L));
        assertFalse(acceptedFollowUp(CLINIC_DAY, later));
        type.setUpdatedAt(SAVED);
        type.setBaseEntityId("foreign");
        assertFalse(acceptedFollowUp(CLINIC_DAY, later));
        type.setBaseEntityId(null);
        details.remove("visit_type");
        assertFalse(acceptedFollowUp(CLINIC_DAY, later));
        details.put("visit_type", List.of(type));

        details.get("prep_hiv_result").get(0).setCreatedAt(SAVED);
        assertFalse(acceptedFollowUp(CLINIC_DAY, later));
        addOnNextDay("prep_hiv_result", "positive");
        stage();
        assertFalse(acceptedFollowUp(CLINIC_DAY, later));
        addOnNextDay("prep_hiv_result", "negative");
        stage();
        assertFalse(acceptedFollowUp(CLINIC_DAY.plusDays(1), later));
        // Changes to the selected revision and a type answer unrelated to its detail are both rejected.
        draft.setFormSubmissionId("stale");
        assertFalse(acceptedFollowUp(CLINIC_DAY, later));
        draft.setFormSubmissionId(SUBMISSION);
        event.getObs().stream().filter(obs -> "visit_type".equals(obs.getFormSubmissionField()))
                .findFirst().get().setValues(List.of("transfer_in"));
        stage();
        assertFalse(acceptedFollowUp(CLINIC_DAY, later));
    }

    @Test
    public void optionalReturningDecisionBindsToRetainedTypeAndCannotSurviveItsReplacement() throws Exception {
        returningAfterFirstSave();
        event.getObs().removeIf(obs -> List.of("prep_hiv_testing", "prep_hiv_result").contains(obs.getFormSubmissionField()));
        details.remove("prep_hiv_testing");
        details.remove("prep_hiv_result");
        draft.setVisitDetails(details);
        stage();
        LocalDate next = CLINIC_DAY.plusDays(1);
        JSONObject prepared = new JSONObject().put("global", new JSONObject()
                .put("prep_hiv_first_test_required", false).put("prep_hiv_follow_up_timing", "optional"));
        assertFalse(acceptedFollowUp(CLINIC_DAY, next));
        PrEPScreeningInjectableRestriction.recordFollowUpHivEvidence(draft, event, prepared, CLINIC_DAY, next);
        assertTrue(acceptedFollowUp(CLINIC_DAY, next));
        assertTrue(acceptedFollowUp(CLINIC_DAY, next.plusDays(1)));
        details.get("visit_type").get(0).setVisitDetailsId("new-type-detail");
        assertFalse(acceptedFollowUp(CLINIC_DAY, next));
    }

    private void returningAfterFirstSave() {
        transferIn();
        replace("visit_type", "returning_client");
        for (String key : List.of("should_initiate", "client_weight", "acute_hiv", "prep_hiv_testing", "prep_hiv_result")) {
            setNextDay(details.get(key).get(0));
        }
    }

    private void addOnNextDay(String field, String value) {
        replace(field, value);
        setNextDay(details.get(field).get(0));
    }

    private static void setNextDay(VisitDetail detail) {
        Date next = new Date(SAVED.getTime() + 86_400_000L);
        detail.setCreatedAt(next);
        detail.setUpdatedAt(next);
    }

    private boolean acceptedFollowUp(LocalDate serviceDay, LocalDate today) {
        return PrEPScreeningInjectableRestriction.hasAcceptedFollowUpScreening(draft, details, serviceDay, today);
    }

    private boolean acceptedFollowUp() {
        return PrEPScreeningInjectableRestriction.hasAcceptedFollowUpScreening(draft, details, CLINIC_DAY);
    }

    private void recordFollowUpHiv(Object required) throws Exception {
        recordFollowUpHiv(required, "");
    }

    private void recordFollowUpHiv(Object required, String timing) throws Exception {
        JSONObject prepared = new JSONObject().put("global", new JSONObject()
                .put("prep_hiv_first_test_required", required).put("prep_hiv_follow_up_timing", timing));
        PrEPScreeningInjectableRestriction.recordFollowUpHivEvidence(draft, event, prepared, CLINIC_DAY);
    }

    private void transferIn() {
        replace("visit_type", "transfer_in");
        add("should_initiate", "yes");
        weight().setPreProcessedType(null);
        weight().setPreProcessedJson(null);
    }

    @Test
    public void unsupportedAndGenericCodesSupplyNoPositiveEvidence() {
        add("nephrotoxic_drugs", "no");
        add("diabetes_treatment", "continuing");
        add("hypertension_treatment", "discontinued_treatment");
        add("treatment", "referred");
        add("blood_pressure_treatment", "discontinued");
        stage();
        assertEquals(Set.of(), reasons());
    }

    @Test
    public void excludesWrongClientVisitSubmissionDayAndEncounter() {
        add("nephrotoxic_drugs", "yes");
        stage();
        assertEquals(Set.of(), read("another-client", VISIT, SUBMISSION, CLINIC_DAY));
        assertEquals(Set.of(), read(CLIENT, "another-visit", SUBMISSION, CLINIC_DAY));
        assertEquals(Set.of(), read(CLIENT, VISIT, "older-submission", CLINIC_DAY));
        assertEquals(Set.of(), read(CLIENT, VISIT, SUBMISSION, CLINIC_DAY.plusDays(1)));
        event.setEventType("Another encounter");
        stage();
        assertEquals(Set.of(), reasons());
    }

    @Test
    public void excludesUnacceptedIneligibleProcessedAndSupersededSnapshots() {
        add("nephrotoxic_drugs", "yes");
        assertEquals(Set.of(), reasons()); // The edit has not been persisted.
        stage();
        draft.setProcessed(true);
        assertEquals(Set.of(), reasons());
        draft.setProcessed(false);
        weight().setPreProcessedJson("{\"outcome\":\"ELIGIBLE\",\"extra\":true}");
        assertEquals(Set.of(), reasons());
        marker("ELIGIBLE");
        draft.setPreProcessedJson(draft.getPreProcessedJson().replace(SUBMISSION, "superseded"));
        assertEquals(Set.of(), reasons());
        replace("client_weight", "35");
        marker("INELIGIBLE");
        stage();
        assertEquals(Set.of(), reasons());
    }

    @Test
    public void excludesAmbiguityOnlyForTheAffectedReason() {
        add("diabetes_treatment", "referred");
        add("hypertension_treatment", "discontinued");
        Obs wrongAlias = code("nephrotoxic_drugs", "yes");
        wrongAlias.setFormSubmissionField("other_field");
        event.addObs(wrongAlias);
        add("nephrotoxic_drugs", "yes");
        stage();
        assertEquals(Set.of(DIABETES_TREATMENT, HYPERTENSION_TREATMENT), reasons());

        VisitDetail row = details.get("diabetes_treatment").get(0);
        details.put("diabetes_treatment", List.of(row, row));
        assertEquals(Set.of(HYPERTENSION_TREATMENT), reasons());

        VisitDetail pressure = details.get("hypertension_treatment").get(0);
        pressure.setJsonDetails(gson.toJson(code("hypertension_treatment", "referred")));
        assertEquals(Set.of(), reasons());
    }

    @Test
    public void excludesStaleDetailsAndMalformedCodedObservations() {
        add("nephrotoxic_drugs", "yes");
        add("diabetes_treatment", "discontinued");
        add("hypertension_treatment", "discontinued");
        Obs pressure = event.getObs().get(event.getObs().size() - 1);
        pressure.setValues(List.of("discontinued", "referred"));
        stage();
        details.get("nephrotoxic_drugs").get(0).setCreatedAt(
                Date.from(Instant.parse("2026-11-28T20:59:00Z")));
        assertEquals(Set.of(DIABETES_TREATMENT), reasons());
        weight().setCreatedAt(Date.from(Instant.parse("2026-11-28T20:59:00Z")));
        assertEquals(Set.of(), reasons());
    }

    private Set<Reason> reasons() {
        return read(CLIENT, VISIT, SUBMISSION, CLINIC_DAY);
    }

    private Set<Reason> read(String client, String visit, String submission, LocalDate day) {
        return PrEPScreeningInjectableRestriction.verifiedReasons(null, draft, details, client, visit, submission, day);
    }

    private void stage() {
        String saved = gson.toJson(event);
        draft.setJson(saved);
        draft.setPreProcessedJson(saved);
    }

    private void replace(String field, String value) {
        event.getObs().removeIf(obs -> field.equals(obs.getFormSubmissionField()));
        add(field, value);
    }

    private void add(String field, String value) {
        Obs obs = code(field, value);
        event.addObs(obs);
        VisitDetail detail = new VisitDetail();
        detail.setVisitDetailsId(field);
        detail.setVisitId(VISIT);
        detail.setVisitKey(field);
        detail.setDetails(value);
        detail.setJsonDetails(gson.toJson(obs));
        detail.setCreatedAt(SAVED);
        detail.setUpdatedAt(SAVED);
        details.put(field, List.of(detail));
    }

    private void marker(String outcome) {
        weight().setPreProcessedType(MARKER);
        weight().setPreProcessedJson("{\"outcome\":\"" + outcome + "\"}");
    }

    private VisitDetail weight() {
        return details.get("client_weight").get(0);
    }

    private static Obs code(String field, String value) {
        Obs obs = new Obs();
        obs.setFormSubmissionField(field);
        obs.setFieldCode(field);
        obs.setFieldType("concept");
        obs.setValues(List.of(value));
        return obs;
    }
}
