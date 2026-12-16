package org.smartregister.chw.hf.resources;

import static org.junit.Assert.assertEquals;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.ResourceBundle;

public class PrEPRegistrationWordingTest {
    private static final String FIELD = "is_the_client_breast_feeding";
    private static final String LABEL_KEY = "prep_registration_breastfeeding";

    @Test
    public void englishBreastfeedingQuestionMatchesMarp() throws Exception {
        assertQuestion(Locale.ENGLISH, "Is the client breastfeeding?");
    }

    @Test
    public void kiswahiliBreastfeedingQuestionMatchesMarp() throws Exception {
        assertQuestion(Locale.forLanguageTag("sw"), "Je, mteja ananyonyesha?");
    }

    private static void assertQuestion(Locale locale, String expected) throws Exception {
        JSONObject form = new JSONObject(Files.readString(
                Path.of("src", "main", "assets", "json.form", "prep_registration.json")));
        assertEquals("prep_registration", form.getString("properties_file_name"));
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        for (int index = 0; index < fields.length(); index++) {
            JSONObject field = fields.getJSONObject(index);
            if (FIELD.equals(field.getString("key"))) {
                assertEquals("{{" + LABEL_KEY + "}}", field.getString("label"));
                assertEquals(FIELD, field.getString("openmrs_entity_id"));
                JSONArray options = field.getJSONArray("options");
                assertEquals(2, options.length());
                assertAnswerCode(options.getJSONObject(0), "yes");
                assertAnswerCode(options.getJSONObject(1), "no");
                assertEquals(expected, ResourceBundle.getBundle(form.getString("properties_file_name"), locale)
                        .getString(LABEL_KEY));
                assertEquals(expected, ResourceBundle.getBundle("marp_screening", locale)
                        .getString("is_breastfeeding_label"));
                return;
            }
        }
        throw new AssertionError("Missing PrEP registration field " + FIELD);
    }

    private static void assertAnswerCode(JSONObject option, String code) throws JSONException {
        assertEquals(code, option.getString("key"));
        assertEquals(code, option.getString("openmrs_entity_id"));
    }
}
