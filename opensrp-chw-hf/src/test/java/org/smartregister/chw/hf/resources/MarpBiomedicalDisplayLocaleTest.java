package org.smartregister.chw.hf.resources;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.text.SpannedString;
import android.text.method.DigitsKeyListener;
import android.text.method.KeyListener;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.TextView;

import com.rengwuxian.materialedittext.MaterialEditText;
import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.fragments.JsonFormFragment;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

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
import org.smartregister.chw.hf.actionhelper.kvp.KvpHealthEducationHelper;
import org.smartregister.chw.hf.activity.KvpBehavioralServiceActivity;
import org.smartregister.chw.hf.activity.KvpBioMedicalServiceActivity;
import org.smartregister.chw.hf.activity.MarpHtsFormActivity;
import org.smartregister.chw.hf.activity.MarpHealthEducationFormActivity;
import org.smartregister.chw.hf.interactor.KvpBioMedicalServiceInteractor;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.activity.BaseKvpVisitActivity;
import org.smartregister.chw.kvp.contract.BaseKvpVisitContract;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.dao.AbstractDao;
import org.smartregister.family.FamilyLibrary;
import org.smartregister.family.activity.FamilyWizardFormActivity;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.repository.Repository;
import org.smartregister.sync.CloudantDataHandler;
import org.smartregister.util.FormUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class MarpBiomedicalDisplayLocaleTest {
    private static final String CLIENT = "synthetic-marp-locale-client";
    private static final String PREP_NOTE = "prompt_for_hiv_negative";
    private static final String JIPIME_NOTE = "prompt_for_hivst";
    private static final String INCONCLUSIVE_NOTE = "prompt_for_hiv_status_inconclusive";

    private final String appLanguage;
    private final String androidLanguage;
    private final Locale originalLocale = Locale.getDefault();
    private KvpBioMedicalServiceActivity biomedical;
    private KvpBioMedicalServiceInteractor interactor;

    public MarpBiomedicalDisplayLocaleTest(String appLanguage, String androidLanguage) {
        this.appLanguage = appLanguage;
        this.androidLanguage = androidLanguage;
    }

    @ParameterizedRobolectricTestRunner.Parameters(name = "app={0}, Android={1}")
    public static Object[][] languages() {
        return new Object[][]{{"en", "en"}, {"en", "sw"}, {"sw", "en"}, {"sw", "sw"}};
    }

    @Before
    public void setUpVisit() {
        RuntimeEnvironment.setQualifiers(androidLanguage);
        Locale.setDefault(Locale.forLanguageTag(androidLanguage));
        Application app = RuntimeEnvironment.getApplication();
        PreferenceManager.getDefaultSharedPreferences(app).edit().putString("locale", appLanguage).apply();
        assertEquals(androidLanguage, app.getResources().getConfiguration().getLocales().get(0).getLanguage());
        assertEquals(appLanguage, NativeFormLangUtils.getLanguage(app));
        CoreLibrary.init(org.smartregister.Context.getInstance().updateApplicationContext(app));
        CoreConstants.JSON_FORM.setLocaleAndAssetManager(Locale.forLanguageTag(appLanguage), app.getAssets());
        FamilyLibrary.init(CoreLibrary.getInstance().context(), new HealthFacilityApplication().getMetadata(), 67, 32);
        // Use real form assets with an empty synthetic visit store.
        ReflectionHelpers.setStaticField(CloudantDataHandler.class, "instance", mock(CloudantDataHandler.class));
        ReflectionHelpers.setStaticField(AbstractDao.class, "repository", mock(Repository.class));
        KvpLibrary library = mock(KvpLibrary.class);
        VisitRepository visits = mock(VisitRepository.class);
        VisitDetailsRepository visitDetails = mock(VisitDetailsRepository.class);
        when(library.visitRepository()).thenReturn(visits);
        when(library.visitDetailsRepository()).thenReturn(visitDetails);
        when(library.getSourceDateFormat()).thenReturn("dd-MM-yyyy");
        when(library.getSaveDateFormat()).thenReturn("yyyy-MM-dd");
        ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", library);

        biomedical = Robolectric.buildActivity(KvpBioMedicalServiceActivity.class).get();
        interactor = new KvpBioMedicalServiceInteractor(false, null, null, null, null);
        ReflectionHelpers.setField(biomedical, "biomedicalInteractor", interactor);
        ReflectionHelpers.setField(interactor, "context", biomedical);
        ReflectionHelpers.setField(interactor, "memberObject", member("female"));
        ReflectionHelpers.setField(interactor, "callBack", mock(BaseKvpVisitContract.InteractorCallBack.class));
    }

    @After
    public void restoreGlobals() {
        Locale.setDefault(originalLocale);
        ReflectionHelpers.setStaticField(AbstractDao.class, "repository", null);
        ReflectionHelpers.setStaticField(FormUtils.class, "instance", null);
        ReflectionHelpers.setStaticField(CloudantDataHandler.class, "instance", null);
        ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", null);
        ReflectionHelpers.setStaticField(CoreLibrary.class, "instance", null);
        ReflectionHelpers.setStaticField(FamilyLibrary.class, "instance", null);
    }

    @Test
    public void htsNotesFollowAppLanguageAndReopenWithOriginalCodes() throws Exception {
        int title = org.smartregister.chw.hf.R.string.kvp_hts;
        BaseKvpVisitAction action = action("evaluateHts", title, Map.of());
        assertEquals("kvp_hts", action.getFormName());

        List<String> captions;
        try (ActivityController<MarpHtsFormActivity> controller = open(action, MarpHtsFormActivity.class)) {
            MarpHtsFormActivity form = controller.get();
            assertFalse(toaster(form, PREP_NOTE).isShown());
            assertFalse(toaster(form, JIPIME_NOTE).isShown());
            String choiceRequired = copy("Please select one", "Tafadhali chagua jibu");
            assertSaveError(form, "tested_hiv", choiceRequired);
            assertSaveError(form, "kits_distributed", choiceRequired);
            choose(form, "kits_distributed", "yes");
            assertFalse(toaster(form, PREP_NOTE).isShown());
            assertTrue(toaster(form, JIPIME_NOTE).isShown());
            choose(form, "kits_distributed", "no");
            assertFalse(toaster(form, JIPIME_NOTE).isShown());

            choose(form, "tested_hiv", "yes");
            assertSaveError(form, "previous_hiv_testing_method", choiceRequired);
            choose(form, "previous_hiv_testing_method", "other_method");
            EditText other = (EditText) widget(form, "other_previous_hiv_testing_method");
            assertTrue(other.isShown());
            assertEquals(copy("Other(Specify)", "Nyingine (taja)") + " *", other.getHint().toString());
            assertSaveError(form, "other_previous_hiv_testing_method", copy("Please specify", "Tafadhali taja"));
            choose(form, "previous_hiv_testing_method", "hiv_cv_test");
            assertFalse(other.isShown());
            assertSaveError(form, "testing_site", choiceRequired);
            assertSaveError(form, "hiv_status", choiceRequired);
            choose(form, "testing_site", "facility");
            choose(form, "hiv_status", "inconclusive");
            assertFalse(toaster(form, PREP_NOTE).isShown());
            assertEquals(copy("Repeat Test after 14 Days", "Rudia kipimo baada ya siku 14"),
                    note(form, INCONCLUSIVE_NOTE, R.drawable.toaster_notes_warning, R.drawable.ic_icon_warning));
            choose(form, "hiv_status", "negative");
            choose(form, "kits_distributed", "yes");
            assertFalse(toaster(form, INCONCLUSIVE_NOTE).isShown());
            captions = htsCaptions(form);
            save(form, action);
        }
        Event event = event(action);
        assertAnswer(event, "hiv_status", "negative");
        assertAnswer(event, "kits_distributed", "yes");
        assertNull(observation(event, PREP_NOTE));
        assertNull(observation(event, JIPIME_NOTE));

        BaseKvpVisitAction reopened = action("evaluateHts", title, details(event));
        try (ActivityController<MarpHtsFormActivity> controller = open(reopened, MarpHtsFormActivity.class)) {
            MarpHtsFormActivity form = controller.get();
            assertTrue(radio(form, "hiv_status", "negative").isChecked());
            assertTrue(radio(form, "kits_distributed", "yes").isChecked());
            assertEquals(captions, htsCaptions(form));
        }
        assertEquals(List.of(
                copy("Client should be enrolled into PrEP Services",
                        "Mteja anapaswa kusajiliwa kupata huduma za PrEP"),
                copy("Please use HIVST Module to record the Information",
                        "Tafadhali tumia moduli ya Jipime kurekodi taarifa")), captions);
    }

    @Test
    public void condomQuantitiesFollowAppLanguageAndKeepDistinctCounts() throws Exception {
        int title = org.smartregister.chw.hf.R.string.kvp_condom_provision;
        String types = "type_of_issued_condoms";
        String maleCount = "number_of_male_condoms_issued";
        String femaleCount = "number_of_female_condoms_issued";
        BaseKvpVisitAction action = action("evaluateCondomProvision", title, Map.of());
        assertEquals("kvp_condom_provision", action.getFormName());

        List<String> captions;
        try (ActivityController<FamilyWizardFormActivity> controller = open(action, FamilyWizardFormActivity.class)) {
            FamilyWizardFormActivity form = controller.get();
            assertFalse(widget(form, types).isShown());
            assertFalse(widget(form, maleCount).isShown());
            assertFalse(widget(form, femaleCount).isShown());
            assertSaveError(form, "condoms_given", answerRequired());
            choose(form, "condoms_given", "yes");
            assertSaveError(form, types, answerRequired());

            CheckBox male = checkbox(form, types, "male_condoms");
            CheckBox female = checkbox(form, types, "female_condoms");
            MaterialEditText maleQuantity = (MaterialEditText) widget(form, maleCount);
            MaterialEditText femaleQuantity = (MaterialEditText) widget(form, femaleCount);
            male.performClick();
            settle(form);
            assertTrue(maleQuantity.isShown());
            assertFalse(femaleQuantity.isShown());
            female.performClick();
            settle(form);
            male.performClick();
            settle(form);
            assertFalse(maleQuantity.isShown());
            assertTrue(femaleQuantity.isShown());
            male.performClick();
            settle(form);
            assertTrue(maleQuantity.isShown());
            assertTrue(femaleQuantity.isShown());
            captions = condomCaptions(form, maleQuantity, femaleQuantity);

            assertQuantityErrors(form, maleQuantity, femaleQuantity,
                    copy("Please enter the number", "Tafadhali ingiza idadi"));
            KeyListener maleInput = maleQuantity.getKeyListener();
            KeyListener femaleInput = femaleQuantity.getKeyListener();
            for (MaterialEditText quantity : List.of(maleQuantity, femaleQuantity)) {
                assertTrue(quantity.getKeyListener() instanceof DigitsKeyListener);
                DigitsKeyListener digits = (DigitsKeyListener) quantity.getKeyListener();
                assertEquals("", digits.filter("abc", 0, 3, new SpannedString(""), 0, 0).toString());
                assertEquals("1", digits.filter("-1", 0, 2, new SpannedString(""), 0, 0).toString());
                assertNull(digits.filter("1000", 0, 4, new SpannedString(""), 0, 0));

                // The unsigned keyboard strips the minus sign, and the numeric regexp rejects signed input
                // before the minimum check. Exercise the mounted minimum validator directly.
                assertTrue(quantity.getValidators().stream().anyMatch(validator ->
                        copy("The value must be 0 or higher", "Idadi lazima iwe 0 au zaidi")
                                .equals(validator.getErrorMessage())
                                && !validator.isValid("-1", false)
                                && validator.isValid("0", false)));

                // Bypass the key listener to exercise malformed text at the Save validation boundary.
                quantity.setKeyListener(null);
                quantity.setText("abc");
            }
            assertQuantityErrors(form, maleQuantity, femaleQuantity,
                    copy("Please enter a valid number", "Tafadhali ingiza idadi halali"));
            maleQuantity.setKeyListener(maleInput);
            femaleQuantity.setKeyListener(femaleInput);
            maleQuantity.setText("1000");
            femaleQuantity.setText("1000");
            assertQuantityErrors(form, maleQuantity, femaleQuantity,
                    copy("The value should be less than to 1000", "Idadi lazima iwe chini ya 1000"));
            maleQuantity.setText("0");
            femaleQuantity.setText("999");
            settle(form);
            save(form, action);
            assertNull(maleQuantity.getError());
            assertNull(femaleQuantity.getError());
        }
        Event event = event(action);
        assertAnswer(event, "condoms_given", "yes");
        Obs typeAnswer = observation(event, types);
        assertNotNull(typeAnswer);
        assertEquals(types, typeAnswer.getFieldCode());
        assertEquals(Set.of("male_condoms", "female_condoms"), new HashSet<>(typeAnswer.getValues()));
        assertAnswer(event, maleCount, "0");
        assertAnswer(event, femaleCount, "999");

        BaseKvpVisitAction reopened = action("evaluateCondomProvision", title, details(event));
        try (ActivityController<FamilyWizardFormActivity> controller = open(reopened, FamilyWizardFormActivity.class)) {
            FamilyWizardFormActivity form = controller.get();
            assertTrue(checkbox(form, types, "male_condoms").isChecked());
            assertTrue(checkbox(form, types, "female_condoms").isChecked());
            EditText maleQuantity = (EditText) widget(form, maleCount);
            EditText femaleQuantity = (EditText) widget(form, femaleCount);
            assertEquals("0", maleQuantity.getText().toString());
            assertEquals("999", femaleQuantity.getText().toString());
            assertEquals(captions, condomCaptions(form, maleQuantity, femaleQuantity));
        }
        BaseKvpVisitAction declined = action("evaluateCondomProvision", title, Map.of());
        try (ActivityController<FamilyWizardFormActivity> controller = open(declined, FamilyWizardFormActivity.class)) {
            FamilyWizardFormActivity form = controller.get();
            choose(form, "condoms_given", "yes");
            checkbox(form, types, "male_condoms").performClick();
            checkbox(form, types, "female_condoms").performClick();
            settle(form);
            assertInvalid(form, maleCount, femaleCount);
            choose(form, "condoms_given", "no");
            assertFalse(widget(form, maleCount).isShown());
            assertFalse(widget(form, femaleCount).isShown());
            save(form, declined);
        }
        Event declinedEvent = event(declined);
        assertAnswer(declinedEvent, "condoms_given", "no");
        assertNull(observation(declinedEvent, maleCount));
        assertNull(observation(declinedEvent, femaleCount));
        assertEquals(List.of(copy("Condom Provision", "Ugawaji Kondomu"),
                copy("Number of Male condoms issued (Pieces)", "Idadi ya kondomu za kiume zilizotolewa (vipande)") + " *",
                copy("Number of Female condoms issued (Pieces)", "Idadi ya kondomu za kike zilizotolewa (vipande)") + " *"),
                captions);
    }

    private static void assertQuantityErrors(FamilyWizardFormActivity form, EditText male, EditText female,
                                             String expected) {
        assertInvalid(form, "number_of_male_condoms_issued", "number_of_female_condoms_issued");
        assertEquals(expected, male.getError().toString());
        assertEquals(expected, female.getError().toString());
    }

    private static List<String> condomCaptions(FamilyWizardFormActivity form, EditText male, EditText female) {
        return List.of(form.getToolbar().getTitle().toString(), male.getHint().toString(), female.getHint().toString());
    }

    private static CheckBox checkbox(FamilyWizardFormActivity form, String key, String code) {
        ViewGroup group = (ViewGroup) widget(form, key);
        for (int i = 1; i < group.getChildCount(); i++) {
            CheckBox option = (CheckBox) ((ViewGroup) group.getChildAt(i)).getChildAt(0);
            if (code.equals(option.getTag(R.id.childKey))) {
                return option;
            }
        }
        throw new AssertionError(key + "/" + code);
    }

    private static void assertInvalid(FamilyWizardFormActivity form, String... keys) {
        JsonFormFragment fragment = pressSave(form);
        assertNull(shadowOf(form).getResultIntent());
        for (String key : keys) {
            assertTrue(key, fragment.getPresenter().getInvalidFields().keySet().stream()
                    .anyMatch(address -> address.endsWith(":" + key)));
        }
    }

    private static void assertSaveError(FamilyWizardFormActivity form, String key, String message) {
        JsonFormFragment fragment = pressSave(form);
        assertNull(shadowOf(form).getResultIntent());
        assertValidationError(fragment, key, message);
    }

    private static void assertValidationError(JsonFormFragment fragment, String key, String message) {
        var status = fragment.getPresenter().getInvalidFields().entrySet().stream()
                .filter(field -> field.getKey().endsWith(":" + key))
                .findFirst().orElseThrow(() -> new AssertionError(key)).getValue();
        assertEquals(key, message, status.getErrorMessage());
    }

    private String answerRequired() {
        return copy("Please select an answer", "Tafadhali chagua jibu");
    }

    @Test
    public void cardBundlesResolveIndependentlyOfAndroidLanguage() throws Exception {
        Map<String, String> english = Map.of(
                "kvp_gbv_analysis", "GBV Screening",
                "kvp_health_education", "Health Education",
                "kvp_other_services_and_referrals", "Other Services and Referrals",
                "kvp_sti_screening", "STI Screening");
        Map<String, String> kiswahili = Map.of(
                "kvp_gbv_analysis", "Uchunguzi wa Ukatili wa kijinsia",
                "kvp_health_education", "Elimu ya afya",
                "kvp_other_services_and_referrals", "Huduma nyingine na Rufaa",
                "kvp_sti_screening", "Uchunguzi wa magonjwa ya ngono");
        for (String name : english.keySet()) {
            BaseKvpVisitAction action = new BaseKvpVisitAction.Builder(biomedical, name).withFormName(name).build();
            assertEquals(name, copy(english.get(name), kiswahili.get(name)),
                    new JSONObject(action.getJsonPayload()).getJSONObject("step1").getString("title"));
        }
    }

    @Test
    public void everyHealthEducationDeliveryFieldUsesTheAppLanguageOnSave() throws Exception {
        List<String> topics = List.of("sti", "hbv_hcv", "tb", "gbv", "prep", "pep",
                "vmmc", "cacx", "drug_disorder", "hiv_aids", "other");
        String topicField = "health_education_provided";
        String topicOther = "others_health_education_provided";
        String modes = "health_education_delivery_modes_";
        String channel = "health_education_delivery_other_";
        String requiredChoice = copy("Please select at least one answer", "Tafadhali chagua angalau jibu moja");
        String requiredText = copy("Please specify", "Tafadhali taja");
        KvpBehavioralServiceActivity behavioral = Robolectric.buildActivity(KvpBehavioralServiceActivity.class).get();
        BaseKvpVisitAction action = new BaseKvpVisitAction.Builder(behavioral, "Health Education")
                .withHelper(new KvpHealthEducationHelper())
                .withFormName("kvp_health_education")
                .build();
        try (ActivityController<MarpHealthEducationFormActivity> controller =
                     open(behavioral, action, MarpHealthEducationFormActivity.class)) {
            FamilyWizardFormActivity form = controller.get();
            assertSaveError(form, topicField, requiredChoice);
            for (String topic : topics) {
                checkbox(form, topicField, topic).performClick();
            }
            settle(form);
            JsonFormFragment missingModes = pressSave(form);
            assertNull(shadowOf(form).getResultIntent());
            assertValidationError(missingModes, topicOther, requiredText);
            for (String topic : topics) {
                assertValidationError(missingModes, modes + topic, requiredChoice);
                checkbox(form, modes + topic, "other").performClick();
            }
            settle(form);
            JsonFormFragment missingChannels = pressSave(form);
            assertNull(shadowOf(form).getResultIntent());
            for (String topic : topics) {
                assertValidationError(missingChannels, channel + topic, requiredText);
                ((EditText) widget(form, channel + topic)).setText("Synthetic channel " + topic);
            }
            ((EditText) widget(form, topicOther)).setText("Synthetic topic");
            settle(form);
            save(form, action);
            assertTrue(missingChannels.getPresenter().getInvalidFields().isEmpty());
        }
        JSONObject saved = new JSONObject(action.getJsonPayload());
        for (String topic : topics) {
            assertEquals("Synthetic channel " + topic,
                    com.vijay.jsonwizard.utils.FormUtils.getFieldFromForm(saved, channel + topic).getString("value"));
        }
    }

    @Test
    public void familyPlanningCaptionsFollowAppLanguageAndKeepTheCondomGate() throws Exception {
        String service = "family_planning_service";
        String followUp = "condom_provided";
        List<List<String>> actual = new ArrayList<>();
        for (String gender : List.of("female", "male")) {
            boolean female = "female".equals(gender);
            String method = female ? "pill" : "traditional";
            String excluded = female ? "tube_ligation" : "vasectomy";
            String answer = female ? "yes" : "no";
            BaseKvpVisitAction action = familyPlanning(gender, "yes", Map.of());
            assertEquals("kvp_" + gender + "_family_planning_services", action.getFormName());
            try (ActivityController<FamilyWizardFormActivity> controller = open(action, FamilyWizardFormActivity.class)) {
                FamilyWizardFormActivity form = controller.get();
                assertSaveError(form, service, answerRequired());
                choose(form, service, excluded);
                assertFalse(widget(form, followUp).isShown());
                choose(form, service, "refused");
                assertFalse(widget(form, followUp).isShown());
                choose(form, service, method);
                assertTrue(widget(form, followUp).isShown());
                if (female) {
                    assertEquals(copy("Pills", "Vidonge"), radio(form, service, method).getText().toString());
                }
                actual.add(familyPlanningCaptions(form, followUp));
                assertSaveError(form, followUp, answerRequired());
                choose(form, followUp, answer);
                save(form, action);
            }
            Event event = event(action);
            assertAnswer(event, service, method);
            assertAnswer(event, followUp, answer);
            BaseKvpVisitAction reopened = familyPlanning(gender, "yes", details(event));
            try (ActivityController<FamilyWizardFormActivity> controller = open(reopened, FamilyWizardFormActivity.class)) {
                FamilyWizardFormActivity form = controller.get();
                assertTrue(radio(form, service, method).isChecked());
                assertTrue(radio(form, followUp, answer).isChecked());
                assertEquals(actual.get(actual.size() - 1), familyPlanningCaptions(form, followUp));
            }
        }

        try (ActivityController<FamilyWizardFormActivity> controller =
                     open(familyPlanning("female", "no", Map.of()), FamilyWizardFormActivity.class)) {
            FamilyWizardFormActivity form = controller.get();
            choose(form, service, "pill");
            assertFalse(widget(form, followUp).isShown());
        }
        List<String> expected = List.of(copy("Family Planning", "Uzazi wa mpango"),
                copy("Was the client also provided with condom as a family planning method?",
                        "Je, mteja pia amepewa kondomu kama njia ya uzazi wa mpango?"),
                copy("Yes", "Ndiyo"), copy("No", "Hapana"));
        assertEquals(List.of(expected, expected), actual);
    }

    private BaseKvpVisitAction familyPlanning(String gender, String provided, Map<String, List<VisitDetail>> details) {
        MemberObject member = member(gender);
        ReflectionHelpers.setField(interactor, "memberObject", member);
        action("evaluateClientStatus", org.smartregister.chw.hf.R.string.kvp_client_status, Map.of());
        ReflectionHelpers.setField(interactor, "wasCondomGiven", provided);
        ReflectionHelpers.setField(interactor, "details", details);
        ReflectionHelpers.setField(interactor, "familyPlanningAction", null);
        ReflectionHelpers.callInstanceMethod(interactor, "updateFamilyPlanning");
        return selectedAction(org.smartregister.chw.hf.R.string.kvp_family_planning);
    }

    private static List<String> familyPlanningCaptions(FamilyWizardFormActivity form, String key) {
        View row = (View) widget(form, key).getParent();
        TextView label = row.findViewById(R.id.label_text);
        assertNotNull(label);
        assertTrue(label.isShown());
        return List.of(form.getToolbar().getTitle().toString(), label.getText().toString().replaceFirst("\\s*\\*$", ""),
                radio(form, key, "yes").getText().toString(), radio(form, key, "no").getText().toString());
    }

    @Test
    public void tbReferralFollowsAppLanguageAndOnlyShowsForPresumptiveScreening() throws Exception {
        int title = org.smartregister.chw.hf.R.string.kvp_tb_screening;
        String screening = "tb_screening";
        String referral = "prompt_for_tb_investigation";
        BaseKvpVisitAction action = action("evaluateTbScreening", title, Map.of());
        assertEquals("kvp_tb_investigation", action.getFormName());

        String warning;
        try (ActivityController<FamilyWizardFormActivity> controller = open(action, FamilyWizardFormActivity.class)) {
            FamilyWizardFormActivity form = controller.get();
            assertFalse(toaster(form, referral).isShown());
            assertSaveError(form, screening, answerRequired());
            if ("sw".equals(appLanguage)) {
                assertEquals("Ana dalili", radio(form, screening, "presumptive").getText().toString());
                assertEquals("Hana dalili", radio(form, screening, "not_presumptive").getText().toString());
                assertEquals("Hajachunguzwa", radio(form, screening, "not_screened").getText().toString());
            }

            choose(form, screening, "presumptive");
            warning = note(form, referral, R.drawable.toaster_notes_danger, R.drawable.ic_icon_danger);
            choose(form, screening, "not_presumptive");
            assertFalse(toaster(form, referral).isShown());
            choose(form, screening, "presumptive");
            assertTrue(toaster(form, referral).isShown());
            choose(form, screening, "not_screened");
            assertFalse(toaster(form, referral).isShown());
            choose(form, screening, "presumptive");
            save(form, action);
        }
        Event event = event(action);
        assertAnswer(event, screening, "presumptive");
        assertNull(observation(event, referral));
        BaseKvpVisitAction reopened = action("evaluateTbScreening", title, details(event));
        try (ActivityController<FamilyWizardFormActivity> controller = open(reopened, FamilyWizardFormActivity.class)) {
            FamilyWizardFormActivity form = controller.get();
            assertTrue(radio(form, screening, "presumptive").isChecked());
            assertEquals(warning, note(form, referral, R.drawable.toaster_notes_danger, R.drawable.ic_icon_danger));
        }
        assertEquals(copy("Refer for TB investigation", "Mpe mteja rufaa kwa uchunguzi zaidi wa kifua kikuu."), warning);
    }

    @Test
    public void stiValidationAndReferralFollowAppLanguage() throws Exception {
        int title = org.smartregister.chw.hf.R.string.kvp_sti_screening;
        String screening = "sti_screening";
        String treatment = "treatment_provided";
        String referral = "prompt_for_further_management";
        BaseKvpVisitAction action = action("evaluateStiScreening", title, Map.of());
        assertEquals("kvp_sti_screening", action.getFormName());
        String warning = copy("Refer for Further Management", "Mpe mteja rufaa kwa matibabu zaidi");
        try (ActivityController<FamilyWizardFormActivity> controller = open(action, FamilyWizardFormActivity.class)) {
            FamilyWizardFormActivity form = controller.get();
            assertEquals(copy("STI Screening", "Uchunguzi wa magonjwa ya ngono"), form.getToolbar().getTitle());
            assertSaveError(form, screening, answerRequired());
            assertFalse(widget(form, treatment).isShown());
            choose(form, screening, "positive");
            assertSaveError(form, treatment, answerRequired());
            choose(form, treatment, "not_treated");
            assertEquals(warning, note(form, referral, R.drawable.toaster_notes_danger, R.drawable.ic_icon_danger));
            choose(form, treatment, "treated");
            assertFalse(toaster(form, referral).isShown());
            choose(form, treatment, "not_treated");
            save(form, action);
        }
        Event event = event(action);
        assertAnswer(event, screening, "positive");
        assertAnswer(event, treatment, "not_treated");
        assertNull(observation(event, referral));
        try (ActivityController<FamilyWizardFormActivity> controller =
                     open(action("evaluateStiScreening", title, details(event)), FamilyWizardFormActivity.class)) {
            FamilyWizardFormActivity form = controller.get();
            assertTrue(radio(form, treatment, "not_treated").isChecked());
            assertTrue(toaster(form, referral).isShown());
        }
    }

    @Test
    public void cervicalScreeningAndVmmcRequiredAnswersFollowAppLanguage() throws Exception {
        action("evaluateClientStatus", org.smartregister.chw.hf.R.string.kvp_client_status, Map.of());
        ReflectionHelpers.callInstanceMethod(interactor, "updateCervicalScreening");
        BaseKvpVisitAction cervical = selectedAction(org.smartregister.chw.hf.R.string.kvp_cervical_screening);
        assertRequiredRadioSave(cervical, "cervical_cancer_screening", "screened");

        ReflectionHelpers.setField(interactor, "memberObject", member("male"));
        BaseKvpVisitAction vmmc = action("evaluateVmmc", org.smartregister.chw.hf.R.string.kvp_vmmc, Map.of());
        assertRequiredRadioSave(vmmc, "vmcc_provided", "not_provided");
    }

    private void assertRequiredRadioSave(BaseKvpVisitAction action, String field, String code) throws Exception {
        try (ActivityController<FamilyWizardFormActivity> controller = open(action, FamilyWizardFormActivity.class)) {
            FamilyWizardFormActivity form = controller.get();
            assertSaveError(form, field, answerRequired());
            choose(form, field, code);
            save(form, action);
            assertFalse(((View) widget(form, field).getParent()).findViewById(R.id.error_textView).isShown());
        }
        assertAnswer(event(action), field, code);
    }

    private static List<String> htsCaptions(MarpHtsFormActivity form) {
        return List.of(note(form, PREP_NOTE, R.drawable.toaster_notes_info, R.drawable.ic_icon_info),
                note(form, JIPIME_NOTE, R.drawable.toaster_notes_info, R.drawable.ic_icon_info));
    }

    private BaseKvpVisitAction action(String method, int title, Map<String, List<VisitDetail>> details) {
        ReflectionHelpers.callInstanceMethod(interactor, method, ClassParameter.from(Map.class, details));
        return selectedAction(title);
    }

    private BaseKvpVisitAction selectedAction(int title) {
        Map<String, BaseKvpVisitAction> actions = ReflectionHelpers.getField(interactor, "actionList");
        BaseKvpVisitAction action = actions.get(biomedical.getString(title));
        assertNotNull(biomedical.getString(title), action);
        return action;
    }

    private <T extends FamilyWizardFormActivity> ActivityController<T> open(BaseKvpVisitAction action, Class<T> type)
            throws Exception {
        return open(biomedical, action, type);
    }

    private static <T extends FamilyWizardFormActivity> ActivityController<T> open(
            BaseKvpVisitActivity activity, BaseKvpVisitAction action, Class<T> type) throws Exception {
        activity.startFormActivity(new JSONObject(action.getJsonPayload()));
        Intent intent = shadowOf(activity).getNextStartedActivityForResult().intent;
        assertEquals(type.getName(), intent.getComponent().getClassName());
        ActivityController<T> controller = Robolectric.buildActivity(type, intent);
        controller.get().setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
        controller.setup();
        settle(controller.get());
        return controller;
    }

    private static MemberObject member(String gender) {
        MemberObject member = mock(MemberObject.class);
        when(member.getBaseEntityId()).thenReturn(CLIENT);
        when(member.getGender()).thenReturn(gender);
        return member;
    }

    private String copy(String english, String kiswahili) {
        return "sw".equals(appLanguage) ? kiswahili : english;
    }

    private static View widget(FamilyWizardFormActivity form, String key) {
        View widget = form.getFormDataView("step1:" + key);
        assertNotNull(key, widget);
        return widget;
    }

    private static RadioButton radio(FamilyWizardFormActivity form, String key, String code) {
        ViewGroup group = (ViewGroup) widget(form, key);
        for (int i = 0; i < group.getChildCount(); i++) {
            View item = group.getChildAt(i);
            if (code.equals(item.getTag(R.id.childKey))) {
                return item.findViewById((int) item.getTag(R.id.native_radio_button_view_id));
            }
        }
        throw new AssertionError(key + "/" + code);
    }

    private static void choose(FamilyWizardFormActivity form, String key, String code) throws Exception {
        RadioButton option = radio(form, key, code);
        assertTrue(key, option.isShown() && option.isEnabled());
        option.performClick();
        settle(form);
    }

    private static String note(FamilyWizardFormActivity form, String key, int background, int icon) {
        View row = toaster(form, key);
        assertTrue(key, row.isShown());
        assertEquals(background, shadowOf(row.findViewById(R.id.toaster_notes_layout)
                .getBackground()).getCreatedFromResId());
        ImageView image = row.findViewById(R.id.toaster_notes_image);
        assertEquals(icon, shadowOf(image.getDrawable()).getCreatedFromResId());
        TextView text = row.findViewById(R.id.toaster_notes_text);
        return text.getText().toString();
    }

    private static View toaster(FamilyWizardFormActivity form, String key) {
        View row = findViewByAddress(form.findViewById(R.id.container), "step1:" + key);
        assertNotNull(key, row);
        return row;
    }

    private static View findViewByAddress(View view, String address) {
        if (address.equals(view.getTag(R.id.address))) {
            return view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = findViewByAddress(group.getChildAt(i), address);
                if (match != null) {
                    return match;
                }
            }
        }
        return null;
    }

    private static void save(FamilyWizardFormActivity form, BaseKvpVisitAction action) {
        JsonFormFragment fragment = pressSave(form);
        assertEquals(fragment.getPresenter().getInvalidFields().keySet().toString(),
                Activity.RESULT_OK, shadowOf(form).getResultCode());
        action.setJsonPayload(shadowOf(form).getResultIntent().getStringExtra("json"));
    }

    private static JsonFormFragment pressSave(FamilyWizardFormActivity form) {
        JsonFormFragment fragment = (JsonFormFragment) form.getSupportFragmentManager().findFragmentById(R.id.container);
        assertNotNull(fragment);
        fragment.onOptionsItemSelected(new RoboMenuItem(R.id.action_save));
        shadowOf(Looper.getMainLooper()).idle();
        return fragment;
    }

    private static void settle(FamilyWizardFormActivity form) throws Exception {
        for (int i = 0; i < 2; i++) {
            CountDownLatch queued = new CountDownLatch(1);
            form.getAppExecutors().diskIO().execute(queued::countDown);
            assertTrue(queued.await(5, TimeUnit.SECONDS));
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private static Event event(BaseKvpVisitAction action) throws Exception {
        return KvpJsonFormUtils.processVisitJsonForm(mock(AllSharedPreferences.class), CLIENT,
                Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT, Map.of(action.getTitle(), action.getJsonPayload()),
                "ec_kvp_bio_medical_services");
    }

    private static Map<String, List<VisitDetail>> details(Event event) throws Exception {
        return NCUtil.eventsObsToDetails(event.getObs(), "synthetic-visit", CLIENT);
    }

    private static void assertAnswer(Event event, String key, String code) {
        Obs answer = observation(event, key);
        assertNotNull(key, answer);
        assertEquals(key, answer.getFieldCode());
        assertEquals(List.of(code), answer.getValues());
    }

    private static Obs observation(Event event, String key) {
        return event.getObs().stream().filter(obs -> key.equals(obs.getFormSubmissionField())).findFirst().orElse(null);
    }
}
