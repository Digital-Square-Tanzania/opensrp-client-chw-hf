package org.smartregister.chw.hf.sync.utils;

import org.joda.time.LocalDate;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PrEPCreatinineReuseTest {
    @Test
    public void issue349ClinicMonthBoundariesAreInclusiveAndUseTheDocumentedResultDay() {
        LocalDate result = LocalDate.parse("2024-08-31");
        assertTrue(PrEPCreatinineReuse.recent(PrEPCreatinineReuse.window(result, LocalDate.parse("2025-02-28")), true));
        assertTrue(PrEPCreatinineReuse.stale(PrEPCreatinineReuse.window(result, LocalDate.parse("2025-03-01")), true));
        assertTrue(PrEPCreatinineReuse.recent(PrEPCreatinineReuse.window(result, LocalDate.parse("2025-08-31")), false));
        assertTrue(PrEPCreatinineReuse.stale(PrEPCreatinineReuse.window(result, LocalDate.parse("2025-09-01")), false));
        assertFalse(PrEPCreatinineReuse.recent(PrEPCreatinineReuse.window(result, result.minusDays(1)), false));
        assertFalse(PrEPCreatinineReuse.stale(PrEPCreatinineReuse.window((LocalDate) null, result), true));
    }

    @Test
    public void issue349CurrentAndEarlierDiabetesBothApplyTheSixMonthWindow() {
        String window = "six_to_twelve";
        assertTrue(PrEPCreatinineReuse.recent(window, false, "not_screened", "", ""));
        assertFalse(PrEPCreatinineReuse.recent(window, false, "already_has_diabetes", "", ""));
        assertFalse(PrEPCreatinineReuse.recent(window, false, "screened", "12", ""));
        assertTrue(PrEPCreatinineReuse.recent(window, false, "screened", "5", ""));
        assertFalse(PrEPCreatinineReuse.recent(window, true, "screened", "5", ""));
    }
}
