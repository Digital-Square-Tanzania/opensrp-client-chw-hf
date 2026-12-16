package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.assertRejected;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.chooseDate;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.next;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.open;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.save;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.select;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.widget;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.text.InputFilter;
import android.text.SpannableString;
import android.text.method.DigitsKeyListener;
import android.text.method.KeyListener;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import com.rengwuxian.materialedittext.MaterialEditText;
import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.constants.JsonFormConstants;
import com.vijay.jsonwizard.domain.Form;
import com.vijay.jsonwizard.fragments.JsonFormFragment;
import com.vijay.jsonwizard.utils.FormUtils;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;
import com.vijay.jsonwizard.utils.Utils;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.ParameterizedRobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.fakes.RoboMenuItem;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;
import org.smartregister.CoreLibrary;
import org.smartregister.chw.core.utils.CoreConstants;
import org.smartregister.chw.hf.HealthFacilityApplication;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.activity.AllClientsMemberProfileActivity;
import org.smartregister.chw.hf.activity.AllClientsRegisterActivity;
import org.smartregister.chw.hf.activity.HivstProfileActivity;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.hf.activity.KvpTestResultsViewActivity;
import org.smartregister.chw.hf.activity.PrEPRegistrationFormActivity;
import org.smartregister.chw.hf.activity.PrEPVisitActivity;
import org.smartregister.chw.hf.activity.PrepTestResultsViewActivity;
import org.smartregister.chw.hf.dao.PrepCreatinineResults;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.hf.fragment.PrepHepatitisTestResultsFragment;
import org.smartregister.family.FamilyLibrary;
import org.smartregister.family.activity.FamilyWizardFormActivity;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(application = Application.class, sdk = 34)
public class PrEPValidationLocaleFormTest {
    private static final String TYPES = "type_of_issued_condoms";
    private static final String MALE = "number_of_male_condoms_issued";
    private static final String FEMALE = "number_of_female_condoms_issued";
    private static final String STATUS = "prep_status_not_discontinued";
    private static final String ORIGINAL_DATE = "original_prep_initiation_date_for_continuing_clients";
    private final String app;
    private final String android;
    private final Locale originalLocale = Locale.getDefault();

    public PrEPValidationLocaleFormTest(String app, String android) {
        this.app = app;
        this.android = android;
    }

    @ParameterizedRobolectricTestRunner.Parameters(name = "app={0}, Android={1}")
    public static Object[][] languages() {
        return new Object[][]{{"en", "en"}, {"en", "sw"}, {"sw", "en"}, {"sw", "sw"}};
    }

    @Before
    public void setLanguages() {
        RuntimeEnvironment.setQualifiers(android);
        Locale.setDefault(Locale.forLanguageTag(android));
        Application application = RuntimeEnvironment.getApplication();
        PreferenceManager.getDefaultSharedPreferences(application).edit().putString("locale", app).commit();
        assertEquals(app, NativeFormLangUtils.getLanguage(application));
        assertEquals(android, application.getResources().getConfiguration().getLocales().get(0).getLanguage());
    }

    @After
    public void restoreLocale() {
        Locale.setDefault(originalLocale);
    }

