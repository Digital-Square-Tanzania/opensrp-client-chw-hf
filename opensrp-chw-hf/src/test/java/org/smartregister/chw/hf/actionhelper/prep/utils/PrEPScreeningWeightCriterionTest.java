package org.smartregister.chw.hf.actionhelper.prep.utils;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningWeightCriterion.Result.FAILS_WEIGHT;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningWeightCriterion.Result.PASSES_WEIGHT;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningWeightCriterion.Result.UNAVAILABLE_OR_INVALID;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningWeightCriterion.evaluate;

public class PrEPScreeningWeightCriterionTest {
    @Test
    public void validWeightsThroughThirtyFiveFailOnlyTheWeightCriterion() {
        for (String weight : new String[]{"10", "010.0", "20", "30", "34.9", "34.999999999999999999", "35", "35.0", "35.000"}) {
            assertEquals(weight, FAILS_WEIGHT, evaluate(weight));
        }
    }

    @Test
    public void validWeightsStrictlyAboveThirtyFivePassTheWeightCriterion() {
        for (String weight : new String[]{"35.000000000000000001", "35.1", "65", "250", "300", "300.000"}) {
            assertEquals(weight, PASSES_WEIGHT, evaluate(weight));
        }
    }

    @Test
    public void missingLegacyMalformedAndOutOfRangeAnswersAreUnavailableOrInvalid() {
        for (String answer : new String[]{null, "", " ", "yes", "no", ".", "abc", "NaN", "3.5e1", "35,1",
                "9", "9.999999999999999999", "300.000000000000000001", "301", "6500"}) {
            assertEquals(answer, UNAVAILABLE_OR_INVALID, evaluate(answer));
        }
    }
}
