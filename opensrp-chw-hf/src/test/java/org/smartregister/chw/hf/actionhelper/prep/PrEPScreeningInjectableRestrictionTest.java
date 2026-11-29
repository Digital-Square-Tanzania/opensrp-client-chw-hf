package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningInjectableRestriction.Reason.DIABETES_TREATMENT;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningInjectableRestriction.Reason.HYPERTENSION_TREATMENT;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningInjectableRestriction.Reason.NEPHROTOXIC_MEDICINE;

import com.google.gson.Gson;

import org.joda.time.LocalDate;
import org.junit.Before;
import org.junit.Test;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningInjectableRestriction.Reason;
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
        return PrEPScreeningInjectableRestriction.verifiedReasons(draft, details, client, visit, submission, day);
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
