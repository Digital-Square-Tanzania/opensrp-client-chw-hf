package org.smartregister.chw.hf.sync.utils;

import android.database.Cursor;

import com.google.gson.Gson;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.smartregister.chw.hf.dao.PrepCreatinineResults;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineRestrictionEvidence.Evidence;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineSpecimens.ResultSource;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineSpecimens.State;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Collections;
import java.util.Date;
import java.util.HashSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.CAPTURE;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.CLEARANCE;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.COLLECTION_DAY;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.DOCUMENTED;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.OUTCOME;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.TARGET;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineRegistration.LINK_VISIT;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineRestrictionEvidence.Finding.ABSENT;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineRestrictionEvidence.Finding.PRESENT;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineRestrictionEvidence.Finding.UNKNOWN;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.kvp.util.Constants.TABLES.PREP_HEPATITIS_AND_CRCL_TEST_RESULTS;
import static org.smartregister.chw.kvp.util.PrEPVisitsUtil.TEST_RESULTS_EVENT;

public class PrEPCreatinineRestrictionEvidenceTest {
    private static final Gson GSON = new Gson();
    private static final String CLIENT = "synthetic-client";
    private static final String VISIT = "current-visit";
    private static final String SUBMISSION = "current-submission";
    private static final LocalDate TODAY = new LocalDate(2026, 2, 28);
    private static final DateTimeZone CLINIC = DateTimeZone.forID("Africa/Dar_es_Salaam");

    private SQLiteDatabase db;
    private VisitRepository repository;

    @Before
    public void open() {
        assumeTrue("Run with the host SQLite adapter via the focused runner",
                Boolean.getBoolean("prep.renal.restriction.host"));
        db = SQLiteDatabase.openDatabase(":memory:", "", null, 0, null);
        repository = new VisitRepository() {
            @Override public SQLiteDatabase getReadableDatabase() {
                return db;
            }
        };
        VisitRepository.createTable(db);
        VisitDetailsRepository.createTable(db);
        db.execSQL("CREATE TABLE prep_visit_state(visit_id TEXT PRIMARY KEY, saved_at INTEGER, submitted INTEGER)");
        db.execSQL("CREATE TABLE event(formSubmissionId TEXT, baseEntityId TEXT, eventType TEXT, json TEXT)");
    }

    @After
    public void close() {
        if (db != null) {
            db.close();
        }
    }

    @Test
    public void current45ProvesLowClearanceAndIndependentDiabetesReason() throws Exception {
        Event screening = current("no_disease", true);
        capture(screening, TODAY, "45", null);
        Evidence evidence = evaluate(save(screening, VISIT, false, false));
        assertEquals(PRESENT, evidence.kidneyDiseaseOrLowClearance);
        assertEquals(PRESENT, evidence.diabetesWithoutQualifyingClearance);
        assertEquals("45", evidence.numericKidneyEvidence.clearanceMlMin);
        assertEquals(TODAY, evidence.numericKidneyEvidence.collectionDay);
        assertEquals(SUBMISSION, evidence.numericKidneyEvidence.resultSubmissionId);
    }

    @Test
    public void noResultAndKnownDiseaseCanEachProveTheirReason() throws Exception {
        Evidence known = evaluate(save(current("not_treated", false), VISIT, false, false));
        assertEquals(PRESENT, known.kidneyDiseaseOrLowClearance);
        assertEquals("not_treated", known.knownKidneyDiseaseCode);
        assertEquals(ABSENT, known.diabetesWithoutQualifyingClearance);
        Evidence diabetic = evaluate(save(current(null, true), VISIT, false, false));
        assertEquals(UNKNOWN, diabetic.kidneyDiseaseOrLowClearance);
        assertEquals(PRESENT, diabetic.diabetesWithoutQualifyingClearance);
        assertEquals("already_has_diabetes", diabetic.diabetesAssessmentCode);
    }

