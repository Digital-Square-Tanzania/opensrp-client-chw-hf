package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.assertRejected;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.chooseDate;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.field;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.next;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.open;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.save;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.select;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.translatedForm;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.widget;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.DAYS;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.DRUG;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.PILLS;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralDispensing.CONFIRMATION;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralDispensing.PILLS_OVERRIDDEN;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralDispensing.ROUTE;

import android.app.Application;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.TextView;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.ParameterizedRobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningPresentationTest;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;

import java.time.LocalDate;
import java.util.List;

@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(application = Application.class, sdk = 34)
public class PrEPOralDispensingFormTest {
    private static final String PRIMARY = "prep_status_not_discontinued";
    private static final String ALTERNATE = "prep_status_was_discontinued";
    private static final String APPOINTMENT = "next_visit_date";
    private final String language;

    public PrEPOralDispensingFormTest(String language) {
        this.language = language;
    }

    @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
    public static Object[][] languages() {
        return new Object[][]{{"en"}, {"sw"}};
    }

    @Test
    public void defaultsPillsFromDaysOnOrdinaryOralInitiation() throws Exception {
        try (var controller = open(ordinary("initiated"))) {
            KvpJsonWizardFormActivity activity = controller.get();
            startOral(activity, "initiated", LocalDate.now().minusDays(1));
            change(activity, DAYS, "30");
            assertEquals("30", input(activity, PILLS).getText().toString());
            assertEquals(copy("Filled in from the days dispensed (1 pill a day). Change it if needed.",
                            "Idadi imejazwa kulingana na siku za dawa zilizotolewa (kidonge 1 kwa siku). Badilisha ikihitajika."),
                    widget(activity, TextView.class, "prep_oral_pills_help", null).getText().toString());
            change(activity, DAYS, "31");
            assertEquals("31", input(activity, PILLS).getText().toString());
            change(activity, DAYS, "30");
            change(activity, PILLS, "25");
            assertRejected(activity, PILLS, copy("Pills dispensed cannot be fewer than the days dispensed",
                    "Vidonge vilivyotolewa haviwezi kuwa pungufu ya siku zilizotolewa"));
            change(activity, PILLS, "35");
            change(activity, DAYS, "32");
            assertEquals("35", input(activity, PILLS).getText().toString());
            change(activity, DAYS, "30");
            JSONObject result = saveForPills(activity, 35);
            assertEquals("tdf_ftc", field(result, DRUG).getString("value"));
            assertEquals("30", field(result, DAYS).getString("value"));
            assertEquals("35", field(result, PILLS).getString("value"));
            assertTrue(result.getJSONObject("global").getBoolean(PILLS_OVERRIDDEN));
        }
    }

    @Test
    public void enforcesDayBoundariesAndRequiresAnExplicitAnswer() throws Exception {
        try (var controller = open(ordinary("initiated"))) {
            KvpJsonWizardFormActivity activity = controller.get();
            startOral(activity, "initiated", LocalDate.now().minusDays(1));
            RadioButton yes = widget(activity, RadioButton.class, CONFIRMATION, "yes");
            change(activity, DAYS, "0");
            assertRejected(activity, DAYS, copy("Enter a positive whole number", "Weka namba kamili iliyo zaidi ya sifuri"));
            for (String accepted : List.of("1", "180")) {
                change(activity, DAYS, accepted);
                assertEquals(accepted, input(activity, PILLS).getText().toString());
                assertFalse(yes.isShown());
                assertNull(input(activity, DAYS).getError());
            }
            change(activity, DAYS, "181");
            assertTrue(yes.isShown());
            assertRejected(activity, CONFIRMATION, copy("Please select an answer", "Tafadhali chagua jibu"));
            select(activity, CONFIRMATION, "yes");
            assertTrue(yes.isChecked());
            change(activity, DAYS, "187");
            assertTrue(yes.isShown());
            assertFalse("A different extension requires a new answer", yes.isChecked());
            for (String tooMany : List.of("188", "200", "1000")) {
                change(activity, DAYS, tooMany);
                assertFalse(yes.isShown());
                next(activity);
                PrEPScreeningPresentationTest.settle(activity);
                assertNull(Shadows.shadowOf(activity).getResultIntent());
                assertRejected(activity, DAYS, copy("The maximum is 187 days", "Kiwango cha juu ni siku 187"));
            }
            change(activity, DAYS, "187");
            select(activity, CONFIRMATION, "yes");
            JSONObject result = saveForPills(activity, 187);
            assertEquals("187", field(result, DAYS).getString("value"));
            assertEquals("187", field(result, PILLS).getString("value"));
            assertEquals("yes", field(result, CONFIRMATION).getString("value"));
        }
    }

