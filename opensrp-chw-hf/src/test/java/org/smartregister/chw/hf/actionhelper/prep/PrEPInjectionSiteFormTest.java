package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPInitiationActionHelper.NOT_INITIATED_REASONS;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.chooseDate;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.field;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.next;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.open;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.save;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.select;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.translatedForm;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.widget;

import android.app.Application;
import android.os.Looper;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.fragments.JsonFormFragment;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.fakes.RoboMenuItem;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowLooper;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPInjectionSiteFormTest {
    private static final String EFFECTS = PrEPInitiationActionHelper.SIDE_EFFECTS;
    private static final String REASONS = "poor_prep_adherence_reason";
    private static final String DRUG = PrEPDispensing.DRUG;
    private static final String OTHER_EFFECT = "other_prep_side_effects";
    private static final List<String> LEN_OPTIONS = List.of("mild_swelling_at_injection_site",
            "pain_at_injection_site", "itching_at_injection_site");
    private static final List<String> STOCK_OPTIONS = List.of("nausea", "abdominal_pain", "headache", "diarrhea",
            "loss_of_appetite", "dizziness", "others", "no_side_effects");
    private static final List<String> EN = List.of("Mild swelling at injection site", "Pain at injection site",
            "Itching at injection site");
    private static final List<String> SW = List.of("Uvimbe mdogo sehemu iliyochomwa sindano",
            "Maumivu sehemu iliyochomwa sindano", "Muwasho sehemu iliyochomwa sindano");

    @Test
    public void productionFormCodesOnlyTheThreeLenChoices() throws Exception {
        for (String language : List.of("en", "sw")) {
            JSONObject effects = field(translatedForm(language), EFFECTS);
            assertEquals(EFFECTS, effects.getString("openmrs_entity_id"));
            JSONArray options = effects.getJSONArray("options");
            List<String> stock = new ArrayList<>();
            List<String> len = new ArrayList<>();
            for (int i = 0; i < options.length(); i++) {
                JSONObject option = options.getJSONObject(i);
                String key = option.getString("key");
                assertEquals(key, option.getString("openmrs_entity_id"));
                (option.optBoolean(PrEPInitiationActionHelper.LEN_ONLY_OPTION) ? len : stock).add(key);
            }
            assertEquals(STOCK_OPTIONS, stock);
            assertEquals(LEN_OPTIONS, len);
        }
    }

    @Test
    public void measuredRowsAndSpacingStayCorrectInEnglish() throws Exception {
        verifyMeasuredRowsAndSpacing("en", EN);
    }

    @Test
    public void measuredRowsAndSpacingStayCorrectInKiswahili() throws Exception {
        verifyMeasuredRowsAndSpacing("sw", SW);
    }

    private static void verifyMeasuredRowsAndSpacing(String language, List<String> labels) throws Exception {
        JSONObject savedLen;
        try (ActivityController<KvpJsonWizardFormActivity> controller = open(fixture(language, true, null, false))) {
            KvpJsonWizardFormActivity activity = controller.get();
            status(activity, "continuing");
            assertLayout(activity, language + " initial", false);
            select(activity, "prep_adherence", "poor");
            redraw(activity);
            assertLayout(activity, language + " relevance redraw", false);
            tap(activity, REASONS, "forgotten");
            tap(activity, EFFECTS, "others");
            widget(activity, EditText.class, OTHER_EFFECT, null).setText("Synthetic other");
            select(activity, "prep_preferred_type", "len_injection");
            select(activity, DRUG, "len");
            redraw(activity);
            assertLayout(activity, language + " switched to LEN", true);
            for (int i = 0; i < LEN_OPTIONS.size(); i++) {
                String key = LEN_OPTIONS.get(i);
                assertEquals(labels.get(i), checkbox(activity, EFFECTS, key).getText().toString());
                tap(activity, EFFECTS, key);
                assertTrue(values(activity.getmJSONObject(), EFFECTS).contains(key));
            }
            select(activity, "prep_medicine_allergy", "no");
            chooseDate(activity, PrEPDispensing.DATE, LocalDate.now());
            widget(activity, EditText.class, PrEPDispensing.DAYS, null).setText("30");
            chooseDate(activity, "next_visit_date", LocalDate.now().plusDays(30));
            settle(activity);
            savedLen = save(activity);
            assertTrue(values(savedLen, EFFECTS).containsAll(LEN_OPTIONS));
        }

        JSONObject savedOral;
        try (ActivityController<KvpJsonWizardFormActivity> controller = open(savedLen)) {
            KvpJsonWizardFormActivity activity = controller.get();
            settle(activity);
            next(activity);
            assertLayout(activity, language + " reopened LEN", true);
            for (String key : LEN_OPTIONS) {
                assertTrue(key, checkbox(activity, EFFECTS, key).isChecked());
            }
            select(activity, DRUG, "tdf_ftc");
            redraw(activity);
            assertLayout(activity, language + " switched off LEN", false);
            assertRetainedAnswers(activity);
            assertEquals(List.of("others"), values(activity.getmJSONObject(), EFFECTS));
            widget(activity, EditText.class, PrEPDispensing.PILLS, null).setText("30");
            chooseDate(activity, "next_visit_date", LocalDate.now().plusDays(30));
            settle(activity);
            savedOral = save(activity);
            assertEquals(List.of("others"), values(savedOral, EFFECTS));
        }

        try (ActivityController<KvpJsonWizardFormActivity> controller = open(savedOral)) {
            KvpJsonWizardFormActivity activity = controller.get();
            settle(activity);
            next(activity);
            assertLayout(activity, language + " reopened oral", false);
            assertRetainedAnswers(activity);
        }
    }

    private static void assertRetainedAnswers(KvpJsonWizardFormActivity activity) {
        assertTrue(checkbox(activity, REASONS, "forgotten").isChecked());
        assertTrue(checkbox(activity, EFFECTS, "others").isChecked());
        assertEquals("Synthetic other", widget(activity, EditText.class, OTHER_EFFECT, null).getText().toString());
        for (String key : LEN_OPTIONS) {
            assertFalse(key, checkbox(activity, EFFECTS, key).isChecked());
        }
    }

    private static void redraw(KvpJsonWizardFormActivity activity) {
        activity.invokeRefreshLogic(null, false, null, null, "step2", false);
    }

    private static void assertLayout(KvpJsonWizardFormActivity activity, String phase, boolean lenVisible)
            throws Exception {
        settle(activity);
        View decor = activity.getWindow().getDecorView();
        float density = decor.getResources().getDisplayMetrics().density;
        int width = Math.round(360 * density);
        int height = Math.round(780 * density);
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, width, height);

        LinearLayout checklist = (LinearLayout) activity.getFormDataView("step2:" + EFFECTS);
        assertTrue(phase, checklist.isShown());
        List<String> allOptions = new ArrayList<>(STOCK_OPTIONS);
        allOptions.addAll(allOptions.indexOf("others"), LEN_OPTIONS);
        assertEquals(phase, allOptions.size() + 1, checklist.getChildCount()); // Includes the heading.
        List<Integer> footprints = new ArrayList<>();
        for (int i = 0; i < allOptions.size(); i++) {
            String key = allOptions.get(i);
            CheckBox box = checkbox(activity, EFFECTS, key);
            View row = (View) box.getParent();
            assertEquals(phase + " / " + key, row, checklist.getChildAt(i + 1));
            if (LEN_OPTIONS.contains(key)) {
                assertEquals(phase + " / " + key, lenVisible, box.isShown());
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) row.getLayoutParams();
                footprints.add(row.getVisibility() == View.GONE ? 0
                        : row.getMeasuredHeight() + lp.topMargin + lp.bottomMargin);
            }
        }

        CheckBox appetite = checkbox(activity, EFFECTS, "loss_of_appetite");
        CheckBox dizziness = checkbox(activity, EFFECTS, "dizziness");
        CheckBox other = checkbox(activity, EFFECTS, "others");
        int usualGap = gap(appetite, dizziness);
        int affectedGap = gap(dizziness, other);
        System.out.printf("%s: LEN row footprints %s px; checkbox gaps %d / %d px%n",
                phase, footprints, usualGap, affectedGap);
        assertTrue(phase, usualGap >= 0);
        if (lenVisible) {
            assertTrue(phase, footprints.stream().allMatch(heightPx -> heightPx > 0));
            assertTrue(phase, affectedGap > usualGap);
        } else {
            assertEquals(phase + " / adjacent spacing", usualGap, affectedGap);
            assertEquals(phase + " / LEN footprints", List.of(0, 0, 0), footprints);
        }
    }

    private static int gap(CheckBox before, CheckBox after) {
        return ((View) after.getParent()).getTop() + after.getTop()
                - ((View) before.getParent()).getTop() - before.getBottom();
    }

    @Test
    public void normalLenSwitchClearsNativeFlagsAndLeavesBothStockChecklistsUsable() throws Exception {
        for (String language : List.of("en", "sw")) {
            JSONObject form = fixture(language, true, null, false);
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                status(activity, "continuing");
                select(activity, "prep_preferred_type", "len_injection");
                assertOptions(activity, false); // Preference is separate from dispensing.
                select(activity, DRUG, "len");
                assertOptions(activity, true);
                for (int i = 0; i < LEN_OPTIONS.size(); i++) {
                    assertEquals(("sw".equals(language) ? SW : EN).get(i),
                            checkbox(activity, EFFECTS, LEN_OPTIONS.get(i)).getText().toString());
                }
                select(activity, "prep_adherence", "poor");
                tap(activity, REASONS, "forgotten");
                tap(activity, REASONS, "pill_burden");
                tap(activity, EFFECTS, "nausea");
                tap(activity, EFFECTS, LEN_OPTIONS.get(0));
                tap(activity, EFFECTS, LEN_OPTIONS.get(1));
                assertEquals(3, values(activity.getmJSONObject(), EFFECTS).size());
                select(activity, DRUG, "other_drugs");
                assertOptions(activity, false);
                assertEquals(List.of("nausea"), values(activity.getmJSONObject(), EFFECTS));
                select(activity, DRUG, "len");
                assertOptions(activity, true);
                for (String key : LEN_OPTIONS) {
                    assertFalse(checkbox(activity, EFFECTS, key).isChecked());
                }

                tap(activity, EFFECTS, LEN_OPTIONS.get(2));
                tap(activity, EFFECTS, "no_side_effects");
                assertEquals(List.of("no_side_effects"), values(activity.getmJSONObject(), EFFECTS));
                tap(activity, EFFECTS, LEN_OPTIONS.get(2));
                assertEquals(List.of(LEN_OPTIONS.get(2)), values(activity.getmJSONObject(), EFFECTS));

                select(activity, DRUG, "tdf_ftc");
                assertOptions(activity, false);
                assertEquals(List.of(), values(activity.getmJSONObject(), EFFECTS));
                tap(activity, EFFECTS, "headache");
                tap(activity, EFFECTS, "others");
                select(activity, "prep_medicine_allergy", "no");
                chooseDate(activity, PrEPDispensing.DATE, LocalDate.now());
                widget(activity, EditText.class, PrEPDispensing.PILLS, null).setText("30");
                widget(activity, EditText.class, PrEPDispensing.DAYS, null).setText("30");
                chooseDate(activity, "next_visit_date", LocalDate.now().plusDays(30));
                settle(activity);
                JsonFormFragment fragment = (JsonFormFragment) activity.getSupportFragmentManager()
                        .findFragmentById(R.id.container);
                fragment.onOptionsItemSelected(new RoboMenuItem(R.id.action_save));
                assertNull(Shadow.<ShadowActivity>extract(activity).getResultIntent());
                assertTrue(fragment.getPresenter().getInvalidFields().keySet().stream()
                        .anyMatch(key -> key.endsWith(":other_prep_side_effects")));
                widget(activity, EditText.class, "other_prep_side_effects", null).setText("Synthetic other");
                settle(activity);
                JSONObject saved = save(activity);
                assertEquals(List.of("headache", "others"), values(saved, EFFECTS));
                assertEquals(List.of("forgotten", "pill_burden"), values(saved, REASONS));
                assertEquals("tdf_ftc", field(saved, DRUG).getString("value"));
                assertEquals("len_injection", field(saved, "prep_preferred_type").getString("value"));
            }
        }
    }

    @Test
    public void verifiedCurrentLegacyAndExplicitDraftLenAreScopedToTheAllowedStatuses() throws Exception {
        for (String language : List.of("en", "sw")) {
            for (String status : List.of("continuing", "re_start", "discontinued_quit", "initiated", "not_initiated")) {
                JSONObject form = fixture(language, true, "injectable", false);
                if ("re_start".equals(status)) {
                    form.getJSONObject("global").put("prep_status", "discontinued_quit");
                }
                try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                    KvpJsonWizardFormActivity activity = controller.get();
                    status(activity, status);
                    if ("not_initiated".equals(status)) {
                        assertTrue("Not initiated saves from the reasons page",
                                Shadow.<ShadowActivity>extract(activity).getResultCode() == android.app.Activity.RESULT_OK);
                        assertNull(activity.getFormDataView("step2:" + EFFECTS));
                        continue;
                    }
                    boolean eligible = List.of("continuing", "re_start", "discontinued_quit").contains(status);
                    assertOptions(activity, eligible);
                    assertEquals(eligible, checkbox(activity, EFFECTS, "nausea").isShown());
                    if ("continuing".equals(status) || "re_start".equals(status)) {
                        select(activity, DRUG, "tdf_ftc");
                        assertOptions(activity, true); // Exact current LEN still qualifies.
                    }
                }
            }
            JSONObject quitWithoutSupply = fixture(language, true, null, false);
            field(quitWithoutSupply, DRUG).put("value", "len");
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(quitWithoutSupply)) {
                status(controller.get(), "discontinued_quit");
                assertOptions(controller.get(), false); // Hidden draft dispensing cannot qualify Quit.
            }
        }
    }

    @Test
    public void initialMountClearsStaleOrdinaryChoiceAndHistoryKeepsOriginalSelection() throws Exception {
        for (String language : List.of("en", "sw")) {
            for (boolean ordinary : List.of(true, false)) {
                JSONObject form = fixture(language, ordinary, null, true);
                try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                    KvpJsonWizardFormActivity activity = controller.get();
                    status(activity, "continuing");
                    assertOptions(activity, ordinary ? false : true);
                    assertEquals(ordinary ? List.of() : List.of(LEN_OPTIONS.get(0)),
                            values(activity.getmJSONObject(), EFFECTS));
                    assertNull(Shadow.<ShadowActivity>extract(activity).getResultIntent());
                }
            }
        }
    }

    private static JSONObject fixture(String language, boolean ordinary, String savedMedicine, boolean stale)
            throws Exception {
        JSONObject form = translatedForm(language);
        if (ordinary) {
            PrEPInitiationActionHelper.prepareSideEffectEligibility(form, null, null, 0);
            form.getJSONObject("global").put("prep_verified_current_medicine", savedMedicine);
        }
        JSONObject effects = field(form, EFFECTS);
        JSONArray options = effects.getJSONArray("options");
        if (stale) {
            for (int i = 0; i < options.length(); i++) {
                JSONObject option = options.getJSONObject(i);
                if (LEN_OPTIONS.get(0).equals(option.getString("key"))) {
                    option.put("value", true);
                }
            }
            effects.put("value", new JSONArray().put(LEN_OPTIONS.get(0)));
        }
        return form;
    }

    private static void status(KvpJsonWizardFormActivity activity, String status) throws Exception {
        boolean restart = "re_start".equals(status);
        select(activity, restart ? "prep_status_was_discontinued" : "prep_status_not_discontinued", status);
        if (restart || "continuing".equals(status)) {
            chooseDate(activity, "original_prep_initiation_date_for_continuing_clients", LocalDate.now().minusDays(7));
        } else if ("not_initiated".equals(status)) {
            tap(activity, NOT_INITIATED_REASONS, "out_of_stock");
        }
        next(activity);
        settle(activity);
    }

    private static void assertOptions(KvpJsonWizardFormActivity activity, boolean visible) throws Exception {
        settle(activity);
        for (String key : LEN_OPTIONS) {
            assertEquals(key, visible, checkbox(activity, EFFECTS, key).isShown());
        }
    }

    private static List<String> values(JSONObject form, String key) throws Exception {
        JSONArray values = field(form, key).optJSONArray("value");
        List<String> result = new ArrayList<>();
        for (int i = 0; values != null && i < values.length(); i++) {
            result.add(values.getString(i));
        }
        return result;
    }

    private static CheckBox checkbox(KvpJsonWizardFormActivity activity, String field, String option) {
        return widget(activity, CheckBox.class, field, option);
    }

    private static void tap(KvpJsonWizardFormActivity activity, String field, String option) throws Exception {
        CheckBox checkbox = checkbox(activity, field, option);
        assertTrue(checkbox.isShown() && checkbox.isEnabled());
        checkbox.performClick();
        settle(activity);
    }

    private static void settle(KvpJsonWizardFormActivity activity) throws Exception {
        CountDownLatch queued = new CountDownLatch(1);
        activity.getAppExecutors().diskIO().execute(queued::countDown);
        assertTrue(queued.await(5, TimeUnit.SECONDS));
        Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
    }
}
