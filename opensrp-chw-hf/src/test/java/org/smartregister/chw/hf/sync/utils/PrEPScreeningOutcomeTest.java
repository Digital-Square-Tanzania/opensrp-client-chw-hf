package org.smartregister.chw.hf.sync.utils;

import android.app.Application;
import android.database.Cursor;
import android.database.DatabaseUtils;

import com.google.gson.Gson;

import net.zetetic.database.DatabaseErrorHandler;
import net.zetetic.database.sqlcipher.SQLiteDatabase;
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook;

import org.joda.time.DateTime;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.repository.BaseRepository;
import org.smartregister.repository.EventClientRepository;
import org.smartregister.util.JsonFormUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class,
        shadows = PrEPDirectHivStopTest.HostCipher.class)
public class PrEPScreeningOutcomeTest {
    private static final String CLIENT = "synthetic-client";
    private static final String SUBMISSION = "screening-submit";
    private static final DateTime INSTANT = DateTime.parse("2026-12-11T22:15:00Z");
    private static final String WIRE = "kituoniPrepInitialScreeningOutcome";
    private android.database.sqlite.SQLiteDatabase queue;
    private android.database.sqlite.SQLiteDatabase receiver;
    private SQLiteDatabase senderDb;
    private SQLiteDatabase receiverDb;

    @Before
    public void setUp() {
        queue = android.database.sqlite.SQLiteDatabase.create(null);
        receiver = android.database.sqlite.SQLiteDatabase.create(null);
        senderDb = cipher(queue);
        receiverDb = cipher(receiver);
        queue.execSQL("CREATE TABLE event (baseEntityId TEXT, eventType TEXT, formSubmissionId TEXT,"
                + " syncStatus TEXT, updatedAt TEXT, json TEXT)");
        queue.execSQL("CREATE TABLE client (baseEntityId TEXT, syncStatus TEXT, json TEXT)");
        receiver.execSQL("CREATE TABLE visits (visit_id TEXT, base_entity_id TEXT, form_submission_id TEXT,"
                + " visit_type TEXT, processed INTEGER, pre_processed TEXT, visit_date INTEGER)");
        receiver.execSQL("CREATE TABLE visit_details (visit_id TEXT, visit_key TEXT, details TEXT,"
                + " preprocessed_type TEXT, preprocessed_details TEXT)");
        receiver.execSQL("INSERT INTO visits VALUES ('receiving-visit', ?, ?, ?, 1, NULL, ?)",
                new Object[]{CLIENT, SUBMISSION, PrEP_FOLLOWUP_VISIT, INSTANT.getMillis()});
        receiver.execSQL("INSERT INTO visit_details VALUES ('receiving-visit', 'client_weight', '45', NULL, NULL)");
    }

    @After
    public void tearDown() {
        if (queue != null) {
            queue.close();
        }
        if (receiver != null) {
            receiver.close();
        }
    }

    @Test
    public void verifiedProcessPatchesSerializedPrimaryAndDownloadReconstructsItsExactOutcome() throws Exception {
        Event primary = primary();
        Visit draft = draft(primary);
        stagePrimary(primary);

        PrEPScreeningOutcome.attachToQueue(senderDb, draft, primary, draft.getVisitDetails());

        EventClientRepository transport = new EventClientRepository() {
            @Override
            public SQLiteDatabase getReadableDatabase() {
                return senderDb;
            }
        };
        List<?> queued = (List<?>) transport.getUnSyncedEvents(10).get("events");
        assertEquals(1, queued.size());
        JSONObject downloaded = new JSONObject(queued.get(0).toString());
        assertEquals(SUBMISSION, downloaded.getString("formSubmissionId"));
        assertEquals("group", downloaded.getJSONObject("details").getString("groupId"));
        assertFalse(new JSONObject(draft.getPreProcessedJson()).getJSONObject("details").has(WIRE));
        String encoded = downloaded.getJSONObject("details").getString(WIRE);
        assertEquals("2026-12-12", new JSONObject(encoded).getString("serviceDay"));
        assertEquals("ELIGIBLE", new JSONObject(encoded).getString("outcome"));

        org.smartregister.domain.Event reception = transport.convert(downloaded, org.smartregister.domain.Event.class);
        PrEPScreeningOutcome.project(receiverDb, reception);
        assertProjected(PrEPScreeningOutcome.PROJECTED_TYPE, encoded);
        long afterProjection = DatabaseUtils.longForQuery(receiver, "SELECT total_changes()", null);
        PrEPScreeningOutcome.project(receiverDb, reception);
        assertEquals(afterProjection, DatabaseUtils.longForQuery(receiver, "SELECT total_changes()", null));
        try (Cursor visit = receiver.rawQuery("SELECT pre_processed FROM visits", null)) {
            assertTrue(visit.moveToFirst());
            assertNull(visit.getString(0));
        }
    }

