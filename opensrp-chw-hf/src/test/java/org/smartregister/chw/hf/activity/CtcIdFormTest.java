package org.smartregister.chw.hf.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.graphics.Color;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.domain.Form;
import com.vijay.jsonwizard.fragments.JsonFormFragment;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.ParameterizedRobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.fakes.RoboMenuItem;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowLooper;
import org.smartregister.chw.hf.actionhelper.kvp.KvpHtsActionHelper;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.family.activity.FamilyWizardFormActivity;
import org.smartregister.util.JsonFormUtils;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import io.github.softmedtanzania.MaskedEditText;

@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class CtcIdFormTest {
    private static final String RAW = "01020304000123";
    private static final String DASHED = "01-02-0304-000123";

    private final String language;

    public CtcIdFormTest(String language) {
        this.language = language;
    }

    @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
    public static Object[][] languages() {
        return new Object[][]{{"en"}, {"sw"}};
    }

    @Test
    public void screeningMasksAndValidatesCtcIdOnlyForPositiveEnrolledClients() throws Exception {
        String key = "prep_ctc_id";
        JSONObject screening = load("prep_screening", language);
        try (ActivityController<KvpJsonWizardFormActivity> controller =
                     open(KvpJsonWizardFormActivity.class, screening)) {
            KvpJsonWizardFormActivity activity = controller.get();
            MaskedEditText input = input(activity, key);
            assertFalse(input.isShown());
            select(activity, "prep_hiv_testing", "tested_received_results");
            select(activity, "prep_hiv_result", "negative");
            assertFalse(input.isShown());
            select(activity, "prep_hiv_result", "positive");
            select(activity, "prep_ctc_enrolled", "no");
            assertFalse(input.isShown());
            select(activity, "prep_ctc_enrolled", "yes");
            TextView caption = assertRequiredCaption(input, language);
            select(activity, "prep_ctc_enrolled", "no");
            assertFalse(caption.isShown());
            select(activity, "prep_ctc_enrolled", "yes");

            select(activity, "diabetes_screening", "not_screened");
            select(activity, "hypertension_screening", "not_screened");
            select(activity, "kidney_disease", "no_disease");
            select(activity, "nephrotoxic_drugs", "no");
            select(activity, "diabetes", "not_diabetic");
            select(activity, "health_edu_sti_provided", "no");
            select(activity, "sti_rti_screening", "negative");
            ((EditText) activity.getFormDataView("step1:client_weight")).setText("60");
            settle(activity);
            select(activity, "acute_hiv", "no");

            exerciseMask(activity, key, language);
            assertReopens(KvpJsonWizardFormActivity.class, save(activity), key, language);
        }
    }

    @Test
    public void htsMasksAndValidatesCtcIdOnlyAfterPositiveResultAndCtcService() throws Exception {
        String key = "ctc_number";
        JSONObject hts = load("kvp_hts", language);
        KvpHtsActionHelper helper = new KvpHtsActionHelper("");
        helper.onJsonFormLoaded(hts.toString(), RuntimeEnvironment.getApplication(), Map.of());
        try (ActivityController<MarpHtsFormActivity> controller =
                     open(MarpHtsFormActivity.class, new JSONObject(helper.getPreProcessed()))) {
            MarpHtsFormActivity activity = controller.get();
            MaskedEditText input = input(activity, key);
            assertFalse(input.isShown());
            select(activity, "tested_hiv", "yes");
            select(activity, "previous_hiv_testing_method", "hiv_cv_test");
            select(activity, "testing_site", "facility");
            select(activity, "hiv_status", "negative");
            assertFalse(input.isShown());
            select(activity, "hiv_status", "positive");
            assertFalse(input.isShown());
            select(activity, "ctc_services", "enrolled_and_on_arv");
            TextView caption = assertRequiredCaption(input, language);
            select(activity, "hiv_status", "negative");
            assertFalse(caption.isShown());
            select(activity, "hiv_status", "positive");
            select(activity, "ctc_services", "enrolled_and_on_arv");
            select(activity, "kits_distributed", "no");

            exerciseMask(activity, key, language);
            assertReopens(MarpHtsFormActivity.class, save(activity), key, language);
        }
    }

    private static void exerciseMask(FamilyWizardFormActivity activity, String key, String language) throws Exception {
        MaskedEditText field = input(activity, key);
        assertTrue(field.isShown() && field.isEnabled());
        assertRequiredCaption(field, language);
        assertEquals("", field.getRawText());
        assertRejected(activity, field, language, true);

        field.requestFocus();
        InputConnection keyboard = field.onCreateInputConnection(new EditorInfo());
        assertNotNull(keyboard);
        keyboard.commitText("0", 1);
        keyboard.commitText("1", 1);
        assertEquals("01-", field.getText().toString());
        keyboard.commitText("x+-.", 1);
        assertEquals("01-", field.getText().toString());
        for (int index = 2; index < RAW.length() - 1; index++) {
            keyboard.commitText(RAW.substring(index, index + 1), 1);
        }
        assertEquals("01-02-0304-00012", field.getText().toString());
        assertRejected(activity, field, language, false);

        keyboard.commitText("3", 1);
        assertEquals(DASHED, field.getText().toString());
        keyboard.commitText("4", 1);
        assertEquals(DASHED, field.getText().toString());
        assertEquals(RAW, field.getRawText());
        assertRequiredCaption(field, language);
    }

    private static TextView assertRequiredCaption(MaskedEditText field, String language) {
        String caption = "sw".equals(language) ? "Namba ya CTC (CTC ID #) *" : "CTC ID # *";
        ViewGroup row = (ViewGroup) field.getParent();
        TextView label = null;
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            if (child instanceof TextView && child.getLabelFor() == field.getId()) {
                assertNull("Duplicate CTC caption", label);
                label = (TextView) child;
            }
        }
        assertNotNull("Required CTC caption for " + field.getTag(R.id.key) + " in " + language
                + ", widget hint was " + field.getHint(), label);
        assertTrue(label.isShown());
        assertEquals(caption, label.getText().toString());
        Spanned text = (Spanned) label.getText();
        ForegroundColorSpan[] colors = text.getSpans(0, text.length(), ForegroundColorSpan.class);
        assertEquals(1, colors.length);
        assertEquals(Color.RED, colors[0].getForegroundColor());
        assertEquals(text.length() - 1, text.getSpanStart(colors[0]));
        assertEquals(text.length(), text.getSpanEnd(colors[0]));
        assertTrue(label.getHeight() > 0);
        assertTrue("Caption must be above the mask input", label.getBottom() <= field.getTop());
        assertEquals("______________", field.getHint().toString());
        return label;
    }

    private static void assertReopens(Class<? extends FamilyWizardFormActivity> entry,
                                      JSONObject saved, String key, String language) throws Exception {
        assertEquals(DASHED, field(saved, key).getString("value"));
        Event event = new Event();
        JsonFormUtils.addObservation(event, field(saved, key));
        Obs observation = event.getObs().get(0);
        assertEquals(key, observation.getFieldCode());
        assertEquals(key, observation.getFormSubmissionField());
        assertEquals(List.of(DASHED), observation.getValues());

        for (String stored : List.of(RAW, DASHED)) {
            field(saved, key).put("value", stored);
            try (ActivityController<? extends FamilyWizardFormActivity> reopened = open(entry, saved)) {
                MaskedEditText input = input(reopened.get(), key);
                assertTrue(input.isShown());
                assertRequiredCaption(input, language);
                assertEquals(DASHED, input.getText().toString());
                assertEquals(DASHED, field(save(reopened.get()), key).getString("value"));
            }
        }
        for (String invalid : List.of(RAW + "4", "x" + RAW)) {
            field(saved, key).put("value", invalid);
            try (ActivityController<? extends FamilyWizardFormActivity> reopened = open(entry, saved)) {
                MaskedEditText input = input(reopened.get(), key);
                assertEquals("", input.getRawText());
                assertRejected(reopened.get(), input, language, true);
            }
        }
    }

    private static void assertRejected(FamilyWizardFormActivity activity, MaskedEditText input, String language,
                                       boolean empty) throws Exception {
        tapSave(activity);
        assertNull(Shadow.<ShadowActivity>extract(activity).getResultIntent());
        String message = empty
                ? ("sw".equals(language) ? "Weka namba ya CTC" : "Enter a CTC ID #")
                : ("sw".equals(language) ? "Namba ya CTC lazima iwe na tarakimu 14 (00-00-0000-000000)"
                        : "CTC ID must have 14 digits (00-00-0000-000000)");
        assertEquals(message, input.getError().toString());
    }

    private static JSONObject save(FamilyWizardFormActivity activity) throws Exception {
        JsonFormFragment fragment = tapSave(activity);
        ShadowActivity result = Shadow.extract(activity);
        assertEquals(fragment.getPresenter().getInvalidFields().keySet().toString(),
                Activity.RESULT_OK, result.getResultCode());
        return new JSONObject(result.getResultIntent().getStringExtra("json"));
    }

    private static JsonFormFragment tapSave(FamilyWizardFormActivity activity) throws Exception {
        JsonFormFragment fragment = (JsonFormFragment) activity.getSupportFragmentManager()
                .findFragmentById(R.id.container);
        fragment.onOptionsItemSelected(new RoboMenuItem(R.id.action_save));
        settle(activity);
        return fragment;
    }

    private static MaskedEditText input(FamilyWizardFormActivity activity, String key) {
        MaskedEditText field = (MaskedEditText) activity.getFormDataView("step1:" + key);
        assertEquals("mask_edit_text", field.getTag(R.id.type));
        return field;
    }

    private static void select(FamilyWizardFormActivity activity, String key, String option) throws Exception {
        RadioGroup group = (RadioGroup) activity.getFormDataView("step1:" + key);
        assertNotNull(key, group);
        for (int index = 0; index < group.getChildCount(); index++) {
            View candidate = group.getChildAt(index);
            if (option.equals(candidate.getTag(R.id.childKey))) {
                RadioButton choice = candidate.findViewById((int) candidate.getTag(R.id.native_radio_button_view_id));
                assertTrue(key + " / " + option, choice.isShown() && choice.isEnabled());
                choice.performClick();
                settle(activity);
                return;
            }
        }
        throw new AssertionError(key + " / " + option);
    }

    private static JSONObject field(JSONObject form, String key) throws Exception {
        return getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), key);
    }

    private static JSONObject load(String form, String language) throws Exception {
        RuntimeEnvironment.setQualifiers(language);
        Application app = RuntimeEnvironment.getApplication();
        PreferenceManager.getDefaultSharedPreferences(app).edit().putString("locale", language).commit();
        try (InputStream asset = app.getAssets().open("json.form/" + form + ".json")) {
            return new JSONObject(NativeFormLangUtils.getTranslatedString(
                    new String(asset.readAllBytes(), StandardCharsets.UTF_8), app));
        }
    }

    private static <T extends FamilyWizardFormActivity> ActivityController<T> open(Class<T> entry, JSONObject json)
            throws Exception {
        Form options = new Form();
        options.setWizard(false);
        options.setActionBarBackground(org.smartregister.chw.core.R.color.family_actionbar);
        Intent intent = new Intent().putExtra("json", json.toString()).putExtra("form", options)
                .putExtra(org.smartregister.family.util.Constants.WizardFormActivity.EnableOnCloseDialog, false);
        ActivityController<T> controller = Robolectric.buildActivity(entry, intent);
        controller.get().setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
        controller.setup();
        settle(controller.get());
        return controller;
    }

    private static void settle(FamilyWizardFormActivity activity) throws Exception {
        for (int i = 0; i < 2; i++) {
            CountDownLatch queued = new CountDownLatch(1);
            activity.getAppExecutors().diskIO().execute(queued::countDown);
            assertTrue(queued.await(5, TimeUnit.SECONDS));
            Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
        }
    }
}
