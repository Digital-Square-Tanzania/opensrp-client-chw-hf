package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.fragments.JsonFormFragment;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.fakes.RoboMenuItem;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowLooper;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.util.JsonFormUtils;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 34)
public class PrEPOtherServicesRequiredFormTest {
    private static final String SERVICES = "services";
    private static final String REFERRALS = "services_and_referral";
    private static final String SERVICE_OTHER = "services_and_referrals";
    private static final String REFERRAL_OTHER = "services_and_referral_other";

    @Test
    public void requiresIndependentAnswersAndKeepsNoneExclusiveInEnglish() throws Exception {
        checkLists("en", "sw", "Please select at least one answer");
    }

    @Test
    public void requiresIndependentAnswersAndKeepsNoneExclusiveInKiswahili() throws Exception {
        checkLists("sw", "en", "Tafadhali chagua angalau jibu moja");
    }

    @Test
    public void clearingSuggestedAnswerBlocksSaveAndKeepsTheOtherList() throws Exception {
        for (String language : List.of("en", "sw")) {
            String systemLanguage = "en".equals(language) ? "sw" : "en";
            JSONObject stock = preparedForm(language, systemLanguage);
            VisitDetail referral = new VisitDetail();
            referral.setVisitKey(REFERRALS);
            referral.setDetails("legal_service");
            JSONObject suggested = PrEPOtherServicesActionHelper.withMarpSuggestions(stock,
                    Collections.emptyMap(), Map.of(REFERRALS, List.of(referral)));
            assertEquals(Set.of(), selections(stock, REFERRALS));
            try (var controller = PrEPPreferredTypeFormTest.open(suggested)) {
                var activity = controller.get();
                PrEPPreferredTypeFormTest.select(activity, "condoms_given", "no");
                choose(activity, SERVICES, "none");
                assertAnswers(activity, Set.of("none"), Set.of("legal_service"));
                choose(activity, REFERRALS, "legal_service");
                assertAnswers(activity, Set.of("none"), Set.of());
                assertRejected(activity, REFERRALS, error(suggested, REFERRALS));
                choose(activity, REFERRALS, "none");
                JSONObject saved = PrEPPreferredTypeFormTest.save(activity);
                assertEquals(Set.of("none"), selections(saved, SERVICES));
                assertEquals(Set.of("none"), selections(saved, REFERRALS));
            }
        }
    }

    private static void checkLists(String language, String systemLanguage, String message) throws Exception {
        JSONObject form = preparedForm(language, systemLanguage);
        try (var controller = PrEPPreferredTypeFormTest.open(form)) {
            var activity = controller.get();
            PrEPPreferredTypeFormTest.select(activity, "condoms_given", "no");
            assertAnswers(activity, Set.of(), Set.of());
            assertRejected(activity, SERVICES, message);
            assertRejected(activity, REFERRALS, message);

            choose(activity, REFERRALS, "legal_service");
            assertRejected(activity, SERVICES, message);
            choose(activity, SERVICES, "mental_health");
            choose(activity, REFERRALS, "legal_service");
            assertRejected(activity, REFERRALS, message);

            choose(activity, REFERRALS, "none");
            assertAnswers(activity, Set.of("mental_health"), Set.of("none"));
            choose(activity, SERVICES, "none");
            assertAnswers(activity, Set.of("none"), Set.of("none"));
            choose(activity, SERVICES, "mental_health");
            assertAnswers(activity, Set.of("mental_health"), Set.of("none"));

            choose(activity, REFERRALS, "legal_service");
            assertAnswers(activity, Set.of("mental_health"), Set.of("legal_service"));
            choose(activity, REFERRALS, "none");
            assertAnswers(activity, Set.of("mental_health"), Set.of("none"));

            choose(activity, SERVICES, "other");
            choose(activity, REFERRALS, "other");
            assertRejected(activity, SERVICE_OTHER, error(form, SERVICE_OTHER));
            assertRejected(activity, REFERRAL_OTHER, error(form, REFERRAL_OTHER));
            PrEPPreferredTypeFormTest.widget(activity, EditText.class, SERVICE_OTHER, null)
                    .setText("Synthetic service");
            PrEPPreferredTypeFormTest.widget(activity, EditText.class, REFERRAL_OTHER, null)
                    .setText("Synthetic referral");
            JSONObject saved = PrEPPreferredTypeFormTest.save(activity);
            assertEquals(Set.of("mental_health", "other"), selections(saved, SERVICES));
            assertEquals(Set.of("other"), selections(saved, REFERRALS));
            assertEquals("Synthetic service", field(saved, SERVICE_OTHER).getString("value"));
            assertEquals("Synthetic referral", field(saved, REFERRAL_OTHER).getString("value"));
        }
    }

    static JSONObject preparedForm(String language, String systemLanguage) throws Exception {
        Locale.setDefault(Locale.forLanguageTag(systemLanguage));
        RuntimeEnvironment.setQualifiers(systemLanguage);
        Application application = RuntimeEnvironment.getApplication();
        assertTrue(PreferenceManager.getDefaultSharedPreferences(application)
                .edit().putString("locale", language).commit());
        try (InputStream input = application.getAssets().open("json.form/prep_other_services.json")) {
            String stock = NativeFormLangUtils.getTranslatedString(
                    new String(input.readAllBytes(), StandardCharsets.UTF_8), application);
            var helper = new PrEPOtherServicesActionHelper(true);
            helper.onJsonFormLoaded(stock, application, Collections.emptyMap());
            return new JSONObject(helper.getPreProcessed());
        }
    }

    static JSONObject field(JSONObject form, String key) throws Exception {
        JSONObject field = JsonFormUtils.getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), key);
        assertNotNull(key, field);
        return field;
    }

    private static String error(JSONObject form, String key) throws Exception {
        return field(form, key).getJSONObject("v_required").getString("err");
    }

    static void choose(KvpJsonWizardFormActivity activity, String field, String option) {
        View widget = PrEPPreferredTypeFormTest.widget(activity, CheckBox.class, field, option);
        assertTrue(widget.isShown() && widget.isEnabled());
        widget.performClick();
        idle();
    }

    private static void assertAnswers(KvpJsonWizardFormActivity activity, Set<String> services, Set<String> referrals)
            throws Exception {
        assertEquals(services, selections(activity.getmJSONObject(), SERVICES));
        assertEquals(referrals, selections(activity.getmJSONObject(), REFERRALS));
    }

    static Set<String> selections(JSONObject form, String key) throws Exception {
        Set<String> selected = new HashSet<>();
        JSONArray options = field(form, key).getJSONArray("options");
        for (int i = 0; i < options.length(); i++) {
            JSONObject option = options.getJSONObject(i);
            if (option.optBoolean("value")) {
                selected.add(option.getString("key"));
            }
        }
        return selected;
    }

    static void assertRejected(KvpJsonWizardFormActivity activity, String field, String message) {
        var fragment = (JsonFormFragment) activity.getSupportFragmentManager().findFragmentById(R.id.container);
        fragment.onOptionsItemSelected(new RoboMenuItem(R.id.action_save));
        idle();
        assertNull(Shadow.<ShadowActivity>extract(activity).getResultIntent());
        assertTrue(field, fragment.getPresenter().getInvalidFields().entrySet().stream()
                .anyMatch(entry -> entry.getKey().endsWith(":" + field)
                        && message.equals(entry.getValue().getErrorMessage())));
    }

    private static void idle() {
        Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
    }
}
