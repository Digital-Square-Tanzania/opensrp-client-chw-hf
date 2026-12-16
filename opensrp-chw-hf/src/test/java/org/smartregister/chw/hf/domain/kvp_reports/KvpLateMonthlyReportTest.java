package org.smartregister.chw.hf.domain.kvp_reports;

import android.app.Application;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.MatrixCursor;
import android.database.sqlite.SQLiteException;

import net.zetetic.database.DatabaseErrorHandler;
import net.zetetic.database.sqlcipher.SQLiteDatabase;
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook;

import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.chw.hf.repository.HfChwRepository;
import org.smartregister.chw.hf.utils.HfWebAppInterface;
import org.smartregister.chw.hf.utils.ReportUtils;
import org.smartregister.reporting.ReportingLibrary;
import org.smartregister.reporting.repository.DailyIndicatorCountRepository;
import org.smartregister.reporting.repository.IndicatorQueryRepository;
import org.smartregister.repository.Repository;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.smartregister.chw.hf.utils.Constants.ReportConstants.KvpKeys.KVP_MONTHLY_REPORT;
import static org.smartregister.chw.hf.utils.Constants.ReportConstants.ReportTypes.KVP_REPORT;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.junit.Assume.assumeNoException;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class, shadows = KvpLateMonthlyReportTest.HostCipher.class)
public class KvpLateMonthlyReportTest {
    private static final LocalDate DECEMBER = new LocalDate(2026, 12, 1);
    private static final String COHORT = "-25-29-pwid-ME";
    private static final String PWID = "|pwid|ME|25-29";
    private static final String QUIT = "prep-stop" + PWID;
    private static final String HIV = "stop-hiv" + PWID;
    private static final String LEGACY_HIV = "kvp-14-b-i" + COHORT;
    private static final String LEGACY_QUIT = "kvp-14-a" + COHORT;
    private static final String OTHER_SERVICE = "kvp-2" + COHORT;
    private static final String ENROLLMENT = "kvp-1" + COHORT;
    private static final String STI = "kvp-4" + COHORT;
    private static final LocalDate AUGUST = new LocalDate(2026, 8, 1);
    private static final LocalDate SEPTEMBER = AUGUST.plusMonths(1);
    private static final String WATERMARK = "2027-01-02 09:00:00";
    private SQLiteDatabase sqlite;
    private Connection connection;
    private ReportingLibrary previousLibrary;
    private String enrollmentQuery;
    private String stiQuery;

    @Before
    public void setUp() throws Exception {
        // Framework SQLite on the host lacks the JSON table functions used by Facility SQLCipher.
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException missingJdbc) {
            assumeNoException("Use the focused host SQLite runtime", missingJdbc);
        }
        connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        sqlite = ReflectionHelpers.callConstructor(SQLiteDatabase.class, from(String.class, ":memory:"),
                from(byte[].class, new byte[0]), from(int.class, 0), from(SQLiteDatabase.CursorFactory.class, null),
                from(DatabaseErrorHandler.class, null), from(SQLiteDatabaseHook.class, null));
        Shadow.<HostCipher>extract(sqlite).connection = connection;
        previousLibrary = ReflectionHelpers.getStaticField(ReportingLibrary.class, "instance");
        ReportingLibrary library = mock(ReportingLibrary.class);
        Repository repository = mock(Repository.class);
        when(library.getRepository()).thenReturn(repository);
        when(repository.getReadableDatabase()).thenReturn(sqlite);
        ReflectionHelpers.setStaticField(ReportingLibrary.class, "instance", library);

