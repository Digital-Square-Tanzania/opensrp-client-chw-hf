package org.smartregister.chw.hf.dao;

import android.app.Application;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.joda.time.LocalDate;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
public class PrEPOverdueQueryTest {
    private static final LocalDate CLINIC_DAY = PrEPScreeningHivHistory.clinicDay(
            Instant.parse("2027-01-01T21:00:00Z").toEpochMilli());
    private SQLiteDatabase db;

    @Before
    public void createProjections() {
        db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE ec_prep_register (base_entity_id TEXT PRIMARY KEY, is_closed INTEGER,"
                + " agreed_to_use_prep TEXT, next_visit_date TEXT)");
        db.execSQL("CREATE TABLE ec_prep_followup (base_entity_id TEXT PRIMARY KEY, entity_id TEXT,"
                + " kvp_visit_date TEXT, next_visit_date TEXT, prep_status TEXT, reasons_stopping_prep TEXT,"
                + " prep_pills_number TEXT, last_interacted_with TEXT)");
        db.execSQL("CREATE TABLE ec_family_member (base_entity_id TEXT PRIMARY KEY, gender TEXT,"
                + " first_name TEXT, middle_name TEXT, last_name TEXT, dob TEXT, relational_id TEXT)");
        db.execSQL("CREATE TABLE ec_family (base_entity_id TEXT PRIMARY KEY)");
        db.execSQL("INSERT INTO ec_family VALUES ('family')");
        db.execSQL("CREATE TABLE ec_kvp_register (base_entity_id TEXT PRIMARY KEY, uic_id TEXT)");
    }

    @After
    public void closeProjections() {
        db.close();
    }

    @Test
    public void selectsByActualAppointmentMonthAndKeepsDisplayColumnsWithoutMarpEnrollment() {
        enroll("prep-only");
        save("prep-only", 1, "10-12-2026", "31-12-2026", "initiated", null, "30");
        enroll("january");
        save("january", 1, "10-12-2026", "01-01-2027", "continuing", null, "45");
        db.execSQL("INSERT INTO ec_kvp_register VALUES ('january', 'UIC-SYNTHETIC')");
        enroll("due-today");
        save("due-today", 1, "10-12-2026", "02-01-2027", "continuing", null, "30");

        assertEquals(Arrays.asList("prep-only"), reportIds(CLINIC_DAY.minusMonths(1)));
        assertEquals(Arrays.asList("january"), reportIds(CLINIC_DAY));
        try (Cursor row = db.rawQuery(PrEPOverdueQuery.forReport(CLINIC_DAY.minusMonths(1), CLINIC_DAY), null)) {
            assertTrue(row.moveToFirst());
            assertNull(row.getString(row.getColumnIndexOrThrow("uic_id")));
            assertEquals("prep-only Fixture", row.getString(row.getColumnIndexOrThrow("names")));
            assertEquals("Male", row.getString(row.getColumnIndexOrThrow("gender")));
            assertEquals(27, row.getInt(row.getColumnIndexOrThrow("age")));
            assertEquals("10-12-2026", row.getString(row.getColumnIndexOrThrow("last_visit_date")));
            assertEquals("31-12-2026", row.getString(row.getColumnIndexOrThrow("most_recent_appointment_date")));
            assertEquals("30", row.getString(row.getColumnIndexOrThrow("days_dispenses_last_visit")));
            assertFalse(row.moveToNext());
        }
        try (Cursor row = db.rawQuery(PrEPOverdueQuery.forReport(CLINIC_DAY, CLINIC_DAY), null)) {
            assertTrue(row.moveToFirst());
            assertEquals("UIC-SYNTHETIC", row.getString(row.getColumnIndexOrThrow("uic_id")));
        }
    }

    @Test
    public void refreshDropsSameDayAndLateReturnsFromTheirAppointmentMonth() {
        enroll("same-day");
        enroll("late");
        save("same-day", 1, "10-12-2026", "31-12-2026", "initiated", null, "30");
        save("late", 1, "10-12-2026", "31-12-2026", "initiated", null, "30");
        LocalDate december = CLINIC_DAY.minusMonths(1);
        assertEquals(Arrays.asList("late", "same-day"), reportIds(december));

        // A Screening-only return has no Initiation status, refill or new appointment.
        save("same-day", 2, "31-12-2026", null, null, null, null);
        assertEquals(Arrays.asList("late"), reportIds(december));
        save("late", 2, "01-01-2027", "15-01-2027", "continuing", null, "30");
        assertTrue(reportIds(december).isEmpty());
        assertTrue(reportIds(CLINIC_DAY).isEmpty());
    }

