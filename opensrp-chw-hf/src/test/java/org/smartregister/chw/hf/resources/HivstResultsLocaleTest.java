package org.smartregister.chw.hf.resources;

import static android.app.Activity.RESULT_CANCELED;
import static android.app.Activity.RESULT_OK;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Intent;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.lifecycle.Lifecycle;

import com.vijay.jsonwizard.NativeFormLibrary;
import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.constants.JsonFormConstants;
import com.vijay.jsonwizard.fragments.JsonFormFragment;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONArray;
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
import org.smartregister.chw.hf.activity.HivstResultViewActivity;
import org.smartregister.chw.hf.fragment.HivstResultsViewFragment;
import org.smartregister.chw.hivst.contract.BaseHivstResultViewContract;
import org.smartregister.chw.hivst.provider.HivstResultsViewProvider;
import org.smartregister.chw.hivst.util.Constants;
import org.smartregister.chw.hivst.util.DBConstants;
import org.smartregister.client.utils.contract.ClientFormContract;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.commonregistry.CommonPersonObjectClient;
import org.smartregister.family.FamilyLibrary;
import org.smartregister.family.activity.FamilyWizardFormActivity;
import org.smartregister.sync.CloudantDataHandler;
import org.smartregister.util.JsonFormUtils;
import org.smartregister.view.activity.MultiLanguageActivity;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class HivstResultsLocaleTest {
    private static final String CLIENT = "synthetic-client";
    private static final String FOUND = "has_the_client_been_found";
    private static final String DISCLOSE = "disclose_result";
    private static final String CLIENT_RESULT = "client_test_result";
    private static final String CLIENT_REFERRAL = "prompt_for_referral";
    private static final String CLIENT_KIT = "prompt_for_invalid_or_wastage_for_client";
    private static final String OTHER_REFERRAL = "prompt_for_referral_for_peer_or_sexual_partner";
    private static final String OTHER_KIT = "prompt_for_invalid_or_wastage_for_peer_or_sexual_partner";
    private static final String SOURCE_SUBMISSION = "source_form_submission_id";

    private final String appLanguage;
    private final String androidLanguage;
    private final Locale originalLocale = Locale.getDefault();
    private ClientFormContract.Dao previousDao;

    public HivstResultsLocaleTest(String appLanguage, String androidLanguage) {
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
        CoreConstants.JSON_FORM.setLocaleAndAssetManager(Locale.forLanguageTag(appLanguage), application.getAssets());
        FamilyLibrary.init(CoreLibrary.getInstance().context(), new HealthFacilityApplication().getMetadata(), 67, 32);
        ReflectionHelpers.setStaticField(CloudantDataHandler.class, "instance", mock(CloudantDataHandler.class));
        // An empty, configured repository exercises the real fallback to the packaged form.
        previousDao = NativeFormLibrary.getInstance().getClientFormDao();
        NativeFormLibrary.getInstance().setClientFormDao(mock(ClientFormContract.Dao.class));
        assertEquals(androidLanguage, application.getResources().getConfiguration().getLocales().get(0).getLanguage());
        assertEquals(appLanguage, NativeFormLangUtils.getLanguage(application));
    }

    @After
    public void restoreLocale() {
        NativeFormLibrary.getInstance().setClientFormDao(previousDao);
        ReflectionHelpers.setStaticField(CloudantDataHandler.class, "instance", null);
        ReflectionHelpers.setStaticField(CoreLibrary.class, "instance", null);
        ReflectionHelpers.setStaticField(FamilyLibrary.class, "instance", null);
        Locale.setDefault(originalLocale);
    }

    @Test
    public void offSiteClientShowsRequiredFeedbackAndRecordsTheExactKit() throws Exception {
        recordResult("client", "assisted_testing_off_site", (wizard) -> {
            assertQuestion(wizard, FOUND, copy("Has the client been found?", "Je, mteja amepatikana?"));
            assertYesNo(wizard, FOUND);
            assertRequired(wizard, FOUND);
            assertFalse(radio(wizard, DISCLOSE, 0).isShown());
            choose(wizard, FOUND, 0);
            assertQuestion(wizard, DISCLOSE, copy("Did the client disclose the result?", "Je, mteja ametoa majibu?"));
            assertYesNo(wizard, DISCLOSE);
            assertRequired(wizard, DISCLOSE);
            assertFalse(radio(wizard, CLIENT_RESULT, 0).isShown());
            choose(wizard, DISCLOSE, 0);
            assertQuestion(wizard, CLIENT_RESULT, copy("Select the client's test result", "Chagua majibu ya kipimo cha mteja"));
            assertRequired(wizard, CLIENT_RESULT);
            assertOptions(wizard, CLIENT_RESULT, false);
            choose(wizard, CLIENT_RESULT, 0);
            assertNote(wizard, CLIENT_REFERRAL, copy("The client should be linked for HIV conventional test",
                    "Mteja anapaswa kuunganishwa na huduma ya upimaji wa kawaida wa VVU"));
            assertFalse(note(wizard, CLIENT_KIT).isShown());
            choose(wizard, CLIENT_RESULT, 1);
            assertTrue(note(wizard, CLIENT_REFERRAL).isShown());
            choose(wizard, CLIENT_RESULT, 2);
            assertFalse(note(wizard, CLIENT_REFERRAL).isShown());
            assertNote(wizard, CLIENT_KIT, copy("Provide additional kit", "Toa kifaa cha ziada cha Jipime"));
            choose(wizard, CLIENT_RESULT, 3);
            assertTrue(note(wizard, CLIENT_KIT).isShown());
            choose(wizard, CLIENT_RESULT, 0);
        }, CLIENT_RESULT, "reactive", "yes");
    }

    @Test
    public void peerResultKeepsThePeerKitAndResultCode() throws Exception {
        checkOtherRecipient("peer_friend", "peer_test_result", "sexual_partner_test_result",
                copy("Select the peer's test result", "Chagua majibu ya kipimo cha rafiki"), 4, "not_returned");
    }

    @Test
    public void partnerResultKeepsThePartnerKitAndResultCode() throws Exception {
        checkOtherRecipient("sexual_partner", "sexual_partner_test_result", "peer_test_result",
                copy("Select the sexual partner's test result", "Chagua majibu ya kipimo cha mwenza wa ngono"),
                2, "invalid");
    }

    @Test
    public void nonReactiveEntryAndResolvedKitRowUseTheSameCaption() throws Exception {
        String expected = copy("Non-reactive", "Hana viashiria");
        JSONObject saved = recordResult("client", "assisted_testing_off_site", wizard -> {
            choose(wizard, FOUND, 0);
            choose(wizard, DISCLOSE, 0);
            assertEquals(expected, radio(wizard, CLIENT_RESULT, 1).getText().toString());
            choose(wizard, CLIENT_RESULT, 1);
        }, CLIENT_RESULT, "non_reactive", "yes");

        // Use the captured result and issuance link at the saved-list projection boundary.
        var client = new CommonPersonObjectClient(CLIENT, Map.of(), "Synthetic");
        Map<String, String> projection = Map.of(DBConstants.KEY.BASE_ENTITY_ID, CLIENT,
                DBConstants.KEY.ENTITY_ID, "synthetic-kit-client", DBConstants.KEY.KIT_FOR, "client",
                DBConstants.KEY.KIT_CODE, "SYNTHETIC-KIT",
                DBConstants.KEY.SOURCE_FORM_SUBMISSION_ID, field(saved, SOURCE_SUBMISSION).getString("value"),
                DBConstants.KEY.HIVST_RESULT, field(saved, "hivst_result").getString("value"));
        client.setColumnmaps(projection);
        try (var host = Robolectric.buildActivity(MultiLanguageActivity.class)) {
            host.get().setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
            host.create();
            HivstResultsViewProvider provider = new HivstResultsViewProvider(host.get(), null, null, Set.of());
            var row = provider.createViewHolder(new LinearLayout(host.get()));
            provider.getView(null, client, row);
            assertEquals(expected, row.hivstResult.getText().toString());
            assertEquals("SYNTHETIC-KIT", row.kitCode.getText().toString());
            assertEquals(View.VISIBLE, row.hivstWrapper.getVisibility());
            assertEquals(View.GONE, row.recordHivstResult.getVisibility());
            assertSame(client, row.recordHivstResult.getTag());
            assertEquals(projection, client.getColumnmaps());
        }
    }

    @Test
    public void localizedRepositoryFormTakesPrecedenceOverTheAsset() throws Exception {
        String identity = Constants.FORMS.HIVST_RECORD_RESULTS;
        String localizedIdentity = "sw".equals(appLanguage) ? identity + "-sw" : identity;
        String title = copy("Synthetic repository result form", "Fomu ya majaribio ya majibu");
        ClientFormContract.Model model = mock(ClientFormContract.Model.class);
        JSONObject fixture = new JSONObject(openResult("peer_friend", "", "asset-kit", "asset-source")
                .getStringExtra(Constants.ACTIVITY_PAYLOAD.HIVST_FORM_NAME));
        fixture.remove("properties_file_name");
        fixture.getJSONObject("step1").put("title", title);
        when(model.getJson()).thenReturn(fixture.toString());
        when(model.getVersion()).thenReturn("synthetic-version");
        var dao = NativeFormLibrary.getInstance().getClientFormDao();
        when(dao.getActiveClientFormByIdentifier(localizedIdentity)).thenReturn(model);

        Intent result = openResult("sexual_partner", "", "repository-kit", "repository-source");
        JSONObject selected = new JSONObject(result.getStringExtra(Constants.ACTIVITY_PAYLOAD.HIVST_FORM_NAME));
        assertEquals(title, selected.getJSONObject("step1").getString("title"));
        assertEquals("synthetic-version", selected.getString(JsonFormConstants.FORM_VERSION));
        assertEquals("sexual_partner", selected.getJSONObject("global").getString("kit_for"));
        assertEquals("repository-source", field(selected, SOURCE_SUBMISSION).getString("value"));
        assertEquals("repository-kit", result.getStringExtra(Constants.JSON_FORM_EXTRA.ENTITY_ID));
    }

    private void checkOtherRecipient(String recipient, String key, String hiddenKey, String label, int option, String code)
            throws Exception {
        recordResult(recipient, "", wizard -> {
            assertFalse(radio(wizard, FOUND, 0).isShown());
            assertFalse(radio(wizard, DISCLOSE, 0).isShown());
            assertFalse(radio(wizard, CLIENT_RESULT, 0).isShown());
            assertFalse(radio(wizard, hiddenKey, 0).isShown());
            assertQuestion(wizard, key, label);
            assertOptions(wizard, key, true);
            assertRequired(wizard, key);
            choose(wizard, key, 0);
            String referral = copy(
                    "Counsel the client to advise their Sexual Partner/Peer Friend to visit health facility for Confirmatory tests",
                    "Mshauri mteja amshauri mwenza wake wa ngono au rafiki yake aende kituo cha afya kwa vipimo vya uthibitisho");
            assertNote(wizard, OTHER_REFERRAL, referral);
            View info = note(wizard, OTHER_REFERRAL).findViewById(R.id.toaster_notes_info);
            assertTrue(info.isShown());
            assertEquals(referral, info.getTag(R.id.label_dialog_info));
            assertEquals(copy("Counsel the client", "Mshauri mteja"), info.getTag(R.id.label_dialog_title));
            choose(wizard, key, 1);
            assertTrue(note(wizard, OTHER_REFERRAL).isShown());
            choose(wizard, key, 2);
            assertFalse(note(wizard, OTHER_REFERRAL).isShown());
            assertNote(wizard, OTHER_KIT, copy("Provide additional kit for Sexual Partner/Peer Friend",
                    "Toa kifaa cha ziada cha Jipime kwa mwenza wa ngono au rafiki"));
            choose(wizard, key, 3);
            assertTrue(note(wizard, OTHER_KIT).isShown());
            choose(wizard, key, 4);
            assertFalse(note(wizard, OTHER_KIT).isShown());
            choose(wizard, key, option);
        }, key, code, "no");
    }

    private JSONObject recordResult(String recipient, String approach, FormSteps steps, String key, String code, String hts)
            throws Exception {
        String kit = "synthetic-kit-" + recipient;
        String source = "synthetic-issuance-" + recipient;
        Intent resultLaunch = openResult(recipient, approach, kit, source);
        assertEquals(HivstResultViewActivity.class.getName(), resultLaunch.getComponent().getClassName());
        assertEquals(CLIENT, resultLaunch.getStringExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID));
        assertEquals(kit, resultLaunch.getStringExtra(Constants.JSON_FORM_EXTRA.ENTITY_ID));

        try (ActivityController<HivstResultViewActivity> result = Robolectric.buildActivity(
                HivstResultViewActivity.class, resultLaunch)) {
            HivstResultViewActivity launcher = result.get();
            launcher.setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
            // Invoke the result route after the secured activity's authentication hook.
            ReflectionHelpers.callInstanceMethod(launcher, "onCreation");
            var launched = shadowOf(launcher).getNextStartedActivityForResult();
            assertEquals(Constants.REQUEST_CODE_GET_JSON, launched.requestCode);
            assertEquals(FamilyWizardFormActivity.class.getName(), launched.intent.getComponent().getClassName());
            try (ActivityController<FamilyWizardFormActivity> renderer = Robolectric.buildActivity(
                    FamilyWizardFormActivity.class, launched.intent)) {
                FamilyWizardFormActivity wizard = renderer.get();
                wizard.setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
                renderer.setup();
                settle(wizard);
                assertEquals(copy("Record HIVST results", "Rekodi majibu ya Jipime"),
                        wizard.getmJSONObject().getJSONObject("step1").getString("title"));
                assertEquals(copy("HIVST Result:", "Majibu ya Jipime"), wizard.getToolbar().getTitle().toString());
                steps.run(wizard);
                assertTrue(pressSave(wizard).getPresenter().getInvalidFields().isEmpty());
                View error = fieldView(wizard, key).findViewById(R.id.error_textView);
                assertFalse(error != null && error.isShown());
                assertEquals(RESULT_OK, shadowOf(wizard).getResultCode());
                Intent saved = shadowOf(wizard).getResultIntent();
                String savedJson = saved.getStringExtra(Constants.JSON_FORM_EXTRA.JSON);
                JSONObject payload = new JSONObject(savedJson);
                assertObservation(payload, key, code);
                assertObservation(payload, "hivst_result", code);
                assertObservation(payload, "register_to_hts", hts);
                assertObservation(payload, SOURCE_SUBMISSION, source);

                BaseHivstResultViewContract.Presenter presenter = mock(BaseHivstResultViewContract.Presenter.class);
                ReflectionHelpers.setField(launcher, "resultsPresenter", presenter);
                ReflectionHelpers.callInstanceMethod(launcher, "onActivityResult",
                        ClassParameter.from(int.class, launched.requestCode), ClassParameter.from(int.class, RESULT_OK),
                        ClassParameter.from(Intent.class, saved));
                verify(presenter).saveForm(savedJson, CLIENT, kit);
                return payload;
            }
        }
    }

    private static Intent openResult(String recipient, String approach, String kit, String source) {
        var client = new CommonPersonObjectClient(CLIENT, Map.of(), "Synthetic");
        client.setColumnmaps(Map.of(DBConstants.KEY.BASE_ENTITY_ID, CLIENT, DBConstants.KEY.ENTITY_ID, kit,
                DBConstants.KEY.KIT_FOR, recipient, DBConstants.KEY.CLIENT_TESTING_APPROACH, approach,
                DBConstants.KEY.SOURCE_FORM_SUBMISSION_ID, source));
        try (ActivityController<MultiLanguageActivity> host = Robolectric.buildActivity(MultiLanguageActivity.class)) {
            host.get().setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
            host.create();
            HivstResultsViewFragment fragment = HivstResultsViewFragment.newInstance(CLIENT);
            host.get().getSupportFragmentManager().beginTransaction().add(fragment, "results")
                    .setMaxLifecycle(fragment, Lifecycle.State.INITIALIZED).commitNow();
            fragment.openResultsForm(client);
            return shadowOf(host.get()).getNextStartedActivity();
        }
    }

    private void assertOptions(FamilyWizardFormActivity form, String key, boolean allowNotReturned) throws Exception {
        JSONArray options = field(form.getmJSONObject(), key).getJSONArray("options");
        assertEquals(allowNotReturned ? 5 : 4, options.length());
        List<String> codes = List.of("reactive", "non_reactive", "invalid", "wastage", "not_returned");
        List<String> captions = List.of(copy("Reactive", "Viashiria vipo"), copy("Non-reactive", "Hana viashiria"),
                copy("Invalid", "Jibu batili"), copy("Wastage", "Upotevu"),
                copy("Results not returned", "Majibu hayajarudishwa"));
        for (int i = 0; i < options.length(); i++) {
            assertEquals(codes.get(i), options.getJSONObject(i).getString("key"));
            assertEquals(codes.get(i), options.getJSONObject(i).getString("openmrs_entity_id"));
            assertEquals(captions.get(i), radio(form, key, i).getText().toString());
        }
    }

    private static JSONObject field(JSONObject form, String key) throws Exception {
        JSONObject field = JsonFormUtils.getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), key);
        assertNotNull(key, field);
        return field;
    }

    private void assertYesNo(FamilyWizardFormActivity wizard, String key) {
        assertEquals(copy("Yes", "Ndiyo"), radio(wizard, key, 0).getText().toString());
        assertEquals(copy("No", "Hapana"), radio(wizard, key, 1).getText().toString());
    }

    private static void assertQuestion(FamilyWizardFormActivity wizard, String key, String text) {
        TextView label = fieldView(wizard, key).findViewById(R.id.label_text);
        assertTrue(key, label.isShown());
        assertEquals(text, label.getText().toString().replaceFirst(" \\*$", ""));
    }

    private static ViewGroup radioGroup(FamilyWizardFormActivity wizard, String key) {
        ViewGroup group = (ViewGroup) wizard.getFormDataView("step1:" + key);
        assertNotNull(key, group);
        return group;
    }

    private static ViewGroup fieldView(FamilyWizardFormActivity wizard, String key) {
        return (ViewGroup) radioGroup(wizard, key).getParent();
    }

    private static RadioButton radio(FamilyWizardFormActivity wizard, String key, int index) {
        ViewGroup group = radioGroup(wizard, key);
        View row = group.getChildAt(index);
        return row.findViewById((Integer) row.getTag(R.id.native_radio_button_view_id));
    }

    private void assertRequired(FamilyWizardFormActivity wizard, String key) throws Exception {
        JsonFormFragment fragment = pressSave(wizard);
        var invalid = fragment.getPresenter().getInvalidFields();
        assertEquals(1, invalid.size());
        var entry = invalid.entrySet().iterator().next();
        assertTrue(entry.getKey(), entry.getKey().endsWith(":" + key));
        String expected = copy("Please select an answer", "Tafadhali chagua jibu");
        assertEquals(expected, entry.getValue().getErrorMessage());
        TextView error = fieldView(wizard, key).findViewById(R.id.error_textView);
        assertTrue(key, error.isShown());
        assertEquals(expected, error.getText().toString());
        assertEquals(RESULT_CANCELED, shadowOf(wizard).getResultCode());
    }

    private static void choose(FamilyWizardFormActivity wizard, String key, int index) throws Exception {
        RadioButton option = radio(wizard, key, index);
        assertTrue(key, option.isShown() && option.isEnabled());
        option.performClick();
        settle(wizard);
    }

    private static void assertNote(FamilyWizardFormActivity wizard, String key, String text) {
        View row = note(wizard, key);
        assertTrue(key, row.isShown());
        assertEquals(text, ((TextView) row.findViewById(R.id.toaster_notes_text)).getText().toString());
    }

    private static View note(FamilyWizardFormActivity wizard, String key) {
        View row = findByAddress(wizard.findViewById(R.id.container), "step1:" + key);
        assertNotNull(key, row);
        return row;
    }

    private static View findByAddress(View view, String address) {
        if (address.equals(view.getTag(R.id.address))) {
            return view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = findByAddress(group.getChildAt(i), address);
                if (match != null) {
                    return match;
                }
            }
        }
        return null;
    }

    private static JsonFormFragment pressSave(FamilyWizardFormActivity wizard) throws Exception {
        JsonFormFragment fragment = (JsonFormFragment) wizard.getSupportFragmentManager().findFragmentById(R.id.container);
        assertNotNull(fragment);
        fragment.onOptionsItemSelected(new RoboMenuItem(R.id.action_save));
        settle(wizard);
        return fragment;
    }

    private static void settle(FamilyWizardFormActivity wizard) throws Exception {
        for (int i = 0; i < 2; i++) {
            CountDownLatch idle = new CountDownLatch(1);
            wizard.getAppExecutors().diskIO().execute(idle::countDown);
            assertTrue(idle.await(5, TimeUnit.SECONDS));
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private static void assertObservation(JSONObject payload, String key, String value) throws Exception {
        JSONObject answer = field(payload, key);
        assertEquals(key, value, answer.getString("value"));
        Event event = new Event();
        JsonFormUtils.addObservation(event, answer);
        assertEquals(1, event.getObs().size());
        assertEquals(key, event.getObs().get(0).getFieldCode());
        assertEquals(List.of(value), event.getObs().get(0).getValues());
    }

    private String copy(String english, String kiswahili) {
        return "sw".equals(appLanguage) ? kiswahili : english;
    }

    private interface FormSteps {
        void run(FamilyWizardFormActivity wizard) throws Exception;
    }
}
