package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.assertRejected;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.openFromVisit;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.save;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.select;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.widget;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningPresentationTest.screening;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningPresentationTest.settle;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.app.Application;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.view.View;
import android.widget.EditText;

import com.vijay.jsonwizard.fragments.JsonFormFragment;
import com.vijay.jsonwizard.presenters.JsonFormFragmentPresenter;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningDiabetes;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHypertension;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.kvp.domain.VisitDetail;

import java.util.List;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPScreeningGlucoseFormTest {
    private static final String STATUS = "diabetes_screening";
    private static final String SCREENED = "diabetes_glucose_screened";
    private static final String KNOWN = "diabetes_glucose_known";

    @Test
    public void validatesAndReopensTheScreenedReadingInEnglish() throws Exception {
        assertEquals("6.4", checkScreened("en", "Enter a blood glucose between 0.6 and 35 mmol/L"));
    }

    @Test
    public void validatesAndReopensTheScreenedReadingInKiswahili() throws Exception {
        assertEquals("6.4", checkScreened("sw", "Weka kiwango cha sukari kati ya 0.6 na 35 mmol/L"));
    }

    @Test
    public void keepsTheKnownInputOptionalAndRetainsHistoricalReadings() throws Exception {
        for (String language : List.of("en", "sw")) {
            try (var controller = openFromVisit(ordinaryScreening(language, Map.of()))) {
                var activity = controller.get();
                select(activity, STATUS, "already_has_diabetes");
                settle(activity);
                assertFalse(widget(activity, EditText.class, SCREENED, null).isShown());
                EditText input = widget(activity, EditText.class, KNOWN, null);
                assertTrue(input.isShown());
                assertEquals("", input.getText().toString());
                var fragment = (JsonFormFragment) activity.getSupportFragmentManager()
                        .findFragmentById(com.vijay.jsonwizard.R.id.container);
                assertTrue(JsonFormFragmentPresenter.validate(fragment, input, true).isValid());
                enter(activity, input, "11.1");
                assertNull(input.getError());
                assertTrue(warning(activity).isShown());
            }

            Map<String, List<VisitDetail>> prior = Map.of(STATUS, detail("screened"), SCREENED, detail("1200"));
            JSONObject history = screening(language);
            PrEPScreeningDiabetes.prepare(history, prior, false, null, "synthetic", null, null, 1);
            assertEquals("retained", history.getJSONObject("global").getString("prep_diabetes_mode"));
            assertNull(field(history, SCREENED));
            assertEquals("1200", prior.get(SCREENED).get(0).getDetails());
        }
    }

    private static String checkScreened(String language, String rangeError) throws Exception {
        JSONObject saved;
        try (var controller = openFromVisit(ordinaryScreening(language, Map.of()))) {
            var activity = controller.get();
            select(activity, STATUS, "screened");
            settle(activity);
            EditText input = widget(activity, EditText.class, SCREENED, null);
            assertTrue(input.isShown() && input.isEnabled());
            assertEquals(0, ((com.rengwuxian.materialedittext.MaterialEditText) input).getMaxCharacters());
            assertTrue(input.getHint().toString().contains("mmol/L"));
            assertFalse(widget(activity, EditText.class, KNOWN, null).isShown());

            // Check the rejected paste first, then start each invalid edit with a visible warning.
            activity.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("reading", "1200"));
            assertTrue(input.onTextContextMenuItem(android.R.id.paste));
            settle(activity);
            assertEquals("1200", input.getText().toString());
            assertEquals(rangeError, input.getError());
            assertFalse(warning(activity).isShown());
            assertRejected(activity, SCREENED, rangeError);
            settle(activity);
            assertFalse(warning(activity).isShown());
            for (String invalid : List.of("0.5", "35.1", "350", "1200")) {
                enter(activity, input, "35");
                assertNull(input.getError());
                assertTrue(warning(activity).isShown());
                enter(activity, input, invalid);
                assertEquals(invalid, rangeError, input.getError());
                assertFalse(warning(activity).isShown());
                assertRejected(activity, SCREENED, rangeError);
                settle(activity);
                assertEquals(invalid, rangeError, input.getError());
                assertFalse(invalid, warning(activity).isShown());
                assertFalse(invalid, widget(activity, View.class, "diabetes_normal", null).isShown());
            }

            for (String valid : List.of("0.6", "6.4", "11.0", "11.1", "35")) {
                enter(activity, input, valid);
                assertNull(valid, input.getError());
                assertEquals(valid, field(activity.getmJSONObject(), SCREENED).getString("value"));
                assertEquals(valid, List.of("11.1", "35").contains(valid), warning(activity).isShown());
            }
            enter(activity, input, "6.4");
            completeOtherQuestions(activity);
            saved = save(activity);
            assertEquals("screened", field(saved, STATUS).getString("value"));
            assertEquals("6.4", field(saved, SCREENED).getString("value"));
            assertEquals("diabetes_glucose", field(saved, SCREENED).getString("openmrs_entity_id"));
        }

        var prior = Map.of(STATUS, detail(field(saved, STATUS).getString("value")),
                SCREENED, detail(field(saved, SCREENED).getString("value")));
        try (var controller = openFromVisit(ordinaryScreening(language, prior))) {
            var activity = controller.get();
            settle(activity);
            assertEquals("screened", field(activity.getmJSONObject(), STATUS).getString("value"));
            EditText input = widget(activity, EditText.class, SCREENED, null);
            assertTrue(input.isShown());
            assertNull(input.getError());
            assertFalse(warning(activity).isShown());
            return input.getText().toString();
        }
    }

    private static JSONObject ordinaryScreening(String language, Map<String, List<VisitDetail>> prior) throws Exception {
        JSONObject form = screening(language);
        form.getJSONObject("global").put("prep_hiv_first_test_required", false)
                .put("prep_crcl_serum_screening", true).put("prep_crcl_reuse_enabled", true);
        PrEPOtherServicesActionHelper.removeStiFields(form);
        for (Map.Entry<String, List<VisitDetail>> answer : prior.entrySet()) {
            field(form, answer.getKey()).put("value", answer.getValue().get(0).getDetails());
        }
        PrEPScreeningDiabetes.prepare(form, prior, true, null, "synthetic", null, null, 1);
        PrEPScreeningHypertension.prepare(form, prior, true, null, "synthetic", null, null, 1);
        return form;
    }

    private static void completeOtherQuestions(KvpJsonWizardFormActivity activity) throws Exception {
        select(activity, "prep_hiv_testing", "not_tested");
        select(activity, "hypertension_screening", "not_screened");
        enter(activity, widget(activity, EditText.class, "client_weight", null), "65");
        select(activity, "acute_hiv", "no");
        select(activity, "prep_known_kidney_disease", "no");
        settle(activity);
        select(activity, "nephrotoxic_drugs", "no");
        select(activity, "tested_crcl", "no");
        settle(activity);
    }

    private static void enter(KvpJsonWizardFormActivity activity, EditText input, String value) throws Exception {
        input.setText(value);
        settle(activity);
        assertEquals(value, input.getText().toString());
    }

    private static View warning(KvpJsonWizardFormActivity activity) {
        return widget(activity, View.class, "diabetes_high", null);
    }

    private static JSONObject field(JSONObject form, String key) throws Exception {
        return getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), key);
    }

    private static List<VisitDetail> detail(String value) {
        VisitDetail detail = new VisitDetail();
        detail.setDetails(value);
        return List.of(detail);
    }
}
