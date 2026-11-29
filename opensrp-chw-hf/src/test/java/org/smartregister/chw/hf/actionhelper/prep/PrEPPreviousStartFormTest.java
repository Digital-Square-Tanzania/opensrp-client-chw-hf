package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreviousStart.ALTERNATE_STATUS;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreviousStart.DISCONTINUED_QUIT;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreviousStart.NEW_CLIENT;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreviousStart.PRIMARY_STATUS;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreviousStart.RETURNING_CLIENT;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreviousStart.STATUS;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreviousStart.VISITED_ANOTHER_FACILITY;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.kvp.util.Constants.TABLES.PrEP_FOLLOWUP;
import static org.smartregister.chw.kvp.repository.VisitRepository.PrEPVisitWrite.SAVE_DRAFT;
import static org.smartregister.chw.kvp.repository.VisitRepository.PrEPVisitWrite.SUBMIT;

import android.app.Application;
import android.content.ContentValues;
import android.database.Cursor;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;

import com.vijay.jsonwizard.R;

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
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.chw.hf.dao.HfKvpDao;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.dao.KvpDao;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.repository.VisitRepository.PrEPVisitWrite;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.chw.kvp.util.PrEPVisitsUtil;
import org.smartregister.chw.kvp.util.VisitUtils;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28, shadows = {
        PrEPPreviousStartFormTest.TestCipher.class, PrEPPreviousStartFormTest.ProjectedStatus.class,
        PrEPPreviousStartFormTest.MemberLookup.class})
public class PrEPPreviousStartFormTest {
    private static final String CLIENT = "synthetic-client";
    private static final String OTHER_CLIENT = "synthetic-other-client";
    private static final String START_DATE = "prep_initiation_date";
    private static final List<String> FOLLOW_UP = List.of("continuing", "re_start", DISCONTINUED_QUIT);
    private static final List<String> FIRST = List.of("initiated", "not_initiated");
    private static final List<String> FALLBACK = List.of("re_start");
    private static final List<String> LOCALES = List.of("en", "sw");

    private final LocalDate today = LocalDate.now();
    private android.database.sqlite.SQLiteDatabase sqlite;
    private VisitRepository visits;
    private VisitDetailsRepository details;
    private KvpLibrary originalLibrary;