    @Test
    public void current60IsQualifyingAndDoesNotProveKidneyReason() throws Exception {
        Event screening = current("no_disease", true);
        capture(screening, TODAY, "60", null);
        Evidence evidence = evaluate(save(screening, VISIT, false, false));
        assertEquals(ABSENT, evidence.kidneyDiseaseOrLowClearance);
        assertEquals(ABSENT, evidence.diabetesWithoutQualifyingClearance);
        assertEquals("60", evidence.qualifyingDiabetesEvidence.clearanceMlMin);
    }

    @Test
    public void current90SupersedesPriorLowForTheNumericBranchOnly() throws Exception {
        historical("old", CLIENT, TODAY.minusMonths(1), "45");
        Event screening = current("treated", true);
        capture(screening, TODAY, "90", null);
        Evidence evidence = evaluate(save(screening, VISIT, false, false));
        assertEquals(PRESENT, evidence.kidneyDiseaseOrLowClearance);
        assertEquals("treated", evidence.knownKidneyDiseaseCode);
        assertEquals("90", evidence.numericKidneyEvidence.clearanceMlMin);
        assertEquals(ABSENT, evidence.diabetesWithoutQualifyingClearance);
    }

    @Test
    public void eligiblePriorUsesDocumentedCollectionAndExactResultRevision() throws Exception {
        State result = historical("prior", CLIENT, new LocalDate(2025, 9, 1), "60");
        Evidence evidence = evaluate(save(current("no_disease", true), VISIT, false, false));
        assertEquals(ABSENT, evidence.diabetesWithoutQualifyingClearance);
        assertEquals(new LocalDate(2025, 9, 1), evidence.qualifyingDiabetesEvidence.collectionDay);
        assertEquals(result.selection.revision, evidence.qualifyingDiabetesEvidence.specimenRevision);
        assertEquals(result.resultSource.submissionId, evidence.qualifyingDiabetesEvidence.resultSubmissionId);
    }

    @Test
    public void downloadedPriorRequiresBothExactEventLinksAndEvaluationWritesNothing() throws Exception {
        State prior = historical("downloaded", CLIENT, TODAY.minusDays(5), "90");
        db.execSQL("DELETE FROM visits WHERE visit_id = ?", new Object[]{prior.selection.sourceVisitId});
        Visit draft = save(current("no_disease", true), VISIT, false, false);
        long before = changes();
        assertEquals(ABSENT, evaluate(draft).diabetesWithoutQualifyingClearance);
        assertEquals(before, changes());
        db.execSQL("DELETE FROM event WHERE formSubmissionId = ?",
                new Object[]{PrEPCreatinineRegistration.derivedCompanion(prior.selection.sourceSubmissionId)});
        assertEquals(UNKNOWN, evaluate(draft).diabetesWithoutQualifyingClearance);
    }

    @Test
    public void returnedResultFromLaterScreeningBindsTheExactEarlierPendingRevision() throws Exception {
        LocalDate collected = TODAY.minusDays(7);
        State pending = priorPending("pending-origin", CLIENT, collected);
        String visit = "returned-result";
        String submission = "returned-result-submission";
        Event screening = event(CLIENT, submission, TODAY.minusDays(1));
        capture(screening, null, "90", pending.selection.revision);
        screening.addDetails(LINK_VISIT, visit);
        save(screening, visit, true, true);
        queue(screening);
        PrepCreatinineResults.Result input = new PrepCreatinineResults.Result(
                "lab", "ml_min", "90", null, null, null, "90", "at_least_60");
        State result = PrEPCreatinineSpecimens.recordProcessedResult(db, pending.selection, collected.toString(), "lab",
                "90", new ResultSource(visit, submission, screening.getEventDate().getTime(), input.outcome, input), true);
        Event companion = companion(CLIENT, visit, submission, TODAY.minusDays(1), PrEPCreatinineMutation.EVENT_TYPE);
        companion.addDetails(TARGET, pending.selection.revision);
        companion.addDetails(PrEPCreatinineMutation.TARGET,
                PrEPCreatinineMutation.identity(pending.selection, result.selection.revision)
                        .put("collection", collected.toString()).put("documented", false)
                        .put("result", PrEPCreatinineResultPayload.encode(input)).toString());
        queue(companion);
        Visit draft = save(current("no_disease", true), VISIT, false, false);
        Evidence evidence = evaluate(draft);
        assertEquals(ABSENT, evidence.diabetesWithoutQualifyingClearance);
        assertEquals(result.selection.revision, evidence.qualifyingDiabetesEvidence.specimenRevision);
        assertEquals(visit, evidence.qualifyingDiabetesEvidence.resultVisitId);
        PrEPCreatinineRestrictionEvidence.Measurement history = PrEPCreatinineRestrictionEvidence.selectedHistory(
                repository, CLIENT, visit, submission, screening.getEventDate().getTime());
        assertEquals(result.selection.revision, history.specimenRevision);
        assertEquals(collected, history.collectionDay);
        db.execSQL("DELETE FROM event WHERE formSubmissionId = ?", new Object[]{companion.getFormSubmissionId()});
        companion.addDetails(TARGET, "unrelated-pending-revision");
        queue(companion);
        assertEquals(UNKNOWN, evaluate(draft).diabetesWithoutQualifyingClearance);
        assertNull(PrEPCreatinineRestrictionEvidence.selectedHistory(
                repository, CLIENT, visit, submission, screening.getEventDate().getTime()));
    }