    @Test
    public void otherServicesCondomCountsRejectBlankAndReopenWithDistinctValues() throws Exception {
        JSONObject form = PrEPOtherServicesRequiredFormTest.preparedForm(app, android);
        JSONObject saved;
        try (var controller = open(form)) {
            KvpJsonWizardFormActivity activity = controller.get();
            EditText male = widget(activity, EditText.class, MALE, null);
            EditText female = widget(activity, EditText.class, FEMALE, null);
            assertFalse(male.isShown());
            assertFalse(female.isShown());
            select(activity, "condoms_given", "yes");
            assertRejected(activity, TYPES, copy("Please select an answer", "Tafadhali chagua jibu"));
            PrEPOtherServicesRequiredFormTest.choose(activity, TYPES, "male_condoms");
            PrEPOtherServicesRequiredFormTest.choose(activity, TYPES, "female_condoms");
            PrEPOtherServicesRequiredFormTest.choose(activity, "services", "none");
            PrEPOtherServicesRequiredFormTest.choose(activity, "services_and_referral", "none");
            for (String key : List.of(MALE, FEMALE)) {
                EditText input = widget(activity, EditText.class, key, null);
                assertTrue(input.isShown());
                assertRejected(activity, key, copy("Please enter the number", "Tafadhali weka idadi"));
                assertCondomNumberValidation(input, copy("The number must be equal or greater than 0",
                        "Idadi iwe sifuri au zaidi"));
                KeyListener keyboard = input.getKeyListener();
                input.setKeyListener(null);
                input.setText("abc");
                assertRejected(activity, key, copy("Please enter a valid number", "Tafadhali weka namba sahihi"));
                input.setKeyListener(keyboard);
            }
            male.setText("0");
            female.setText("29");
            saved = save(activity);
            assertEquals("0", count(saved, MALE).getString("value"));
            assertEquals("29", count(saved, FEMALE).getString("value"));
        }

        for (String field : List.of("condoms_given", TYPES, MALE, FEMALE, "services", "services_and_referral")) {
            JSONObject answer = count(saved, field);
            JSONObject reopened = count(form, field);
            for (String name : List.of("value", "options")) {
                if (answer.has(name)) {
                    reopened.put(name, answer.get(name));
                }
            }
        }
        try (var controller = open(form)) {
            KvpJsonWizardFormActivity activity = controller.get();
            assertEquals("0", widget(activity, EditText.class, MALE, null).getText().toString());
            assertEquals("29", widget(activity, EditText.class, FEMALE, null).getText().toString());
        }
    }

    @Test
    public void initiationDispensingUsesLocalizedThirtyAndNinetyPillLimits() throws Exception {
        for (boolean continuing : List.of(false, true)) {
            JSONObject form = translatedAsset("prep_initiation");
            form.getJSONObject("global").put("sex", "Male").put("prep_status", "");
            try (var controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                select(activity, STATUS, continuing ? "continuing" : "initiated");
                if (continuing) {
                    chooseDate(activity, ORIGINAL_DATE, LocalDate.now().minusMonths(8));
                }
                next(activity);
                select(activity, PrEPPreferredTypeFormTest.PREFERENCE, "oral_prep");
                select(activity, PrEPDispensing.DRUG, "tdf_ftc");
                EditText pills = widget(activity, EditText.class, PrEPDispensing.PILLS, null);
                assertNotNull(pills);
                assertUnsignedNumberInput(pills);
                assertRejected(activity, PrEPDispensing.PILLS, copy("Please enter the number", "Tafadhali weka idadi"));
                int limit = continuing ? 90 : 30;
                pills.setText(Integer.toString(limit + 1));
                assertRejected(activity, PrEPDispensing.PILLS,
                        copy("Number of pills must be equal to or less than  " + limit, "Idadi ya vidonge isizidi " + limit));
                pills.setText(Integer.toString(limit));
                // The widget must clear its own error even if other required fields are still blank.
                assertTrue(((MaterialEditText) pills).validate());
            }
        }
    }

    @Test
    public void registrationValidatesConditionalQuestionsInTheAppLanguage() throws Exception {
        JSONObject form = asset("prep_registration");
        form.getJSONObject("global").put("gender", "female");
        try (var controller = openFamilyWizard(PrEPRegistrationFormActivity.class, form, true)) {
            PrEPRegistrationFormActivity activity = controller.get();
            String required = copy("Please select an answer", "Tafadhali chagua jibu");
            reject(activity, "agreed_to_use_prep", required);
            answer(activity, "agreed_to_use_prep", "yes");
            reject(activity, "is_the_client_pregnant", required);
            answer(activity, "is_the_client_pregnant", "no");
            reject(activity, "is_the_client_breast_feeding", required);
            answer(activity, "is_the_client_breast_feeding", "no");
            reject(activity, "sms_notification_service", required);
            EditText nickname = (EditText) activity.getFormDataView("step1:nickname");
            nickname.setText("!&");
            reject(activity, "nickname", copy("Please enter a valid name", "Tafadhali weka jina halali"));
            nickname.setText("Synthetic Name");
            assertTrue(((MaterialEditText) nickname).validate());
        }
    }