    @Before
    public void setUp() {
        sqlite = android.database.sqlite.SQLiteDatabase.create(null);
        SQLiteDatabase database = ReflectionHelpers.callConstructor(SQLiteDatabase.class, from(String.class, ":memory:"),
                from(byte[].class, new byte[0]), from(int.class, 0), from(SQLiteDatabase.CursorFactory.class, null),
                from(DatabaseErrorHandler.class, null), from(SQLiteDatabaseHook.class, null));
        ((TestCipher) Shadow.extract(database)).sqlite = sqlite;
        VisitRepository.createTable(database);
        sqlite.execSQL(VisitRepository.ADD_VISIT_GROUP_COLUMN);
        VisitDetailsRepository.createTable(database);
        visits = new VisitRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return database; }
            @Override public SQLiteDatabase getWritableDatabase() { return database; }
        };
        details = new VisitDetailsRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return database; }
        };
        originalLibrary = ReflectionHelpers.getStaticField(KvpLibrary.class, "instance");
        ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", null);
        KvpLibrary.init(null, null, 67, 32);
        ReflectionHelpers.setField(KvpLibrary.getInstance(), "visitRepository", visits);
        ProjectedStatus.answer = DISCONTINUED_QUIT;
    }

    @After
    public void tearDown() {
        ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", originalLibrary);
        sqlite.close();
    }

    @Test
    public void submittedScreeningAfterStartKeepsAllReturningChoicesInEnglish() throws Exception {
        corroboratedStart("en", false);
    }

    @Test
    public void submittedScreeningAfterStartKeepsAllReturningChoicesInKiswahili() throws Exception {
        corroboratedStart("sw", false);
    }

    @Test
    public void submittedScreeningAfterLocalQuitKeepsAllReturningChoicesAndEarlierHistoryInEnglish() throws Exception {
        corroboratedStart("en", true);
    }

    @Test
    public void submittedScreeningAfterLocalQuitKeepsAllReturningChoicesAndEarlierHistoryInKiswahili() throws Exception {
        corroboratedStart("sw", true);
    }

    private void corroboratedStart(String language, boolean withQuit) throws Exception {
        Visit start = save("start", CLIENT, RETURNING_CLIENT, -3, SUBMIT,
                STATUS, "continuing", PRIMARY_STATUS, "continuing", START_DATE, "01-11-2025");
        Visit quit = withQuit ? save("quit", CLIENT, RETURNING_CLIENT, -2, SUBMIT,
                STATUS, DISCONTINUED_QUIT, PRIMARY_STATUS, DISCONTINUED_QUIT, "reasons_stopping_prep", "not_at_risk") : null;
        Visit screening = save("screening-only", CLIENT, RETURNING_CLIENT, -1, SUBMIT,
                "should_initiate", "no", "prep_hiv_testing", "tested_received_results", "prep_hiv_result", "negative");
        Visit current = save("eligible", CLIENT, RETURNING_CLIENT, 0, SAVE_DRAFT,
                "should_initiate", "yes", "prep_hiv_result", "negative");
        assertPicker(language, current, RETURNING_CLIENT, false, PRIMARY_STATUS, FOLLOW_UP, null);
        assertHistory(start, "continuing");
        assertEquals("2025-11-01", groupedDetails(start).get(START_DATE).get(0).getDetails());
        assertPicker(language, start, RETURNING_CLIENT, true, PRIMARY_STATUS, FOLLOW_UP, "continuing");
        if (quit != null) {
            assertHistory(quit, DISCONTINUED_QUIT);
            assertPicker(language, quit, RETURNING_CLIENT, true, PRIMARY_STATUS, FOLLOW_UP, DISCONTINUED_QUIT);
        }
        assertFalse(visits.isPrEPVisitDraft(screening.getVisitId()));
        assertNull(groupedDetails(screening).get(STATUS));
        assertFalse(PrEPVisitsUtil.checkIfShouldRemainToPrEP(new JSONObject(screening.getJson()).getJSONArray("obs")));
    }

    @Test
    public void priorQuitAndScreeningCannotProveAStartWithoutEarlierStartEvidence() throws Exception {
        save("quit", CLIENT, RETURNING_CLIENT, -2, SUBMIT,
                STATUS, DISCONTINUED_QUIT, PRIMARY_STATUS, DISCONTINUED_QUIT);
        save("screening", CLIENT, RETURNING_CLIENT, -1, SUBMIT, "should_initiate", "no");
        Visit current = save("eligible", CLIENT, RETURNING_CLIENT, 0, SAVE_DRAFT);
        for (String language : LOCALES) {
            assertPicker(language, current, RETURNING_CLIENT, false, ALTERNATE_STATUS, FALLBACK, null);
        }
    }

    @Test
    public void retainsExplicitFirstDecisionAndDifferentFacilityControls() throws Exception {
        save("no-init", CLIENT, NEW_CLIENT, -2, SUBMIT, STATUS, "not_initiated", PRIMARY_STATUS, "not_initiated");
        Visit current = save("returning", CLIENT, RETURNING_CLIENT, 0, SAVE_DRAFT);
        Visit unrelatedStart = save("start-other", OTHER_CLIENT, RETURNING_CLIENT, -3, SUBMIT,
                STATUS, "re_start", PRIMARY_STATUS, "re_start");
        Visit different = save("different", OTHER_CLIENT, VISITED_ANOTHER_FACILITY, 0, SAVE_DRAFT);
        for (String language : LOCALES) {
            assertPicker(language, current, RETURNING_CLIENT, false, PRIMARY_STATUS, FIRST, null);
            assertPicker(language, different, VISITED_ANOTHER_FACILITY, false, PRIMARY_STATUS, List.of("continuing"), null);
        }
        assertHistory(unrelatedStart, "re_start");
    }

    @Test
    public void leavesFirstLocalTransferAndUncorroboratedReturningOnExistingPickers() throws Exception {
        ProjectedStatus.answer = "";
        Visit transfer = save("transfer", CLIENT, "transfer_in", 0, SAVE_DRAFT);
        for (String language : LOCALES) {
            assertPicker(language, transfer, "transfer_in", false, PRIMARY_STATUS, List.of("continuing", "re_start"), null);
        }
        ProjectedStatus.answer = DISCONTINUED_QUIT;
        save("draft-start", OTHER_CLIENT, RETURNING_CLIENT, -3, SAVE_DRAFT,
                STATUS, "continuing", PRIMARY_STATUS, "continuing");
        save("screening", OTHER_CLIENT, RETURNING_CLIENT, -2, SUBMIT, "should_initiate", "no");
        Visit ordinary = save("other-return", OTHER_CLIENT, RETURNING_CLIENT, 0, SAVE_DRAFT);
        for (String language : LOCALES) {
            assertPicker(language, ordinary, RETURNING_CLIENT, false, ALTERNATE_STATUS, FALLBACK, null);
        }
    }

    @Test
    public void missingOrConflictingScreeningAndMixedHistoryKeepFallback() throws Exception {
        save("start", CLIENT, RETURNING_CLIENT, -3, SUBMIT, STATUS, "initiated", PRIMARY_STATUS, "initiated");
        save("unknown", CLIENT, RETURNING_CLIENT, -1, SUBMIT, "should_initiate", "no", "should_initiate", "yes");
        Visit current = save("eligible", CLIENT, RETURNING_CLIENT, 0, SAVE_DRAFT);
        save("first", OTHER_CLIENT, NEW_CLIENT, -3, SUBMIT, STATUS, "not_initiated", PRIMARY_STATUS, "not_initiated");
        save("other-screening", OTHER_CLIENT, RETURNING_CLIENT, -2, SUBMIT, "should_initiate", "no");
        Visit other = save("other-eligible", OTHER_CLIENT, RETURNING_CLIENT, 0, SAVE_DRAFT);
        for (String language : LOCALES) {
            assertPicker(language, current, RETURNING_CLIENT, false, ALTERNATE_STATUS, FALLBACK, null);
            assertPicker(language, other, RETURNING_CLIENT, false, ALTERNATE_STATUS, FALLBACK, null);
        }
    }

    @Test
    public void wrongClientAndDuplicateServiceDayCannotCorroborateStart() throws Exception {
        Visit foreignStart = save("foreign", OTHER_CLIENT, RETURNING_CLIENT, -3, SUBMIT,
                STATUS, "re_start", PRIMARY_STATUS, "re_start");
        // Model a corrupt row whose encoded event still belongs to the other client.
        sqlite.execSQL("UPDATE visits SET base_entity_id = ? WHERE visit_id = ?",
                new String[]{CLIENT, foreignStart.getVisitId()});
        save("screening", CLIENT, RETURNING_CLIENT, -1, SUBMIT, "should_initiate", "no");
        Visit current = save("eligible", CLIENT, RETURNING_CLIENT, 0, SAVE_DRAFT);

        save("start", OTHER_CLIENT, RETURNING_CLIENT, -3, SUBMIT, STATUS, "initiated", PRIMARY_STATUS, "initiated");
        Visit screening = save("one", OTHER_CLIENT, RETURNING_CLIENT, -2, SUBMIT, "should_initiate", "no");
        Visit duplicate = save("two", OTHER_CLIENT, RETURNING_CLIENT, -1, SUBMIT, "should_initiate", "no");
        sqlite.execSQL("UPDATE prep_visit_state SET saved_at = ? WHERE visit_id = ?",
                new Object[]{screening.getDate().getTime(), duplicate.getVisitId()});
        Visit ambiguous = save("ambiguous", OTHER_CLIENT, RETURNING_CLIENT, 0, SAVE_DRAFT);
        for (String language : LOCALES) {
            assertPicker(language, current, RETURNING_CLIENT, false, ALTERNATE_STATUS, FALLBACK, null);
            assertPicker(language, ambiguous, RETURNING_CLIENT, false, ALTERNATE_STATUS, FALLBACK, null);
        }
    }

    @Test
    public void screeningWithPartialInitiationOrClosingReasonKeepsFallback() throws Exception {
        save("start", CLIENT, RETURNING_CLIENT, -3, SUBMIT, STATUS, "initiated", PRIMARY_STATUS, "initiated");
        save("partial", CLIENT, RETURNING_CLIENT, -1, SUBMIT,
                "should_initiate", "no", "prep_preferred_type", "oral_prep");
        Visit current = save("eligible", CLIENT, RETURNING_CLIENT, 0, SAVE_DRAFT);
        save("other-start", OTHER_CLIENT, RETURNING_CLIENT, -3, SUBMIT,
                STATUS, "initiated", PRIMARY_STATUS, "initiated");
        save("closing", OTHER_CLIENT, RETURNING_CLIENT, -1, SUBMIT,
                "should_initiate", "no", "reasons_stopping_prep", "hiv_positive");
        Visit other = save("other-eligible", OTHER_CLIENT, RETURNING_CLIENT, 0, SAVE_DRAFT);
        for (String language : LOCALES) {
            assertPicker(language, current, RETURNING_CLIENT, false, ALTERNATE_STATUS, FALLBACK, null);
            assertPicker(language, other, RETURNING_CLIENT, false, ALTERNATE_STATUS, FALLBACK, null);
        }
    }

    private Visit save(String id, String client, String type, int offset, PrEPVisitWrite write, String... fields)
            throws Exception {
        Date serviceTime = today.plusDays(offset).toDateTimeAtStartOfDay().plusHours(12).toDate();
        Event event = new Event();
        event.setBaseEntityId(client);
        event.setEventType(PrEP_FOLLOWUP_VISIT);
        event.setEntityType(PrEP_FOLLOWUP);
        event.setFormSubmissionId(id + "-submission");
        event.setEventDate(serviceTime);
        addAnswer(event, "visit_type", type);
        for (int i = 0; i < fields.length; i += 2) {
            addAnswer(event, fields[i], fields[i + 1]);
        }
        Visit visit = NCUtil.eventToVisit(event, id);
        visit.setPreProcessedJson(visit.getJson());
        visits.savePrEPVisit(visit, false, null, write, serviceTime, TimeZone.getDefault(), () -> true);
        return visit;
    }

    private static void addAnswer(Event event, String field, String value) {
        event.addObs(new Obs("concept", "text", field, "", List.of(value), List.of(value), null, field));
    }

    private Map<String, List<VisitDetail>> groupedDetails(Visit visit) {
        return VisitUtils.getVisitGroups(details.getPrEPVisitDetails(visit.getVisitId()));
    }

    private void assertHistory(Visit visit, String answer) {
        Visit exact = visits.getPrEPVisit(visit.getBaseEntityId(), visit.getVisitId(), visit.getFormSubmissionId());
        assertNotNull(exact);
        assertEquals(visit.getDate(), exact.getDate());
        assertEquals(visit.getJson(), exact.getJson());
        assertEquals(answer, KvpJsonFormUtils.getValue(groupedDetails(exact).get(STATUS).get(0)));
    }

    private void assertPicker(String language, Visit visit, String type, boolean history, String picker,
                              List<String> expected, String checked) throws Exception {
        RuntimeEnvironment.setQualifiers(language);
        Application context = RuntimeEnvironment.getApplication();
        PreferenceManager.getDefaultSharedPreferences(context).edit().putString("locale", language).commit();
        String form;
        try (InputStream input = context.getAssets().open("json.form/prep_initiation.json");
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            for (int count; (count = input.read(buffer)) != -1;) {
                bytes.write(buffer, 0, count);
            }
            form = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
        var saved = groupedDetails(visit);
        var helper = new PrEPInitiationActionHelper(visit.getBaseEntityId(), type, visit.getVisitId(),
                visit.getFormSubmissionId(), today.toString(), history);
        helper.onJsonFormLoaded(form, context, saved);
        JSONObject prepared = new JSONObject(helper.getPreProcessed());
        KvpJsonFormUtils.populateForm(prepared, saved);
        try (var controller = PrEPPreferredTypeFormTest.open(prepared)) {
            var radios = new ArrayList<RadioButton>();
            visibleStatusOptions(controller.get().findViewById(R.id.container), radios);
            var codes = new ArrayList<String>();
            var labels = new ArrayList<String>();
            var pickers = new ArrayList<String>();
            for (RadioButton radio : radios) {
                codes.add(String.valueOf(radio.getTag(R.id.childKey)));
                labels.add(radio.getText().toString());
                pickers.add(String.valueOf(radio.getTag(R.id.key)));
            }
            assertEquals(language + " " + visit.getVisitId() + " " + labels, expected, codes);
            assertEquals(expected.stream().map(code -> label(language, code)).collect(java.util.stream.Collectors.toList()), labels);
            assertEquals(java.util.Collections.nCopies(expected.size(), picker), pickers);
            for (RadioButton radio : radios) {
                assertEquals(radio.getTag(R.id.childKey).equals(checked), radio.isChecked());
            }
            System.out.println("PICKER " + language + " " + visit.getVisitId() + " " + labels + " selected=" + checked);
        }
    }

    private static String label(String language, String code) {
        return Map.of("initiated", List.of("Initiated", "Ameanza"),
                "not_initiated", List.of("Not initiated", "Hajaanza"),
                "continuing", List.of("Continuing", "Anaendelea"), "re_start", List.of("Re-start", "Ameanza upya"),
                DISCONTINUED_QUIT, List.of("Discontinued/Quit", "Ameacha")).get(code).get("sw".equals(language) ? 1 : 0);
    }

    private static void visibleStatusOptions(View view, List<RadioButton> radios) {
        if (view instanceof RadioButton && view.isShown()
                && (PRIMARY_STATUS.equals(view.getTag(R.id.key)) || ALTERNATE_STATUS.equals(view.getTag(R.id.key)))) {
            radios.add((RadioButton) view);
        }
        if (view instanceof ViewGroup) {
            ViewGroup container = (ViewGroup) view;
            for (int i = 0; i < container.getChildCount(); i++) {
                visibleStatusOptions(container.getChildAt(i), radios);
            }
        }
    }

    @Implements(value = HfKvpDao.class, isInAndroidSdk = false)
    public static class ProjectedStatus {
        private static String answer;
        @Implementation protected static String getPrepStatus(String client) { return answer; }
        @Implementation protected static String getPrepInitiationDate(String client) { return null; }
    }

    @Implements(value = KvpDao.class, isInAndroidSdk = false)
    public static class MemberLookup {
        @Implementation protected static MemberObject getPrEPMember(String client) {
            var member = new MemberObject();
            member.setGender("Male");
            return member;
        }
    }

    @Implements(value = SQLiteDatabase.class, isInAndroidSdk = false)
    public static class TestCipher {
        private android.database.sqlite.SQLiteDatabase sqlite;
        @Implementation protected void execSQL(String sql) { sqlite.execSQL(sql); }
        @Implementation protected Cursor rawQuery(String sql, String[] args) { return sqlite.rawQuery(sql, args); }
        @Implementation protected Cursor query(String table, String[] columns, String where, String[] args,
                                                String group, String having, String order) {
            return sqlite.query(table, columns, where, args, group, having, order);
        }
        @Implementation protected Cursor query(String table, String[] columns, String where, String[] args,
                                                String group, String having, String order, String limit) {
            return sqlite.query(table, columns, where, args, group, having, order, limit);
        }
        @Implementation protected long insertOrThrow(String table, String column, ContentValues values) {
            return sqlite.insertOrThrow(table, column, values);
        }
        @Implementation protected long replaceOrThrow(String table, String column, ContentValues values) {
            return sqlite.replaceOrThrow(table, column, values);
        }
        @Implementation protected boolean inTransaction() { return sqlite.inTransaction(); }
        @Implementation protected void beginTransactionNonExclusive() { sqlite.beginTransactionNonExclusive(); }
        @Implementation protected void setTransactionSuccessful() { sqlite.setTransactionSuccessful(); }
        @Implementation protected void endTransaction() { sqlite.endTransaction(); }
    }
}
