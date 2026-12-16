package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.field;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.next;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.open;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.save;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.select;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.translatedForm;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.widget;

import android.app.Application;
import android.os.Looper;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.RadioButton;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.fragments.JsonFormFragment;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.fakes.RoboMenuItem;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowLooper;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPStoppingReasonsFormTest {
    private static final String REASONS = KvpJsonWizardFormActivity.STOPPING_REASON_FIELD;
    private static final String OTHER = "other_reason_stopping_prep";
    private static final String HIV = "hiv_positive";
    private static final String SEVERE = "severe_adverse_event";
    private static final String KIDNEY = "kidney_problem";
    private static final List<String> ORDER = List.of(HIV, "side_effect_or_allergy", SEVERE, KIDNEY,
            "poor_adherence", "client_decision", "others", "not_at_risk");

    @Test
    public void stockQuitFormUsesApprovedCodesCaptionsAndExclusivityInBothLanguages() throws Exception {
        for (String language : List.of("en", "sw")) {
            JSONObject form = translatedForm(language);
            JSONArray options = field(form, REASONS).getJSONArray("options");
            assertEquals(REASONS, field(form, REASONS).getString("openmrs_entity_id"));
            assertEquals(ORDER.size(), options.length());
            for (int i = 0; i < ORDER.size(); i++) {
                assertEquals(ORDER.get(i), options.getJSONObject(i).getString("key"));
                assertEquals(ORDER.get(i), options.getJSONObject(i).getString("openmrs_entity_id"));
            }

            try (var controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                openQuit(activity);
                assertEquals("sw".equals(language) ? "Maudhi makubwa ya dawa" : "Severe adverse event",
                        option(activity, SEVERE).getText().toString());
                assertEquals("sw".equals(language) ? "Tatizo la figo (CrCl chini ya 60 mL/min au ugonjwa wa figo)"
                                : "Kidney problem (CrCl below 60 ml/min or kidney disease)",
                        option(activity, KIDNEY).getText().toString());
                tap(activity, HIV);
                tap(activity, SEVERE);
                assertFalse(option(activity, HIV).isChecked());
                tap(activity, KIDNEY);
                tap(activity, "client_decision");
                assertEquals(Set.of(SEVERE, KIDNEY, "client_decision"), selected(activity.getmJSONObject()));
                tap(activity, HIV);
                assertEquals(Set.of(HIV), selected(activity.getmJSONObject()));
                tap(activity, SEVERE);
                tap(activity, KIDNEY);
                tap(activity, "others");
                EditText other = widget(activity, EditText.class, OTHER, null);
                assertTrue(other.isShown());
                var label = (android.widget.TextView) ((android.view.ViewGroup) other.getParent()).getChildAt(0);
                assertTrue(label.getText().toString().startsWith("sw".equals(language)
                        ? "Andika sababu nyingine ya kuacha" : "Specify the other reason for stopping"));
                JsonFormFragment fragment = (JsonFormFragment) activity.getSupportFragmentManager()
                        .findFragmentById(R.id.container);
                fragment.onOptionsItemSelected(new RoboMenuItem(R.id.action_save));
                assertNull(Shadow.<ShadowActivity>extract(activity).getResultIntent());
                other.setText("Synthetic A  + B");
                settle(activity);
                JSONObject saved = save(activity);
                assertEquals(Set.of(SEVERE, KIDNEY, "others"), selected(saved));
                assertEquals("Synthetic A  + B", field(saved, OTHER).getString("value"));
            }
        }
    }

    @Test
    public void scopedHistoryRestoresMixedCodesAndDistinguishesDeliberateRemoval() throws Exception {
        String verbatim = "  Synthetic legacy /  ";
        for (String language : List.of("en", "sw")) {
            JSONObject form = translatedForm(language);
            Set<String> original = Set.of(HIV, "client_decision", "others");
            JSONObject checklist = field(form, REASONS);
            checklist.put("value", new JSONArray(original));
            JSONArray options = checklist.getJSONArray("options");
            for (int i = 0; i < options.length(); i++) {
                JSONObject option = options.getJSONObject(i);
                if (original.contains(option.getString("key"))) {
                    option.put("value", true);
                }
            }
            field(form, OTHER).put("value", verbatim);

            try (var controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                String token = "synthetic/visit/submission/launch";
                activity.getIntent().putExtra(KvpJsonWizardFormActivity.STOPPING_REASON_LAUNCH, token);
                select(activity, "prep_status_not_discontinued", "discontinued_quit");
                next(activity);
                settle(activity);
                assertTrue(option(activity, HIV).isChecked());
                assertTrue(option(activity, "client_decision").isChecked());
                assertTrue(option(activity, "others").isChecked());
                assertEquals(verbatim, widget(activity, EditText.class, OTHER, null).getText().toString());
                assertFalse(activity.isFinishing());

                completeClinicalFields(activity);
                tap(activity, HIV);
                JSONObject saved = save(activity);
                assertEquals(Set.of("client_decision", "others"), selected(saved));
                assertEquals(verbatim, field(saved, OTHER).getString("value"));
                var result = Shadow.<ShadowActivity>extract(activity).getResultIntent();
                assertEquals(token, result.getStringExtra(KvpJsonWizardFormActivity.STOPPING_REASON_LAUNCH));
                assertTrue(result.getBooleanExtra(KvpJsonWizardFormActivity.STOPPING_REASONS_EDITED, false));
            }
        }
    }

    private static void openQuit(KvpJsonWizardFormActivity activity) throws Exception {
        select(activity, "prep_status_not_discontinued", "discontinued_quit");
        next(activity);
        completeClinicalFields(activity);
    }

    private static void completeClinicalFields(KvpJsonWizardFormActivity activity) throws Exception {
        select(activity, "prep_adherence", "good");
        widget(activity, CheckBox.class, "prep_side_effects", "no_side_effects").performClick();
        if (widget(activity, RadioButton.class, "prep_medicine_allergy", "no").isShown()) {
            select(activity, "prep_medicine_allergy", "no");
        }
        settle(activity);
    }

    private static CheckBox option(KvpJsonWizardFormActivity activity, String code) {
        return widget(activity, CheckBox.class, REASONS, code);
    }

    private static void tap(KvpJsonWizardFormActivity activity, String code) throws Exception {
        CheckBox box = option(activity, code);
        assertTrue(box.isShown() && box.isClickable());
        box.performClick();
        settle(activity);
    }

    private static Set<String> selected(JSONObject form) throws Exception {
        var result = new HashSet<String>();
        var values = field(form, REASONS).getJSONArray("value");
        for (int i = 0; i < values.length(); i++) {
            result.add(values.getString(i));
        }
        return result;
    }

    private static void settle(KvpJsonWizardFormActivity activity) throws Exception {
        CountDownLatch queued = new CountDownLatch(1);
        activity.getAppExecutors().diskIO().execute(queued::countDown);
        assertTrue(queued.await(5, TimeUnit.SECONDS));
        Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
    }
}
