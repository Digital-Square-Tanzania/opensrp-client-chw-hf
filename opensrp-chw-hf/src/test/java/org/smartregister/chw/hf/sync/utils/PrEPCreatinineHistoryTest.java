package org.smartregister.chw.hf.sync.utils;

import android.app.Application;
import android.database.Cursor;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.gson.Gson;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.anc.AncLibrary;
import org.smartregister.chw.anc.domain.Visit;
import org.smartregister.chw.anc.repository.VisitDetailsRepository;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.activity.PrEPMedicalHistoryActivity;
import org.smartregister.chw.hf.activity.PrEPPreferenceHistoryTest.HistoryActivity;
import org.smartregister.chw.hf.dao.PrepCreatinineResults;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.LangUtils;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.shadows.ShadowLooper.idleMainLooper;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.COLLECTION_DAY;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.DOCUMENTED;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.OUTCOME;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineRegistration.LINK_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.kvp.util.Constants.TABLES.PREP_HEPATITIS_AND_CRCL_TEST_RESULTS;
import static org.smartregister.chw.kvp.util.PrEPVisitsUtil.TEST_RESULTS_EVENT;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28, qualifiers = "en")
public class PrEPCreatinineHistoryTest {
    private static final String CLIENT = "fictional-prep-history-client";
    private static final DateTimeZone CLINIC = DateTimeZone.forID("Africa/Dar_es_Salaam");
    private static final LocalDate SERVICE_DAY = new LocalDate(2026, 11, 30);
    private static final LocalDate COLLECTION_DAY_BEFORE_SERVICE = SERVICE_DAY.minusDays(1);
    private static final int SELECTED_SERVICE_MILLIS = 550;
    private static final Gson GSON = new Gson();
    private SQLiteDatabase db;
    private Field libraryInstance;
    private Object previousLibrary;
    private Field ancInstance;
    private Object previousAnc;

    @Before
    public void setUp() throws Exception {
        assumeTrue("Run with the host SQLite adapter via the focused runner",
                Boolean.getBoolean("prep.renal.restriction.host"));
        db = SQLiteDatabase.openDatabase(":memory:", "", null, 0, null);
        VisitRepository.createTable(db);
        db.execSQL("CREATE TABLE prep_visit_state(visit_id TEXT PRIMARY KEY, submitted INTEGER)");
        db.execSQL("CREATE TABLE event(formSubmissionId TEXT, baseEntityId TEXT, eventType TEXT, json TEXT)");
        KvpLibrary library = mock(KvpLibrary.class);
        when(library.visitRepository()).thenReturn(new VisitRepository() {
            @Override public SQLiteDatabase getReadableDatabase() {
                return db;
            }
        });
        libraryInstance = KvpLibrary.class.getDeclaredField("instance");
        libraryInstance.setAccessible(true);
        previousLibrary = libraryInstance.get(null);
        libraryInstance.set(null, library);
        ancInstance = AncLibrary.class.getDeclaredField("instance");
        ancInstance.setAccessible(true);
        previousAnc = ancInstance.get(null);
    }

    @After
    public void tearDown() throws Exception {
        if (libraryInstance != null) {
            libraryInstance.set(null, previousLibrary);
        }
        if (ancInstance != null) {
            ancInstance.set(null, previousAnc);
        }
        if (db != null) {
            db.close();
        }
    }

    @Test
    public void rendersRecordedValueAndCollectionDayInEnglish() throws Exception {
        checkDocumented("en", "Creatinine clearance (CrCl)", "Specimen collection date (if documented)");
    }

    @Test
    @Config(qualifiers = "sw")
    public void rendersRecordedValueAndCollectionDayInKiswahili() throws Exception {
        checkDocumented("sw", "Kiwango cha uchujaji wa kreatinini (CrCl)",
                "Tarehe ya kuchukua sampuli (ikiwa imeandikwa)");
    }

