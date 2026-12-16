package org.smartregister.chw.hf.dao;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.smartregister.chw.hf.dao.PrepCreatinineResults.CollectionProvenance.EXPLICITLY_RECORDED;
import static org.smartregister.chw.hf.dao.PrepCreatinineResults.CollectionProvenance.PROVIDER_DOCUMENTED;
import static org.smartregister.chw.hf.dao.PrepCreatinineResults.SpecimenStatus.COMPLETED;
import static org.smartregister.chw.hf.dao.PrepCreatinineResults.SpecimenStatus.LOST;
import static org.smartregister.chw.hf.dao.PrepCreatinineResults.SpecimenStatus.PENDING;

import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.smartregister.chw.hf.dao.PrepCreatinineResults.CollectionProvenance;
import org.smartregister.chw.hf.dao.PrepCreatinineResults.Result;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult;
import org.smartregister.chw.hf.dao.PrepCreatinineResults.Selection;
import org.smartregister.chw.hf.dao.PrepCreatinineResults.Submission;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

public class PrepCreatinineResultsTest {
    private static final String CLIENT = "synthetic-client";
    private static final String RAW_VISIT_DATE = "2026-11-12T08:00:00.000Z";
    private static final LocalDate COLLECTION = new LocalDate(2026, 11, 10);
    private static final LocalDate ENTRY = new LocalDate(2026, 11, 15);

    @Test
    public void savedSerumResultDoesNotRoundAcrossTheOralThreshold() {
        Result low = new Result("serum_cg", "mg_dl", "1", "59.999", "68", "male", "59.999", "below_60");
        Result boundary = new Result("serum_cg", "mg_dl", "1", "60", "68", "male", "60", "at_least_60");
        assertEquals("<60", low.displayedClearance());
        assertEquals("60.00", boundary.displayedClearance());
        assertEquals("59.999", low.clearanceMlMin);
    }

    @Test
    public void savesExplicitCollectionDayInsteadOfReportVisitOrEntryDay() throws Exception {
        MemoryStore store = new MemoryStore();
        Selection opened = store.pending("a", null, null);
        JSONObject form = lab("10-11-2026", "yes", "59.999");
        input(form, "report_date", "12-11-2026");
        input(form, "entry_day", "15-11-2026");
        Selection saved = save(store, opened, form);
        assertEquals(COLLECTION, saved.collectionDay);
        assertEquals(PROVIDER_DOCUMENTED, saved.collectionProvenance);
        assertEquals("59.999", saved.result.clearanceMlMin);
        assertEquals("59.999", saved.result.displayedClearance());
        assertEquals("below_60", saved.result.outcome);
        assertEquals(RAW_VISIT_DATE, saved.projectedDate);
        assertEquals(opened.visit, saved.visit);
        assertEquals(opened.source, saved.source);
        assertEquals(opened.revision, saved.previousRevision);
        assertEquals(COMPLETED, saved.status);
        assertSame(saved, PrepCreatinineResults.readSelected(store, store.find(CLIENT, opened.row)));
    }

    @Test
    public void usesOnlyAnExplicitlySavedDateOnTheSelectedSpecimen() throws Exception {
        MemoryStore store = new MemoryStore();
        Selection savedDate = store.pending("a", "specimen-A", COLLECTION);
        JSONObject form = lab("15-11-2026", "no", "60.00");
        Selection saved = save(store, savedDate, form);
        assertEquals(COLLECTION, saved.collectionDay);
        assertEquals(EXPLICITLY_RECORDED, saved.collectionProvenance);
        assertEquals("60.00", saved.result.raw);
        assertEquals("60", saved.result.clearanceMlMin);
        assertEquals("at_least_60", saved.result.outcome);
        JSONObject prepared = prepare(saved);
        assertEquals("toaster_notes", field(prepared, "prep_crcl_collection_day").getString("type"));
        assertTrue(field(prepared, "prep_crcl_collection_day").getString("text").endsWith("10-11-2026"));
        assertNull(field(prepared, "prep_crcl_collection_documented"));
        assertEquals("60.00", field(prepared, "prep_crcl_lab_ml_min").getString("value"));
    }

