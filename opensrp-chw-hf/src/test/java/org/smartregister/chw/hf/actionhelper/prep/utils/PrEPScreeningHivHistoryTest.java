package org.smartregister.chw.hf.actionhelper.prep.utils;

import org.joda.time.LocalDate;
import org.junit.Test;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningActionHelper;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PrEPScreeningHivHistoryTest {
    private static final String CLIENT = "synthetic-prep-client";
    private static final String SUBMISSION = "synthetic-submission";
    private static final LocalDate TODAY = new LocalDate(2026, 11, 26);

    @Test
    public void acceptsAllResultsWithAValidCalendarDate() {
        for (String result : new String[]{"positive", "negative", "indeterminate"}) {
            Event event = screeningEvent("tested_received_results", result, "26-11-2026");
            assertEquals(TODAY, PrEPScreeningHivHistory.qualifyingDate(event, CLIENT, SUBMISSION, TODAY));
        }
        assertEquals(new LocalDate(2024, 2, 29), PrEPScreeningHivHistory.parseFormDate("29-02-2024"));
    }

    @Test
    public void rejectsAnotherClientEncounterOrSubmission() {
        Event event = screeningEvent("tested_received_results", "negative", "26-11-2026");
        assertNull(PrEPScreeningHivHistory.qualifyingDate(event, "other-client", SUBMISSION, TODAY));
        assertNull(PrEPScreeningHivHistory.qualifyingDate(event, CLIENT, "other-submission", TODAY));
        event.setEventType("MARP HIV Testing Services");
        assertNull(PrEPScreeningHivHistory.qualifyingDate(event, CLIENT, SUBMISSION, TODAY));
    }

    @Test
    public void rejectsRefusalMissingResultsAmbiguousObservationsAndInvalidDates() {
        Event refusal = screeningEvent("refused_results", "negative", "26-11-2026");
        assertNull(PrEPScreeningHivHistory.qualifyingDate(refusal, CLIENT, SUBMISSION, TODAY));
        Event noResult = screeningEvent("tested_received_results", "", "26-11-2026");
        assertNull(PrEPScreeningHivHistory.qualifyingDate(noResult, CLIENT, SUBMISSION, TODAY));
        Event ambiguous = screeningEvent("tested_received_results", "positive", "26-11-2026");
        add(ambiguous, PrEPScreeningHivHistory.RESULT, "negative");
        assertNull(PrEPScreeningHivHistory.qualifyingDate(ambiguous, CLIENT, SUBMISSION, TODAY));
        for (String date : new String[]{"", "27-11-2026", "31-11-2026", "29-02-2026", "2026-11-26"}) {
            Event event = screeningEvent("tested_received_results", "negative", date);
            assertNull(PrEPScreeningHivHistory.qualifyingDate(event, CLIENT, SUBMISSION, TODAY));
        }
    }

    @Test
    public void refusedOrUntestedClientCanProceedOnlyWhenTestingIsOptional() {
        for (String testing : new String[]{"refused_testing", "refused_results", "not_tested"}) {
            assertFalse(PrEPScreeningActionHelper.hivAllowsInitiation(testing, "", true));
            assertTrue(PrEPScreeningActionHelper.hivAllowsInitiation(testing, "", false));
        }
    }

    @Test
    public void testedClientCanProceedOnlyWithNegativeResultAndRetainedAssessmentRemainsUsable() {
        for (boolean required : new boolean[]{true, false}) {
            assertFalse(PrEPScreeningActionHelper.hivAllowsInitiation("tested_received_results", "positive", required));
            assertFalse(PrEPScreeningActionHelper.hivAllowsInitiation("tested_received_results", "indeterminate", required));
            assertFalse(PrEPScreeningActionHelper.hivAllowsInitiation("tested_received_results", "", required));
            assertTrue(PrEPScreeningActionHelper.hivAllowsInitiation("tested_received_results", "negative", required));
            assertTrue(PrEPScreeningActionHelper.hivAllowsInitiation("", "", required));
        }
    }

    private static Event screeningEvent(String testing, String result, String date) {
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setEventType(Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT);
        event.setFormSubmissionId(SUBMISSION);
        add(event, PrEPScreeningHivHistory.TESTING, testing);
        add(event, PrEPScreeningHivHistory.RESULT, result);
        add(event, PrEPScreeningHivHistory.TEST_DATE, date);
        return event;
    }

    private static void add(Event event, String key, String value) {
        event.addObs(new Obs("concept", "text", key, "", Collections.singletonList(value),
                Collections.emptyList(), null, key));
    }
}