        sqlite.execSQL(DailyIndicatorCountRepository.CREATE_DAILY_TALLY_TABLE);
        sqlite.execSQL(IndicatorQueryRepository.CREATE_TABLE_INDICATOR_QUERY);
        sqlite.execSQL("CREATE TABLE ec_prep_followup (base_entity_id TEXT PRIMARY KEY, entity_id TEXT,"
                + " kvp_visit_date TEXT, prep_status TEXT, reasons_stopping_prep TEXT, visit_type TEXT, prep_drug_offered TEXT)");
        sqlite.execSQL("CREATE TABLE ec_family_member (base_entity_id TEXT PRIMARY KEY, dob TEXT, gender TEXT)");
        sqlite.execSQL("CREATE TABLE ec_kvp_register (id TEXT PRIMARY KEY, base_entity_id TEXT,"
                + " client_group TEXT, enrollment_date TEXT)");
        sqlite.execSQL("CREATE TABLE ec_kvp_bio_medical_services (base_entity_id TEXT PRIMARY KEY,"
                + " entity_id TEXT, kvp_visit_date TEXT, client_status TEXT, sti_screening TEXT,"
                + " hep_b_testing TEXT, hep_c_testing TEXT, family_planning_service TEXT, tb_screening TEXT,"
                + " number_of_female_condoms_issued TEXT, number_of_male_condoms_issued TEXT, ctc_services TEXT,"
                + " tested_hiv TEXT, hiv_status TEXT, kits_distributed TEXT, mat_provided TEXT, pep_provision TEXT)");
        sqlite.execSQL("CREATE TABLE ec_kvp_structural_services (base_entity_id TEXT, entity_id TEXT,"
                + " kvp_visit_date TEXT, gbv_screening TEXT)");
        sqlite.execSQL("CREATE TABLE ec_kvp_behavioral_services (base_entity_id TEXT, entity_id TEXT,"
                + " iec_sbcc_materials TEXT, kvp_visit_date TEXT)");
        sqlite.execSQL("CREATE TABLE ec_kvp_other_services (entity_id TEXT, other_services_referrals_provided TEXT)");
        sqlite.execSQL("CREATE TABLE visits (visit_id TEXT PRIMARY KEY, base_entity_id TEXT, form_submission_id TEXT,"
                + " visit_type TEXT, visit_date INTEGER, processed INTEGER, pre_processed TEXT)");
        sqlite.execSQL("CREATE TABLE visit_details (visit_id TEXT, visit_key TEXT,"
                + " preprocessed_type TEXT, preprocessed_details TEXT)");
        sqlite.execSQL("CREATE TABLE event (id TEXT PRIMARY KEY, eventDate TEXT, updatedAt TEXT,"
                + " baseEntityId TEXT, eventType TEXT, formSubmissionId TEXT, json TEXT)");
        sqlite.execSQL("CREATE TABLE visit (visit_id TEXT PRIMARY KEY, form_submission_id TEXT, visit_date TEXT)");
        sqlite.execSQL("CREATE TABLE ec_dhis2_report_history (event_id TEXT PRIMARY KEY, report_data_json TEXT)");
        loadRegisteredQueries();
        for (String client : List.of("baseline", "late", "january")) {
            client(client, "pwid");
        }
        client("different-group", "pwud");
        projectQuit("baseline-submission", "baseline", "03-12-2026", "kidney_problem");
        projectQuit("january-submission", "january", "02-01-2027", "hiv_positive");
        tally(LEGACY_QUIT, "2026-12-20", 1);
        tally(OTHER_SERVICE, "2026-12-03", 4);
        tally(OTHER_SERVICE, "2026-12-20", 7);
        tally(OTHER_SERVICE, "2027-01-02", 8);
    }

    @After
    public void tearDown() throws SQLException {
        if (sqlite != null) {
            ReflectionHelpers.setStaticField(ReportingLibrary.class, "instance", previousLibrary);
        }
        if (connection != null) {
            connection.close();
        }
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
        connection.setAutoCommit(false);
        projectQuit("late-submission", "late", "08-12-2026", "hiv_positive");
        insertEvent("late-closure", "2027-01-03 09:00:01");
        connection.commit();
        connection.setAutoCommit(true);
        // Existing daily materialization can regenerate the affected early date and still be stale.
        tally(LEGACY_QUIT, "2026-12-08", 2);
        tally(LEGACY_HIV, "2026-12-08", 1);
        assertEquals(1, scalar("SELECT indicator_value FROM indicator_daily_tally"
                + " WHERE indicator_code = '" + LEGACY_QUIT + "' ORDER BY day DESC LIMIT 1"));

        JSONObject refreshed = report(DECEMBER);
        assertQuitCounts(refreshed, 2, 1);
        assertEquals(2, refreshed.getInt("prep-stop|pwid"));
        assertEquals(2, refreshed.getInt("prep-stop|total"));
        assertFalse(refreshed.has("minimum-package|total"));
        assertEquals(refreshed.toString(), report(DECEMBER).toString());
        JSONObject january = report(DECEMBER.plusMonths(1));
        assertQuitCounts(january, 1, 1);
        assertFalse(january.has("minimum-package|total"));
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

        connection.setAutoCommit(false);
        try {
            projectQuit("late-submission", "late", "08-12-2026", "hiv_positive");
        } finally {
            connection.rollback(); // Simulate a failed projection before retry.
            connection.setAutoCommit(true);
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
        tally(LEGACY_HIV, "2026-12-20", 12);
        sqlite.execSQL("INSERT INTO ec_prep_followup VALUES"
                + " ('initiated', 'late', '08-12-2026', 'initiated', NULL, 'new_client', 'tdf_ftc')");
        JSONObject december = report(DECEMBER);
        assertQuitCounts(december, 1, 0);
        assertEquals(0, december.optInt("stop-other" + PWID));
        assertEquals(1, december.optInt("prep-start" + PWID));
        assertEquals(1, december.optInt("oral-start" + PWID));
        assertEquals(0, december.optInt("prep-continuing" + PWID));
        assertEquals(0, report(DECEMBER.plusMonths(1)).optInt("prep-start" + PWID));
        assertEquals(12, scalar("SELECT indicator_value FROM indicator_daily_tally WHERE indicator_code = '" + LEGACY_HIV + "'"));
    }

    @Test
    public void existingV32CacheUsesCanonicalEnrollmentMonthOnReopenAndRefresh() throws Exception {
        seedUpgradeCase(false);
        assertEquals(List.of(1, 0, 0, 1), storedQueryCounts());
        assertReportKeepsSourceAndCache();
    }

    @Test
    public void populatedV31UpgradeRetainsOldRowsBeforeReportAndReadsCurrentEnrollmentMonth() throws Exception {
        seedUpgradeCase(true);
        assertEquals(List.of(0, 1, 0, 1), storedQueryCounts());
        List<String> before = persistedEvidence();

        mock(HfChwRepository.class, CALLS_REAL_METHODS).onUpgrade(sqlite, 31, 32);

        assertEquals(before, persistedEvidence());
        assertEquals(1, scalar("SELECT COUNT(*) FROM ec_kvp_register WHERE id = 'august-enrollment'"
                + " AND enrollment_date = '31-08-2026'"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM ec_kvp_register WHERE id = 'explicit-date'"
                + " AND enrollment_date = '15-07-2026'"));
        assertEquals(List.of(1, 0, 0, 1), storedQueryCounts());
        assertReportKeepsSourceAndCache();
    }

    @Test
    public void freshQuestionOneCountsDistinctNewClientsAndUsesMissingEnrollmentFallback() throws Exception {
        registerQuery(ENROLLMENT, enrollmentQuery);
        enroll("first", "31-08-2026", "new_visit");
        biomedical("repeated-submission", "first", "new_visit", null);
        enroll("second", "30-08-2026", "new_visit");
        enroll("transferred", "31-08-2026", "transfer_in");
        enroll("returning", "31-08-2026", "return");
        enroll("missing-date", null, "new_visit");
        enroll("empty-date", "", "new_visit");
        assertEquals(0, scalar("SELECT COUNT(*) FROM indicator_daily_tally WHERE indicator_code = '"
                + ENROLLMENT + "' AND day < '2026-10-01'"));

        JSONObject august = report(AUGUST);
        assertEquals(2, august.optInt("enrollment" + PWID));
        assertEquals(2, august.getInt("enrollment|total"));
        assertEquals(2, report(SEPTEMBER).optInt("enrollment" + PWID));
        tally(ENROLLMENT, "2026-08-31", 2);
        assertEquals(2, report(AUGUST).optInt("enrollment" + PWID));
    }

    private void seedUpgradeCase(boolean legacy) {
        registerQuery(ENROLLMENT, legacy ? enrollmentQuery.replace(
                "substr(COALESCE(NULLIF(ekr.enrollment_date, ''), ekbms.kvp_visit_date),",
                "substr(ekbms.kvp_visit_date,") : enrollmentQuery);
        registerQuery(STI, stiQuery);
        registerQuery(OTHER_SERVICE, "SELECT count(*) FROM ec_kvp_bio_medical_services");
        client("august-enrollment", "pwid");
        if (!legacy) {
            setEnrollmentDate("august-enrollment", "31-08-2026");
        }
        sqlite.execSQL("INSERT INTO event (id, eventDate, updatedAt, baseEntityId, eventType) VALUES ('enrollment-event', '2026-08-31T15:00:00.000Z',"
                + " '2026-08-31 15:00:00', 'august-enrollment', 'KVP Registration')");
        sqlite.execSQL("INSERT INTO event (id, eventDate, updatedAt, baseEntityId, eventType) VALUES ('biomedical-submission', '2026-09-03T09:00:00.000Z',"
                + " '2026-09-03 09:00:00', 'august-enrollment', 'KVP Bio Medical Service Visit')");
        sqlite.execSQL("INSERT INTO visit VALUES ('biomedical-visit', 'biomedical-submission', '2026-09-03')");
        biomedical("biomedical-submission", "august-enrollment", "new_visit", "negative");
        client("explicit-date", "pwid");
        setEnrollmentDate("explicit-date", "15-07-2026");
        sqlite.execSQL("INSERT INTO event (id, eventDate, updatedAt, baseEntityId, eventType) VALUES ('explicit-registration', '2026-08-31T15:01:00.000Z',"
                + " '2026-08-31 15:01:00', 'explicit-date', 'KVP Registration')");
        sqlite.execSQL("INSERT INTO ec_dhis2_report_history VALUES (?, ?)",
                new Object[]{"published-report", "{\"count\":7}"});
        for (String day : List.of("2026-09-01", "2026-09-03")) {
            tally(ENROLLMENT, day, 1);
            tally(STI, day, 1);
        }
        tally(OTHER_SERVICE, "2026-09-02", 9);
    }

    private void assertReportKeepsSourceAndCache() throws Exception {
        assertEquals(4, scalar("SELECT COUNT(*) FROM indicator_daily_tally WHERE day >= '2026-09-01'"
                + " AND day < '2026-10-01' AND indicator_code IN ('" + ENROLLMENT + "', '" + STI + "')"));
        assertEquals(0, scalar("SELECT COUNT(*) FROM indicator_daily_tally WHERE day >= '2026-08-01'"
                + " AND day < '2026-09-01'"));
        List<String> before = persistedEvidence();
        String register = snapshot("ec_kvp_register");
        String definitions = snapshot("indicator_queries");
        int changes = scalar("SELECT total_changes()");

        HfWebAppInterface viewer = new HfWebAppInterface(RuntimeEnvironment.getApplication(), KVP_REPORT);
        assertEquals(List.of(1, 0, 0, 1), viewerCounts(viewer));
        assertEquals(List.of(1, 0, 0, 1), viewerCounts(viewer));
        HfWebAppInterface reopened = new HfWebAppInterface(RuntimeEnvironment.getApplication(), KVP_REPORT);
        assertEquals(List.of(1, 0, 0, 1), viewerCounts(reopened));
        assertFalse(viewMonth(reopened, SEPTEMBER).has("minimum-package|total"));

        assertEquals(before, persistedEvidence());
        assertEquals(register, snapshot("ec_kvp_register"));
        assertEquals(definitions, snapshot("indicator_queries"));
        assertEquals(changes, scalar("SELECT total_changes()"));
    }

    private List<Integer> storedQueryCounts() {
        String q1 = registeredQuery(ENROLLMENT);
        String sti = registeredQuery(STI);
        return List.of(scalar(q1.replace("%s", AUGUST.toString())),
                scalar(q1.replace("%s", SEPTEMBER.toString())),
                scalar(sti.replace("%s", AUGUST.toString())),
                scalar(sti.replace("%s", SEPTEMBER.toString())));
    }

    private String registeredQuery(String code) {
        try (Cursor row = sqlite.rawQuery("SELECT indicator_query FROM indicator_queries WHERE indicator_code = ?",
                new String[]{code})) {
            row.moveToFirst();
            return row.getString(0);
        }
    }

    private static List<Integer> viewerCounts(HfWebAppInterface viewer) throws Exception {
        JSONObject august = viewMonth(viewer, AUGUST);
        JSONObject september = viewMonth(viewer, SEPTEMBER);
        return List.of(august.optInt("enrollment" + PWID), september.optInt("enrollment" + PWID),
                august.optInt("sti" + PWID), september.optInt("sti" + PWID));
    }

    private static JSONObject viewMonth(HfWebAppInterface viewer, LocalDate month) throws Exception {
        String previousPeriod = ReportUtils.getReportPeriod();
        String previousPrintJob = ReportUtils.getPrintJobName();
        try {
            ReportUtils.setReportPeriod(month.toString("MM-yyyy"));
            return new JSONObject(viewer.getData(KVP_MONTHLY_REPORT)).getJSONObject("nameValuePairs");
        } finally {
            ReportUtils.setReportPeriod(previousPeriod);
            ReportUtils.setPrintJobName(previousPrintJob);
        }
    }

    private List<String> persistedEvidence() {
        return List.of(snapshot("indicator_daily_tally"), snapshot("event"), snapshot("visit"),
                snapshot("ec_kvp_bio_medical_services"), snapshot("ec_dhis2_report_history"));
    }

    private String snapshot(String table) {
        try (Cursor rows = sqlite.rawQuery("SELECT * FROM " + table + " ORDER BY rowid", null)) {
            StringBuilder snapshot = new StringBuilder();
            while (rows.moveToNext()) {
                DatabaseUtils.dumpCurrentRow(rows, snapshot);
            }
            return snapshot.toString();
        }
    }

    private void registerQuery(String key, String query) {
        sqlite.execSQL("INSERT INTO indicator_queries (indicator_code, indicator_query) VALUES (?, ?)",
                new Object[]{key, query});
    }

    private void enroll(String client, String date, String status) {
        client(client, "pwid");
        setEnrollmentDate(client, date);
        biomedical(client + "-submission", client, status, null);
    }

    private void setEnrollmentDate(String client, String date) {
        sqlite.execSQL("UPDATE ec_kvp_register SET enrollment_date = ? WHERE id = ?", new Object[]{date, client});
    }

    private void biomedical(String submission, String client, String status, String sti) {
        sqlite.execSQL("INSERT INTO ec_kvp_bio_medical_services (base_entity_id, entity_id, kvp_visit_date, client_status, sti_screening) VALUES (?, ?, '03-09-2026', ?, ?)",
                new Object[]{submission, client, status, sti});
    }

    private void loadRegisteredQueries() throws Exception {
        try (InputStream asset = Files.newInputStream(Path.of("src/main/assets/config/kvp-monthly-report.yml"))) {
            Map<String, List<Map<String, String>>> config = new Yaml().load(asset);
            for (Map<String, String> indicator : config.get("indicators")) {
                String key = indicator.get("key");
                String query = indicator.get("indicatorQuery");
                if (ENROLLMENT.equals(key)) {
                    enrollmentQuery = query;
                }
                if (STI.equals(key)) {
                    stiQuery = query;
                }
                if (query.contains("ec_prep_followup")) {
                    registerQuery(key, query);
                }
            }
        }
        assertEquals(1220, scalar("SELECT COUNT(*) FROM indicator_queries"));
    }

    private void client(String client, String group) {
        sqlite.execSQL("INSERT INTO ec_family_member VALUES (?, date('now', '-27 years'), 'Male')", new Object[]{client});
        sqlite.execSQL("INSERT INTO ec_kvp_register (id, base_entity_id, client_group) VALUES (?, ?, ?)",
                new Object[]{client, client, group});
    }

    private void insertEvent(String id, String timestamp) {
        sqlite.execSQL("INSERT INTO event (id, eventDate, updatedAt) VALUES (?, '2026-12-08', ?)",
                new Object[]{id, timestamp});
    }

    @Test
    public void hivClosureCountsOnePostedClientInItsVisitMonth() throws Exception {
        client("first-positive", "pwid");
        sqlite.execSQL("INSERT INTO ec_prep_followup VALUES "
                + "('first-submission', 'first-positive', '30-12-2026', 'not_initiated', NULL, 'new_client', NULL)");
        insertEvent("pending-active-closure", "2027-01-03 09:00:00");

        // The existing ordinary quit and the first Screening positive do not feed 14b(i).
        assertQuitCounts(report(DECEMBER), 1, 0);
        projectQuit("pending-active-closure", "late", "31-12-2026", "[hiv_positive]");
        projectQuit("pending-active-closure", "late", "31-12-2026", "[hiv_positive]");
        projectQuit("same-active-client-copy", "late", "31-12-2026", "[hiv_positive]");
        assertQuitCounts(report(DECEMBER), 2, 1);
        assertQuitCounts(report(DECEMBER.plusMonths(1)), 1, 1); // Only its separate January client.
        assertQuitCounts(report(DECEMBER), 2, 1);
    }

    @Test
    public void distinctStopReasonsUseSavedCodesAndNeverUseSubstringMatches() throws Exception {
        projectQuit("same-visit", "late", "31-12-2026",
                "[hiv_positive, side_effect_or_allergy, poor_adherence, client_decision, others, not_at_risk]");
        projectQuit("same-client", "late", "31-12-2026", "hiv_positive");
        projectQuit("not-a-token", "baseline", "31-12-2026", "not_hiv_positive");
        JSONObject december = report(DECEMBER);
        assertEquals(2, december.getInt("prep-stop|total"));
        for (String reason : List.of("hiv", "side-effects", "adherence", "client-decision", "other", "no-risk")) {
            assertEquals(1, december.getInt("stop-" + reason + "|pwid"));
        }
    }

    @Test
    public void issue410JuneAttributesEachScreeningAndSupplyToItsOwnVisit() throws Exception {
        LocalDate june = new LocalDate(2027, 6, 1);
        bandClient("rose", "agyw", "Female", "21");
        bandClient("peter", "miners", "Male", "26");
        bandClient("judy", "fsw", "Female", "29");
        bandClient("bahati", "pwud", "Female", "34");
        String day = "15-06-2027";
        sqlite.execSQL("INSERT INTO ec_kvp_bio_medical_services (base_entity_id, entity_id, kvp_visit_date,"
                + " tested_hiv, hiv_status, tb_screening, sti_screening, hep_b_testing, hep_c_testing,"
                + " number_of_male_condoms_issued) VALUES"
                + " ('marp','rose','15-06-2027','yes','negative','not_presumptive','negative','yes','yes','4')");
        event("marp", "rose", "tested_hiv", "yes", "hiv_status", "negative", "hiv_test_date", day);
        prepProjection("oral", "peter", day, "continuing", "returning_client", "tdf_ftc");
        codedEvent("oral", "peter", "PrEP Follow-up Visit", null, "visit_type", "returning_client",
                "prep_hiv_testing", "tested_received_results", "prep_hiv_result", "negative", "prep_hiv_test_date", day,
                "should_initiate", "yes", "sti_rti_screening", "negative", "tested_hbv", "yes", "tested_hcv", "yes",
                "prep_status", "continuing", "prep_drug_offered", "tdf_ftc", "prep_days_supplied", "30",
                "prep_dispensing_date", day);
        projectQuit("choice", "judy", day, "client_decision");
        codedEvent("choice", "judy", "PrEP Follow-up Visit", null, "visit_type", "returning_client",
                "prep_hiv_testing", "tested_received_results", "prep_hiv_result", "negative", "prep_hiv_test_date", day,
                "should_initiate", "yes", "prep_status", "discontinued_quit");
        pickup("start-len", "bahati", "15-12-2026", "15-12-2026", "initiated", "len", null);
        // A corrected, processed HIV stop supersedes the first version of this six-month visit.
        pickup("old-len", "bahati", day, day, "continuing", "len", null);
        projectQuit("stop", "bahati", day, "hiv_positive");
        codedEvent("stop", "bahati", "PrEP Follow-up Visit", "old-len", "visit_type", "returning_client",
                "prep_hiv_testing", "tested_received_results", "prep_hiv_result", "positive", "prep_hiv_test_date", day,
                "prep_status", "discontinued_quit", "should_initiate", "yes", "tested_hcv", "yes");
        JSONObject rows = report(june);
        for (String key : List.of("prep-assessed|miners", "prep-assessed|fsw", "prep-assessed|pwud",
                "minimum-package|agyw", "prep-continuing|miners", "oral-continuing|miners", "stop-hiv|pwud",
                "stop-client-decision|fsw", "hiv-positive|pwud")) {
            assertEquals(key, 1, rows.optInt(key));
        }
        for (String key : List.of("prep-eligible|pwud", "hcv|pwud", "injectable-continuing|total",
                "injectable-return-six-months|total")) {
            assertEquals(key, 0, rows.optInt(key));
        }
        for (String key : List.of("sti", "hbv", "hcv", "prep-eligible", "prep-stop")) {
            assertEquals(key, 2, rows.optInt(key + "|total"));
        }
        assertEquals(3, rows.optInt("prep-assessed|total"));
        assertEquals(1, rows.optInt("prep-continuing|total"));
        assertEquals(4, rows.optInt("hiv-tested|total"));
        assertEquals(1, rows.optInt("hiv-positive|total"));
    }

    @Test
    public void issue410OnlyProcessedCurrentSubmissionsCountForEachIndicator() throws Exception {
        LocalDate june = new LocalDate(2027, 6, 1);
        pickup("unprocessed", "late", "02-06-2027", "02-06-2027", "continuing", "len", null);
        sqlite.execSQL("INSERT INTO visits VALUES ('draft', 'late', 'unprocessed', 'PrEP Follow-up Visit', 0, 0, '')");
        projectQuit("old-stop", "baseline", "04-06-2027", "client_decision");
        codedEvent("old-stop", "baseline", "PrEP Follow-up Visit", null,
                "visit_type", "returning_client", "prep_status", "discontinued_quit",
                "prep_hiv_testing", "tested_received_results", "prep_hiv_result", "positive",
                "prep_hiv_test_date", "04-06-2027");
        pickup("corrected", "baseline", "04-06-2027", "04-06-2027", "continuing", "tdf_ftc", "old-stop");
        JSONObject rows = report(june);
        assertEquals(1, rows.optInt("oral-continuing|total"));
        for (String key : List.of("injectable-continuing", "prep-stop", "stop-client-decision", "hiv-positive")) {
            assertEquals(key, 0, rows.optInt(key + "|total"));
        }
        sqlite.execSQL("UPDATE visits SET processed = 1 WHERE visit_id = 'draft'");
        assertEquals(1, report(june).getInt("injectable-continuing|total"));
    }

    @Test
    public void issue410SeparatePickupAndStopCountOnceEachDespitePendingCorrection() throws Exception {
        pickup("first", "late", "01-06-2027", "01-06-2027", "continuing", "tdf_ftc", null);
        pickup("pending-edit", "late", "01-06-2027", "01-06-2027", "continuing", "len", "first");
        sqlite.execSQL("INSERT INTO visits VALUES ('edit', 'late', 'pending-edit', 'PrEP Follow-up Visit', 0, 0, '')");
        projectQuit("stop-later", "late", "14-06-2027", "hiv_positive");
        JSONObject rows = report(new LocalDate(2027, 6, 1));
        for (String key : List.of("prep-continuing", "oral-continuing", "prep-stop", "stop-hiv")) {
            assertEquals(key, 1, rows.optInt(key + "|total"));
        }
        assertEquals(0, rows.optInt("injectable-continuing|total"));
    }

    @Test
    public void issue410OnlyProcessedMarpServicesContributeToThePackage() throws Exception {
        LocalDate june = new LocalDate(2027, 6, 1);
        bandClient("client", "agyw", "Female", "21");
        sqlite.execSQL("INSERT INTO ec_kvp_bio_medical_services (base_entity_id, entity_id, kvp_visit_date,"
                + " tested_hiv, hiv_status, sti_screening, hep_b_testing, hep_c_testing)"
                + " VALUES ('bio','client','15-06-2027','yes','negative','negative','yes','yes')");
        sqlite.execSQL("INSERT INTO ec_kvp_structural_services VALUES ('struct','client','15-06-2027','case_reported')");
        sqlite.execSQL("INSERT INTO ec_kvp_behavioral_services VALUES ('beh','client','1','15-06-2027')");
        sqlite.execSQL("INSERT INTO visits VALUES"
                + " ('1','client','bio','KVP Bio Medical Service Visit',0,0,''),"
                + " ('2','client','struct','KVP Structural Service Visit',0,0,''),"
                + " ('3','client','beh','KVP Behavioral Service Visit',0,0,'')");
        JSONObject drafts = report(june);
        for (String key : List.of("minimum-package", "sti", "hbv", "hcv")) {
            assertEquals(key, 0, drafts.optInt(key + "|total"));
        }
        sqlite.execSQL("UPDATE visits SET processed = 1 WHERE visit_id = '1'");
        JSONObject biomedical = report(june);
        for (String key : List.of("sti", "hbv", "hcv")) {
            assertEquals(key, 1, biomedical.optInt(key + "|agyw|KE|20-24"));
        }
        assertEquals(0, biomedical.optInt("minimum-package|total"));
        assertEquals(0, biomedical.optInt("gbv|total"));
        sqlite.execSQL("UPDATE visits SET processed = 1 WHERE visit_id = '2'");
        assertEquals(0, report(june).optInt("minimum-package|total"));
        sqlite.execSQL("UPDATE visits SET processed = 1 WHERE visit_id = '3'");
        assertEquals(1, report(june).optInt("minimum-package|total"));
    }

    @Test
    public void issue410LegacyOralRestartWithPositiveResultIsNotDispensing() throws Exception {
        for (String result : List.of("positive", "negative")) {
            bandClient(result, "miners", "Male", "34");
            prepProjection(result, result, "15-06-2027", "re_start", "returning_client", "tdf_ftc");
            codedEvent(result, result, "PrEP Follow-up Visit", null, "visit_type", "returning_client",
                    "prep_hiv_testing", "tested_received_results", "prep_hiv_result", result, "prep_status", "re_start",
                    "prep_drug_offered", "tdf_ftc", "prep_pills_number", "30");
        }
        JSONObject june = report(new LocalDate(2027, 6, 1));
        assertEquals(2, june.optInt("prep-assessed|total"));
        assertEquals(1, june.optInt("prep-continuing|total"));
        assertEquals(1, june.optInt("oral-continuing|total"));
    }

    @Test
    public void issue410ProcessedReturningScreeningsAndNoSupply() throws Exception {
        for (String id : List.of("late", "baseline", "january")) {
            String state = "late".equals(id) ? "continuing" : "discontinued_quit";
            prepProjection(id, id, "15-06-2027", state, "returning_client", "late".equals(id) ? "tdf_ftc" : "len");
            boolean positive = "baseline".equals(id);
            codedEvent(id, id, "PrEP Follow-up Visit", null, "visit_type", "returning_client",
                    "prep_hiv_testing", "tested_received_results", "prep_hiv_result", positive ? "positive" : "negative",
                    "should_initiate", positive ? "no" : "yes", "sti_rti_screening", "negative",
                    "tested_hbv", "yes", "tested_hcv", "yes", "prep_status", state,
                    "prep_drug_offered", "tdf_ftc", "prep_days_supplied", "30", "prep_dispensing_date", "15-06-2027");
        }
        pickup("no-supply", "different-group", "15-06-2027", null, "continuing", "len", null);
        sqlite.execSQL("INSERT INTO ec_kvp_bio_medical_services (base_entity_id, entity_id, kvp_visit_date,"
                + " tested_hiv, hiv_status, tb_screening, sti_screening, hep_b_testing) VALUES"
                + " ('same','late','15-06-2027','yes','negative','not_presumptive','negative','yes'),"
                + " ('other','january','15-06-2027','yes','negative','not_presumptive',NULL,NULL)");
        JSONObject june = report(new LocalDate(2027, 6, 1));
        assertEquals(3, june.optInt("prep-assessed|total"));
        assertEquals(2, june.optInt("prep-eligible|total"));
        for (String key : List.of("minimum-package", "sti", "hbv", "hcv")) {
            assertEquals(key, 2, june.optInt(key + "|total"));
        }
        assertEquals(1, june.optInt("prep-continuing|total"));
        assertEquals(1, june.optInt("oral-continuing|total"));
        assertEquals(0, june.optInt("injectable-continuing|total"));
    }

    @Test
    public void continuingExcludesMonthlyStartsAndUsesSeparateRouteCodes() throws Exception {
        sqlite.execSQL("INSERT INTO ec_prep_followup VALUES"
                + " ('oral-start', 'late', '01-12-2026', 'initiated', NULL, 'new_client', 'tdf_ftc'),"
                + " ('oral-later', 'late', '31-12-2026', 'continuing', NULL, 'returning_client', 'tdf_ftc'),"
                + " ('injection', 'baseline', '31-12-2026', 'continuing', NULL, 'returning_client', 'injectable'),"
                + " ('offered-only', 'january', '31-12-2026', 'not_initiated', NULL, 'returning_client', 'len')");
        codedEvent("injection", "baseline", "PrEP Follow-up Visit", null, "visit_type", "returning_client",
                "prep_status", "continuing", "prep_drug_offered", "injectable", "prep_days_supplied", "180",
                "prep_dispensing_date", "31-12-2026");
        JSONObject december = report(DECEMBER);
        assertEquals(1, december.getInt("oral-start|total"));
        assertEquals(1, december.getInt("injectable-continuing|total"));
        assertEquals(1, december.getInt("prep-continuing|total"));
        assertFalse(december.has("oral-continuing|total"));
        assertFalse(december.has("oral-return-six-months|total"));
        assertFalse(december.has("injectable-return-six-months|total"));
        assertFalse(december.has("oral-to-injectable|total"));
        assertFalse(december.has("injectable-to-oral|total"));
    }

    @Test
    public void validBandsAndPregnancySubtotalsUseExactServiceDayEvidence() throws Exception {
        bandClient("wh", "fsw", "Female", "50");
        bandClient("wrong-sex", "fsw", "Male", "50");
        bandClient("young-injector", "pwid", "Male", "9");
        bandClient("girl", "agyw", "Female", "24");
        bandClient("older", "agyw", "Female", "25");
        bandClient("miner", "miners", "Male", "15");
        bandClient("too-young", "miners", "Male", "14");
        bandClient("pregnancy", "pregnant_breastfeeding_high_risk", "Female", "20");
        bandClient("unknown", "pregnant_breastfeeding_high_risk", "Female", "20");
        for (String client : List.of("wh", "wrong-sex", "young-injector", "girl", "older", "miner",
                "too-young", "pregnancy", "unknown")) {
            decemberBiomedical(client + "-start", client, "01-12-2026");
        }
        decemberBiomedical("pregnancy-later", "pregnancy", "31-12-2026");
        event("pregnancy-start", "pregnancy", "pregnancy_breastfeeding_status", "pregnant");
        event("pregnancy-later", "pregnancy", "pregnancy_breastfeeding_status", "breastfeeding");
        event("retired", "unknown", "pregnancy_breastfeeding_status", "breastfeeding");
        JSONObject december = report(DECEMBER);
        assertEquals(1, december.getInt("hbv|fsw|KE|>=50"));
        assertEquals(1, december.getInt("hbv|pwid|ME|<10"));
        assertEquals(1, december.getInt("hbv|agyw|KE|20-24"));
        assertEquals(1, december.getInt("hbv|miners|ME|15-19"));
        assertEquals(1, december.getInt("hbv|pregnant"));
        assertEquals(1, december.getInt("hbv|breastfeeding"));
        assertEquals(1, december.getInt("hbv|pregnancy-unknown"));
        assertEquals(6, december.getInt("hbv|total")); // Pregnancy counted once across two encounters.
        assertEquals(21, december.getInt("male-condoms|total")); // Three pieces per qualifying encounter.
        assertFalse(december.has("hbv|fsw|ME|>=50"));
        assertFalse(december.has("hbv|agyw|KE|25-29"));
        assertFalse(december.has("hbv|miners|ME|10-14"));
        assertFalse(report(DECEMBER.plusMonths(1)).has("hbv|total"));
    }

    @Test
    public void hivRequiresADocumentedTestAndReceivedResultOnACurrentSubmission() throws Exception {
        decemberBiomedical("actual", "late", "31-12-2026");
        event("actual", "late", "hiv_status", "positive", "tested_hiv", "yes",
                "hiv_test_date", "30-12-2026");
        event("retired", "baseline", "hiv_status", "positive", "tested_hiv", "yes",
                "hiv_test_date", "30-12-2026");
        decemberBiomedical("known", "baseline", "31-12-2026");
        event("known", "baseline", "hiv_status", "known_positive", "tested_hiv", "yes",
                "hiv_test_date", "30-12-2026");
        decemberBiomedical("prior-period", "january", "31-12-2026");
        event("prior-period", "january", "hiv_status", "negative", "tested_hiv", "yes",
                "hiv_test_date", "30-11-2026");
        JSONObject december = report(DECEMBER);
        assertEquals(1, december.getInt("hiv-tested|total"));
        assertEquals(1, december.getInt("hiv-positive|total"));
        assertFalse(december.has("ctc-enrollment|total"));
        assertFalse(december.has("art-initiation|total"));
    }

    @Test
    public void minimumPackageRequiresHtsAndFourSameDayServices() throws Exception {
        bandClient("miner", "miners", "Female", "25");
        bandClient("missing-companion", "fisherfolk", "Male", "25");
        decemberBiomedical("miner-first", "miner", "01-12-2026");
        decemberBiomedical("miner-second", "miner", "31-12-2026");
        decemberBiomedical("without-other", "missing-companion", "31-12-2026");
        sqlite.execSQL("UPDATE ec_kvp_bio_medical_services SET tb_screening = 'not_presumptive', kits_distributed = 'yes'");
        sqlite.execSQL("INSERT INTO ec_kvp_behavioral_services (entity_id, iec_sbcc_materials, kvp_visit_date) VALUES"
                + " ('miner','4','31-12-2026'),('missing-companion','4','30-12-2026')");
        bandClient("no-test", "miners", "Female", "25");
        decemberBiomedical("no-test", "no-test", "31-12-2026");
        sqlite.execSQL("UPDATE ec_kvp_bio_medical_services SET mat_provided = 'yes', pep_provision = 'provided'"
                + " WHERE entity_id = 'no-test'");
        JSONObject december = report(DECEMBER);
        assertEquals(1, december.getInt("minimum-package|miners|KE|25-29"));
        assertEquals(1, december.getInt("minimum-package|total"));
        assertFalse(december.has("minimum-package|fisherfolk"));
        assertFalse(report(DECEMBER.minusMonths(1)).has("minimum-package|total"));
    }

    @Test
    public void countsCompletedScreeningsAndRequiresEvidenceForEligibility() throws Exception {
        screening("injectable", "late", 1, "ELIGIBLE", "negative", "new_client", "45");
        screening("ineligible", "baseline", 1, "INELIGIBLE", "negative", "new_client", "90");
        screening("draft", "january", 0, "ELIGIBLE", "negative", "new_client", "90");
        screening("returning", "different-group", 1, "ELIGIBLE", "negative", "returning_client", "90");
        client("markerless", "pwid");
        screening("without-outcome", "markerless", 1, null, "negative", "new_client", "90");
        client("hiv-positive-first", "pwid");
        screening("positive-terminal", "hiv-positive-first", 1, null, "positive", "new_client", "90");
        JSONObject december = report(DECEMBER);
        assertEquals(5, december.getInt("prep-assessed|total"));
        assertEquals(2, december.getInt("prep-eligible|total"));
        assertFalse(report(DECEMBER.plusMonths(1)).has("prep-assessed|total"));
    }

    @Test
    public void approvedReturnsRequireActualMethodSpecificPickupInTheCalendarWindow() throws Exception {
        for (String id : List.of("oral", "injection", "no-return", "scheduled", "other-method")) client(id, "pwid");
        pickup("oral-start", "oral", "31-01-2026", "31-01-2026", "initiated", "tdf_ftc", null);
        pickup("oral-month-one", "oral", "02-03-2026", "28-02-2026", "continuing", "tdf_ftc", null);
        pickup("oral-july-second", "oral", "25-07-2026", "25-07-2026", "continuing", "tdf_ftc", null);
        pickup("oral-july-first", "oral", "05-07-2026", "05-07-2026", "continuing", "tdf_ftc", null);
        pickup("len-start", "injection", "08-01-2026", "08-01-2026", "initiated", "injectable", null);
        pickup("len-month-six", "injection", "08-07-2026", "08-07-2026", "continuing", "len", null);
        pickup("no-return-start", "no-return", "08-01-2026", "08-01-2026", "initiated", "tdf_ftc", null);
        pickup("scheduled-start", "scheduled", "08-01-2026", "08-01-2026", "initiated", "tdf_ftc", null);
        pickup("scheduled-only", "scheduled", "09-07-2026", null, "continuing", "tdf_ftc", null);
        pickup("other-start", "other-method", "08-01-2026", "08-01-2026", "initiated", "tdf_ftc", null);
        pickup("other-return", "other-method", "08-07-2026", "08-07-2026", "continuing", "len", null);
        assertEquals(1, report(new LocalDate(2026, 2, 1)).getInt("oral-return-one-month|total"));
        assertFalse(report(new LocalDate(2026, 3, 1)).has("oral-return-one-month|total"));
        JSONObject july = report(new LocalDate(2026, 7, 1));
        assertEquals(1, july.getInt("oral-return-six-months|total"));
        assertEquals(1, july.getInt("injectable-return-six-months|total"));
    }

    @Test
    public void lateLenRestartCountsSeparatelyFromContinuing() throws Exception {
        client("late-len", "pwid");
        pickup("restart-len", "late-len", "30-06-2027", "30-06-2027", "re_start", "len", null);
        sqlite.execSQL("UPDATE event SET json = json_set(json, '$.details.kituoniPrepLateLenRestart', 'yes')"
                + " WHERE formSubmissionId = 'restart-len'");
        JSONObject june = report(new LocalDate(2027, 6, 1));
        assertEquals(1, june.getInt("prep-len-restart|total"));
        assertFalse(june.has("prep-continuing|total"));
        assertFalse(june.has("injectable-continuing|total"));
    }

    @Test
    public void approvedRestartsCountAsContinuingAndResetTheReturnAcrossYears() throws Exception {
        client("restarted", "pwid");
        client("restart-without-supply", "pwid");
        pickup("start", "restarted", "30-06-2026", "30-06-2026", "initiated", "tdf_ftc", null);
        projectQuit("quit", "restarted", "25-11-2026", "client_decision");
        pickup("restart", "restarted", "29-12-2026", "29-12-2026", "re_start", "tdf_ftc", null);
        pickup("no-medicine", "restart-without-supply", "29-12-2026", null, "re_start", "len", null);
        pickup("january-pickup", "restarted", "31-01-2027", "31-01-2027", "continuing", "tdf_ftc", null);
        JSONObject december = report(DECEMBER);
        assertEquals(1, december.getInt("prep-continuing|total"));
        assertEquals(1, december.getInt("oral-continuing|total"));
        assertFalse(december.has("injectable-continuing|total"));
        assertFalse(december.has("oral-return-six-months|total"));
        assertEquals(1, report(DECEMBER.plusMonths(1)).getInt("oral-return-one-month|total"));
    }

    @Test
    public void approvedSwitchesUseConfirmedConsecutivePickupsAndIgnoreCorrectionsAndRestarts() throws Exception {
        for (String id : List.of("forward", "reverse", "corrected", "restart-only", "missing-pickup")) client(id, "pwid");
        pickup("f1", "forward", "11-11-2026", "11-11-2026", "initiated", "tdf_ftc", null);
        pickup("f2", "forward", "11-12-2026", "11-12-2026", "continuing", "len", null);
        pickup("r1", "reverse", "11-11-2026", "11-11-2026", "initiated", "injectable", null);
        pickup("r2", "reverse", "11-12-2026", "11-12-2026", "continuing", "tdf_ftc", null);
        pickup("c1", "corrected", "12-11-2026", "12-11-2026", "initiated", "tdf_ftc", null);
        pickup("c2", "corrected", "12-12-2026", "12-12-2026", "continuing", "len", null);
        pickup("c2-revised", "corrected", "12-12-2026", "12-12-2026", "continuing", "tdf_ftc", "c2");
        pickup("q1", "restart-only", "13-11-2026", "13-11-2026", "initiated", "tdf_ftc", null);
        projectQuit("q2", "restart-only", "14-11-2026", "client_decision");
        pickup("q3", "restart-only", "13-12-2026", "13-12-2026", "re_start", "len", null);
        pickup("m1", "missing-pickup", "13-11-2026", "13-11-2026", "initiated", "tdf_ftc", null);
        pickup("m2", "missing-pickup", "14-12-2026", null, "continuing", "len", null);
        JSONObject december = report(DECEMBER);
        assertEquals(1, december.getInt("oral-to-injectable|total"));
        assertEquals(1, december.getInt("injectable-to-oral|total"));
    }

    @Test
    public void approvedConfirmationsUseIndependentFirstDatesAndExcludeBareIds() throws Exception {
        decemberBiomedical("first-ctc", "baseline", "30-11-2026");
        decemberBiomedical("first-art", "baseline", "31-12-2026");
        decemberBiomedical("again", "baseline", "02-01-2027");
        sqlite.execSQL("UPDATE ec_kvp_bio_medical_services SET ctc_services = 'enrolled_but_not_on_arv'"
                + " WHERE base_entity_id = 'first-ctc'");
        sqlite.execSQL("UPDATE ec_kvp_bio_medical_services SET ctc_services = 'enrolled_and_on_arv'"
                + " WHERE base_entity_id IN ('first-art','again')");
        decemberBiomedical("bare-id", "late", "15-12-2026");
        event("bare-id", "late", "ctc_number", "synthetic");
        prepProjection("prep-ctc", "different-group", "15-12-2026", "not_initiated", "new_client", null);
        codedEvent("prep-ctc", "different-group", "PrEP Follow-up Visit", null,
                "visit_type", "new_client", "prep_ctc_enrolled", "yes");
        assertEquals(1, report(DECEMBER.minusMonths(1)).getInt("ctc-enrollment|total"));
        JSONObject december = report(DECEMBER);
        assertEquals(1, december.getInt("ctc-enrollment|pwud"));
        assertEquals(1, december.getInt("ctc-enrollment|total"));
        assertEquals(1, december.getInt("art-initiation|pwid"));
        assertFalse(report(DECEMBER.plusMonths(1)).has("art-initiation|total"));
    }

    private void screening(String submission, String client, int processed, String disposition, String hiv,
                           String type, String clearance) throws Exception {
        prepProjection(submission, client, "12-12-2026", "not_initiated", type, null);
        codedEvent(submission, client, "PrEP Follow-up Visit", null, "visit_type", type,
                "prep_hiv_testing", "tested_received_results", "prep_hiv_result", hiv, "crcl", clearance);
        sqlite.execSQL("INSERT INTO visits VALUES (?, ?, ?, 'PrEP Follow-up Visit', ?, ?, '')",
                new Object[]{submission, client, submission, DECEMBER.withDayOfMonth(12).toDate().getTime(), processed});
        if (disposition != null) {
            sqlite.execSQL("INSERT INTO visit_details VALUES (?, 'client_weight', 'prep_initial_screening_disposition', ?)",
                    new Object[]{submission, new JSONObject().put("outcome", disposition).toString()});
        }
    }

    private void pickup(String submission, String client, String visitDay, String actualPickup, String status,
                        String medicine, String replaces) throws Exception {
        String type = "initiated".equals(status) ? "new_client" : "returning_client";
        prepProjection(submission, client, visitDay, status, type, medicine);
        if (actualPickup == null) {
            codedEvent(submission, client, "PrEP Follow-up Visit", replaces, "visit_type", type, "prep_status", status,
                    "prep_drug_offered", medicine, "next_visit_date", visitDay);
        } else {
            codedEvent(submission, client, "PrEP Follow-up Visit", replaces, "visit_type", type, "prep_status", status,
                    "prep_drug_offered", medicine, "prep_dispensing_date", actualPickup, "prep_days_supplied", "30");
        }
    }

    private void prepProjection(String submission, String client, String day, String status, String type, String drug) {
        sqlite.execSQL("INSERT INTO ec_prep_followup VALUES (?, ?, ?, ?, NULL, ?, ?)",
                new Object[]{submission, client, day, status, type, drug});
    }

    private void codedEvent(String submission, String client, String type, String replaces, String... pairs)
            throws Exception {
        JSONArray observations = new JSONArray();
        for (int index = 0; index < pairs.length; index += 2) {
            String field = pairs[index];
            observations.put(new JSONObject().put("formSubmissionField", field).put("fieldCode", field)
                    .put("fieldType", "concept").put("values", new JSONArray().put(pairs[index + 1])));
        }
        JSONObject json = new JSONObject().put("eventType", type).put("baseEntityId", client)
                .put("formSubmissionId", submission).put("obs", observations);
        if (replaces != null) {
            json.put("details", new JSONObject().put("kituoniPrepSupersededSubmissions",
                    new JSONArray().put(replaces).toString()));
        }
        sqlite.execSQL("INSERT INTO event VALUES (?, '2027-01-03T09:00:00Z', NULL, ?, ?, ?, ?)",
                new Object[]{submission, client, type, submission, json.toString()});
    }

    private void bandClient(String client, String group, String sex, String age) {
        client(client, group);
        sqlite.execSQL("UPDATE ec_family_member SET dob = date('now', ?), gender = ? WHERE base_entity_id = ?",
                new Object[]{"-" + age + " years", sex, client});
    }

    private void decemberBiomedical(String submission, String client, String day) {
        sqlite.execSQL("INSERT INTO ec_kvp_bio_medical_services"
                        + " (base_entity_id, entity_id, kvp_visit_date, hep_b_testing, number_of_male_condoms_issued)"
                        + " VALUES (?, ?, ?, 'yes', '3')",
                new Object[]{submission, client, day});
    }

    private void event(String submission, String client, String... pairs) throws Exception {
        JSONArray observations = new JSONArray();
        for (int index = 0; index < pairs.length; index += 2) {
            observations.put(new JSONObject().put("formSubmissionField", pairs[index])
                    .put("values", new JSONArray().put(pairs[index + 1])));
        }
        String type = "KVP Bio Medical Service Visit";
        JSONObject json = new JSONObject().put("eventType", type).put("baseEntityId", client)
                .put("formSubmissionId", submission).put("obs", observations);
        // An event arriving in January must still use the retained Biomedical service date.
        sqlite.execSQL("INSERT INTO event VALUES (?, '2027-01-03T09:00:00Z', NULL, ?, ?, ?, ?)",
                new Object[]{submission, client, type, submission, json.toString()});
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
        return new KvpMonthlyReportObject(month.toDate(), RuntimeEnvironment.getApplication()).getIndicatorData();
    }

    private static void assertQuitCounts(JSONObject report, int overall, int hiv) throws Exception {
        assertEquals(overall, report.optInt(QUIT));
        assertEquals(hiv, report.optInt(HIV));
        for (String reason : List.of("side-effects", "adherence", "client-decision", "other", "no-risk")) {
            assertEquals(0, report.optInt("stop-" + reason + PWID));
        }
    }

    @Implements(value = SQLiteDatabase.class, isInAndroidSdk = false)
    public static class HostCipher {
        private Connection connection;

        @Implementation
        protected void execSQL(String sql) {
            execSQL(sql, null);
        }

        @Implementation
        protected void execSQL(String sql, Object[] bindings) {
            try (PreparedStatement statement = prepare(sql, bindings)) {
                statement.execute();
            } catch (SQLException error) {
                throw new SQLiteException(error.getMessage(), error);
            }
        }

        @Implementation
        protected Cursor rawQuery(String sql, String[] bindings) {
            try (PreparedStatement statement = prepare(sql, bindings); ResultSet rows = statement.executeQuery()) {
                String[] names = new String[rows.getMetaData().getColumnCount()];
                for (int column = 0; column < names.length; column++) {
                    names[column] = rows.getMetaData().getColumnLabel(column + 1);
                }
                MatrixCursor cursor = new MatrixCursor(names);
                while (rows.next()) {
                    Object[] values = new Object[names.length];
                    for (int column = 0; column < values.length; column++) {
                        values[column] = rows.getObject(column + 1);
                    }
                    cursor.addRow(values);
                }
                return cursor;
            } catch (SQLException error) {
                throw new SQLiteException(error.getMessage(), error);
            }
        }

        private PreparedStatement prepare(String sql, Object[] bindings) throws SQLException {
            PreparedStatement statement = connection.prepareStatement(sql);
            if (bindings != null) {
                for (int i = 0; i < bindings.length; i++) {
                    statement.setObject(i + 1, bindings[i]);
                }
            }
            return statement;
        }
    }
}
