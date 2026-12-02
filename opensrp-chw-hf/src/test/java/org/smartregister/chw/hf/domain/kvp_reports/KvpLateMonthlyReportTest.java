package org.smartregister.chw.hf.domain.kvp_reports;

import android.app.Application;
import android.database.Cursor;

import net.zetetic.database.DatabaseErrorHandler;
import net.zetetic.database.sqlcipher.SQLiteDatabase;
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook;

import org.joda.time.LocalDate;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.chw.hf.utils.ReportUtils;
import org.smartregister.reporting.ReportingLibrary;
import org.smartregister.reporting.repository.DailyIndicatorCountRepository;
import org.smartregister.reporting.repository.IndicatorQueryRepository;
import org.smartregister.repository.Repository;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class, shadows = KvpLateMonthlyReportTest.HostCipher.class)
public class KvpLateMonthlyReportTest {
    private static final LocalDate DECEMBER = new LocalDate(2026, 12, 1);
    private static final String COHORT = "-25-29-pwid-ME";
    private static final String QUIT = "kvp-14-a" + COHORT;
    private static final String HIV = "kvp-14-b-i" + COHORT;
    private static final String OTHER = "kvp-14-b-v" + COHORT;
    private static final String OTHER_SERVICE = "kvp-1" + COHORT;
    private static final String WATERMARK = "2027-01-02 09:00:00";
    private android.database.sqlite.SQLiteDatabase sqlite;
    private ReportingLibrary previousLibrary;

    @Before
    public void setUp() throws Exception {
        sqlite = android.database.sqlite.SQLiteDatabase.create(null);
        SQLiteDatabase db = ReflectionHelpers.callConstructor(SQLiteDatabase.class, from(String.class, ":memory:"),
                from(byte[].class, new byte[0]), from(int.class, 0), from(SQLiteDatabase.CursorFactory.class, null),
                from(DatabaseErrorHandler.class, null), from(SQLiteDatabaseHook.class, null));
        ((HostCipher) Shadow.extract(db)).sqlite = sqlite;
        previousLibrary = ReflectionHelpers.getStaticField(ReportingLibrary.class, "instance");
        ReportingLibrary library = mock(ReportingLibrary.class);
        Repository repository = mock(Repository.class);
        when(library.getRepository()).thenReturn(repository);
        when(repository.getReadableDatabase()).thenReturn(db);
        ReflectionHelpers.setStaticField(ReportingLibrary.class, "instance", library);

        sqlite.execSQL(DailyIndicatorCountRepository.CREATE_DAILY_TALLY_TABLE);
        sqlite.execSQL(IndicatorQueryRepository.CREATE_TABLE_INDICATOR_QUERY);
        sqlite.execSQL("CREATE TABLE ec_prep_followup (base_entity_id TEXT PRIMARY KEY, entity_id TEXT,"
                + " kvp_visit_date TEXT, prep_status TEXT, reasons_stopping_prep TEXT, visit_type TEXT, prep_drug_offered TEXT)");
        sqlite.execSQL("CREATE TABLE ec_family_member (base_entity_id TEXT PRIMARY KEY, dob TEXT, gender TEXT)");
        sqlite.execSQL("CREATE TABLE ec_kvp_register (id TEXT PRIMARY KEY, client_group TEXT)");
        sqlite.execSQL("CREATE TABLE event (id TEXT PRIMARY KEY, eventDate TEXT, updatedAt TEXT)");
        loadRegisteredQueries();
        for (String client : List.of("baseline", "late", "january")) {
            client(client, "pwid");
        }
        client("different-group", "pwud");
        projectQuit("baseline-submission", "baseline", "03-12-2026", "kidney_problem");
        projectQuit("january-submission", "january", "02-01-2027", "hiv_positive");
        tally(QUIT, "2026-12-20", 1);
        tally(OTHER_SERVICE, "2026-12-03", 4);
        tally(OTHER_SERVICE, "2026-12-20", 7);
        tally(OTHER_SERVICE, "2027-01-02", 8);
    }