    @Test
    public void profileWriterQualifiesOnlyWithItsExactQueuedOperation() throws Exception {
        LocalDate collected = TODAY.minusDays(6);
        State pending = priorPending("profile-origin", CLIENT, collected);
        db.execSQL("CREATE TABLE ec_prep_hepatitis_and_crcl_test_results"
                + " (entity_id TEXT, base_entity_id TEXT, test_type TEXT, form_submission_id TEXT, test_date TEXT, test_results TEXT)");
        db.execSQL("INSERT INTO ec_prep_hepatitis_and_crcl_test_results VALUES(?,?,'crcl',?,'26-02-2026',NULL)",
                new Object[]{CLIENT, pending.selection.specimenId,
                        PrEPCreatinineRegistration.derivedCompanion(pending.selection.sourceSubmissionId)});
        PrepTestResults.Row projection = PrepTestResults.find(db, CLIENT, pending.selection.specimenId, PrepTestResults.CRCL);
        PrEPCreatinineProfileStore store = new PrEPCreatinineProfileStore(db, this::queue,
                () -> instant(TODAY.minusDays(1)).getTime());
        JSONArray fields = new JSONArray();
        for (String[] field : new String[][]{{"prep_crcl_method", "lab"}, {"prep_crcl_lab_ml_min", "90"},
                {DOCUMENTED, "yes"}, {COLLECTION_DAY, DateTimeFormat.forPattern("dd-MM-yyyy").print(collected)}}) {
            fields.put(new JSONObject().put("key", field[0]).put("value", field[1]));
        }
        JSONObject form = new JSONObject().put("encounter_type", PrepTestResults.EVENT_TYPE)
                .put("step1", new JSONObject().put("fields", fields));
        PrepCreatinineResults.Selection saved = PrepCreatinineResults.save(store, (client, row) -> projection,
                store.read(projection), form, TODAY.minusDays(1));
        Visit draft = save(current("no_disease", true), VISIT, false, false);
        Evidence evidence = evaluate(draft);
        assertEquals(ABSENT, evidence.diabetesWithoutQualifyingClearance);
        assertEquals(saved.revision, evidence.qualifyingDiabetesEvidence.resultSubmissionId);
        db.execSQL("DELETE FROM event WHERE formSubmissionId = ?", new Object[]{saved.revision});
        assertEquals(UNKNOWN, evaluate(draft).diabetesWithoutQualifyingClearance);
    }

    @Test
    public void sixMonthsDueOnCalendarBoundaryIncludingEndOfMonth() throws Exception {
        historical("boundary", CLIENT, new LocalDate(2025, 8, 31), "60");
        historical("old", CLIENT, new LocalDate(2025, 8, 1), "90");
        Visit draft = save(current("no_disease", true), VISIT, false, false);
        Evidence evidence = evaluate(draft);
        assertEquals(PRESENT, evidence.diabetesWithoutQualifyingClearance);
        assertNull(evidence.qualifyingDiabetesEvidence);
        assertEquals("60", evidence.numericKidneyEvidence.clearanceMlMin);
    }