    @Test
    public void selectedHistoryRendersTheOriginalSerumMeasurementSeparatelyFromClearance() throws Exception {
        Visit umol = recorded("micromoles", COLLECTION_DAY_BEFORE_SERVICE, SERVICE_DAY, "88.4", 0, "umol_l");
        Visit mg = recorded("milligrams", SERVICE_DAY, SERVICE_DAY.plusDays(1), "1.0", 0, "mg_dl");
        long before = totalChanges();
        for (String language : List.of("en", "sw")) {
            SelectedHistoryActivity history = render(language, mg, umol);
            String serum = "sw".equals(language) ? "Majibu ya Serum creatinine" : "Serum creatinine result";
            assertTrue(text(history, umol).contains(serum + "\n88.4 µmol/L"));
            assertTrue(text(history, mg).contains(serum + "\n1.0 mg/dL"));
            String clearance = "sw".equals(language) ? "Kiwango cha uchujaji wa kreatinini (CrCl)"
                    : "Creatinine clearance (CrCl)";
            assertTrue(text(history, umol), text(history, umol).contains(clearance + "\n60.00 mL/min"));
            assertTrue(text(history, mg), text(history, mg).contains(clearance + "\n60.00 mL/min"));
            assertFalse(text(history, umol).contains("88.4 mL/min"));
            assertFalse(text(history, mg).contains("1.0 mL/min"));
        }
        assertEquals(before, totalChanges());
    }

    private void checkDocumented(String language, String resultLabel, String dateLabel) throws Exception {
        Visit selected = recorded("selected", COLLECTION_DAY_BEFORE_SERVICE, SERVICE_DAY, "60",
                SELECTED_SERVICE_MILLIS);
        Visit newer = recorded("newer", SERVICE_DAY.plusDays(1), SERVICE_DAY.plusDays(2), "74.125");
        PrEPCreatinineSpecimens.State original = PrEPCreatinineSpecimens.find(db, CLIENT,
                selected.getVisitId(), selected.getFormSubmissionId(), selected.getVisitId() + "-crcl");
        PrepCreatinineResults.Result revised = new PrepCreatinineResults.Result(
                "lab", "ml_min", "82.25", null, null, null, "82.25", "at_least_60");
        PrEPCreatinineSpecimens.recordProfileResult(db, original.selection, original.collectionDay,
                new PrEPCreatinineSpecimens.ResultSource(original.selection.sourceVisitId,
                        original.selection.next("result").revision, instant(SERVICE_DAY.plusDays(3)).getTime(),
                        revised.outcome, revised), original.collectionProof);
        long originalWrites = totalChanges();
        SelectedHistoryActivity history = render(language, newer, selected);

        String selectedRow = text(history, selected);
        assertTrue(selectedRow, selectedRow.contains(resultLabel + "\n60 mL/min\n"));
        assertTrue(selectedRow, selectedRow.contains(dateLabel + "\n29-11-2026\n"));
        assertFalse(selectedRow.contains("30-11-2026"));
        assertFalse(selectedRow.contains("74.125"));
        assertFalse(selectedRow.contains("82.25"));
        assertTrue(text(history, newer).contains("74.125 mL/min"));
        assertEquals(instant(SERVICE_DAY).getTime() + SELECTED_SERVICE_MILLIS,
                historyVisit(history, selected).getDate().getTime());
        assertEquals(instant(SERVICE_DAY.plusDays(2)), historyVisit(history, newer).getDate());
        assertEquals(selected.getVisitId(), history.rows.get(0).getVisitId());
        assertEquals(originalWrites, totalChanges());
    }

