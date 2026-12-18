package org.smartregister.chw.hf.interactor;

import org.joda.time.LocalDate;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.smartregister.chw.hf.interactor.MarpPrEPLink.State.*;

public class MarpPrEPLinkTest {
    private final LocalDate day = new LocalDate(2026, 12, 18);

    @Test public void windowIsInclusiveAndConsumedOnce() {
        assertEquals(OPEN, MarpPrEPLink.decide(day, day.plusDays(3), false, false, "negative", false));
        assertEquals(EXPIRED, MarpPrEPLink.decide(day, day.plusDays(4), false, false, "negative", false));
        assertEquals(SAVED, MarpPrEPLink.decide(day, day, true, false, "negative", false));
        assertEquals(LOCKED, MarpPrEPLink.decide(day, day.minusDays(1), false, false, "negative", false));
    }

    @Test public void onlyContinuingClientsMayRelyOnEarlierNegative() {
        assertEquals(OPEN, MarpPrEPLink.decide(day, day, false, true, "", true));
        assertEquals(LOCKED, MarpPrEPLink.decide(day, day, false, true, "", false));
        assertEquals(NEEDS_TEST, MarpPrEPLink.decide(day, day, false, false, "", true));
        for (String status : new String[]{"positive", "known_positive", "inconclusive", "refused_results"}) {
            assertEquals(LOCKED, MarpPrEPLink.decide(day, day, false, true, status, true));
        }
    }
}