    @Test
    public void carriedScreeningUsesTheCurrentClinicDayForClearanceExpiry() throws Exception {
        LocalDate followingDay = TODAY.plusDays(1);
        historical("expiring", CLIENT, followingDay.minusMonths(6), "60");
        Visit draft = save(current("no_disease", true), VISIT, false, false);
        Event event = GSON.fromJson(draft.getJson(), Event.class);
        assertEquals(ABSENT, evaluate(draft, event).diabetesWithoutQualifyingClearance);
        Evidence carried = PrEPCreatinineRestrictionEvidence.evaluate(
                repository, draft, event, draft.getVisitDetails(), TODAY, followingDay);
        assertEquals(PRESENT, carried.diabetesWithoutQualifyingClearance);
        assertNull(carried.qualifyingDiabetesEvidence);
        assertEquals("60", carried.numericKidneyEvidence.clearanceMlMin);
    }

    @Test
    public void foreignResultAndStaleCurrentSelectionCannotQualify() throws Exception {
        historical("foreign", "another-client", TODAY.minusMonths(1), "90");
        Visit draft = save(current("no_disease", true), VISIT, false, false);
        assertEquals(PRESENT, evaluate(draft).diabetesWithoutQualifyingClearance);
        Event wrong = GSON.fromJson(draft.getJson(), Event.class);
        wrong.setBaseEntityId("another-client");
        assertEquals(UNKNOWN, evaluate(draft, wrong).diabetesWithoutQualifyingClearance);
        wrong.setBaseEntityId(CLIENT);
        wrong.setFormSubmissionId("another-revision");
        assertEquals(UNKNOWN, evaluate(draft, wrong).diabetesWithoutQualifyingClearance);
    }

    @Test
    public void wrongHistoricalRevisionAndUnsubmittedHistoryRemainUnknown() throws Exception {
        State wrong = historical("wrong", CLIENT, TODAY.minusMonths(1), "90");
        Visit draft = save(current("no_disease", true), VISIT, false, false);
        db.execSQL("UPDATE prep_visit_state SET submitted = 0 WHERE visit_id = ?",
                new Object[]{wrong.selection.sourceVisitId});
        assertEquals(UNKNOWN, evaluate(draft).diabetesWithoutQualifyingClearance);
        db.execSQL("UPDATE prep_visit_state SET submitted = 1 WHERE visit_id = ?",
                new Object[]{wrong.selection.sourceVisitId});
        db.execSQL("UPDATE visits SET form_submission_id = 'other-revision' WHERE visit_id = ?",
                new Object[]{wrong.selection.sourceVisitId});
        assertEquals(UNKNOWN, evaluate(draft).diabetesWithoutQualifyingClearance);
        assertNull(evaluate(draft).qualifyingDiabetesEvidence);
    }

    @Test
    public void duplicateSourceEventCannotQualifyAndKnownDiseaseSurvives() throws Exception {
        State prior = historical("duplicate", CLIENT, TODAY.minusMonths(1), "90");
        db.execSQL("INSERT INTO event SELECT * FROM event WHERE formSubmissionId = ?",
                new Object[]{prior.resultSource.submissionId});
        Evidence evidence = evaluate(save(current("treated", true), VISIT, false, false));
        assertEquals(PRESENT, evidence.kidneyDiseaseOrLowClearance);
        assertEquals(UNKNOWN, evidence.diabetesWithoutQualifyingClearance);
    }

    @Test
    public void pendingAndUnknownOrFutureCollectionAreDistinct() throws Exception {
        State pending = priorPending("waiting", CLIENT, TODAY.minusDays(7));
        Event screening = current("no_disease", true);
        capture(screening, null, null, pending.selection.revision);
        assertEquals(PRESENT, evaluate(save(screening, VISIT, false, false)).diabetesWithoutQualifyingClearance);

        Event future = current("no_disease", true);
        capture(future, null, "90", pending.selection.revision);
        remove(future, COLLECTION_DAY);
        concept(future, DOCUMENTED, "yes");
        obs(future, COLLECTION_DAY, COLLECTION_DAY, "formsubmissionField", "01-03-2026");
        assertEquals(UNKNOWN, evaluate(save(future, VISIT, false, false)).diabetesWithoutQualifyingClearance);

        Event unknown = current("no_disease", true);
        capture(unknown, null, "90", pending.selection.revision);
        remove(unknown, COLLECTION_DAY);
        assertEquals(UNKNOWN, evaluate(save(unknown, VISIT, false, false)).diabetesWithoutQualifyingClearance);
    }

