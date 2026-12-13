package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPInitiationActionHelper.NOT_INITIATED_REASONS;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.TextView;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.customviews.DatePickerDialog;
import com.vijay.jsonwizard.domain.Form;
import com.vijay.jsonwizard.fragments.JsonFormFragment;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.fakes.RoboMenuItem;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowLooper;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningPresentationTest;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.hf.activity.PrEPVisitActivity;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPPreferredTypeFormTest {

    static final String PREFERENCE = "prep_preferred_type";
    static final String SPECIFICATION = "prep_preferred_type_other_specification";
    static final String DRUG = "prep_drug_offered";
    private static final String STATUS = "prep_status_not_discontinued";
    private static final String PRIOR_DATE = "original_prep_initiation_date_for_continuing_clients";

    @Test
    public void initiationWizardKeepsLocalizedToolbarAndStepHeadingsInBothLanguages() throws Exception {
        for (String language : List.of("en", "sw")) {
            boolean sw = "sw".equals(language);
            String toolbar = sw ? "Kuanzishwa dawa Kinga" : "PrEP Initiation";
            String status = sw ? "Hali ya PrEP" : "PrEP Status";
            String details = sw ? "Maelezo ya kuanzishwa kwa PrEP" : "Initiation Details";
            JSONObject form = translatedForm(language);
            try (ActivityController<KvpJsonWizardFormActivity> controller = openFromVisit(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                assertWizardTitles(activity, toolbar, status);
                select(activity, STATUS, "initiated");
                next(activity);
                assertWizardTitles(activity, toolbar, details);
                click(activity.findViewById(R.id.previous));
                assertWizardTitles(activity, toolbar, status);
                controller.recreate();
                idle();
                assertWizardTitles(controller.get(), toolbar, status);
            }

            PrEPDispensing.prepareHistoryInitiation(form, true);
            try (ActivityController<KvpJsonWizardFormActivity> controller = openFromVisit(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                assertWizardTitles(activity, toolbar, status);
                select(activity, STATUS, "not_initiated");
                click(widget(activity, CheckBox.class, NOT_INITIATED_REASONS, "out_of_stock"));
                next(activity);
                assertWizardTitles(activity, toolbar, details);
                click(activity.findViewById(R.id.previous));
                assertWizardTitles(activity, toolbar, status);
            }
        }
    }

    private static ActivityController<KvpJsonWizardFormActivity> openFromVisit(JSONObject form) {
        PrEPVisitActivity visit = Robolectric.buildActivity(PrEPVisitActivity.class).get();
        visit.startFormActivity(form);
        var launched = Shadow.<ShadowActivity>extract(visit).getNextStartedActivityForResult();
        assertNotNull(launched);
        ActivityController<KvpJsonWizardFormActivity> controller =
                Robolectric.buildActivity(KvpJsonWizardFormActivity.class, launched.intent);
        controller.get().setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
        controller.setup();
        idle();
        return controller;
    }

    private static void assertWizardTitles(KvpJsonWizardFormActivity activity, String toolbar, String heading) {
        assertEquals(toolbar, activity.getToolbar().getTitle().toString());
        TextView stepTitle = activity.findViewById(R.id.step_title);
        assertTrue(stepTitle.isShown());
        assertEquals(heading, stepTitle.getText().toString());
    }

    @Test
    public void issue346OnlyShowsCurrentKidneyRemindersForTheOralRoute() throws Exception {
        for (String language : List.of("en", "sw")) {
            for (String expected : List.of("not_screened", "pending", "")) {
                JSONObject form = translatedForm(language);
                form.getJSONObject("global").put("prep_crcl_oral_reminder", expected);
                try (var controller = open(form)) {
                    KvpJsonWizardFormActivity activity = controller.get();
                    select(activity, STATUS, "initiated");
                    next(activity);
                    PrEPScreeningPresentationTest.settle(activity);
                    select(activity, PREFERENCE, "oral_prep");
                    PrEPScreeningPresentationTest.settle(activity);
                    assertEquals("not_screened".equals(expected),
                            widget(activity, View.class, "prep_known_kidney_check", null).isShown());
                    assertEquals("pending".equals(expected),
                            widget(activity, View.class, "prep_known_kidney_pending", null).isShown());
                    select(activity, PREFERENCE, "len_injection");
                    PrEPScreeningPresentationTest.settle(activity);
                    assertFalse(widget(activity, View.class, "prep_known_kidney_check", null).isShown());
                    assertFalse(widget(activity, View.class, "prep_known_kidney_pending", null).isShown());
                }
            }
        }
    }

    @Test
    public void issue348RendersBothBilingualMedicinesRemindersOnlyForOral() throws Exception {
        for (String language : List.of("en", "sw")) {
            boolean sw = "sw".equals(language);
            assertIssue348OralReminder(language, "no", "no", "", "prep_crcl_medicines_check",
                    sw ? "Mteja anatumia dawa zinazoathiri figo: pima serum creatinine kabla ya kumpa PrEP ya vidonge."
                            : "Client uses medicines that affect the kidneys: check serum creatinine before giving oral PrEP.");
            assertIssue348OralReminder(language, "no", "yes", "no", "prep_crcl_medicines_pending",
                    sw ? "Mteja anatumia dawa zinazoathiri figo na majibu ya creatinine bado yanasubiriwa: fuatilia majibu maabara."
                            : "Client uses medicines that affect the kidneys and the creatinine result is still pending: follow up the result with the laboratory.");
            assertIssue348OralReminder(language, "yes", "no", "", "prep_known_kidney_check",
                    sw ? "Mteja ana ugonjwa wa figo unaojulikana: pima serum creatinine kabla ya kumpa PrEP ya vidonge."
                            : "Client has known kidney disease: check serum creatinine before giving oral PrEP.");
            assertIssue348OralReminder(language, "yes", "yes", "no", "prep_known_kidney_pending",
                    sw ? "Mteja ana ugonjwa wa figo unaojulikana na majibu ya creatinine bado yanasubiriwa: fuatilia majibu maabara."
                            : "Client has known kidney disease and the creatinine result is still pending: follow up the result with the laboratory.");
            assertIssue348OralReminder(language, "no", "yes", "yes", "", "");
        }
    }

    private void assertIssue348OralReminder(String language, String disease, String tested, String given,
                                            String expectedKey, String expectedText) throws Exception {
        var screening = new Event();
        screening.addObs(screeningAnswer("prep_known_kidney_disease", disease));
        screening.addObs(screeningAnswer("nephrotoxic_drugs", "yes"));
        screening.addObs(screeningAnswer("tested_crcl", tested));
        if (!given.isEmpty()) {
            screening.addObs(screeningAnswer("crcl_result_given", given));
        }
        var form = translatedForm(language);
        form.getJSONObject("global").put("prep_crcl_oral_reminder", PrEPCreatinineCapture.oralReminder(screening));
        try (var controller = open(form)) {
            var activity = controller.get();
            select(activity, STATUS, "initiated");
            next(activity);
            PrEPScreeningPresentationTest.settle(activity);
            var keys = List.of("prep_crcl_medicines_check", "prep_crcl_medicines_pending",
                    "prep_known_kidney_check", "prep_known_kidney_pending");
            select(activity, PREFERENCE, "oral_prep");
            PrEPScreeningPresentationTest.settle(activity);
            for (String key : keys) {
                var reminder = (TextView) widget(activity, View.class, key, null).findViewById(R.id.toaster_notes_text);
                assertEquals(key, key.equals(expectedKey), reminder.isShown());
                if (key.equals(expectedKey)) {
                    assertEquals(expectedText, reminder.getText().toString());
                }
            }
            select(activity, DRUG, "tdf_ftc");
            assertTrue(widget(activity, RadioButton.class, DRUG, "tdf_ftc").isChecked());
            select(activity, PREFERENCE, "len_injection");
            PrEPScreeningPresentationTest.settle(activity);
            for (String key : keys) {
                assertFalse(key, widget(activity, View.class, key, null).isShown());
            }
        }
    }

    private static Obs screeningAnswer(String key, String value) {
        return new Obs("concept", "text", key, "", List.of(value), List.of(), null, key);
    }

    @Test
    public void otherIsRequiredAndClearsWhenChoiceChangesInEnglish() throws Exception {
        requiredAndClears("en", "What type of PrEP does the client prefer?",
                List.of("Oral PrEP (tablets)", "LEN (injection)", "Other"),
                "Please specify the preferred PrEP type", "Sample: A  + B.");
    }

    @Test
    public void otherIsRequiredAndClearsWhenChoiceChangesInKiswahili() throws Exception {
        requiredAndClears("sw", "Mteja anapendelea aina gani ya PrEP?",
                List.of("PrEP ya Vidonge", "LEN (sindano)", "Nyingine"),
                "Tafadhali taja aina ya PrEP aliyochagua mteja", "Mfano: A  na B.");
    }

    @Test
    public void showsPreferenceForDispensingStatusesOnlyInBothLanguages() throws Exception {
        for (String language : List.of("en", "sw")) {
            for (String status : List.of("initiated", "continuing", "re_start", "not_initiated", "discontinued_quit")) {
                boolean restart = "re_start".equals(status);
                JSONObject form = translatedForm(language);
                if (restart) {
                    form.getJSONObject("global").put("prep_status", "discontinued_quit");
                }
                try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                    KvpJsonWizardFormActivity activity = controller.get();
                    select(activity, restart ? "prep_status_was_discontinued" : STATUS, status);
                    if (restart || "continuing".equals(status)) {
                        chooseDate(activity, PRIOR_DATE, LocalDate.now().minusDays(7));
                    }
                    if ("not_initiated".equals(status)) {
                        click(widget(activity, CheckBox.class, NOT_INITIATED_REASONS, "out_of_stock"));
                    }
                    next(activity);
                    boolean dispensing = List.of("initiated", "continuing", "re_start").contains(status);
                    assertEquals(language + "/" + status, dispensing,
                            widget(activity, RadioButton.class, PREFERENCE, "other").isShown());
                    assertFalse(widget(activity, EditText.class, SPECIFICATION, null).isShown());
                }
            }
        }
    }

    @Test
    public void exactLegacyMedicineReopensAsLenAndSavesItsOriginalCode() throws Exception {
        for (String language : List.of("en", "sw")) {
            JSONObject form = translatedForm(language);
            PrEPDispensing.restoreLegacyMedicine(form);
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                select(activity, STATUS, "initiated");
                next(activity);
                RadioButton medicine = widget(activity, RadioButton.class, DRUG, "injectable");
                assertTrue(medicine.isChecked());
                assertEquals("LEN", medicine.getText().toString());
                assertFalse(widget(activity, EditText.class, PrEPDispensing.PILLS, null).isShown());
                select(activity, PREFERENCE, "oral_prep");
                chooseDate(activity, PrEPDispensing.DATE, LocalDate.now());
                widget(activity, EditText.class, PrEPDispensing.DAYS, null).setText("365");
                chooseDate(activity, "next_visit_date", LocalDate.now().plusDays(60));
                JSONObject saved = save(activity);
                assertEquals("injectable", field(saved, DRUG).getString("value"));
                assertEquals("oral_prep", field(saved, PREFERENCE).getString("value"));
            }
        }
    }

    @Test
    public void dispensingOtherRequiresItsOwnSpecification() throws Exception {
        for (String language : List.of("en", "sw")) {
            JSONObject form = translatedForm(language);
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                select(activity, STATUS, "initiated");
                next(activity);
                select(activity, PREFERENCE, "len_injection");
                select(activity, DRUG, "other_drugs");
                select(activity, DRUG, "tdf_ftc");
                assertFalse(widget(activity, EditText.class, PrEPDispensing.OTHER_DRUG, null).isShown());
                select(activity, DRUG, "other_drugs");
                chooseDate(activity, PrEPDispensing.DATE, LocalDate.now());
                widget(activity, EditText.class, PrEPDispensing.PILLS, null).setText("30");
                widget(activity, EditText.class, PrEPDispensing.DAYS, null).setText("1");
                chooseDate(activity, "next_visit_date", LocalDate.now().plusDays(60));
                assertRejected(activity, PrEPDispensing.OTHER_DRUG,
                        field(form, PrEPDispensing.OTHER_DRUG).getJSONObject("v_required").getString("err"));
                widget(activity, EditText.class, PrEPDispensing.OTHER_DRUG, null).setText("Other medicine, sample");
                JSONObject saved = save(activity);
                assertEquals("other_drugs", field(saved, DRUG).getString("value"));
                assertEquals("Other medicine, sample", field(saved, PrEPDispensing.OTHER_DRUG).getString("value"));
                assertEquals("len_injection", field(saved, PREFERENCE).getString("value"));
            }
        }
    }

    private void requiredAndClears(String language, String prompt, List<String> labels,
                                  String required, String exactText) throws Exception {
        JSONObject form = translatedForm(language);
        JSONArray fields = form.getJSONObject("step2").getJSONArray("fields");
        int preferenceIndex = indexOf(fields, PREFERENCE);
        int specificationIndex = indexOf(fields, SPECIFICATION);
        assertTrue(preferenceIndex < specificationIndex && specificationIndex < indexOf(fields, DRUG));
        JSONObject preference = fields.getJSONObject(preferenceIndex);
        assertEquals(prompt, preference.getString("label"));

        try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
            KvpJsonWizardFormActivity activity = controller.get();
            select(activity, STATUS, "initiated");
            next(activity);
            List<String> keys = List.of("oral_prep", "len_injection", "other");
            for (int i = 0; i < keys.size(); i++) {
                assertEquals(labels.get(i), widget(activity, RadioButton.class, PREFERENCE, keys.get(i))
                        .getText().toString());
            }
            RadioButton medicine = widget(activity, RadioButton.class, DRUG, "len");
            assertEquals("LEN", medicine.getText().toString());
            assertFalse(medicine.isChecked());
            assertNull(findWidget(activity.findViewById(R.id.container), RadioButton.class, DRUG, "injectable"));
            select(activity, DRUG, "len");
            assertFalse(widget(activity, EditText.class, PrEPDispensing.PILLS, null).isShown());
            assertEquals("", widget(activity, EditText.class, PrEPDispensing.DAYS, null).getText().toString());
            chooseDate(activity, PrEPDispensing.DATE, LocalDate.now());
            widget(activity, EditText.class, PrEPDispensing.DAYS, null).setText("30");
            chooseDate(activity, "next_visit_date", LocalDate.now().plusDays(60));
            assertRejected(activity, PREFERENCE, preference.getJSONObject("v_required").getString("err"));

            EditText specification = widget(activity, EditText.class, SPECIFICATION, null);
            assertFalse(specification.isShown());
            select(activity, PREFERENCE, "other");
            assertTrue(specification.isShown() && specification.isEnabled());
            assertRejected(activity, SPECIFICATION, required);
            for (String blank : List.of("  \t ", "\u00a0\u2003")) {
                specification.setText(blank);
                assertRejected(activity, SPECIFICATION, required);
            }
            specification.setText(exactText);
            assertEquals(exactText, field(activity.getmJSONObject(), SPECIFICATION).getString("value"));
            select(activity, PREFERENCE, "len_injection");
            assertFalse(specification.isShown());
            assertEquals("", specification.getText().toString());
            assertEquals("", field(activity.getmJSONObject(), SPECIFICATION).optString("value"));

            select(activity, PREFERENCE, "other");
            assertEquals("", specification.getText().toString());
            assertRejected(activity, SPECIFICATION, required);
            String paddedText = "  " + exactText + "  ";
            specification.setText(paddedText);
            assertEquals(paddedText, specification.getText().toString());

            JSONObject saved = save(activity);
            assertEquals("other", field(saved, PREFERENCE).getString("value"));
            assertEquals(exactText, field(saved, SPECIFICATION).getString("value"));
            JSONObject drug = field(saved, DRUG);
            assertEquals("len", drug.getString("value"));
            assertEquals("len", drug.getJSONArray("options").getJSONObject(1).getString("openmrs_entity_id"));
        }
    }

    static JSONObject translatedForm(String language) throws Exception {
        RuntimeEnvironment.setQualifiers(language);
        Application application = RuntimeEnvironment.getApplication();
        PreferenceManager.getDefaultSharedPreferences(application).edit().putString("locale", language).commit();
        try (InputStream input = application.getAssets().open("json.form/prep_initiation.json")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int count; (count = input.read(buffer)) != -1;) {
                bytes.write(buffer, 0, count);
            }
            JSONObject form = new JSONObject(NativeFormLangUtils.getTranslatedString(
                    new String(bytes.toByteArray(), StandardCharsets.UTF_8), application));
            form.getJSONObject("global").put("sex", "Male").put("prep_status", "");
            return form;
        }
    }

    public static ActivityController<KvpJsonWizardFormActivity> open(JSONObject form) {
        Form options = new Form();
        options.setWizard(true);
        options.setActionBarBackground(org.smartregister.chw.core.R.color.family_actionbar);
        options.setNavigationBackground(org.smartregister.chw.core.R.color.family_navigation);
        Intent intent = new Intent().putExtra("json", form.toString()).putExtra("form", options)
                .putExtra(org.smartregister.family.util.Constants.WizardFormActivity.EnableOnCloseDialog, false);
        ActivityController<KvpJsonWizardFormActivity> controller =
                Robolectric.buildActivity(KvpJsonWizardFormActivity.class, intent);
        controller.get().setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
        controller.setup();
        idle();
        return controller;
    }

    static void next(KvpJsonWizardFormActivity activity) {
        click(activity.findViewById(R.id.next));
    }

    public static void select(KvpJsonWizardFormActivity activity, String field, String option) {
        click(widget(activity, RadioButton.class, field, option));
    }

    static void chooseDate(KvpJsonWizardFormActivity activity, String field, LocalDate date) throws Exception {
        CountDownLatch queued = new CountDownLatch(1);
        activity.getAppExecutors().diskIO().execute(queued::countDown);
        assertTrue(queued.await(5, TimeUnit.SECONDS));
        idle();
        click(widget(activity, EditText.class, field, null));
        DatePickerDialog dialog = (DatePickerDialog) activity.getFragmentManager().findFragmentByTag("DatePickerFactory");
        assertNotNull(dialog);
        dialog.getDatePicker().updateDate(date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth());
        click(dialog.getView().findViewById(R.id.ok_button));
    }

    public static void assertRejected(KvpJsonWizardFormActivity activity, String key, String message) {
        menu(activity, R.id.action_save);
        assertNull(Shadow.<ShadowActivity>extract(activity).getResultIntent());
        assertTrue(fragment(activity).getPresenter().getInvalidFields().entrySet().stream()
                .anyMatch(entry -> entry.getKey().endsWith(":" + key)
                        && message.equals(entry.getValue().getErrorMessage())));
    }

    public static JSONObject save(KvpJsonWizardFormActivity activity) throws Exception {
        menu(activity, R.id.action_save);
        ShadowActivity result = Shadow.extract(activity);
        assertEquals(fragment(activity).getPresenter().getInvalidFields().keySet().toString(),
                Activity.RESULT_OK, result.getResultCode());
        return new JSONObject(result.getResultIntent().getStringExtra("json"));
    }

    private static JsonFormFragment fragment(KvpJsonWizardFormActivity activity) {
        return (JsonFormFragment) activity.getSupportFragmentManager().findFragmentById(R.id.container);
    }

    private static void menu(KvpJsonWizardFormActivity activity, int action) {
        fragment(activity).onOptionsItemSelected(new RoboMenuItem(action));
        idle();
    }

    private static void click(View view) {
        assertTrue(view.isShown() && view.isEnabled());
        view.performClick();
        idle();
    }

    private static void idle() {
        Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
    }

    static JSONObject field(JSONObject form, String key) throws Exception {
        JSONArray fields = form.getJSONObject("step2").getJSONArray("fields");
        return fields.getJSONObject(indexOf(fields, key));
    }

    private static int indexOf(JSONArray fields, String key) throws Exception {
        for (int i = 0; i < fields.length(); i++) {
            if (key.equals(fields.getJSONObject(i).getString("key"))) {
                return i;
            }
        }
        throw new AssertionError("Missing form field " + key);
    }

    public static <T extends View> T widget(KvpJsonWizardFormActivity activity, Class<T> type, String key, String option) {
        T result = findWidget(activity.findViewById(R.id.container), type, key, option);
        assertNotNull(key + " / " + option, result);
        return result;
    }

    private static <T extends View> T findWidget(View view, Class<T> type, String key, String option) {
        if (type.isInstance(view) && key.equals(view.getTag(R.id.key))
                && (option == null || option.equals(view.getTag(R.id.childKey)))) {
            return type.cast(view);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                T result = findWidget(group.getChildAt(i), type, key, option);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }
}
