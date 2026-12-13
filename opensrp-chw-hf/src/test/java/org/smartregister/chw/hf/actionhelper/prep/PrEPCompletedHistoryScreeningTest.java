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

public class PrEPCompletedHistoryScreeningTest {
    private final Gson gson = new Gson();
    private final Event event = new Event();
    private final Visit visit = new Visit();
    private final Map<String, List<VisitDetail>> details = new HashMap<>();

    @Before
    public void completedFirstScreening() {
        visit.setVisitId("visit");
        visit.setBaseEntityId("client");
        visit.setFormSubmissionId("selected-submission");
        visit.setProcessed(true);
        visit.setPreProcessedJson("");
        event.setBaseEntityId(visit.getBaseEntityId());
        event.setEventType(Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT);
        event.setFormSubmissionId(visit.getFormSubmissionId());
        answer("visit_type", "new_client");
        answer("prep_hiv_testing", "tested_received_results");
        answer("prep_hiv_result", "negative");
        answer("client_weight", "60");
        answer("acute_hiv", "yes");
        weight().setPreProcessedType("prep_initial_screening_disposition");
        weight().setPreProcessedJson("{\"outcome\":\"INELIGIBLE\"}");
        visit.setJson(gson.toJson(event));
    }

    @Test
    public void recognizesExplicitYesAndNoWithTheirSavedOutcomes() {
        assertTrue(verified());
        event.getObs().removeIf(obs -> "acute_hiv".equals(obs.getFieldCode()));
        answer("acute_hiv", "no");
        weight().setPreProcessedJson("{\"outcome\":\"ELIGIBLE\"}");
        visit.setJson(gson.toJson(event));
        assertTrue(verified());
    }

    @Test
    public void rejectsUnprocessedAndStagedRows() {
        visit.setProcessed(false);
        assertFalse(verified());
        visit.setProcessed(true);
        visit.setPreProcessedJson(visit.getJson());
        assertFalse(verified());
    }

    @Test
    public void rejectsMissingOrAmbiguousMarkerAndConflictingEligibility() {
        for (String marker : List.of("", "{outcome:INELIGIBLE}",
                "{\"outcome\":\"ELIGIBLE\",\"outcome\":\"INELIGIBLE\"}",
                "{\"outcome\":\"ELIGIBLE\"}")) {
            weight().setPreProcessedJson(marker);
            assertFalse(marker, verified());
        }
    }

    @Test
    public void rejectsMismatchedSubmissionOrCodedSymptomDetail() {
        event.setFormSubmissionId("old-submission");
        visit.setJson(gson.toJson(event));
        assertFalse(verified());
        event.setFormSubmissionId(visit.getFormSubmissionId());
        visit.setJson(gson.toJson(event));
        details.get("acute_hiv").get(0).setJsonDetails(weight().getJsonDetails());
        assertFalse(verified());
    }

    private boolean verified() {
        return PrEPInitialScreeningReasons.hasCompletedFirstScreening(visit, details);
    }

    private VisitDetail weight() {
        return details.get("client_weight").get(0);
    }

    private void answer(String key, String value) {
        Obs observation = new Obs("concept", "text", key, "", List.of(value), List.of(), null, key);
        event.addObs(observation);
        VisitDetail detail = new VisitDetail();
        detail.setVisitId(visit.getVisitId());
        detail.setVisitDetailsId(key + "-detail");
        detail.setVisitKey(key);
        detail.setDetails(value);
        detail.setJsonDetails(gson.toJson(observation));
        details.put(key, List.of(detail));
    }
}