    @Test
    public void refusesMissingDefaultOnlyUndocumentedAndFutureCollectionDates() throws Exception {
        MemoryStore store = new MemoryStore();
        Selection opened = store.pending("a", null, null);
        JSONObject prepared = prepare(opened);
        assertEquals("date_picker", field(prepared, "prep_crcl_collection_day").getString("type"));
        assertFalse(field(prepared, "prep_crcl_collection_day").has("value"));
        assertFalse(field(prepared, "prep_crcl_collection_documented").has("value"));
        for (JSONObject form : new JSONObject[]{lab("", "yes", "58"), lab("15-11-2026", "", "58"),
                lab("12-11-2026", "no", "58"), lab("16-11-2026", "yes", "58"),
                lab("10-11-26", "yes", "58")}) {
            refuse(() -> save(store, opened, form));
        }
        assertEquals(0, store.calls);
        assertEquals(PENDING, store.states.get(opened.row).status);
        assertEquals("unknown", opened.collectionLabel("unknown"));
        assertEquals("unavailable", opened.identifierLabel("unavailable"));
    }

    @Test
    public void selectsEitherOfTwoSameDayRowsAndPreservesTheOther() throws Exception {
        for (boolean chooseFirst : new boolean[]{true, false}) {
            MemoryStore store = new MemoryStore();
            Selection first = store.pending("a", "specimen-A", COLLECTION);
            Selection second = store.pending("b", "specimen-B", COLLECTION);
            assertEquals(first.collectionLabel("unknown"), second.collectionLabel("unknown"));
            assertEquals("specimen-A", first.identifierLabel("unavailable"));
            assertEquals("specimen-B", second.identifierLabel("unavailable"));
            Selection intended = chooseFirst ? first : second;
            Selection other = chooseFirst ? second : first;
            JSONObject form = lab("", "", "77");
            Selection restarted = roundTrip(intended);
            Selection saved = save(store, restarted, form);
            assertEquals(intended.row, saved.row);
            assertEquals(intended.specimenIdentifier, saved.specimenIdentifier);
            assertSame(other, PrepCreatinineResults.readSelected(store, store.find(CLIENT, other.row)));
            assertTrue(other.canEdit());
            assertEquals(2, store.states.size());
            assertSame(saved, save(store, restarted, form));
            refuse(() -> save(store, restarted, lab("", "", "47")));
            assertEquals(1, store.calls);

            MemoryStore replayed = new MemoryStore();
            replayed.put(roundTrip(saved));
            replayed.put(roundTrip(other));
            assertEquals(saved.revision, save(replayed, restarted, form).revision);
            refuse(() -> save(replayed, restarted, lab("", "", "47")));
            assertEquals(PENDING, replayed.states.get(other.row).status);
            assertEquals(0, replayed.calls);
        }
    }

    @Test
    public void rejectsAnOpenEditorAfterLabConfirmedLossAndLeavesPendingAndReplacementSeparate() throws Exception {
        MemoryStore store = new MemoryStore();
        Selection original = store.pending("a", "specimen-A", COLLECTION);
        Selection other = store.pending("b", null, COLLECTION);
        Selection lost = new Selection(row(CLIENT, original.row, "lost-revision", null),
                original.visit, original.source, original.specimenIdentifier, original.collectionDay,
                original.collectionProvenance, LOST, null, original.revision, false);
        store.put(lost);
        Selection replacement = store.pending("replacement", "specimen-C", new LocalDate(2026, 11, 14));
        assertFalse(PrepCreatinineResults.readSelected(store, store.find(CLIENT, original.row)).canEdit());
        assertFalse(lost.matchesRenderedSelection(original));
        refuse(() -> save(store, roundTrip(original), lab("", "", "61")));
        assertEquals(0, store.calls);
        assertSame(lost, store.states.get(original.row));
        assertTrue(other.canEdit());
        assertEquals("unavailable", other.identifierLabel("unavailable"));
        Selection saved = save(store, replacement, lab("", "", "73"));
        assertEquals(new LocalDate(2026, 11, 14), saved.collectionDay);
        assertEquals(replacement.visit, saved.visit);
        assertSame(other, store.states.get(other.row));
        assertEquals(3, store.states.size());
    }