    @After
    public void tearDown() {
        ReflectionHelpers.setStaticField(ReportingLibrary.class, "instance", previousLibrary);
        sqlite.close();
    }

    @Test
    public void delayedJanuaryProcessUsesDecemberProjectionDespiteNewerCachedDay() throws Exception {
        assertQuitCounts(report(DECEMBER), 1, 0);
        assertQuitCounts(report(DECEMBER.plusMonths(1)), 1, 1);
        insertEvent("late-submission", "2027-01-03 09:00:00");
        assertEquals(1, scalar("SELECT COUNT(*) FROM event WHERE updatedAt > '" + WATERMARK + "'"));
        assertQuitCounts(report(DECEMBER), 1, 0);

        // An ordinary delayed Process retains the submitted encounter month. The modeled
        // local projection and closure commit in January while the encounter stays in December.
        sqlite.beginTransaction();
        try {
            projectQuit("late-submission", "late", "08-12-2026", "hiv_positive");
            sqlite.execSQL("INSERT INTO event VALUES ('late-closure', '2026-12-08', '2027-01-03 09:00:01')");
            sqlite.setTransactionSuccessful();
        } finally {
            sqlite.endTransaction();
        }
        // Existing daily materialization can regenerate the affected early date and still be stale.
        tally(QUIT, "2026-12-08", 2);
        tally(HIV, "2026-12-08", 1);
        assertEquals(1, scalar("SELECT indicator_value FROM indicator_daily_tally"
                + " WHERE indicator_code = '" + QUIT + "' ORDER BY day DESC LIMIT 1"));

        JSONObject refreshed = report(DECEMBER);
        assertQuitCounts(refreshed, 2, 1);
        assertEquals(2, refreshed.getInt("kvp-14-a-pwid-jumla-both-ME-KE"));
        assertEquals(2, refreshed.getInt("kvp-14-a-jumla-kuu"));
        assertEquals(7, refreshed.getInt(OTHER_SERVICE));
        assertEquals(refreshed.toString(), report(DECEMBER).toString());
        JSONObject january = report(DECEMBER.plusMonths(1));
        assertQuitCounts(january, 1, 1);
        assertEquals(8, january.getInt(OTHER_SERVICE));
        assertEquals(1, scalar("SELECT COUNT(*) FROM event WHERE id = 'late-closure'"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM ec_prep_followup WHERE base_entity_id = 'baseline-submission'"));
        assertEquals(6, scalar("SELECT COUNT(*) FROM indicator_daily_tally"));
    }

    @Test
    public void sameSecondDownloadIsVisibleAfterProjectionRetryAndCountsDistinctClients() throws Exception {
        // An event can be durable before the downloaded projection. A same-second write
        // also falls outside the issued worker's strict greater-than cursor.
        insertEvent("late-submission", WATERMARK);
        assertEquals(0, scalar("SELECT COUNT(*) FROM event WHERE updatedAt > '" + WATERMARK + "'"));
        assertQuitCounts(report(DECEMBER), 1, 0);

        sqlite.beginTransaction();
        try {
            projectQuit("late-submission", "late", "08-12-2026", "hiv_positive");
        } finally {
            sqlite.endTransaction(); // Simulate a failed projection before retry.
        }
        assertQuitCounts(report(DECEMBER), 1, 0);

        projectQuit("late-submission", "late", "08-12-2026", "hiv_positive");
        projectQuit("late-submission", "late", "08-12-2026", "hiv_positive");
        projectQuit("same-client-other-visit", "late", "09-12-2026", "hiv_positive");
        projectQuit("outside-cohort", "different-group", "09-12-2026", "hiv_positive");
        assertQuitCounts(report(DECEMBER), 2, 1);
        assertQuitCounts(report(DECEMBER), 2, 1);
        assertQuitCounts(report(DECEMBER.plusMonths(1)), 1, 1);
        assertEquals(1, scalar("SELECT COUNT(*) FROM event WHERE id = 'late-submission'"));
    }

    @Test
    public void recomputedZerosWinAndAnEarlierInitiationUsesTheSameMonthlyPath() throws Exception {
        tally(HIV, "2026-12-20", 12);
        tally(OTHER, "2026-12-20", 9);
        sqlite.execSQL("INSERT INTO ec_prep_followup VALUES"
                + " ('initiated', 'late', '08-12-2026', 'initiated', NULL, 'new_client', 'tdf_ftc')");
        JSONObject december = report(DECEMBER);
        assertQuitCounts(december, 1, 0);
        assertEquals(0, december.getInt(OTHER));
        assertEquals(1, december.getInt("kvp-9" + COHORT));
        assertEquals(1, december.getInt("kvp-10" + COHORT));
        assertEquals(0, december.getInt("kvp-11" + COHORT));
        assertEquals(0, report(DECEMBER.plusMonths(1)).getInt("kvp-9" + COHORT));
        assertEquals(12, scalar("SELECT indicator_value FROM indicator_daily_tally WHERE indicator_code = '" + HIV + "'"));
    }

    private void loadRegisteredQueries() throws Exception {
        try (InputStream asset = Files.newInputStream(Path.of("src/main/assets/config/kvp-monthly-report.yml"))) {
            Map<String, List<Map<String, String>>> config = new Yaml().load(asset);
            for (Map<String, String> indicator : config.get("indicators")) {
                if (indicator.get("indicatorQuery").contains("ec_prep_followup")) {
                    sqlite.execSQL("INSERT INTO indicator_queries (indicator_code, indicator_query) VALUES (?, ?)",
                            new Object[]{indicator.get("key"), indicator.get("indicatorQuery")});
                }
            }
        }
        assertEquals(1220, scalar("SELECT COUNT(*) FROM indicator_queries"));
    }

    private void client(String client, String group) {
        sqlite.execSQL("INSERT INTO ec_family_member VALUES (?, date('now', '-27 years'), 'Male')", new Object[]{client});
        sqlite.execSQL("INSERT INTO ec_kvp_register VALUES (?, ?)", new Object[]{client, group});
    }

    private void insertEvent(String id, String timestamp) {
        sqlite.execSQL("INSERT INTO event VALUES (?, '2026-12-08', ?)", new Object[]{id, timestamp});
    }

    private void projectQuit(String id, String client, String serviceDay, String reason) {
        sqlite.execSQL("INSERT OR REPLACE INTO ec_prep_followup VALUES (?, ?, ?, 'discontinued_quit', ?, 'returning_client', NULL)",
                new Object[]{id, client, serviceDay, reason});
    }

    private void tally(String code, String day, int value) {
        sqlite.execSQL("INSERT INTO indicator_daily_tally (indicator_code, day, indicator_value) VALUES (?, ?, ?)",
                new Object[]{code, day, value});
    }

    private int scalar(String sql) {
        try (Cursor row = sqlite.rawQuery(sql, null)) {
            row.moveToFirst();
            return row.getInt(0);
        }
    }

    private static JSONObject report(LocalDate month) throws Exception {
        return new JSONObject(ReportUtils.KvpMonthlyReport.computeReport(month.toDate())).getJSONObject("nameValuePairs");
    }

    private static void assertQuitCounts(JSONObject report, int overall, int hiv) throws Exception {
        assertEquals(overall, report.getInt(QUIT));
        assertEquals(hiv, report.getInt(HIV));
        for (String reason : List.of("ii", "iii", "iv", "v", "vi")) {
            assertEquals(0, report.getInt("kvp-14-b-" + reason + COHORT));
        }
    }

    @Implements(value = SQLiteDatabase.class, isInAndroidSdk = false)
    public static class HostCipher {
        private android.database.sqlite.SQLiteDatabase sqlite;

        @Implementation protected Cursor rawQuery(String sql, String[] args) { return sqlite.rawQuery(sql, args); }
        @Implementation protected void beginTransactionNonExclusive() { sqlite.beginTransactionNonExclusive(); }
        @Implementation protected void setTransactionSuccessful() { sqlite.setTransactionSuccessful(); }
        @Implementation protected void endTransaction() { sqlite.endTransaction(); }
    }
}