    @Test
    public void legacyResultFormsMountTheLocalizedRequiredAndConditionalMessages() throws Exception {
        JSONObject crcl = asset("prep_crcl_results");
        PrepCreatinineResults.prepareForm(crcl, null, PrEPScreeningHivHistory.clinicDay());
        assertResult(crcl, "crcl_results", "less_than_60", "prompt_for_stopping_prep",
                copy("Client should stop PrEP Services", "Mteja anapaswa kuacha huduma za PrEP"));
        assertResult(asset("prep_hbv_results"), "hbv_results", "positive", "prompt_for_further_management",
                copy("Refer for liver function monitoring and management of Hepatitis B Infection",
                        "Mpe mteja rufaa kwa ufuatiliaji wa utendaji wa ini na matibabu ya homa ya ini aina ya B"));
        assertResult(asset("prep_hcv_results"), "hcv_results", "positive", "prompt_for_further_management",
                copy("Refer for further management of HCV", "Mpe mteja rufaa kwa matibabu zaidi ya homa ya ini aina ya C (HCV)"));
    }

    @Test
    public void visitTypeLauncherTranslatesRequiredErrorsAndSavesTheCodes() throws Exception {
        PrEPVisitActivity visit = Robolectric.buildActivity(PrEPVisitActivity.class).get();
        visit.startFormActivity(asset("prep_visit_type"));
        Intent launch = shadowOf(visit).getNextStartedActivityForResult().intent;
        try (var controller = Robolectric.buildActivity(KvpJsonWizardFormActivity.class, launch)) {
            controller.get().setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
            controller.setup();
            shadowOf(Looper.getMainLooper()).idle();
            KvpJsonWizardFormActivity activity = controller.get();
            String required = copy("Please select an answer", "Tafadhali chagua jibu");
            assertRejected(activity, "place", required);
            select(activity, "place", "facility");
            assertRejected(activity, "visit_type", required);
            select(activity, "visit_type", "new_client");
            assertRejected(activity, "pregnancy_breastfeeding_status", required);
            select(activity, "pregnancy_breastfeeding_status", "not_pregnant_not_breastfeeding");
            JSONObject saved = save(activity);
            assertEquals("facility", count(saved, "place").getString("value"));
            assertEquals("new_client", count(saved, "visit_type").getString("value"));
        }
    }

    @Test
    public void allClientsRoutesSelectTheAppLanguageAsset() throws Exception {
        var register = Robolectric.buildActivity(AllClientsRegisterActivity.class).get();
        var profile = Robolectric.buildActivity(AllClientsMemberProfileActivity.class).get();
        var forms = new FormUtils();
        JSONObject registration = forms.getFormJson(register, CoreConstants.JSON_FORM.getAllClientRegistrationForm());
        JSONObject update = forms.getFormJson(profile, CoreConstants.JSON_FORM.getAllClientUpdateRegistrationInfoForm());
        assertEquals(copy("Location details", "Taarifa za mteja"), registration.getJSONObject("step1").getString("title"));
        assertEquals(copy("Client details", "Taarifa za mteja"), update.getJSONObject("step1").getString("title"));
    }

