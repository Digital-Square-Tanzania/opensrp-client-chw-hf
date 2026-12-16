package org.smartregister.chw.hf.activity;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;

import net.zetetic.database.DatabaseErrorHandler;
import net.zetetic.database.sqlcipher.SQLiteDatabase;
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook;

import org.joda.time.DateTimeUtils;
import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.fakes.RoboMenuItem;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowWebView;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.CoreLibrary;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.dao.PrEPOverdueQuery;
import org.smartregister.chw.hf.dao.PrEPSavedFollowUp;
import org.smartregister.chw.hf.utils.HfWebAppInterface;
import org.smartregister.chw.hf.utils.ReportUtils;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.dao.AbstractDao;
import org.smartregister.repository.Repository;
import org.smartregister.util.Cache;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeNoException;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
import static org.smartregister.chw.hf.utils.Constants.ReportConstants.KvpKeys.KVP_MISSEDAP_REPORT;
import static org.smartregister.chw.hf.utils.Constants.ReportConstants.ReportPaths.KVP_MISSEDAP_REPORT_PATH;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28, shadows = KvpMissedAppointmentsRefreshTest.HostCipher.class)
public class KvpMissedAppointmentsRefreshTest {
    private static final LocalDate CLINIC_DAY = new LocalDate(2027, 3, 25);
    private Connection db;
    private SQLiteDatabase reportDb;
    private CoreLibrary previousCore;
    private KvpLibrary previousKvp;
    private Repository previousRepository;
    private String previousPeriod;
    private String previousStartDate;
    private String previousEndDate;
    private String previousPrintName;

    @Before
    public void setUp() throws Exception {
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException missingJdbc) {
            assumeNoException("Use the focused host SQLite runtime", missingJdbc);
        }
        db = DriverManager.getConnection("jdbc:sqlite::memory:");
        reportDb = ReflectionHelpers.callConstructor(SQLiteDatabase.class,
                from(String.class, ":memory:"), from(byte[].class, new byte[0]), from(int.class, 0),
                from(SQLiteDatabase.CursorFactory.class, null),
                from(DatabaseErrorHandler.class, null), from(SQLiteDatabaseHook.class, null));
        Shadow.<HostCipher>extract(reportDb).connection = db;
        previousCore = ReflectionHelpers.getStaticField(CoreLibrary.class, "instance");
        previousKvp = ReflectionHelpers.getStaticField(KvpLibrary.class, "instance");
        previousRepository = ReflectionHelpers.getStaticField(AbstractDao.class, "repository");
        previousPeriod = ReportUtils.getReportPeriod();
        previousStartDate = ReportUtils.getStartDate();
        previousEndDate = ReportUtils.getEndDate();
        previousPrintName = ReportUtils.getPrintJobName();

        CoreLibrary core = mock(CoreLibrary.class);
        org.smartregister.Context context = mock(org.smartregister.Context.class);
        when(core.context()).thenReturn(context);
        doReturn(mock(Cache.class)).when(context).typefaceCache();
        ReflectionHelpers.setStaticField(CoreLibrary.class, "instance", core);
        KvpLibrary kvp = mock(KvpLibrary.class);
        VisitRepository visits = mock(VisitRepository.class);
        when(kvp.visitRepository()).thenReturn(visits);
        when(visits.getReadableDatabase()).thenReturn(reportDb);
        ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", kvp);
        Repository daoRepository = mock(Repository.class);
        when(daoRepository.getReadableDatabase()).thenReturn(reportDb);
        ReflectionHelpers.setStaticField(AbstractDao.class, "repository", daoRepository);
        DateTimeUtils.setCurrentMillisFixed(Instant.parse("2027-03-24T21:00:00Z").toEpochMilli());

