package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.chooseDate;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.next;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.open;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.select;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.translatedForm;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.widget;

import android.app.Application;
import android.os.Looper;
import android.widget.EditText;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowLooper;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;

import java.time.LocalDate;
import java.time.Instant;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPSuppliedAppointmentFormTest {
    @Test
    public void ordinaryExactCandidateMovesThePickerAndAnEarlierDayKeepsIt() throws Exception {
        TimeZone original = TimeZone.getDefault();
        long instant = Instant.parse("2026-11-29T10:06:00Z").toEpochMilli();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
            assertTrue(android.os.SystemClock.setCurrentTimeMillis(instant));
            checkInitiationPicker(instant);
        } finally {
            TimeZone.setDefault(original);
        }
    }

    private void checkInitiationPicker(long instant) throws Exception {
        for (String language : List.of("en", "sw")) {
            for (String medicine : List.of("tdf_ftc", "len")) {
                var clinicDay = PrEPScreeningHivHistory.clinicDay(instant);
                LocalDate today = LocalDate.parse(clinicDay.toString());
                JSONObject form = translatedForm(language);
                form.getJSONObject("global").put(PrEPSuppliedAppointment.CLINIC_DAY,
                        PrEPSuppliedAppointment.format(clinicDay));
                try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                    KvpJsonWizardFormActivity activity = controller.get();
                    select(activity, "prep_status_not_discontinued", "initiated");
                    next(activity);
                    select(activity, "prep_preferred_type", "oral_prep");
                    select(activity, PrEPDispensing.DRUG, medicine);
                    chooseDate(activity, PrEPDispensing.DATE, today);
                    EditText appointment = widget(activity, EditText.class, PrEPSuppliedAppointment.DATE_FIELD, null);
                    assertTrue(appointment.isShown());
                    widget(activity, EditText.class, PrEPDispensing.DAYS, null).setText("30");
                    settle(activity);
                    assertFalse(language + " " + medicine, appointment.isShown());
                    chooseDate(activity, PrEPDispensing.DATE, today.minusDays(1));
                    settle(activity);
                    assertTrue(language + " earlier-day path", appointment.isShown());
                }
            }
        }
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