    @Test
    public void marpAndLinkedHepatitisWizardsLocalizeSaveAndReopen() throws Exception {
        initializeFamilyMetadata();
        for (String virus : List.of("b", "c")) {
            String formName = "kvp_hepatitis_" + virus + "_results";
            String key = "hep_" + virus + "_result";
            String capital = virus.toUpperCase(Locale.ROOT);
            for (boolean linked : List.of(false, true)) {
                JSONObject form = asset(formName);
                if (linked) {
                    JSONObject prep = translatedAsset("prep_h" + virus + "v_results");
                    PrepTestResults.Row row = linkedResult(virus, "");
                    form = linkedForm(form, prep, row);
                }
                JSONObject saved;
                try (var controller = openLaunchedWizard(hepatitisLaunch(form, linked))) {
                    FamilyWizardFormActivity wizard = controller.get();
                    String acronym = "H" + capital + "V";
                    String label = copy(linked ? acronym + " results" : "Client " + acronym + " test result",
                            "Majibu ya kipimo cha " + acronym);
                    assertEquals(label, count(wizard.getmJSONObject(), key).getString("label"));
                    assertEquals(copy("Positive", "Chanya"), option(wizard, key, "positive").getText().toString());
                    assertEquals(copy("Negative", "Hasi"), option(wizard, key, "negative").getText().toString());
                    assertEquals(copy("Test Results", "Majibu ya vipimo"), wizard.getToolbar().getTitle().toString());
                    TextView heading = wizard.findViewById(R.id.step_title);
                    assertEquals(linked ? acronym : copy("Hepatitis " + capital, "Homa ya ini aina ya " + capital),
                            heading.getText().toString());
                    reject(wizard, key, copy("Please select an answer", "Tafadhali chagua jibu"));
                    answer(wizard, key, "positive");
                    pressSave(wizard);
                    assertEquals(Activity.RESULT_OK, shadowOf(wizard).getResultCode());
                    saved = new JSONObject(shadowOf(wizard).getResultIntent().getStringExtra("json"));
                    assertEquals("positive", count(saved, key).getString("value"));
                    assertEquals("positive", count(saved, "test_results").getString("value"));
                }
                JSONObject reopened = asset(formName);
                reopened.put("form_submission_id", "synthetic-original-" + virus);
                if (linked) {
                    reopened = linkedForm(reopened, translatedAsset("prep_h" + virus + "v_results"), linkedResult(virus, "positive"));
                } else {
                    count(reopened, key).put("value", count(saved, key).getString("value"));
                }
                try (var controller = openLaunchedWizard(hepatitisLaunch(reopened, linked))) {
                    FamilyWizardFormActivity wizard = controller.get();
                    assertTrue(option(wizard, key, "positive").isChecked());
                    assertEquals("synthetic-original-" + virus, wizard.getmJSONObject().getString("form_submission_id"));
                }
            }
        }
    }

    @Test
    public void downstreamHivstFormsUseLocalizedRequiredAndCondomCountMessages() throws Exception {
        JSONObject enrollment = asset("hivst_registration");
        try (var controller = openFamilyWizard(FamilyWizardFormActivity.class, enrollment, true)) {
            reject(controller.get(), "client_testing_history", copy("Please select an answer", "Tafadhali chagua jibu"));
        }
        initializeFamilyMetadata();
        var profile = Robolectric.buildActivity(HivstProfileActivity.class).get();
        JSONObject kits = asset("hivst_issue_kits");
        kits.getJSONObject("global").put("known_positive", false);
        profile.startFormActivity(kits);
        Intent launch = shadowOf(profile).getNextStartedActivityForResult().intent;
        try (var controller = openLaunchedWizard(launch)) {
            FamilyWizardFormActivity wizard = controller.get();
            answer(wizard, "condoms_given", "yes");
            View types = wizard.getFormDataView("step1:" + TYPES);
            assertTrue(types.isShown());
            for (String code : List.of("male_condoms", "female_condoms")) {
                CheckBox box = checkbox(types, code);
                assertNotNull(code, box);
                box.performClick();
                shadowOf(Looper.getMainLooper()).idle();
            }
            for (String key : List.of(MALE, FEMALE)) {
                reject(wizard, key, copy("Please enter the number", "Tafadhali ingiza idadi"));
                EditText input = (EditText) wizard.getFormDataView("step1:" + key);
                assertUnsignedNumberInput(input);
                input.setText("0");
                reject(wizard, key, copy("The number must be equal or greater than 0", "Idadi lazima iwe angalau 1"));
                input.setText("1");
                assertTrue(((MaterialEditText) input).validate());
            }
        }
    }

