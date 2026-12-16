package org.smartregister.chw.hf.actionhelper.prep.utils;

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
     * Calculates the appointment for a same-day dispensing.
     *
     * @return the appointment window, or null if the clinic day or valid duration is missing
     */
    public static PrEPAppointmentWindow fromSavedSupply(LocalDate clinicDay, String daysSupplied) {
        return fromSavedSupply(clinicDay, clinicDay, daysSupplied);
    }

    /** Uses a verified actual dispensing day and today at the facility as separate dates. */
    public static PrEPAppointmentWindow fromSavedSupply(LocalDate actualDay, LocalDate clinicDay, String daysSupplied) {
        if (actualDay == null || clinicDay == null || actualDay.isAfter(clinicDay)
                || daysSupplied == null || !SUPPLIED_DAYS.matcher(daysSupplied).matches()) {
            return null;
        }

        LocalDate suggestedDate = actualDay.plusDays(Integer.parseInt(daysSupplied));
        LocalDate earliestDate = originalEarliestDate(suggestedDate);
        LocalDate tomorrow = clinicDay.plusDays(1);
        if (earliestDate.isBefore(tomorrow)) {
            earliestDate = tomorrow;
        }
        return new PrEPAppointmentWindow(suggestedDate, earliestDate, suggestedDate.plusDays(DAYS_EITHER_SIDE));
    }

    public static PrEPAppointmentWindow fromOralSupply(LocalDate actualDay, LocalDate clinicDay,
                                                       String daysSupplied, int pillsLeft) {
        return fromSupply(actualDay, clinicDay, daysSupplied, pillsLeft, PrEPOralDispensing.MAXIMUM_DAYS);
    }

    public static PrEPAppointmentWindow fromNonOralSupply(LocalDate actualDay, LocalDate clinicDay,
                                                          String daysSupplied, String drug) {
        int maximum = PrEPDispensing.LEN.equals(PrEPDispensing.clinicalMedicine(drug))
                ? PrEPDispensing.LEN_INJECTION_DAYS : 365;
        return fromSupply(actualDay, clinicDay, daysSupplied, 0, maximum);
    }

    private static PrEPAppointmentWindow fromSupply(LocalDate actualDay, LocalDate clinicDay,
                                                     String daysSupplied, int pillsLeft, int maximum) {
        if (actualDay == null || clinicDay == null || actualDay.isAfter(clinicDay) || pillsLeft < 0
                || daysSupplied == null || !SUPPLIED_DAYS.matcher(daysSupplied).matches()) {
            return null;
        }
        int days = Integer.parseInt(daysSupplied);
        if (days > maximum || pillsLeft > Integer.MAX_VALUE - days) {
            return null;
        }
        LocalDate end = actualDay.plusDays(pillsLeft + days - 1);
        return new PrEPAppointmentWindow(end, end.minusDays(DAYS_EITHER_SIDE), end);
    }

    public LocalDate getSuggestedDate() {
        return suggestedDate;
    }

    public LocalDate getEarliestDate() {
        return earliestDate;
    }

    /** Lower bound before applying the facility clinic-day floor. */
    public LocalDate getOriginalEarliestDate() {
        return originalEarliestDate(suggestedDate);
    }

    private static LocalDate originalEarliestDate(LocalDate suggestedDate) {
        return suggestedDate.minusDays(DAYS_EITHER_SIDE);
    }

    public LocalDate getLatestDate() {
        return latestDate;
    }

    /** A verified historical supply may have no selectable future date left. */
    public boolean hasSelectableDate() {
        return !latestDate.isBefore(earliestDate);
    }

    /** Both limits are inclusive. A missing date is invalid when the window applies. */
    public boolean allows(LocalDate enteredDate) {
        return enteredDate != null && !enteredDate.isBefore(earliestDate) && !enteredDate.isAfter(latestDate);
    }
}
