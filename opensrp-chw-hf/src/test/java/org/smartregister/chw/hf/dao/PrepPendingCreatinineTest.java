package org.smartregister.chw.hf.dao;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.kvp.util.Constants.TABLES.PREP_HEPATITIS_AND_CRCL_TEST_RESULTS;
import static org.smartregister.chw.kvp.util.PrEPVisitsUtil.TEST_RESULTS_EVENT;

import android.database.Cursor;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.smartregister.clientandeventmodel.Event;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class PrepPendingCreatinineTest {
    private static final String CLIENT = "synthetic-client-a";
    private static final String VISIT = "synthetic-visit-1";
    private static final String ROW_ID = VISIT + "-crcl";
    private static final String PRIMARY = "synthetic-source-a";
    private static final String COMPANION = UUID.nameUUIDFromBytes(
            ("prep:crcl:" + PRIMARY).getBytes(StandardCharsets.UTF_8)).toString();
    private static final String VISIT_INSTANT = "2026-11-01T09:00:00.000Z";
    private static final String CATEGORY = "less_than_60";

    private Cursor source;
    private JSONObject local;
    private JSONObject primary;
    private JSONObject companion;

    @Before
    public void setup() throws Exception {
        source = mock(Cursor.class);
        when(source.moveToFirst()).thenReturn(true);
        when(source.getString(0)).thenReturn(VISIT);
        when(source.getString(1)).thenReturn(PRIMARY);
        local = waitingScreening();
        primary = waitingScreening();
        companion = event(CLIENT, COMPANION, TEST_RESULTS_EVENT,
                obs("visit_id", ROW_ID), obs("test_type", "crcl"), obs("test_date", VISIT_INSTANT))
                .put("entityType", PREP_HEPATITIS_AND_CRCL_TEST_RESULTS);
    }

    @Test
    public void identifiesTheExactRecordedWaitAndPreservesTheProjectedInstant() {
        PrepPendingCreatinine.RecordedWait wait = read(pending());
        assertNotNull(wait);
        assertEquals(CLIENT, wait.specimen.clientId);
        assertEquals(ROW_ID, wait.specimen.rowId);
        assertEquals(VISIT, wait.sourceVisitId);
        assertEquals(PRIMARY, wait.sourceSubmissionId);
        assertEquals(COMPANION, wait.specimen.submissionId);
        assertEquals(VISIT_INSTANT, wait.specimen.date);
        assertFalse(wait.specimen.canEditCreatinineCategory());
    }

    @Test
    public void rejectsAReturnedNumericResultEvenWhenProjectionIsBlank() throws Exception {
        primary.getJSONArray("obs").put(1, obs("crcl_result_given", "yes"));
        primary.getJSONArray("obs").put(obs("prep_crcl_lab_ml_min", "45"));
        assertNull(read(pending()));
    }

    @Test
    public void rejectsAmbiguousAndConflictingSourceObservations() throws Exception {
        local.getJSONArray("obs").put(obs("crcl_result_given", "no"));
        assertNull(read(pending()));
        local = waitingScreening();
        primary.getJSONArray("obs").put(obs("crcl_results", CATEGORY));
        assertNull(read(pending()));
        primary = waitingScreening();
        when(source.moveToNext()).thenReturn(true);
        assertNull(read(pending()));
    }

    @Test
    public void rejectsDifferentSourceClientSpecimenOrDate() throws Exception {
        when(source.getString(1)).thenReturn("unrelated-source");
        assertNull(read(pending()));
        when(source.getString(1)).thenReturn(PRIMARY);
        companion.put("baseEntityId", "synthetic-other-client");
        assertNull(read(pending()));
        companion.put("baseEntityId", CLIENT);
        companion.getJSONArray("obs").put(0, obs("visit_id", "unrelated-crcl"));
        assertNull(read(pending()));
        companion.getJSONArray("obs").put(0, obs("visit_id", ROW_ID));
        companion.getJSONArray("obs").put(2, obs("test_date", "2026-11-28T09:00:00.000Z"));
        assertNull(read(pending()));
    }

    @Test
    public void refusesTheLegacyWriterForBlankAndCompletedUncodedValues() {
        for (PrepTestResults.Row specimen : new PrepTestResults.Row[]{pending(), row(COMPANION, "45")}) {
            Event event = categoryEvent();
            try {
                specimen.linkResult(event, CATEGORY);
                fail("Result recording must use the guarded writer");
            } catch (IllegalArgumentException expected) {
                assertNull(event.getFormSubmissionId());
                assertNull(event.getBaseEntityId());
            }
        }
    }

    @Test
    public void legacyEditKeepsTheOriginalDateAndRejectsAStaleRenderedSnapshot() {
        PrepTestResults.Row opened = row(COMPANION, CATEGORY);
        assertTrue(opened.canEditCreatinineCategory());
        assertTrue(opened.matchesCreatinineSelection(COMPANION, VISIT_INSTANT, CATEGORY));
        assertFalse(opened.matchesCreatinineSelection(COMPANION, VISIT_INSTANT, null));
        assertFalse(opened.matchesCreatinineSelection(COMPANION, "2026-11-02", CATEGORY));
        Event edit = opened.linkResult(categoryEvent(), "greater_than_60");
        Event retry = opened.linkResult(categoryEvent(), "greater_than_60");
        assertEquals(edit.getFormSubmissionId(), retry.getFormSubmissionId());
        assertEquals(CLIENT, edit.getBaseEntityId());
        assertTrue(edit.getObs().stream().anyMatch(obs -> "visit_id".equals(obs.getFieldCode())
                && ROW_ID.equals(obs.getValue())));
        assertTrue(edit.getObs().stream().anyMatch(obs -> "test_date".equals(obs.getFieldCode())
                && VISIT_INSTANT.equals(obs.getValue())));
        PrepTestResults.Row reopened = row(edit.getFormSubmissionId(), "greater_than_60");
        assertTrue(reopened.canEditCreatinineCategory());
        assertFalse(reopened.matchesCreatinineSelection(COMPANION, VISIT_INSTANT, CATEGORY));
    }

    @Test
    public void rejectsCompletedRowAsAWaitBeforeLookingUpItsSource() {
        assertNull(PrepPendingCreatinine.read(null, row(COMPANION, CATEGORY)));
    }

    private PrepPendingCreatinine.RecordedWait read(PrepTestResults.Row specimen) {
        when(source.getString(2)).thenReturn(local.toString());
        when(source.getString(3)).thenReturn(primary.toString());
        when(source.getString(4)).thenReturn(companion.toString());
        return PrepPendingCreatinine.readSource(specimen, source);
    }

    private static PrepTestResults.Row pending() {
        return row(COMPANION, null);
    }

    private static PrepTestResults.Row row(String revision, String result) {
        return new PrepTestResults.Row(CLIENT, ROW_ID, PrepTestResults.CRCL, revision, VISIT_INSTANT, result);
    }

    private static Event categoryEvent() {
        Event event = new Event();
        event.setEventType(PrepTestResults.EVENT_TYPE);
        return event;
    }

    private static JSONObject waitingScreening() throws Exception {
        return event(CLIENT, PRIMARY, PrEP_FOLLOWUP_VISIT, obs("tested_crcl", "yes"),
                obs("crcl_result_given", "no"), obs("crcl_test_date", "01-11-2026"));
    }

    private static JSONObject event(String client, String revision, String type, JSONObject... observations)
            throws Exception {
        JSONArray fields = new JSONArray();
        for (JSONObject observation : observations) {
            fields.put(observation);
        }
        return new JSONObject().put("baseEntityId", client).put("formSubmissionId", revision)
                .put("eventType", type).put("obs", fields);
    }

    private static JSONObject obs(String key, String value) throws Exception {
        return new JSONObject().put("fieldCode", key).put("formSubmissionField", key)
                .put("values", new JSONArray().put(value));
    }
}
