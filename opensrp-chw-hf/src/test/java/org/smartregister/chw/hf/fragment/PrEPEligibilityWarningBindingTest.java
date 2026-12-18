package org.smartregister.chw.hf.fragment;

import static com.vijay.jsonwizard.constants.JsonFormConstants.STEPNAME;
import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.activities.JsonFormActivity;
import com.vijay.jsonwizard.customviews.ToasterLinearLayout;
import com.vijay.jsonwizard.fragments.JsonFormFragment;
import com.vijay.jsonwizard.rules.RulesEngineFactory;
import com.vijay.jsonwizard.utils.AppExecutors;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;
import com.vijay.jsonwizard.widgets.ToasterNotesFactory;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.hf.fragment.PrEPEligibilityReasonDisplay.Reason;
import org.smartregister.repository.AllSharedPreferences;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPEligibilityWarningBindingTest {
    private static final String STEP = "step1";
    private static final String SCREENING = "PrEP Screening";
    private static final String WARNING = "prompt_for_prep_ineligibility";
    private static final String ACUTE = "prompt_for_prep_ineligibility_acute_hiv";
    private static final String ELIGIBLE = "prompt_for_prep_eligibility";
    private static final String SYNTHETIC_REASONS = "synthetic_reasons";
    private static final List<String> LANGUAGES = List.of("en", "sw");
    private static final String INITIAL_SCREENING = "prep_part17_initial_screening";

    @Test
    public void localizesPrefilledReasonsAndUpdatesTheSameNoteAfterWrites() throws Exception {
        for (String language : LANGUAGES) {
            Fixture fixture = new Fixture(language, SCREENING);
            fixture.supply();
            Page page = fixture.mount();
            fixture.drain();
            boolean swahili = language.equals("sw");
            assertNote(page.warning, View.VISIBLE, swahili
                    ? "Hastahili: uzito chini ya kilo 35; dalili za maambukizi mapya ya VVU"
                    : "Not eligible: weight below 35 kg; symptoms of acute HIV infection");
            assertEquals(View.GONE, page.acute.getVisibility());
            assertEquals(View.GONE, page.eligible.getVisibility());

            fixture.write(SYNTHETIC_REASONS, "one");
            fixture.drain();
            assertNote(page.warning, View.VISIBLE, swahili
                    ? "Hastahili: dalili za maambukizi mapya ya VVU"
                    : "Not eligible: symptoms of acute HIV infection");
            fixture.write(SYNTHETIC_REASONS, "zero");
            fixture.drain();
            assertNote(page.warning, View.GONE, "");
            assertNote(page.eligible, View.VISIBLE, swahili
                    ? "Mteja huyu anastahili kupewa PrEP." : "This client is eligible for PrEP");
            assertEquals(false, page.warning.getTag(R.id.relevance_decided));
            assertEquals(legacyWarning(language), fixture.activity.getFormFieldsMap()
                    .get(STEP + "_" + WARNING).getString("text"));
        }
    }

    @Test
    public void olderUiCallbackReadsTheLatestCommittedResult() throws Exception {
        Fixture fixture = new Fixture("en", SCREENING);
        fixture.supply();
        Page page = fixture.mount();
        fixture.drain();
        fixture.write(SYNTHETIC_REASONS, "one");
        Runnable delayed = fixture.ui.removeLast();
        fixture.write(SYNTHETIC_REASONS, "zero");
        fixture.drain();
        delayed.run();
        assertNote(page.warning, View.GONE, "");
    }

    @Test
    public void detachedAndRecreatedPagesIgnoreCallbacksFromTheOldView() throws Exception {
        Fixture fixture = new Fixture("en", SCREENING);
        fixture.supply();
        Page oldPage = fixture.mount();
        fixture.drain();
        String previousMessage = oldPage.warning.getText().toString();
        fixture.write(SYNTHETIC_REASONS, "zero");
        Runnable delayed = fixture.ui.removeLast();
        fixture.container.removeView(oldPage.root);
        delayed.run();
        assertNote(oldPage.warning, View.VISIBLE, previousMessage);
        fixture.activity.detachPrEPScreeningWarning(oldPage.root);
        Page replacement = fixture.mount();
        fixture.activity.detachPrEPScreeningWarning(oldPage.root);
        fixture.activity.attachPrEPScreeningWarning(oldPage.root, oldPage.notes());
        fixture.drain();
        delayed.run();
        assertNote(replacement.warning, View.GONE, "");
        assertNote(oldPage.warning, View.VISIBLE, previousMessage);
    }

    @Test
    public void physicalAttachmentRendersTheCurrentPrefillAfterAnEarlierCallbackWasSkipped() throws Exception {
        for (String language : LANGUAGES) {
            Fixture fixture = new Fixture(language, SCREENING);
            fixture.supply();
            Page page = fixture.mount(false);
            fixture.drain();
            assertEquals(legacyWarning(language), page.warning.getText().toString());
            fixture.write(SYNTHETIC_REASONS, "one");
            fixture.container.addView(page.root);
            fixture.drain();
            assertNote(page.warning, View.VISIBLE, acuteWarning(language));
            assertEquals(View.GONE, page.acute.getVisibility());
            assertEquals(View.GONE, page.eligible.getVisibility());
        }
    }

    @Test
    public void otherPagesAndReplacedVisitsRejectDelayedCallbacksAndSources() throws Exception {
        for (String language : LANGUAGES) {
            Fixture fixture = new Fixture(language, SCREENING);
            fixture.supply();
            Page oldPage = fixture.mount();
            fixture.drain();
            String previousMessage = "sw".equals(language)
                    ? "Hastahili: uzito chini ya kilo 35; dalili za maambukizi mapya ya VVU"
                    : "Not eligible: weight below 35 kg; symptoms of acute HIV infection";
            assertNote(oldPage.warning, View.VISIBLE, previousMessage);

            fixture.write(SYNTHETIC_REASONS, "zero");
            Runnable earlierPage = fixture.ui.removeLast();
            fixture.activity.onPrEPScreeningPageCreated(fixture.form, new LinearLayout(fixture.window), "step2");
            fixture.activity.attachPrEPScreeningWarning(oldPage.root, oldPage.notes());
            earlierPage.run();
            assertNote(oldPage.warning, View.VISIBLE, previousMessage);

            JSONObject previousForm = fixture.form;
            fixture.activity.onPrEPScreeningPageCreated(previousForm, oldPage.root, STEP);
            fixture.activity.attachPrEPScreeningWarning(oldPage.root, oldPage.notes());
            Runnable earlierVisit = fixture.ui.removeLast();
            fixture.container.removeView(oldPage.root);
            fixture.replaceForm(SCREENING);
            Page newPage = fixture.mount();
            fixture.activity.setPrEPScreeningReasonSource(previousForm, Collections::emptySet);
            fixture.activity.onPrEPScreeningPageCreated(previousForm, oldPage.root, STEP);
            fixture.activity.attachPrEPScreeningWarning(oldPage.root, oldPage.notes());
            earlierVisit.run();
            fixture.drain();
            assertNote(newPage.warning, View.VISIBLE, legacyWarning(language));
            assertEquals(View.GONE, newPage.acute.getVisibility());
            assertNote(oldPage.warning, View.VISIBLE, previousMessage);
        }
    }

    @Test
    public void nativeLegacyRulesResumeWhenTheResultIsWithdrawn() throws Exception {
        for (String language : LANGUAGES) {
            Fixture fixture = new Fixture(language, SCREENING);
            Page page = fixture.mount();
            fixture.drain();
            assertNote(page.warning, View.VISIBLE, legacyWarning(language));
            fixture.write("acute_hiv", "yes");
            fixture.drain();
            assertNote(page.warning, View.GONE, legacyWarning(language));
            assertNote(page.acute, View.VISIBLE, acuteWarning(language));

            fixture.supply();
            fixture.drain();
            assertEquals(View.VISIBLE, page.warning.getVisibility());
            assertEquals(View.GONE, page.acute.getVisibility());
            fixture.write("acute_hiv", "no");
            fixture.write("should_initiate", "yes");
            fixture.write("prep_hiv_allows_initiation", "yes");
            fixture.drain();
            assertEquals(View.VISIBLE, page.warning.getVisibility());
            assertEquals(View.GONE, page.eligible.getVisibility());

            fixture.activity.setPrEPScreeningReasonSource(fixture.form, () -> null);
            fixture.drain();
            assertNote(page.warning, View.GONE, legacyWarning(language));
            assertNote(page.eligible, View.VISIBLE, "sw".equals(language)
                    ? "Mteja huyu anastahili kupewa PrEP." : "This client is eligible for PrEP");
            fixture.write("acute_hiv", "yes");
            fixture.drain();
            assertNote(page.acute, View.VISIBLE, acuteWarning(language));
        }
    }

    @Test
    public void otherEncounterKeepsNativeNotesEvenWithTheSameFieldKeys() throws Exception {
        for (String language : LANGUAGES) {
            Fixture fixture = new Fixture(language, "Other Form");
            fixture.supply();
            Page page = fixture.mount();
            fixture.drain();
            assertNote(page.warning, View.VISIBLE, legacyWarning(language));
            fixture.write("acute_hiv", "yes");
            fixture.drain();
            assertNote(page.warning, View.GONE, legacyWarning(language));
            assertNote(page.acute, View.VISIBLE, acuteWarning(language));
        }
    }

    private static String legacyWarning(String language) {
        return "sw".equals(language) ? "Mteja huyu hastahili kupewa PrEP." : "This client is ineligible for PrEP";
    }

    private static String acuteWarning(String language) {
        return "sw".equals(language) ? "Hastahili: dalili za maambukizi mapya ya VVU"
                : "Not eligible: symptoms of acute HIV infection";
    }

    private static void assertNote(ToasterLinearLayout note, int visibility, String text) {
        assertEquals(visibility, note.getVisibility());
        assertEquals(text, note.getText().toString());
    }

    private static final class Fixture {
        final Deque<Runnable> ui = new ArrayDeque<>();
        final HostActivity activity = Robolectric.buildActivity(HostActivity.class).get();
        final Activity window = Robolectric.buildActivity(Activity.class).setup().get();
        final LinearLayout container = new LinearLayout(window);
        final Context noteContext;
        final JSONArray retainedFields;
        JSONObject form;

        Fixture(String language, String encounter) throws Exception {
            window.setContentView(container);
            Configuration configuration = new Configuration(window.getResources().getConfiguration());
            configuration.setLocale(Locale.forLanguageTag(language));
            noteContext = window.createConfigurationContext(configuration);
            assertEquals(language, noteContext.getResources().getConfiguration().getLocales().get(0).getLanguage());
            AllSharedPreferences preferences =
                    new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(noteContext));
            String previousLanguage = NativeFormLangUtils.getLanguage(noteContext);
            preferences.saveLanguagePreference(language);
            JSONObject retainedForm;
            try {
                assertEquals(language, NativeFormLangUtils.getLanguage(noteContext));
                retainedForm = new JSONObject(NativeFormLangUtils.getTranslatedString(
                        readAsset("json.form/prep_screening.json"), noteContext));
            } finally {
                preferences.saveLanguagePreference(previousLanguage);
            }
            retainedFields = retainedForm.getJSONObject(STEP).getJSONArray("fields");
            activity.configure(ui::addLast, retainedForm.getJSONObject("global"));
            replaceForm(encounter);
        }

        void replaceForm(String encounter) throws Exception {
            activity.clearFormDataViews();
            JSONArray fields = new JSONArray();
            fields.put(field(SYNTHETIC_REASONS, "two"));
            fields.put(field("prep_hiv_test_done_today", ""));
            fields.put(field("prep_hiv_testing", "tested_received_results"));
            fields.put(field("prep_hiv_result", "negative"));
            fields.put(field("acute_hiv", "no"));
            // Native relevance reads the measured-weight fact even when HIV or diabetes determines the notice.
            fields.put(field("client_weight", "60"));
            fields.put(field("diabetes", "screened"));
            fields.put(field("should_initiate", "no"));
            fields.put(field("prep_hiv_allows_initiation", "no"));
            for (int index = 0; index < retainedFields.length(); index++) {
                JSONObject field = retainedFields.getJSONObject(index);
                if (List.of(WARNING, ACUTE, ELIGIBLE).contains(field.optString("key"))) {
                    JSONObject copy = new JSONObject(field.toString());
                    // Use a host layout without theme drawables. Keep the retained rules and note text.
                    fields.put(copy.put("toaster_type", "host_layout"));
                }
            }
            form = new JSONObject().put("count", "1").put("encounter_type", encounter)
                    .put(STEP, new JSONObject().put("fields", fields));
            activity.setmJSONObject(form);
        }

        Page mount() throws Exception {
            return mount(true);
        }

        Page mount(boolean attachToWindow) throws Exception {
            LinearLayout root = new LinearLayout(window);
            activity.onPrEPScreeningPageCreated(form, root, STEP);
            if (attachToWindow) {
                container.addView(root);
            }
            ToasterNotesFactory factory = new ToasterNotesFactory() {
                @Override
                protected ToasterLinearLayout getToasterLinearLayout(Context ignored) {
                    return hostToaster(noteContext);
                }
            };
            Page page = new Page(root, createNote(factory, WARNING), createNote(factory, ACUTE),
                    createNote(factory, ELIGIBLE));
            activity.initializeDependencyMaps();
            HostFragment fragment = new HostFragment(activity, root);
            fragment.addFormElements(page.notes());
            activity.invokeRefreshLogic(null, false, null, null, STEP, false);
            return page;
        }

        private ToasterLinearLayout createNote(ToasterNotesFactory factory, String key) throws Exception {
            JSONObject field = activity.getFormFieldsMap().get(STEP + "_" + key);
            return (ToasterLinearLayout) factory.getViewsFromJson(STEP, activity, null, field, null).get(0);
        }

        void supply() {
            JSONObject reasons = activity.getFormFieldsMap().get(STEP + "_" + SYNTHETIC_REASONS);
            activity.setPrEPScreeningReasonSource(form, () -> suppliedReasons(reasons.optString("value")));
        }

        void write(String key, String value) throws JSONException {
            activity.writeValue(STEP, key, value, "", "", "", false);
        }

        void drain() {
            while (!ui.isEmpty()) {
                ui.removeFirst().run();
            }
        }
    }

    private static Set<Reason> suppliedReasons(String value) {
        switch (value) {
            case "two":
                return EnumSet.of(Reason.WEIGHT_BELOW_MINIMUM, Reason.ACUTE_HIV_SYMPTOMS);
            case "one":
                return EnumSet.of(Reason.ACUTE_HIV_SYMPTOMS);
            default:
                return Collections.emptySet();
        }
    }

    private static JSONObject field(String key, String value) throws Exception {
        return new JSONObject().put("key", key).put("type", "edit_text").put("value", value);
    }

    private static String readAsset(String path) throws IOException {
        try (BufferedReader reader = assetReader(path)) {
            return reader.lines().collect(Collectors.joining("\n"));
        }
    }

    private static BufferedReader assetReader(String path) throws IOException {
        return new BufferedReader(new InputStreamReader(
                RuntimeEnvironment.getApplication().getAssets().open(path), StandardCharsets.UTF_8));
    }

    private static ToasterLinearLayout hostToaster(Context context) {
        ToasterLinearLayout toaster = new ToasterLinearLayout(context);
        RelativeLayout layout = new RelativeLayout(context);
        layout.setId(R.id.toaster_notes_layout);
        TextView text = new TextView(context);
        text.setId(R.id.toaster_notes_text);
        layout.addView(text);
        for (int id : new int[]{R.id.toaster_notes_image, R.id.toaster_notes_info}) {
            ImageView image = new ImageView(context);
            image.setId(id);
            layout.addView(image);
        }
        toaster.addView(layout);
        return toaster;
    }

    private static final class Page {
        final LinearLayout root;
        final ToasterLinearLayout warning;
        final ToasterLinearLayout acute;
        final ToasterLinearLayout eligible;

        Page(LinearLayout root, ToasterLinearLayout warning, ToasterLinearLayout acute, ToasterLinearLayout eligible) {
            this.root = root;
            this.warning = warning;
            this.acute = acute;
            this.eligible = eligible;
        }

        List<View> notes() {
            return List.of(warning, acute, eligible);
        }
    }

    private static final class HostFragment extends KvpScreeningJsonFormFragment {
        HostFragment(HostActivity activity, LinearLayout root) throws ReflectiveOperationException {
            Bundle arguments = new Bundle();
            arguments.putString(STEPNAME, STEP);
            setArguments(arguments);
            // Supply the parts that would normally be provided by Android fragment inflation.
            mMainView = root;
            Field api = JsonFormFragment.class.getDeclaredField("mJsonApi");
            api.setAccessible(true);
            api.set(this, activity);
        }

        @Override
        public View getView() {
            return mMainView;
        }
    }

    public static class HostActivity extends KvpJsonWizardFormActivity {
        void configure(Executor ui, JSONObject globals) throws Exception {
            skipLogicViews = new ConcurrentHashMap<>();
            calculationLogicViews = new ConcurrentHashMap<>();
            constrainedViews = new LinkedHashMap<>();
            setRulesEngineFactory(new RulesEngineFactory(this, Map.of(
                    INITIAL_SCREENING, globals.getString(INITIAL_SCREENING),
                    "prep_hiv_follow_up_timing", globals.getString("prep_hiv_follow_up_timing"))));
            Field executors = JsonFormActivity.class.getDeclaredField("appExecutors");
            executors.setAccessible(true);
            executors.set(this, new AppExecutors(Runnable::run, Runnable::run, ui));
        }

        @Override
        public BufferedReader getRules(Context context, String fileName) throws IOException {
            return assetReader(fileName);
        }

        @Override
        public void resetFocus() {
            // The host window has no default-focus field from the full Activity layout.
        }
    }
}
