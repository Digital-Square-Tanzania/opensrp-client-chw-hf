package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import android.app.Application;
import android.database.DatabaseUtils;

import com.google.gson.Gson;

import net.zetetic.database.DatabaseErrorHandler;
import net.zetetic.database.sqlcipher.SQLiteDatabase;
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook;

import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningPriorSupply;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistoryTest;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.JsonFormUtils;

import java.time.Instant;
import java.util.Date;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class,
        shadows = PrEPScreeningTreatmentHistoryTest.ReadableCipher.class)
public class PrEPCurrentSupplyTest {
    private static final String CLIENT = "synthetic-client";
    private static final String DRAFT = "current";
    private static final String SUBMISSION = "current-submission";
    private static final DateTimeZone CLINIC = DateTimeZone.forID("Africa/Dar_es_Salaam");
    private static final long NOW = time("2026-11-29T10:00:00Z");
    private static final long SUPPLIED = time("2026-11-16T10:00:00Z");
    private static final Gson GSON = new Gson();

    private android.database.sqlite.SQLiteDatabase sqlite;
    private SQLiteDatabase readable;

    @Before
    public void setUp() {
        sqlite = android.database.sqlite.SQLiteDatabase.create(null);
        readable = ReflectionHelpers.callConstructor(SQLiteDatabase.class, from(String.class, ":memory:"),
                from(byte[].class, new byte[0]), from(int.class, 0), from(SQLiteDatabase.CursorFactory.class, null),
                from(DatabaseErrorHandler.class, null), from(SQLiteDatabaseHook.class, null));
        ReflectionHelpers.setField(Shadow.extract(readable), "sqlite", sqlite);
        VisitRepository.createTable(readable);
        VisitDetailsRepository.createTable(readable);
        sqlite.execSQL("CREATE TABLE prep_visit_state (visit_id TEXT PRIMARY KEY, saved_at INTEGER, submitted INTEGER)");
    }

    @After
    public void close() {
        if (sqlite != null) {
            sqlite.close();
        }
    }

    @Test
    public void exactPendingAndProcessedSupplyPreserveTheRawInjectableCode() throws Exception {
        selected();
        String original = supply("supply", CLIENT, SUPPLIED, "injectable", "16-11-2026", "29");
        assertEquals("injectable", current());
        sqlite.execSQL("UPDATE visits SET pre_processed = '', processed = 1 WHERE visit_id = 'supply'");
        assertEquals("injectable", current());

        Visit selected = new Visit();
        selected.setVisitId(DRAFT);
        selected.setBaseEntityId(CLIENT);
        selected.setFormSubmissionId(SUBMISSION);
        VisitRepository repo = mock(VisitRepository.class);
        when(repo.getReadableDatabase()).thenReturn(readable);
        JSONObject form = new JSONObject().put("global", new JSONObject());
        PrEPInitiationActionHelper.prepareSideEffectEligibility(form, repo, selected, NOW);
        assertEquals("len", form.getJSONObject("global").getString("prep_verified_current_medicine"));
        assertEquals(original, DatabaseUtils.stringForQuery(sqlite,
                "SELECT visit_json FROM visits WHERE visit_id = 'supply'", null));
    }

    @Test
    public void exactRawLenAndNewerOralSupplyKeepTheirSeparateIdentities() throws Exception {
        selected();
        supply("first", CLIENT, SUPPLIED, "len", "16-11-2026", "29");
        assertEquals("len", current());
        supply("second", CLIENT, time("2026-11-25T10:00:00Z"), "tdf_ftc", "25-11-2026", "29");
        assertEquals("tdf_ftc", current());
    }

    @Test
    public void expirationOrLaterQuitCannotFallBackToEarlierLen() throws Exception {
        selected();
        supply("first", CLIENT, SUPPLIED, "len", "16-11-2026", "29");
        assertEquals("len", current());
        supply("second", CLIENT, time("2026-11-25T10:00:00Z"), "len", "25-11-2026", "4");
        assertNull(current()); // The next due day is outside the supplied interval.
        sqlite.execSQL("DELETE FROM visits WHERE visit_id = 'second'");
        assertEquals("len", current());
        put("stopped", CLIENT, time("2026-11-26T10:00:00Z"), true,
                answer("visit_type", "returning_client"), answer("prep_status", "discontinued_quit"));
        assertNull(current());
    }

    @Test
    public void unmatchedSelectionForeignSupplyAndPreferenceCannotEstablishCurrentMedicine() throws Exception {
        selected();
        supply("foreign", "different-synthetic-client", SUPPLIED, "len", "16-11-2026", "29");
        put("same-client-only-preference", CLIENT, SUPPLIED, true,
                answer("visit_type", "returning_client"), answer("prep_preferred_type", "len_injection"));
        assertNull(current());
        supply("own", CLIENT, SUPPLIED, "len", "16-11-2026", "29");
        assertEquals("len", current());
        assertNull(PrEPScreeningPriorSupply.currentMedicine(readable, CLIENT, DRAFT, "wrong-submission", NOW, CLINIC));
        assertNull(PrEPScreeningPriorSupply.currentMedicine(readable, CLIENT, "own", "own-submission", NOW, CLINIC));
    }