    @Test
    public void refreshReadsTheClientsFollowupAndFamilyAfterTheyAreProjected() {
        enroll("downloaded");
        assertTrue(reportIds(CLINIC_DAY).isEmpty());
        db.execSQL("UPDATE ec_family_member SET relational_id = 'downloaded-family'");
        save("downloaded", 1, "05-12-2026", "01-01-2027", "initiated", null, "30");
        assertTrue(reportIds(CLINIC_DAY).isEmpty());
        db.execSQL("INSERT INTO ec_family VALUES ('downloaded-family')");
        assertEquals(Arrays.asList("downloaded"), reportIds(CLINIC_DAY));
    }

    @Test
    public void excludesStopsAndUsesTheRestartAppointment() {
        enroll("stopped");
        save("stopped", 90, "05-12-2026", "31-12-2026", "initiated", null, "30");
        save("stopped", 2, "20-12-2026", "31-12-2026", "discontinued_quit", "client_decision", null);
        assertTrue(reportIds(CLINIC_DAY.minusMonths(1)).isEmpty());
        save("stopped", 8, "21-12-2026", "31-12-2026", "continuing", null, "30");
        assertTrue(reportIds(CLINIC_DAY.minusMonths(1)).isEmpty());

        save("stopped", 3, "30-12-2026", "01-01-2027", "re_start", null, "28");
        assertTrue(reportIds(CLINIC_DAY.minusMonths(1)).isEmpty());
        assertEquals(Arrays.asList("stopped"), reportIds(CLINIC_DAY));
    }

    @Test
    public void excludesConfirmedClosureEvenWhenAnOlderRegisterWasLeftOpen() {
        enroll("closed");
        save("closed", 1, "01-12-2026", "01-01-2027", "initiated", null, "30");
        db.execSQL("UPDATE ec_prep_register SET is_closed = 1 WHERE base_entity_id = 'closed'");
        enroll("legacy-positive");
        save("legacy-positive", 1, "01-12-2026", null, null, "[client_decision, hiv_positive]", null);
        save("legacy-positive", 2, "04-12-2026", "01-01-2027", "continuing", null, "30");
        enroll("confirmed-positive");
        save("confirmed-positive", 1, "01-12-2026", "01-01-2027", "initiated", null, "30");
        save("confirmed-positive", 2, "10-12-2026", null, "discontinued_quit", "hiv_positive", null);

        assertTrue(reportIds(CLINIC_DAY).isEmpty());
    }

    @Test
    public void holdsClientsWhoseVisitDayOrAppointmentOrderCannotBeEstablished() {
        enroll("undated");
        save("undated", 1, "01-12-2026", "01-01-2027", "initiated", null, "30");
        save("undated", 2, null, null, null, null, null);
        enroll("malformed-appointment");
        save("malformed-appointment", 1, "01-12-2026", "01-01-2027", "initiated", null, "30");
        save("malformed-appointment", 2, "10-12-2026", "31-11-2026", "continuing", null, "30");
        enroll("ambiguous");
        save("ambiguous", 1, "10-12-2026", "01-01-2027", "initiated", null, "30");
        db.execSQL("INSERT INTO ec_prep_followup VALUES"
                + " ('another', 'ambiguous', '10-12-2026', NULL, 'discontinued_quit', NULL, NULL, '1')");

        assertTrue(reportIds(CLINIC_DAY).isEmpty());
    }

    @Test
    public void keepsTheSavedAppointmentAfterAnEarlierReturnWithoutAReplacement() {
        enroll("earlier-return");
        save("earlier-return", 1, "01-12-2026", "01-01-2027", "initiated", null, "30");
        save("earlier-return", 2, "30-12-2026", null, null, null, null);
        assertEquals(Arrays.asList("earlier-return"), reportIds(CLINIC_DAY));
    }

    private void enroll(String id) {
        // This stale register date is deliberately different from the saved follow-up.
        db.execSQL("INSERT INTO ec_prep_register VALUES (?, 0, 'yes', '01-11-2026')", new Object[]{id});
        db.execSQL("INSERT INTO ec_family_member VALUES (?, 'Male', ?, NULL, 'Fixture', '2000-01-01', 'family')",
                new Object[]{id, id});
    }

    private void save(String id, int version, String visit, String appointment, String status, String reason, String supply) {
        db.execSQL("INSERT INTO ec_prep_followup VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                new Object[]{id + "-" + version, id, visit, appointment, status, reason, supply, version});
    }

    private List<String> reportIds(LocalDate month) {
        List<String> ids = new ArrayList<>();
        try (Cursor rows = db.rawQuery(PrEPOverdueQuery.forReport(month, CLINIC_DAY), null)) {
            while (rows.moveToNext()) {
                ids.add(rows.getString(rows.getColumnIndexOrThrow("base_entity_id")));
            }
        }
        return ids;
    }
}
