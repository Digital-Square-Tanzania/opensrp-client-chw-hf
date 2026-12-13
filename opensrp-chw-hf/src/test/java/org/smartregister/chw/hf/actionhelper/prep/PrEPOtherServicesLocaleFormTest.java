package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesRequiredFormTest.assertRejected;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesRequiredFormTest.choose;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesRequiredFormTest.preparedForm;

import android.app.Application;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 34)
public class PrEPOtherServicesLocaleFormTest {
    private static final String SERVICES = "services";
    private static final String REFERRALS = "services_and_referral";
    private static final String BUNDLE = "prep_other_services";
    private static final Map<String, String> EN_SERVICES = Map.of(
            "rch", "RCH", "mental_health", "Mental health", "vaccine", "Vaccination (Specify)",
            "other", "Other (Specify)", "none", "None");
    private static final Map<String, String> SW_SERVICES = Map.of(
            "rch", "Huduma za Mama na mtoto", "mental_health", "Afya ya akili na msaada wa kisaikolojia",
            "vaccine", "Chanjo (Taja aina ya chanjo)", "other", "Nyinginezo", "none", "Hakuna");
    private static final Map<String, String> EN_REFERRALS = Map.of(
            "rch", "Maternal and child health services", "psychosocial", "Mental health and psychosocial support",
            "legal_service", "Legal support services", "iga1", "Income-generating support services",
            "sti", "Sexually transmitted infections (STIs)", "vaccination",
            "Vaccination (Specify)", "other", "Other (Specify)", "none", "None");
    private static final Map<String, String> SW_REFERRALS = Map.of(
            "rch", "Huduma za Mama na mtoto", "psychosocial", "Afya ya akili na msaada wa kisaikolojia",
            "legal_service", "Huduma za msaada wa kisheria", "iga1", "Huduma za kuongeza kipato",
            "sti", "Magonjwa ya ngono", "vaccination", "Chanjo (Taja aina ya chanjo)",
            "other", "Nyingine (Taja)", "none", "Hakuna");

    private final Locale originalLocale = Locale.getDefault();

    @After
    public void restoreLocale() {
        Locale.setDefault(originalLocale);
    }

    @Test
    public void englishOnEnglishAndroid() throws Exception {
        verifyForm("en", "en");
    }

    @Test
    public void englishOnKiswahiliAndroid() throws Exception {
        verifyForm("en", "sw");
    }

    @Test
    public void kiswahiliOnEnglishAndroid() throws Exception {
        verifyForm("sw", "en");
    }

    @Test
    public void kiswahiliOnKiswahiliAndroid() throws Exception {
        verifyForm("sw", "sw");
    }

    private static void verifyForm(String app, String device) throws Exception {
        var form = preparedForm(app, device);
        assertEquals(device, Locale.getDefault().getLanguage());
        Application application = RuntimeEnvironment.getApplication();
        assertEquals(device, application.getResources().getConfiguration().getLocales().get(0).getLanguage());
        assertEquals(app, NativeFormLangUtils.getLanguage(application));
        assertEquals(app, ResourceBundle.getBundle(BUNDLE, Locale.forLanguageTag(app)).getLocale().getLanguage());
        JSONObject launch = PrEPOtherServicesActionHelper.withMaternalOptions(
                form, "Female", List.of(), Map.of(), false);
        try (var controller = PrEPPreferredTypeFormTest.open(launch)) {
            var screen = controller.get();
            assertCaptions(screen, app, true);
            assertSpecify(screen, app);
            var root = ResourceBundle.getBundle(BUNDLE, Locale.ROOT);
            assertEquals(Locale.ROOT, root.getLocale());
            assertEquals("None", root.getString("checklist_none"));
        }
    }

    public static void assertLaunchedCaptions(JSONObject form, String app, boolean hasRch) throws Exception {
        try (var controller = PrEPPreferredTypeFormTest.open(form)) {
            assertCaptions(controller.get(), app, hasRch);
        }
    }

    static void assertCaptions(KvpJsonWizardFormActivity screen, String app, boolean hasRch) throws Exception {
        boolean kiswahili = "sw".equals(app);
        var expected = new LinkedHashMap<String, Map<String, String>>();
        expected.put(SERVICES, new LinkedHashMap<>(kiswahili ? SW_SERVICES : EN_SERVICES));
        expected.put(REFERRALS, new LinkedHashMap<>(kiswahili ? SW_REFERRALS : EN_REFERRALS));
        var actual = new LinkedHashMap<String, Map<String, String>>();
        for (String list : expected.keySet()) {
            if (!hasRch) {
                expected.get(list).remove("rch");
            }
            var options = PrEPOtherServicesRequiredFormTest.field(screen.getmJSONObject(), list).getJSONArray("options");
            var captions = new LinkedHashMap<String, String>();
            for (int i = 0; i < options.length(); i++) {
                String key = options.getJSONObject(i).getString("key");
                var widget = PrEPPreferredTypeFormTest.widget(screen, CheckBox.class, list, key);
                assertTrue(list + "/" + key, widget.isShown());
                captions.put(key, widget.getText().toString());
            }
            actual.put(list, captions);
        }
        assertEquals(expected, actual);
        View container = screen.findViewById(R.id.container);
        assertTrue(hasCaption(container, kiswahili ? "Huduma nyingine zilizotolewa" : "Other services provided"));
        assertTrue(hasCaption(container, kiswahili ? "Rufaa zilizotolewa" : "Referrals provided"));
    }

    private static void assertSpecify(KvpJsonWizardFormActivity screen, String app) throws Exception {
        boolean kiswahili = "sw".equals(app);
        String specify = kiswahili ? "Tafadhali taja" : "Please specify";
        String vaccination = kiswahili ? "Taja aina ya chanjo" : "Specify Vaccination";
        String selection = kiswahili ? "Tafadhali chagua angalau jibu moja" : "Please select at least one answer";
        PrEPPreferredTypeFormTest.select(screen, "condoms_given", "no");
        assertRejected(screen, SERVICES, selection);
        assertRejected(screen, REFERRALS, selection);
        assertSpecifyForOption(screen, SERVICES, "other", "services_and_referrals",
                kiswahili ? "Taja huduma nyingine iliyotolewa" : "Specify other service provided");
        assertSpecifyForOption(screen, SERVICES, "vaccine", "services_and_referrals_vaccine", vaccination);
        assertSpecifyForOption(screen, REFERRALS, "other", "services_and_referral_other",
                kiswahili ? "Taja rufaa nyingine" : "Specify the other referral");
        assertSpecifyForOption(screen, REFERRALS, "vaccination", "vaccination", vaccination);
        for (String key : new String[]{"services_and_referrals", "services_and_referrals_vaccine",
                "services_and_referral_other", "vaccination"}) {
            assertRejected(screen, key, specify);
        }
    }

    private static void assertSpecifyForOption(KvpJsonWizardFormActivity screen, String list, String option,
                                                String key, String hint) {
        EditText widget = PrEPPreferredTypeFormTest.widget(screen, EditText.class, key, null);
        assertFalse(widget.isShown());
        choose(screen, list, option);
        assertTrue(widget.isShown() && widget.isEnabled());
        assertEquals(key, hint + " *", widget.getHint().toString());
    }

    private static boolean hasCaption(View view, String expected) {
        if (view instanceof TextView && view.isShown() && ((TextView) view).getText().toString().contains(expected)) {
            return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (hasCaption(group.getChildAt(i), expected)) {
                    return true;
                }
            }
        }
        return false;
    }
}
