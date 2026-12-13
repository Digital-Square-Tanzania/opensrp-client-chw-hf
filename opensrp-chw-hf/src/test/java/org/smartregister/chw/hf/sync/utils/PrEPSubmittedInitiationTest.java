package org.smartregister.chw.hf.sync.utils;

import android.app.Application;

import com.google.gson.Gson;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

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
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitiationDate;
import org.smartregister.chw.hf.dao.HfKvpDao;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.dao.AbstractDao;
import org.smartregister.repository.Repository;

import java.time.Instant;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assume.assumeTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPSubmittedInitiationTest {
    private static final String CLIENT = "synthetic-client";
    private static final String VISIT = "synthetic-start";
    private static final String SUBMISSION = "synthetic-submitted";
    private static final String FIELD = PrEPInitiationDate.FIELD;
    private static final String ANCESTORS = "kituoniPrepSupersededSubmissions";
    private static final String START = "2026-11-26T21:03:22.619Z";
    private static final LocalDate DAY = new LocalDate(2026, 11, 27);
    private static final long NOW = Instant.parse("2027-02-27T09:00:00Z").toEpochMilli();
    private static final Gson GSON = new Gson();

    private SQLiteDatabase db;

    @Before
    public void open() {
        assumeTrue("Uses the host SQLite adapter", Boolean.getBoolean("prep.initiation.readback.host"));
        db = SQLiteDatabase.openDatabase(":memory:", "", null, 0, null);
        VisitRepository.createTable(db);
        VisitDetailsRepository.createTable(db);
        db.execSQL("CREATE TABLE prep_visit_state(visit_id TEXT PRIMARY KEY, saved_at INTEGER, submitted INTEGER)");
        db.execSQL("CREATE TABLE event(formSubmissionId TEXT, baseEntityId TEXT, eventType TEXT, json TEXT)");
        db.execSQL("CREATE TABLE prep_processing_receipt(item_id TEXT PRIMARY KEY, client_id TEXT,"
                + " encounter TEXT, visit_id TEXT, primary_id TEXT, event_type TEXT, position INTEGER)");
        db.execSQL("CREATE TABLE prep_superseded_submission(client_id TEXT, submission_id TEXT, visit_json TEXT,"
                + " PRIMARY KEY (client_id, submission_id))");
    }

    @After
    public void close() throws Exception {
        if (db != null) {
            db.close();
        }
    }

    @Test
    public void readsExactEarlierSubmitWithNoLocalEventIdAndLeavesRowsUnchanged() throws Exception {
        JSONObject exact = seed();
        long before = changes();
        assertEquals(DAY, read());
        assertEquals(before, changes());
        assertNull(PrEPSubmittedInitiation.earlierDay(db, CLIENT, VISIT, NOW));
        assertNull(PrEPSubmittedInitiation.earlierDay(db, CLIENT, "other-visit",
                Instant.parse("2026-11-27T08:00:00Z").toEpochMilli()));
        assertNull(PrEPSubmittedInitiation.earlierDay(db, "another-client", "other-visit", NOW));

        JSONObject followup = new JSONObject(exact.toString()).put("formSubmissionId", "non-initiation");
        followup.put("obs", new JSONArray()).remove("details");
        followup.put("eventDate", "2026-12-02T09:00:00Z");
        insertVisit("intervening-screening", "non-initiation", followup, 1);
        assertEquals(DAY, read());
    }

    @Test
    public void registerOnlyNormalDoesNotSuppressTheExactSubmittedStart() throws Exception {
        seed();
        db.execSQL("CREATE TABLE ec_prep_register(base_entity_id TEXT PRIMARY KEY, crcl_results TEXT)");
        db.execSQL("INSERT INTO ec_prep_register VALUES (?, 'greater_than_60')", new Object[]{CLIENT});

        Repository previous = ReflectionHelpers.getStaticField(AbstractDao.class, "repository");
        Repository register = mock(Repository.class);
        when(register.getReadableDatabase()).thenReturn(db);
        ReflectionHelpers.setStaticField(AbstractDao.class, "repository", register);
        try {
            VisitRepository visits = new VisitRepository() {
                @Override public SQLiteDatabase getReadableDatabase() {
                    return db;
                }
            };
            JSONObject globals = new JSONObject();
            long before = changes();
            PrEPCreatinineFollowUp.prepare(new JSONObject().put("global", globals), visits, CLIENT,
                    "later-screening", NOW, RuntimeEnvironment.getApplication());
            assertEquals("overdue", globals.getString("prep_crcl_no_result_stage"));
            assertEquals("27-02-2027", globals.getString("prep_crcl_no_result_due_day"));
            assertEquals("greater_than_60", HfKvpDao.getCrclResults(CLIENT));
            assertEquals(before, changes());
        } finally {
            ReflectionHelpers.setStaticField(AbstractDao.class, "repository", previous);
        }
    }

    @Test
    public void draftAndRetainedStateRequireDifferentEvidence() throws Exception {
        seed();
        state(0);
        assertNull(read());
        receipt(VISIT, SUBMISSION);
        assertNull(read());
        state(2);
        assertEquals(DAY, read());
        db.execSQL("UPDATE prep_processing_receipt SET visit_id = 'other-visit'");
        assertNull(read());
        db.execSQL("DELETE FROM prep_visit_state");
        assertNull(read());
    }

    @Test
    public void requiresMatchingSubmissionIdentityAndUniqueVisitAndEvent() throws Exception {
        JSONObject exact = seed();
        db.execSQL("UPDATE event SET baseEntityId = 'another-client'");
        assertNull(read());
        db.execSQL("UPDATE event SET baseEntityId = ?", new Object[]{CLIENT});
        db.execSQL("UPDATE event SET eventType = 'Other Encounter'");
        assertNull(read());
        db.execSQL("UPDATE event SET eventType = ?", new Object[]{PrEP_FOLLOWUP_VISIT});
        audit(SUBMISSION, exact);
        assertNull(read());
        db.execSQL("DELETE FROM event WHERE rowid = (SELECT MAX(rowid) FROM event)");
        insertVisit("other-visit", SUBMISSION, exact, 1);
        assertNull(read());
    }

    @Test
    public void refusesTwoDistinctStartClaimsAndALateSubmit() throws Exception {
        JSONObject exact = seed();
        db.execSQL("UPDATE prep_visit_state SET saved_at = ?", new Object[]{NOW});
        assertNull(read());
        db.execSQL("UPDATE prep_visit_state SET saved_at = ?",
                new Object[]{Instant.parse("2026-11-26T21:04:00Z").toEpochMilli()});
        assertEquals(DAY, read());
        JSONObject other = new JSONObject(exact.toString()).put("formSubmissionId", "different-start")
                .put("eventDate", "2026-12-02T09:00:00Z");
        insertVisit("separate-start-visit", "different-start", other, 1);
        assertNull(read());
    }

    @Test
    public void rejectsDuplicateDateRowsAndCodedObservationsAndMissingOrForgedDate() throws Exception {
        JSONObject exact = seed();
        JSONObject invalid = new JSONObject(exact.toString());
        invalid.getJSONArray("obs").put(invalid.getJSONArray("obs").getJSONObject(1));
        local(invalid);
        assertNull(read());

        invalid = new JSONObject(exact.toString());
        invalid.getJSONArray("obs").put(invalid.getJSONArray("obs").getJSONObject(0));
        local(invalid);
        assertNull(read());

        invalid = new JSONObject(exact.toString());
        invalid.getJSONArray("obs").getJSONObject(1).put("fieldDataType", "date");
        local(invalid);
        assertNull(read());

        invalid = new JSONObject(exact.toString());
        invalid.getJSONObject("details").remove(PrEPInitiationDate.PROOF);
        local(invalid);
        assertNull(read());

        invalid = new JSONObject(exact.toString());
        invalid.getJSONObject("details").put(PrEPInitiationDate.PROOF, "28-11-2026");
        replaceAudit(SUBMISSION, invalid);
        local(exact);
        assertNull(read());
        replaceAudit(SUBMISSION, exact);
        db.execSQL("UPDATE visit_details SET details = '2026-11-28'");
        assertNull(read());
        db.execSQL("UPDATE visit_details SET details = '2026-11-27'");
        db.execSQL("INSERT INTO visit_details SELECT * FROM visit_details");
        assertNull(read());
        db.execSQL("DELETE FROM visit_details");
        assertNull(read());
    }

    @Test
    public void followsTheCompleteSameVisitChainWithOriginalAuditDay() throws Exception {
        JSONObject original = seed();
        JSONObject second = replacement("second", original, SUBMISSION);
        JSONObject third = replacement("third", second, SUBMISSION, "second");
        assertEquals(DAY, read());

        third.getJSONObject("details").put(ANCESTORS, new JSONArray(List.of("second", SUBMISSION)).toString());
        local(third);
        replaceAudit("third", third);
        assertNull(read());

        third.getJSONObject("details").put(ANCESTORS, new JSONArray(List.of(SUBMISSION, "second")).toString());
        local(third);
        replaceAudit("third", third);
        db.execSQL("UPDATE prep_processing_receipt SET visit_id = 'unrelated' WHERE item_id = ?",
                new Object[]{SUBMISSION});
        assertNull(read());
    }

    @Test
    public void rejectsHistoryDateEvenIfTheCurrentObservationProofAndDetailAgree() throws Exception {
        JSONObject original = seed();
        JSONObject edited = replacement("second", original, SUBMISSION);
        JSONObject obs = edited.getJSONArray("obs").getJSONObject(1);
        obs.put("values", new JSONArray(List.of("28-11-2026")));
        edited.getJSONObject("details").put(PrEPInitiationDate.PROOF, "28-11-2026");
        local(edited);
        replaceAudit("second", edited);
        db.execSQL("UPDATE visit_details SET details = '2026-11-28', json_details = ?", new Object[]{obs.toString()});
        db.execSQL("UPDATE prep_visit_state SET saved_at = ?",
                new Object[]{Instant.parse("2026-11-28T12:00:00Z").toEpochMilli()});
        assertNull(read());
    }

    private LocalDate read() {
        return PrEPSubmittedInitiation.earlierDay(db, CLIENT, "later-screening", NOW);
    }

    private JSONObject seed() throws Exception {
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setEventType(PrEP_FOLLOWUP_VISIT);
        event.setFormSubmissionId(SUBMISSION);
        event.addObs(new Obs("concept", "text", "prep_status", "", List.of("initiated"),
                List.of(), null, "prep_status"));
        PrEPInitiationDate.record(event, event, DAY);
        JSONObject exact = new JSONObject(GSON.toJson(event)).put("eventDate", START);
        insertVisit(VISIT, SUBMISSION, exact, 1);
        audit(SUBMISSION, exact);
        db.execSQL("INSERT INTO visit_details(visit_id, visit_details_id, visit_key, details, json_details)"
                + " VALUES (?, 'start-date-detail', ?, ?, ?)", new Object[]{VISIT, FIELD, DAY.toString(),
                    exact.getJSONArray("obs").getJSONObject(1).toString()});
        return exact;
    }

    private void insertVisit(String visit, String submission, JSONObject payload, int state) throws Exception {
        long time = Instant.parse(payload.getString("eventDate")).toEpochMilli();
        db.execSQL("INSERT INTO visits(visit_id, base_entity_id, visit_type, form_submission_id, visit_date,"
                + " visit_json, processed) VALUES (?, ?, ?, ?, ?, ?, 1)",
                new Object[]{visit, CLIENT, PrEP_FOLLOWUP_VISIT, submission, time, payload.toString()});
        db.execSQL("INSERT INTO prep_visit_state VALUES (?, ?, ?)", new Object[]{visit, time + 30000, state});
    }

    private JSONObject replacement(String submission, JSONObject predecessor, String... chain) throws Exception {
        String previous = predecessor.getString("formSubmissionId");
        db.execSQL("INSERT INTO prep_superseded_submission VALUES (?, ?, ?)", new Object[]{CLIENT, previous,
                predecessor.toString()});
        receipt(VISIT, previous);
        JSONObject next = new JSONObject(predecessor.toString()).put("formSubmissionId", submission);
        next.getJSONObject("details").put(ANCESTORS, new JSONArray(List.of(chain)).toString());
        db.execSQL("UPDATE visits SET form_submission_id = ? WHERE visit_id = ?", new Object[]{submission, VISIT});
        local(next);
        audit(submission, next);
        return next;
    }

    private void receipt(String visit, String submission) {
        db.execSQL("INSERT INTO prep_processing_receipt VALUES (?, ?, ?, ?, ?, ?, 0)",
                new Object[]{submission, CLIENT, PrEP_FOLLOWUP_VISIT, visit, submission, PrEP_FOLLOWUP_VISIT});
    }

    private void local(JSONObject payload) {
        db.execSQL("UPDATE visits SET visit_json = ? WHERE visit_id = ?", new Object[]{payload.toString(), VISIT});
    }

    private void state(int submitted) {
        db.execSQL("UPDATE prep_visit_state SET submitted = ? WHERE visit_id = ?", new Object[]{submitted, VISIT});
    }

    private void audit(String submission, JSONObject payload) {
        db.execSQL("INSERT INTO event VALUES (?, ?, ?, ?)",
                new Object[]{submission, CLIENT, PrEP_FOLLOWUP_VISIT, payload.toString()});
    }

    private void replaceAudit(String submission, JSONObject payload) {
        db.execSQL("UPDATE event SET json = ? WHERE formSubmissionId = ?", new Object[]{payload.toString(), submission});
    }

    private long changes() {
        try (var row = db.rawQuery("SELECT total_changes()", null)) {
            row.moveToFirst();
            return row.getLong(0);
        }
    }
}