    @Test
    public void rejectsWrongClientRowVisitSourceAndRevisionWithoutCallingWriter() throws Exception {
        MemoryStore store = new MemoryStore();
        Selection correct = store.pending("a", "specimen-A", COLLECTION);
        PrepTestResults.Row selected = store.find(CLIENT, correct.row);
        for (Selection altered : new Selection[]{
                pending(row("other-client", correct.row, correct.revision, null), correct.visit, correct.source,
                        correct.specimenIdentifier, COLLECTION),
                pending(row(CLIENT, "other-row", correct.revision, null), correct.visit, correct.source,
                        correct.specimenIdentifier, COLLECTION),
                pending(selected, "other-visit", correct.source, correct.specimenIdentifier, COLLECTION),
                pending(selected, correct.visit, "other-source", correct.specimenIdentifier, COLLECTION),
                pending(row(CLIENT, correct.row, "stale-revision", null), correct.visit, correct.source,
                        correct.specimenIdentifier, COLLECTION)}) {
            assertFalse(correct.matchesRenderedSelection(altered));
            refuse(() -> save(store, altered, lab("", "", "61")));
        }
        assertEquals(0, store.calls);
    }

    @Test
    public void refusesMissingWriterOrAnAcknowledgmentWithoutVerifiedReadback() throws Exception {
        MemoryStore store = new MemoryStore();
        Selection opened = store.pending("a", "specimen-A", COLLECTION);
        JSONObject form = lab("", "", "61");
        refuse(() -> PrepCreatinineResults.save(null, store, opened, form, ENTRY));
        store.acknowledgeOnly = true;
        refuse(() -> save(store, opened, form));
        assertSame(opened, store.states.get(opened.row));
    }

    @Test
    public void pendingProfileRequiresLabClearanceAndRejectsSerumOnAnOldCallback() throws Exception {
        MemoryStore store = new MemoryStore();
        Selection selected = store.pending("pending", "identity", COLLECTION);
        JSONObject prepared = prepare(selected);
        assertNull(field(prepared, "prep_crcl_method"));
        assertNull(field(prepared, "prep_crcl_serum_unit"));
        assertFalse(field(prepared, "prep_crcl_lab_ml_min").has("value"));
        refuse(() -> save(store, selected, prepared));
        input(prepared, "prep_crcl_lab_ml_min", "59.9");
        field(prepared, "prep_crcl_lab_ml_min").put("is_visible", false);
        refuse(() -> save(store, selected, prepared));
        field(prepared, "prep_crcl_lab_ml_min").remove("is_visible");
        input(prepared, "prep_crcl_method", "serum");
        refuse(() -> save(store, selected, prepared));
        input(prepared, "prep_crcl_method", "lab");
        Selection saved = save(store, selected, prepared);
        assertEquals("lab", saved.result.method);
        assertEquals("ml_min", saved.result.unit);
        assertEquals("59.9", saved.result.raw);
        assertEquals("below_60", saved.result.outcome);
        assertEquals(selected.revision, saved.previousRevision);
        assertEquals(1, store.calls);
    }

    @Test
    public void reopensBothOriginalSerumUnitsAndPreservesThemOnUnrelatedEdits() throws Exception {
        for (String unit : new String[]{"umol_l", "mg_dl"}) {
            MemoryStore store = new MemoryStore();
            boolean micromoles = "umol_l".equals(unit);
            String raw = micromoles ? "88.4" : "1.0";
            String clearance = PrEPScreeningCreatinineResult.canonicalClearance(
                    "serum", "", "39", "female", "60.00", unit, raw, raw);
            Result result = new Result("serum", unit, raw, "60.00", "39", "female", clearance, "at_least_60");
            Selection saved = new Selection(row(CLIENT, "serum-crcl", "serum-revision", clearance),
                    "visit", "source", "specimen-A", COLLECTION, EXPLICITLY_RECORDED, COMPLETED,
                    result, "pending-revision", true);
            store.put(saved);
            JSONObject reopened = prepare(roundTrip(saved));
            assertNull(field(reopened, "prep_crcl_method"));
            assertNull(field(reopened, "prep_crcl_lab_ml_min"));
            assertEquals(unit, field(reopened, "prep_crcl_serum_unit").getString("value"));
            assertEquals(raw, field(reopened, micromoles ? "prep_crcl_serum_umol_l" : "prep_crcl_serum_mg_dl").getString("value"));
            assertEquals("71.54", saved.result.displayedClearance());
            input(reopened, "unrelated", "unchanged specimen");
            assertSame(saved, save(store, roundTrip(saved), reopened));
            input(reopened, "prep_crcl_method", "lab");
            refuse(() -> save(store, saved, reopened));
            assertEquals(0, store.calls);
        }
    }

