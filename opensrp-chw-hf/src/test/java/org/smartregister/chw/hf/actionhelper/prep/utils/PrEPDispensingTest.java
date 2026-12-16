package org.smartregister.chw.hf.actionhelper.prep.utils;

import android.app.Application;
import android.widget.EditText;

import com.vijay.jsonwizard.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
public class PrEPDispensingTest {
    @Test
    public void acceptsWholeDaysAtBothInclusiveBounds() {
        assertTrue(PrEPDispensing.hasPair(supply("15-11-2025", "1")));
        assertTrue(PrEPDispensing.hasPair(supply("15-11-2025", "365")));
        assertTrue(PrEPDispensing.hasPair(supply("15-11-2025", "001")));
    }

    @Test
    public void rejectsMissingMalformedAndOutOfRangeSupplyInputs() {
        assertFalse(PrEPDispensing.hasPair(supply(null, "30")));
        assertFalse(PrEPDispensing.hasPair(supply("31-02-2025", "30")));
        assertFalse(PrEPDispensing.hasPair(supply("01-01-9999", "30")));
        for (String invalid : new String[]{null, "", "0", "366", "2.5", "1e2", "-1"}) {
            assertFalse(PrEPDispensing.hasPair(supply("15-11-2025", invalid)));
        }
    }

    @Test
    public void requiresThePairForARecordedLegacyPillCount() {
        Event legacy = supply(null, null);
        add(legacy, PrEPDispensing.PILLS, "30");
        assertTrue(PrEPDispensing.needsHistoryCapture(legacy));
        add(legacy, PrEPDispensing.DATE, "15-11-2025");
        assertTrue(PrEPDispensing.needsHistoryCapture(legacy));
        add(legacy, PrEPDispensing.DAYS, "365");
        assertFalse(PrEPDispensing.needsHistoryCapture(legacy));
        assertFalse(PrEPDispensing.needsHistoryCapture(supply(null, null)));
    }

    @Test
    public void rejectsTwoObservationsForEitherPartOfThePair() {
        Event first = supply("15-11-2025", "1");
        add(first, PrEPDispensing.DATE, "16-11-2025");
        assertFalse(PrEPDispensing.hasPair(first));

        Event second = supply("15-11-2025", "365");
        add(second, PrEPDispensing.DAYS, "30");
        assertFalse(PrEPDispensing.hasPair(second));
    }

    @Test
    public void identifiesOnlyDispensingInitiationStatuses() {
        for (String status : new String[]{"initiated", "continuing", "re_start"}) {
            Event card = new Event();
            add(card, "prep_status", status);
            assertTrue(PrEPDispensing.isDispensing(card));
        }
        for (String status : new String[]{"", "not_initiated", "discontinued_quit"}) {
            Event card = new Event();
            add(card, "prep_status", status);
            assertFalse(PrEPDispensing.isDispensing(card));
        }
    }

    @Test
    public void preservesTheDisplayedDispensingDayForSave() {
        EditText picker = picker(PrEPDispensing.DATE, "16-11-2026", true);

        PrEPDispensing.preserveSelectedDate(Collections.singletonList(picker));

        assertEquals("16-11-2026", picker.getTag(R.id.locale_independent_value));
    }

    @Test
    public void doesNotRestoreAStaleValueForAClearedOrInvalidPicker() {
        for (String value : new String[]{"", "31-02-2026"}) {
            EditText picker = picker(PrEPDispensing.DATE, value, true);

            PrEPDispensing.preserveSelectedDate(Collections.singletonList(picker));

            assertEquals("", picker.getTag(R.id.locale_independent_value));
        }
    }

    @Test
    public void leavesHiddenFieldsAndOtherDatePickersAlone() {
        for (EditText picker : new EditText[]{picker(PrEPDispensing.DATE, "16-11-2026", false),
                picker("next_visit_date", "16-11-2026", true),
                picker("prep_hiv_actual_test_date", "16-11-2026", true)}) {
            PrEPDispensing.preserveSelectedDate(Collections.singletonList(picker));

            assertEquals("17-11-2026", picker.getTag(R.id.locale_independent_value));
        }
    }

    private static EditText picker(String key, String date, boolean visible) {
        EditText picker = new EditText(RuntimeEnvironment.getApplication()) {
            @Override
            public boolean isShown() {
                return visible;
            }
        };
        picker.setText(date);
        picker.setTag(R.id.key, key);
        picker.setTag(R.id.type, "date_picker");
        picker.setTag(R.id.locale_independent_value, "17-11-2026");
        return picker;
    }

    private static Event supply(String date, String days) {
        Event event = new Event();
        add(event, PrEPDispensing.DATE, date);
        add(event, PrEPDispensing.DAYS, days);
        return event;
    }

    private static void add(Event event, String key, String value) {
        if (value != null) {
            event.addObs(new Obs("concept", "text", key, "", Collections.singletonList(value),
                    Collections.emptyList(), null, key));
        }
    }
}
