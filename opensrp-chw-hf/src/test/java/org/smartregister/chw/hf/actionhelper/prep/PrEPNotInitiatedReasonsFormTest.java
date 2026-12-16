package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPInitiationActionHelper.NOT_INITIATED_OTHER_REASON;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPInitiationActionHelper.NOT_INITIATED_REASONS;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.next;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.openFromVisit;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.select;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.translatedForm;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.widget;

import android.app.Activity;
import android.app.Application;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.TextView;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.fragments.JsonFormFragment;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowLooper;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart;
import org.smartregister.chw.hf.fragment.KvpScreeningJsonFormFragment;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.JsonFormUtils;

import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPNotInitiatedReasonsFormTest {
    private static final String STATUS = "prep_status_not_discontinued";
    private static final String STOCK = "out_of_stock";
    private static final String OTHER = "other";
    private static final String SPECIFICATION = "Synthetic A + B";

    @Test
    public void requiresReasonsClearsHiddenAnswersAndReopensBothSelections() throws Exception {
        for (String language : List.of("en", "sw")) {
            Event event = new Event();
            try (ActivityController<KvpJsonWizardFormActivity> controller = openFromVisit(ordinaryForm(language, false))) {
                KvpJsonWizardFormActivity activity = controller.get();
                CheckBox stock = widget(activity, CheckBox.class, NOT_INITIATED_REASONS, STOCK);
                CheckBox other = widget(activity, CheckBox.class, NOT_INITIATED_REASONS, OTHER);
                EditText specification = widget(activity, EditText.class, NOT_INITIATED_OTHER_REASON, null);
                assertFalse(stock.isShown());

                select(activity, STATUS, "not_initiated");
                assertTrue(stock.isShown());
                assertFalse(specification.isShown());
                assertSaveOnStatusPage(activity);
                next(activity);
                settle(activity);
                assertNull(Shadow.<ShadowActivity>extract(activity).getResultIntent());
                View checklist = activity.getFormDataView("step1:" + NOT_INITIATED_REASONS);
                String message = "en".equals(language) ? "Select at least one reason" : "Chagua angalau sababu moja";
                assertTrue(hasVisibleText(checklist, message));
                stock.setChecked(true);
                assertFalse(hasVisibleText(checklist, message));
                other.setChecked(true);
                idle();
                assertTrue(specification.isShown());
                assertBlockedOnStatusPage(activity, NOT_INITIATED_OTHER_REASON);
                specification.setText(SPECIFICATION);
                other.setChecked(false);
                idle();
                assertFalse(specification.isShown());
                assertEquals("", specification.getText().toString());
                assertTrue(stock.isChecked());

                other.setChecked(true);
                idle();
                specification.setText(SPECIFICATION);
                select(activity, STATUS, "initiated");
                assertFalse(stock.isShown());
                select(activity, STATUS, "not_initiated");
                assertFalse(stock.isChecked());
                assertFalse(other.isChecked());
                assertEquals("", specification.getText().toString());

                stock.setChecked(true);
                other.setChecked(true);
                idle();
                specification.setText(SPECIFICATION);
                JSONObject result = saveDirectly(activity);
                JSONArray fields = KvpJsonFormUtils.kvpFormFields(result);
                for (int i = 0; i < fields.length(); i++) {
                    JsonFormUtils.addObservation(event, fields.getJSONObject(i));
                }
            }
            PrEPInitiationActionHelper.validateNotInitiatedReasons(event, "not_initiated");
            assertEquals(List.of(STOCK, OTHER), values(event, NOT_INITIATED_REASONS));
            assertEquals(List.of(SPECIFICATION), values(event, NOT_INITIATED_OTHER_REASON));

            JSONObject reopened = ordinaryForm(language, false);
            populateFromSavedVisit(reopened, event);
            try (ActivityController<KvpJsonWizardFormActivity> controller = openFromVisit(reopened)) {
                KvpJsonWizardFormActivity activity = controller.get();
                assertSaveOnStatusPage(activity);
                assertTrue(widget(activity, CheckBox.class, NOT_INITIATED_REASONS, STOCK).isChecked());
                assertTrue(widget(activity, CheckBox.class, NOT_INITIATED_REASONS, OTHER).isChecked());
                EditText specification = widget(activity, EditText.class, NOT_INITIATED_OTHER_REASON, null);
                assertTrue(specification.isShown());
                assertEquals(SPECIFICATION, specification.getText().toString());
            }
        }
    }

    @Test
    public void restartReturnsFromDetailsAndSavesNotInitiatedInBothLanguages() throws Exception {
        for (String language : List.of("en", "sw")) {
            try (var controller = openFromVisit(ordinaryForm(language, true))) {
                KvpJsonWizardFormActivity activity = controller.get();
                String alternate = PrEPPreviousStart.ALTERNATE_STATUS;
                select(activity, alternate, "re_start");
                assertFalse(widget(activity, RadioButton.class,
                        "pregnancy_breast_feeding_status", "none").isShown());
                PrEPPreferredTypeFormTest.chooseDate(activity,
                        "original_prep_initiation_date_for_continuing_clients", LocalDate.now().minusDays(1));
                next(activity);
                settle(activity);
                select(activity, "prep_preferred_type", "oral_prep");
                activity.findViewById(R.id.previous).performClick();
                settle(activity);
                select(activity, alternate, "not_initiated");
                assertFalse(widget(activity, RadioButton.class,
                        "pregnancy_breast_feeding_status", "none").isShown());
                assertSaveOnStatusPage(activity);
                widget(activity, CheckBox.class, NOT_INITIATED_REASONS, STOCK).setChecked(true);
                JSONObject result = saveDirectly(activity);
                Event event = new Event();
                JSONArray fields = KvpJsonFormUtils.kvpFormFields(result);
                for (int i = 0; i < fields.length(); i++) {
                    JsonFormUtils.addObservation(event, fields.getJSONObject(i));
                }
                assertEquals(List.of("not_initiated"), values(event, "prep_status"));
                assertEquals(List.of(STOCK), values(event, NOT_INITIATED_REASONS));
                assertTrue(values(event, "prep_preferred_type").isEmpty());
            }
        }
    }

    @Test
    public void continuingStillRequiresInitiationDetailsInBothLanguages() throws Exception {
        for (String language : List.of("en", "sw")) {
            JSONObject prepared = ordinaryForm(language, false);
            prepared.getJSONObject("global").put("prep_visit_type", "returning_client");
            try (var controller = openFromVisit(prepared)) {
                KvpJsonWizardFormActivity activity = controller.get();
                select(activity, STATUS, "continuing");
                assertEquals(Boolean.TRUE, activity.findViewById(R.id.next).getTag(R.id.NEXT_STATE));
                PrEPPreferredTypeFormTest.chooseDate(activity,
                        "original_prep_initiation_date_for_continuing_clients", LocalDate.now().minusDays(1));
                next(activity);
                settle(activity);
                assertTrue(widget(activity, RadioButton.class, "prep_preferred_type", "oral_prep").isShown());
                assertEquals(1, activity.getSupportFragmentManager().getBackStackEntryCount());
                next(activity);
                settle(activity);
                assertNull(Shadow.<ShadowActivity>extract(activity).getResultIntent());
            }
        }
    }

    private static JSONObject ordinaryForm(String language, boolean restart) throws Exception {
        JSONObject form = translatedForm(language);
        if (restart) {
            form.getJSONObject("global").put("prep_status", "discontinued_quit")
                    .put("prep_visit_type", "returning_client").put("sex", "Female");
        } else {
            form.getJSONObject("global").put("prep_visit_type", "new_client");
        }
        PrEPInitiationActionHelper.prepareSideEffectEligibility(form, null, null, 0L);
        return form;
    }

    private static void assertSaveOnStatusPage(KvpJsonWizardFormActivity activity) {
        Button save = activity.findViewById(R.id.next);
        assertTrue(save.isShown());
        var page = (KvpScreeningJsonFormFragment)
                activity.getSupportFragmentManager().findFragmentById(R.id.container);
        assertTrue("Not initiated status page was not recognized", page.savesNotInitiatedOnStatusPage());
        assertEquals("Status page should offer Save", Boolean.FALSE, save.getTag(R.id.NEXT_STATE));
        assertEquals(activity.getString(R.string.save), save.getText().toString());
        assertEquals(0, activity.getSupportFragmentManager().getBackStackEntryCount());
    }

    private static JSONObject saveDirectly(KvpJsonWizardFormActivity activity) throws Exception {
        next(activity);
        settle(activity);
        ShadowActivity result = Shadow.extract(activity);
        assertEquals(Activity.RESULT_OK, result.getResultCode());
        assertTrue(activity.isFinishing());
        return new JSONObject(result.getResultIntent().getStringExtra("json"));
    }

    private static boolean hasVisibleText(View view, String text) {
        if (view instanceof TextView && view.isShown() && text.contentEquals(((TextView) view).getText())) {
            return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (hasVisibleText(group.getChildAt(i), text)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    public void validatesExplicitCardSaveAndDropsHiddenObservations() {
        Event card = new Event();
        assertRejected(card);
        card.addObs(observation(NOT_INITIATED_REASONS, OTHER));
        card.addObs(observation(NOT_INITIATED_OTHER_REASON, "\u2003"));
        assertRejected(card);

        card.getObs().clear();
        card.addObs(observation(NOT_INITIATED_REASONS, STOCK));
        card.addObs(observation(NOT_INITIATED_OTHER_REASON, SPECIFICATION));
        PrEPInitiationActionHelper.validateNotInitiatedReasons(card, "not_initiated");
        assertEquals(List.of(STOCK), values(card, NOT_INITIATED_REASONS));
        assertTrue(values(card, NOT_INITIATED_OTHER_REASON).isEmpty());

        PrEPInitiationActionHelper.validateNotInitiatedReasons(card, "initiated");
        assertTrue(values(card, NOT_INITIATED_REASONS).isEmpty());
    }

    private static void populateFromSavedVisit(JSONObject form, Event event) throws Exception {
        Field instance = KvpLibrary.class.getDeclaredField("instance");
        instance.setAccessible(true);
        Object previous = instance.get(null);
        try {
            KvpLibrary.init(null, null, 67, 32);
            KvpJsonFormUtils.populateForm(form, NCUtil.eventToVisit(event, "synthetic-visit").getVisitDetails());
        } finally {
            instance.set(null, previous);
        }
    }

    private static void assertBlockedOnStatusPage(KvpJsonWizardFormActivity activity, String field) throws Exception {
        next(activity);
        settle(activity);
        assertNull(Shadow.<ShadowActivity>extract(activity).getResultIntent());
        assertTrue(widget(activity, CheckBox.class, NOT_INITIATED_REASONS, STOCK).isShown());
        JsonFormFragment fragment = (JsonFormFragment) activity.getSupportFragmentManager().findFragmentById(R.id.container);
        assertTrue(fragment.getPresenter().getInvalidFields().keySet().stream()
                .anyMatch(address -> address.endsWith(":" + field)));
    }

    private static void assertRejected(Event card) {
        try {
            PrEPInitiationActionHelper.validateNotInitiatedReasons(card, "not_initiated");
            fail("Expected an incomplete Initiation card to be rejected");
        } catch (IllegalArgumentException expected) {
            // The existing card writer treats this as a failed save.
        }
    }

    private static Obs observation(String field, String value) {
        return new Obs("concept", "text", field, "", List.of(value), List.of(value), null, field);
    }

    private static List<Object> values(Event event, String field) {
        return event.getObs().stream().filter(obs -> field.equals(obs.getFormSubmissionField()))
                .findFirst().map(Obs::getValues).orElseGet(List::of);
    }

    private static void idle() {
        Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
    }

    private static void settle(KvpJsonWizardFormActivity activity) throws InterruptedException {
        CountDownLatch queued = new CountDownLatch(1);
        activity.getAppExecutors().diskIO().execute(queued::countDown);
        assertTrue(queued.await(5, TimeUnit.SECONDS));
        idle();
    }
}
