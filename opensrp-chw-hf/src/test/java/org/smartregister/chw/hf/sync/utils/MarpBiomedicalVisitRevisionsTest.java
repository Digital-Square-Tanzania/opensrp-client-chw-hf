package org.smartregister.chw.hf.sync.utils;

import static org.junit.Assert.assertEquals;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;

import org.junit.Test;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.clientandeventmodel.Event;

import java.util.Arrays;
import java.util.Date;

public class MarpBiomedicalVisitRevisionsTest {
    private static final Date VISIT_DATE = new Date(1788433724123L);

    @Test
    public void secondEditKeepsOriginalAndImmediateSubmissionAcrossDateSerialization() {
        Event original = event("original", "client", new Date(VISIT_DATE.getTime() - 123));
        Event first = event("first", "client", VISIT_DATE);
        MarpBiomedicalVisitRevisions.linkReplacement(first, original, selected("original"));
        Event second = event("second", "client", VISIT_DATE);
        MarpBiomedicalVisitRevisions.linkReplacement(second, first, selected("first"));
        assertEquals(Arrays.asList("original", "first"),
                MarpBiomedicalVisitRevisions.ancestors(second.getDetails(), "second"));
        assertEquals(VISIT_DATE, second.getEventDate());
    }

    @Test(expected = IllegalStateException.class)
    public void changedSubmissionCannotBeLinked() {
        MarpBiomedicalVisitRevisions.linkReplacement(event("new", "client", VISIT_DATE),
                event("different", "client", VISIT_DATE), selected("original"));
    }

    @Test(expected = IllegalStateException.class)
    public void otherClientsSubmissionCannotBeLinked() {
        MarpBiomedicalVisitRevisions.linkReplacement(event("new", "client", VISIT_DATE),
                event("original", "other", VISIT_DATE), selected("original"));
    }

    @Test(expected = IllegalStateException.class)
    public void changedVisitInstantCannotBeLinked() {
        MarpBiomedicalVisitRevisions.linkReplacement(event("new", "client", new Date(VISIT_DATE.getTime() + 1)),
                event("original", "client", VISIT_DATE), selected("original"));
    }

    @Test(expected = IllegalStateException.class)
    public void otherEncountersSubmissionCannotBeLinked() {
        Event previous = event("original", "client", VISIT_DATE);
        previous.setEventType("Other Encounter");
        MarpBiomedicalVisitRevisions.linkReplacement(event("new", "client", VISIT_DATE),
                previous, selected("original"));
    }

    @Test(expected = IllegalStateException.class)
    public void unrelatedPredecessorTimestampCannotBeLinked() {
        Visit selected = selected("original");
        selected.setJson("{\"eventDate\":\"2026-09-03T11:08:47.123Z\"}");
        MarpBiomedicalVisitRevisions.linkReplacement(event("new", "client", VISIT_DATE),
                event("original", "client", new Date(VISIT_DATE.getTime() + 3000)), selected);
    }

    private static Event event(String submission, String client, Date date) {
        Event event = new Event();
        event.setBaseEntityId(client);
        event.setEventType(KVP_BIO_MEDICAL_SERVICE_VISIT);
        event.setFormSubmissionId(submission);
        event.setEventDate(date);
        return event;
    }

    private static Visit selected(String submission) {
        Visit visit = new Visit();
        visit.setBaseEntityId("client");
        visit.setVisitId("visit");
        visit.setVisitType(KVP_BIO_MEDICAL_SERVICE_VISIT);
        visit.setFormSubmissionId(submission);
        visit.setDate(VISIT_DATE);
        return visit;
    }
}
