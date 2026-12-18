package org.smartregister.chw.hf.dao;

import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.database.Cursor;
import android.view.View;
import android.widget.RelativeLayout;
import android.widget.TextView;
import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.DateTimeUtils;
import org.joda.time.LocalDate;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.activity.PrEPProfileActivity;
import org.smartregister.chw.hf.fragment.PrEPRegisterFragment;
import org.smartregister.chw.hf.model.PrepRegisterFragmentModel;
import org.smartregister.chw.hf.presenter.PrEPRegisterFragmentPresenter;
import org.smartregister.chw.hf.utils.PrEPProfileVisitState;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.contract.KvpRegisterFragmentContract;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.repository.VisitRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
public class PrEPOverdueQueryTest {
    private static final LocalDate CLINIC_DAY = PrEPScreeningHivHistory.clinicDay(
            Instant.parse("2027-01-01T21:00:00Z").toEpochMilli());
    private SQLiteDatabase db;

    @Before
    public void createProjections() throws Exception {
        assumeTrue("Use the focused host SQLCipher adapter", Boolean.getBoolean("prep.renal.restriction.host"));
        Class.forName("org.sqlite.JDBC");
        db = SQLiteDatabase.openDatabase(":memory:", "", null, 0, null);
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
    public void issue411OverdueTabMatchesReportAcrossClinicDatesAndLenBoundary() throws Exception {
        createEventSources();
        for (String id : List.of("sara", "alice", "neema", "ann", "judy", "bahati", "transfer", "returned")) {
            enroll(id);
            db.execSQL("INSERT INTO ec_kvp_register VALUES (?, ?)", new Object[]{id, id + "Uic"});
        }
        addRegisterColumns();
        save("sara", 1, "01-12-2026", "30-12-2026", "continuing", null, "30");
        save("ann", 1, "11-01-2027", "10-02-2027", "continuing", null, "30");
        save("neema", 1, "10-05-2027", "09-06-2027", "continuing", null, "30");
        var len = payload("alice", "injection", "13-12-2026", "continuing",
                "11-06-2027", null, null, PrEPSavedFollowUp.INITIATION);
        add(len.getJSONArray("obs"), "prep_drug_offered", "len");
        add(len.getJSONArray("obs"), "prep_days_supplied", "180");
        wire("PrEP Follow-up Visit", "injection", len);
        for (String id : List.of("judy", "bahati", "transfer", "returned")) {
            save(id, 1, "01-04-2027", "01-05-2027", "continuing", null, "30");
        }
        save("judy", 2, "02-05-2027", null, "discontinued_quit", "client_decision", null);
        save("bahati", 2, "02-05-2027", null, "discontinued_quit", "hiv_positive", null);
        save("returned", 2, "01-05-2027", null, "continuing", null, null);
        db.execSQL("UPDATE ec_prep_register SET is_closed = 1 WHERE base_entity_id = 'transfer'");
        KvpLibrary previous = installRegisterLibrary();
        try {
            List<String> four = List.of("alice", "neema", "ann", "sara");
            for (String date : List.of("2027-06-11", "2027-06-12", "2027-06-15", "2027-07-15", "2028-02-13")) {
                DateTimeUtils.setCurrentMillisFixed(Instant.parse(date + "T08:00:00Z").toEpochMilli());
                LocalDate day = PrEPScreeningHivHistory.clinicDay();
                List<String> expected = date.equals("2027-06-11") ? four.subList(1, 4) : four;
                List<String> tab = registerIds("", null, false, 3);
                assertEquals(date, expected.size(), tab.size());
                assertTrue(date + tab, tab.containsAll(expected));
                String report = reportQuery(day, day);
                assertEquals(date, expected, ids(report, "base_entity_id"));
                try (Cursor row = db.rawQuery(report, null)) {
                    while (row.moveToNext()) {
                        String id = row.getString(row.getColumnIndexOrThrow("base_entity_id"));
                        assertEquals(id.toUpperCase(Locale.ROOT) + "UIC", row.getString(row.getColumnIndexOrThrow("uic_id")));
                        assertEquals("alice".equals(id) ? "180" : "30",
                                row.getString(row.getColumnIndexOrThrow("days_dispenses_last_visit")));
                    }
                }
            }
        } finally {
            DateTimeUtils.setCurrentMillisSystem();
            ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", previous);
        }
    }

    private KvpLibrary installRegisterLibrary() {
        KvpLibrary previous = ReflectionHelpers.getStaticField(KvpLibrary.class, "instance");
        KvpLibrary library = mock(KvpLibrary.class);
        org.smartregister.Context context = mock(org.smartregister.Context.class);
        when(context.applicationContext()).thenReturn(RuntimeEnvironment.getApplication());
        when(library.context()).thenReturn(context);
        VisitRepository visits = mock(VisitRepository.class);
        when(visits.getReadableDatabase()).thenReturn(db);
        when(library.visitRepository()).thenReturn(visits);
        ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", library);
        return previous;
    }

    @Test
    public void issue411UnsubmittedJanuaryDraftDoesNotReplaceJulySupplyOrAugustAppointment() throws Exception {
        createEventSources();
        enroll("refix");
        enroll("older");
        String profileUic = "qaMixDar20001";
        db.execSQL("INSERT INTO ec_kvp_register VALUES ('refix', ?)", new Object[]{profileUic});
        addRegisterColumns();
        save("older", 1, "10-06-2027", "10-07-2027", "continuing", null, "30");
        var july = payload("refix", "july", "17-07-2027", "continuing", "13-08-2027",
                null, null, PrEPSavedFollowUp.INITIATION);
        add(july.getJSONArray("obs"), "prep_days_supplied", "30");
        local("refix", "july", "17-07-2027", 1, "continuing", "13-08-2027",
                null, null, PrEPSavedFollowUp.INITIATION);
        db.execSQL("UPDATE visits SET processed = 1, visit_json = ? WHERE visit_id = 'july'",
                new Object[]{july.toString()});
        local("refix", "draft", "10-01-2028", 0, "continuing", "09-02-2028",
                null, null, PrEPSavedFollowUp.INITIATION);
        KvpLibrary previous = installRegisterLibrary();
        try {
            for (String date : List.of("2027-08-14", "2028-01-11")) {
                DateTimeUtils.setCurrentMillisFixed(Instant.parse(date + "T08:00:00Z").toEpochMilli());
                LocalDate day = PrEPScreeningHivHistory.clinicDay();
                List<String> tab = registerIds("", null, false, 3);
                assertTrue(date, tab.contains("refix"));
                String report = reportQuery(day, day);
                assertEquals(date, List.of("refix", "older"), ids(report, "base_entity_id"));
                try (Cursor row = db.rawQuery(report, null)) {
                    assertTrue(row.moveToFirst());
                    assertEquals(profileUic.toUpperCase(Locale.ROOT), row.getString(row.getColumnIndexOrThrow("uic_id")));
                    assertEquals("17-07-2027", row.getString(row.getColumnIndexOrThrow("last_visit_date")));
                    assertEquals("13-08-2027", row.getString(row.getColumnIndexOrThrow("most_recent_appointment_date")));
                    assertEquals("30", row.getString(row.getColumnIndexOrThrow("days_dispenses_last_visit")));
                }
            }
        } finally {
            DateTimeUtils.setCurrentMillisSystem();
            ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", previous);
        }
    }

    @Test
    public void issue411StillOverdueIncludesPreviousMonthsNewestFirst() {
        for (String id : List.of("first", "second", "third", "fourth")) {
            enroll(id);
        }
        save("first", 1, "01-10-2026", "02-11-2026", "continuing", null, "30");
        save("second", 1, "01-11-2026", "20-12-2026", "continuing", null, "45");
        save("third", 1, "01-11-2026", "23-12-2026", "continuing", null, "50");
        save("fourth", 1, "01-11-2026", "01-01-2027", "continuing", null, "60");
        assertEquals(List.of("fourth", "third", "second", "first"), reportIds(CLINIC_DAY));
        assertEquals(List.of("third", "second", "first"), reportIds(CLINIC_DAY.minusMonths(1)));
    }

    @Test
    public void issue411LenDaysAndUicComeFromTheBookedVisit() throws Exception {
        enroll("len");
        db.execSQL("INSERT INTO ec_kvp_register VALUES ('len', 'ceioDod20197')");
        createEventSources();
        var event = payload("len", "injection", "06-07-2026", "continuing",
                "01-01-2027", null, null, null);
        add(event.getJSONArray("obs"), "prep_days_supplied", "180");
        wire("PrEP Follow-up Visit", "injection", event);
        try (Cursor row = db.rawQuery(reportQuery(CLINIC_DAY, CLINIC_DAY), null)) {
            assertTrue(row.moveToFirst());
            assertEquals("180", row.getString(row.getColumnIndexOrThrow("days_dispenses_last_visit")));
            assertEquals("CEIODOD20197", row.getString(row.getColumnIndexOrThrow("uic_id")));
        }
    }

    @Test
    public void selectsOutstandingAppointmentsAndKeepsDisplayColumnsWithoutMarpEnrollment() {
        enroll("prep-only");
        save("prep-only", 1, "10-12-2026", "30-12-2026", "initiated", null, "30");
        enroll("january");
        save("january", 1, "10-12-2026", "01-01-2027", "continuing", null, "45");
        db.execSQL("INSERT INTO ec_kvp_register VALUES ('january', 'UIC-SYNTHETIC')");
        enroll("due-today");
        save("due-today", 1, "10-12-2026", "02-01-2027", "continuing", null, "30");

        assertEquals(Arrays.asList("prep-only"), reportIds(CLINIC_DAY.minusMonths(1)));
        assertEquals(Arrays.asList("january", "prep-only"), reportIds(CLINIC_DAY));
        try (Cursor row = db.rawQuery(reportQuery(CLINIC_DAY.minusMonths(1), CLINIC_DAY), null)) {
            assertTrue(row.moveToFirst());
            assertNull(row.getString(row.getColumnIndexOrThrow("uic_id")));
            assertEquals("prep-only Fixture", row.getString(row.getColumnIndexOrThrow("names")));
            assertEquals("Male", row.getString(row.getColumnIndexOrThrow("gender")));
            assertEquals(26, row.getInt(row.getColumnIndexOrThrow("age")));
            assertEquals("10-12-2026", row.getString(row.getColumnIndexOrThrow("last_visit_date")));
            assertEquals("30-12-2026", row.getString(row.getColumnIndexOrThrow("most_recent_appointment_date")));
            assertEquals("30", row.getString(row.getColumnIndexOrThrow("days_dispenses_last_visit")));
            assertFalse(row.moveToNext());
        }
        try (Cursor row = db.rawQuery(reportQuery(CLINIC_DAY, CLINIC_DAY), null)) {
            assertTrue(row.moveToFirst());
            assertEquals("UIC-SYNTHETIC", row.getString(row.getColumnIndexOrThrow("uic_id")));
        }
    }

    @Test
    public void refreshDropsReturnsAsOfTheReportCutoff() {
        enroll("same-day");
        enroll("late");
        save("same-day", 1, "10-12-2026", "30-12-2026", "initiated", null, "30");
        save("late", 1, "10-12-2026", "30-12-2026", "initiated", null, "30");
        LocalDate december = CLINIC_DAY.minusMonths(1);
        assertEquals(Arrays.asList("late", "same-day"), reportIds(december));

        // A Screening-only return has no Initiation status, refill or new appointment.
        save("same-day", 2, "30-12-2026", null, null, null, null);
        assertEquals(Arrays.asList("late"), reportIds(december));
        save("late", 2, "01-01-2027", "15-01-2027", "continuing", null, "30");
        assertEquals(List.of("late"), reportIds(december));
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
        save("earlier-return", 2, "30-12-2026", "15-01-2027", null, null, null);
        assertEquals(Arrays.asList("earlier-return"), reportIds(CLINIC_DAY));
    }

    @Test
    public void onlySupplyAppointmentsFromLegacyProjectionsReachTheListsAndReport() throws Exception {
        enroll("unknown");
        enroll("supplied");
        save("unknown", 1, "01-12-2026", "01-01-2027", null, null, null);
        save("supplied", 1, "01-12-2026", "01-01-2027", "continuing", null, "30");

        assertEquals(List.of("supplied"), dueIds(CLINIC_DAY.minusDays(1)));
        assertEquals(List.of("supplied"), ids(PrEPOverdueQuery.select(CLINIC_DAY,
                PrEPSavedFollowUp.select(db, CLINIC_DAY)), "entity_id"));
        assertEquals(List.of("supplied"), reportIds(CLINIC_DAY));

        createEventSources();
        local("unknown", "other-services", "01-12-2026", 1, null, "01-01-2027", null, null,
                PrEPSavedFollowUp.OTHER_SERVICES);
        local("supplied", "legacy-supply", "01-12-2026", 1, "continuing", "01-01-2027", null, null,
                PrEPSavedFollowUp.LEGACY_SUPPLY);
        assertEquals(List.of("supplied"), reportIds(CLINIC_DAY));
    }

    @Test
    public void acceptedStopAndRestartSupersedeProjectionBeforeProcess() throws Exception {
        enroll("restart");
        save("restart", 1, "05-12-2026", "30-12-2026", "initiated", null, "30");
        createEventSources();
        local("restart", "stop", "20-12-2026", 0, "discontinued_quit", null, null, null, null);
        assertEquals("initiated", state("restart", CLINIC_DAY, "status"));
        assertEquals(Arrays.asList("restart"), reportIds(CLINIC_DAY.minusMonths(1)));

        db.execSQL("UPDATE prep_visit_state SET submitted = 1 WHERE visit_id = 'stop'");
        assertEquals("discontinued_quit", state("restart", CLINIC_DAY, "status"));
        assertNull(state("restart", CLINIC_DAY, "appointment_day"));
        assertTrue(dueIds(CLINIC_DAY).isEmpty());
        assertTrue(reportIds(CLINIC_DAY.minusMonths(1)).isEmpty());

        local("restart", "restart", "31-12-2026", 1, "re_start", "15-01-2027", null, null,
                PrEPSavedFollowUp.INITIATION);
        assertEquals("re_start", state("restart", CLINIC_DAY, "status"));
        assertEquals("2027-01-15", state("restart", CLINIC_DAY, "appointment_day"));
        assertTrue(dueIds(CLINIC_DAY).isEmpty());
        assertEquals(Arrays.asList("restart"), dueIds(CLINIC_DAY.withDayOfMonth(15)));
        assertEquals(Arrays.asList("restart"), ids(reportQuery(CLINIC_DAY, CLINIC_DAY.withDayOfMonth(16)),
                "base_entity_id"));
    }

    @Test
    public void acceptedDeclineKeepsPriorAppointmentButTracksHivTestDue() throws Exception {
        enroll("declined");
        save("declined", 1, "05-12-2026", "10-01-2027", "initiated", null, "30");
        createEventSources();
        local("declined", "refusal", "30-12-2026", 1, null, "05-01-2027", "refused_results", null,
                PrEPSavedFollowUp.OTHER_SERVICES);
        db.execSQL("UPDATE visits SET visit_json = json_set(visit_json, ?, 'yes') WHERE visit_id = 'refusal'",
                new Object[]{"$.details." + PrEPSavedFollowUp.REQUIRED_TEST_DECLINED});
        assertEquals("1", state("declined", CLINIC_DAY, "test_due"));
        assertEquals(Arrays.asList("declined"), dueIds(CLINIC_DAY));
        assertEquals("2027-01-10", state("declined", CLINIC_DAY, "appointment_day"));
        assertTrue(ids(reportQuery(CLINIC_DAY, CLINIC_DAY.withDayOfMonth(12)), "base_entity_id").isEmpty());

        local("declined", "test", "02-01-2027", 1, null, null, "tested_received_results", "negative", null);
        assertEquals("0", state("declined", CLINIC_DAY, "test_due"));
        assertTrue(dueIds(CLINIC_DAY).isEmpty());
    }

    @Test
    public void downloadReadsOnlyConfirmedPrepResultsAndReplacesOldRevision() throws Exception {
        enroll("downloaded");
        save("downloaded", 1, "01-12-2026", "01-01-2027", "continuing", null, "31");
        createEventSources();
        wire("MARP Biomedical Services", "marp", payload("downloaded", "marp", "29-12-2026",
                null, null, "tested_received_results", "positive", null));
        assertEquals("0", state("downloaded", CLINIC_DAY, "hiv_positive"));
        wire("PrEP Follow-up Visit", "positive", payload("downloaded", "positive", "29-12-2026",
                null, null, "tested_received_results", "positive", null));
        assertEquals("1", state("downloaded", CLINIC_DAY, "hiv_positive"));
        assertTrue(dueIds(CLINIC_DAY.minusDays(1)).isEmpty());
        assertTrue(reportIds(CLINIC_DAY).isEmpty());

        org.json.JSONObject corrected = payload("downloaded", "negative", "29-12-2026",
                "continuing", null, "tested_received_results", "negative", null);
        corrected.getJSONObject("details").put("kituoniPrepSupersededSubmissions", "[\"positive\"]");
        wire("PrEP Follow-up Visit", "negative", corrected);
        assertEquals("0", state("downloaded", CLINIC_DAY, "hiv_positive"));
        assertEquals(Arrays.asList("downloaded"), reportIds(CLINIC_DAY));
    }

    @Test
    public void downloadedHivStopBlocksNewServicesBeforeRecordedDayWithoutARegisterClosure() throws Exception {
        enroll("download");
        createEventSources();
        save("download", 1, "01-12-2026", "16-12-2026", "initiated", null, "15");
        org.json.JSONObject stop = payload("download", "stop", "20-04-2027", "discontinued_quit",
                null, null, null, null);
        add(stop.getJSONArray("obs"), "reasons_stopping_prep", "hiv_positive");
        wire("PrEP Follow-up Visit", "stop", stop);
        LocalDate before = new LocalDate(2026, 12, 16);
        PrEPSavedFollowUp.Snapshot saved = PrEPSavedFollowUp.read(db, "download", before);
        assertEquals("discontinued_quit", saved.status);
        assertTrue(saved.hivPositive);
        assertTrue(dueIds(before).isEmpty());
    }

    @Test
    public void processedHivStopSurvivesClockRollbackAndStaleRestartUntilExplicitCorrection() throws Exception {
        enroll("stopped");
        createEventSources();
        save("stopped", 1, "01-12-2026", "16-12-2026", "initiated", null, "15");
        LocalDate before = new LocalDate(2026, 12, 16);
        local("stopped", "stop", "20-04-2027", 0, "discontinued_quit", null,
                "tested_received_results", "positive", null);
        LocalDate after = new LocalDate(2028, 6, 17);
        assertEquals("initiated", state("stopped", after, "status"));
        db.execSQL("UPDATE prep_visit_state SET submitted = 1");
        db.execSQL("UPDATE visits SET processed = 1");
        for (LocalDate day : List.of(after, before)) {
            PrEPSavedFollowUp.Snapshot saved = PrEPSavedFollowUp.read(db, "stopped", day);
            assertEquals("discontinued_quit", saved.status);
            assertTrue(saved.hivPositive);
            assertNull(state("stopped", day, "appointment_day"));
            assertTrue(dueIds(day).isEmpty());
        }
        local("stopped", "stale", "21-04-2027", 1, "re_start", "22-04-2027",
                "tested_received_results", "negative", PrEPSavedFollowUp.INITIATION);
        assertEquals("discontinued_quit", state("stopped", after, "status"));
        assertEquals("1", state("stopped", after, "hiv_positive"));
        assertNull(state("stopped", after, "appointment_day"));

        org.json.JSONObject correction = payload("stopped", "corrected", "20-04-2027", "continuing",
                null, "tested_received_results", "negative", null);
        correction.getJSONObject("details").put("kituoniPrepSupersededSubmissions", "[\"stop\"]");
        wire("PrEP Follow-up Visit", "corrected", correction);
        assertEquals("0", state("stopped", after, "hiv_positive"));
        assertEquals("re_start", state("stopped", after, "status"));
        assertEquals("initiated", state("stopped", before, "status"));
    }

    @Test
    public void confirmedPositiveKeepsProfileAndRegisterInAgreementAcrossPosting() throws Exception {
        enroll("first");
        enroll("active");
        enroll("choice");
        createEventSources();
        addRegisterColumns();
        db.execSQL("UPDATE ec_family_member SET unique_id = '900000001' WHERE base_entity_id = 'active'");
        db.execSQL("UPDATE ec_family_member SET unique_id = '900000002' WHERE base_entity_id = 'choice'");
        save("active", 1, "05-12-2026", "01-01-2027", "continuing", null, "30");
        local("first", "first-positive", "29-12-2026", 1, "not_initiated", null,
                "tested_received_results", "positive", null);
        local("active", "active-stop", "30-12-2026", 1, "discontinued_quit", null,
                "tested_received_results", "positive", null);
        org.json.JSONObject first = payload("first", "first-positive", "29-12-2026", "not_initiated",
                null, "tested_received_results", "positive", null);
        org.json.JSONObject active = payload("active", "active-stop", "30-12-2026", "discontinued_quit",
                null, "tested_received_results", "positive", null);
        add(active.getJSONArray("obs"), "reasons_stopping_prep", "hiv_positive");
        add(active.getJSONArray("obs"), "prep_ctc_enrolled", "no");
        db.execSQL("UPDATE visits SET visit_json = ? WHERE visit_id = 'active-stop'", new Object[]{active.toString()});

        KvpLibrary previous = installRegisterLibrary();
        DateTimeUtils.setCurrentMillisFixed(Instant.parse("2027-01-02T08:00:00Z").toEpochMilli());
        try {
            assertPositiveReadback("first", "not_initiated", "Not initiated", "Hajaanzishwa", true);
            assertPositiveReadback("active", "discontinued_quit", "Discontinued", "Ameacha", false);
            assertTrue(dueIds(CLINIC_DAY.minusDays(1)).isEmpty());
            assertTrue(ids(PrEPOverdueQuery.select(CLINIC_DAY, PrEPSavedFollowUp.select(db, CLINIC_DAY)),
                    "entity_id").isEmpty());
            assertTrue(reportIds(CLINIC_DAY).isEmpty());

            assertEquals(List.of("active"), registerIds("", "Discontinued/Quit"));
            assertTrue(registerIds("900000001", null).isEmpty());

            wire("PrEP Follow-up Visit", "first-positive", first);
            wire("PrEP Follow-up Visit", "active-stop", active);
            save("first", 2, "29-12-2026", null, "not_initiated", null, null);
            save("active", 2, "30-12-2026", null, "discontinued_quit", "hiv_positive", null);
            db.execSQL("UPDATE visits SET processed = 1");
            db.execSQL("UPDATE ec_prep_register SET is_closed = 1 WHERE base_entity_id = 'active'");

            assertPositiveReadback("first", "not_initiated", "Not initiated", "Hajaanzishwa", true);
            assertPositiveReadback("active", "discontinued_quit", "Discontinued", "Ameacha", false);
            assertEquals(List.of("active"), registerIds("", "Discontinued/Quit"));
            for (String clock : List.of("2028-06-17", "2026-12-16")) {
                DateTimeUtils.setCurrentMillisFixed(Instant.parse(clock + "T08:00:00Z").toEpochMilli());
                assertPositiveReadback("active", "discontinued_quit", "Discontinued", "Ameacha", false);
                for (int closed : List.of(0, 1)) {
                    db.execSQL("UPDATE ec_prep_register SET is_closed = ? WHERE base_entity_id = 'active'",
                            new Object[]{closed});
                    assertFalse(registerIds("", null).contains("active"));
                    assertTrue(registerIds("900000001", "All").isEmpty());
                    assertTrue(registerIds("900000001", "Initiated").isEmpty());
                    assertEquals(List.of("active"), registerIds("900000001", "Discontinued/Quit"));
                    assertTrue(registerIds("900000001", "Discontinued/Quit", false, 0).isEmpty());
                    for (int tab : List.of(1, 2, 3)) {
                        assertTrue(registerIds("900000001", "Discontinued/Quit", true, tab).isEmpty());
                    }
                }
            }
            DateTimeUtils.setCurrentMillisFixed(Instant.parse("2027-01-02T08:00:00Z").toEpochMilli());
            assertTrue(registerIds("900000001", null).isEmpty());
            assertEquals(List.of("active"), ids("SELECT base_entity_id FROM ec_family_member"
                    + " WHERE unique_id = '900000001'", "base_entity_id"));

            // A voluntary stop keeps the registration open for a possible restart.
            save("choice", 1, "05-12-2026", "01-01-2027", "initiated", null, "30");
            save("choice", 2, "30-12-2026", null, "discontinued_quit", "client_decision", null);
            assertEquals(List.of("choice"), registerIds("900000002", "Discontinued/Quit"));
            assertEquals(List.of("choice"), registerIds("900000002", null));
            assertTrue(dueIds(CLINIC_DAY.minusDays(1)).isEmpty());
            assertTrue(ids(PrEPOverdueQuery.select(CLINIC_DAY, PrEPSavedFollowUp.select(db, CLINIC_DAY)),
                    "entity_id").isEmpty());
            assertTrue(reportIds(CLINIC_DAY).isEmpty());
        } finally {
            ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", previous);
            DateTimeUtils.setCurrentMillisSystem();
        }
    }

    private List<String> registerIds(String search, String status) {
        return registerIds(search, status, status != null, 0);
    }

    private List<String> registerIds(String search, String status, boolean enabled, int tab) {
        PrEPRegisterFragment fragment = new PrEPRegisterFragment();
        PrEPRegisterFragmentPresenter presenter = new PrEPRegisterFragmentPresenter(
                fragment, new PrepRegisterFragmentModel(), null);
        ReflectionHelpers.setField(fragment, "presenter", presenter);
        ReflectionHelpers.setField(fragment, "tablename", presenter.getMainTable());
        ReflectionHelpers.setField(fragment, "filters", search);
        ReflectionHelpers.setField(fragment, "filterEnabled", enabled);
        ReflectionHelpers.setField(fragment, "appointmentTab", tab);
        ReflectionHelpers.setField(fragment, "filterPrepStatus", status);
        String query = ReflectionHelpers.callInstanceMethod(fragment, "filteredQuery");
        return ids(query, "base_entity_id");
    }

    private void addRegisterColumns() {
        db.execSQL("ALTER TABLE ec_prep_register ADD COLUMN id TEXT");
        for (String field : List.of("unique_id", "phone_number", "other_phone_number")) {
            db.execSQL("ALTER TABLE ec_family_member ADD COLUMN " + field + " TEXT");
        }
        for (String field : List.of("first_name", "primary_caregiver", "family_head", "village_town")) {
            db.execSQL("ALTER TABLE ec_family ADD COLUMN " + field + " TEXT");
        }
    }

    private void assertPositiveReadback(String id, String status, String english, String kiswahili,
                                       boolean visibleInRegister) {
        PrEPSavedFollowUp.Snapshot saved = PrEPSavedFollowUp.read(db, id, CLINIC_DAY);
        assertEquals(status, saved.status);
        assertTrue(saved.hivPositive);
        PrepRegisterFragmentModel model = new PrepRegisterFragmentModel();
        PrEPRegisterFragmentPresenter presenter = new PrEPRegisterFragmentPresenter(
                mock(KvpRegisterFragmentContract.View.class), model, null);
        try (Cursor count = db.rawQuery(model.countSelect(presenter.getMainTable(), presenter.getMainCondition()), null)) {
            assertTrue(count.moveToFirst());
            assertEquals(registerIds("", null).size(), count.getInt(0));
        }
        String query = model.mainSelect(presenter.getMainTable(), presenter.getMainCondition())
                + " AND ec_prep_register.base_entity_id = ?";
        try (Cursor rows = db.rawQuery(query, new String[]{id})) {
            assertEquals(visibleInRegister, rows.moveToFirst());
            if (visibleInRegister) {
                assertEquals(status, rows.getString(rows.getColumnIndexOrThrow("prep_status")));
                assertFalse(rows.moveToNext());
            }
        }

        for (String language : List.of("en", "sw")) {
            PrEPProfileActivity profile = Robolectric.buildActivity(PrEPProfileActivity.class).get();
            Configuration configuration = new Configuration(profile.getResources().getConfiguration());
            configuration.setLocale(Locale.forLanguageTag(language));
            Context localized = profile.createConfigurationContext(configuration);
            MemberObject member = mock(MemberObject.class);
            when(member.getBaseEntityId()).thenReturn(id);
            ReflectionHelpers.setField(profile, "memberObject", member);
            for (String field : List.of("prep_status", "textViewRecordKvp", "textViewContinue", "manualProcessVisit",
                    "textViewVisitDone", "textViewVisitDoneEdit")) {
                ReflectionHelpers.setField(profile, field, new TextView(localized));
            }
            for (String field : List.of("visitInProgress", "visitDone")) {
                ReflectionHelpers.setField(profile, field, new RelativeLayout(profile));
            }
            ReflectionHelpers.callInstanceMethod(profile, "showInitiatedStatusForPrep",
                    from(String.class, "prep"), from(String.class, id));
            TextView badge = ReflectionHelpers.getField(profile, "prep_status");
            assertEquals(language.equals("en") ? english : kiswahili, badge.getText().toString());
            for (PrEPProfileVisitState.Action action : List.of(PrEPProfileVisitState.Action.PROVIDE,
                    PrEPProfileVisitState.Action.CONTINUE,
                    PrEPProfileVisitState.Action.OPEN_SUBMIT, PrEPProfileVisitState.Action.PROCESSED_TODAY)) {
                PrEPProfileVisitState stale = ReflectionHelpers.callConstructor(PrEPProfileVisitState.class,
                        from(PrEPProfileVisitState.Action.class, action),
                        from(org.smartregister.chw.kvp.domain.Visit.class, null), from(boolean.class, false),
                        from(String.class, id), from(LocalDate.class, CLINIC_DAY), from(String.class, "Africa/Dar_es_Salaam"));
                ReflectionHelpers.callInstanceMethod(profile, "renderPrEPVisitActions",
                        from(PrEPProfileVisitState.class, stale));
                TextView provide = ReflectionHelpers.getField(profile, "textViewRecordKvp");
                assertFalse(provide.isEnabled());
                for (String field : List.of("visitInProgress", "manualProcessVisit", "textViewRecordKvp")) {
                    View button = ReflectionHelpers.getField(profile, field);
                    assertEquals(View.GONE, button.getVisibility());
                }
            }
        }
    }

    @Test
    public void transferredCourseSurvivesSyncAndNewerSupplySupersedesIt() throws Exception {
        createEventSources();
        LocalDate day = new LocalDate(2026, 12, 30);
        org.json.JSONObject event = payload("prior", "first", "01-12-2026", "continuing", null, null, null, null);
        org.json.JSONArray obs = event.getJSONArray("obs");
        add(obs, "prep_prior_type", "oral");
        add(obs, "prep_prior_refill", "15-11-2026");
        add(obs, "prep_prior_days", "30");
        add(obs, "prep_prior_start", "01-05-2026");
        wire("PrEP Follow-up Visit", "first", event);
        assertEquals("2026-05-01", state("prior", day, "first_start_day"));
        assertEquals("2026-12-15", state("prior", day, "appointment_day"));
        assertEquals("30", state("prior", day, "days_supplied"));
        assertEquals("continuing", state("prior", day, "status"));
        local("prior", "next", "20-12-2026", 1, "continuing", "15-01-2027", null, null, null);
        assertEquals("2027-01-15", state("prior", day, "appointment_day"));
        assertEquals("2026-05-01", state("prior", day, "first_start_day"));
    }

    private void createEventSources() {
        db.execSQL("CREATE TABLE visits (visit_id, base_entity_id, form_submission_id, visit_type,"
                + " visit_json, visit_date, created_at, updated_at, processed)");
        db.execSQL("CREATE TABLE prep_visit_state (visit_id, submitted)");
        db.execSQL("CREATE TABLE event (baseEntityId, formSubmissionId, eventType, json, eventDate)");
    }

    private void local(String id, String submission, String day, int submitted, String status, String appointment,
                       String testing, String result, String owner) throws Exception {
        db.execSQL("INSERT INTO visits VALUES (?,?,?,'PrEP Follow-up Visit',?,0,0,0,0)",
                new Object[]{submission, id, submission,
                        payload(id, submission, day, status, appointment, testing, result, owner).toString()});
        db.execSQL("INSERT INTO prep_visit_state VALUES (?,?)", new Object[]{submission, submitted});
    }

    private void wire(String type, String submission, org.json.JSONObject payload) {
        db.execSQL("INSERT INTO event VALUES (?,?,?,?,'2026-12-29T05:00:00+00:00')",
                new Object[]{payload.optString("baseEntityId"), submission, type, payload.toString()});
    }

    private org.json.JSONObject payload(String id, String submission, String day, String status, String appointment,
                                       String testing, String result, String owner) throws Exception {
        org.json.JSONObject event = new org.json.JSONObject();
        event.put("baseEntityId", id).put("formSubmissionId", submission).put("eventType", "PrEP Follow-up Visit");
        org.json.JSONArray values = new org.json.JSONArray();
        add(values, "kvp_visit_date", day);
        add(values, "prep_status", status);
        add(values, "next_visit_date", appointment);
        add(values, "prep_hiv_testing", testing);
        add(values, "prep_hiv_result", result);
        return event.put("obs", values).put("details", new org.json.JSONObject().put(PrEPSavedFollowUp.APPOINTMENT_OWNER, owner));
    }

    private static void add(org.json.JSONArray values, String key, String answer) throws Exception {
        if (answer != null) {
            values.put(new org.json.JSONObject().put("formSubmissionField", key).put("fieldCode", key)
                    .put("values", new org.json.JSONArray().put(answer)));
        }
    }

    private String state(String id, LocalDate day, String column) {
        String query = "SELECT " + column + " FROM (" + PrEPSavedFollowUp.select(day, true, true, true)
                + ") WHERE entity_id = ?";
        try (Cursor row = db.rawQuery(query, new String[]{id})) {
            assertTrue(row.moveToFirst());
            return row.getString(0);
        }
    }

    private List<String> dueIds(LocalDate day) {
        return ids("SELECT entity_id FROM (" + PrEPSavedFollowUp.select(db, day)
                + ") s WHERE " + PrEPOverdueQuery.isDue("s", day), "entity_id");
    }

    private String reportQuery(LocalDate month, LocalDate day) {
        LocalDate cutoff = PrEPOverdueQuery.cutoff(month, day);
        return PrEPOverdueQuery.forReport(cutoff, PrEPSavedFollowUp.select(db, cutoff));
    }

    private List<String> ids(String query, String column) {
        List<String> ids = new ArrayList<>();
        try (Cursor rows = db.rawQuery(query, null)) {
            while (rows.moveToNext()) {
                ids.add(rows.getString(rows.getColumnIndexOrThrow(column)));
            }
        }
        return ids;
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
        return ids(reportQuery(month, CLINIC_DAY), "base_entity_id");
    }
}
