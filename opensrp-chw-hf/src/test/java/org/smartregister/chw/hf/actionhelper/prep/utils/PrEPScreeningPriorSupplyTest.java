package org.smartregister.chw.hf.actionhelper.prep.utils;

import org.joda.time.LocalDate;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class PrEPScreeningPriorSupplyTest {
    private static final LocalDate SUBMITTED_ON = new LocalDate(2026, 11, 20);

    @Test
    public void calculatesDueDateAndWindowFromActualDispensing() {
        PrEPScreeningPriorSupply.Result supply =
                PrEPScreeningPriorSupply.verifiedTiming("16-11-2026", "29", SUBMITTED_ON);

        assertEquals(new LocalDate(2026, 12, 15), supply.dueDate);
        assertEquals(new LocalDate(2026, 12, 8), supply.requiredFrom());
    }

    @Test
    public void acceptsBothDurationLimitsAndDispensingOnSubmitDay() {
        assertEquals(new LocalDate(2026, 11, 21),
                PrEPScreeningPriorSupply.verifiedTiming("20-11-2026", "01", SUBMITTED_ON).dueDate);
        assertEquals(new LocalDate(2027, 11, 20),
                PrEPScreeningPriorSupply.verifiedTiming("20-11-2026", "365", SUBMITTED_ON).dueDate);
    }

    @Test
    public void rejectsUnverifiedDatesAndDurations() {
        for (String date : new String[]{null, "31-11-2026", "2026-11-16", "21-11-2026"}) {
            assertSame(PrEPScreeningPriorSupply.Result.UNRESOLVED,
                    PrEPScreeningPriorSupply.verifiedTiming(date, "29", SUBMITTED_ON));
        }
        for (String duration : new String[]{null, "0", "366", "-1", "1.5", "+29", "99999999999999999999"}) {
            assertSame(PrEPScreeningPriorSupply.Result.UNRESOLVED,
                    PrEPScreeningPriorSupply.verifiedTiming("16-11-2026", duration, SUBMITTED_ON));
        }
    }
}
