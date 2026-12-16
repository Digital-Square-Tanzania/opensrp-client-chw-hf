package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.shadows.ShadowLooper.idleMainLooper;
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

import android.app.AlertDialog;
import android.app.Application;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.TextView;

import com.vijay.jsonwizard.R;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.ParameterizedRobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPLenStockOut;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningPresentationTest;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(application = Application.class, sdk = 34)
public class PrEPOralDispensingFormTest {
    private static final String PRIMARY = "prep_status_not_discontinued";
    private static final String ALTERNATE = "prep_status_was_discontinued";
    private static final String APPOINTMENT = "next_visit_date";
    private static final DateTimeFormatter FORM_DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private final String language;

    public PrEPOralDispensingFormTest(String language) {
        this.language = language;
    }

    @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
    public static Object[][] languages() {
        return new Object[][]{{"en"}, {"sw"}};
    }

    @Test
    public void issue400LateInjectionPresentsRestartAloneWithWarning() throws Exception {
        JSONObject prepared = ordinary("continuing");
        PrEPInitiationActionHelper.requireLenRestart(prepared);
        try (var controller = open(prepared)) {
            var form = controller.get();
            PrEPScreeningPresentationTest.settle(form);
            assertFalse(widget(form, RadioButton.class, PRIMARY, "continuing").isShown());
            assertTrue(widget(form, RadioButton.class, ALTERNATE, "re_start").isShown());
            assertEquals(copy("Re-start", "Anza upya"), widget(form, RadioButton.class, ALTERNATE, "re_start").getText().toString());
            PrEPScreeningPresentationTest.assertWarningNotice(form, "prep_len_restart_notice", copy(
                    "More than 28 weeks since the last LEN injection: restart LEN from Day 1.",
                    "Zaidi ya wiki 28 tangu sindano ya mwisho ya LEN: anza LEN upya kuanzia Siku ya 1."));
            startOral(form, "re_start", LocalDate.parse("2026-12-13"));
        }
    }

    @Test
    public void issue370DefaultsFacilityDateAndShowsTheOralAppointmentInInitiation() throws Exception {
        JSONObject prepared = ordinary("initiated");
        LocalDate clinicDay = LocalDate.now();
        String today = clinicDay.format(DateTimeFormatter.ofPattern("dd-MM-yyyy"));
        prepared.getJSONObject("global").put("prep_supplied_appointment_day", today)
                .put("prep_oral_supply_window", true);
        try (var controller = open(prepared)) {
            KvpJsonWizardFormActivity form = controller.get();
            select(form, PRIMARY, "initiated");
            next(form);
            PrEPScreeningPresentationTest.settle(form);
            select(form, ROUTE, "oral_prep");
            select(form, DRUG, "tdf_ftc");
            change(form, DAYS, "30");
            assertEquals(today, input(form, "prep_dispensing_date").getText().toString());
            assertFalse(input(form, "prep_oral_pills_left").isShown());
            assertTrue(input(form, APPOINTMENT).isShown());
        }
    }

