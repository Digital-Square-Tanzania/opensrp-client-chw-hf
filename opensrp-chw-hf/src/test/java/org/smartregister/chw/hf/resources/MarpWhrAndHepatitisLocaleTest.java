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
import org.smartregister.CoreLibrary;
import org.smartregister.chw.core.utils.CoreConstants;
import org.smartregister.chw.hf.HealthFacilityApplication;
import org.smartregister.chw.hf.actionhelper.kvp.KvpHepatitisActionHelper;
import org.smartregister.chw.hf.activity.KvpBioMedicalServiceActivity;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.hf.activity.KvpRegisterActivity;
import org.smartregister.chw.hf.fragment.KvpScreeningJsonFormFragment;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.family.FamilyLibrary;
import org.smartregister.family.activity.FamilyWizardFormActivity;
import org.smartregister.sync.CloudantDataHandler;
import org.smartregister.util.FormUtils;
import org.smartregister.util.JsonFormUtils;

import java.util.List;
import java.util.Locale;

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
            choose(wizard, "step5", sexForMoney, 1);
            assertFalse(radio(wizard, "step5", mainIncome, 0).isShown());
            choose(wizard, "step5", sexForMoney, 0);
            choose(wizard, "step5", mainIncome, 0);
            choose(wizard, "step5", mainIncome, 1);
        }
    }

    @Test
    public void hepatitisPromptsFollowAppLanguageAndKeepBothResultBranches() throws Exception {
        BaseKvpVisitAction action = new BaseKvpVisitAction.Builder(RuntimeEnvironment.getApplication(), "Hepatitis")
                .withFormName("kvp_hepatitis").withHelper(new KvpHepatitisActionHelper()).build();
        JSONObject form = new JSONObject(action.getJsonPayload());
        assertFalse(form.toString().contains("{{"));
        assertEquals(copy("Hepatitis B & C", "Homa ya Ini B & C"), form.getJSONObject("step1").getString("title"));

        CoreConstants.JSON_FORM.setLocaleAndAssetManager(
                Locale.forLanguageTag(appLanguage), RuntimeEnvironment.getApplication().getAssets());
        FamilyLibrary.init(CoreLibrary.getInstance().context(), new HealthFacilityApplication().getMetadata(), 67, 32);
        KvpBioMedicalServiceActivity visit = Robolectric.buildActivity(KvpBioMedicalServiceActivity.class).get();
        visit.startFormActivity(form);
        Intent launch = shadowOf(visit).getNextStartedActivityForResult().intent;
        assertEquals(FamilyWizardFormActivity.class.getName(), launch.getComponent().getClassName());

        try (ActivityController<FamilyWizardFormActivity> controller = open(FamilyWizardFormActivity.class, launch)) {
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
                assertOptions(tested, List.of("yes", "no"), List.of("Yes", "No"));
                assertOptions(returned, List.of("yes", "no"), List.of("Yes", "No,waiting result"));
                assertOptions(result, List.of("negative", "positive"),
                        List.of(copy("Negative", "Hasi"), copy("Positive", "Chanya")));

                assertFalse(radio(wizard, "step1", returned, 0).isShown());
                choose(wizard, "step1", tested, 1);
                assertFalse(radio(wizard, "step1", returned, 0).isShown());
                choose(wizard, "step1", tested, 0);
                assertFalse(radio(wizard, "step1", result, 0).isShown());
                choose(wizard, "step1", returned, 1);
                assertFalse(radio(wizard, "step1", result, 0).isShown());
                choose(wizard, "step1", returned, 0);
                choose(wizard, "step1", result, "B".equals(virus) ? 1 : 0);
            }
            JsonFormFragment fragment = (JsonFormFragment) wizard.getSupportFragmentManager().findFragmentById(R.id.container);
            fragment.onOptionsItemSelected(new RoboMenuItem(R.id.action_save));
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(RESULT_OK, shadowOf(wizard).getResultCode());
            action.setJsonPayload(shadowOf(wizard).getResultIntent().getStringExtra("json"));
            JSONObject saved = new JSONObject(action.getJsonPayload());
            assertCodedAnswer(field(saved, "step1", "hep_b_testing"), "yes");
            assertCodedAnswer(field(saved, "step1", "hep_b_result_given"), "yes");
            assertCodedAnswer(field(saved, "step1", "hep_b_result"), "positive");
            assertCodedAnswer(field(saved, "step1", "hep_c_testing"), "yes");
            assertCodedAnswer(field(saved, "step1", "hep_c_result_given"), "yes");
            assertCodedAnswer(field(saved, "step1", "hep_c_result"), "negative");
        }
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
