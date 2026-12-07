package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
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
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.JsonFormUtils;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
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
                assertReferral(activity, "diabetes_high", prompt);

                select(activity, "diabetes_screening", "already_has_diabetes");
                enter(activity, "diabetes_glucose_known", "11.0");
                assertFalse(row(activity, "diabetes_high").isShown());
                enter(activity, "diabetes_glucose_known", "11.1");
                assertReferral(activity, "diabetes_high", prompt);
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
                assertReferral(activity, "hypertension_high", prompt);
                enter(activity, "hypertension_systolic_screened", "140");
                assertFalse(row(activity, "hypertension_high").isShown());
                enter(activity, "hypertension_diastolic_screened", "91");
                assertReferral(activity, "hypertension_high", prompt);

                select(activity, "hypertension_screening", "already_has_hypertension");
                enter(activity, "hypertension_systolic_known", "141");
                enter(activity, "hypertension_diastolic_known", "91");
                assertFalse(row(activity, "hypertension_high").isShown());
            }
        }
    }

    @Test
    public void historyShowsOnlyTheApplicableInlineNoteOrTreatmentQuestionInBothLanguages() throws Exception {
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

    private static void assertReferral(KvpJsonWizardFormActivity activity, String key, String prompt) {
        View referral = row(activity, key);
        TextView text = referral.findViewById(R.id.label_text);
        ImageView icon = referral.findViewById(R.id.label_info);
        assertTrue(text.isShown());
        assertEquals(prompt, text.getText().toString());
        assertTrue(icon.isShown());
        assertNotNull(icon.getDrawable());
        assertEquals(prompt, icon.getTag(R.id.label_dialog_info));
        assertNull(referral.findViewById(R.id.toaster_notes_layout));
        assertEquals(1, countVisibleText(activity.findViewById(R.id.container), prompt));
    }

    private static void assertHistory(KvpJsonWizardFormActivity activity, String condition,
                                      String evidence, boolean applicable, boolean known) {
        for (String reason : List.of("unverified", "legacy")) {
            View note = row(activity, condition + "_" + reason + "_treatment");
            assertEquals(applicable && evidence.equals(reason), note.isShown());
            assertFalse(note.findViewById(R.id.label_info).isShown());
            assertNull(note.findViewById(R.id.toaster_notes_layout));
            if (note.isShown()) {
                TextView text = note.findViewById(R.id.label_text);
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
