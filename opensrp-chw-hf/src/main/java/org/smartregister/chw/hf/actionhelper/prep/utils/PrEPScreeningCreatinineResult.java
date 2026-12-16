package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.KNOWN_KIDNEY_DISEASE;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.SERUM_SCREENING;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.kvp.util.Constants;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.Map;
import java.util.regex.Pattern;

public final class PrEPScreeningCreatinineResult {
    private static final BigDecimal BOUNDARY = BigDecimal.valueOf(60);
    private static final BigDecimal CONVERSION = new BigDecimal("88.4");
    private static final BigDecimal MIN_UMOL = new BigDecimal("27");
    private static final BigDecimal MAX_UMOL = new BigDecimal("2000");
    private static final BigDecimal MIN_MG_DL = new BigDecimal("0.3");
    private static final BigDecimal MAX_MG_DL = new BigDecimal("22.6");
    private static final BigDecimal FEMALE_FACTOR = new BigDecimal("0.85");
    private static final Pattern DECIMAL = Pattern.compile("[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+");
    private static final String PREFIX = "prep_crcl_";
    private static final String LEGACY_RESULT = "crcl_results";
    private static final String SERUM = "serum";
    public static final String SCREENING_SERUM = "serum_cg";
    public static final String SERUM_UNIT = PREFIX + "serum_unit";
    public static final String RECORDED_UNIT = PREFIX + "recorded_serum_unit";
    public static final String RECORDED_RAW = PREFIX + "recorded_serum_raw";
    private static final String LAB = "lab";

    private PrEPScreeningCreatinineResult() {
    }

    public static void prepare(JSONObject form, boolean ordinary) throws JSONException {
        prepare(form, ordinary, false);
    }

    public static void prepare(JSONObject form, boolean ordinary, boolean savedKnownKidneyDisease) throws JSONException {
        JSONObject global = form.getJSONObject("global");
        global.put(PREFIX + "ordinary", ordinary);
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        JSONObject legacy = getFieldJSONObject(fields, LEGACY_RESULT);
        boolean numeric = (ordinary || savedKnownKidneyDisease) && (legacy == null || legacy.optString("value").isEmpty());
        global.put(PREFIX + "numeric", numeric);
        if (savedKnownKidneyDisease) {
            // Keep the question and medication relevance used by this saved Screening.
            // History does not re-enter the specimen collection workflow.
            global.put(SERUM_SCREENING, true);
        }
        for (int index = fields.length() - 1; index >= 0; index--) {
            String key = fields.getJSONObject(index).getString("key");
            boolean specimenField = key.startsWith(PREFIX);
            boolean modernKidneyQuestion = KNOWN_KIDNEY_DISEASE.equals(key) || "prep_known_kidney_check".equals(key);
            if (numeric ? LEGACY_RESULT.equals(key) : specimenField || !savedKnownKidneyDisease && modernKidneyQuestion) {
                fields.remove(index);
            }
        }
        if (numeric) {
            // v_numeric supplies the decimal keyboard. edit_type=number rounds native form facts.
            getFieldJSONObject(fields, PrEPScreeningWeightCriterion.FIELD).remove("edit_type");
        }
    }

    private static String registeredSex(Object sex) {
        if (Constants.FEMALE.equalsIgnoreCase(String.valueOf(sex))) {
            return Constants.FEMALE;
        }
        return Constants.MALE.equalsIgnoreCase(String.valueOf(sex)) ? Constants.MALE : "";
    }

    public static Map<String, String> serumEstimate(Object age, Object sex, Object weight, Object unit,
                                                    Object umol, Object mgDl) {
        return serumEstimate(SERUM, age, sex, weight, unit, umol, mgDl);
    }

    public static boolean isSerum(Object method) {
        return SERUM.equals(method) || SCREENING_SERUM.equals(method);
    }

    public static Map<String, String> serumEstimate(Object method, Object age, Object sex, Object weight,
                                                    Object unit, Object umol, Object mgDl) {
        Clearance clearance = isSerum(method) ? serum(method, age, sex, weight, unit, umol, mgDl) : null;
        if (clearance == null) {
            return Collections.emptyMap();
        }
        String display = displaySerumClearance(clearance.numerator, clearance.denominator);
        // Native Form parses HTML and truncates interpolated template values at ".0".
        return Collections.singletonMap("value", display.replace("<", "&lt;").replace(".", "&#46;"));
    }

    public static String displaySerumClearance(String clearanceMlMin) {
        return displaySerumClearance(new BigDecimal(clearanceMlMin), BigDecimal.ONE);
    }

    private static String displaySerumClearance(BigDecimal numerator, BigDecimal denominator) {
        BigDecimal rounded = numerator.divide(denominator, 2, RoundingMode.HALF_UP);
        // Never display 60.00 for a result that triggered the below-60 warning.
        if (rounded.compareTo(BOUNDARY) == 0 && numerator.compareTo(BOUNDARY.multiply(denominator)) < 0) {
            return "<60";
        }
        return rounded.toPlainString();
    }

    public static String rawField(String unit) {
        if ("umol_l".equals(unit) || "mg_dl".equals(unit)) {
            return PREFIX + "serum_" + unit;
        }
        return null;
    }

