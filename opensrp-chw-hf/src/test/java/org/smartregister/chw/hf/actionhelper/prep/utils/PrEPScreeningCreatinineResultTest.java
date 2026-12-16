package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

public class PrEPScreeningCreatinineResultTest {

    @Test
    public void writtenExampleAndEquivalentUnits() {
        assertEquals("87&#46;66", estimate("28", "female", "60", "umol_l", "80", "").get("value"));
        // 88.4 µmol/L = 1 mg/dL.
        assertEquals(estimate("28", "female", "60", "umol_l", "88.4", "12"),
                estimate("28", "female", "60", "mg_dl", "12", "1"));
        assertEquals("103&#46;13", estimate("28", "male", "60", "umol_l", "80", "").get("value"));
    }

    @Test
    public void comparesActiveValuesBeforeRounding() {
        assertEquals("below_60", serumOutcome("59.999", "mg_dl", "", "1"));
        assertEquals("at_least_60", serumOutcome("60", "mg_dl", "", "1"));
        assertEquals("at_least_60", serumOutcome("60.001", "umol_l", "88.4", ""));
        assertEquals("&lt;60", estimate("68", "male", "59.999", "mg_dl", "", "1").get("value"));
        assertEquals("below_60", labOutcome("59.999"));
        assertEquals("at_least_60", labOutcome("60"));
        assertEquals("at_least_60", labOutcome("60.001"));
    }

    @Test
    public void screeningPrecisionDoesNotChangeTheExactOutcome() {
        assertScreeningDisplay("59.994", "59&#46;99", "below_60");
        assertScreeningDisplay("59.995", "&lt;60", "below_60");
        assertScreeningDisplay("59.999", "&lt;60", "below_60");
        assertScreeningDisplay("60", "60&#46;00", "at_least_60");
        assertScreeningDisplay("60.001", "60&#46;00", "at_least_60");
    }

    private static void assertScreeningDisplay(String weight, String display, String outcome) {
        // At age 68 with serum creatinine 1 mg/dL, the numerical CrCl equals the weight.
        String method = PrEPScreeningCreatinineResult.SCREENING_SERUM;
        assertEquals(display, PrEPScreeningCreatinineResult.serumEstimate(
                method, "68", "Male", weight, "mg_dl", "", "1").get("value"));
        assertEquals(weight, PrEPScreeningCreatinineResult.canonicalClearance(
                method, null, "68", "Male", weight, "mg_dl", "", "1"));
        assertEquals(outcome, PrEPScreeningCreatinineResult.outcome(
                method, null, "68", "Male", weight, "mg_dl", "", "1"));
    }

    @Test
    public void rejectsMissingAndUnusableInputs() {
        for (String invalid : new String[]{"", ".", "0", "-1", "NaN", "Infinity", "1e3", "a", "1,5"}) {
            assertEquals("", serumOutcome("60", "umol_l", invalid, "1"));
            assertEquals("", labOutcome(invalid));
        }
        for (String weight : new String[]{"", "0", "9.999", "300.001", "invalid"}) {
            assertEquals("", serumOutcome(weight, "mg_dl", "", "1"));
        }
        assertEquals("", serumOutcome("60", "", "80", "1"));
        assertEquals("", serumOutcome("60", "wrong_unit", "80", "1"));
        assertTrue(estimate("", "female", "60", "mg_dl", "", "1").isEmpty());
        assertTrue(estimate("140", "female", "60", "mg_dl", "", "1").isEmpty());
        assertTrue(estimate("28", "", "60", "mg_dl", "", "1").isEmpty());
        assertTrue(estimate("28", "unknown", "60", "mg_dl", "", "1").isEmpty());
    }

    @Test
    public void onlyActiveEvidenceContributes() {
        assertEquals("below_60", labOutcome("45"));
        assertEquals("", PrEPScreeningCreatinineResult.outcome("", "45", "68", "male",
                "60", "mg_dl", "80", "1"));
        assertEquals("", serumOutcome("60", "mg_dl", "80", ""));
        assertEquals("", serumOutcome("60", "umol_l", "", "1"));
        assertEquals("below_60", serumOutcome("60", "mg_dl", "1", "2"));
    }

    @Test
    public void preparesDirectLabEntryAndRetainsWeightValidation() throws Exception {
        JSONObject form = screening();
        JSONObject weight = field(form, "client_weight");
        String required = weight.getJSONObject("v_required").toString();
        String min = weight.getJSONObject("v_min").toString();
        String max = weight.getJSONObject("v_max").toString();

        PrEPScreeningCreatinineResult.prepare(form, true);
        assertEquals("lab", form.getJSONObject("global").getString("prep_crcl_entry_method"));
        assertNull(field(form, "crcl_results"));
        assertNull(field(form, "prep_crcl_method"));
        assertFalse(field(form, "prep_crcl_lab_ml_min").has("value"));
        assertFalse(weight.has("edit_type"));
        assertEquals("true", weight.getJSONObject("v_numeric").getString("value"));
        assertEquals(required, weight.getJSONObject("v_required").toString());
        assertEquals(min, weight.getJSONObject("v_min").toString());
        assertEquals(max, weight.getJSONObject("v_max").toString());
        assertTrue(field(form, "tested_crcl").getJSONObject("v_required").getBoolean("value"));
    }

    @Test
    public void legacyAnswerAndUnrelatedPreparationKeepCategoricalPath() throws Exception {
        for (String answer : new String[]{"greater_than_60", "less_than_60"}) {
            JSONObject form = screening();
            field(form, "crcl_results").put("value", answer);
            PrEPScreeningCreatinineResult.prepare(form, true);
            assertFalse(form.getJSONObject("global").getBoolean("prep_crcl_numeric"));
            assertEquals(answer, field(form, "crcl_results").getString("value"));
            assertNull(field(form, "prep_crcl_method"));
            assertEquals("number", field(form, "client_weight").getString("edit_type"));
        }
        JSONObject form = screening();
        PrEPScreeningCreatinineResult.prepare(form, false);
        assertNull(field(form, "prep_crcl_method"));
        assertEquals(2, field(form, "crcl_results").getJSONArray("options").length());
    }

    private static Map<String, String> estimate(String age, String sex, String weight,
                                                String unit, String umol, String mgDl) {
        return PrEPScreeningCreatinineResult.serumEstimate(age, sex, weight, unit, umol, mgDl);
    }

    private static String serumOutcome(String weight, String unit, String umol, String mgDl) {
        return PrEPScreeningCreatinineResult.outcome("serum", "45", "68", "male", weight, unit, umol, mgDl);
    }

    private static String labOutcome(String reading) {
        return PrEPScreeningCreatinineResult.outcome("lab", reading, null, null, null, null, null, null);
    }

    private static JSONObject screening() throws Exception {
        Path relative = Paths.get("src/main/assets/json.form/prep_screening.json");
        Path path = Files.isRegularFile(relative) ? relative : Paths.get("opensrp-chw-hf").resolve(relative);
        return new JSONObject(new String(Files.readAllBytes(path), StandardCharsets.UTF_8));
    }

    private static JSONObject field(JSONObject form, String key) throws Exception {
        return getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), key);
    }
}