    @Test
    public void rejectsMissingCompletionAndUntrustedDownloadsAndPreservesLocalEvidence() throws Exception {
        Event primary = primary();
        Visit draft = draft(primary);
        draft.getVisitDetails().get("client_weight").get(0).setPreProcessedJson("");
        JSONObject serialized = stagePrimary(primary);
        PrEPScreeningOutcome.attachToQueue(senderDb, draft, primary, draft.getVisitDetails());
        assertEquals(serialized.toString(), DatabaseUtils.stringForQuery(queue, "SELECT json FROM event", null));

        org.smartregister.domain.Event reception = JsonFormUtils.gson.fromJson(serialized.toString(),
                org.smartregister.domain.Event.class);
        String encoded = new JSONObject().put("client", CLIENT).put("submission", SUBMISSION)
                .put("serviceDay", "2026-12-12").put("outcome", "ELIGIBLE").toString();

        PrEPScreeningOutcome.project(receiverDb, reception);
        assertProjected(null, null);
        reception.addDetails(WIRE, new JSONObject(encoded).put("submission", "different-submission").toString());
        PrEPScreeningOutcome.project(receiverDb, reception);
        assertProjected(null, null);

        reception.addDetails(WIRE, encoded);
        PrEPScreeningOutcome.project(receiverDb, reception);
        assertProjected(PrEPScreeningOutcome.PROJECTED_TYPE, encoded);
        reception.setVoided(true);
        PrEPScreeningOutcome.project(receiverDb, reception);
        assertProjected(null, null);

        reception.setVoided(false);
        org.smartregister.domain.Obs symptom = reception.getObs().stream()
                .filter(obs -> "acute_hiv".equals(obs.getFieldCode())).findFirst().get();
        symptom.setFieldType("unstructured");
        PrEPScreeningOutcome.project(receiverDb, reception);
        assertProjected(null, null);

        symptom.setFieldType("concept");
        receiver.execSQL("UPDATE visits SET pre_processed = ''");
        String localOutcome = "{\"outcome\":\"INELIGIBLE\"}";
        receiver.execSQL("UPDATE visit_details SET preprocessed_type = 'prep_initial_screening_disposition',"
                + " preprocessed_details = ?", new Object[]{localOutcome});
        PrEPScreeningOutcome.project(receiverDb, reception);
        assertProjected("prep_initial_screening_disposition", localOutcome);
    }

    private static SQLiteDatabase cipher(android.database.sqlite.SQLiteDatabase sqlite) {
        SQLiteDatabase database = ReflectionHelpers.callConstructor(SQLiteDatabase.class, from(String.class, ":memory:"),
                from(byte[].class, new byte[0]), from(int.class, 0), from(SQLiteDatabase.CursorFactory.class, null),
                from(DatabaseErrorHandler.class, null), from(SQLiteDatabaseHook.class, null));
        Shadow.<PrEPDirectHivStopTest.HostCipher>extract(database).sqlite = sqlite;
        return database;
    }

    private JSONObject stagePrimary(Event primary) throws Exception {
        JSONObject payload = new JSONObject(JsonFormUtils.gson.toJson(primary)).put("eventDate", INSTANT.toString());
        queue.execSQL("INSERT INTO event VALUES (?, ?, ?, ?, NULL, ?)",
                new Object[]{CLIENT, PrEP_FOLLOWUP_VISIT, SUBMISSION, BaseRepository.TYPE_Unprocessed, payload.toString()});
        return payload;
    }

    private void assertProjected(String type, String details) {
        try (Cursor row = receiver.rawQuery("SELECT preprocessed_type, preprocessed_details FROM visit_details", null)) {
            assertTrue(row.moveToFirst());
            assertEquals(type, row.getString(0));
            assertEquals(details, row.getString(1));
            assertFalse(row.moveToNext());
        }
    }

    private static Event primary() {
        Event event = new Event().withBaseEntityId(CLIENT).withFormSubmissionId(SUBMISSION)
                .withEventType(PrEP_FOLLOWUP_VISIT).withEventDate(INSTANT.toDate());
        event.addDetails("groupId", "group");
        event.addObs(answer("visit_type", "new_client"));
        event.addObs(answer("prep_hiv_testing", "tested_received_results"));
        event.addObs(answer("prep_hiv_result", "negative"));
        event.addObs(answer("client_weight", "45"));
        event.addObs(answer("acute_hiv", "no"));
        return event;
    }

    private static Obs answer(String field, String answer) {
        return new Obs().withFieldCode(field).withFormSubmissionField(field).withFieldType("concept").withValue(answer);
    }

    private static Visit draft(Event primary) {
        Gson gson = new Gson();
        Visit visit = new Visit();
        visit.setVisitType(PrEP_FOLLOWUP_VISIT);
        visit.setVisitId("local-visit");
        visit.setBaseEntityId(CLIENT);
        visit.setFormSubmissionId(SUBMISSION);
        visit.setDate(INSTANT.toDate());
        visit.setProcessed(false);
        visit.setJson(gson.toJson(primary));
        visit.setPreProcessedJson(visit.getJson());
        Map<String, List<VisitDetail>> details = new LinkedHashMap<>();
        for (Obs obs : primary.getObs()) {
            VisitDetail detail = new VisitDetail();
            detail.setVisitKey(obs.getFieldCode());
            detail.setVisitId(visit.getVisitId());
            detail.setVisitDetailsId(obs.getFieldCode());
            detail.setDetails((String) obs.getValues().get(0));
            detail.setJsonDetails(gson.toJson(obs));
            details.put(obs.getFieldCode(), List.of(detail));
        }
        VisitDetail weight = details.get("client_weight").get(0);
        weight.setPreProcessedType("prep_initial_screening_disposition");
        weight.setPreProcessedJson("{\"outcome\":\"ELIGIBLE\"}");
        visit.setVisitDetails(details);
        return visit;
    }

}
