package org.smartregister.chw.hf.sync.utils;

import com.google.gson.Gson;

import org.junit.Test;
import org.smartregister.clientandeventmodel.Event;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class PrEPVisitRevisionsTest {
    @Test
    public void legacySubmissionIsLinkedOnlyWhenAnExactReplacementIsWritten() {
        Event event = new Event();
        event.setFormSubmissionId("original");
        assertTrue(PrEPVisitRevisions.ancestors(event.getDetails(), "original").isEmpty());

        PrEPVisitRevisions.linkReplacement(event, "original");
        event.setFormSubmissionId("correction");
        assertEquals(Arrays.asList("original"), PrEPVisitRevisions.ancestors(event.getDetails(), "correction"));
    }

    @Test
    public void secondEditRetainsTheCompleteAncestryInTheEventPayload() {
        Gson mapper = new Gson();
        Event event = new Event();
        event.setFormSubmissionId("original");
        PrEPVisitRevisions.linkReplacement(event, "original");
        event.setFormSubmissionId("first-edit");
        Event reloaded = mapper.fromJson(mapper.toJson(event), Event.class);

        PrEPVisitRevisions.linkReplacement(reloaded, "first-edit");
        reloaded.setFormSubmissionId("second-edit");
        assertEquals(Arrays.asList("original", "first-edit"),
                PrEPVisitRevisions.ancestors(reloaded.getDetails(), "second-edit"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void requiresTheExactPredecessorSubmission() {
        Event event = new Event();
        event.setFormSubmissionId("selected");
        PrEPVisitRevisions.linkReplacement(event, "stale");
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsAnEventThatSupersedesItself() {
        Event event = new Event();
        event.setFormSubmissionId("original");
        PrEPVisitRevisions.linkReplacement(event, "original");
        PrEPVisitRevisions.ancestors(event.getDetails(), "original");
    }

    @Test
    public void ordinaryDraftSubmitLeavesUnrelatedEventDetailsAlone() {
        Event event = new Event();
        event.addDetails("other", "retained");

        PrEPVisitRevisions.restoreReopenedAncestry(null, event);

        assertEquals("retained", event.getDetails().get("other"));
        assertEquals(1, event.getDetails().size());
    }

    @Test(expected = IllegalArgumentException.class)
    public void reopenedDraftCannotRestoreItselfAsAnAncestor() {
        Event event = new Event();
        event.setFormSubmissionId("current-draft");
        event.addDetails("kituoniPrepReopenedScreeningAncestors", "[\"current-draft\"]");

        PrEPVisitRevisions.restoreReopenedAncestry(null, event);
    }
}