        execute("CREATE TABLE ec_prep_register (base_entity_id TEXT PRIMARY KEY, is_closed INTEGER, agreed_to_use_prep TEXT)");
        execute("CREATE TABLE ec_prep_followup (base_entity_id TEXT PRIMARY KEY, entity_id TEXT,"
                + " kvp_visit_date TEXT, next_visit_date TEXT, prep_status TEXT, reasons_stopping_prep TEXT,"
                + " prep_pills_number TEXT, last_interacted_with INTEGER)");
        execute("CREATE TABLE ec_family_member (base_entity_id TEXT PRIMARY KEY, gender TEXT,"
                + " first_name TEXT, middle_name TEXT, last_name TEXT, dob TEXT, relational_id TEXT)");
        execute("CREATE TABLE ec_family (base_entity_id TEXT PRIMARY KEY)");
        execute("INSERT INTO ec_family VALUES ('family')");
        execute("CREATE TABLE ec_kvp_register (base_entity_id TEXT PRIMARY KEY, uic_id TEXT)");
        enroll("active", "05-03-2027", "20-03-2027");
        enroll("stopped", "05-03-2027", "20-03-2027");
        enroll("positive", "05-03-2027", "20-03-2027");
        enroll("february", "05-02-2027", "20-02-2027");
        execute("INSERT INTO ec_prep_followup VALUES"
                + " ('quit', 'stopped', '15-03-2027', NULL, 'discontinued_quit', 'client_decision', NULL, 2),"
                + " ('closed', 'positive', '15-03-2027', NULL, 'discontinued_quit', 'hiv_positive', NULL, 2)");
    }

    @After
    public void tearDown() throws SQLException {
        if (db != null) {
            ReflectionHelpers.setStaticField(CoreLibrary.class, "instance", previousCore);
            ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", previousKvp);
            ReflectionHelpers.setStaticField(AbstractDao.class, "repository", previousRepository);
            ReportUtils.setReportPeriod(previousPeriod);
            ReportUtils.setStartDate(previousStartDate);
            ReportUtils.setEndDate(previousEndDate);
            ReportUtils.setPrintJobName(previousPrintName);
            DateTimeUtils.setCurrentMillisSystem();
            db.close();
        }
    }

    @Test
    public void selectedMonthSurvivesTwoRefreshesMonthSwitchAndReopen() throws Exception {
        assertMarchOverdue();
        List<String> refreshedAppointments = new ArrayList<>();
        List<String> refreshedPeriods = new ArrayList<>();
        String marchCaption;
        try (ActivityController<KvpReportsViewActivity> march = open("03-2027")) {
            assertRow(march.get(), "active Fixture", "20-03-2027");
            marchCaption = bridge(march.get()).getDataPeriod(KVP_MISSEDAP_REPORT);
            assertTrue(marchCaption.contains("3-2027"));
            try (ActivityController<KvpReportsViewActivity> february = open("02-2027")) {
                assertRow(february.get(), "february Fixture", "20-02-2027");
            }
            for (int tap = 0; tap < 2; tap++) {
                refresh(march.get());
                refreshedAppointments.add(firstRow(march.get()).getString("most_recent_appointment_date"));
                refreshedPeriods.add(bridge(march.get()).getDataPeriod(KVP_MISSEDAP_REPORT));
            }
        }
        try (ActivityController<KvpReportsViewActivity> reopened = open("03-2027")) {
            assertRow(reopened.get(), "active Fixture", "20-03-2027");
            refresh(reopened.get());
            assertRow(reopened.get(), "active Fixture", "20-03-2027");
        }
        assertEquals(List.of("20-03-2027", "20-03-2027"), refreshedAppointments);
        assertEquals(List.of(marchCaption, marchCaption), refreshedPeriods);
        assertMarchOverdue();
    }

    @Test
    public void refreshReadsAVisitSavedAfterTheReportOpened() throws Exception {
        try (ActivityController<KvpReportsViewActivity> march = open("03-2027")) {
            assertRow(march.get(), "active Fixture", "20-03-2027");
            execute("INSERT INTO ec_prep_followup VALUES"
                    + " ('returned', 'active', '24-03-2027', NULL, NULL, NULL, NULL, 2)");
            refresh(march.get());
            assertRow(march.get(), "february Fixture", "20-02-2027");
            assertRefreshRendersCurrentPage(march.get());
        }
    }

    private void enroll(String id, String visitDay, String appointment) throws SQLException {
        execute("INSERT INTO ec_prep_register VALUES (?, 0, 'yes')", id);
        execute("INSERT INTO ec_family_member VALUES (?, 'Male', ?, NULL, 'Fixture', '2000-01-01', 'family')", id, id);
        execute("INSERT INTO ec_prep_followup VALUES (?, ?, ?, ?, 'continuing', NULL, '30', 1)",
                id + "-visit", id, visitDay, appointment);
    }

    private void execute(String sql, String... args) throws SQLException {
        try (PreparedStatement statement = db.prepareStatement(sql)) {
            bind(statement, args);
            statement.execute();
        }
    }

    private static void bind(PreparedStatement statement, String[] args) throws SQLException {
        if (args != null) {
            for (int i = 0; i < args.length; i++) {
                statement.setString(i + 1, args[i]);
            }
        }
    }

    private void assertMarchOverdue() {
        String query = "SELECT entity_id, appointment_day FROM (" + PrEPSavedFollowUp.select(reportDb, CLINIC_DAY)
                + ") saved WHERE " + PrEPOverdueQuery.isOverdue("saved", CLINIC_DAY)
                + " AND appointment_day >= '2027-03-01' AND appointment_day < '2027-04-01'";
        try (Cursor row = reportDb.rawQuery(query, null)) {
            assertTrue(row.moveToFirst());
            assertEquals("active", row.getString(0));
            assertEquals("2027-03-20", row.getString(1));
            assertFalse(row.moveToNext());
        }
    }

    private static ActivityController<KvpReportsViewActivity> open(String period) {
        Activity launcher = Robolectric.buildActivity(Activity.class).get();
        KvpReportsViewActivity.startMe(launcher, KVP_MISSEDAP_REPORT_PATH, period);
        Intent intent = shadowOf(launcher).getNextStartedActivity();
        ActivityController<KvpReportsViewActivity> controller = Robolectric.buildActivity(KvpReportsViewActivity.class, intent);
        controller.get().setTheme(R.style.HFTheme_NoActionBar);
        return controller.create();
    }

    private static HfWebAppInterface bridge(KvpReportsViewActivity activity) {
        return (HfWebAppInterface) shadowOf(activity.webView).getJavascriptInterface("Android");
    }

    private static JSONArray rows(KvpReportsViewActivity activity) throws Exception {
        return new JSONObject(bridge(activity).getData(KVP_MISSEDAP_REPORT)).getJSONObject("nameValuePairs")
                .getJSONObject("reportData").getJSONArray("values");
    }

    private static JSONObject firstRow(KvpReportsViewActivity activity) throws Exception {
        JSONArray data = rows(activity);
        if (data.length() == 2) {
            assertEquals("february Fixture", data.getJSONObject(1).getJSONObject("nameValuePairs").getString("names"));
        }
        return data.getJSONObject(0).getJSONObject("nameValuePairs");
    }

    private static void assertRow(KvpReportsViewActivity activity, String name, String date) throws Exception {
        assertEquals("active Fixture".equals(name) ? 2 : 1, rows(activity).length());
        JSONObject row = firstRow(activity);
        assertEquals(name, row.getString("names"));
        assertEquals(date, row.getString("most_recent_appointment_date"));
    }

    private static void refresh(KvpReportsViewActivity activity) {
        activity.onOptionsItemSelected(new RoboMenuItem(R.id.action_refresh));
    }

    private static void assertRefreshRendersCurrentPage(KvpReportsViewActivity activity) {
        ShadowWebView web = shadowOf(activity.webView);
        assertEquals(0, web.getReloadInvocations());
        assertFalse(web.wasClearCacheCalled());
        assertEquals("renderMissedAppointments()", web.getLastEvaluatedJavascript());
    }

    @Implements(value = SQLiteDatabase.class, isInAndroidSdk = false)
    public static class HostCipher {
        private Connection connection;

        @Implementation
        protected Cursor rawQuery(String sql, String[] args) {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                bind(statement, args);
                try (ResultSet results = statement.executeQuery()) {
                    ResultSetMetaData metadata = results.getMetaData();
                    String[] columns = new String[metadata.getColumnCount()];
                    for (int i = 0; i < columns.length; i++) {
                        columns[i] = metadata.getColumnLabel(i + 1);
                    }
                    MatrixCursor rows = new MatrixCursor(columns);
                    while (results.next()) {
                        MatrixCursor.RowBuilder row = rows.newRow();
                        for (int i = 0; i < columns.length; i++) {
                            row.add(results.getString(i + 1));
                        }
                    }
                    return rows;
                }
            } catch (SQLException failure) {
                throw new IllegalStateException("Host report query failed", failure);
            }
        }
    }
}
