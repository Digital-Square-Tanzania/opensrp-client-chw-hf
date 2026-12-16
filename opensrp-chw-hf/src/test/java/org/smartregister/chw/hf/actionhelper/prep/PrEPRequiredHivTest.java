package org.smartregister.chw.hf.actionhelper.prep;

import org.joda.time.LocalDate;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PrEPRequiredHivTest {
    @Test
    public void firstFollowUpIsDueAtTwentyEightDaysAndSubsequentTestingAtNinety() {
        LocalDate start = LocalDate.parse("2026-12-12");
        assertEquals(LocalDate.parse("2027-01-09"), PrEPScreeningActionHelper.nextHivTestDay(start, start));
        LocalDate followUp = LocalDate.parse("2027-01-11");
        assertEquals(LocalDate.parse("2027-04-11"),
                PrEPScreeningActionHelper.nextHivTestDay(start, followUp));
    }

    @Test
    public void declineIsRecordedOnlyWithRequiredScreeningEvidence() throws Exception {
        JSONObject global = new JSONObject().put("prep_part18_ordinary_screening", true)
                .put("prep_hiv_follow_up_timing", "required");
        JSONObject prepared = new JSONObject().put("global", global);
        for (String answer : new String[]{"not_tested", "refused_testing", "refused_results"}) {
            assertTrue(PrEPScreeningActionHelper.declinedRequiredTest(prepared, answer));
        }
        assertFalse(PrEPScreeningActionHelper.declinedRequiredTest(prepared, "tested_received_results"));
        global.put("prep_hiv_follow_up_timing", "optional");
        assertFalse(PrEPScreeningActionHelper.declinedRequiredTest(prepared, "not_tested"));
        global.put("prep_hiv_first_test_required", true);
        assertTrue(PrEPScreeningActionHelper.declinedRequiredTest(prepared, "not_tested"));
    }
}
