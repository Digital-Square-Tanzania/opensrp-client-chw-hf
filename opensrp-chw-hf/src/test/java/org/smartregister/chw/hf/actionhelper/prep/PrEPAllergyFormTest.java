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
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.RadioButton;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.customviews.ToasterLinearLayout;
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
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.JsonFormUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPAllergyFormTest {
    private static final String STATUS = "prep_status_not_discontinued";
    private static final String ALLERGY = "prep_medicine_allergy";
    private static final String MEDICINES = "prep_allergy_medicines";
    private static final String OTHER = "prep_allergy_other_medicine";
    private static final String REMINDER = "prep_allergy_dispensing_reminder";
    private static final String NAME = "Synthetic A  + B, <C>";
    private static final String CORRECTION = "Synthetic D  & E";

    @Test
    public void transferInNamedOtherValidatesSavesAndReopensInBothLanguages() throws Exception {
        for (String language : List.of("en", "sw")) {
            JSONObject form = prepared(language, "transfer_in");
            Event saved;
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                dispense(activity, "continuing", "len");
                assertRejected(activity, form, ALLERGY);
                select(activity, ALLERGY, "yes");
                settle(activity);
                assertRejected(activity, form, MEDICINES);
                toggle(activity, "tdf_ftc");
                toggle(activity, "len");
                toggle(activity, "other");
                assertRejected(activity, form, OTHER);
                EditText name = widget(activity, EditText.class, OTHER, null);
                for (String blank : List.of(" \t ", "\u00a0\u2003")) {
                    name.setText(blank);
                    assertRejected(activity, form, OTHER);
                }
                name.setText(NAME);
                settle(activity);
                assertReminder(activity, language, "TDF/FTC, LEN, " + NAME);
                assertTrue(widget(activity, RadioButton.class, PrEPDispensing.DRUG, "len").isChecked());
                saved = event(save(activity));
                assertEquals(List.of("yes"), values(saved, ALLERGY));
                assertEquals(List.of("tdf_ftc", "len", "other"), values(saved, MEDICINES));
                assertEquals(List.of(NAME), values(saved, OTHER));
                assertEquals(List.of("len"), values(saved, PrEPDispensing.DRUG));
                assertEquals(List.of("len_injection"), values(saved, "prep_preferred_type"));
            }

            JSONObject reopened = prepared(language, "returning_client");
            PrEPInitiationActionHelper.restoreAllergyAnswers(reopened, saved);
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(reopened)) {
                KvpJsonWizardFormActivity activity = controller.get();
                dispense(activity, "re_start", "len");
                assertTrue(widget(activity, RadioButton.class, ALLERGY, "yes").isChecked());
                assertTrue(widget(activity, CheckBox.class, MEDICINES, "other").isChecked());
                EditText name = widget(activity, EditText.class, OTHER, null);
                assertEquals(NAME, name.getText().toString());
                name.setText(CORRECTION);
                settle(activity);
                assertReminder(activity, language, "TDF/FTC, LEN, " + CORRECTION);
                saved = event(save(activity));
                assertEquals(List.of(CORRECTION), values(saved, OTHER));
            }

            JSONObject corrected = prepared(language, "returning_client");
            PrEPInitiationActionHelper.restoreAllergyAnswers(corrected, saved);
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(corrected)) {
                KvpJsonWizardFormActivity activity = controller.get();
                dispense(activity, "re_start", "len");
                EditText name = widget(activity, EditText.class, OTHER, null);
                assertEquals(CORRECTION, name.getText().toString());
                toggle(activity, "other");
                assertFalse(name.isShown());
                assertReminder(activity, language, "TDF/FTC, LEN");
                Event correctedEvent = event(save(activity));
                assertEquals(List.of("tdf_ftc", "len"), values(correctedEvent, MEDICINES));
                assertTrue(correctedEvent.getObs().stream().noneMatch(obs -> OTHER.equals(obs.getFormSubmissionField())));
            }
        }
    }

    @Test
    public void reminderFollowsDispensingAndNoAnswerInBothLanguages() throws Exception {
        for (String language : List.of("en", "sw")) {
            for (String status : List.of("initiated", "not_initiated", "discontinued_quit", "continuing")) {
                String type = status.endsWith("initiated") ? "new_client" : "returning_client";
                JSONObject form = prepared(language, type);
                try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                    KvpJsonWizardFormActivity activity = controller.get();
                    select(activity, STATUS, status);
                    if ("continuing".equals(status)) {
                        chooseDate(activity, "original_prep_initiation_date_for_continuing_clients",
                                LocalDate.now().minusDays(9));
                    } else if ("not_initiated".equals(status)) {
                        CheckBox reason = widget(activity, CheckBox.class, NOT_INITIATED_REASONS, "out_of_stock");
                        assertTrue(reason.isShown() && reason.isEnabled());
                        reason.performClick();
                    }
                    settle(activity);
                    next(activity);
                    settle(activity);
                    boolean priorUse = !"new_client".equals(type);
                    assertEquals(priorUse, widget(activity, RadioButton.class, ALLERGY, "yes").isShown());
                    assertFalse(widget(activity, CheckBox.class, MEDICINES, "len").isShown());
                    assertFalse(reminder(activity).isShown());
                    if (priorUse) {
                        select(activity, ALLERGY, "yes");
                        settle(activity);
                        toggle(activity, "len");
                        assertFalse(reminder(activity).isShown());
                        if ("continuing".equals(status)) {
                            for (String medicine : List.of("tdf_ftc", "other_drugs", "len")) {
                                select(activity, PrEPDispensing.DRUG, medicine);
                                settle(activity);
                                assertReminder(activity, language, "LEN");
                            }
                        }
                        select(activity, ALLERGY, "no");
                        settle(activity);
                        assertFalse(reminder(activity).isShown());
                        assertFalse(widget(activity, CheckBox.class, MEDICINES, "len").isShown());
                    }
                }
            }
        }
    }

    @Test
    public void legacyOtherKeepsMissingNameAndLegacyDispensingOnlyUsesItsExactSignal() throws Exception {
        Event prior = new Event();
        prior.addObs(new Obs("concept", "text", ALLERGY, "", List.of("yes"), null, null, ALLERGY));
        prior.addObs(new Obs("concept", "check_box", MEDICINES, "",
                List.of("other", "injectable"), null, null, MEDICINES));
        for (String language : List.of("en", "sw")) {
            for (String exactSignal : List.of("yes", "no")) {
                JSONObject form = prepared(language, "returning_client");
                PrEPInitiationActionHelper.restoreAllergyAnswers(form, prior);
                PrEPDispensing.restoreLegacyMedicine(form);
                form.getJSONObject("global").put("prep_exact_legacy_len", exactSignal);
                try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                    KvpJsonWizardFormActivity activity = controller.get();
                    dispense(activity, "continuing", "injectable");
                    assertTrue(widget(activity, CheckBox.class, MEDICINES, "other").isChecked());
                    assertFalse(widget(activity, CheckBox.class, MEDICINES, "len").isChecked());
                    assertEquals("", widget(activity, EditText.class, OTHER, null).getText().toString());
                    if ("yes".equals(exactSignal)) {
                        assertReminder(activity, language, "sw".equals(language) ? "Nyingine" : "Other");
                    } else {
                        assertFalse(reminder(activity).isShown());
                    }
                    assertRejected(activity, form, OTHER);
                }
            }
        }
    }

    private static JSONObject prepared(String language, String type) throws Exception {
        JSONObject form = translatedForm(language);
        form.getJSONObject("global").put("prep_visit_type", type);
        return form;
    }

    private static void dispense(KvpJsonWizardFormActivity activity, String status, String drug) throws Exception {
        select(activity, STATUS, status);
        chooseDate(activity, "original_prep_initiation_date_for_continuing_clients", LocalDate.now().minusDays(9));
        next(activity);
        select(activity, "prep_preferred_type", "len_injection");
        if (!widget(activity, RadioButton.class, PrEPDispensing.DRUG, drug).isChecked()) {
            select(activity, PrEPDispensing.DRUG, drug);
        }
        chooseDate(activity, PrEPDispensing.DATE, LocalDate.now());
        widget(activity, EditText.class, PrEPDispensing.DAYS, null).setText("30");
        chooseDate(activity, "next_visit_date", LocalDate.now().plusDays(60));
        widget(activity, RadioButton.class, "prep_adherence", "good").performClick();
        widget(activity, CheckBox.class, "prep_side_effects", "no_side_effects").performClick();
        settle(activity);
    }

    private static void toggle(KvpJsonWizardFormActivity activity, String option) throws Exception {
        CheckBox medicine = widget(activity, CheckBox.class, MEDICINES, option);
        assertTrue(medicine.isShown());
        medicine.performClick();
        settle(activity);
    }

    private static ToasterLinearLayout reminder(KvpJsonWizardFormActivity activity) {
        return widget(activity, ToasterLinearLayout.class, REMINDER, null);
    }

    private static void assertReminder(KvpJsonWizardFormActivity activity, String language, String medicines) {
        assertTrue(reminder(activity).isShown());
        String text = reminder(activity).getText().toString();
        assertTrue(text, text.startsWith("sw".equals(language) ? "Kumbuka:" : "Reminder:"));
        assertTrue(text, text.contains(medicines + "."));
    }

    private static void assertRejected(KvpJsonWizardFormActivity activity, JSONObject form, String key) throws Exception {
        settle(activity);
        JsonFormFragment fragment = (JsonFormFragment) activity.getSupportFragmentManager().findFragmentById(R.id.container);
        fragment.onOptionsItemSelected(new RoboMenuItem(R.id.action_save));
        assertNull(Shadow.<ShadowActivity>extract(activity).getResultIntent());
        String error = field(form, key).getJSONObject("v_required").getString("err");
        assertTrue(key, fragment.getPresenter().getInvalidFields().entrySet().stream()
                .anyMatch(entry -> entry.getKey().endsWith(":" + key)
                        && error.equals(entry.getValue().getErrorMessage())));
    }

    private static Event event(JSONObject saved) throws Exception {
        Event event = new Event();
        JSONArray fields = KvpJsonFormUtils.kvpFormFields(saved);
        for (int i = 0; i < fields.length(); i++) {
            JsonFormUtils.addObservation(event, fields.getJSONObject(i));
        }
        return event;
    }

    private static List<Object> values(Event event, String field) {
        return event.getObs().stream().filter(obs -> field.equals(obs.getFormSubmissionField()))
                .findFirst().orElseThrow().getValues();
    }

    private static void settle(KvpJsonWizardFormActivity activity) throws Exception {
        for (int i = 0; i < 2; i++) {
            CountDownLatch queued = new CountDownLatch(1);
            activity.getAppExecutors().diskIO().execute(queued::countDown);
            assertTrue(queued.await(5, TimeUnit.SECONDS));
            Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
        }
    }
}
