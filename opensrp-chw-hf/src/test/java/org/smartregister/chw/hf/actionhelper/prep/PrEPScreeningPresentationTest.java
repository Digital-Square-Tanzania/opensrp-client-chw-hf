package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.open;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.save;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.select;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.widget;

import android.app.Application;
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
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowLooper;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.JsonFormUtils;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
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
    public void glucoseReferralUsesOnlyTheActiveReadingInBothLanguages() throws Exception {
        for (String language : LANGUAGES) {
            String prompt = language.equals("sw")
                    ? "Kiwango cha sukari kwenye damu kiko juu. Mpe mteja rufaa kwa uchunguzi zaidi."
                    : "Blood glucose is high. Refer the client for further investigation.";
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(screening(language))) {
                KvpJsonWizardFormActivity activity = controller.get();
                select(activity, "diabetes_screening", "screened");
                enter(activity, "diabetes_glucose_screened", "11.0");
                assertFalse(row(activity, "diabetes_high").isShown());
                enter(activity, "diabetes_glucose_screened", "11.1");
                assertProblemNotice(activity, "diabetes_high", prompt);

                select(activity, "diabetes_screening", "already_has_diabetes");
                enter(activity, "diabetes_glucose_known", "11.0");
                assertFalse(row(activity, "diabetes_high").isShown());
                enter(activity, "diabetes_glucose_known", "11.1");
                assertProblemNotice(activity, "diabetes_high", prompt);
                select(activity, "diabetes_screening", "not_screened");
                settle(activity);
                assertFalse(row(activity, "diabetes_high").isShown());
            }
        }
    }

    @Test
    public void bloodPressureReferralUsesExistingSystolicAndDiastolicThresholdsInBothLanguages() throws Exception {
        for (String language : LANGUAGES) {
            String prompt = language.equals("sw")
                    ? "Kipimo cha leo kinaonyesha shinikizo la damu liko juu. Mpe mteja rufaa kwa uchunguzi zaidi."
                    : "Today's reading shows elevated blood pressure. Refer the client for further investigation.";
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(screening(language))) {
                KvpJsonWizardFormActivity activity = controller.get();
                select(activity, "diabetes_screening", "not_screened");
                select(activity, "hypertension_screening", "screened");
                enter(activity, "hypertension_systolic_screened", "141");
                assertFalse(row(activity, "hypertension_high").isShown());
                enter(activity, "hypertension_diastolic_screened", "90");
                assertProblemNotice(activity, "hypertension_high", prompt);
                enter(activity, "hypertension_systolic_screened", "140");
                assertFalse(row(activity, "hypertension_high").isShown());
                enter(activity, "hypertension_diastolic_screened", "91");
                assertProblemNotice(activity, "hypertension_high", prompt);

                select(activity, "hypertension_screening", "already_has_hypertension");
                enter(activity, "hypertension_systolic_known", "141");
                enter(activity, "hypertension_diastolic_known", "91");
                assertFalse(row(activity, "hypertension_high").isShown());
            }
        }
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
    public void weightTitleAndAnswersAreLocalizedAndKeepExistingEligibilityPaths() throws Exception {
        assertEquals(PrEPScreeningWeightCriterion.Result.FAILS_WEIGHT,
                PrEPScreeningWeightCriterion.evaluate("35.0"));
        assertEquals(PrEPScreeningWeightCriterion.Result.PASSES_WEIGHT,
                PrEPScreeningWeightCriterion.evaluate("35.01"));
        for (String language : LANGUAGES) {
            boolean sw = "sw".equals(language);
            JSONObject form = screening(language);
            form.getJSONObject("global").put("prep_part18_ordinary_screening", true);
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                assertEquals("PrEP Screening", activity.getmJSONObject().getString("encounter_type"));
                assertEquals(sw ? "Uchunguzi wa ustahili wa dawa kinga" : "PrEP Screening",
                        activity.getToolbar().getTitle().toString());
                select(activity, "prep_hiv_testing", "tested_received_results");
                select(activity, "prep_hiv_result", "negative");
                select(activity, "diabetes_screening", "not_screened");
                select(activity, "hypertension_screening", "not_screened");
                select(activity, "kidney_disease", "not_treated");
                enter(activity, "client_weight", "35.0");
                String key = "weight_35_or_above";
                TextView heading = row(activity, key).findViewById(R.id.label_text);
                assertTrue(heading.isShown());
                assertEquals(sw ? "Je, uzito wa mteja ni zaidi ya kilo 35.0?"
                                : "Does the client weigh more than 35.0 kg?",
                        heading.getText().toString().replaceFirst("\\s*\\*$", ""));
                RadioButton yes = widget(activity, RadioButton.class, key, "yes");
                RadioButton no = widget(activity, RadioButton.class, key, "no");
                assertEquals(sw ? "Ndiyo" : "Yes", yes.getText().toString());
                assertEquals(sw ? "Hapana" : "No", no.getText().toString());
                assertEquals(sw ? "Tafadhali chagua jibu" : "Please select an answer",
                        field(activity, key).getJSONObject("v_required").getString("err"));

                // The legacy radio branch uses the selected code independently of the numeric criterion.
                select(activity, key, "no");
                settle(activity);
                assertEquals("no", field(activity, key).getString("value"));
                assertProblemNotice(activity, "prompt_for_prep_ineligibility",
                        sw ? "Mteja huyu hastahili kupewa PrEP." : "This client is ineligible for PrEP");
                select(activity, key, "yes");
                select(activity, "acute_hiv", "no");
                settle(activity);
                assertEquals("yes", field(activity, key).getString("value"));
                assertProblemNotice(activity, "prompt_for_prep_eligibility",
                        sw ? "Mteja huyu anastahili kupewa PrEP." : "This client is eligible for PrEP");
                assertFalse(row(activity, "prompt_for_prep_ineligibility").isShown());
            }
        }
    }

    @Test
    public void runtimePrefillAndRestrictionUseProblemsAndRenderOnceInBothLanguages() throws Exception {
        for (String language : LANGUAGES) {
            JSONObject form = screening(language);
            Application app = RuntimeEnvironment.getApplication();
            assertTrue(PrEPScreeningStiPrefill.addReviewNotice(form, app));
            assertTrue(PrEPScreeningStiPrefill.addReviewNotice(form, app));
            var reasons = Set.of(PrEPScreeningInjectableRestriction.Reason.NEPHROTOXIC_MEDICINE);
            PrEPInitiationRestrictionNotice.appendAcceptedScreening(form, reasons, app);
            String prefill = language.equals("sw")
                    ? "Baadhi ya majibu yamejazwa kutoka taarifa zilizokwisha rekodiwa. Yahakiki na ubadilishe kama inahitajika."
                    : "Some answers were filled in from information already recorded. Check them and change if needed.";
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                settle(activity);
                assertProblemNotice(activity, "marp_prefill_prompt", prefill);
                assertProblemNotice(activity, "prep_screening_injectable_only_notice",
                        PrEPInitiationRestrictionNotice.acceptedScreeningMessage(reasons, app));
            }
        }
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

    static void assertProblemNotice(KvpJsonWizardFormActivity activity, String key, String prompt) {
        ToasterLinearLayout referral = widget(activity, ToasterLinearLayout.class, key, null);
        TextView text = assertProblemWidget(referral);
        assertTrue(text.isShown());
        assertEquals(prompt, text.getText().toString());
        assertEquals(1, countVisibleText(activity.findViewById(R.id.container), prompt));
    }

    private static TextView assertProblemWidget(View row) {
        View panel = row.findViewById(R.id.toaster_notes_layout);
        ImageView icon = row.findViewById(R.id.toaster_notes_image);
        assertEquals(R.drawable.toaster_notes_danger, Shadows.shadowOf(panel.getBackground()).getCreatedFromResId());
        assertEquals(R.drawable.ic_icon_danger, Shadows.shadowOf(icon.getDrawable()).getCreatedFromResId());
        assertEquals(View.GONE, row.findViewById(R.id.toaster_notes_info).getVisibility());
        return row.findViewById(R.id.toaster_notes_text);
    }

    private static void assertHistory(KvpJsonWizardFormActivity activity, String condition,
                                      String evidence, boolean applicable, boolean known) {
        for (String reason : List.of("unverified", "legacy")) {
            View note = widget(activity, ToasterLinearLayout.class, condition + "_" + reason + "_treatment", null);
            assertEquals(applicable && evidence.equals(reason), note.isShown());
            TextView text = assertProblemWidget(note);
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

    private static View row(KvpJsonWizardFormActivity activity, String key) {
        return widget(activity, View.class, key, null);
    }

    private static JSONObject field(KvpJsonWizardFormActivity activity, String key) throws Exception {
        return JsonFormUtils.getFieldJSONObject(
                activity.getmJSONObject().getJSONObject("step1").getJSONArray("fields"), key);
    }

    private static JSONObject screening(String language) throws Exception {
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

    private static void settle(KvpJsonWizardFormActivity activity) throws Exception {
        for (int i = 0; i < 2; i++) {
            CountDownLatch queued = new CountDownLatch(1);
            activity.getAppExecutors().diskIO().execute(queued::countDown);
            assertTrue(queued.await(5, TimeUnit.SECONDS));
            Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
        }
    }
}
