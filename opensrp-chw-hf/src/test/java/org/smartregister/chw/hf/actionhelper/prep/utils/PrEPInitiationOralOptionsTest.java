package org.smartregister.chw.hf.actionhelper.prep.utils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

@RunWith(Parameterized.class)
public class PrEPInitiationOralOptionsTest {
    private static final String PREFERENCE = "prep_preferred_type";
    private static final String DRUG = "prep_drug_offered";
    private static final Path MAIN = Path.of("src", "main");
    private static final Pattern TRANSLATION = Pattern.compile("\"\\{\\{([^}]+)}}\"");

    private final String language;
    private final String oralLabel;
    private String localizedStock;

    public PrEPInitiationOralOptionsTest(String language, String oralLabel) {
        this.language = language;
        this.oralLabel = oralLabel;
    }

    @Parameterized.Parameters(name = "{0}")
    public static Object[][] locales() {
        return new Object[][] {{"en", "Oral PrEP (tablets)"}, {"sw", "PrEP ya Vidonge"}};
    }

    @Before
    public void loadStock() throws Exception {
        String stock = Files.readString(MAIN.resolve("assets/json.form/prep_initiation.json"));
        String suffix = "en".equals(language) ? "" : "_" + language;
        Properties labels = new Properties();
        try (Reader reader = Files.newBufferedReader(MAIN.resolve("resources/prep_initiation" + suffix + ".properties"))) {
            labels.load(reader);
        }
        localizedStock = TRANSLATION.matcher(stock).replaceAll(match -> {
            String label = labels.getProperty(match.group(1));
            assertNotNull(match.group(1), label);
            return Matcher.quoteReplacement(JSONObject.quote(label));
        });
    }

    @Test
    public void restrictionRemovesOnlyTheOralChoicesAndClearsTheirDraftValues() throws Exception {
        JSONObject form = preparedForm("oral_prep", "tdf_ftc");
        JSONObject expected = new JSONObject(form.toString());
        removeFirstChoice(expected, PREFERENCE, "oral_prep");
        removeFirstChoice(expected, DRUG, "tdf_ftc");

        PrEPInitiationOralOptions.apply(form, true);

        // Compare the full form, including retained option order, labels, metadata and allergy answers.
        assertEquals(expected.toString(), form.toString());
        PrEPInitiationOralOptions.apply(form, true);
        assertEquals(expected.toString(), form.toString());
    }

    @Test
    public void restrictionPreservesAllowedDraftValues() throws Exception {
        assertSelectionsSurvive("len_injection", "len");
        assertSelectionsSurvive("other", "other_drugs");
    }

    @Test
    public void restrictionClearsEachHiddenDraftValueIndependently() throws Exception {
        JSONObject oralPreference = preparedForm("oral_prep", "len");
        PrEPInitiationOralOptions.apply(oralPreference, true);
        assertFalse(field(oralPreference, PREFERENCE).has("value"));
        assertEquals("len", field(oralPreference, DRUG).getString("value"));

        JSONObject oralDrug = preparedForm("other", "tdf_ftc");
        PrEPInitiationOralOptions.apply(oralDrug, true);
        assertEquals("other", field(oralDrug, PREFERENCE).getString("value"));
        assertFalse(field(oralDrug, DRUG).has("value"));
    }

    @Test
    public void unrestrictedFormKeepsItsLocalizedChoicesAndDraftValues() throws Exception {
        JSONObject form = preparedForm("oral_prep", "tdf_ftc");
        String original = form.toString();

        PrEPInitiationOralOptions.apply(form, false);

        assertEquals(original, form.toString());
        assertEquals(oralLabel, field(form, PREFERENCE).getJSONArray("options").getJSONObject(0).getString("text"));
        assertEquals("TDF/FTC", field(form, DRUG).getJSONArray("options").getJSONObject(0).getString("text"));
    }

    @Test
    public void freshUnrestrictedFormRestoresChoicesAndLeavesStockAndHistoryIntact() throws Exception {
        JSONObject stock = new JSONObject(localizedStock);
        String stockSnapshot = stock.toString();
        JSONObject history = preparedForm("oral_prep", "tdf_ftc");
        String historySnapshot = history.toString();

        JSONObject restricted = new JSONObject(historySnapshot);
        PrEPInitiationOralOptions.apply(restricted, true);
        assertFalse(field(restricted, PREFERENCE).has("value"));
        assertFalse(field(restricted, DRUG).has("value"));

        JSONObject fresh = preparedForm("oral_prep", "tdf_ftc");
        PrEPInitiationOralOptions.apply(fresh, false);
        assertEquals(historySnapshot, fresh.toString());
        assertEquals(historySnapshot, history.toString());
        assertEquals(stockSnapshot, stock.toString());
    }

    private void assertSelectionsSurvive(String preference, String drug) throws JSONException {
        JSONObject form = preparedForm(preference, drug);
        PrEPInitiationOralOptions.apply(form, true);
        assertEquals(preference, field(form, PREFERENCE).getString("value"));
        assertEquals(drug, field(form, DRUG).getString("value"));
    }

    private JSONObject preparedForm(String preference, String drug) throws JSONException {
        JSONObject form = new JSONObject(localizedStock);
        field(form, PREFERENCE).put("value", preference);
        field(form, DRUG).put("value", drug);
        JSONObject allergies = field(form, "prep_allergy_medicines");
        allergies.getJSONArray("options").getJSONObject(0).put("value", true);
        allergies.put("value", new JSONArray().put("tdf_ftc"));
        return form;
    }

    private static void removeFirstChoice(JSONObject form, String key, String code) throws JSONException {
        JSONObject field = field(form, key);
        JSONArray options = field.getJSONArray("options");
        assertEquals(code, options.getJSONObject(0).getString("key"));
        options.remove(0);
        field.remove("value");
    }

    private static JSONObject field(JSONObject form, String key) throws JSONException {
        JSONArray fields = form.getJSONObject("step2").getJSONArray("fields");
        for (int i = 0; i < fields.length(); i++) {
            JSONObject field = fields.getJSONObject(i);
            if (key.equals(field.getString("key"))) {
                return field;
            }
        }
        throw new AssertionError("Missing Initiation field " + key);
    }
}
