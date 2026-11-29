package org.smartregister.chw.hf.dao;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

public class PrepTestResultsTest {
    @Test
    public void resultEventTargetsTheSelectedTestAndRetainsItsDate() {
        PrepTestResults.Row row = new PrepTestResults.Row("client-a", "visit-a-hep_b",
                PrepTestResults.HBV, "registration-a", "2026-11-26T08:00:00.000Z", null);
        Event event = resultEvent();
        event.addObs(new Obs().withFieldCode("test_results").withValue("negative"));

        row.linkResult(event, "positive");

        assertEquals("client-a", event.getBaseEntityId());
        assertEquals("visit-a-hep_b", observation(event, "visit_id"));
        assertEquals("hep_b", observation(event, "test_type"));
        assertEquals("2026-11-26T08:00:00.000Z", observation(event, "test_date"));
        assertEquals("positive", observation(event, "test_results"));
        assertEquals(1, event.getObs().stream()
                .filter(obs -> "test_results".equals(obs.getFieldCode())).count());
    }

    @Test
    public void retrySharesSubmissionIdentityWhileOtherVisitsAndEditsDoNot() {
        PrepTestResults.Row row = new PrepTestResults.Row("client-a", "visit-a-hep_c",
                PrepTestResults.HCV, "registration-a", null, null);
        String resultId = row.linkResult(resultEvent(), "negative").getFormSubmissionId();
        assertEquals(resultId, row.linkResult(resultEvent(), "negative").getFormSubmissionId());

        PrepTestResults.Row otherVisit = new PrepTestResults.Row("client-a", "visit-b-hep_c",
                PrepTestResults.HCV, "registration-b", null, null);
        PrepTestResults.Row otherClient = new PrepTestResults.Row("client-b", "visit-a-hep_c",
                PrepTestResults.HCV, "registration-a", null, null);
        PrepTestResults.Row edited = new PrepTestResults.Row("client-a", "visit-a-hep_c",
                PrepTestResults.HCV, resultId, null, "negative");
        assertNotEquals(resultId, otherVisit.linkResult(resultEvent(), "negative").getFormSubmissionId());
        assertNotEquals(resultId, otherClient.linkResult(resultEvent(), "negative").getFormSubmissionId());
        assertNotEquals(resultId, edited.linkResult(resultEvent(), "positive").getFormSubmissionId());
    }

    @Test
    public void onlyCodedNonblankResultsAreAcceptedForEachTestType() {
        for (String type : new String[]{PrepTestResults.HBV, PrepTestResults.HCV, PrepTestResults.CRCL}) {
            PrepTestResults.Row row = new PrepTestResults.Row("client-a", "visit-a-" + type,
                    type, "registration-a", null, null);
            assertFalse(row.accepts(null));
            assertFalse(row.accepts(""));
            assertFalse(row.accepts("no"));
            if (PrepTestResults.CRCL.equals(type)) {
                assertTrue(row.accepts("greater_than_60"));
                assertTrue(row.accepts("less_than_60"));
                assertFalse(row.accepts("positive"));
            } else {
                assertTrue(row.accepts("negative"));
                assertTrue(row.accepts("positive"));
                assertFalse(row.accepts("less_than_60"));
            }
        }
    }

    private static Event resultEvent() {
        Event event = new Event();
        event.setEventType(PrepTestResults.EVENT_TYPE);
        return event;
    }

    private static Object observation(Event event, String key) {
        return event.getObs().stream().filter(obs -> key.equals(obs.getFieldCode()))
                .findFirst().get().getValue();
    }
}
