package org.smartregister.chw.hf.resources;

import static com.vijay.jsonwizard.constants.JsonFormConstants.PERFORM_FORM_TRANSLATION;
import static android.app.Activity.RESULT_OK;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Intent;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.fragments.JsonFormFragment;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.ParameterizedRobolectricTestRunner;
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters;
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
import org.smartregister.chw.hf.activity.KvpBioMedicalServiceActivity;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.hf.activity.KvpRegisterActivity;
import org.smartregister.chw.hf.fragment.KvpScreeningJsonFormFragment;
import org.smartregister.chw.hf.interactor.KvpBioMedicalServiceInteractor;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.family.FamilyLibrary;
import org.smartregister.family.activity.FamilyWizardFormActivity;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.sync.CloudantDataHandler;
import org.smartregister.util.FormUtils;
import org.smartregister.util.JsonFormUtils;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class MarpWhrAndHepatitisLocaleTest {
    private final String appLanguage;
    private final String androidLanguage;
    private final Locale originalLocale = Locale.getDefault();

    public MarpWhrAndHepatitisLocaleTest(String appLanguage, String androidLanguage) {
        this.appLanguage = appLanguage;
        this.androidLanguage = androidLanguage;
    }

    @Parameters(name = "app={0}, Android={1}")
    public static Object[][] languages() {
        return new Object[][]{{"en", "en"}, {"en", "sw"}, {"sw", "en"}, {"sw", "sw"}};
    }

    @Before
    public void setLanguages() {
        RuntimeEnvironment.setQualifiers(androidLanguage);
        Locale.setDefault(Locale.forLanguageTag(androidLanguage));
        Application application = RuntimeEnvironment.getApplication();
        PreferenceManager.getDefaultSharedPreferences(application).edit().putString("locale", appLanguage).apply();
        CoreLibrary.init(org.smartregister.Context.getInstance().updateApplicationContext(application));
        // FormUtils opens the event store at construction, though these lookups read only packaged assets.
        ReflectionHelpers.setStaticField(CloudantDataHandler.class, "instance", mock(CloudantDataHandler.class));
        assertEquals(androidLanguage, application.getResources().getConfiguration().getLocales().get(0).getLanguage());
        assertEquals(appLanguage, NativeFormLangUtils.getLanguage(application));
    }

    @After
    public void restoreLocale() {
        Locale.setDefault(originalLocale);
        ReflectionHelpers.setStaticField(FormUtils.class, "instance", null);
        ReflectionHelpers.setStaticField(CloudantDataHandler.class, "instance", null);
        ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", null);
        ReflectionHelpers.setStaticField(CoreLibrary.class, "instance", null);
        ReflectionHelpers.setStaticField(FamilyLibrary.class, "instance", null);
    }

    @Test
    public void whrAnswersFollowAppLanguageAndKeepTheirCodes() throws Exception {
        KvpRegisterActivity register = Robolectric.buildActivity(KvpRegisterActivity.class).get();
        JSONObject form = FormUtils.getInstance(register).getFormJson("kvp_screening_female");
        form.getJSONObject("global").put("age", 26).put("gender", "female");
        field(form, "step3", "sexual_intercourse").put("value", "yes");
        register.startFormActivity(form);
        Intent launch = shadowOf(register).getNextStartedActivityForResult().intent;
        assertTrue(launch.getBooleanExtra(PERFORM_FORM_TRANSLATION, false));

        try (ActivityController<KvpJsonWizardFormActivity> controller = open(KvpJsonWizardFormActivity.class, launch)) {
            KvpJsonWizardFormActivity wizard = controller.get();
            wizard.getSupportFragmentManager().beginTransaction()
                    .replace(R.id.container, KvpScreeningJsonFormFragment.getFormFragment("step5")).commitNow();
            shadowOf(Looper.getMainLooper()).idle();
            JSONObject displayed = wizard.getmJSONObject();
            assertFalse(displayed.toString().contains("{{"));
            JSONObject sexForMoney = field(displayed, "step5", "sex_for_money");
            JSONObject mainIncome = field(displayed, "step5", "main_income_source_is_sex");
            assertOptions(sexForMoney, List.of("yes", "no"), List.of(copy("Yes", "Ndiyo"), copy("No", "Hapana")));
            assertOptions(mainIncome, List.of("yes", "no"), List.of(copy("Yes", "Ndiyo"), copy("No", "Hapana")));

            assertFalse(radio(wizard, "step5", mainIncome, 0).isShown());
            assertRequired(wizard, "sex_for_money");
            choose(wizard, "step5", sexForMoney, 1);
            assertFalse(radio(wizard, "step5", mainIncome, 0).isShown());
            choose(wizard, "step5", sexForMoney, 0);
            assertRequired(wizard, "main_income_source_is_sex");
            choose(wizard, "step5", mainIncome, 0);
            choose(wizard, "step5", mainIncome, 1);
            assertNoErrors(wizard);
        }
    }

    @Test
    public void drugUseAndMalePartnerChoicesUseTheSelectedAppLanguage() throws Exception {
        for (String sex : List.of("female", "male")) {
            KvpRegisterActivity register = Robolectric.buildActivity(KvpRegisterActivity.class).get();
            JSONObject form = FormUtils.getInstance(register).getFormJson("kvp_screening_" + sex);
            form.getJSONObject("global").put("age", 26).put("gender", sex);
            field(form, "step3", "sexual_intercourse").put("value", "yes");
            register.startFormActivity(form);
            Intent launch = shadowOf(register).getNextStartedActivityForResult().intent;

            try (ActivityController<KvpJsonWizardFormActivity> controller = open(KvpJsonWizardFormActivity.class, launch)) {
                KvpJsonWizardFormActivity wizard = controller.get();
                mountStep(wizard, "step1");
                JSONObject displayed = wizard.getmJSONObject();
                assertRequired(wizard, "drug_use");
                choose(wizard, "step1", field(displayed, "step1", "drug_use"), 0);
                assertNoErrors(wizard);

                mountStep(wizard, "step2");
                assertRequired(wizard, "drug_injection");
                choose(wizard, "step2", field(displayed, "step2", "drug_injection"), 1);
                assertNoErrors(wizard);

                if ("male".equals(sex)) {
                    mountStep(wizard, "step5");
                    JSONObject partner = field(displayed, "step5", "sexual_intercourse_with");
                    assertOptions(partner, List.of("man", "woman", "both"),
                            List.of(copy("Man", "Mwanaume"), copy("Woman", "Mwanamke"), copy("Both", "Wote")));
                    assertRequired(wizard, "sexual_intercourse_with");
                    choose(wizard, "step5", partner, 2);
                    assertNoErrors(wizard);
                }
            }
        }
    }

    private static void mountStep(KvpJsonWizardFormActivity wizard, String step) {
        wizard.getSupportFragmentManager().beginTransaction()
                .replace(R.id.container, KvpScreeningJsonFormFragment.getFormFragment(step)).commitNow();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void assertRequired(FamilyWizardFormActivity wizard, String key) {
        var presenter = ((JsonFormFragment) wizard.getSupportFragmentManager().findFragmentById(R.id.container))
                .getPresenter();
        presenter.validateAndWriteValues();
        var status = presenter.getInvalidFields().entrySet().stream()
                .filter(field -> field.getKey().endsWith(":" + key))
                .findFirst().orElseThrow(() -> new AssertionError(key)).getValue();
        assertEquals(key, copy("Please select an answer", "Tafadhali chagua jibu"), status.getErrorMessage());
    }

    private static void assertNoErrors(FamilyWizardFormActivity wizard) {
        var presenter = ((JsonFormFragment) wizard.getSupportFragmentManager().findFragmentById(R.id.container))
                .getPresenter();
        presenter.validateAndWriteValues();
        assertTrue(presenter.getInvalidFields().keySet().toString(), presenter.getInvalidFields().isEmpty());
    }

    @Test
    public void hepatitisPromptsFollowAppLanguageAndKeepBothResultBranches() throws Exception {
        KvpBioMedicalServiceActivity visit = Robolectric.buildActivity(KvpBioMedicalServiceActivity.class).get();
        BaseKvpVisitAction action = hepatitisAction(visit);
        JSONObject form = new JSONObject(action.getJsonPayload());
        assertFalse(form.toString().contains("{{"));
        assertEquals(copy("Hepatitis B & C", "Homa ya Ini B & C"), form.getJSONObject("step1").getString("title"));

        try (ActivityController<FamilyWizardFormActivity> controller = openHepatitis(visit, action)) {
            FamilyWizardFormActivity wizard = controller.get();
            for (String virus : List.of("B", "C")) {
                String prefix = "hep_" + virus.toLowerCase(Locale.ROOT);
                String abbreviation = "H" + virus + "V";
                JSONObject displayed = wizard.getmJSONObject();
                JSONObject tested = field(displayed, "step1", prefix + "_testing");
                JSONObject returned = field(displayed, "step1", prefix + "_result_given");
                JSONObject result = field(displayed, "step1", prefix + "_result");
                assertEquals(copy("Has a client been tested for Hepatitis " + virus + " virus (" + abbreviation + ")",
                        "Je, mteja amepimwa virusi vya homa ya ini aina ya " + virus + " (" + abbreviation + ")?"),
                        tested.getString("label"));
                assertEquals(copy(abbreviation + " result returned?", "Majibu ya " + abbreviation + " yamerudi?"),
                        returned.getString("label"));
                assertEquals(copy(abbreviation + " test result", "Majibu ya kipimo cha " + abbreviation),
                        result.getString("label"));
                assertOptions(tested, List.of("yes", "no"), List.of(copy("Yes", "Ndiyo"), copy("No", "Hapana")));
                assertOptions(returned, List.of("yes", "no"),
                        List.of(copy("Yes", "Ndiyo"), copy("No, waiting result", "Hapana, anasubiri majibu")));
                assertOptions(result, List.of("negative", "positive"),
                        List.of(copy("Negative", "Hasi"), copy("Positive", "Chanya")));

                assertRequired(wizard, prefix + "_testing");
                assertFalse(radio(wizard, "step1", returned, 0).isShown());
                choose(wizard, "step1", tested, 1);
                assertFalse(radio(wizard, "step1", returned, 0).isShown());
                choose(wizard, "step1", tested, 0);
                assertRequired(wizard, prefix + "_result_given");
                assertFalse(radio(wizard, "step1", result, 0).isShown());
                choose(wizard, "step1", returned, 1);
                assertFalse(radio(wizard, "step1", result, 0).isShown());
                choose(wizard, "step1", returned, 0);
                assertRequired(wizard, prefix + "_result");
                choose(wizard, "step1", result, "B".equals(virus) ? 1 : 0);
            }
            assertNoErrors(wizard);
            save(wizard, action);
            JSONObject saved = new JSONObject(action.getJsonPayload());
            assertCodedAnswer(field(saved, "step1", "hep_b_testing"), "yes");
            assertCodedAnswer(field(saved, "step1", "hep_b_result_given"), "yes");
            assertCodedAnswer(field(saved, "step1", "hep_b_result"), "positive");
            assertCodedAnswer(field(saved, "step1", "hep_c_testing"), "yes");
            assertCodedAnswer(field(saved, "step1", "hep_c_result_given"), "yes");
            assertCodedAnswer(field(saved, "step1", "hep_c_result"), "negative");
        }
    }

    @Test
    public void hepatitisSaveKeepsHbvPendingAndRecordsOnlyHcvResult() throws Exception {
        KvpBioMedicalServiceActivity visit = Robolectric.buildActivity(KvpBioMedicalServiceActivity.class).get();
        BaseKvpVisitAction action = hepatitisAction(visit);
        try (ActivityController<FamilyWizardFormActivity> controller = openHepatitis(visit, action)) {
            FamilyWizardFormActivity wizard = controller.get();
            JSONObject form = wizard.getmJSONObject();
            choose(wizard, "step1", field(form, "step1", "hep_b_testing"), 0);
            choose(wizard, "step1", field(form, "step1", "hep_b_result_given"), 1);
            choose(wizard, "step1", field(form, "step1", "hep_c_testing"), 0);
            choose(wizard, "step1", field(form, "step1", "hep_c_result_given"), 0);
            assertFalse(radio(wizard, "step1", field(form, "step1", "hep_b_result"), 0).isShown());
            choose(wizard, "step1", field(form, "step1", "hep_c_result"), 0);
            save(wizard, action);
        }

        Event event = KvpJsonFormUtils.processVisitJsonForm(mock(AllSharedPreferences.class),
                "synthetic-hepatitis-client", Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT,
                Map.of(action.getTitle(), action.getJsonPayload()), "ec_kvp_bio_medical_services");
        assertNotNull(event);
        assertObservation(event, "hep_b_testing", "yes");
        assertObservation(event, "hep_b_testing_given", "no");
        assertObservation(event, "hep_c_testing", "yes");
        assertObservation(event, "hep_c_testing_given", "yes");
        assertObservation(event, "hep_c_result", "negative");
        assertFalse(event.getObs().stream().anyMatch(obs -> "hep_b_result".equals(obs.getFieldCode())));
    }

    @Test
    public void savesAndReopensBothWaitingAnswersByTheirOriginalCode() throws Exception {
        KvpBioMedicalServiceActivity visit = Robolectric.buildActivity(KvpBioMedicalServiceActivity.class).get();
        BaseKvpVisitAction action = hepatitisAction(visit);
        try (ActivityController<FamilyWizardFormActivity> controller = openHepatitis(visit, action)) {
            FamilyWizardFormActivity wizard = controller.get();
            JSONObject form = wizard.getmJSONObject();
            for (String prefix : List.of("hep_b", "hep_c")) {
                choose(wizard, "step1", field(form, "step1", prefix + "_testing"), 0);
                choose(wizard, "step1", field(form, "step1", prefix + "_result_given"), 1);
            }
            save(wizard, action);
        }

        Event event = KvpJsonFormUtils.processVisitJsonForm(mock(AllSharedPreferences.class),
                "synthetic-hepatitis-client", Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT,
                Map.of(action.getTitle(), action.getJsonPayload()), "ec_kvp_bio_medical_services");
        assertNotNull(event);
        assertObservation(event, "hep_b_testing_given", "no");
        assertObservation(event, "hep_c_testing_given", "no");

        Map<String, List<VisitDetail>> details = NCUtil.eventsObsToDetails(
                event.getObs(), "synthetic-hepatitis-visit", "synthetic-hepatitis-client");
        try (ActivityController<FamilyWizardFormActivity> controller = openHepatitis(visit, hepatitisAction(visit, details))) {
            FamilyWizardFormActivity wizard = controller.get();
            for (String prefix : List.of("hep_b", "hep_c")) {
                JSONObject reopened = field(wizard.getmJSONObject(), "step1", prefix + "_result_given");
                RadioButton waiting = radio(wizard, "step1", reopened, 1);
                assertTrue(waiting.isShown());
                assertTrue(waiting.isChecked());
                assertEquals(copy("No, waiting result", "Hapana, anasubiri majibu"), waiting.getText().toString());
                assertCodedAnswer(reopened, "no");
            }
        }
    }

    private BaseKvpVisitAction hepatitisAction(KvpBioMedicalServiceActivity visit) {
        return hepatitisAction(visit, Map.of());
    }

    private BaseKvpVisitAction hepatitisAction(KvpBioMedicalServiceActivity visit, Map<String, List<VisitDetail>> details) {
        CoreConstants.JSON_FORM.setLocaleAndAssetManager(
                Locale.forLanguageTag(appLanguage), RuntimeEnvironment.getApplication().getAssets());
        FamilyLibrary.init(CoreLibrary.getInstance().context(), new HealthFacilityApplication().getMetadata(), 67, 32);
        ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", mock(KvpLibrary.class));
        KvpBioMedicalServiceInteractor interactor = new KvpBioMedicalServiceInteractor(false, null, null, null, null);
        ReflectionHelpers.setField(interactor, "context", visit);
        ReflectionHelpers.callInstanceMethod(interactor, "evaluateHepatitis", ClassParameter.from(Map.class, details));
        Map<String, BaseKvpVisitAction> actions = ReflectionHelpers.getField(interactor, "actionList");
        BaseKvpVisitAction action = actions.get(visit.getString(org.smartregister.chw.hf.R.string.kvp_heptitis_test));
        assertNotNull(action);
        assertEquals("kvp_hepatitis", action.getFormName());
        return action;
    }

    private static ActivityController<FamilyWizardFormActivity> openHepatitis(
            KvpBioMedicalServiceActivity visit, BaseKvpVisitAction action) throws Exception {
        visit.startFormActivity(new JSONObject(action.getJsonPayload()));
        Intent launch = shadowOf(visit).getNextStartedActivityForResult().intent;
        assertEquals(FamilyWizardFormActivity.class.getName(), launch.getComponent().getClassName());
        return open(FamilyWizardFormActivity.class, launch);
    }

    private static void save(FamilyWizardFormActivity wizard, BaseKvpVisitAction action) {
        JsonFormFragment fragment = (JsonFormFragment) wizard.getSupportFragmentManager().findFragmentById(R.id.container);
        fragment.onOptionsItemSelected(new RoboMenuItem(R.id.action_save));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(RESULT_OK, shadowOf(wizard).getResultCode());
        action.setJsonPayload(shadowOf(wizard).getResultIntent().getStringExtra("json"));
    }

    private static void assertObservation(Event event, String fieldCode, String value) {
        List<Obs> matching = event.getObs().stream().filter(obs -> fieldCode.equals(obs.getFieldCode()))
                .collect(Collectors.toList());
        assertEquals(fieldCode, 1, matching.size());
        assertEquals(fieldCode, List.of(value), matching.get(0).getValues());
    }

    private String copy(String english, String kiswahili) {
        return "sw".equals(appLanguage) ? kiswahili : english;
    }

    private static <T extends FamilyWizardFormActivity> ActivityController<T> open(Class<T> activity, Intent launch) {
        ActivityController<T> controller = Robolectric.buildActivity(activity, launch);
        controller.get().setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
        controller.setup();
        shadowOf(Looper.getMainLooper()).idle();
        return controller;
    }

    private static JSONObject field(JSONObject form, String step, String key) throws Exception {
        JSONObject field = JsonFormUtils.getFieldJSONObject(form.getJSONObject(step).getJSONArray("fields"), key);
        assertNotNull(key, field);
        return field;
    }

    private static RadioButton radio(FamilyWizardFormActivity wizard, String step, JSONObject field, int index)
            throws Exception {
        String address = step + ":" + field.getString("key");
        ViewGroup group = (ViewGroup) wizard.getFormDataView(address);
        assertNotNull(address, group);
        View option = group.getChildAt(index);
        RadioButton radio = option.findViewById((Integer) option.getTag(R.id.native_radio_button_view_id));
        assertNotNull(address + " option " + index, radio);
        return radio;
    }

    private static void assertOptions(JSONObject field, List<String> codes, List<String> captions) throws Exception {
        assertEquals(codes.size(), field.getJSONArray("options").length());
        for (int i = 0; i < codes.size(); i++) {
            JSONObject option = field.getJSONArray("options").getJSONObject(i);
            assertEquals(codes.get(i), option.getString("key"));
            assertEquals(codes.get(i), option.getString("openmrs_entity_id"));
            assertEquals(captions.get(i), option.getString("text"));
        }
    }

    private static void choose(FamilyWizardFormActivity wizard, String step, JSONObject field, int index)
            throws Exception {
        RadioButton radio = radio(wizard, step, field, index);
        String key = field.getString("key");
        assertTrue(key, radio.isShown());
        radio.performClick();
        shadowOf(Looper.getMainLooper()).idle();

        JSONObject option = field.getJSONArray("options").getJSONObject(index);
        String code = option.getString("key");
        assertEquals(option.getString("text"), radio.getText().toString());
        assertCodedAnswer(field(wizard.getmJSONObject(), step, key), code);
    }

    private static void assertCodedAnswer(JSONObject selected, String code) throws Exception {
        assertEquals(code, selected.getString("value"));
        Event event = new Event();
        JsonFormUtils.addObservation(event, selected);
        assertEquals(1, event.getObs().size());
        assertEquals(selected.getString("openmrs_entity_id"), event.getObs().get(0).getFieldCode());
        assertEquals(List.of(code), event.getObs().get(0).getValues());
    }
}