    @Test
    public void differentServiceInstantWithinSameSecondDoesNotDisplayResult() throws Exception {
        Visit selected = recorded("timestamp-mismatch", COLLECTION_DAY_BEFORE_SERVICE, SERVICE_DAY, "60",
                SELECTED_SERVICE_MILLIS);
        Date differentInstant = new Date(selected.getDate().getTime() + 1);
        selected.setDate(differentInstant);
        long originalWrites = totalChanges();

        SelectedHistoryActivity history = render("en", selected);

        String row = text(history, selected);
        assertTrue(row, row.contains("Tested for Serum Creatinine (CrCL)\nYes"));
        assertFalse(row, row.contains("60 mL/min") || row.contains("29-11-2026"));
        assertEquals(differentInstant.getTime(), historyVisit(history, selected).getDate().getTime());
        assertEquals(originalWrites, totalChanges());
    }

    @Test
    public void missingAmbiguousAndLegacySourcesNeverBorrowNumericsOrDates() throws Exception {
        Visit missing = recorded("missing", COLLECTION_DAY_BEFORE_SERVICE, SERVICE_DAY, "60");
        db.execSQL("DELETE FROM event WHERE formSubmissionId = ?",
                new Object[]{PrEPCreatinineRegistration.derivedCompanion(missing.getFormSubmissionId())});
        Visit ambiguous = recorded("ambiguous", SERVICE_DAY, SERVICE_DAY.plusDays(1), "61");
        Visit conflicting = recorded("conflicting", SERVICE_DAY.plusDays(1), SERVICE_DAY.plusDays(2), "62");
        db.execSQL("UPDATE prep_creatinine_specimen_revision SET result_visit = ?, result_submission = ?"
                        + " WHERE result_submission = ?",
                new Object[]{ambiguous.getVisitId(), ambiguous.getFormSubmissionId(), conflicting.getFormSubmissionId()});
        Event category = event("legacy-category", SERVICE_DAY.minusDays(1), PrEP_FOLLOWUP_VISIT);
        answer(category, "tested_crcl", "yes");
        answer(category, "crcl_results", "less_than_60");
        Visit legacy = mapped(category, "legacy-category");
        Event noResult = event("unmeasured", SERVICE_DAY, PrEP_FOLLOWUP_VISIT);
        answer(noResult, "tested_crcl", "yes");
        Visit unmeasured = mapped(noResult, "unmeasured");
        long originalWrites = totalChanges();

        SelectedHistoryActivity history = render("en", missing, ambiguous, legacy, unmeasured);

        for (Visit visit : List.of(missing, ambiguous, unmeasured)) {
            String actual = text(history, visit);
            assertTrue(actual.contains("Tested for Serum Creatinine (CrCL)\nYes"));
            assertFalse(actual.contains("Creatinine result") || actual.contains("collection date"));
        }
        assertTrue(text(history, legacy).contains("Creatinine Clearance (CrCL) results:"));
        assertTrue(text(history, legacy).contains("< 60 ml/min, Do not offer PrEP"));
        assertFalse(text(history, legacy).contains("collection date"));
        String localizedLegacy = text(render("sw", legacy), legacy);
        assertTrue(localizedLegacy, localizedLegacy.contains("\n< 60 ml/min\n"));
        assertFalse(localizedLegacy, localizedLegacy.contains("Do not offer PrEP"));
        assertEquals(originalWrites, totalChanges());
    }

    @Test
    public void undatedTypedResultDoesNotUseServiceDay() throws Exception {
        Visit selected = recorded("undated", null, SERVICE_DAY, "63.25");
        long originalWrites = totalChanges();
        SelectedHistoryActivity history = render("en", selected);
        String selectedRow = text(history, selected);
        assertTrue(selectedRow, selectedRow.contains("Creatinine clearance (CrCl)\n63.25 mL/min\n"));
        assertFalse(selectedRow.contains("collection date") || selectedRow.contains("30-11-2026"));
        assertEquals(originalWrites, totalChanges());
    }

