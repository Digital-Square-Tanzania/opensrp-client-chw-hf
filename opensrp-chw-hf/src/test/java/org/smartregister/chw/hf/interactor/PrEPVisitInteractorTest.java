package org.smartregister.chw.hf.interactor;

import org.junit.Test;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PrEPVisitInteractorTest {
    @Test
    public void savedVisitTypeAllowsSubmitWithOptionalCardsAbsent() {
        Event visit = new Event();
        assertFalse(PrEPVisitInteractor.hasVisitType(visit));
        visit.addObs(observation("visit_type", ""));
        assertFalse(PrEPVisitInteractor.hasVisitType(visit));
        visit.addObs(observation("visit_type", "returning_client"));
        assertTrue(PrEPVisitInteractor.hasVisitType(visit));
    }

    @Test
    public void cardSaveReplacesItsClearedFieldsAndKeepsOtherSavedObservations() {
        Event retained = new Event();
        retained.addObs(observation("visit_type", "returning_client"));
        retained.addObs(observation("diabetes", "no"));
        retained.addObs(observation("blood_pressure", "old-answer"));
        retained.addObs(observation("legacy_observation", "keep"));
        retained.addObs(observation("kvp_visit_date", "26-11-2026"));

        Event editedCard = new Event();
        editedCard.addObs(observation("diabetes", "yes"));
        editedCard.addObs(observation("kvp_visit_date", "27-11-2026"));

        PrEPVisitInteractor.applyCard(retained, editedCard,
                new HashSet<>(Arrays.asList("diabetes", "blood_pressure")));

        assertEquals(Arrays.asList("visit_type=returning_client", "legacy_observation=keep",
                "kvp_visit_date=26-11-2026", "diabetes=yes"), fields(retained));
    }

    @Test
    public void unchangedScreeningIgnoresFieldOrderAndEmptyAnswers() {
        Event retained = new Event();
        retained.addObs(observation("prep_hiv_result", "negative"));
        retained.addObs(observation("prep_hiv_test_date", "07-11-2026"));
        List<String> before = PrEPVisitInteractor.clinicalAnswers(retained);

        Event card = new Event();
        card.addObs(observation("prep_hiv_test_date", "07-11-2026"));
        card.addObs(observation("prep_hiv_result", "negative"));
        card.addObs(observation("optional", ""));
        PrEPVisitInteractor.applyCard(retained, card, new HashSet<>(Arrays.asList(
                "prep_hiv_result", "prep_hiv_test_date", "optional")));
        assertEquals(before, PrEPVisitInteractor.clinicalAnswers(retained));

        card.setObs(Collections.singletonList(observation("prep_hiv_test_date", "08-11-2026")));
        PrEPVisitInteractor.applyCard(retained, card, Collections.singleton("prep_hiv_test_date"));
        assertFalse(before.equals(PrEPVisitInteractor.clinicalAnswers(retained)));
    }

    @Test
    public void resavingHistoryIgnoresWizardTimestampsButDetectsAnEditedAppointment() {
        Event original = new Event();
        original.addObs(observation("start", "2027-01-11T07:00:00Z"));
        original.addObs(observation("end", "2027-01-11T07:01:00Z"));
        original.addObs(observation("next_visit_date", "2028-01-14"));
        List<String> before = PrEPVisitInteractor.clinicalAnswers(original);

        Event resaved = new Event();
        resaved.addObs(observation("start", "2027-01-12T09:00:00Z"));
        resaved.addObs(observation("end", "2027-01-12T09:01:00Z"));
        PrEPVisitInteractor.applyCard(original, resaved, new HashSet<>(Arrays.asList("start", "end")));
        assertEquals(before, PrEPVisitInteractor.clinicalAnswers(original));

        Event changed = new Event();
        changed.addObs(observation("next_visit_date", "2028-01-15"));
        PrEPVisitInteractor.applyCard(original, changed, Collections.singleton("next_visit_date"));
        assertFalse(before.equals(PrEPVisitInteractor.clinicalAnswers(original)));
    }

    private static List<String> fields(Event event) {
        return event.getObs().stream()
                .map(obs -> obs.getFormSubmissionField() + "=" + obs.getValues().get(0))
                .collect(Collectors.toList());
    }

    private static Obs observation(String key, String value) {
        return new Obs("concept", "text", key, "", Collections.singletonList(value),
                Collections.emptyList(), null, key);
    }
}