    @Test
    public void declining185ResetsDaysAndAProviderPillOverride() throws Exception {
        try (var controller = open(ordinary("continuing"))) {
            KvpJsonWizardFormActivity activity = controller.get();
            startOral(activity, "continuing", LocalDate.now().minusDays(1));
            change(activity, DAYS, "185");
            select(activity, CONFIRMATION, "yes");
            change(activity, PILLS, "190");
            select(activity, CONFIRMATION, "no");
            assertEquals("180", input(activity, DAYS).getText().toString());
            assertEquals("180", input(activity, PILLS).getText().toString());
            assertFalse(widget(activity, RadioButton.class, CONFIRMATION, "yes").isShown());
            change(activity, DAYS, "179");
            assertEquals("179", input(activity, PILLS).getText().toString());
            change(activity, DAYS, "180");
            JSONObject result = saveForPills(activity, 180);
            assertEquals("180", field(result, DAYS).getString("value"));
            assertEquals("180", field(result, PILLS).getString("value"));
            assertEquals("", field(result, CONFIRMATION).optString("value"));
        }
    }

    @Test
    public void restartingClearsConfirmationOnReselectionAndAccepts185WithYes() throws Exception {
        try (var controller = open(ordinary("re_start"))) {
            KvpJsonWizardFormActivity activity = controller.get();
            startOral(activity, "re_start", LocalDate.now().minusDays(1));
            change(activity, DAYS, "185");
            select(activity, CONFIRMATION, "yes");
            select(activity, ROUTE, "len_injection");
            select(activity, DRUG, "len");
            assertFalse(input(activity, PILLS).isShown());
            assertFalse(widget(activity, RadioButton.class, CONFIRMATION, "yes").isShown());
            assertTrue(input(activity, APPOINTMENT).isShown());
            select(activity, ROUTE, "oral_prep");
            select(activity, DRUG, "tdf_ftc");
            change(activity, DAYS, "185");
            assertFalse(widget(activity, RadioButton.class, CONFIRMATION, "yes").isChecked());
            select(activity, CONFIRMATION, "yes");
            JSONObject result = saveForPills(activity, 185);
            assertEquals("yes", field(result, CONFIRMATION).getString("value"));
            assertEquals("185", field(result, DAYS).getString("value"));
        }
    }

    private JSONObject ordinary(String status) throws Exception {
        JSONObject form = translatedForm(language);
        form.getJSONObject("global").put("prep_visit_type", "initiated".equals(status) ? "new_client" : "returning_client");
        if ("re_start".equals(status)) {
            form.getJSONObject("global").put("prep_status", "discontinued_quit");
        }
        PrEPInitiationActionHelper.prepareSideEffectEligibility(form, null, null, 0L);
        return form;
    }

    static void startOral(KvpJsonWizardFormActivity activity, String status, LocalDate actualDay) throws Exception {
        select(activity, "re_start".equals(status) ? ALTERNATE : PRIMARY, status);
        if (!"initiated".equals(status)) {
            chooseDate(activity, "original_prep_initiation_date_for_continuing_clients", LocalDate.now().minusMonths(8));
        }
        next(activity);
        PrEPScreeningPresentationTest.settle(activity);
        select(activity, ROUTE, "oral_prep");
        select(activity, DRUG, "tdf_ftc");
        if (widget(activity, RadioButton.class, "prep_medicine_allergy", "no").isShown()) {
            select(activity, "prep_medicine_allergy", "no");
        }
        if (!"initiated".equals(status)) {
            select(activity, "prep_adherence", "good");
            widget(activity, android.widget.CheckBox.class, "prep_side_effects", "no_side_effects").performClick();
        }
        chooseDate(activity, "prep_dispensing_date", actualDay);
    }

    private static JSONObject saveForPills(KvpJsonWizardFormActivity activity, int pills) throws Exception {
        chooseDate(activity, APPOINTMENT, LocalDate.now().plusDays(pills));
        JSONObject result = save(activity);
        assertTrue(Shadows.shadowOf(activity).getResultIntent().hasExtra("json"));
        return result;
    }

    static void change(KvpJsonWizardFormActivity activity, String field, String value) throws Exception {
        input(activity, field).setText(value);
        PrEPScreeningPresentationTest.settle(activity);
    }

    static EditText input(KvpJsonWizardFormActivity activity, String field) {
        return widget(activity, EditText.class, field, null);
    }

    private String copy(String en, String sw) {
        return "sw".equals(language) ? sw : en;
    }
}
