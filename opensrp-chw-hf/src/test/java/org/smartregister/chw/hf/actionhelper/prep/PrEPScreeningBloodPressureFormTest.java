package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.assertRejected;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.openFromVisit;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.save;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.select;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.widget;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningPresentationTest.screening;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningPresentationTest.settle;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.app.Application;
import android.view.View;
import android.widget.EditText;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningDiabetes;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHypertension;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.kvp.domain.VisitDetail;

import java.util.List;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPScreeningBloodPressureFormTest {
    private static final String STATUS = "hypertension_screening";
    private static final String SYSTOLIC = "hypertension_systolic";
    private static final String DIASTOLIC = "hypertension_diastolic";

    @Test
    public void validatesInclusiveRangesOnBothPathsInEnglishAndKiswahili() throws Exception {
        for (String language : List.of("en", "sw")) {
            try (var controller = openFromVisit(screening(language))) {
                KvpJsonWizardFormActivity activity = controller.get();
                String systolicError = "sw".equals(language) ? "Weka kipimo cha systolic kati ya 60 na 260 mmHg"
                        : "Enter a systolic value between 60 and 260 mmHg";
                String diastolicError = "sw".equals(language) ? "Weka kipimo cha diastolic kati ya 40 na 200 mmHg"
                        : "Enter a diastolic value between 40 and 200 mmHg";
                for (String status : List.of("screened", "already_has_hypertension")) {
                    openBloodPressure(activity, status);
                    String branch = "screened".equals(status) ? "_screened" : "_known";
                    EditText systolic = reading(activity, SYSTOLIC + branch);
                    EditText diastolic = reading(activity, DIASTOLIC + branch);
                    enter(activity, diastolic, "40");
                    for (String invalid : List.of("-1", "59", "261", "900")) {
                        enter(activity, systolic, invalid);
                        assertEquals(systolicError, systolic.getError());
                        assertNull(diastolic.getError());
                        assertFalse(isHigh(activity));
                        assertRejected(activity, SYSTOLIC + branch, systolicError);
                    }
                    for (String valid : List.of("60", "260")) {
                        enter(activity, systolic, valid);
                        assertNull(systolic.getError());
                    }
                    for (String invalid : List.of("-1", "39", "201", "900")) {
                        enter(activity, diastolic, invalid);
                        assertEquals(diastolicError, diastolic.getError());
                        assertNull(systolic.getError());
                        assertFalse(isHigh(activity));
                        assertRejected(activity, DIASTOLIC + branch, diastolicError);
                    }
                    for (String valid : List.of("40", "200")) {
                        enter(activity, diastolic, valid);
                        assertNull(diastolic.getError());
                    }
                }
            }
        }
    }

    @Test
    public void showsOrderErrorOnDiastolicInEnglishAndKiswahili() throws Exception {
        for (String language : List.of("en", "sw")) {
            try (var controller = openFromVisit(screening(language))) {
                KvpJsonWizardFormActivity activity = controller.get();
                for (String status : List.of("screened", "already_has_hypertension")) {
                    openBloodPressure(activity, status);
                    boolean screened = "screened".equals(status);
                    String branch = screened ? "_screened" : "_known";
                    EditText systolic = reading(activity, SYSTOLIC + branch);
                    EditText diastolic = reading(activity, DIASTOLIC + branch);
                    enter(activity, diastolic, "120");
                    assertNull(diastolic.getError());
                    assertFalse(isHigh(activity));
                    enter(activity, systolic, "80");
                    assertEquals(pairError(language), diastolic.getError());
                    assertNull(systolic.getError());
                    assertFalse(isHigh(activity));
                    assertRejected(activity, DIASTOLIC + branch, pairError(language));

                    enter(activity, systolic, "120");
                    assertNull(diastolic.getError());
                    assertEquals(screened, isHigh(activity));
                    enter(activity, diastolic, "80");
                    assertNull(diastolic.getError());
                    assertFalse(isHigh(activity));
                    enter(activity, systolic, "140");
                    enter(activity, diastolic, "90");
                    assertFalse(isHigh(activity));
                    enter(activity, systolic, "141");
                    assertEquals(screened, isHigh(activity));
                    enter(activity, systolic, "140");
                    enter(activity, diastolic, "91");
                    assertEquals(screened, isHigh(activity));
                    enter(activity, systolic, "");
                    assertNull(diastolic.getError());
                    assertFalse(isHigh(activity));
                }
            }
        }
    }

    @Test
    public void blocksIncompleteAndInvertedScreenedReadingsThenReturnsAndReopensCorrectedCodes() throws Exception {
        for (String language : List.of("en", "sw")) {
            JSONObject form = screening(language);
            form.getJSONObject("global").put("prep_hiv_first_test_required", false)
                    .put("prep_crcl_serum_screening", true)
                    .put("prep_crcl_reuse_enabled", true);
            PrEPOtherServicesActionHelper.removeStiFields(form);
            PrEPScreeningDiabetes.prepare(form, Map.of(), true, null, "synthetic", null, null, 1);
            PrEPScreeningHypertension.prepare(form, Map.of(), true, null, "synthetic", null, null, 1);
            JSONObject saved;
            try (var controller = openFromVisit(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                select(activity, "prep_hiv_testing", "not_tested");
                openBloodPressure(activity, "screened");
                enter(activity, widget(activity, EditText.class, "client_weight", null), "65");
                select(activity, "acute_hiv", "no");
                select(activity, "prep_known_kidney_disease", "no");
                settle(activity);
                select(activity, "nephrotoxic_drugs", "no");
                select(activity, "tested_crcl", "no");
                settle(activity);

                EditText systolic = reading(activity, SYSTOLIC + "_screened");
                EditText diastolic = reading(activity, DIASTOLIC + "_screened");
                enter(activity, systolic, "80");
                assertRejected(activity, DIASTOLIC + "_screened", "sw".equals(language)
                        ? "Weka kipimo cha shinikizo la damu" : "Enter the blood pressure reading");
                enter(activity, diastolic, "120");
                assertRejected(activity, DIASTOLIC + "_screened", pairError(language));
                enter(activity, systolic, "120");
                enter(activity, diastolic, "80");
                saved = save(activity);
                assertEquals("screened", value(saved, STATUS));
                assertEquals("120", value(saved, SYSTOLIC));
                assertEquals("80", value(saved, DIASTOLIC));
            }
            JSONObject restored = screening(language);
            getFieldJSONObject(restored.getJSONObject("step1").getJSONArray("fields"), "diabetes_screening")
                    .put("value", value(saved, "diabetes_screening"));
            PrEPScreeningDiabetes.prepare(restored, Map.of(
                    "diabetes_screening", detail(value(saved, "diabetes_screening"))),
                    true, null, "synthetic", null, null, 1);
            getFieldJSONObject(restored.getJSONObject("step1").getJSONArray("fields"), STATUS)
                    .put("value", value(saved, STATUS));
            PrEPScreeningHypertension.prepare(restored, Map.of(
                    STATUS, detail(value(saved, STATUS)), SYSTOLIC, detail(value(saved, SYSTOLIC)),
                    DIASTOLIC, detail(value(saved, DIASTOLIC))), true, null, "synthetic", null, null, 1);
            try (var controller = openFromVisit(restored)) {
                KvpJsonWizardFormActivity activity = controller.get();
                settle(activity);
                assertEquals("screened", value(activity.getmJSONObject(), STATUS));
                assertEquals("restored systolic", "120", reading(activity, SYSTOLIC + "_screened").getText().toString());
                assertEquals("restored diastolic", "80", reading(activity, DIASTOLIC + "_screened").getText().toString());
            }
        }
    }

    private static boolean isHigh(KvpJsonWizardFormActivity activity) {
        return widget(activity, View.class, "hypertension_high", null).isShown();
    }

    private static String value(JSONObject form, String key) throws Exception {
        return getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), key).getString("value");
    }

    private static String pairError(String language) {
        return "sw".equals(language) ? "Kipimo cha diastolic hakiwezi kuwa kikubwa kuliko systolic."
                : "Diastolic BP cannot be greater than systolic BP value.";
    }

    private static List<VisitDetail> detail(String value) {
        VisitDetail detail = new VisitDetail();
        detail.setDetails(value);
        return List.of(detail);
    }

    private static void openBloodPressure(KvpJsonWizardFormActivity activity, String status) throws Exception {
        select(activity, "diabetes_screening", "not_screened");
        settle(activity);
        select(activity, STATUS, status);
        settle(activity);
    }

    private static EditText reading(KvpJsonWizardFormActivity activity, String key) {
        EditText result = widget(activity, EditText.class, key, null);
        assertTrue(key, result.isShown() && result.isEnabled());
        assertNotNull(result.getHint());
        assertEquals(0, ((com.rengwuxian.materialedittext.MaterialEditText) result).getMaxCharacters());
        assertTrue(result.getHint().toString().contains("mmHg"));
        return result;
    }

    private static void enter(KvpJsonWizardFormActivity activity, EditText input, String value) throws Exception {
        input.setText(value);
        settle(activity);
        assertEquals(value, input.getText().toString());
    }
}