    @Test
    public void inheritedCollectionRequiresExactPendingAndCannotRefreshAnOldMeasurement() throws Exception {
        State pending = priorPending("inherited", CLIENT, TODAY.minusMonths(7));
        Event screening = current("no_disease", true);
        capture(screening, null, "90", pending.selection.revision);
        Visit draft = save(screening, VISIT, false, false);
        Evidence evidence = evaluate(draft);
        assertEquals(PRESENT, evidence.diabetesWithoutQualifyingClearance);
        assertEquals(TODAY.minusMonths(7), evidence.numericKidneyEvidence.collectionDay);
        assertEquals(ABSENT, evidence.kidneyDiseaseOrLowClearance);
        PrEPCreatinineSpecimens.markLost(db, pending.selection);
        assertEquals(UNKNOWN, evaluate(draft).diabetesWithoutQualifyingClearance);
    }

    @Test
    public void submittedSnapshotAndUnlinkedLabelsRemainDistinct() throws Exception {
        Visit submitted = save(current(null, true), VISIT, true, false);
        assertEquals(PRESENT, evaluate(submitted).diabetesWithoutQualifyingClearance);
        Event legacy = current("treated", true);
        concept(legacy, "tested_crcl", "yes");
        concept(legacy, "crcl_result_given", "yes");
        concept(legacy, "crcl_results", "more_than_60");
        Evidence evidence = evaluate(save(legacy, VISIT, false, false));
        assertEquals(PRESENT, evidence.kidneyDiseaseOrLowClearance);
        assertEquals(UNKNOWN, evidence.diabetesWithoutQualifyingClearance);
    }

    @Test
    public void duplicateOrStaleCurrentResultRowsCannotSupplyClearance() throws Exception {
        Event screening = current("no_disease", true);
        capture(screening, TODAY, "90", null);
        Visit draft = save(screening, VISIT, false, false);
        VisitDetail row = draft.getVisitDetails().get(CLEARANCE).get(0);
        row.setUpdatedAt(instant(TODAY.minusDays(1)));
        assertEquals(UNKNOWN, evaluate(draft).diabetesWithoutQualifyingClearance);
        row.setUpdatedAt(instant(TODAY));
        draft.getVisitDetails().put(CLEARANCE, java.util.Arrays.asList(row, row));
        assertEquals(UNKNOWN, evaluate(draft).diabetesWithoutQualifyingClearance);
    }

    @Test
    public void knownDiabetesCannotBeSynthesizedFromAStaleAssessment() throws Exception {
        Visit draft = save(current("treated", true), VISIT, false, false);
        db.execSQL("UPDATE visit_details SET details = 'not_screened' WHERE visit_key = 'diabetes_screening'");
        Evidence evidence = evaluate(draft);
        assertEquals(PRESENT, evidence.kidneyDiseaseOrLowClearance);
        assertEquals(UNKNOWN, evidence.diabetesWithoutQualifyingClearance);
    }

    private Evidence evaluate(Visit draft) {
        return evaluate(draft, GSON.fromJson(draft.getJson(), Event.class));
    }

    private Evidence evaluate(Visit draft, Event event) {
        return PrEPCreatinineRestrictionEvidence.evaluate(repository, draft, event, draft.getVisitDetails(), TODAY);
    }

    private State historical(String visit, String client, LocalDate day, String clearance) throws Exception {
        Event earlier = event(client, visit + "-submission", TODAY.minusDays(2));
        capture(earlier, day, clearance, null);
        return register(earlier, visit, day, clearance);
    }