    @Test
    public void issue371UsesOnlyFourCalendarDaysAndClearsTheAppointmentWhenSupplyChanges() throws Exception {
        JSONObject prepared = issue370ContinuingForm();
        try (var controller = open(prepared)) {
            KvpJsonWizardFormActivity form = controller.get();
            LocalDate clinicDay = LocalDate.parse("2026-12-13");
            startOral(form, "continuing", clinicDay);
            var remaining = (com.rengwuxian.materialedittext.MaterialEditText) input(form, "prep_oral_pills_left");
            assertEquals(0, remaining.getMaxCharacters());
            var caption = (android.widget.TextView) ((android.view.ViewGroup) remaining.getParent()).getChildAt(0);
            assertTrue(caption.getText().toString().contains(copy("How many PrEP pills does the client still have?",
                    "Mteja bado ana vidonge vingapi vya PrEP?")));
            assertEquals("1", input(form, "prep_oral_pills_left").getText().toString());
            assertEquals(copy("Filled in by the app from the last visit. Confirm with the client and change it if needed.",
                    "Idadi imejazwa na programu kutoka kwenye ziara iliyopita. Thibitisha na mteja na ubadilishe ikihitajika."),
                    prompt(form, "prep_oral_pills_left_help").getText().toString());

            EditText appointment = input(form, APPOINTMENT);
            TextView help = prompt(form, "prep_oral_appointment_empty_days");
            var dateCaption = (android.widget.TextView) ((android.view.ViewGroup) appointment.getParent()).getChildAt(0);
            assertTrue(dateCaption.getText().toString().contains(copy("Next visit date", "Tarehe ya hudhurio linalofuata")));
            for (String key : List.of(DAYS, "prep_pills_number")) {
                var number = (com.rengwuxian.materialedittext.MaterialEditText) input(form, key);
                assertEquals(0, number.getMaxCharacters());
                var label = (android.widget.TextView) ((android.view.ViewGroup) number.getParent()).getChildAt(0);
                assertEquals(number.getId(), label.getLabelFor());
                assertTrue(label.getText().length() > 0);
            }
            assertTrue(help.isShown());
            assertEquals(copy("Enter the days dispensed first.", "Ingiza kwanza siku zilizotolewa."),
                    help.getText().toString());
            var lastDialog = ShadowAlertDialog.getLatestAlertDialog();
            appointment.performClick();
            assertSame(lastDialog, ShadowAlertDialog.getLatestAlertDialog());
            var fields = form.getStep("step2").getJSONArray("fields");
            List<String> keys = new ArrayList<>();
            for (int index = 0; index < fields.length(); index++) {
                keys.add(fields.getJSONObject(index).getString("key"));
            }
            assertFalse(keys.contains("prep_oral_pills_help"));
            assertFalse(keys.contains("prep_oral_dispensing_date_help"));
            int pills = keys.indexOf(PILLS);
            assertTrue(pills >= 0);
            assertEquals(List.of(PILLS, "prep_dispensing_date", APPOINTMENT, "prep_oral_appointment_empty_days"),
                    keys.subList(pills, pills + 4));

            change(form, DAYS, "30");
            assertFalse(help.isShown());
            assertRejected(form, APPOINTMENT, copy("Please enter the next visit date",
                    "Tafadhali weka tarehe ya hudhurio lijalo"));
            change(form, PILLS, "35");
            assertWindow(form, "2027-01-09", "2027-01-12");
            AlertDialog january = openCalendar(form);
            assertEquals(copy("Mon/Tue/Wed/Thu/Fri/Sat/Sun", "Jtt/Jnn/Jtn/Alh/Ijm/Jms/Jpl"),
                    weekdayHeadings(january));
            assertFalse(january.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
            assertFalse(day(january, "08-01-2027").isEnabled());
            assertFalse(day(january, "13-01-2027").isEnabled());
            day(january, "08-01-2027").performClick();
            assertFalse(january.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
            assertNotEquals(day(january, "11-01-2027").getCurrentTextColor(),
                    day(january, "09-01-2027").getCurrentTextColor());
            assertEquals(day(january, "10-01-2027").getCurrentTextColor(),
                    day(january, "09-01-2027").getCurrentTextColor());
            day(january, "09-01-2027").performClick();
            january.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            idleMainLooper();
            assertEquals("", appointment.getText().toString());
            chooseAppointment(form, LocalDate.parse("2027-01-10"));
            assertEquals(copy("Sun, 10-01-2027", "Jpl, 10-01-2027"), appointment.getText().toString());
            appointment.performLongClick();
            assertEquals("", appointment.getText().toString());
            chooseAppointment(form, LocalDate.parse("2027-01-09"));
            assertEquals(copy("Sat, 09-01-2027", "Jms, 09-01-2027"), appointment.getText().toString());
            chooseDate(form, "prep_dispensing_date", clinicDay.minusDays(1));
            assertEquals("", input(form, APPOINTMENT).getText().toString());
            assertWindow(form, "2027-01-08", "2027-01-11");
            chooseAppointment(form, LocalDate.parse("2027-01-11"));
            change(form, DAYS, "31");
            assertEquals("", input(form, APPOINTMENT).getText().toString());
            chooseAppointment(form, LocalDate.parse("2027-01-12"));
            change(form, "prep_oral_pills_left", "5");
            assertEquals("", input(form, APPOINTMENT).getText().toString());
            var prompt = widget(form, View.class, "prep_oral_more_pills_prompt", null);
            assertTrue(prompt.isShown());

            String error = copy("The dispensing date cannot be in the future",
                    "Tarehe ya kutoa dawa haiwezi kuwa ya baadaye");
            EditText dispensingDate = input(form, "prep_dispensing_date");
            chooseAppointment(form, LocalDate.parse("2027-01-16"));
            chooseDate(form, "prep_dispensing_date", clinicDay.plusDays(1));
            assertEquals("13-12-2026", dispensingDate.getText().toString());
            assertEquals("13-12-2026", dispensingDate.getTag(R.id.locale_independent_value));
            assertEquals(error, org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
            assertNull(dispensingDate.getError());
            assertEquals("", appointment.getText().toString());

            change(form, "prep_dispensing_date", "14-12-2026");
            assertRejected(form, "prep_dispensing_date", copy("The dispensing date cannot be in the future",
                    "Tarehe ya kutoa dawa haiwezi kuwa ya baadaye"));
            chooseDate(form, "prep_dispensing_date", clinicDay);
            change(form, APPOINTMENT, "20-01-2027");
            assertRejected(form, APPOINTMENT, copy("Choose a date in the allowed four-day window",
                    "Chagua tarehe ndani ya siku nne zinazoruhusiwa"));
            assertWindow(form, "2027-01-14", "2027-01-17");
            chooseAppointment(form, LocalDate.parse("2027-01-17"));
            assertEquals(copy("Sun, 17-01-2027", "Jpl, 17-01-2027"), input(form, APPOINTMENT).getText().toString());
            assertEquals("17-01-2027", field(save(form), APPOINTMENT).getString("value"));
        }
    }

    @Test
    public void issue370RequiresTheLocalizedFewerPillsReasonAndClearsStaleAnswers() throws Exception {
        try (var controller = open(issue370ContinuingForm())) {
            KvpJsonWizardFormActivity form = controller.get();
            startOral(form, "continuing", LocalDate.parse("2026-12-13"));
            change(form, DAYS, "30");
            String reason = "prep_oral_fewer_pills_reason";
            String specify = "prep_oral_fewer_pills_specify";
            change(form, "prep_oral_pills_left", "0");
            String[] codes = {"lost", "stolen", "damaged", "shared", "took_more_than_prescribed", "other"};
            String[] labels = "sw".equals(language)
                    ? new String[]{"Vimepotea", "Vimeibiwa", "Vimeharibika", "Amempa mtu mwingine", "Ametumia zaidi ya alivyoelekezwa", "Nyingine"}
                    : new String[]{"Lost", "Stolen", "Damaged", "Shared with someone", "Took more than prescribed", "Other"};
            for (int i = 0; i < codes.length; i++) {
                assertEquals(labels[i], widget(form, RadioButton.class, reason, codes[i]).getText().toString());
            }
            assertRejected(form, reason, copy("Please select a reason", "Tafadhali chagua sababu"));
            select(form, reason, "other");
            assertRejected(form, specify, copy("Specify why the client has fewer pills",
                    "Eleza kwa nini mteja ana vidonge pungufu"));
            change(form, specify, "Synthetic reason");
            select(form, reason, "lost");
            assertEquals("", input(form, specify).getText().toString());
            select(form, reason, "other");
            change(form, specify, "Synthetic reason");
            change(form, "prep_oral_pills_left", "1");
            assertFalse(widget(form, RadioButton.class, reason, "other").isChecked());
            assertFalse(input(form, specify).isShown());
            assertEquals("", input(form, specify).getText().toString());
        }
    }

    @Test
    public void issue370HidesPillsLeftForRestartAndKeepsTheInjectablePath() throws Exception {
        JSONObject prepared = ordinary("re_start");
        prepared.getJSONObject("global").put("prep_supplied_appointment_day", "13-12-2026")
                .put("prep_oral_supply_window", true).put("prep_oral_pills_estimate", 3);
        try (var controller = open(prepared)) {
            KvpJsonWizardFormActivity form = controller.get();
            startOral(form, "re_start", LocalDate.parse("2026-12-13"));
            assertFalse(input(form, "prep_oral_pills_left").isShown());
            change(form, DAYS, "30");
            assertWindow(form, "2027-01-08", "2027-01-11");
            select(form, ROUTE, "len_injection");
            select(form, DRUG, "len");
            assertFalse(input(form, "prep_oral_pills_left").isShown());
            assertTrue(input(form, APPOINTMENT).isShown());
            assertWindow(form, "2027-01-08", "2027-01-11");
            for (String invalid : List.of("181", "200")) {
                change(form, DAYS, invalid);
                assertRejected(form, DAYS, copy("The maximum for LEN is 180 days", "Kiwango cha juu kwa LEN ni siku 180"));
            }
            change(form, DAYS, "180");
            assertWindow(form, "2027-06-07", "2027-06-10");
            chooseAppointment(form, LocalDate.parse("2027-06-10"));
            change(form, DAYS, "30");
            assertEquals("", input(form, APPOINTMENT).getText().toString());
            chooseAppointment(form, LocalDate.parse("2027-01-10"));
            chooseDate(form, "prep_dispensing_date", LocalDate.parse("2026-12-14"));
            assertNull(input(form, "prep_dispensing_date").getError());
            JSONObject returned = save(form);
            assertEquals("10-01-2027", field(returned, APPOINTMENT).getString("value"));
            assertEquals("len", field(returned, DRUG).getString("value"));
            assertEquals("", field(returned, "prep_oral_pills_left").optString("value"));
        }
    }

    @Test
    public void issue363LenAvailabilityReadsBothHistoricalStockOutCodes() throws Exception {
        String stock = "prep_len_stock_out";
        String noSupply = "prep_len_no_medicine_supplied";
        String prompt = copy("Is LEN available today?", "Je, LEN inapatikana leo?");
        for (String stored : List.of("", "no", "yes")) {
            JSONObject prepared = ordinary("continuing");
            Event historical = new Event();
            historical.addObs(new Obs().withFormSubmissionField("prep_status")
                    .withValue("continuing"));
            if (!stored.isEmpty()) {
                historical.addObs(new Obs().withFormSubmissionField(stock)
                        .withValue(stored));
            }
            PrEPLenStockOut.prepare(prepared, true, historical);
            try (var mounted = open(prepared)) {
                KvpJsonWizardFormActivity form = mounted.get();
                select(form, PRIMARY, "continuing");
                chooseDate(form, "original_prep_initiation_date_for_continuing_clients", LocalDate.now().minusMonths(8));
                next(form);
                PrEPScreeningPresentationTest.settle(form);
                assertTrue(visibleText(form, prompt));
                RadioButton available = widget(form, RadioButton.class, stock, "no");
                RadioButton unavailable = widget(form, RadioButton.class, stock, "yes");
                assertEquals(copy("Yes", "Ndiyo"), available.getText().toString());
                assertEquals(copy("No", "Hapana"), unavailable.getText().toString());
                assertEquals("no".equals(stored), available.isChecked());
                assertEquals("yes".equals(stored), unavailable.isChecked());
                assertEquals("yes".equals(stored), widget(form, RadioButton.class, noSupply, "yes").isShown());

                select(form, stock, "yes");
                assertTrue(widget(form, RadioButton.class, noSupply, "yes").isShown());
                assertFalse(widget(form, RadioButton.class, DRUG, "len").isShown());
                assertRejected(form, noSupply, copy("Confirm whether PrEP medicine was supplied",
                        "Thibitisha kama dawa ya PrEP ilitolewa"));
                select(form, noSupply, "yes");
                assertEquals("yes", field(form.getmJSONObject(), stock).getString("value"));

                select(form, stock, "no");
                assertFalse(widget(form, RadioButton.class, noSupply, "yes").isShown());
                assertTrue(widget(form, RadioButton.class, DRUG, "len").isShown());
                assertEquals("no", field(form.getmJSONObject(), stock).getString("value"));
            }
        }
    }

    @Test
    public void issue368HidesTheSecondPregnancyQuestionForNewAndContinuing() throws Exception {
        for (String status : List.of("initiated", "continuing")) {
            for (String pregnancy : List.of("", "pregnant", "breastfeeding", "not_pregnant_not_breastfeeding")) {
                JSONObject prepared = ordinary(status);
                prepared.getJSONObject("global").put("sex", "Female").put("prep_visit_type_pregnancy", pregnancy);
                try (var mounted = open(prepared)) {
                    KvpJsonWizardFormActivity form = mounted.get();
                    select(form, PRIMARY, status);
                    assertFalse(status, widget(form, RadioButton.class,
                            "pregnancy_breast_feeding_status", "none").isShown());
                    if ("continuing".equals(status)) {
                        chooseDate(form, "original_prep_initiation_date_for_continuing_clients",
                                LocalDate.now().minusMonths(8));
                    }
                    next(form);
                    PrEPScreeningPresentationTest.settle(form);
                    for (String option : List.of("oral_prep", "len_injection", "other")) {
                        assertTrue(option, widget(form, RadioButton.class, ROUTE, option).isShown());
                    }
                }
            }
        }
    }

    private static boolean visibleText(KvpJsonWizardFormActivity form, String text) {
        List<View> views = new ArrayList<>();
        addViews(form.findViewById(android.R.id.content), views);
        return views.stream().anyMatch(view -> view instanceof TextView && view.isShown()
                && text.contentEquals(((TextView) view).getText()));
    }

    private JSONObject issue370ContinuingForm() throws Exception {
        JSONObject prepared = ordinary("continuing");
        prepared.getJSONObject("global").put("prep_supplied_appointment_day", "13-12-2026")
                .put("prep_oral_supply_window", true).put("prep_oral_pills_estimate", 1);
        field(prepared, "prep_oral_pills_left").put("value", "1");
        return prepared;
    }

    @Test
    public void issue371NavigatesAcrossTheMonthAndYearWithoutChoosingADate() throws Exception {
        try (var controller = open(issue370ContinuingForm())) {
            KvpJsonWizardFormActivity form = controller.get();
            startOral(form, "continuing", LocalDate.parse("2026-12-13"));
            change(form, DAYS, "20");
            AlertDialog dialog = openCalendar(form);
            assertEquals(List.of("30-12-2026", "31-12-2026"), selectableDays(dialog));
            assertFalse(day(dialog, "29-12-2026").isEnabled());
            assertTrue(hasText(dialog, copy("December 2026", "Desemba 2026")));
            navigate(dialog, copy("Next month", "Mwezi ujao"));
            assertTrue(hasText(dialog, copy("January 2027", "Januari 2027")));
            assertEquals(List.of("01-01-2027", "02-01-2027"), selectableDays(dialog));
            assertFalse(day(dialog, "03-01-2027").isEnabled());
            assertFalse(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
            day(dialog, "02-01-2027").performClick();
            navigate(dialog, copy("Next month", "Mwezi ujao"));
            assertTrue(selectableDays(dialog).isEmpty());
            navigate(dialog, copy("Previous month", "Mwezi uliopita"));
            assertTrue(day(dialog, "02-01-2027").isSelected());
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            idleMainLooper();
            assertEquals("02-01-2027", field(save(form), APPOINTMENT).getString("value"));
        }
    }

    private static void assertWindow(KvpJsonWizardFormActivity form, String earliest, String latest) {
        AlertDialog dialog = openCalendar(form);
        var expected = new ArrayList<String>();
        for (LocalDate day = LocalDate.parse(earliest); !day.isAfter(LocalDate.parse(latest)); day = day.plusDays(1)) {
            expected.add(FORM_DATE.format(day));
        }
        assertEquals(expected, selectableDays(dialog));
        dialog.dismiss();
    }

    static void chooseAppointment(KvpJsonWizardFormActivity form, LocalDate date) {
        AlertDialog dialog = openCalendar(form);
        String wanted = FORM_DATE.format(date);
        if (calendarViews(dialog).stream().noneMatch(view -> describesDay(view, wanted))) {
            boolean sw = "sw".equals(com.vijay.jsonwizard.utils.NativeFormLangUtils.getLanguage(form));
            navigate(dialog, sw ? "Mwezi ujao" : "Next month");
        }
        Button button = day(dialog, wanted);
        assertTrue(button.isEnabled());
        button.performClick();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idleMainLooper();
    }

    private static AlertDialog openCalendar(KvpJsonWizardFormActivity form) {
        assertTrue(input(form, APPOINTMENT).performClick());
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        return dialog;
    }

    private static List<String> selectableDays(AlertDialog dialog) {
        var selected = new ArrayList<String>();
        for (View view : calendarViews(dialog)) {
            if (view instanceof Button && view.isEnabled() && view.getContentDescription() != null) {
                String[] description = view.getContentDescription().toString().split(", ");
                if (description.length == 2) {
                    selected.add(description[1]);
                }
            }
        }
        return selected;
    }

    private static Button day(AlertDialog dialog, String wanted) {
        return (Button) calendarViews(dialog).stream().filter(view -> describesDay(view, wanted))
                .findFirst().orElseThrow();
    }

    private static boolean describesDay(View view, String wanted) {
        return view.getContentDescription() != null && view.getContentDescription().toString().endsWith(", " + wanted);
    }

    private static String weekdayHeadings(AlertDialog dialog) {
        var names = new ArrayList<String>();
        for (View view : calendarViews(dialog)) {
            if (view instanceof TextView && ((TextView) view).getText().toString().matches("[A-Za-z]{3}")
                    && !(view instanceof Button)) {
                names.add(((TextView) view).getText().toString());
            }
        }
        return String.join("/", names);
    }

    private static boolean hasText(AlertDialog dialog, String text) {
        return calendarViews(dialog).stream().anyMatch(view -> view instanceof TextView
                && text.contentEquals(((TextView) view).getText()));
    }

    private static void navigate(AlertDialog dialog, String description) {
        calendarViews(dialog).stream().filter(view -> description.equals(view.getContentDescription()))
                .findFirst().orElseThrow().performClick();
    }

    private static List<View> calendarViews(AlertDialog dialog) {
        var views = new ArrayList<View>();
        addViews(dialog.getWindow().getDecorView(), views);
        return views;
    }

    private static void addViews(View view, List<View> views) {
        views.add(view);
        if (view instanceof ViewGroup) {
            var group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                addViews(group.getChildAt(index), views);
            }
        }
    }

    @Test
    public void defaultsPillsFromDaysOnOrdinaryOralInitiation() throws Exception {
        try (var controller = open(ordinary("initiated"))) {
            KvpJsonWizardFormActivity activity = controller.get();
            startOral(activity, "initiated", LocalDate.now().minusDays(1));
            change(activity, DAYS, "30");
            assertEquals("30", input(activity, PILLS).getText().toString());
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

    private static TextView prompt(KvpJsonWizardFormActivity activity, String key) {
        View row = widget(activity, View.class, key, null);
        TextView text = row.findViewById(R.id.toaster_notes_text);
        assertNotNull(key, text);
        return text;
    }

    static EditText input(KvpJsonWizardFormActivity activity, String field) {
        return widget(activity, EditText.class, field, null);
    }

    private String copy(String en, String sw) {
        return "sw".equals(language) ? sw : en;
    }
}