    private SelectedHistoryActivity render(String language, Visit... selected) throws Exception {
        AncLibrary anc = mock(AncLibrary.class);
        org.smartregister.chw.anc.repository.VisitRepository visits = mock(
                org.smartregister.chw.anc.repository.VisitRepository.class);
        VisitDetailsRepository details = mock(VisitDetailsRepository.class);
        when(anc.visitRepository()).thenReturn(visits);
        when(anc.visitDetailsRepository()).thenReturn(details);
        when(visits.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)).thenReturn(List.of(selected));
        for (Visit visit : selected) {
            when(details.getVisits(visit.getVisitId())).thenReturn(visit.getVisitDetails().values().stream()
                    .flatMap(List::stream).collect(Collectors.toList()));
        }
        ancInstance.set(null, anc);
        LangUtils.saveLanguage(RuntimeEnvironment.getApplication(), language);
        SelectedHistoryActivity activity = Robolectric.buildActivity(SelectedHistoryActivity.class).get();
        MemberObject member = new MemberObject();
        member.setBaseEntityId(CLIENT);
        PrEPMedicalHistoryActivity.startMe(activity, member);
        activity.initializePresenter();
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (activity.rows == null && System.nanoTime() < deadline) {
            idleMainLooper();
            Thread.sleep(10);
        }
        assertTrue("History did not load the selected client's visits", activity.rows != null);
        activity.rendered = activity.renderView(activity.rows)
                .findViewById(org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails);
        return activity;
    }

    public static class SelectedHistoryActivity extends HistoryActivity {
        private List<Visit> rows;
        private LinearLayout rendered;

        @Override
        public void onDataReceived(List<Visit> visits) {
            rows = visits;
        }
    }

    private Visit historyVisit(SelectedHistoryActivity history, Visit selected) {
        Visit loaded = history.rows.stream().filter(visit -> selected.getVisitId().equals(visit.getVisitId()))
                .findFirst().orElseThrow();
        assertEquals(selected.getBaseEntityId(), loaded.getBaseEntityId());
        assertEquals(selected.getFormSubmissionId(), loaded.getFormSubmissionId());
        assertEquals(selected.getJson(), loaded.getJson());
        return loaded;
    }

    private String text(SelectedHistoryActivity history, Visit selected) {
        int index = history.rows.size() - 1 - history.rows.indexOf(historyVisit(history, selected));
        LinearLayout fields = history.rendered.getChildAt(index).findViewById(R.id.visit_details_layout);
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < fields.getChildCount(); i++) {
            result.append(((TextView) fields.getChildAt(i)).getText());
        }
        return result.toString();
    }

    private Visit recorded(String id, LocalDate collection, LocalDate service, String clearance) throws Exception {
        return recorded(id, collection, service, clearance, 0);
    }

    private Visit recorded(String id, LocalDate collection, LocalDate service, String clearance, int serviceMillis)
            throws Exception {
        return recorded(id, collection, service, clearance, serviceMillis, "ml_min");
    }

    private Visit recorded(String id, LocalDate collection, LocalDate service, String raw, int serviceMillis, String unit)
            throws Exception {
        Event primary = event(id, service, PrEP_FOLLOWUP_VISIT);
        primary.setEventDate(new Date(primary.getEventDate().getTime() + serviceMillis));
        primary.addDetails(LINK_VISIT, id);
        answer(primary, "tested_crcl", "yes");
        answer(primary, "crcl_result_given", "yes");
        boolean lab = "ml_min".equals(unit);
        String method = lab ? "lab" : "serum";
        answer(primary, "prep_crcl_method", method);
        JSONObject global = new JSONObject().put("prep_crcl_numeric", true).put("prep_crcl_entry_method", method);
        if (lab) {
            answer(primary, "prep_crcl_lab_ml_min", raw);
        } else {
            answer(primary, "client_weight", "60");
            answer(primary, "prep_crcl_serum_unit", unit);
            answer(primary, "umol_l".equals(unit) ? "prep_crcl_serum_umol_l" : "prep_crcl_serum_mg_dl", raw);
            global.put("prep_crcl_age", "68").put("prep_crcl_sex", "male");
        }
        if (collection != null) {
            answer(primary, DOCUMENTED, "yes");
            answer(primary, COLLECTION_DAY, DateTimeFormat.forPattern("dd-MM-yyyy").print(collection));
        }
        PrEPCreatinineCapture.prepareSave(primary,
                new JSONObject().put("global", global),
                new HashSet<>(), service, db);
        String submission = primary.getFormSubmissionId();
        String specimen = id + "-crcl";
        Visit visit = mapped(primary, id);
        db.execSQL("INSERT INTO visits(visit_id, base_entity_id, visit_type, form_submission_id, visit_json,"
                        + " processed, visit_date) VALUES (?, ?, ?, ?, ?, 1, ?)",
                new Object[]{id, CLIENT, PrEP_FOLLOWUP_VISIT, submission, visit.getJson(), visit.getDate().getTime()});
        db.execSQL("INSERT INTO prep_visit_state VALUES (?, 1)", new Object[]{id});
        queue(primary);
        Event companion = event(id, service, TEST_RESULTS_EVENT);
        companion.setFormSubmissionId(PrEPCreatinineRegistration.derivedCompanion(submission));
        companion.setEntityType(PREP_HEPATITIS_AND_CRCL_TEST_RESULTS);
        companion.addDetails(LINK_VISIT, id);
        companion.addDetails("prep_crcl_capture_submission_v1", submission);
        answer(companion, "visit_id", specimen);
        answer(companion, "test_type", "crcl");
        // The legacy companion still carries the service day.
        answer(companion, "test_date", DateTimeFormat.forPattern("dd-MM-yyyy").print(service));
        queue(companion);

        String documented = collection == null ? null : collection.toString();
        PrEPCreatinineSpecimens.State pending = PrEPCreatinineSpecimens.register(db, CLIENT, id, submission,
                specimen, documented);
        String outcome = PrEPCreatinineCapture.answer(primary, OUTCOME);
        String clearance = PrEPCreatinineCapture.answer(primary, PrEPCreatinineCapture.CLEARANCE);
        PrepCreatinineResults.Result input = new PrepCreatinineResults.Result(
                method, unit, raw, lab ? null : "60", lab ? null : "68", lab ? null : "male", clearance, outcome);
        PrEPCreatinineSpecimens.recordProcessedResult(db, pending.selection, documented, method, clearance,
                new PrEPCreatinineSpecimens.ResultSource(id, submission, primary.getEventDate().getTime(), outcome, input),
                false);
        return visit;
    }

    private Visit mapped(Event event, String id) throws Exception {
        Visit visit = GSON.fromJson(GSON.toJson(NCUtil.eventToVisit(event, id)), Visit.class);
        visit.setDate(event.getEventDate());
        visit.setJson(wire(event));
        return visit;
    }

    private static Event event(String id, LocalDate day, String type) {
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setFormSubmissionId("submission-" + id);
        event.setEventType(type);
        event.setEventDate(instant(day));
        return event;
    }

    private static Date instant(LocalDate day) {
        return day.toDateTimeAtStartOfDay(CLINIC).plusHours(11).toDate();
    }

    private static void answer(Event event, String key, String value) {
        event.addObs(new Obs().withFormSubmissionField(key).withFieldCode(key).withFieldType("concept")
                .withFieldDataType("text").withValue(value).withHumanReadableValues(Collections.emptyList()));
    }

    private static String wire(Event event) throws Exception {
        return new JSONObject(GSON.toJson(event)).put("eventDate", event.getEventDate().toInstant().toString()).toString();
    }

    private void queue(Event event) throws Exception {
        db.execSQL("INSERT INTO event VALUES (?, ?, ?, ?)",
                new Object[]{event.getFormSubmissionId(), CLIENT, event.getEventType(), wire(event)});
    }

    private long totalChanges() {
        try (Cursor row = db.rawQuery("SELECT total_changes()", null)) {
            assertTrue(row.moveToFirst());
            return row.getLong(0);
        }
    }
}
