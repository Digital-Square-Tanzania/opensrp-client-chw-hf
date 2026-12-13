package org.smartregister.chw.hf.actionhelper.prep.utils;

import org.joda.time.LocalDate;

public final class PrEPScreeningCreatinineTiming {
    private static final Result NOT_APPLICABLE = new Result(null, false);

    private PrEPScreeningCreatinineTiming() {
    }

    /**
     * Evaluates routine timing for a valid normal result already verified for PrEP initiation.
     * The caller supplies the persisted test's clinic date and the current clinic date.
     *
     * @param hasDiabetes false for confirmed absence of diabetes, true for diabetes, or null if unknown
     * @param validNormalInitiationResult whether the caller has verified that this test is valid,
     *                                    normal, and qualifies as the result at initiation
     */
    public static Result evaluate(LocalDate recordedTestDate, LocalDate clinicDate, Boolean hasDiabetes,
                                  boolean validNormalInitiationResult) {
        if (!Boolean.FALSE.equals(hasDiabetes) || !validNormalInitiationResult
                || recordedTestDate == null || clinicDate == null || recordedTestDate.isAfter(clinicDate)) {
            return NOT_APPLICABLE;
        }

        LocalDate dueDate = recordedTestDate.plusMonths(12);
        return new Result(dueDate, !clinicDate.isBefore(dueDate));
    }

    public static final class Result {
        private final LocalDate routineDueDate;
        private final boolean routineDue;

        private Result(LocalDate routineDueDate, boolean routineDue) {
            this.routineDueDate = routineDueDate;
            this.routineDue = routineDue;
        }

        /** Whether the verified initiation result satisfies the initial three-month check. */
        public boolean isApplicable() {
            return routineDueDate != null;
        }

        /** The test-date anniversary, or null when this rule does not apply. */
        public LocalDate getRoutineDueDate() {
            return routineDueDate;
        }

        /** Whether this rule applies and the clinic date is on or after the routine due date. */
        public boolean isRoutineDue() {
            return routineDue;
        }
    }
}
