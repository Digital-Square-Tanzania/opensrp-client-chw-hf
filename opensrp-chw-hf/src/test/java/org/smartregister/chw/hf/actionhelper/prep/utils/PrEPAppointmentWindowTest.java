package org.smartregister.chw.hf.actionhelper.prep.utils;

import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PrEPAppointmentWindowTest {
    private static final LocalDate CLINIC_DAY = new LocalDate(2026, 11, 20);

    @Test
    public void thirtyDaysAllowsAllSevenCalendarDatesAndRejectsDatesOutside() {
        PrEPAppointmentWindow window = PrEPAppointmentWindow.fromSavedSupply(CLINIC_DAY, "30");

        assertEquals(new LocalDate(2026, 12, 20), window.getSuggestedDate());
        assertEquals(new LocalDate(2026, 12, 17), window.getEarliestDate());
        assertEquals(new LocalDate(2026, 12, 23), window.getLatestDate());
        for (int day = 17; day <= 23; day++) {
            assertTrue(window.allows(new LocalDate(2026, 12, day)));
        }
        assertFalse(window.allows(new LocalDate(2026, 12, 16)));
        assertFalse(window.allows(new LocalDate(2026, 12, 24)));
        assertFalse(window.allows(null));
    }

    @Test
    public void oneDayClampsOnlyTheLowerLimitToTomorrow() {
        PrEPAppointmentWindow window = PrEPAppointmentWindow.fromSavedSupply(CLINIC_DAY, "1");

        assertEquals(new LocalDate(2026, 11, 21), window.getSuggestedDate());
        assertEquals(window.getSuggestedDate(), window.getEarliestDate());
        assertEquals(new LocalDate(2026, 11, 24), window.getLatestDate());
        assertFalse(window.allows(CLINIC_DAY.minusDays(1)));
        assertFalse(window.allows(CLINIC_DAY));
        assertTrue(window.allows(new LocalDate(2026, 11, 21)));
        assertTrue(window.allows(new LocalDate(2026, 11, 24)));
        assertFalse(window.allows(new LocalDate(2026, 11, 25)));
    }

    @Test
    public void replacementDurationRecomputesTheSuggestionAndWhichDatesAreAllowed() {
        PrEPAppointmentWindow original = PrEPAppointmentWindow.fromSavedSupply(CLINIC_DAY, "30");
        LocalDate selected = new LocalDate(2026, 12, 19);
        assertTrue(original.allows(selected));

        PrEPAppointmentWindow replacement = PrEPAppointmentWindow.fromSavedSupply(CLINIC_DAY, "60");
        assertEquals(new LocalDate(2027, 1, 19), replacement.getSuggestedDate());
        assertEquals(new LocalDate(2027, 1, 16), replacement.getEarliestDate());
        assertEquals(new LocalDate(2027, 1, 22), replacement.getLatestDate());
        assertFalse(replacement.allows(selected));
        assertTrue(replacement.allows(new LocalDate(2027, 1, 19)));
    }

    @Test
    public void invalidOrMissingInputHasNoWindow() {
        String[] invalidDurations = {null, "", " ", "0", "000", "-1", "+30", "30.0", "1.5",
                "30 days", " 30", "30 ", "366", "0366", "2147483648"};
        for (String duration : invalidDurations) {
            assertNull("Duration: " + duration, PrEPAppointmentWindow.fromSavedSupply(CLINIC_DAY, duration));
        }
        assertNull(PrEPAppointmentWindow.fromSavedSupply(null, "30"));
    }

    @Test
    public void acceptsPart21MaximumAndLeadingZeros() {
        PrEPAppointmentWindow window = PrEPAppointmentWindow.fromSavedSupply(CLINIC_DAY, "00365");

        assertEquals(new LocalDate(2027, 11, 20), window.getSuggestedDate());
        assertEquals(new LocalDate(2027, 11, 17), window.getEarliestDate());
        assertEquals(new LocalDate(2027, 11, 23), window.getLatestDate());
        assertTrue(window.allows(new LocalDate(2027, 11, 23)));
    }

    @Test
    public void windowSpansMonthAndYearBoundary() {
        PrEPAppointmentWindow window = PrEPAppointmentWindow.fromSavedSupply(new LocalDate(2026, 12, 2), "30");

        assertEquals(new LocalDate(2027, 1, 1), window.getSuggestedDate());
        assertEquals(new LocalDate(2026, 12, 29), window.getEarliestDate());
        assertEquals(new LocalDate(2027, 1, 4), window.getLatestDate());
    }

    @Test
    public void earlierDispensingUsesActualDayAndTheCurrentClinicDayOnlyAsAFloor() {
        LocalDate dispensed = new LocalDate(2026, 11, 10);
        LocalDate entered = new LocalDate(2026, 11, 12);
        PrEPAppointmentWindow normal = PrEPAppointmentWindow.fromSavedSupply(dispensed, entered, "30");
        assertEquals(new LocalDate(2026, 12, 10), normal.getSuggestedDate());
        assertEquals(new LocalDate(2026, 12, 7), normal.getEarliestDate());
        assertEquals(new LocalDate(2026, 12, 13), normal.getLatestDate());
        PrEPAppointmentWindow clipped = PrEPAppointmentWindow.fromSavedSupply(dispensed, entered, "1");
        assertEquals(new LocalDate(2026, 11, 11), clipped.getSuggestedDate());
        assertEquals(new LocalDate(2026, 11, 8), clipped.getOriginalEarliestDate());
        assertEquals(new LocalDate(2026, 11, 13), clipped.getEarliestDate());
        assertTrue(clipped.hasSelectableDate());
        assertFalse(clipped.allows(entered));
        assertTrue(clipped.allows(new LocalDate(2026, 11, 14)));
        assertFalse(PrEPAppointmentWindow.fromSavedSupply(dispensed, entered.plusDays(2), "1").hasSelectableDate());
        assertNull(PrEPAppointmentWindow.fromSavedSupply(entered.plusDays(1), entered, "30"));
    }

    @Test
    public void sameFacilityDayHasTheSameWindowAcrossDeviceZones() {
        DateTimeZone previousZone = DateTimeZone.getDefault();
        try {
            DateTimeZone.setDefault(DateTimeZone.forID("Pacific/Honolulu"));
            PrEPAppointmentWindow west = PrEPAppointmentWindow.fromSavedSupply(CLINIC_DAY, "30");
            DateTimeZone.setDefault(DateTimeZone.forID("Pacific/Kiritimati"));
            PrEPAppointmentWindow east = PrEPAppointmentWindow.fromSavedSupply(CLINIC_DAY, "30");

            assertEquals(west.getSuggestedDate(), east.getSuggestedDate());
            assertEquals(west.getEarliestDate(), east.getEarliestDate());
            assertEquals(west.getLatestDate(), east.getLatestDate());
            assertTrue(west.allows(west.getEarliestDate()));
            assertTrue(east.allows(west.getEarliestDate()));
            assertFalse(west.allows(CLINIC_DAY));
            assertFalse(east.allows(CLINIC_DAY));
        } finally {
            DateTimeZone.setDefault(previousZone);
        }
    }
}