    @Test
    public void mismatchedPendingAndMissingDetailsWithholdEligibility() throws Exception {
        selected();
        String original = supply("only", CLIENT, SUPPLIED, "injectable", "16-11-2026", "29");
        sqlite.execSQL("UPDATE visits SET pre_processed = ? WHERE visit_id = 'only'",
                new Object[]{original.replace("injectable", "tdf_ftc")});
        assertNull(current());
        sqlite.execSQL("UPDATE visits SET pre_processed = '', processed = 1 WHERE visit_id = 'only'");
        assertEquals("injectable", current());
        sqlite.execSQL("DELETE FROM visit_details WHERE visit_id = 'only' AND visit_key = 'prep_days_supplied'");
        assertNull(current());
    }

    @Test
    public void lateDetailsAndTwoCompleteSuppliesOnTheSameClinicDayWithholdEligibility() throws Exception {
        selected();
        supply("first", CLIENT, SUPPLIED, "injectable", "16-11-2026", "29");
        assertEquals("injectable", current());
        sqlite.execSQL("UPDATE visit_details SET created_at = ? WHERE visit_id = 'first' AND visit_key = ?",
                new Object[]{SUPPLIED + 1, PrEPDispensing.DRUG});
        assertNull(current());
        sqlite.execSQL("UPDATE visit_details SET created_at = ? WHERE visit_id = 'first' AND visit_key = ?",
                new Object[]{SUPPLIED, PrEPDispensing.DRUG});
        assertEquals("injectable", current());

        supply("tied", CLIENT, SUPPLIED + 1000, "len", "16-11-2026", "29");
        assertNull(current());
        sqlite.execSQL("DELETE FROM visits WHERE visit_id = 'first'");
        assertEquals("len", current());
    }

    @Test
    public void selectedDraftMustBeOnTheSameClinicDay() throws Exception {
        supply("own", CLIENT, SUPPLIED, "len", "16-11-2026", "29");
        long draftTime = time("2026-11-28T22:30:00Z");
        put(DRAFT, CLIENT, draftTime, false, answer("visit_type", "returning_client"));
        assertEquals("len", current());

        long priorClinicDay = time("2026-11-28T20:30:00Z");
        sqlite.execSQL("UPDATE prep_visit_state SET saved_at = ? WHERE visit_id = ?",
                new Object[]{priorClinicDay, DRAFT});
        assertNull(current());
    }

    private String current() {
        long writes = DatabaseUtils.longForQuery(sqlite, "SELECT total_changes()", null);
        String code = PrEPScreeningPriorSupply.currentMedicine(readable, CLIENT, DRAFT, SUBMISSION, NOW, CLINIC);
        assertEquals(writes, DatabaseUtils.longForQuery(sqlite, "SELECT total_changes()", null));
        return code;
    }

    private void selected() throws Exception {
        put(DRAFT, CLIENT, NOW - 1000, false, answer("visit_type", "returning_client"),
                answer("prep_preferred_type", "len_injection"));
    }

    private String supply(String id, String client, long at, String medicine, String date, String days) throws Exception {
        return put(id, client, at, true, answer("visit_type", "returning_client"),
                answer("prep_status", "continuing"), answer(PrEPDispensing.DRUG, medicine),
                answer(PrEPDispensing.DATE, date), answer(PrEPDispensing.DAYS, days), answer(PrEPDispensing.PILLS, "31"));
    }

    private String put(String id, String client, long at, boolean submitted, Obs... observations) throws Exception {
        String submission = id + "-submission";
        Event event = new Event();
        event.setBaseEntityId(client);
        event.setFormSubmissionId(submission);
        event.setEventType(PrEP_FOLLOWUP_VISIT);
        event.setEventDate(new Date(at));
        for (Obs obs : observations) {
            event.addObs(obs);
            String key = obs.getFormSubmissionField();
            String raw = (String) obs.getValues().get(0);
            String normalized = PrEPDispensing.DATE.equals(key)
                    ? PrEPScreeningHivHistory.parseFormDate(raw).toString() : raw;
            sqlite.execSQL("INSERT INTO visit_details (visit_id, visit_key, details, json_details, created_at) "
                    + "VALUES (?, ?, ?, ?, ?)", new Object[]{id, key, normalized, GSON.toJson(obs), at});
        }
        // Match PrEPVisitInteractor.prepareReplacement for both persisted event snapshots.
        String eventDate = new DateTime(at, DateTimeZone.UTC).toString("yyyy-MM-dd'T'HH:mm:ss.SSSZZ");
        String json = new JSONObject(JsonFormUtils.gson.toJson(event)).put("eventDate", eventDate).toString();
        String pending = new JSONObject(GSON.toJson(event)).put("eventDate", eventDate).toString();
        sqlite.execSQL("INSERT INTO visits (visit_id, form_submission_id, base_entity_id, visit_type, "
                + "visit_date, visit_json, pre_processed, processed) VALUES (?, ?, ?, ?, ?, ?, ?, 0)",
                new Object[]{id, submission, client, PrEP_FOLLOWUP_VISIT, at, json, pending});
        sqlite.execSQL("INSERT INTO prep_visit_state VALUES (?, ?, ?)", new Object[]{id, at, submitted ? 1 : 0});
        return json;
    }

    private static Obs answer(String key, String value) {
        return new Obs("concept", "text", key, "", List.of(value), List.of(), null, key);
    }

    private static long time(String instant) {
        return Instant.parse(instant).toEpochMilli();
    }
}
