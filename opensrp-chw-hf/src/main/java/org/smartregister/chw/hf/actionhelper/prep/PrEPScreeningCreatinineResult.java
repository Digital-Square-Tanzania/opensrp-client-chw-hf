package org.smartregister.chw.hf.actionhelper.prep;

import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.database.Cursor;

import org.joda.time.LocalDate;
import org.joda.time.Years;
import org.joda.time.format.ISODateTimeFormat;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.Constants;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.Map;
import java.util.regex.Pattern;

import timber.log.Timber;

public final class PrEPScreeningCreatinineResult {
    private static final BigDecimal BOUNDARY = BigDecimal.valueOf(60);
    private static final BigDecimal CONVERSION = new BigDecimal("88.4");
    private static final BigDecimal FEMALE_FACTOR = new BigDecimal("0.85");
    private static final Pattern DECIMAL = Pattern.compile("[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+");
    private static final String PREFIX = "prep_crcl_";
    private static final String LEGACY_RESULT = "crcl_results";
    private static final String SERUM = "serum";
    private static final String LAB = "lab";

    private PrEPScreeningCreatinineResult() {
    }

    static void prepare(JSONObject form, boolean ordinary, VisitRepository visits, String clientId,
                        LocalDate clinicDay) throws JSONException {
        form.getJSONObject("global").put(PREFIX + "ordinary", ordinary);
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        JSONObject legacyResult = getFieldJSONObject(fields, LEGACY_RESULT);
        boolean numeric = ordinary && (legacyResult == null || legacyResult.optString("value").isEmpty());
        String birthDate = null;
        String sex = null;
        if (numeric) {
            final String query = "SELECT m.dob, m.gender FROM ec_family_member m JOIN ec_prep_register r"
                    + " ON r.base_entity_id = m.base_entity_id WHERE m.base_entity_id = ?";
            try (Cursor cursor = visits.getReadableDatabase().rawQuery(query, new String[]{clientId})) {
                if (cursor.moveToFirst()) {
                    String registeredBirthDate = cursor.getString(0);
                    String registeredSex = cursor.getString(1);
                    if (!cursor.moveToNext()) {
                        birthDate = registeredBirthDate;
                        sex = registeredSex;
                    }
                }
            } catch (RuntimeException e) {
                Timber.w("Could not verify PrEP registration inputs (%s)", e.getClass().getSimpleName());
            }
        }
        prepareWithRegistration(form, numeric, birthDate, sex, clinicDay);
    }

    static void prepareWithRegistration(JSONObject form, boolean numeric, String birthDate, String sex,
                                        LocalDate clinicDay)
            throws JSONException {
        JSONObject global = form.getJSONObject("global");
        global.put(PREFIX + "numeric", numeric);
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        if (!numeric) {
            for (int i = fields.length() - 1; i >= 0; i--) {
                if (fields.getJSONObject(i).getString("key").startsWith(PREFIX)) {
                    fields.remove(i);
                }
            }
            return;
        }

        String age = registeredAge(birthDate, clinicDay);
        String registeredSex = registeredSex(sex);
        global.put(PREFIX + "age", age);
        global.put(PREFIX + "sex", registeredSex);
        // The stock writer preserves fields omitted from the prepared card.
        for (int i = 0; i < fields.length(); i++) {
            if (LEGACY_RESULT.equals(fields.getJSONObject(i).getString("key"))) {
                fields.remove(i);
                break;
            }
        }
        if (age.isEmpty() || registeredSex.isEmpty()) {
            JSONObject method = getFieldJSONObject(fields, PREFIX + "method");
            JSONArray options = method.getJSONArray("options");
            for (int i = options.length() - 1; i >= 0; i--) {
                if (SERUM.equals(options.getJSONObject(i).getString("key"))) {
                    options.remove(i);
                }
            }
        }

        // v_numeric already supplies the decimal keyboard and validators. edit_type=number
        // also makes Native Form round the fact before the calculation receives it.
        getFieldJSONObject(fields, PrEPScreeningWeightCriterion.FIELD).remove("edit_type");
    }

    private static String registeredAge(String birthDate, LocalDate clinicDay) {
        if (birthDate == null || clinicDay == null || !birthDate.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}(?:T.*)?")) {
            return "";
        }
        try {
            LocalDate birth = ISODateTimeFormat.dateOptionalTimeParser().withOffsetParsed()
                    .parseDateTime(birthDate).toLocalDate();
            if (!birth.isAfter(clinicDay)) {
                int age = Years.yearsBetween(birth, clinicDay).getYears();
                return age < 140 ? Integer.toString(age) : "";
            }
        } catch (IllegalArgumentException e) {
            return "";
        }
        return "";
    }

    private static String registeredSex(Object sex) {
        if (Constants.FEMALE.equalsIgnoreCase(String.valueOf(sex))) {
            return Constants.FEMALE;
        }
        return Constants.MALE.equalsIgnoreCase(String.valueOf(sex)) ? Constants.MALE : "";
    }

    public static Map<String, String> serumEstimate(Object age, Object sex, Object weight, Object unit,
                                                    Object umol, Object mgDl) {
        Clearance clearance = serum(age, sex, weight, unit, umol, mgDl);
        if (clearance == null) {
            return Collections.emptyMap();
        }
        String display = clearance.numerator.divide(clearance.denominator, 2, RoundingMode.HALF_UP).toPlainString();
        // Native Form truncates interpolated template values at ".0". It renders HTML entities.
        return Collections.singletonMap("value", display.replace(".", "&#46;"));
    }

    public static String outcome(Object method, Object lab, Object age, Object sex, Object weight,
                                 Object unit, Object umol, Object mgDl) {
        if (LAB.equals(method)) {
            BigDecimal clearance = positiveDecimal(lab);
            return clearance == null ? "" : classify(clearance.compareTo(BOUNDARY));
        }
        Clearance clearance = SERUM.equals(method) ? serum(age, sex, weight, unit, umol, mgDl) : null;
        return clearance == null ? ""
                : classify(clearance.numerator.compareTo(BOUNDARY.multiply(clearance.denominator)));
    }

    public static String canonicalClearance(Object method, Object lab, Object age, Object sex, Object weight,
                                            Object unit, Object umol, Object mgDl) {
        BigDecimal value;
        if (LAB.equals(method)) {
            value = positiveDecimal(lab);
        } else {
            Clearance estimate = SERUM.equals(method) ? serum(age, sex, weight, unit, umol, mgDl) : null;
            value = estimate == null ? null : estimate.numerator.divide(estimate.denominator, MathContext.DECIMAL128);
        }
        return value == null ? null : value.stripTrailingZeros().toPlainString();
    }

    private static String classify(int comparison) {
        return comparison < 0 ? "below_60" : "at_least_60";
    }

    private static Clearance serum(Object age, Object sex, Object weight, Object unit, Object umol, Object mgDl) {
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

        // For µmol/L, multiply the numerator by 88.4 instead of rounding an intermediate quotient.
        BigDecimal numerator = BigDecimal.valueOf(140 - years).multiply(new BigDecimal(kilograms));
        if (micromoles) {
            numerator = numerator.multiply(CONVERSION);
        }
        if (Constants.FEMALE.equals(registeredSex)) {
            numerator = numerator.multiply(FEMALE_FACTOR);
        }
        return new Clearance(numerator, BigDecimal.valueOf(72).multiply(measured));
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
