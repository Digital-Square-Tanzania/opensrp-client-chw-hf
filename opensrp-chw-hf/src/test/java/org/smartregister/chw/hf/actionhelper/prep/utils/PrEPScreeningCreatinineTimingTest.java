package org.smartregister.chw.hf.actionhelper.prep.utils;

import org.joda.time.LocalDate;
import org.junit.Test;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineTiming.Result;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineTiming.evaluate;

public class PrEPScreeningCreatinineTimingTest {
    private static final LocalDate TEST_DATE = new LocalDate(2024, 1, 30);
    private static final LocalDate INITIATION_DATE = new LocalDate(2024, 2, 5);
    private static final LocalDate THREE_MONTH_CHECKPOINT = INITIATION_DATE.plusMonths(3);
    private static final LocalDate ROUTINE_DUE_DATE = new LocalDate(2025, 1, 30);

    @Test
    public void verifiedTestOnADifferentDateSatisfiesTheInitialCheck() {
        assertTiming(evaluate(TEST_DATE, INITIATION_DATE, false, true), ROUTINE_DUE_DATE, false);
        assertTiming(evaluate(TEST_DATE, THREE_MONTH_CHECKPOINT, false, true), ROUTINE_DUE_DATE, false);
    }

    @Test
    public void routineTestBecomesDueOnTheRecordedTestAnniversary() {
        assertTiming(evaluate(TEST_DATE, ROUTINE_DUE_DATE.minusDays(1), false, true), ROUTINE_DUE_DATE, false);
        assertTiming(evaluate(TEST_DATE, ROUTINE_DUE_DATE, false, true), ROUTINE_DUE_DATE, true);
        assertTiming(evaluate(TEST_DATE, ROUTINE_DUE_DATE.plusDays(1), false, true), ROUTINE_DUE_DATE, true);
    }

    @Test
    public void sameDayTestQualifiesAndUsesCalendarMonthsAcrossTheYearBoundary() {
        LocalDate testDate = new LocalDate(2023, 12, 31);
        LocalDate dueDate = new LocalDate(2024, 12, 31);

        assertTiming(evaluate(testDate, testDate, false, true), dueDate, false);
        assertTiming(evaluate(testDate, dueDate.minusDays(1), false, true), dueDate, false);
        assertTiming(evaluate(testDate, dueDate, false, true), dueDate, true);
    }

    @Test
    public void leapDayTestIsDueOnTheLastDayOfFebruaryTheFollowingYear() {
        LocalDate testDate = new LocalDate(2024, 2, 29);
        LocalDate dueDate = new LocalDate(2025, 2, 28);

        assertTiming(evaluate(testDate, dueDate.minusDays(1), false, true), dueDate, false);
        assertTiming(evaluate(testDate, dueDate, false, true), dueDate, true);
    }

    @Test
    public void noRecordedTestIsInapplicableAtTheInitialCheckpoint() {
        assertNotApplicable(evaluate(null, THREE_MONTH_CHECKPOINT, false, false));
    }

    @Test
    public void missingRecordedTestDateMakesEvenAVerifiedResultInapplicable() {
        assertNotApplicable(evaluate(null, THREE_MONTH_CHECKPOINT, false, true));
    }

    @Test
    public void confirmedDiabetesMakesTheInitiationRuleInapplicable() {
        assertNotApplicable(evaluate(TEST_DATE, THREE_MONTH_CHECKPOINT, true, true));
    }

    @Test
    public void unknownDiabetesStatusDoesNotQualify() {
        assertNotApplicable(evaluate(TEST_DATE, THREE_MONTH_CHECKPOINT, null, true));
    }

    @Test
    public void lowAbnormalOrUnprovenEvidenceDoesNotQualify() {
        assertNotApplicable(evaluate(TEST_DATE, THREE_MONTH_CHECKPOINT, false, false));
    }

    @Test
    public void missingClinicDateDoesNotQualify() {
        assertNotApplicable(evaluate(TEST_DATE, null, false, true));
    }

    @Test
    public void futureDatedTestDoesNotQualify() {
        assertNotApplicable(evaluate(TEST_DATE, TEST_DATE.minusDays(1), false, true));
    }

    private static void assertTiming(Result result, LocalDate dueDate, boolean due) {
        assertTrue(result.isApplicable());
        assertEquals(dueDate, result.getRoutineDueDate());
        assertEquals(due, result.isRoutineDue());
    }

    private static void assertNotApplicable(Result result) {
        assertFalse(result.isApplicable());
        assertNull(result.getRoutineDueDate());
        assertFalse(result.isRoutineDue());
    }
}