    @Test
    public void keepsLegacyFormAndHistoricalCategoriesIndependent() throws Exception {
        JSONObject legacy = prepare(null);
        assertNull(field(legacy, "prep_crcl_method"));
        assertEquals("crcl_results", field(legacy, "crcl_results").getString("openmrs_entity_id"));
        assertTrue(row(CLIENT, "legacy", "r", "less_than_60").canEditCreatinineCategory());
        assertFalse(row(CLIENT, "legacy", "r", "3.14").canEditCreatinineCategory());
    }

    private static Selection save(MemoryStore store, Selection selection, JSONObject form) throws Exception {
        return PrepCreatinineResults.save(store, store, selection, form, ENTRY);
    }

    private static JSONObject prepare(Selection selected) throws Exception {
        JSONObject form = new JSONObject(new String(Files.readAllBytes(Paths.get(
                "src/main/assets/json.form/prep_crcl_results.json")), StandardCharsets.UTF_8));
        PrepCreatinineResults.prepareForm(form, selected, ENTRY);
        return form;
    }

    private static JSONObject lab(String date, String documented, String result) throws Exception {
        JSONObject form = new JSONObject().put("encounter_type", PrepTestResults.EVENT_TYPE)
                .put("step1", new JSONObject().put("fields", new JSONArray()));
        input(form, "prep_crcl_collection_day", date);
        input(form, "prep_crcl_collection_documented", documented);
        input(form, "prep_crcl_method", "lab");
        input(form, "prep_crcl_lab_ml_min", result);
        return form;
    }

    private static void input(JSONObject form, String key, String value) throws Exception {
        JSONObject field = field(form, key);
        if (field == null) {
            form.getJSONObject("step1").getJSONArray("fields").put(new JSONObject().put("key", key).put("value", value));
        } else {
            field.put("value", value);
        }
    }

    private static JSONObject field(JSONObject form, String key) throws Exception {
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        for (int i = 0; i < fields.length(); i++) {
            if (key.equals(fields.getJSONObject(i).getString("key"))) {
                return fields.getJSONObject(i);
            }
        }
        return null;
    }

    private static Selection roundTrip(Selection selection) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream writer = new ObjectOutputStream(bytes)) {
            writer.writeObject(selection);
        }
        try (ObjectInputStream reader = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return (Selection) reader.readObject();
        }
    }

    private static void refuse(Attempt attempt) throws Exception {
        try {
            attempt.run();
            fail("Expected to refuse the creatinine submission");
        } catch (IllegalStateException | IllegalArgumentException expected) {
            // No valid result reaches the caller.
        }
    }

    private interface Attempt {
        void run() throws Exception;
    }

    private static PrepTestResults.Row row(String client, String row, String revision, String raw) {
        return PrepTestResults.renderedCreatinine(client, row, revision, RAW_VISIT_DATE, raw);
    }

    private static Selection pending(PrepTestResults.Row row, String visit, String source, String identifier,
                                     LocalDate date) {
        CollectionProvenance provenance = date == null ? null : EXPLICITLY_RECORDED;
        return new Selection(row, visit, source, identifier, date, provenance, PENDING, null, null, false);
    }

    private static final class MemoryStore implements PrepCreatinineResults.Store, PrepCreatinineResults.Rows {
        final Map<String, Selection> states = new HashMap<>();
        int calls;
        boolean acknowledgeOnly;

        Selection pending(String label, String identifier, LocalDate date) {
            Selection state = PrepCreatinineResultsTest.pending(row(CLIENT, label + "-crcl", "open-" + label, null),
                    label, "source-" + label, identifier, date);
            put(state);
            return state;
        }

        void put(Selection state) {
            states.put(state.row, state);
        }

        @Override
        public PrepTestResults.Row find(String client, String rowId) {
            Selection state = states.get(rowId);
            return state == null || !state.client.equals(client) ? null
                    : row(client, state.row, state.revision, state.projectedResult);
        }

        @Override
        public Selection read(PrepTestResults.Row row) {
            return states.get(row.rowId);
        }

        @Override
        public String complete(Submission submission) {
            calls++;
            Selection expected = submission.selected;
            Selection current = states.get(expected.row);
            if (current == null || !current.revision.equals(expected.revision) || !current.canEdit()) {
                return null;
            }
            String newRevision = "commit-" + calls;
            if (!acknowledgeOnly) {
                put(new Selection(row(current.client, current.row, newRevision, submission.result.clearanceMlMin),
                        current.visit, current.source, current.specimenIdentifier, submission.collectionDay,
                        submission.collectionProvenance, COMPLETED, submission.result, current.revision, true));
            }
            return newRevision;
        }
    }
}
