package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPInitiationActionHelper.NOT_INITIATED_OTHER_REASON;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPInitiationActionHelper.NOT_INITIATED_REASONS;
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
import org.robolectric.shadows.ShadowLooper;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.JsonFormUtils;

import java.lang.reflect.Field;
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
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(translatedForm(language))) {
                KvpJsonWizardFormActivity activity = controller.get();
                CheckBox stock = widget(activity, CheckBox.class, NOT_INITIATED_REASONS, STOCK);
                CheckBox other = widget(activity, CheckBox.class, NOT_INITIATED_REASONS, OTHER);
                EditText specification = widget(activity, EditText.class, NOT_INITIATED_OTHER_REASON, null);
                assertFalse(stock.isShown());

                select(activity, STATUS, "not_initiated");
                assertTrue(stock.isShown());
                assertFalse(specification.isShown());
                assertBlockedOnStatusPage(activity, NOT_INITIATED_REASONS);
                stock.setChecked(true);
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
                next(activity);
                settle(activity);
                JSONObject result = save(activity);
                JSONArray fields = KvpJsonFormUtils.kvpFormFields(result);
                for (int i = 0; i < fields.length(); i++) {
                    JsonFormUtils.addObservation(event, fields.getJSONObject(i));
                }
            }
            PrEPInitiationActionHelper.validateNotInitiatedReasons(event, "not_initiated");
            assertEquals(List.of(STOCK, OTHER), values(event, NOT_INITIATED_REASONS));
            assertEquals(List.of(SPECIFICATION), values(event, NOT_INITIATED_OTHER_REASON));

            JSONObject reopened = translatedForm(language);
            populateFromSavedVisit(reopened, event);
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(reopened)) {
                KvpJsonWizardFormActivity activity = controller.get();
                assertTrue(widget(activity, CheckBox.class, NOT_INITIATED_REASONS, STOCK).isChecked());
                assertTrue(widget(activity, CheckBox.class, NOT_INITIATED_REASONS, OTHER).isChecked());
                EditText specification = widget(activity, EditText.class, NOT_INITIATED_OTHER_REASON, null);
                assertTrue(specification.isShown());
                assertEquals(SPECIFICATION, specification.getText().toString());
            }
        }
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