    private State priorPending(String visit, String client, LocalDate day) throws Exception {
        Event earlier = event(client, visit + "-submission", TODAY.minusDays(2));
        capture(earlier, day, null, null);
        return register(earlier, visit, day, null);
    }

    private State register(Event earlier, String visit, LocalDate day, String clearance) throws Exception {
        earlier.addDetails(LINK_VISIT, visit);
        Visit source = save(earlier, visit, true, true);
        queue(earlier);
        String specimen = visit + "-crcl";
        queue(companion(earlier.getBaseEntityId(), visit, source.getFormSubmissionId(), TODAY.minusDays(2), TEST_RESULTS_EVENT));
        State pending = PrEPCreatinineSpecimens.register(db, earlier.getBaseEntityId(), visit,
                source.getFormSubmissionId(), specimen, day.toString());
        if (clearance == null) {
            return pending;
        }
        String outcome = PrEPCreatinineCapture.answer(earlier, OUTCOME);
        PrepCreatinineResults.Result input = new PrepCreatinineResults.Result(
                "lab", "ml_min", clearance, null, null, null, clearance, outcome);
        return PrEPCreatinineSpecimens.recordProcessedResult(db, pending.selection, day.toString(), "lab", clearance,
                new ResultSource(visit, source.getFormSubmissionId(), earlier.getEventDate().getTime(), outcome, input), false);
    }

    private void capture(Event screening, LocalDate documentedDay, String result, String pending) throws Exception {
        concept(screening, "tested_crcl", "yes");
        concept(screening, "crcl_result_given", result == null ? "no" : "yes");
        if (documentedDay != null) {
            concept(screening, DOCUMENTED, "yes");
            obs(screening, COLLECTION_DAY, COLLECTION_DAY, "concept",
                    DateTimeFormat.forPattern("dd-MM-yyyy").print(documentedDay));
        }
        if (result != null) {
            obs(screening, "prep_crcl_method", "", "formsubmissionField", "lab");
            obs(screening, "prep_crcl_lab_ml_min", "", "formsubmissionField", result);
        }
        JSONObject global = new JSONObject().put("prep_crcl_numeric", true);
        if (pending != null) {
            // Reopen the selected specimen instead of trying to collect a second one.
            global.put("prep_crcl_pending_mode", "single")
                    .put("prep_crcl_known_collection", true)
                    .put("prep_crcl_opened_pending_revision", pending);
            concept(screening, PrEPCreatinineCapture.DISPOSITION, result == null ? "waiting" : "returned");
        }
        PrEPCreatinineCapture.prepareSave(screening, new JSONObject().put("global", global), new HashSet<>(),
                new LocalDate(screening.getEventDate().getTime(), CLINIC), db);
        screening.addDetails(LINK_VISIT, VISIT);
    }

