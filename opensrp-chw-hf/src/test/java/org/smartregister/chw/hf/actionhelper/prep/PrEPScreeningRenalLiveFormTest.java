package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.assertRejected;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.open;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.select;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.widget;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.app.Application;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowLooper;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPScreeningRenalLiveFormTest {
    private static final String BELOW = "prep_crcl_below_60";
    private static final String NORMAL = "prep_crcl_at_least_60";
    private static final String LAB = "prep_crcl_lab_ml_min";

    @Test
    public void ordinaryVisitNeverDefaultsCollectionDayAndStillClearsStaleLegacyDate() throws Exception {
        for (String language : Arrays.asList("en", "sw")) {
            JSONObject current = screening(language);
            current.getJSONObject("global").put("prep_crcl_ordinary", true);
            JSONObject savedNotScreened;
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(current)) {
                KvpJsonWizardFormActivity activity = controller.get();
                openAvailableResult(activity);
                settle(activity);
                assertEquals("", testDate(activity));
                JSONObject collection = getFieldJSONObject(activity.getmJSONObject().getJSONObject("step1")
                        .getJSONArray("fields"), "prep_crcl_collection_day");
                assertFalse(collection.has("calculation"));
                assertEquals("", collection.optString("value"));

                select(activity, "crcl_result_given", "no");
                settle(activity);
                assertEquals("", testDate(activity));
                select(activity, "tested_crcl", "no");
                settle(activity);
                assertEquals(language + " explicit Not Screened", "", testDate(activity));
                savedNotScreened = new JSONObject(activity.getmJSONObject().toString());
                testDateField(savedNotScreened).put("value", "19-11-2026");

                select(activity, "tested_crcl", "yes");
                settle(activity);
                assertEquals("", testDate(activity));
            }
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(savedNotScreened)) {
                KvpJsonWizardFormActivity activity = controller.get();
                settle(activity);
                assertEquals(language + " stale Not Screened reload", "", testDate(activity));
            }

            JSONObject historical = screening(language);
            historical.getJSONObject("global").put("prep_crcl_ordinary", false);
            testDateField(historical).put("value", "19-11-2026");
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(historical)) {
                KvpJsonWizardFormActivity activity = controller.get();
                select(activity, "diabetes_screening", "not_screened");
                select(activity, "hypertension_screening", "not_screened");
                select(activity, "kidney_disease", "no_disease");
                select(activity, "nephrotoxic_drugs", "no");
                select(activity, "tested_crcl", "no");
                settle(activity);
                assertEquals("19-11-2026", testDate(activity));
            }
        }
    }

    private static String testDate(KvpJsonWizardFormActivity activity) throws Exception {
        return testDateField(activity.getmJSONObject()).optString("value");
    }

    private static JSONObject testDateField(JSONObject form) throws Exception {
        return getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), "crcl_test_date");
    }

    @Test
    public void rejectedRenalEditsClearVisibleResultsAndValidEditsRestoreThem() throws Exception {
        for (String language : Arrays.asList("en", "sw")) {
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(screening(language))) {
                KvpJsonWizardFormActivity activity = controller.get();
                openAvailableResult(activity);
                settle(activity);
                assertEquals("", input(activity, LAB).getText().toString());
                assertEquals("sw".equals(language) ? "Majibu ya Creatinine Clearance (mL/min) *"
                        : "Creatinine clearance result (mL/min) *", input(activity, LAB).getHint().toString());
                enter(activity, LAB, "59.999");
                enter(activity, "client_weight", "");
                assertTrue(note(activity, BELOW).isShown());
                enter(activity, LAB, "0");
                assertNoResult(activity);
                assertEquals("0", input(activity, LAB).getText().toString());
                enter(activity, LAB, "60");
                assertTrue(note(activity, NORMAL).isShown());
                enter(activity, LAB, "");
                assertNoResult(activity);
                enter(activity, LAB, "60.001");
                assertTrue(note(activity, NORMAL).isShown());
                select(activity, "crcl_result_given", "no");
                settle(activity);
                assertFalse(input(activity, LAB).isShown());
                assertNoResult(activity);
                select(activity, "crcl_result_given", "yes");
                settle(activity);
                assertEquals("", input(activity, LAB).getText().toString());
                assertNoResult(activity);
            }
        }
    }

    @Test
    public void issue346ChangesClearanceWithWeightUnitAndResult() throws Exception {
        JSONObject form = screening("en");
        form.getJSONObject("global").put("prep_crcl_serum_screening", true)
                .put("prep_crcl_entry_method", "serum_cg").put("prep_crcl_age", "28").put("prep_crcl_sex", "Female");
        try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
            KvpJsonWizardFormActivity activity = controller.get();
            enter(activity, "client_weight", "61");
            select(activity, "prep_known_kidney_disease", "no");
            assertFalse(note(activity, "prep_known_kidney_check").isShown());
            select(activity, "nephrotoxic_drugs", "no");
            select(activity, "tested_crcl", "yes");
            select(activity, "crcl_result_given", "yes");
            select(activity, "prep_crcl_serum_unit", "umol_l");
            enter(activity, "prep_crcl_serum_umol_l", "150");
            assertTrue(note(activity, "prep_crcl_estimated").getText().toString().contains("47.37 mL/min"));
            enter(activity, "client_weight", "62");
            assertTrue(note(activity, "prep_crcl_estimated").getText().toString().contains("48.15 mL/min"));
            enter(activity, "client_weight", "61");
            select(activity, "prep_crcl_serum_unit", "mg_dl");
            settle(activity);
            assertFalse(note(activity, "prep_crcl_estimated").isShown());
            enter(activity, "prep_crcl_serum_mg_dl", "1.7");
            assertTrue(note(activity, "prep_crcl_estimated").getText().toString().contains("47.44 mL/min"));
        }
    }

    @Test
    public void issue347ValidatesBothUnitsAndRechecksTheTypedNumberOnSwitch() throws Exception {
        for (String language : Arrays.asList("en", "sw")) {
            JSONObject form = screening(language);
            form.getJSONObject("global").put("prep_crcl_serum_screening", true)
                    .put("prep_crcl_entry_method", "serum_cg").put("prep_crcl_age", "28").put("prep_crcl_sex", "Female");
            String umolError = "sw".equals(language) ? "Weka majibu ya creatinine kati ya 27 na 2000 µmol/L"
                    : "Enter a creatinine result between 27 and 2000 µmol/L";
            String mgError = "sw".equals(language) ? "Weka majibu ya creatinine kati ya 0.3 na 22.6 mg/dL"
                    : "Enter a creatinine result between 0.3 and 22.6 mg/dL";
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                enter(activity, "client_weight", "61");
                select(activity, "prep_known_kidney_disease", "no");
                select(activity, "nephrotoxic_drugs", "no");
                select(activity, "tested_crcl", "yes");
                select(activity, "crcl_result_given", "yes");
                assertFalse(input(activity, LAB).isShown());
                select(activity, "prep_crcl_serum_unit", "umol_l");
                String umol = "prep_crcl_serum_umol_l";
                String mg = "prep_crcl_serum_mg_dl";
                TextView estimate = note(activity, "prep_crcl_estimated");

                for (String raw : Arrays.asList("27", "27.001", "2000.0", "2000")) {
                    enter(activity, umol, raw);
                    assertTrue(raw, estimate.isShown());
                }
                for (String raw : Arrays.asList("21", "26", "26.999", "2001", "2000.001")) {
                    enter(activity, umol, raw);
                    assertFalse(raw, estimate.isShown());
                    assertEquals(umolError, input(activity, umol).getError().toString());
                    assertRejected(activity, umol, umolError);
                }
                enter(activity, umol, "150");
                assertTrue(estimate.getText().toString().contains("47.37 mL/min"));
                select(activity, "prep_crcl_serum_unit", "mg_dl");
                settle(activity);
                assertFalse(input(activity, umol).isShown());
                assertFalse(estimate.isShown());
                assertEquals("150", input(activity, mg).getText().toString());
                assertEquals(mgError, input(activity, mg).getError().toString());
                assertRejected(activity, mg, mgError);
                for (String raw : Arrays.asList("0.3", ".3001", "22.5999", "22.6")) {
                    enter(activity, mg, raw);
                    assertTrue(raw, estimate.isShown());
                }
                for (String raw : Arrays.asList("0.2", ".2999", "23", "22.6001")) {
                    enter(activity, mg, raw);
                    assertFalse(raw, estimate.isShown());
                    assertEquals(mgError, input(activity, mg).getError().toString());
                    assertRejected(activity, mg, mgError);
                }
                enter(activity, mg, "1.7");
                assertTrue(estimate.isShown());
                assertTrue(estimate.getText().toString().contains("47.44 mL/min"));
                enter(activity, mg, "");
                assertFalse(estimate.isShown());
            }
        }
    }

    private static JSONObject screening(String language) throws Exception {
        RuntimeEnvironment.setQualifiers(language);
        Application app = RuntimeEnvironment.getApplication();
        PreferenceManager.getDefaultSharedPreferences(app).edit().putString("locale", language).commit();
        try (InputStream asset = app.getAssets().open("json.form/prep_screening.json")) {
            JSONObject form = new JSONObject(NativeFormLangUtils.getTranslatedString(
                    new String(asset.readAllBytes(), StandardCharsets.UTF_8), app));
            form.getJSONObject("global").put("should_record_crcl_tests", true);
            PrEPScreeningCreatinineResult.prepare(form, true);
            return form;
        }
    }

    private static void openAvailableResult(KvpJsonWizardFormActivity activity) {
        select(activity, "diabetes_screening", "not_screened");
        select(activity, "hypertension_screening", "not_screened");
        select(activity, "kidney_disease", "no_disease");
        select(activity, "nephrotoxic_drugs", "no");
        select(activity, "tested_crcl", "yes");
        select(activity, "crcl_result_given", "yes");
    }

    private static void enter(KvpJsonWizardFormActivity activity, String key, String value) throws Exception {
        EditText edit = input(activity, key);
        assertTrue(edit.isShown() && edit.isEnabled());
        edit.setText(value);
        settle(activity);
    }

    private static void settle(KvpJsonWizardFormActivity activity) throws Exception {
        for (int i = 0; i < 2; i++) {
            CountDownLatch queued = new CountDownLatch(1);
            activity.getAppExecutors().diskIO().execute(queued::countDown);
            assertTrue(queued.await(5, TimeUnit.SECONDS));
            Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
        }
    }

    private static EditText input(KvpJsonWizardFormActivity activity, String key) {
        return widget(activity, EditText.class, key, null);
    }

    private static TextView note(KvpJsonWizardFormActivity activity, String key) {
        View row = widget(activity, View.class, key, null);
        return row.findViewById(R.id.toaster_notes_text);
    }

    private static void assertNoResult(KvpJsonWizardFormActivity activity) {
        assertFalse(note(activity, BELOW).isShown());
        assertFalse(note(activity, NORMAL).isShown());
    }
}
