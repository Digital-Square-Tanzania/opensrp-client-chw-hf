package org.smartregister.chw.hf.actionhelper.prep;

import com.google.gson.Gson;

import org.junit.Before;
import org.junit.Test;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitialScreeningReasons;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PrEPInitiationSubmitGuardTest {
    private static final String ELIGIBLE = "{\"outcome\":\"ELIGIBLE\"}";
    private static final String INELIGIBLE = "{\"outcome\":\"INELIGIBLE\"}";
    private final Gson gson = new Gson();
    private final Event event = new Event();
    private final Visit draft = new Visit();
    private final Map<String, List<VisitDetail>> details = new HashMap<>();

    @Before
    public void createSavedFirstScreening() {
        draft.setVisitId("visit");
        draft.setBaseEntityId("client");
        draft.setFormSubmissionId("submission");
        event.setBaseEntityId(draft.getBaseEntityId());
        event.setEventType(Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT);
        event.setFormSubmissionId(draft.getFormSubmissionId());
        addAnswer("visit_type", "new_client");
        addAnswer("prep_hiv_testing", "tested_received_results");
        addAnswer("prep_hiv_result", "negative");
        addAnswer("acute_hiv", "no");
        addAnswer("client_weight", "35.0");
        weight().setPreProcessedType("prep_initial_screening_disposition");
        weight().setPreProcessedJson(ELIGIBLE);
        stage();
    }

    @Test
    public void exactEligibleDraftRequiresStockInitiationSave() {
        assertTrue(needsInitiation());
        addAnswer("prep_status", "initiated");
        stage();
        assertFalse(needsInitiation());

        details.remove("prep_status");
        assertTrue(needsInitiation());
    }

    @Test
    public void missingIneligibleOrAmbiguousMarkerDoesNotInterceptSubmit() {
        for (String marker : List.of("", "{\"outcome\":\"INELIGIBLE\"}",
                "{\"outcome\":\"INELIGIBLE\",\"outcome\":\"ELIGIBLE\"}", "{outcome:ELIGIBLE}",
                "{\"outcome\":\"ELIGIBLE\",\"extra\":true}", ELIGIBLE + "x")) {
            weight().setPreProcessedJson(marker);
            assertFalse(marker, needsInitiation());
        }
    }

    @Test
    public void mismatchedStagedSubmissionOrDetailDoesNotInterceptSubmit() {
        event.setFormSubmissionId("superseded");
        draft.setPreProcessedJson(gson.toJson(event));
        assertFalse(needsInitiation());

        event.setFormSubmissionId(draft.getFormSubmissionId());
        stage();
        weight().setJsonDetails(details.get("acute_hiv").get(0).getJsonDetails());
        assertFalse(needsInitiation());
    }

    @Test
    public void canonicalMarkerConflictingWithTheSavedWeightDoesNotInterceptSubmit() {
        event.getObs().removeIf(obs -> "client_weight".equals(obs.getFieldCode()));
        addAnswer("client_weight", "34.9");
        weight().setPreProcessedType("prep_initial_screening_disposition");
        weight().setPreProcessedJson(ELIGIBLE);
        stage();
        assertFalse(needsInitiation());
    }

    @Test
    public void onlyTheExactSavedIneligibleScreeningQualifiesForTheAppointment() {
        replaceAnswer("client_weight", "34.9");
        addAnswer("should_initiate", "yes");
        weight().setPreProcessedType("prep_initial_screening_disposition");
        stage();
        assertFalse(hasIneligibleScreening());

        weight().setPreProcessedJson(INELIGIBLE);
        assertTrue(hasIneligibleScreening());
        assertFalse(needsInitiation());

        weight().setPreProcessedJson("{\"outcome\":\"ELIGIBLE\",\"outcome\":\"INELIGIBLE\"}");
        assertFalse(hasIneligibleScreening());
        weight().setPreProcessedJson(INELIGIBLE);
        weight().setVisitId("previous-visit");
        assertFalse(hasIneligibleScreening());
        weight().setVisitId(draft.getVisitId());

        event.setFormSubmissionId("superseded");
        draft.setPreProcessedJson(gson.toJson(event));
        assertFalse(hasIneligibleScreening());
    }

    @Test
    public void acceptsASavedAgeOnlyDecisionWithCompleteScreening() {
        weight().setPreProcessedJson(INELIGIBLE);
        assertTrue(hasIneligibleScreening());

        event.getObs().removeIf(obs -> "acute_hiv".equals(obs.getFieldCode()));
        details.remove("acute_hiv");
        stage();
        assertFalse(hasIneligibleScreening());
    }

    private boolean hasIneligibleScreening() {
        return PrEPInitialScreeningReasons.draftHasIneligibleScreening(draft, details);
    }

    private void replaceAnswer(String key, String value) {
        event.getObs().removeIf(obs -> key.equals(obs.getFieldCode()));
        addAnswer(key, value);
    }

    private boolean needsInitiation() {
        return PrEPInitialScreeningReasons.draftNeedsInitiation(draft, details);
    }

    private VisitDetail weight() {
        return details.get("client_weight").get(0);
    }

    private void stage() {
        String saved = gson.toJson(event);
        draft.setJson(saved);
        draft.setPreProcessedJson(saved);
    }

    private void addAnswer(String key, String value) {
        Obs obs = new Obs("concept", "text", key, "", List.of(value), List.of(), null, key);
        event.addObs(obs);
        VisitDetail detail = new VisitDetail();
        detail.setVisitId(draft.getVisitId());
        detail.setVisitDetailsId(key + "-detail");
        detail.setVisitKey(key);
        detail.setDetails(value);
        detail.setJsonDetails(gson.toJson(obs));
        details.put(key, List.of(detail));
    }
}