    private static PrepTestResults.Row linkedResult(String virus, String value) {
        return ReflectionHelpers.callConstructor(PrepTestResults.Row.class,
                ClassParameter.from(String.class, "synthetic"),
                ClassParameter.from(String.class, "synthetic-row"),
                ClassParameter.from(String.class, "hep_" + virus),
                ClassParameter.from(String.class, "synthetic-original-" + virus),
                ClassParameter.from(String.class, "2026-12-01"),
                ClassParameter.from(String.class, value),
                ClassParameter.from(String.class, "synthetic-link"));
    }

    private static JSONObject linkedForm(JSONObject raw, JSONObject prep, PrepTestResults.Row row) {
        return ReflectionHelpers.callStaticMethod(PrepHepatitisTestResultsFragment.class, "prepareMarpResultForm",
                ClassParameter.from(JSONObject.class, raw), ClassParameter.from(JSONObject.class, prep),
                ClassParameter.from(PrepTestResults.Row.class, row));
    }

    private static Intent hepatitisLaunch(JSONObject form, boolean linked) {
        if (linked) {
            var activity = Robolectric.buildActivity(PrepTestResultsViewActivity.class).get();
            activity.startFormActivity(form);
            return shadowOf(activity).getNextStartedActivityForResult().intent;
        }
        var activity = Robolectric.buildActivity(KvpTestResultsViewActivity.class).get();
        activity.startFormActivity(form);
        return shadowOf(activity).getNextStartedActivityForResult().intent;
    }

    private void initializeFamilyMetadata() {
        Application application = RuntimeEnvironment.getApplication();
        CoreLibrary.init(org.smartregister.Context.getInstance().updateApplicationContext(application));
        CoreConstants.JSON_FORM.setLocaleAndAssetManager(Locale.forLanguageTag(app), application.getAssets());
        FamilyLibrary.init(CoreLibrary.getInstance().context(), new HealthFacilityApplication().getMetadata(), 67, 32);
    }