    public static boolean acceptsScreeningReading(String unit, String raw, String recordedUnit, String recordedRaw) {
        BigDecimal value = positiveDecimal(raw);
        if (rawField(unit) == null || value == null) {
            return false;
        }
        if (unit.equals(recordedUnit) && raw.equals(recordedRaw)) {
            // Preserve the exact reading from before the entry limits were introduced.
            return true;
        }
        boolean micromoles = "umol_l".equals(unit);
        return value.compareTo(micromoles ? MIN_UMOL : MIN_MG_DL) >= 0
                && value.compareTo(micromoles ? MAX_UMOL : MAX_MG_DL) <= 0;
    }

    public static Map<String, String> screeningEstimate(Object method, Object age, Object sex, Object weight,
                                                         String unit, Object umol, Object mgDl,
                                                         String recordedUnit, String recordedRaw) {
        String raw = String.valueOf("umol_l".equals(unit) ? umol : mgDl);
        return acceptsScreeningReading(unit, raw, recordedUnit, recordedRaw)
                ? serumEstimate(method, age, sex, weight, unit, umol, mgDl) : Collections.emptyMap();
    }

    public static boolean screeningLowClearance(Object method, Object age, Object sex, Object weight,
                                                String unit, Object umol, Object mgDl,
                                                String recordedUnit, String recordedRaw) {
        String raw = String.valueOf("umol_l".equals(unit) ? umol : mgDl);
        return isSerum(method) && acceptsScreeningReading(unit, raw, recordedUnit, recordedRaw)
                && "below_60".equals(outcome(method, null, age, sex, weight, unit, umol, mgDl));
    }

    public static String outcome(Object method, Object lab, Object age, Object sex, Object weight,
                                 Object unit, Object umol, Object mgDl) {
        if (LAB.equals(method)) {
            BigDecimal clearance = positiveDecimal(lab);
            return clearance == null ? "" : classify(clearance.compareTo(BOUNDARY));
        }
        Clearance clearance = isSerum(method) ? serum(method, age, sex, weight, unit, umol, mgDl) : null;
        return clearance == null ? ""
                : classify(clearance.numerator.compareTo(BOUNDARY.multiply(clearance.denominator)));
    }

    public static String canonicalClearance(Object method, Object lab, Object age, Object sex, Object weight,
                                            Object unit, Object umol, Object mgDl) {
        BigDecimal value;
        if (LAB.equals(method)) {
            value = positiveDecimal(lab);
        } else {
            Clearance estimate = isSerum(method) ? serum(method, age, sex, weight, unit, umol, mgDl) : null;
            value = estimate == null ? null : estimate.numerator.divide(estimate.denominator, MathContext.DECIMAL128);
        }
        return value == null ? null : value.stripTrailingZeros().toPlainString();
    }

    private static String classify(int comparison) {
        return comparison < 0 ? "below_60" : "at_least_60";
    }

    private static Clearance serum(Object method, Object age, Object sex, Object weight,
                                   Object unit, Object umol, Object mgDl) {
        boolean micromoles = "umol_l".equals(unit);
        if (!micromoles && !"mg_dl".equals(unit)) {
            return null;
        }
        BigDecimal measured = positiveDecimal(micromoles ? umol : mgDl);
        String kilograms = String.valueOf(weight);
        String registeredSex = registeredSex(sex);
        String ageText = String.valueOf(age);
        if (measured == null || registeredSex.isEmpty() || !ageText.matches("[0-9]{1,3}")
                || PrEPScreeningWeightCriterion.evaluate(kilograms)
                == PrEPScreeningWeightCriterion.Result.UNAVAILABLE_OR_INVALID) {
            return null;
        }
        int years = Integer.parseInt(ageText);
        if (years >= 140) {
            return null;
        }

        BigDecimal numerator = BigDecimal.valueOf(140 - years).multiply(new BigDecimal(kilograms));
        return calculateClearance(method, registeredSex, micromoles, numerator, measured);
    }

    private static Clearance calculateClearance(Object method, String registeredSex, boolean micromoles,
                                                BigDecimal numerator, BigDecimal measured) {
        if (micromoles && SCREENING_SERUM.equals(method)) {
            BigDecimal factor = new BigDecimal(Constants.FEMALE.equals(registeredSex) ? "1.04" : "1.23");
            return new Clearance(numerator.multiply(factor), measured);
        }
        // Earlier serum specimens were verified using the 88.4 conversion.
        BigDecimal scaled = micromoles ? numerator.multiply(CONVERSION) : numerator;
        if (Constants.FEMALE.equals(registeredSex)) {
            scaled = scaled.multiply(FEMALE_FACTOR);
        }
        return new Clearance(scaled, BigDecimal.valueOf(72).multiply(measured));
    }

    private static BigDecimal positiveDecimal(Object value) {
        String text = String.valueOf(value);
        if (!DECIMAL.matcher(text).matches()) {
            return null;
        }
        BigDecimal decimal = new BigDecimal(text);
        return decimal.signum() > 0 ? decimal : null;
    }

    private static final class Clearance {
        private final BigDecimal numerator;
        private final BigDecimal denominator;

        private Clearance(BigDecimal numerator, BigDecimal denominator) {
            this.numerator = numerator;
            this.denominator = denominator;
        }
    }
}
