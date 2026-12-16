package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.app.Application;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.kvp.domain.VisitDetail;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPScreeningDiabetesTest {
    @Test
    public void usesStrictDecimalThresholdAndTriStateContext() {
        assertEquals(Boolean.TRUE, PrEPScreeningDiabetes.diabetesContext("screened", "12"));
        assertEquals(Boolean.TRUE, PrEPScreeningDiabetes.diabetesContext("screened", "11.1"));
        assertEquals(Boolean.TRUE, PrEPScreeningDiabetes.diabetesContext("screened", "11.01"));
        assertNull(PrEPScreeningDiabetes.diabetesContext("screened", "11.001"));
        assertNull(PrEPScreeningDiabetes.diabetesContext("screened", "11.0000000000000001"));
        assertEquals(Boolean.FALSE, PrEPScreeningDiabetes.diabetesContext("screened", 6));
        assertEquals(Boolean.FALSE, PrEPScreeningDiabetes.diabetesContext("screened", "11.0"));
        assertEquals(Boolean.TRUE, PrEPScreeningDiabetes.diabetesContext("already_has_diabetes", null));
        assertEquals(Boolean.TRUE, PrEPScreeningDiabetes.diabetesContext("already_has_diabetes", "6"));
        assertNull(PrEPScreeningDiabetes.diabetesContext("not_screened", "12"));
        assertNull(PrEPScreeningDiabetes.diabetesContext("screened", null));
        assertNull(PrEPScreeningDiabetes.diabetesContext("screened", ""));
        assertNull(PrEPScreeningDiabetes.diabetesContext("screened", "."));
        assertNull(PrEPScreeningDiabetes.diabetesContext("screened", "invalid"));
        assertNull(PrEPScreeningDiabetes.diabetesContext("treated", null));
    }

    @Test
    public void onlyClassifiesTheExactVerifiedReadingOutsideTheCurrentLimits() {
        assertEquals("positive", PrEPScreeningDiabetes.screenedResult("1200.0", "saved:1200.0"));
        assertEquals("", PrEPScreeningDiabetes.screenedResult("1200", "saved:1200.0"));
        assertEquals("", PrEPScreeningDiabetes.screenedResult("35.1", "saved:1200.0"));
        assertEquals("", PrEPScreeningDiabetes.screenedResult("0.5", "saved:1200.0"));
        assertEquals("absent", PrEPScreeningDiabetes.screenedResult("0.6", "saved:1200.0"));
        assertEquals("positive", PrEPScreeningDiabetes.screenedResult("35", "saved:1200.0"));
    }

    @Test
    public void distinguishesExactLegacyFromMissingDuplicateOrDisagreeingEvidence() throws Exception {
        JSONObject legacy = new JSONObject().put("formSubmissionField", "diabetes")
                .put("fieldCode", "diabetes").put("fieldType", "concept")
                .put("values", new JSONArray().put("not_treated"));
        JSONObject visit = new JSONObject().put("baseEntityId", "client").put("formSubmissionId", "submission")
                .put("eventType", PrEP_FOLLOWUP_VISIT).put("obs", new JSONArray().put(legacy));
        VisitDetail detail = detail("not_treated");
        detail.setVisitId("visit");
        detail.setVisitKey("diabetes");
        detail.setJsonDetails(legacy.toString());
        String json = visit.toString();
        assertEquals("legacy", hold(json, Collections.singletonList(detail)));
        assertEquals("unverified", hold(json, Collections.emptyList()));
        assertEquals("unverified", hold(json, Arrays.asList(detail, detail)));
        assertEquals("unverified", hold(visit.put("obs", new JSONArray().put(legacy).put(legacy)).toString(),
                Collections.singletonList(detail)));
        String withoutLegacy = visit.put("obs", new JSONArray()).toString();
        assertEquals("unverified", hold(withoutLegacy, Collections.singletonList(detail)));
        assertNull(hold(withoutLegacy, Collections.emptyList()));
        assertEquals("unverified", hold(visit.put("formSubmissionId", "other").toString(), Collections.emptyList()));
        detail.setDetails("treated");
        assertEquals("unverified", hold(json, Collections.singletonList(detail)));
        detail.setDetails("not_treated");
        detail.setJsonDetails(new JSONObject(legacy.toString()).put("fieldCode", "other").toString());
        assertEquals("unverified", hold(json, Collections.singletonList(detail)));
        detail.setJsonDetails(legacy.toString());
        detail.setVisitId("other");
        assertEquals("unverified", hold(json, Collections.singletonList(detail)));
    }

    @Test
    public void historyKeepsLegacyChoicesAndOmitsNewObservationsFromEdits() throws Exception {
        JSONObject legacy = stockForm();
        PrEPScreeningDiabetes.prepare(legacy, Collections.emptyMap(), false, null,
                "client", null, null, 1);
        JSONArray legacyFields = fields(legacy);
        assertNull(getFieldJSONObject(legacyFields, "diabetes_screening"));
        JSONArray options = getFieldJSONObject(legacyFields, "diabetes").getJSONArray("options");
        assertEquals("treated", options.getJSONObject(0).getString("openmrs_entity_id"));
        assertEquals("not_treated", options.getJSONObject(1).getString("openmrs_entity_id"));
        assertEquals("not_diabetic", options.getJSONObject(2).getString("openmrs_entity_id"));

        JSONObject retained = stockForm();
        for (String key : Arrays.asList(PrEPScreeningDiabetes.SCREENED_GLUCOSE, PrEPScreeningDiabetes.KNOWN_GLUCOSE)) {
            JSONObject reading = getFieldJSONObject(fields(retained), key);
            assertEquals(PrEPScreeningDiabetes.GLUCOSE, reading.getString("openmrs_entity_id"));
            assertEquals("concept", reading.getString("openmrs_entity"));
        }
        PrEPScreeningDiabetes.prepare(retained,
                Map.of("diabetes_screening", Collections.singletonList(detail("screened"))),
                false, null, "client", null, null, 1);
        JSONArray retainedFields = fields(retained);
        assertEquals("retained", retained.getJSONObject("global").getString("prep_diabetes_mode"));
        assertNull(getFieldJSONObject(retainedFields, "diabetes"));
        assertNull(getFieldJSONObject(retainedFields, "diabetes_screening"));
        assertNull(getFieldJSONObject(retainedFields, PrEPScreeningDiabetes.SCREENED_GLUCOSE));
        assertNull(getFieldJSONObject(retainedFields, PrEPScreeningDiabetes.KNOWN_GLUCOSE));
        assertNull(getFieldJSONObject(retainedFields, "diabetes_treatment"));
        assertNotNull(getFieldJSONObject(retainedFields, "hypertension_screening"));
    }

    private static String hold(String json, List<VisitDetail> details) throws Exception {
        return PrEPScreeningDiabetes.legacyHold(json, "client", "visit", "submission", details);
    }

    private static VisitDetail detail(String value) {
        VisitDetail detail = new VisitDetail();
        detail.setDetails(value);
        return detail;
    }

    private static JSONArray fields(JSONObject form) throws Exception {
        return form.getJSONObject("step1").getJSONArray("fields");
    }

    private static JSONObject stockForm() throws Exception {
        try (InputStream stream = RuntimeEnvironment.getApplication().getAssets().open("json.form/prep_screening.json");
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                bytes.write(buffer, 0, read);
            }
            return new JSONObject(bytes.toString(StandardCharsets.UTF_8.name()));
        }
    }
}