    private static CheckBox checkbox(View parent, String code) {
        if (parent instanceof CheckBox && code.equals(parent.getTag(R.id.childKey))) {
            return (CheckBox) parent;
        }
        if (parent instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) parent;
            for (int i = 0; i < group.getChildCount(); i++) {
                CheckBox box = checkbox(group.getChildAt(i), code);
                if (box != null) {
                    return box;
                }
            }
        }
        return null;
    }

    private void assertResult(JSONObject raw, String field, String code, String note, String message) throws Exception {
        String translated = NativeFormLangUtils.getTranslatedString(raw.toString(), RuntimeEnvironment.getApplication());
        try (var controller = openFamilyWizard(FamilyWizardFormActivity.class, new JSONObject(translated), false)) {
            FamilyWizardFormActivity activity = controller.get();
            reject(activity, field, copy("Please select an answer", "Tafadhali chagua jibu"));
            answer(activity, field, code);
            View reminder = findByAddress(activity.findViewById(R.id.container), "step1:" + note);
            assertNotNull(note, reminder);
            assertTrue(note, reminder.isShown());
            TextView text = reminder.findViewById(R.id.toaster_notes_text);
            assertNotNull(note, text);
            assertEquals(message, text.getText().toString());
        }
    }

    private static View findByAddress(View root, String address) {
        if (address.equals(root.getTag(R.id.address))) {
            return root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int index = 0; index < group.getChildCount(); index++) {
                View match = findByAddress(group.getChildAt(index), address);
                if (match != null) {
                    return match;
                }
            }
        }
        return null;
    }

    private static <T extends FamilyWizardFormActivity> ActivityController<T> openFamilyWizard(
            Class<T> type, JSONObject json, boolean translate) {
        Form form = new Form();
        form.setWizard(false);
        form.setActionBarBackground(org.smartregister.chw.core.R.color.family_actionbar);
        Intent intent = new Intent().putExtra("json", json.toString()).putExtra("form", form)
                .putExtra(JsonFormConstants.PERFORM_FORM_TRANSLATION, translate)
                .putExtra(org.smartregister.family.util.Constants.WizardFormActivity.EnableOnCloseDialog, false);
        ActivityController<T> controller = Robolectric.buildActivity(type, intent);
        controller.get().setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
        controller.setup();
        shadowOf(Looper.getMainLooper()).idle();
        return controller;
    }

    private static ActivityController<FamilyWizardFormActivity> openLaunchedWizard(Intent launch) {
        var controller = Robolectric.buildActivity(FamilyWizardFormActivity.class, launch);
        controller.get().setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
        controller.setup();
        shadowOf(Looper.getMainLooper()).idle();
        return controller;
    }

    private static void answer(FamilyWizardFormActivity wizard, String key, String code) {
        option(wizard, key, code).performClick();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static RadioButton option(FamilyWizardFormActivity wizard, String key, String code) {
        RadioGroup group = (RadioGroup) wizard.getFormDataView("step1:" + key);
        assertTrue(key, group.isShown());
        return Utils.getRadioButtons(group).stream()
                .filter(option -> code.equals(option.getTag(R.id.childKey))).findFirst().orElseThrow();
    }

    private static void reject(FamilyWizardFormActivity wizard, String key, String message) {
        JsonFormFragment fragment = pressSave(wizard);
        assertNull(shadowOf(wizard).getResultIntent());
        assertTrue(key, fragment.getPresenter().getInvalidFields().entrySet().stream()
                .anyMatch(entry -> entry.getKey().endsWith(":" + key)
                        && message.equals(entry.getValue().getErrorMessage())));
    }

    private static JsonFormFragment pressSave(FamilyWizardFormActivity wizard) {
        JsonFormFragment fragment = (JsonFormFragment) wizard.getSupportFragmentManager().findFragmentById(R.id.container);
        fragment.onOptionsItemSelected(new RoboMenuItem(R.id.action_save));
        shadowOf(Looper.getMainLooper()).idle();
        return fragment;
    }

    private static void assertUnsignedNumberInput(EditText input) {
        assertTrue(input.getKeyListener() instanceof DigitsKeyListener);
        InputFilter filter = (DigitsKeyListener) input.getKeyListener();
        assertEquals("", filter.filter("abc", 0, 3, new SpannableString(""), 0, 0).toString());
        assertEquals("1", filter.filter("-1", 0, 2, new SpannableString(""), 0, 0).toString());
    }

    private static void assertCondomNumberValidation(EditText input, String minimumMessage) {
        assertUnsignedNumberInput(input);
        MaterialEditText quantity = (MaterialEditText) input;
        assertTrue(quantity.getValidators().stream().anyMatch(validator ->
                minimumMessage.equals(validator.getErrorMessage())
                        && !validator.isValid("-1", false) && validator.isValid("0", false)));
    }

    private static JSONObject translatedAsset(String name) throws Exception {
        return new JSONObject(NativeFormLangUtils.getTranslatedString(
                asset(name).toString(), RuntimeEnvironment.getApplication()));
    }

    private static JSONObject asset(String name) throws Exception {
        Application application = RuntimeEnvironment.getApplication();
        try (InputStream input = application.getAssets().open("json.form/" + name + ".json")) {
            return new JSONObject(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static JSONObject count(JSONObject form, String field) throws Exception {
        return PrEPOtherServicesRequiredFormTest.field(form, field);
    }

    private String copy(String english, String kiswahili) {
        return "sw".equals(app) ? kiswahili : english;
    }
}
