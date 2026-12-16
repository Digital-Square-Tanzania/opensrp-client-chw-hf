package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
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
import java.util.Collections;
import java.util.List;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPScreeningHypertensionTest {
    @Test
    public void classifiesOnlyCompleteReadingsUsingStrictThresholds() {
        assertEquals("high", PrEPScreeningHypertension.screenedResult("150", "85"));
        assertEquals("high", PrEPScreeningHypertension.screenedResult(120, 91));
        assertEquals("normal", PrEPScreeningHypertension.screenedResult(140, 90));
        assertEquals("normal", PrEPScreeningHypertension.screenedResult("120", "80"));
        assertEquals("", PrEPScreeningHypertension.screenedResult("150", ""));
        assertEquals("", PrEPScreeningHypertension.screenedResult(null, "95"));
    }

    @Test
    public void legacyHistoryKeepsTheOriginalFieldAndAnswerCodes() throws Exception {
        JSONObject form = stockForm();
        PrEPScreeningHypertension.prepare(form, Collections.emptyMap(), false, null,
                "synthetic", null, null, 1);

        assertEquals("legacy", form.getJSONObject("global").getString("prep_hypertension_mode"));
        JSONArray fields = fields(form);
        assertNull(getFieldJSONObject(fields, "hypertension_screening"));
        JSONArray options = getFieldJSONObject(fields, "blood_pressure").getJSONArray("options");
        assertEquals("treated", options.getJSONObject(0).getString("openmrs_entity_id"));
        assertEquals("not_treated", options.getJSONObject(1).getString("openmrs_entity_id"));
        assertEquals("normal", options.getJSONObject(2).getString("openmrs_entity_id"));
    }

    @Test
    public void heldTransitionLeavesReadingsAndOtherScreeningInputsAvailable() throws Exception {
        JSONObject form = stockForm();
        Map<String, List<VisitDetail>> saved = Map.of(
                "hypertension_screening", detail("screened"),
                "hypertension_systolic", detail("150"),
                "hypertension_diastolic", detail("85"),
                "blood_pressure", detail("not_treated"));
        PrEPScreeningHypertension.prepare(form, saved, true, null, "synthetic", "visit", "submission", 1);

        assertEquals("unverified", form.getJSONObject("global").getString("prep_hypertension_evidence"));
        JSONArray fields = fields(form);
        assertNull(getFieldJSONObject(fields, "blood_pressure"));
        assertNotNull(getFieldJSONObject(fields, "hypertension_treatment"));
        assertEquals(5, getFieldJSONObject(fields, "hypertension_treatment_known").getJSONArray("options").length());
        assertNull(getFieldJSONObject(fields, "hypertension_unverified_treatment"));
        assertEquals("150", getFieldJSONObject(fields, "hypertension_systolic_screened").getString("value"));
        assertEquals("85", getFieldJSONObject(fields, "hypertension_diastolic_screened").getString("value"));
        assertNotNull(getFieldJSONObject(fields, "kidney_disease"));
        assertEquals("not_treated", saved.get("blood_pressure").get(0).getDetails());
    }

    @Test
    public void currentBloodPressureRequiresMatchingSelectedDetail() throws Exception {
        JSONObject observation = new JSONObject()
                .put("formSubmissionField", "blood_pressure")
                .put("fieldCode", "blood_pressure")
                .put("fieldType", "concept")
                .put("values", new JSONArray().put("not_treated"));
        JSONObject selected = new JSONObject()
                .put("baseEntityId", "synthetic")
                .put("formSubmissionId", "exact-submission")
                .put("eventType", "PrEP Follow-up Visit")
                .put("obs", new JSONArray().put(observation));
        VisitDetail detail = detail("not_treated").get(0);
        detail.setVisitKey("blood_pressure");
        detail.setVisitId("exact-visit");
        detail.setBaseEntityId("synthetic");
        detail.setJsonDetails(observation.toString());
        List<String> codes = List.of("treated", "not_treated", "normal");

        assertEquals("legacy", PrEPScreeningLegacyEvidence.inEvent(selected.toString(), "synthetic", "exact-visit",
                "exact-submission", List.of(detail), "blood_pressure", codes));
        assertEquals("unverified", PrEPScreeningLegacyEvidence.inEvent(selected.toString(), "synthetic", "exact-visit",
                "exact-submission", List.of(), "blood_pressure", codes));
        assertEquals("unverified", PrEPScreeningLegacyEvidence.inEvent(selected.toString(), "synthetic", "exact-visit",
                "exact-submission", List.of(detail, detail), "blood_pressure", codes));
        detail.setDetails("treated");
        assertEquals("unverified", PrEPScreeningLegacyEvidence.inEvent(selected.toString(), "synthetic", "exact-visit",
                "exact-submission", List.of(detail), "blood_pressure", codes));
        detail.setDetails("not_treated");
        detail.setBaseEntityId("different-synthetic-client");
        assertEquals("unverified", PrEPScreeningLegacyEvidence.inEvent(selected.toString(), "synthetic", "exact-visit",
                "exact-submission", List.of(detail), "blood_pressure", codes));
    }

    private static JSONArray fields(JSONObject form) throws Exception {
        return form.getJSONObject("step1").getJSONArray("fields");
    }

    private static List<VisitDetail> detail(String value) {
        VisitDetail detail = new VisitDetail();
        detail.setDetails(value);
        return Collections.singletonList(detail);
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
