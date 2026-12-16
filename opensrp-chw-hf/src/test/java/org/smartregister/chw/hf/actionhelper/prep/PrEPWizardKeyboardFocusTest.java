package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.assertRejected;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.next;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.openFromVisit;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.select;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.translatedForm;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.widget;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.customviews.DatePickerDialog;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.ParameterizedRobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowInputMethodManager;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.chw.hf.activity.KvpBioMedicalServiceActivity;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.hf.activity.KvpRegisterActivity;
import org.smartregister.chw.hf.activity.MarpHtsFormActivity;
import org.smartregister.chw.hf.interactor.KvpBioMedicalServiceInteractor;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPWizardKeyboardFocusTest {
    private final String language;
    private final Locale originalLocale = Locale.getDefault();
    private int showRequests;
    private int deliberateSelections;

    public PrEPWizardKeyboardFocusTest(String language) {
        this.language = language;
    }

    @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
    public static Object[] languages() {
        return new Object[]{"en", "sw"};
    }

    @Before
    public void setLanguage() {
        RuntimeEnvironment.setQualifiers(language);
        Application app = RuntimeEnvironment.getApplication();
        PreferenceManager.getDefaultSharedPreferences(app).edit().putString("locale", language).commit();
        shadowOf(app.getSystemService(InputMethodManager.class)).setSoftInputVisibilityHandler(visible -> {
            if (visible) {
                showRequests++;
            }
        });
    }

    @After
    public void restoreLocale() {
        Locale.setDefault(originalLocale);
    }

    @Test
    public void visitTypeOpensWithoutAnEditorFocusedAndKeepsRequiredValidation() throws Exception {
        try (var controller = openFromVisit(load("prep_visit_type"))) {
            controller.windowFocusChanged(true);
            assertPageIdle(controller.get(), "Visit Type");
            assertTrue(widget(controller.get(), View.class, "visit_type", "new_client").isShown());
            assertRejected(controller.get(), "place",
                    "sw".equals(language) ? "Tafadhali chagua jibu" : "Please select an answer");
        }
    }

    @Test
    public void screeningOpensWithoutAnEditorFocusedAndAcceptsDeliberateNumericInput() throws Exception {
        try (var controller = openFromVisit(load("prep_screening"))) {
            controller.windowFocusChanged(true);
            KvpJsonWizardFormActivity activity = controller.get();
            assertPageIdle(activity, "Screening");
            EditText weight = widget(activity, EditText.class, "client_weight", null);
            type(activity, weight, "60");
            assertEquals("60", weight.getText().toString());
        }
    }

    @Test
    public void initiationMountsBothPagesWithoutEditorFocusAndRetainsDeliberateText() throws Exception {
        try (var controller = openFromVisit(translatedForm(language))) {
            controller.windowFocusChanged(true);
            KvpJsonWizardFormActivity activity = controller.get();
            assertPageIdle(activity, "Initiation Status");
            select(activity, "prep_status_not_discontinued", "initiated");
            next(activity);
            assertPageIdle(activity, "Initiation Details");
            select(activity, "prep_preferred_type", "other");
            EditText text = widget(activity, EditText.class, "prep_preferred_type_other_specification", null);
            type(activity, text, "Synthetic detail");

            activity.findViewById(R.id.previous).performClick();
            idle();
            assertPageIdle(activity, "Initiation Status after Back");
            assertTrue(widget(activity, View.class, "prep_status_not_discontinued", "initiated").isShown());

            next(activity);
            assertPageIdle(activity, "Initiation Details on re-entry");
            EditText restored = widget(activity, EditText.class, "prep_preferred_type_other_specification", null);
            assertEquals("Synthetic detail", restored.getText().toString());
        }
    }

    @Test
    public void otherServicesOpensWithoutEditorFocusAndAcceptsACondomCount() throws Exception {
        try (var controller = openFromVisit(PrEPOtherServicesRequiredFormTest.preparedForm(language, language))) {
            controller.windowFocusChanged(true);
            KvpJsonWizardFormActivity activity = controller.get();
            assertPageIdle(activity, "Other Services");
            select(activity, "condoms_given", "yes");
            PrEPOtherServicesRequiredFormTest.choose(activity, "type_of_issued_condoms", "male_condoms");
            assertPageIdle(activity, "Other Services after revealing the count");
            EditText count = widget(activity, EditText.class, "number_of_male_condoms_issued", null);
            type(activity, count, "12");
            assertEquals("12", count.getText().toString());
        }
    }

    @Test
    public void continuingInitiationDatePickerWorksWithoutRequestingTheIme() throws Exception {
        JSONObject form = translatedForm(language);
        form.getJSONObject("global").put("prep_visit_type", "returning_client");
        try (var controller = openFromVisit(form)) {
            controller.windowFocusChanged(true);
            KvpJsonWizardFormActivity activity = controller.get();
            select(activity, "prep_status_not_discontinued", "continuing");
            assertPageIdle(activity, "Initiation after revealing the original date");
            EditText picker = widget(activity, EditText.class, "original_prep_initiation_date_for_continuing_clients", null);
            assertTrue(picker.isShown());
            picker.performClick();
            idle();
            assertFalse(keyboard(activity).isSoftInputVisible());
            assertEquals(0, showRequests);

            DatePickerDialog dateDialog = (DatePickerDialog) activity.getFragmentManager()
                    .findFragmentByTag("DatePickerFactory");
            assertNotNull(dateDialog);
            assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS,
                    dateDialog.getDatePicker().getDescendantFocusability());
            LocalDate date = LocalDate.now().minusDays(2);
            dateDialog.getDatePicker().updateDate(date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth());
            dateDialog.getView().findViewById(R.id.ok_button).performClick();
            idle();
            assertEquals(date.format(DateTimeFormatter.ofPattern("dd-MM-uuuu", Locale.ROOT)),
                    picker.getText().toString());
            next(activity);
            assertPageIdle(activity, "Continuing Initiation Details");
            assertTrue(widget(activity, View.class, "prep_preferred_type", "other").isShown());
        }
    }

    @Test
    public void marpScreeningAndBiomedicalKeepTheirExistingFocusPolicy() throws Exception {
        KvpRegisterActivity register = Robolectric.buildActivity(KvpRegisterActivity.class).get();
        register.startFormActivity(load("kvp_screening_male"));
        Intent marpScreening = shadowOf(register).getNextStartedActivityForResult().intent;
        assertEquals(KvpJsonWizardFormActivity.class.getName(), marpScreening.getComponent().getClassName());
        try (var controller = open(KvpJsonWizardFormActivity.class, marpScreening)) {
            assertNativeFocusPolicy(controller.get());
        }

        KvpBioMedicalServiceActivity visit = Robolectric.buildActivity(KvpBioMedicalServiceActivity.class).get();
        JSONObject form = load("kvp_hts");
        KvpBioMedicalServiceInteractor interactor = mock(KvpBioMedicalServiceInteractor.class);
        when(interactor.prepareHtsForm(form)).thenReturn(form);
        ReflectionHelpers.setField(visit, "biomedicalInteractor", interactor);
        visit.startFormActivity(form);
        Intent hts = shadowOf(visit).getNextStartedActivityForResult().intent;
        assertEquals(MarpHtsFormActivity.class.getName(), hts.getComponent().getClassName());
        try (var controller = open(MarpHtsFormActivity.class, hts)) {
            assertNativeFocusPolicy(controller.get());
        }
    }

    private void assertPageIdle(Activity activity, String page) {
        assertFalse(page + " has an active IME request", keyboard(activity).isSoftInputVisible());
        assertEquals(page + " made an unsolicited IME request", deliberateSelections, showRequests);
        View focused = activity.getWindow().getDecorView().findFocus();
        assertFalse(page + " left the stock default editor available for focus",
                activity.findViewById(R.id.default_focus_view).isShown());
        assertFalse(page + " focused an editor (view ID " + (focused == null ? "none" : focused.getId()) + ")",
                focused instanceof EditText || (focused != null && focused.onCheckIsTextEditor()));
        View container = activity.findViewById(R.id.container);
        assertSame(page + " should leave focus on the wizard container", container, container.findFocus());
    }

    private static void assertNativeFocusPolicy(Activity activity) {
        assertTrue(activity.findViewById(R.id.default_focus_view).isShown());
        assertFalse(keyboard(activity).isSoftInputVisible());
    }

    private void type(Activity activity, EditText input, String text) {
        assertTrue(input.isShown() && input.isEnabled());
        assertTrue("Editor can take touch focus", input.requestFocusFromTouch());
        assertTrue("Editor received focus", input.isFocused());
        long time = SystemClock.uptimeMillis();
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent tap = MotionEvent.obtain(time, time, action, 5, 5, 0);
            input.dispatchTouchEvent(tap);
            tap.recycle();
        }
        idle();
        assertTrue("Editor retained focus after a tap", input.isFocused());
        deliberateSelections++;
        assertEquals("Tapping the editor should request the IME once", deliberateSelections, showRequests);
        assertTrue("Tapping the editor should request the IME", keyboard(activity).isSoftInputVisible());
        InputConnection connection = input.onCreateInputConnection(new EditorInfo());
        assertNotNull(connection);
        assertTrue(connection.setSelection(0, input.length()));
        assertTrue(connection.commitText(text, 1));
        idle();
    }

    private static ShadowInputMethodManager keyboard(Activity activity) {
        return shadowOf(activity.getSystemService(InputMethodManager.class));
    }

    private static JSONObject load(String name) throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        try (InputStream input = app.getAssets().open("json.form/" + name + ".json")) {
            return new JSONObject(NativeFormLangUtils.getTranslatedString(
                    new String(input.readAllBytes(), StandardCharsets.UTF_8), app));
        }
    }

    private static <T extends Activity> ActivityController<T> open(Class<T> type, Intent intent) {
        ActivityController<T> controller = Robolectric.buildActivity(type, intent);
        controller.get().setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
        controller.setup().windowFocusChanged(true);
        idle();
        return controller;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }
}
