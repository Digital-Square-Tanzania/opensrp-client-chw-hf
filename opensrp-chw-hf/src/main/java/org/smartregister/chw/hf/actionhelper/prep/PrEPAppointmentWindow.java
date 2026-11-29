package org.smartregister.chw.hf.actionhelper.prep;

import org.joda.time.LocalDate;

import java.util.regex.Pattern;

/** The suggested appointment and allowed dates for a verified current PrEP supply. */
public final class PrEPAppointmentWindow {
    private static final int DAYS_EITHER_SIDE = 3;
    // Match the Part 21 prep_days_supplied field: 1–365 whole days, allowing leading zeros.
    private static final Pattern SUPPLIED_DAYS = Pattern.compile("0*(?:[1-9][0-9]?|[12][0-9]{2}|3[0-5][0-9]|36[0-5])");

    private final LocalDate suggestedDate;
    private final LocalDate earliestDate;
    private final LocalDate latestDate;

    private PrEPAppointmentWindow(LocalDate suggestedDate, LocalDate earliestDate, LocalDate latestDate) {
        this.suggestedDate = suggestedDate;
        this.earliestDate = earliestDate;
        this.latestDate = latestDate;
    }

    /**
     * Uses the exact saved visit's prep_days_supplied value. The caller verifies the visit and
     * submission and confirms that prep_dispensing_date is the supplied facility clinic day.
     *
     * @return the appointment window, or null if the clinic day or valid duration is missing
     */
    public static PrEPAppointmentWindow fromSavedSupply(LocalDate clinicDay, String daysSupplied) {
        if (clinicDay == null || daysSupplied == null || !SUPPLIED_DAYS.matcher(daysSupplied).matches()) {
            return null;
        }

        LocalDate suggestedDate = clinicDay.plusDays(Integer.parseInt(daysSupplied));
        LocalDate earliestDate = suggestedDate.minusDays(DAYS_EITHER_SIDE);
        LocalDate tomorrow = clinicDay.plusDays(1);
        if (earliestDate.isBefore(tomorrow)) {
            earliestDate = tomorrow;
        }
        return new PrEPAppointmentWindow(suggestedDate, earliestDate, suggestedDate.plusDays(DAYS_EITHER_SIDE));
    }

    public LocalDate getSuggestedDate() {
        return suggestedDate;
    }

    public LocalDate getEarliestDate() {
        return earliestDate;
    }

    public LocalDate getLatestDate() {
        return latestDate;
    }

    /** Both limits are inclusive. A missing date is invalid when the window applies. */
    public boolean allows(LocalDate enteredDate) {
        return enteredDate != null && !enteredDate.isBefore(earliestDate) && !enteredDate.isAfter(latestDate);
    }
}
