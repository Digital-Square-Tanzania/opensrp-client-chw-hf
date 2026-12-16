package org.smartregister.chw.hf.actionhelper.prep.utils;

import org.joda.time.LocalDate;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PrEPSelectionWindowTest {
    private final LocalDate day = LocalDate.parse("2026-12-15");

    @Test
    public void inclusiveWindowsHaveDistinctCapsAndNoPillCarryForLenOrOther() {
        PrEPAppointmentWindow len = PrEPAppointmentWindow.fromNonOralSupply(day, day, "180", "len");
        assertEquals(LocalDate.parse("2027-06-09"), len.getEarliestDate());
        assertEquals(LocalDate.parse("2027-06-12"), len.getLatestDate());
        for (String drug : new String[]{"len", "injectable", "other_drugs"}) {
            PrEPAppointmentWindow shortSupply = PrEPAppointmentWindow.fromNonOralSupply(day, day, "30", drug);
            assertEquals(LocalDate.parse("2027-01-10"), shortSupply.getEarliestDate());
            assertEquals(LocalDate.parse("2027-01-13"), shortSupply.getLatestDate());
        }
        assertNull(PrEPAppointmentWindow.fromNonOralSupply(day, day, "181", "len"));
        assertNotNull(PrEPAppointmentWindow.fromNonOralSupply(day, day, "181", "other_drugs"));
    }

    @Test
    public void restartUsesActualInjectionDayAndNotSubmissionOrBridge() {
        var injection = PrEPScreeningPriorSupply.verifiedSupply("len", "15-12-2026", "180", day.plusDays(2));
        assertFalse(injection.requiresLenRestart(day.plusDays(196)));
        assertTrue(injection.requiresLenRestart(day.plusDays(197)));
        assertFalse(PrEPScreeningPriorSupply.verifiedSupply("len", "25-06-2027", "30", day.plusDays(192))
                .requiresLenRestart(LocalDate.parse("2027-07-20")));
        assertFalse(PrEPScreeningPriorSupply.verifiedSupply("tdf_ftc", "15-12-2026", "180", day)
                .requiresLenRestart(day.plusDays(197)));
    }
}
