package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.assertRejected;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.open;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.save;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.select;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.widget;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitiationRestrictionNotice.SCREENING_NOTICE;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningInjectableRestriction.Reason.DIABETES_WITHOUT_QUALIFYING_CLEARANCE;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningInjectableRestriction.Reason.KIDNEY_DISEASE;

import android.app.Application;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Rect;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.TextView;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.customviews.ToasterLinearLayout;
import com.vijay.jsonwizard.fragments.JsonFormFragment;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowLooper;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.JsonFormUtils;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPScreeningPresentationTest {
    private static final List<String> LANGUAGES = List.of("en", "sw");
    private static final List<String> KIDNEY_OPTIONS = List.of("treated", "not_treated", "no_disease");

    @Test
    public void hepatitisPanelsFollowIndependentDueFlagsAndIgnoreRenalAnswers() throws Exception {
        for (String language : LANGUAGES) {
            for (int due = 0; due < 4; due++) {
                JSONObject form = screening(language);
                boolean hbvDue = (due & 1) != 0;
                boolean hcvDue = (due & 2) != 0;
                form.getJSONObject("global").put("should_record_hbv_tests", hbvDue)
                        .put("should_record_hcv_tests", hcvDue);
                try (var controller = open(form)) {
                    var activity = controller.get();
                    settle(activity);
                    assertEquals(hbvDue, row(activity, "tested_hbv").isShown());
                    assertEquals(hcvDue, row(activity, "tested_hcv").isShown());
                    for (String virus : List.of("hbv", "hcv")) {
                        if (!row(activity, "tested_" + virus).isShown()) {
                            assertFalse(row(activity, virus + "_result_given").isShown());
                            assertFalse(row(activity, virus + "_results").isShown());
                            continue;
                        }
                        select(activity, "tested_" + virus, "no");
                        settle(activity);
                        assertTrue(row(activity, "should_test_for_" + virus).isShown());
                        select(activity, "tested_" + virus, "yes");
                        select(activity, virus + "_result_given", "no");
                        settle(activity);
                        assertFalse(row(activity, "should_test_for_" + virus).isShown());
                        assertFalse(row(activity, virus + "_results").isShown());
                        select(activity, virus + "_result_given", "yes");
                        select(activity, virus + "_results", "negative");
                    }
                    select(activity, "diabetes_screening", "not_screened");
                    select(activity, "hypertension_screening", "not_screened");
                    select(activity, "kidney_disease", "no_disease");
                    for (String medication : List.of("yes", "no")) {
                        select(activity, "nephrotoxic_drugs", medication);
                        settle(activity);
                        assertEquals(hbvDue, row(activity, "hbv_results").isShown());
                        assertEquals(hcvDue, row(activity, "hcv_results").isShown());
                    }
                    select(activity, "kidney_disease", "not_treated");
                    settle(activity);
                    assertFalse(row(activity, "nephrotoxic_drugs").isShown());
                    for (String virus : List.of("hbv", "hcv")) {
                        boolean virusDue = "hbv".equals(virus) ? hbvDue : hcvDue;
                        assertEquals(virusDue, row(activity, virus + "_results").isShown());
                        assertEquals(virusDue, widget(activity, RadioButton.class, virus + "_results", "negative").isChecked());
                    }
                    assertFalse(row(activity, "tested_crcl").isShown());
                }
            }
        }
    }

    @Test
    public void preparedMarpHepatitisAnswersRenderBeforeKidneyAnswers() throws Exception {
        for (String language : LANGUAGES) {
            JSONObject form = screening(language);
            form.getJSONObject("global").put("should_record_hbv_tests", true).put("should_record_hcv_tests", true);
            JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
            for (String virus : List.of("hbv", "hcv")) {
                String type = "hbv".equals(virus) ? "hep_b" : "hep_c";
                form.put(org.smartregister.chw.kvp.util.PrEPMarpHepatitis.key(type), "marp-" + type + ":registered");
                JsonFormUtils.getFieldJSONObject(fields, "tested_" + virus).put("value", "yes");
                JsonFormUtils.getFieldJSONObject(fields, virus + "_result_given").put("value", "hbv".equals(virus) ? "yes" : "no");
            }
            JsonFormUtils.getFieldJSONObject(fields, "hbv_results").put("value", "negative");
            try (var controller = open(form)) {
                var activity = controller.get();
                settle(activity);
                assertTrue(widget(activity, RadioButton.class, "hbv_results", "negative").isChecked());
                assertTrue(widget(activity, RadioButton.class, "hcv_result_given", "no").isChecked());
                assertFalse(row(activity, "hcv_results").isShown());
                assertFalse(row(activity, "nephrotoxic_drugs").isShown());
            }
        }
    }

    @Test
    public void glucoseReferralUsesOnlyTheActiveReadingInBothLanguages() throws Exception {
        for (String language : LANGUAGES) {
            String prompt = language.equals("sw")
                    ? "Mteja ana sukari nyingi kwenye damu, mpe rufaa kwa uchunguzi zaidi"
                    : "The client has Hyperglycemia, refer for further investigation";
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(screening(language))) {
                KvpJsonWizardFormActivity activity = controller.get();
                select(activity, "diabetes_screening", "screened");
                String screenedGlucose = "diabetes_glucose_screened";
                View referral = row(activity, "diabetes_high");
                EditText input = widget(activity, EditText.class, screenedGlucose, null);
                enter(activity, screenedGlucose, "6.4");
                assertFalse(referral.isShown());
                enter(activity, screenedGlucose, "11.0");
                assertInfoNotice(activity, "diabetes_normal", language.equals("sw")
                        ? "Amechunguzwa: hana kisukari" : "Screened: no diabetes");
                assertFalse(referral.isShown());
                enter(activity, screenedGlucose, "11.09");
                assertWarningNotice(activity, "diabetes_high", prompt);
                enter(activity, screenedGlucose, "11.1");
                assertWarningNotice(activity, "diabetes_high", prompt);
                assertGlucoseReferralBelowInput(activity, screenedGlucose, referral);

                enter(activity, screenedGlucose, "35.1");
                assertEquals(language.equals("sw") ? "Weka kiwango cha sukari kati ya 0.6 na 35 mmol/L"
                        : "Enter a blood glucose between 0.6 and 35 mmol/L", input.getError());
                assertFalse(referral.isShown());
                enter(activity, screenedGlucose, "12");
                assertNull(input.getError());
                assertWarningNotice(activity, "diabetes_high", prompt);
                enter(activity, screenedGlucose, "6.4");
                assertFalse(referral.isShown());
                enter(activity, screenedGlucose, "12");
                assertWarningNotice(activity, "diabetes_high", prompt);

                select(activity, "diabetes_screening", "already_has_diabetes");
                enter(activity, "diabetes_glucose_known", "11.0");
                assertFalse(row(activity, "diabetes_high").isShown());
                enter(activity, "diabetes_glucose_known", "11.1");
                assertWarningNotice(activity, "diabetes_high", prompt);
                assertGlucoseReferralBelowInput(activity, "diabetes_glucose_known", referral);
                select(activity, "diabetes_screening", "not_screened");
                settle(activity);
                assertFalse(row(activity, "diabetes_high").isShown());
            }
        }
    }

    @Test
    public void bloodPressureReferralUsesExistingSystolicAndDiastolicThresholdsInBothLanguages() throws Exception {
        for (String language : LANGUAGES) {
            boolean kiswahili = "sw".equals(language);
            String prompt = kiswahili ? "Mteja ana shinikizo la damu la juu, mpe rufaa kwa matibabu zaidi"
                    : "The client has elevated blood pressure, refer for further management";
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(screening(language))) {
                KvpJsonWizardFormActivity activity = controller.get();
                select(activity, "diabetes_screening", "not_screened");
                select(activity, "hypertension_screening", "screened");
                String systolicKey = "hypertension_systolic_screened";
                String diastolicKey = "hypertension_diastolic_screened";
                EditText systolic = widget(activity, EditText.class, systolicKey, null);
                EditText diastolic = widget(activity, EditText.class, diastolicKey, null);
                View referral = row(activity, "hypertension_high");

                enter(activity, systolicKey, "150");
                assertFalse(referral.isShown());
                enter(activity, diastolicKey, "70");
                assertWarningNotice(activity, "hypertension_high", prompt);
                assertBelowDiastolic(activity, diastolic, referral);

                enter(activity, systolicKey, "140");
                assertFalse(referral.isShown());
                enter(activity, diastolicKey, "90");
                assertFalse(referral.isShown());
                assertInfoNotice(activity, "hypertension_normal", kiswahili
                        ? "Amechunguzwa: hana shinikizo la juu la damu" : "Screened: no hypertension");
                enter(activity, systolicKey, "141");
                assertWarningNotice(activity, "hypertension_high", prompt);
                enter(activity, systolicKey, "140");
                enter(activity, diastolicKey, "91");
                assertWarningNotice(activity, "hypertension_high", prompt);

                enter(activity, systolicKey, "261");
                assertEquals(kiswahili ? "Weka kipimo cha systolic kati ya 60 na 260 mmHg"
                        : "Enter a systolic value between 60 and 260 mmHg", systolic.getError());
                assertFalse(referral.isShown());
                enter(activity, systolicKey, "150");
                assertNull(systolic.getError());
                assertWarningNotice(activity, "hypertension_high", prompt);
                enter(activity, diastolicKey, "201");
                assertEquals(kiswahili ? "Weka kipimo cha diastolic kati ya 40 na 200 mmHg"
                        : "Enter a diastolic value between 40 and 200 mmHg", diastolic.getError());
                assertFalse(referral.isShown());
                enter(activity, diastolicKey, "120");
                enter(activity, systolicKey, "80");
                assertEquals(kiswahili ? "Kipimo cha diastolic hakiwezi kuwa kikubwa kuliko systolic."
                        : "Diastolic BP cannot be greater than systolic BP value.", diastolic.getError());
                assertFalse(referral.isShown());
                enter(activity, systolicKey, "120");
                assertNull(diastolic.getError());
                assertWarningNotice(activity, "hypertension_high", prompt);
                enter(activity, diastolicKey, "");
                assertFalse(referral.isShown());

                select(activity, "hypertension_screening", "already_has_hypertension");
                enter(activity, "hypertension_systolic_known", "141");
                enter(activity, "hypertension_diastolic_known", "91");
                assertFalse(referral.isShown());
            }
        }
    }

    private static void assertBelowDiastolic(KvpJsonWizardFormActivity activity, View diastolic, View referral) {
        ViewGroup page = activity.findViewById(R.id.container);
        page.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
        page.layout(0, 0, page.getMeasuredWidth(), page.getMeasuredHeight());

        Rect inputBounds = new Rect();
        diastolic.getDrawingRect(inputBounds);
        page.offsetDescendantRectToMyCoords(diastolic, inputBounds);
        Rect referralBounds = new Rect();
        referral.getDrawingRect(referralBounds);
        page.offsetDescendantRectToMyCoords(referral, referralBounds);
        assertTrue(referralBounds.height() > 0);
        assertTrue("The raised reading notice should be below the diastolic input",
                referralBounds.top >= inputBounds.bottom);
    }

    @Test
    public void glucoseLengthKeepsInvalidPastesAndClearsTheirOutputsInBothLanguages() throws Exception {
        for (String language : LANGUAGES) {
            boolean sw = "sw".equals(language);
            String glucoseError = sw
                    ? "Tumia herufi zisizozidi tano kwa kiwango cha sukari, pamoja na nukta ya desimali."
                    : "Enter at most five characters for blood glucose, including the decimal point.";
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(screening(language))) {
                KvpJsonWizardFormActivity activity = controller.get();
                for (boolean known : List.of(false, true)) {
                    String branch = known ? "_known" : "_screened";
                    String glucose = "diabetes_glucose" + branch;
                    select(activity, "diabetes_screening", known ? "already_has_diabetes" : "screened");
                    EditText glucoseInput = widget(activity, EditText.class, glucose, null);
                    enter(activity, glucose, "11.1");
                    glucoseInput.append("0");
                    settle(activity);
                    assertEquals("11.10", glucoseInput.getText().toString());
                    assertTrue(row(activity, "diabetes_high").isShown());
                    assertInvalidPaste(activity, glucose, "11.100", glucoseError, "diabetes_high");
                    enter(activity, glucose, "11.10");
                    assertEquals("11.10", field(activity, glucose).getString("value"));
                    assertTrue(row(activity, "diabetes_high").isShown());
                    enter(activity, glucose, "11.00");
                    assertFalse(row(activity, "diabetes_high").isShown());
                }
            }
        }
    }

    @Test
    public void bloodPressureKeepsInvalidPastesAndClearsTheirOutputsInBothLanguages() throws Exception {
        for (String language : LANGUAGES) {
            boolean sw = "sw".equals(language);
            String systolicError = sw
                    ? "Weka kipimo cha systolic kati ya 60 na 260 mmHg"
                    : "Enter a systolic value between 60 and 260 mmHg";
            String diastolicError = sw
                    ? "Weka kipimo cha diastolic kati ya 40 na 200 mmHg"
                    : "Enter a diastolic value between 40 and 200 mmHg";
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(screening(language))) {
                KvpJsonWizardFormActivity activity = controller.get();
                select(activity, "diabetes_screening", "not_screened");
                for (boolean known : List.of(false, true)) {
                    String branch = known ? "_known" : "_screened";
                    select(activity, "hypertension_screening", known ? "already_has_hypertension" : "screened");
                    String systolic = "hypertension_systolic" + branch;
                    String diastolic = "hypertension_diastolic" + branch;
                    enter(activity, systolic, "14");
                    widget(activity, EditText.class, systolic, null).append("1");
                    settle(activity);
                    enter(activity, diastolic, "091");
                    assertEquals("141", field(activity, "hypertension_systolic").getString("value"));
                    assertEquals("091", field(activity, "hypertension_diastolic").getString("value"));
                    assertEquals(!known, row(activity, "hypertension_high").isShown());
                    assertInvalidPaste(activity, systolic, "1410", systolicError, "hypertension_high");
                    assertFalse(PrEPScreeningHypertension.validSystolic(
                            field(activity, "hypertension_systolic").optString("value")));
                    enter(activity, systolic, "141");
                    assertEquals("141", field(activity, "hypertension_systolic").getString("value"));
                    assertEquals(!known, row(activity, "hypertension_high").isShown());
                    assertInvalidPaste(activity, diastolic, "0910", diastolicError, "hypertension_high");
                    assertFalse(PrEPScreeningHypertension.validDiastolic(
                            field(activity, "hypertension_diastolic").optString("value")));
                    enter(activity, diastolic, "091");
                    assertEquals("091", field(activity, "hypertension_diastolic").getString("value"));
                    assertEquals(!known, row(activity, "hypertension_high").isShown());
                }
            }
        }
    }

    private static void assertInvalidPaste(KvpJsonWizardFormActivity form, String key, String value,
                                           String error, String referral) throws Exception {
        EditText input = widget(form, EditText.class, key, null);
        ClipboardManager clipboard = form.getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText("measurement", value));
        input.selectAll();
        assertTrue(input.onTextContextMenuItem(android.R.id.paste));
        settle(form);
        assertEquals(value, input.getText().toString());
        assertFalse(row(form, referral).isShown());
        JsonFormFragment fragment = (JsonFormFragment) form.getSupportFragmentManager().findFragmentById(R.id.container);
        fragment.onOptionsItemSelected(new org.robolectric.fakes.RoboMenuItem(R.id.action_save));
        settle(form);
        assertNull(Shadow.<ShadowActivity>extract(form).getResultIntent());
        var invalid = fragment.getPresenter().getInvalidFields().entrySet().stream()
                .filter(entry -> entry.getKey().endsWith(":" + key)).findFirst().orElseThrow();
        assertEquals(error, invalid.getValue().getErrorMessage());
    }

    @Test
    public void historyShowsOnlyTheApplicableProblemNoticeOrTreatmentQuestionInBothLanguages() throws Exception {
        for (String language : LANGUAGES) {
            for (String evidence : List.of("unverified", "legacy", "verified")) {
                JSONObject form = screening(language);
                form.getJSONObject("global").put("prep_diabetes_evidence", evidence)
                        .put("prep_hypertension_evidence", evidence);
                try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                    KvpJsonWizardFormActivity activity = controller.get();
                    select(activity, "diabetes_screening", "screened");
                    enter(activity, "diabetes_glucose_screened", "11.0");
                    assertHistory(activity, "diabetes", evidence, false, false);
                    enter(activity, "diabetes_glucose_screened", "11.1");
                    assertHistory(activity, "diabetes", evidence, true, false);

                    select(activity, "hypertension_screening", "screened");
                    enter(activity, "hypertension_systolic_screened", "140");
                    enter(activity, "hypertension_diastolic_screened", "90");
                    assertHistory(activity, "hypertension", evidence, false, false);
                    enter(activity, "hypertension_diastolic_screened", "91");
                    assertHistory(activity, "hypertension", evidence, true, false);

                    select(activity, "diabetes_screening", "already_has_diabetes");
                    select(activity, "hypertension_screening", "already_has_hypertension");
                    settle(activity);
                    assertHistory(activity, "diabetes", evidence, true, true);
                    assertHistory(activity, "hypertension", evidence, true, true);
                }
            }
        }
    }

    @Test
    public void measuredWeightAloneDrivesOrdinaryEligibilityInBothLanguages() throws Exception {
        for (String language : LANGUAGES) {
            boolean sw = "sw".equals(language);
            String required = sw ? "Weka uzito wa mteja kwa kg" : "Enter the client's weight in kg";
            String outOfRange = sw ? "Weka uzito kati ya kilo 10 na 300" : "Enter a weight between 10 and 300 kg";
            JSONObject form = screening(language);
            form.getJSONObject("global").put("prep_part18_ordinary_screening", true);
            JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
            List<String> keys = new ArrayList<>();
            for (int index = 0; index < fields.length(); index++) {
                keys.add(fields.getJSONObject(index).getString("key"));
            }
            int weightIndex = keys.indexOf("client_weight");
            assertTrue(weightIndex >= 0);
            assertEquals(weightIndex, keys.lastIndexOf("client_weight"));
            assertEquals("kidney_disease", keys.get(weightIndex + 1));
            assertTrue(keys.indexOf("tested_crcl") > weightIndex);

            try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                assertEquals("PrEP Screening", activity.getmJSONObject().getString("encounter_type"));
                assertEquals(sw ? "Uchunguzi wa ustahili wa dawa kinga" : "PrEP Screening",
                        activity.getToolbar().getTitle().toString());
                assertNull(field(activity, PrEPScreeningWeightCriterion.LEGACY_FIELD));
                JSONObject weight = field(activity, PrEPScreeningWeightCriterion.FIELD);
                assertEquals(sw ? "Uzito wa mteja (kg)" : "Client weight (kg)", weight.getString("hint"));
                assertEquals(required, weight.getJSONObject("v_required").getString("err"));
                answerOrdinaryEligibility(activity);
                checkValidWeights(activity, weight);
                checkInvalidWeights(activity, required, outOfRange);
            }
        }
    }

    private void checkValidWeights(KvpJsonWizardFormActivity activity, JSONObject weight) throws Exception {
        for (String valid : List.of("10", "30", "34.9", "35", "35.0", "35.1", "65", "300", "35.0")) {
            enter(activity, "client_weight", valid);
            assertEquals(valid, weight.getString("value"));
            if ("65".equals(valid)) {
                assertTrue(row(activity, "kidney_disease").isShown());
            }
            boolean passes = List.of("35", "35.0", "35.1", "65", "300").contains(valid);
            assertEquals(valid, passes ? "yes" : "no", field(activity, "should_initiate").getString("value"));
            assertEquals(valid, passes, row(activity, "acute_hiv").isShown());
            assertEquals(valid, passes, row(activity, "prompt_for_prep_eligibility").isShown());
            assertEquals(valid, !passes, row(activity, "prompt_for_prep_ineligibility").isShown());
        }
    }

    private void checkInvalidWeights(KvpJsonWizardFormActivity activity, String required, String outOfRange)
            throws Exception {
        for (String invalid : List.of("", "9", "301", "6500")) {
            enter(activity, "client_weight", "60");
            settle(activity);
            assertTrue(row(activity, "prompt_for_prep_eligibility").isShown());
            enter(activity, "client_weight", invalid);
            settle(activity);
            assertFalse(invalid, row(activity, "acute_hiv").isShown());
            assertFalse(invalid, row(activity, "prompt_for_prep_eligibility").isShown());
            assertFalse(invalid, row(activity, "prompt_for_prep_ineligibility").isShown());
            String decision = field(activity, "should_initiate").optString("value");
            assertFalse("yes".equals(decision) || "no".equals(decision));
            assertRejected(activity, "client_weight", invalid.isEmpty() ? required : outOfRange);
        }
    }

    @Test
    public void incompleteAndConflictingHtsUseDifferentSeverityOnReopen() throws Exception {
        for (String language : LANGUAGES) {
            boolean sw = "sw".equals(language);
            JSONObject form = screening(language);
            JSONObject global = form.getJSONObject("global");
            global.put("prep_screening_marp_hts_notice", "incomplete");
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                settle(controller.get());
                assertWarningNotice(controller.get(), "prep_marp_hts_incomplete", sw
                        ? "Taarifa za upimaji wa VVU za MARP za leo hazijakamilika. Weka taarifa za kilichotokea."
                        : "Today's MARP HIV testing record is incomplete. Enter what happened.");
                assertFalse(row(controller.get(), "prep_marp_hts_conflict").isShown());
            }
            global.put("prep_screening_marp_hts_notice", "conflict");
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                settle(controller.get());
                assertProblemNotice(controller.get(), "prep_marp_hts_conflict", sw
                        ? "Taarifa za upimaji wa VVU za MARP za leo zinakinzana. Hakiki majibu kabla ya kuyaingiza."
                        : "Today's MARP HIV testing records disagree. Verify the result before entering it.");
                assertFalse(row(controller.get(), "prep_marp_hts_incomplete").isShown());
            }
        }
    }

    @Test
    public void runtimeRestrictionFollowsOrdinaryEligibilityAndKeepsPrefillStyleInBothLanguages() throws Exception {
        for (String language : LANGUAGES) {
            JSONObject form = screening(language);
            form.getJSONObject("global").put("prep_part18_ordinary_screening", true);
            Application app = RuntimeEnvironment.getApplication();
            assertTrue(PrEPScreeningStiPrefill.addReviewNotice(form, app));
            assertTrue(PrEPScreeningStiPrefill.addReviewNotice(form, app));
            PrEPInitiationRestrictionNotice.appendAcceptedScreening(form,
                    Set.of(DIABETES_WITHOUT_QUALIFYING_CLEARANCE, KIDNEY_DISEASE), app);
            boolean sw = "sw".equals(language);
            String prefill = sw
                    ? "Baadhi ya majibu yamejazwa kutoka taarifa zilizokwisha rekodiwa. Yahakiki na ubadilishe kama inahitajika."
                    : "Some answers were filled in from information already recorded. Check them and change if needed.";
            String guidance = sw
                    ? "PrEP ya sindano tu (si ya vidonge):\nugonjwa wa figo (CrCl chini ya 60 mL/min au ugonjwa unaojulikana)"
                            + "\nkisukari bila majibu ya Creatinine Clearance ya 60 mL/min au zaidi"
                    : "Injectable PrEP only (not oral):\nkidney disease (CrCl below 60 mL/min or known)"
                            + "\ndiabetes without a creatinine clearance result of 60 mL/min or above";
            String generic = sw ? "Mteja huyu hastahili kupewa PrEP." : "This client is ineligible for PrEP";
            String acute = sw ? "Hastahili: dalili za maambukizi mapya ya VVU"
                    : "Not eligible: symptoms of acute HIV infection";
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                settle(activity);
                assertWarningNotice(activity, "marp_prefill_prompt", prefill);
                assertFalse(row(activity, SCREENING_NOTICE).isShown());
                answerOrdinaryEligibility(activity);
                assertInfoNotice(activity, "prompt_for_prep_eligibility",
                        sw ? "Mteja huyu anastahili kupewa PrEP." : "This client is eligible for PrEP");
                assertInfoNotice(activity, guidance);

                select(activity, "acute_hiv", "yes");
                settle(activity);
                assertWarningSuppressesRestriction(activity, "prompt_for_prep_ineligibility_acute_hiv", acute);
                select(activity, "acute_hiv", "no");
                settle(activity);
                assertInfoNotice(activity, guidance);

                enter(activity, "client_weight", "34.9");
                settle(activity);
                assertWarningSuppressesRestriction(activity, "prompt_for_prep_ineligibility", generic);
                enter(activity, "client_weight", "35.0");
                select(activity, "acute_hiv", "no");
                select(activity, "prep_hiv_result", "positive");
                settle(activity);
                assertWarningSuppressesRestriction(activity, "prompt_for_prep_ineligibility", generic);
                select(activity, "prep_hiv_testing", "refused_testing");
                settle(activity);
                assertWarningSuppressesRestriction(activity, "prompt_for_prep_ineligibility", generic);
                select(activity, "prep_hiv_testing", "tested_received_results");
                select(activity, "prep_hiv_result", "negative");
                settle(activity);
                assertInfoNotice(activity, guidance);
            }
        }
    }

    @Test
    public void runtimeRestrictionFollowsInitialDispositionInBothLanguages() throws Exception {
        for (String language : LANGUAGES) {
            boolean sw = "sw".equals(language);
            JSONObject form = screening(language);
            JSONObject global = form.getJSONObject("global");
            global.put("prep_part17_initial_screening", true).put("prep_part17_age_under_15", false);
            var reasons = Set.of(KIDNEY_DISEASE, DIABETES_WITHOUT_QUALIFYING_CLEARANCE);
            Application app = RuntimeEnvironment.getApplication();
            PrEPInitiationRestrictionNotice.appendAcceptedScreening(form, reasons, app);
            String guidance = PrEPInitiationRestrictionNotice.acceptedScreeningMessage(reasons, app);
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                assertFalse(row(activity, SCREENING_NOTICE).isShown());
                select(activity, "prep_hiv_testing", "tested_received_results");
                select(activity, "prep_hiv_result", "negative");
                enter(activity, "client_weight", "60");
                select(activity, "acute_hiv", "no");
                settle(activity);
                assertInfoNotice(activity, guidance);

                enter(activity, "client_weight", "34.9");
                select(activity, "acute_hiv", "yes");
                settle(activity);
                assertWarningSuppressesRestriction(activity, "prompt_for_prep_ineligibility", sw
                        ? "Hastahili: uzito chini ya kilo 35; dalili za maambukizi mapya ya VVU"
                        : "Not eligible: weight below 35 kg; symptoms of acute HIV infection");
                enter(activity, "client_weight", "35");
                settle(activity);
                assertWarningSuppressesRestriction(activity, "prompt_for_prep_ineligibility", sw
                        ? "Hastahili: dalili za maambukizi mapya ya VVU"
                        : "Not eligible: symptoms of acute HIV infection");
                select(activity, "acute_hiv", "no");
                settle(activity);
                assertInfoNotice(activity, guidance);

                select(activity, "prep_hiv_result", "indeterminate");
                settle(activity);
                assertWarningSuppressesRestriction(activity, "prompt_for_prep_ineligibility", sw
                        ? "Hastahili: majibu ya kipimo cha VVU si Hasi"
                        : "Not eligible: HIV test result is not Negative");
                select(activity, "prep_hiv_testing", "refused_testing");
                settle(activity);
                assertWarningSuppressesRestriction(activity, "prompt_for_prep_ineligibility", sw
                        ? "Hastahili: kipimo cha VVU ni lazima katika hudhurio hili na hakuna majibu"
                        : "Not eligible: HIV test is required at this visit and there is no result");
            }
            global.put("prep_part17_age_under_15", true);
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                settle(activity);
                assertWarningSuppressesRestriction(activity, "prompt_for_prep_ineligibility", sw
                        ? "Hastahili: umri chini ya miaka 15" : "Not eligible: age below 15 years");
            }
        }
    }

    @Test
    public void runtimeRestrictionIsAbsentForEligibleClientsWithoutReasonsInBothLanguages() throws Exception {
        for (String language : LANGUAGES) {
            JSONObject form = screening(language);
            form.getJSONObject("global").put("prep_part18_ordinary_screening", true)
                    .put("should_record_crcl_tests", false);
            PrEPInitiationRestrictionNotice.appendAcceptedScreening(form, Set.of(), RuntimeEnvironment.getApplication());
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                select(activity, "prep_hiv_testing", "tested_received_results");
                select(activity, "prep_hiv_result", "negative");
                select(activity, "diabetes_screening", "not_screened");
                select(activity, "hypertension_screening", "not_screened");
                select(activity, "kidney_disease", "no_disease");
                select(activity, "nephrotoxic_drugs", "no");
                enter(activity, "client_weight", "60");
                select(activity, "acute_hiv", "no");
                settle(activity);
                assertTrue(row(activity, "prompt_for_prep_eligibility").isShown());
                assertNull(field(activity, SCREENING_NOTICE));
            }
        }
    }

    private static void answerOrdinaryEligibility(KvpJsonWizardFormActivity activity) throws Exception {
        select(activity, "prep_hiv_testing", "tested_received_results");
        select(activity, "prep_hiv_result", "negative");
        select(activity, "diabetes_screening", "not_screened");
        select(activity, "hypertension_screening", "not_screened");
        select(activity, "kidney_disease", "not_treated");
        enter(activity, "client_weight", "60");
        select(activity, "acute_hiv", "no");
        settle(activity);
    }

    private static void assertWarningSuppressesRestriction(KvpJsonWizardFormActivity activity, String key,
                                                            String message) {
        assertProblemNotice(activity, key, message);
        assertFalse(row(activity, SCREENING_NOTICE).isShown());
    }

    @Test
    public void kidneyLabelsTranslateAndEachOptionSavesAndReopensWithItsOriginalCode() throws Exception {
        for (String language : LANGUAGES) {
            boolean kiswahili = language.equals("sw");
            List<String> labels = kiswahili
                    ? List.of("Ametibiwa/anaendelea vizuri", "Hajatibiwa/haendelei vizuri", "Hana ugonjwa wa figo")
                    : List.of("Treated/is doing well", "Not treated/not doing well", "Has no kidney disease");
            for (String option : KIDNEY_OPTIONS) {
                JSONObject saved;
                try (ActivityController<KvpJsonWizardFormActivity> controller = open(screening(language))) {
                    KvpJsonWizardFormActivity activity = controller.get();
                    assertFalse(widget(activity, RadioButton.class, "kidney_disease", option).isShown());
                    select(activity, "prep_hiv_testing", "tested_received_results");
                    select(activity, "prep_hiv_result", "positive");
                    select(activity, "prep_ctc_enrolled", "no");
                    select(activity, "diabetes_screening", "not_screened");
                    select(activity, "hypertension_screening", "not_screened");
                    settle(activity);
                    TextView heading = row(activity, "kidney_disease").findViewById(R.id.label_text);
                    assertTrue(heading.isShown());
                    assertEquals(kiswahili ? "Ugonjwa wa figo" : "Kidney disease",
                            heading.getText().toString().replaceFirst("\\s*\\*$", ""));
                    for (int i = 0; i < KIDNEY_OPTIONS.size(); i++) {
                        assertEquals(labels.get(i), widget(activity, RadioButton.class,
                                "kidney_disease", KIDNEY_OPTIONS.get(i)).getText().toString());
                    }
                    select(activity, "kidney_disease", option);
                    settle(activity);
                    if (!option.equals("not_treated")) {
                        select(activity, "nephrotoxic_drugs", "no");
                    }
                    select(activity, "diabetes", "not_diabetic");
                    select(activity, "health_edu_sti_provided", "no");
                    select(activity, "sti_rti_screening", "negative");
                    enter(activity, "client_weight", "60");
                    assertTrue(row(activity, "acute_hiv").isShown());
                    assertRejected(activity, "acute_hiv",
                            kiswahili ? "Tafadhali chagua jibu" : "Please select an answer");
                    select(activity, "acute_hiv", "no");
                    settle(activity);
                    saved = save(activity);
                }
                JSONObject field = JsonFormUtils.getFieldJSONObject(
                        saved.getJSONObject("step1").getJSONArray("fields"), "kidney_disease");
                assertEquals(option, field.getString("value"));
                Event event = new Event();
                JsonFormUtils.addObservation(event, field);
                Obs observation = event.getObs().get(0);
                assertEquals("kidney_disease", observation.getFieldCode());
                assertEquals("kidney_disease", observation.getFormSubmissionField());
                assertEquals(List.of(option), observation.getValues());
                try (ActivityController<KvpJsonWizardFormActivity> controller = open(saved)) {
                    RadioButton choice = widget(controller.get(), RadioButton.class, "kidney_disease", option);
                    assertTrue(choice.isShown() && choice.isChecked());
                }
            }
        }
    }

    public static void assertProblemNotice(KvpJsonWizardFormActivity activity, String key, String prompt) {
        ToasterLinearLayout referral = widget(activity, ToasterLinearLayout.class, key, null);
        TextView text = assertProblemWidget(referral);
        assertTrue(text.isShown());
        assertEquals(prompt, text.getText().toString());
        assertEquals(1, countVisibleText(activity.findViewById(R.id.container), prompt));
    }

    public static void assertInfoNotice(KvpJsonWizardFormActivity activity, String prompt) {
        assertInfoNotice(activity, SCREENING_NOTICE, prompt);
    }

    public static void assertInfoNotice(KvpJsonWizardFormActivity activity, String key, String prompt) {
        assertStyledNotice(activity, key, prompt, R.drawable.toaster_notes_info, R.drawable.ic_icon_info);
    }

    public static void assertWarningNotice(KvpJsonWizardFormActivity activity, String key, String prompt) {
        assertStyledNotice(activity, key, prompt, R.drawable.toaster_notes_warning, R.drawable.ic_icon_warning);
    }

    private static void assertStyledNotice(KvpJsonWizardFormActivity activity, String key, String prompt,
                                           int background, int icon) {
        ToasterLinearLayout notice = widget(activity, ToasterLinearLayout.class, key, null);
        TextView text = assertToasterWidget(notice, background, icon);
        assertTrue(text.isShown());
        assertEquals(prompt, text.getText().toString());
        assertEquals(1, countVisibleText(activity.findViewById(R.id.container), prompt));
    }

    private static TextView assertProblemWidget(View row) {
        return assertToasterWidget(row, R.drawable.toaster_notes_danger, R.drawable.ic_icon_danger);
    }

    private static TextView assertToasterWidget(View row, int background, int iconDrawable) {
        View panel = row.findViewById(R.id.toaster_notes_layout);
        ImageView icon = row.findViewById(R.id.toaster_notes_image);
        assertEquals(background, Shadows.shadowOf(panel.getBackground()).getCreatedFromResId());
        assertEquals(iconDrawable, Shadows.shadowOf(icon.getDrawable()).getCreatedFromResId());
        assertEquals(View.GONE, row.findViewById(R.id.toaster_notes_info).getVisibility());
        return row.findViewById(R.id.toaster_notes_text);
    }

    private static void assertHistory(KvpJsonWizardFormActivity activity, String condition,
                                      String evidence, boolean applicable, boolean known) {
        for (String reason : List.of("unverified", "legacy")) {
            View note = widget(activity, ToasterLinearLayout.class, condition + "_" + reason + "_treatment", null);
            assertEquals(applicable && evidence.equals(reason), note.isShown());
            TextView text = assertToasterWidget(note, R.drawable.toaster_notes_warning, R.drawable.ic_icon_warning);
            if (note.isShown()) {
                assertTrue(text.getText().toString().endsWith(
                        "sw".equals(activity.getResources().getConfiguration().getLocales().get(0).getLanguage())
                                ? "hivyo swali kuhusu matibabu ya leo halijaonyeshwa."
                                : "so the question about today's treatment is hidden."));
            }
        }
        boolean treatmentShown = applicable && evidence.equals("verified");
        assertEquals(treatmentShown && !known, row(activity, condition + "_treatment_new").isShown());
        assertEquals(treatmentShown && known, row(activity, condition + "_treatment_known").isShown());
    }

    private static int countVisibleText(View view, String text) {
        if (!view.isShown()) {
            return 0;
        }
        if (view instanceof TextView) {
            return text.contentEquals(((TextView) view).getText()) ? 1 : 0;
        }
        int matches = 0;
        if (view instanceof ViewGroup) {
            ViewGroup children = (ViewGroup) view;
            for (int i = 0; i < children.getChildCount(); i++) {
                matches += countVisibleText(children.getChildAt(i), text);
            }
        }
        return matches;
    }

    private static void assertGlucoseReferralBelowInput(KvpJsonWizardFormActivity activity, String inputKey,
                                                         View referral) {
        ViewGroup page = activity.findViewById(R.id.container);
        page.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
        page.layout(0, 0, page.getMeasuredWidth(), page.getMeasuredHeight());

        View input = widget(activity, EditText.class, inputKey, null);
        int[] inputPosition = new int[2];
        int[] referralPosition = new int[2];
        input.getLocationInWindow(inputPosition);
        referral.getLocationInWindow(referralPosition);
        assertTrue(referral.getHeight() > 0);
        assertTrue("The high glucose referral should be below the reading",
                referralPosition[1] >= inputPosition[1] + input.getHeight());
    }

    private static View row(KvpJsonWizardFormActivity activity, String key) {
        return widget(activity, View.class, key, null);
    }

    private static JSONObject field(KvpJsonWizardFormActivity activity, String key) throws Exception {
        return JsonFormUtils.getFieldJSONObject(
                activity.getmJSONObject().getJSONObject("step1").getJSONArray("fields"), key);
    }

    public static JSONObject screening(String language) throws Exception {
        RuntimeEnvironment.setQualifiers(language);
        Application app = RuntimeEnvironment.getApplication();
        PreferenceManager.getDefaultSharedPreferences(app).edit().putString("locale", language).commit();
        try (InputStream asset = app.getAssets().open("json.form/prep_screening.json")) {
            return new JSONObject(NativeFormLangUtils.getTranslatedString(
                    new String(asset.readAllBytes(), StandardCharsets.UTF_8), app));
        }
    }

    private static void enter(KvpJsonWizardFormActivity activity, String key, String value) throws Exception {
        EditText input = widget(activity, EditText.class, key, null);
        assertTrue(key, input.isShown() && input.isEnabled());
        input.setText(value);
        settle(activity);
    }

    public static void settle(KvpJsonWizardFormActivity activity) throws Exception {
        for (int i = 0; i < 2; i++) {
            CountDownLatch queued = new CountDownLatch(1);
            activity.getAppExecutors().diskIO().execute(queued::countDown);
            assertTrue(queued.await(5, TimeUnit.SECONDS));
            Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
        }
    }
}