    private Visit save(Event event, String visitId, boolean submitted, boolean processed) throws Exception {
        Visit visit = new Visit();
        visit.setVisitId(visitId);
        visit.setBaseEntityId(event.getBaseEntityId());
        visit.setFormSubmissionId(event.getFormSubmissionId());
        visit.setVisitType(event.getEventType());
        visit.setDate(event.getEventDate());
        visit.setCreatedAt(event.getEventDate());
        visit.setUpdatedAt(event.getEventDate());
        visit.setProcessed(processed);
        visit.setJson(raw(event));
        visit.setPreProcessedJson(processed ? "" : visit.getJson());
        db.execSQL("DELETE FROM visits WHERE visit_id = ?", new Object[]{visitId});
        db.execSQL("DELETE FROM prep_visit_state WHERE visit_id = ?", new Object[]{visitId});
        db.execSQL("DELETE FROM visit_details WHERE visit_id = ?", new Object[]{visitId});
        db.execSQL("INSERT INTO visits(visit_id, base_entity_id, visit_type, form_submission_id, visit_json,"
                + " pre_processed, processed, created_at, updated_at) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?)",
                new Object[]{visitId, event.getBaseEntityId(), event.getEventType(), event.getFormSubmissionId(),
                        visit.getJson(), visit.getPreProcessedJson(), processed ? 1 : 0,
                        visit.getCreatedAt().getTime(), visit.getUpdatedAt().getTime()});
        db.execSQL("INSERT INTO prep_visit_state VALUES(?, ?, ?)",
                new Object[]{visitId, event.getEventDate().getTime(), submitted ? 1 : 0});
        for (Obs item : event.getObs()) {
            VisitDetail row = new VisitDetail();
            row.setVisitDetailsId(visitId + "-" + item.getFormSubmissionField());
            row.setVisitId(visitId);
            row.setVisitKey(item.getFormSubmissionField());
            row.setDetails((String) item.getValues().get(0));
            row.setJsonDetails(GSON.toJson(item));
            row.setCreatedAt(visit.getCreatedAt());
            row.setUpdatedAt(visit.getUpdatedAt());
            visit.getVisitDetails().put(row.getVisitKey(), Collections.singletonList(row));
            db.execSQL("INSERT INTO visit_details(visit_details_id, visit_id, visit_key, details, json_details,"
                    + " created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    new Object[]{row.getVisitDetailsId(), visitId, row.getVisitKey(), row.getDetails(),
                            row.getJsonDetails(), row.getCreatedAt().getTime(), row.getUpdatedAt().getTime()});
        }
        return visit;
    }

    private static Event companion(String client, String visit, String submission, LocalDate day, String type) {
        Event companion = event(client, PrEPCreatinineRegistration.derivedCompanion(submission), day);
        companion.setEventType(type);
        companion.setEntityType(PREP_HEPATITIS_AND_CRCL_TEST_RESULTS);
        companion.addDetails(LINK_VISIT, visit);
        companion.addDetails("prep_crcl_capture_submission_v1", submission);
        obs(companion, "visit_id", "visit_id", "formsubmissionField", visit + "-crcl");
        obs(companion, "test_type", "test_type", "formsubmissionField", "crcl");
        return companion;
    }

    private long changes() {
        try (Cursor row = db.rawQuery("SELECT total_changes()", null)) {
            assertTrue(row.moveToFirst());
            return row.getLong(0);
        }
    }

    private void queue(Event event) throws Exception {
        db.execSQL("INSERT INTO event VALUES(?, ?, ?, ?)", new Object[]{event.getFormSubmissionId(),
                event.getBaseEntityId(), event.getEventType(), raw(event)});
    }

    private static String raw(Event event) throws Exception {
        return new JSONObject(GSON.toJson(event))
                .put("eventDate", new org.joda.time.DateTime(event.getEventDate().getTime(), CLINIC).toString())
                .toString();
    }

    private static Event current(String kidney, boolean diabetic) {
        Event event = event(CLIENT, SUBMISSION, TODAY);
        event.addDetails("prep_other_services_rule", "condoms");
        if (kidney != null) {
            concept(event, "kidney_disease", kidney);
        }
        if (diabetic) {
            concept(event, "diabetes_screening", "already_has_diabetes");
            concept(event, "diabetes_treatment", "continuing");
        } else {
            concept(event, "diabetes_screening", "screened");
            obs(event, "diabetes_glucose_screened", "diabetes_glucose", "concept", "8");
        }
        return event;
    }

    private static Event event(String client, String submission, LocalDate day) {
        Event event = new Event();
        event.setBaseEntityId(client);
        event.setEventType(PrEP_FOLLOWUP_VISIT);
        event.setFormSubmissionId(submission);
        event.setEventDate(instant(day));
        return event;
    }

    private static Date instant(LocalDate day) {
        return day.toDateTimeAtStartOfDay(CLINIC).toDate();
    }

    private static void concept(Event event, String key, String value) {
        obs(event, key, key, "concept", value);
    }

    private static void obs(Event event, String key, String code, String type, String value) {
        event.addObs(new Obs().withFormSubmissionField(key).withFieldCode(code).withFieldType(type)
                .withFieldDataType("text").withParentCode("").withValue(value)
                .withHumanReadableValues(Collections.emptyList()));
    }

    private static void remove(Event event, String key) {
        event.getObs().removeIf(obs -> key.equals(obs.getFormSubmissionField()));
    }
}
