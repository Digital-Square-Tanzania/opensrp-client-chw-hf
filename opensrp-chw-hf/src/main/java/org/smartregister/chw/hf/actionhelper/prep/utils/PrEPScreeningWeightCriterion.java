package org.smartregister.chw.hf.actionhelper.prep.utils;

import java.math.BigDecimal;
import java.util.regex.Pattern;

/** Evaluates only the measured client_weight answer in kilograms. */
public final class PrEPScreeningWeightCriterion {
    public static final String FIELD = "client_weight";
    public static final String LEGACY_FIELD = "weight_35_or_above";

    public static boolean passes(String measuredWeight) {
        return evaluate(measuredWeight) == Result.PASSES_WEIGHT;
    }

    public static boolean fails(String measuredWeight) {
        return evaluate(measuredWeight) == Result.FAILS_WEIGHT;
    }

    private static final Pattern DECIMAL = Pattern.compile("[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+");
    private static final BigDecimal ENTRY_MINIMUM_KG = new BigDecimal("10");
    private static final BigDecimal ENTRY_MAXIMUM_KG = new BigDecimal("300");
    private static final BigDecimal ELIGIBILITY_BOUNDARY_KG = new BigDecimal("35.0");

    public enum Result {
        UNAVAILABLE_OR_INVALID,
        FAILS_WEIGHT,
        PASSES_WEIGHT
    }

    private PrEPScreeningWeightCriterion() {
    }

    public static Result evaluate(String measuredWeight) {
        if (measuredWeight == null || !DECIMAL.matcher(measuredWeight).matches()) {
            return Result.UNAVAILABLE_OR_INVALID;
        }

        BigDecimal kilograms = new BigDecimal(measuredWeight);
        if (kilograms.compareTo(ENTRY_MINIMUM_KG) < 0 || kilograms.compareTo(ENTRY_MAXIMUM_KG) > 0) {
            return Result.UNAVAILABLE_OR_INVALID;
        }
        return kilograms.compareTo(ELIGIBILITY_BOUNDARY_KG) >= 0 ? Result.PASSES_WEIGHT : Result.FAILS_WEIGHT;
    }

    static boolean isAtEligibilityMinimum(String measuredWeight) {
        return measuredWeight != null && DECIMAL.matcher(measuredWeight).matches()
                && new BigDecimal(measuredWeight).compareTo(ELIGIBILITY_BOUNDARY_KG) == 0;
    }
}
