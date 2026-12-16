package org.smartregister.chw.hf.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.fragments.JsonFormFragment;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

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
import org.smartregister.chw.hf.actionhelper.kvp.KvpHealthEducationHelper;
import org.smartregister.chw.hf.actionhelper.kvp.MarpServiceEligibility;
import org.smartregister.chw.hf.utils.MarpPregnancyStatus;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.repository.AllSharedPreferences;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class MarpHealthEducationFormActivityTest {
    private static final String TOPICS = "health_education_provided";
    private static final String TOPIC_OTHER = "others_health_education_provided";
    private static final String MODES = "health_education_delivery_modes_";
    private static final String MODE_OTHER = "health_education_delivery_other_";
    private static final String ENCOUNTER = Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT;
    private static final String CLIENT = "synthetic-education";

    @Test
    public void separatedTopicsHaveTheirOwnLocalizedAnswersThroughSaveAndReopen() throws Exception {
        for (String language : List.of("en", "sw")) {
            boolean sw = "sw".equals(language);
            String prompt = sw ? "Aina ya chombo cha Uwasilisho" : "Mode of Information Delivery";
            KvpHealthEducationHelper helper = new KvpHealthEducationHelper();
            Map<String, List<VisitDetail>> saved;
            try (ActivityController<MarpHealthEducationFormActivity> controller = open(language, helper, Map.of())) {
                MarpHealthEducationFormActivity form = controller.get();
                CheckBox sti = option(field(form, TOPICS), "sti");
                CheckBox hbv = option(field(form, TOPICS), "hbv_hcv");
                CheckBox tb = option(field(form, TOPICS), "tb");
                LinearLayout topics = (LinearLayout) field(form, TOPICS);
                assertEquals(topics.indexOfChild((View) sti.getParent()) + 1, topics.indexOfChild((View) hbv.getParent()));
                assertEquals(topics.indexOfChild((View) hbv.getParent()) + 1, topics.indexOfChild((View) tb.getParent()));
                View stiModes = field(form, MODES + "sti");
                View tbModes = field(form, MODES + "tb");
                assertFalse(stiModes.isShown());
                assertFalse(tbModes.isShown());

                click(sti);
                click(tb);
                assertOwnQuestion(sti, stiModes, prompt + ": " + sti.getText());
                assertOwnQuestion(tb, tbModes, prompt + ": " + tb.getText());
                chooseOther(form, "sti", "Synthetic STI");
                chooseOther(form, "tb", "Synthetic TB");

                click(sti);
                assertFalse(stiModes.isShown());
                assertFalse(field(form, MODE_OTHER + "sti").isShown());
                assertFalse(option(stiModes, "other").isChecked());
                assertEquals("", text(form, "sti").getText().toString());
                assertTrue(option(tbModes, "other").isChecked());
                assertEquals("Synthetic TB", text(form, "tb").getText().toString());

                click(sti);
                assertTrue(stiModes.isShown());
                assertFalse(option(stiModes, "other").isChecked());
                assertFalse(text(form, "sti").isShown());
                assertNull(trySave(form).getResultIntent());
                click(option(stiModes, "leaflets"));
                saved = save(form, helper);
                assertEquals("leaflets", saved.get(MODES + "sti").get(0).getDetails());
                assertFalse(saved.containsKey(MODE_OTHER + "sti"));
                assertEquals("other", saved.get(MODES + "tb").get(0).getDetails());
                assertEquals("Synthetic TB", saved.get(MODE_OTHER + "tb").get(0).getDetails());
            }
            try (ActivityController<MarpHealthEducationFormActivity> controller = open(language, helper, saved)) {
                MarpHealthEducationFormActivity form = controller.get();
                assertTrue(option(field(form, TOPICS), "sti").isChecked());
                assertTrue(option(field(form, TOPICS), "tb").isChecked());
                assertTrue(option(field(form, MODES + "sti"), "leaflets").isChecked());
                assertTrue(option(field(form, MODES + "tb"), "other").isChecked());
                assertEquals("Synthetic TB", text(form, "tb").getText().toString());

                CheckBox other = option(field(form, TOPICS), "other");
                click(other);
                assertOwnQuestion(other, field(form, MODES + "other"),
                        prompt + (sw ? ": elimu nyingine" : ": other topic"));
                EditText topicText = (EditText) field(form, TOPIC_OTHER);
                assertTrue(topicText.isShown());
                topicText.setText("Synthetic topic");
                chooseOther(form, "other", "Synthetic channel");

                CheckBox none = option(field(form, TOPICS), "none");
                click(none);
                assertFalse(option(field(form, TOPICS), "sti").isChecked());
                assertFalse(option(field(form, TOPICS), "tb").isChecked());
                assertFalse(field(form, MODES + "tb").isShown());
                assertEquals("", text(form, "tb").getText().toString());
                assertFalse(other.isChecked());
                assertEquals("", topicText.getText().toString());
                assertEquals("", text(form, "other").getText().toString());
                saved = save(form, helper);
                assertEquals("none", saved.get(TOPICS).get(0).getDetails());
                assertFalse(saved.containsKey(MODES + "tb"));
            }
        }
    }

    @Test
    public void positiveHtsHidesPepAndPrepWhileKeepingCaCxInBothLanguages() throws Exception {
        for (String language : List.of("en", "sw")) {
            for (String result : List.of("positive", "known_positive")) {
                KvpHealthEducationHelper helper = new KvpHealthEducationHelper(
                        new MarpServiceEligibility("Female", MarpPregnancyStatus.NEITHER, result));
                try (ActivityController<MarpHealthEducationFormActivity> controller = open(language, helper, Map.of())) {
                    MarpHealthEducationFormActivity form = controller.get();
                    View topics = field(form, TOPICS);
                    assertTrue(option(topics, "cacx").isShown());
                    assertNull(option(topics, "vmmc"));
                    for (String code : List.of("pep", "prep")) {
                        assertNull(option(topics, code));
                        assertNull(field(form, MODES + code));
                        assertNull(field(form, MODE_OTHER + code));
                    }
                }
            }
        }
    }

    @Test
    public void nonPregnantWomanReopeningEducationSeesCaCxButNoVmmc() throws Exception {
        Map<String, List<VisitDetail>> previous = Map.of(TOPICS, detail("sti"), MODES + "sti", detail("leaflets"));
        for (String language : List.of("en", "sw")) {
            KvpHealthEducationHelper helper = new KvpHealthEducationHelper(
                    new MarpServiceEligibility("Female", MarpPregnancyStatus.NEITHER, "negative"));
            try (ActivityController<MarpHealthEducationFormActivity> controller = open(language, helper, previous)) {
                MarpHealthEducationFormActivity form = controller.get();
                CheckBox cacx = option(field(form, TOPICS), "cacx");
                assertNotNull(cacx);
                assertTrue(cacx.isShown() && cacx.isEnabled());
                assertFalse(cacx.isChecked());
                assertNull(option(field(form, TOPICS), "vmmc"));
                assertNull(field(form, MODES + "vmmc"));
                assertNull(field(form, MODE_OTHER + "vmmc"));
                assertTrue(option(field(form, TOPICS), "sti").isChecked());
                assertTrue(option(field(form, MODES + "sti"), "leaflets").isChecked());
            }
        }
    }

    @Test
    public void pregnantClientHasNoCaCxOrDeliveryControlsWhenReopeningEducation() throws Exception {
        Map<String, List<VisitDetail>> previous = Map.of(TOPICS, detail("sti"), MODES + "sti", detail("leaflets"));
        for (String language : List.of("en", "sw")) {
            KvpHealthEducationHelper helper = new KvpHealthEducationHelper(
                    new MarpServiceEligibility("Female", MarpPregnancyStatus.PREGNANT, "negative"));
            try (ActivityController<MarpHealthEducationFormActivity> controller = open(language, helper, previous)) {
                MarpHealthEducationFormActivity form = controller.get();
                assertNull(option(field(form, TOPICS), "cacx"));
                assertNull(option(field(form, TOPICS), "vmmc"));
                assertNull(field(form, MODES + "cacx"));
                assertNull(field(form, MODE_OTHER + "cacx"));
                assertTrue(option(field(form, TOPICS), "sti").isChecked());
                assertTrue(option(field(form, MODES + "sti"), "leaflets").isChecked());
            }
        }
    }

    @Test
    public void currentEligibilityRemovesTheTopicAndItsAnswersWhileHistoryRetainsThem() throws Exception {
        Map<String, List<VisitDetail>> previous = Map.of(
                TOPICS, detail("prep, sti"),
                MODES + "prep", detail("other"),
                MODE_OTHER + "prep", detail("Synthetic historical PrEP"),
                MODES + "sti", detail("television"));
        KvpHealthEducationHelper current = new KvpHealthEducationHelper(
                new MarpServiceEligibility("Female", null, "positive"));
        Map<String, List<VisitDetail>> saved;
        try (ActivityController<MarpHealthEducationFormActivity> controller = open("sw", current, previous)) {
            MarpHealthEducationFormActivity form = controller.get();
            assertNull(option(field(form, TOPICS), "prep"));
            assertNull(field(form, MODES + "prep"));
            assertNull(field(form, MODE_OTHER + "prep"));
            assertTrue(option(field(form, MODES + "sti"), "television").isChecked());
            saved = save(form, current);
            assertEquals("sti", saved.get(TOPICS).get(0).getDetails());
            assertFalse(saved.containsKey(MODES + "prep"));
            assertFalse(saved.containsKey(MODE_OTHER + "prep"));
        }
        KvpHealthEducationHelper eligibleAgain = new KvpHealthEducationHelper(
                new MarpServiceEligibility("Female", null, "negative"));
        try (ActivityController<MarpHealthEducationFormActivity> controller = open("sw", eligibleAgain, saved)) {
            MarpHealthEducationFormActivity form = controller.get();
            click(option(field(form, TOPICS), "prep"));
            assertTrue(field(form, MODES + "prep").isShown());
            assertFalse(option(field(form, MODES + "prep"), "other").isChecked());
            assertEquals("", text(form, "prep").getText().toString());
            assertTrue(option(field(form, MODES + "sti"), "television").isChecked());
        }
        KvpHealthEducationHelper historical = new KvpHealthEducationHelper();
        try (ActivityController<MarpHealthEducationFormActivity> controller = open("en", historical, previous)) {
            MarpHealthEducationFormActivity form = controller.get();
            assertTrue(option(field(form, TOPICS), "prep").isChecked());
            assertEquals("Synthetic historical PrEP", text(form, "prep").getText().toString());
            click(option(field(form, MODES + "sti"), "television"));
            click(option(field(form, MODES + "sti"), "leaflets"));
            saved = save(form, historical);
            assertEquals("leaflets", saved.get(MODES + "sti").get(0).getDetails());
            assertEquals("other", saved.get(MODES + "prep").get(0).getDetails());
            assertEquals("Synthetic historical PrEP", saved.get(MODE_OTHER + "prep").get(0).getDetails());
        }
    }

    private static ActivityController<MarpHealthEducationFormActivity> open(String language,
            KvpHealthEducationHelper helper, Map<String, List<VisitDetail>> details) throws Exception {
        RuntimeEnvironment.setQualifiers(language);
        Application application = RuntimeEnvironment.getApplication();
        PreferenceManager.getDefaultSharedPreferences(application).edit().putString("locale", language).commit();
        JSONObject form;
        try (InputStream input = application.getAssets().open("json.form/kvp_health_education.json")) {
            form = new JSONObject(NativeFormLangUtils.getTranslatedString(
                    new String(input.readAllBytes(), StandardCharsets.UTF_8), application));
        }
        KvpJsonFormUtils.populateForm(form, details);
        helper.onJsonFormLoaded(form.toString(), application, details);
        if (helper.getPreProcessed() != null) {
            form = new JSONObject(helper.getPreProcessed());
        }

        KvpBehavioralServiceActivity visit = Robolectric.buildActivity(KvpBehavioralServiceActivity.class).get();
        visit.startFormActivity(form);
        var launch = Shadow.<ShadowActivity>extract(visit).getNextStartedActivityForResult();
        assertNotNull(launch);
        assertEquals(MarpHealthEducationFormActivity.class.getName(), launch.intent.getComponent().getClassName());
        var controller = Robolectric.buildActivity(MarpHealthEducationFormActivity.class, launch.intent);
        controller.get().setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
        controller.setup();
        idle();
        assertNotNull(field(controller.get(), TOPICS));
        return controller;
    }

    private static void assertOwnQuestion(CheckBox topic, View modes, String label) {
        ViewGroup row = (ViewGroup) topic.getParent();
        assertSame(row, modes.getParent());
        assertSame(topic, row.getChildAt(0));
        assertTrue(row.indexOfChild(topic) < row.indexOfChild(modes));
        assertTrue(containsVisibleText(modes, label));
    }

    private static boolean containsVisibleText(View view, String label) {
        if (view instanceof TextView && view.isShown() && ((TextView) view).getText().toString().contains(label)) {
            return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (containsVisibleText(group.getChildAt(i), label)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void chooseOther(MarpHealthEducationFormActivity form, String topic, String answer) {
        click(option(field(form, MODES + topic), "other"));
        assertTrue(text(form, topic).isShown());
        text(form, topic).setText(answer);
        idle();
    }

    private static EditText text(MarpHealthEducationFormActivity form, String topic) {
        return (EditText) field(form, MODE_OTHER + topic);
    }

    private static View field(MarpHealthEducationFormActivity form, String key) {
        return form.getFormDataView("step1:" + key);
    }

    private static CheckBox option(View checklist, String code) {
        LinearLayout group = (LinearLayout) checklist;
        for (int i = 1; i < group.getChildCount(); i++) {
            LinearLayout row = (LinearLayout) group.getChildAt(i);
            CheckBox box = (CheckBox) row.getChildAt(0);
            if (code.equals(box.getTag(R.id.childKey))) {
                return box;
            }
        }
        return null;
    }

    private static void click(CheckBox box) {
        assertTrue(box.isShown() && box.isEnabled());
        box.performClick();
        idle();
    }

    private static void idle() {
        Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
    }

    private static ShadowActivity trySave(MarpHealthEducationFormActivity form) {
        JsonFormFragment fragment = (JsonFormFragment) form.getSupportFragmentManager().findFragmentById(R.id.container);
        fragment.onOptionsItemSelected(new RoboMenuItem(R.id.action_save));
        idle();
        return Shadow.extract(form);
    }

    private static Map<String, List<VisitDetail>> save(MarpHealthEducationFormActivity form,
            KvpHealthEducationHelper helper) throws Exception {
        ShadowActivity result = trySave(form);
        assertEquals(Activity.RESULT_OK, result.getResultCode());
        String payload = result.getResultIntent().getStringExtra("json");
        helper.onPayloadReceived(payload);
        KvpLibrary.init(null, null, 67, 32);
        AllSharedPreferences preferences = new AllSharedPreferences(null) {
            @Override
            public String fetchRegisteredANM() {
                return "synthetic-provider";
            }
        };
        Event event = KvpJsonFormUtils.processVisitJsonForm(preferences, CLIENT, ENCOUNTER,
                Map.of(ENCOUNTER, helper.postProcess(payload)), Constants.TABLES.KVP_FOLLOW_UP);
        return NCUtil.eventsObsToDetails(event.getObs(), "synthetic-visit", CLIENT);
    }

    private static List<VisitDetail> detail(String value) {
        VisitDetail detail = new VisitDetail();
        detail.setDetails(value);
        return List.of(detail);
    }
}
