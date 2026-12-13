package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Condition.DIABETES;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Condition.HYPERTENSION;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Condition.KIDNEY_DISEASE;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.ConditionContext.ALREADY_KNOWN;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.ConditionContext.DOES_NOT_APPLY;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.ConditionContext.NEWLY_DETECTED;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.EvidenceState.VERIFIED_LEGACY;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.EvidenceState.NOT_APPLICABLE;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.EvidenceState.NO_EARLIER_ANSWER;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.EvidenceState.UNVERIFIED;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.EvidenceState.VERIFIED_ANSWER;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Treatment.CONTINUING;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Treatment.DISCONTINUED;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Treatment.NOT_STARTED;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Treatment.REFERRED;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Treatment.STARTED;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import android.app.Application;
import android.database.Cursor;
import android.database.DatabaseUtils;

import net.zetetic.database.DatabaseErrorHandler;
import net.zetetic.database.sqlcipher.SQLiteDatabase;
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook;

import org.json.JSONArray;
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
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Condition;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.ConditionContext;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.EvidenceState;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Result;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.Treatment;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningTreatmentHistory.TreatmentField;
import org.smartregister.chw.kvp.repository.PrEPSubmitProof;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class,
        shadows = PrEPScreeningTreatmentHistoryTest.ReadableCipher.class)
public class PrEPScreeningTreatmentHistoryTest {
    private static final String CLIENT = "synthetic-client";
    private static final long NOW = 1_000;
    private static final List<Treatment> ALL = Arrays.asList(STARTED, CONTINUING, DISCONTINUED, REFERRED, NOT_STARTED);
    private static final List<Treatment> CAN_START = Arrays.asList(STARTED, REFERRED, NOT_STARTED);
    private static final List<Treatment> ON_TREATMENT = Arrays.asList(CONTINUING, DISCONTINUED, REFERRED);

    private android.database.sqlite.SQLiteDatabase sqlite;
    private VisitRepository repository;

    @Before
    public void setUp() {
        sqlite = android.database.sqlite.SQLiteDatabase.create(null);
        SQLiteDatabase readable = ReflectionHelpers.callConstructor(SQLiteDatabase.class, from(String.class, ":memory:"),
                from(byte[].class, new byte[0]), from(int.class, 0), from(SQLiteDatabase.CursorFactory.class, null),
                from(DatabaseErrorHandler.class, null), from(SQLiteDatabaseHook.class, null));
        ((ReadableCipher) Shadow.extract(readable)).sqlite = sqlite;
        VisitRepository.createTable(readable);
        sqlite.execSQL(VisitRepository.ADD_VISIT_GROUP_COLUMN);
        VisitDetailsRepository.createTable(readable);
        sqlite.execSQL("CREATE TABLE prep_visit_state "
                + "(visit_id TEXT PRIMARY KEY NOT NULL, saved_at INTEGER NOT NULL, submitted INTEGER NOT NULL)");
        repository = mock(VisitRepository.class);
        when(repository.getReadableDatabase()).thenReturn(readable);
        when(repository.getWritableDatabase()).thenThrow(new AssertionError("Treatment history must be read-only"));
    }

    @After
    public void close() {
        sqlite.close();
    }

    @Test
    public void skipsStorageWhenConditionDoesNotApply() {
        VisitRepository unused = mock(VisitRepository.class);
        assertUnresolved(NOT_APPLICABLE, PrEPScreeningTreatmentHistory.select(
                unused, CLIENT, null, null, NOW, DOES_NOT_APPLY, null));
        verifyNoInteractions(unused);
    }

    @Test
    public void offersBothNoHistoryOptionSetsForAnEmptyStoreEvenBeforeStateTableExists() {
        sqlite.execSQL("DROP TABLE prep_visit_state");
        assertNoHistory(DIABETES);
        assertNoHistory(HYPERTENSION);
        assertNoHistory(KIDNEY_DISEASE);
    }

    @Test
    public void usesEveryPreviousAnswerInEachConditionNamespace() throws Exception {
        for (Condition condition : Condition.values()) {
            for (Treatment previous : Treatment.values()) {
                String visit = condition.name() + "-" + previous;
                submitted(visit, 100 + 20 * previous.ordinal(), treatment(condition, previous));
                for (ConditionContext context : Arrays.asList(NEWLY_DETECTED, ALREADY_KNOWN)) {
                    List<Treatment> expected = previous == REFERRED ? ALL
                            : (previous == STARTED || previous == CONTINUING) ? ON_TREATMENT : CAN_START;
                    assertAnswer(select(condition, context), previous, expected, visit + "-submission");
                }
            }
            assertNoHistory(otherThan(condition));
            sqlite.execSQL("DELETE FROM visit_details");
            sqlite.execSQL("DELETE FROM prep_visit_state");
            sqlite.execSQL("DELETE FROM visits");
        }
    }

    @Test
    public void keepsAllThreeAnswersIndependentWithinOneVisit() throws Exception {
        submitted("prior", 100, treatment(DIABETES, CONTINUING), treatment(HYPERTENSION, REFERRED),
                treatment(KIDNEY_DISEASE, DISCONTINUED));
        assertAnswer(select(DIABETES), CONTINUING, ON_TREATMENT, "prior-submission");
        assertAnswer(select(HYPERTENSION), REFERRED, ALL, "prior-submission");
        assertAnswer(select(KIDNEY_DISEASE), DISCONTINUED, CAN_START, "prior-submission");

        sqlite.execSQL("UPDATE visit_details SET details = 'conflict' WHERE visit_key = ?",
                new Object[]{field(DIABETES)});
        assertUnresolved(UNVERIFIED, select(DIABETES));
        assertAnswer(select(HYPERTENSION), REFERRED, ALL, "prior-submission");
        assertAnswer(select(KIDNEY_DISEASE), DISCONTINUED, CAN_START, "prior-submission");
    }

    @Test
    public void usesLatestEarlierAnswerAcrossVisitOnlyAndProvenNegativeScreenings() throws Exception {
        submitted("latest", 300, treatment(DIABETES, STARTED));
        submitted("old", 100, treatment(DIABETES, NOT_STARTED));
        submitted("visit-type-only", 400, observation("prep_type_of_visit", "prep_type_of_visit", "new_client"));
        submitted("negative-screening", 500, observation("diabetes", "diabetes", "not_diabetic"),
                observation("blood_pressure", "blood_pressure", "normal"),
                observation("kidney_disease", "kidney_disease", "no_disease"));
        assertAnswer(select(DIABETES), STARTED, ON_TREATMENT, "latest-submission");
        assertNoHistory(HYPERTENSION);
        assertNoHistory(KIDNEY_DISEASE);
    }

    @Test
    public void keepsTheCutoffAcrossCardSaveContinueSubmitAndProcess() throws Exception {
        submitted("earlier", 100, treatment(DIABETES, CONTINUING));
        putVisit("current", "first-draft", CLIENT, PrEP_FOLLOWUP_VISIT, 200L, 210L, 211L, 0, false);
        assertCurrentAnswer("first-draft");
        changeCurrent("card-save", 280, 0, false);
        submitted("between-create-and-save", 240, treatment(DIABETES, REFERRED));
        assertCurrentAnswer("card-save");
        assertUnresolved(UNVERIFIED, select(DIABETES, ALREADY_KNOWN, "current", "first-draft"));
        changeCurrent("submit", 320, 1, false);
        assertCurrentAnswer("submit");
        sqlite.execSQL("UPDATE visits SET processed = 1, pre_processed = '' WHERE visit_id = 'current'");
        assertCurrentAnswer("submit");
    }

    @Test
    public void ignoresWrongClientEncounterConditionDraftsAndFutureRows() throws Exception {
        submitted("old", 100, treatment(DIABETES, STARTED));
        putVisit("other-client", "oc", "different-client", PrEP_FOLLOWUP_VISIT, 140L, 150L, 151L, 1, true,
                treatment(DIABETES, REFERRED));
        putVisit("other-encounter", "oe", CLIENT, "MARP Visit", 140L, 160L, 161L, 1, true,
                treatment(DIABETES, REFERRED));
        submitted("other-condition", 170, treatment(HYPERTENSION, REFERRED));
        putVisit("abandoned", "draft", CLIENT, PrEP_FOLLOWUP_VISIT, 170L, 180L, 181L, 0, false,
                treatment(DIABETES, REFERRED));
        submitted("cutoff", NOW, treatment(DIABETES, REFERRED));
        submitted("future", NOW + 30, treatment(DIABETES, REFERRED));
        assertAnswer(select(DIABETES), STARTED, ON_TREATMENT, "old-submission");
    }

    @Test
    public void rejectsMissingMismatchedAndNonUniqueSelectedIdentity() throws Exception {
        submitted("earlier", 100, treatment(DIABETES, CONTINUING));
        submitted("selected", 200, treatment(DIABETES, REFERRED));
        assertUnresolved(UNVERIFIED, select(DIABETES, ALREADY_KNOWN, "selected", null));
        assertUnresolved(UNVERIFIED, select(DIABETES, ALREADY_KNOWN, "selected", "earlier-submission"));
        assertUnresolved(UNVERIFIED, select(DIABETES, ALREADY_KNOWN, "missing", "selected-submission"));
        putVisit("same-id", "selected-submission", "different-client", PrEP_FOLLOWUP_VISIT, 101L, 102L, 103L, 1, true);
        assertUnresolved(UNVERIFIED, select(DIABETES, ALREADY_KNOWN, "selected", "selected-submission"));

        sqlite.execSQL("DELETE FROM visits WHERE visit_id = 'same-id'");
        sqlite.execSQL("UPDATE visits SET visit_json = '{}' WHERE visit_id = 'selected'");
        assertUnresolved(UNVERIFIED, select(DIABETES, ALREADY_KNOWN, "selected", "selected-submission"));
    }

    @Test
    public void keepsBothRawLegacyCodesInEveryConditionAndStopsAtTheLatestOne() throws Exception {
        for (Condition condition : Condition.values()) {
            submitted(condition + "-new", 100, treatment(condition, CONTINUING));
            String legacy = legacyField(condition);
            for (String code : Arrays.asList("treated", "not_treated")) {
                String choice = condition + "-" + code;
                submitted(choice, "treated".equals(code) ? 200 : 300, observation(legacy, legacy, code));
                for (ConditionContext context : Arrays.asList(NEWLY_DETECTED, ALREADY_KNOWN)) {
                    Result result = select(condition, context);
                    assertEquals(VERIFIED_LEGACY, result.evidence);
                    assertEquals(code, result.legacyCode);
                    assertEquals(choice + "-submission", result.sourceSubmissionId);
                    assertEquals("treated".equals(code) ? ON_TREATMENT : ALL, result.choices);
                    assertNull(result.previousAnswer);
                }
                assertEquals(code, DatabaseUtils.stringForQuery(sqlite,
                        "SELECT details FROM visit_details WHERE visit_id = ?", new String[]{choice}));
            }
        }
    }

    @Test
    public void treatsMissingAndRetainedStateAsUnverifiedInsteadOfNoHistory() throws Exception {
        submitted("earlier", 100, treatment(DIABETES, CONTINUING));
        submitted("unproven", 200, treatment(DIABETES, REFERRED));
        sqlite.execSQL("UPDATE prep_visit_state SET submitted = 2 WHERE visit_id = 'unproven'");
        assertUnresolved(UNVERIFIED, select(DIABETES));
        sqlite.execSQL("DELETE FROM prep_visit_state WHERE visit_id = 'unproven'");
        assertUnresolved(UNVERIFIED, select(DIABETES));
        sqlite.execSQL("DROP TABLE prep_visit_state");
        assertUnresolved(UNVERIFIED, select(DIABETES));
    }

    @Test
    public void doesNotRankAnAnswerByMalformedOrConflictingChronology() throws Exception {
        submitted("earlier", 100, treatment(DIABETES, CONTINUING));
        submitted("latest", 200, treatment(DIABETES, REFERRED));
        sqlite.execSQL("UPDATE prep_visit_state SET saved_at = 'bad' WHERE visit_id = 'latest'");
        assertUnresolved(UNVERIFIED, select(DIABETES));
        sqlite.execSQL("UPDATE prep_visit_state SET saved_at = 1001 WHERE visit_id = 'latest'");
        assertUnresolved(UNVERIFIED, select(DIABETES));
    }

    @Test
    public void rejectsAnEarlierVisitWhoseDetailOrVisitChangedBeyondItsTrustedWindow() throws Exception {
        submitted("earlier", 100, treatment(DIABETES, CONTINUING));
        submitted("latest", 200, treatment(DIABETES, REFERRED));
        // Identical value/code are insufficient if a detail was rewritten after the original Submit.
        sqlite.execSQL("UPDATE visit_details SET updated_at = 201 WHERE visit_id = 'latest'");
        assertUnresolved(UNVERIFIED, select(DIABETES));
        sqlite.execSQL("UPDATE visit_details SET updated_at = 199 WHERE visit_id = 'latest'");
        sqlite.execSQL("UPDATE visits SET updated_at = 1001 WHERE visit_id = 'latest'");
        assertUnresolved(UNVERIFIED, select(DIABETES));
    }

    @Test
    public void processedReferralSurvivesLaterAdmissionButNotALaterTreatmentRewrite() throws Exception {
        String field = "hypertension_treatment";
        JSONObject referral = observation(field, field, "referred");
        JSONObject admission = observation("prep_status", "prep_status", "continuing");
        putVisit("earlier", "submitted-referral", CLIENT, PrEP_FOLLOWUP_VISIT, 100, 200, 226, 1, true,
                referral, admission);
        sqlite.execSQL("UPDATE visit_details SET created_at = 225, updated_at = 225 "
                + "WHERE visit_id = 'earlier' AND visit_key = 'prep_status'");
        putVisit("current", "current-draft", CLIENT, PrEP_FOLLOWUP_VISIT, 300, 300, 301, 0, false);

        TreatmentField hypertension = new TreatmentField(HYPERTENSION, field, field,
                Map.of("started", STARTED, "continuing", CONTINUING, "discontinued", DISCONTINUED,
                        "referred", REFERRED, "not_started", NOT_STARTED));
        long before = writes();
        assertAnswer(PrEPScreeningTreatmentHistory.select(repository, CLIENT, "current", "current-draft",
                NOW, ALREADY_KNOWN, hypertension), REFERRED, ALL, "submitted-referral");
        assertEquals(before, writes());

        sqlite.execSQL("UPDATE visit_details SET updated_at = 225 WHERE visit_id = 'earlier' AND visit_key = ?",
                new Object[]{field});
        before = writes();
        assertUnresolved(UNVERIFIED, PrEPScreeningTreatmentHistory.select(repository, CLIENT, "current",
                "current-draft", NOW, ALREADY_KNOWN, hypertension));
        assertEquals(before, writes());
    }

    @Test
    public void rejectsHistoryReplacementEvenWithAnUnchangedTreatmentDetail() throws Exception {
        JSONObject answer = treatment(DIABETES, STARTED);
        submitted("earlier", 100, treatment(DIABETES, DISCONTINUED));
        submitted("edited", 200, answer);
        JSONObject replacement = event(CLIENT, PrEP_FOLLOWUP_VISIT, "replacement-submission", answer)
                .put("details", new JSONObject().put("kituoniPrepSupersededSubmissions", "[\"edited-submission\"]"));
        sqlite.execSQL("UPDATE visits SET form_submission_id = ?, visit_json = ? WHERE visit_id = 'edited'",
                new Object[]{"replacement-submission", replacement.toString()});
        assertUnresolved(UNVERIFIED, select(DIABETES));

        sqlite.execSQL("DELETE FROM visit_details WHERE visit_id = 'edited'");
        replacement.put("obs", new JSONArray());
        sqlite.execSQL("UPDATE visits SET visit_json = ? WHERE visit_id = 'edited'",
                new Object[]{replacement.toString()});
        assertUnresolved(UNVERIFIED, select(DIABETES));
    }

    @Test
    public void rejectsConflictingPendingSnapshotAndWrongEventIdentity() throws Exception {
        submitted("earlier", 100, treatment(DIABETES, CONTINUING));
        putVisit("pending", "exact", CLIENT, PrEP_FOLLOWUP_VISIT, 190L, 200L, 201L, 1, false,
                treatment(DIABETES, REFERRED));
        assertAnswer(select(DIABETES), REFERRED, ALL, "exact");
        setPending(event(CLIENT, PrEP_FOLLOWUP_VISIT, "exact", treatment(DIABETES, STARTED)));
        assertUnresolved(UNVERIFIED, select(DIABETES));
        setPending(event(CLIENT, PrEP_FOLLOWUP_VISIT, "wrong", treatment(DIABETES, REFERRED)));
        assertUnresolved(UNVERIFIED, select(DIABETES));
        setPending(event(CLIENT, PrEP_FOLLOWUP_VISIT, "exact", treatment(DIABETES, REFERRED)));
        sqlite.execSQL("UPDATE visits SET visit_json = ? WHERE visit_id = 'pending'",
                new Object[]{event("another-client", PrEP_FOLLOWUP_VISIT, "exact", treatment(DIABETES, REFERRED)).toString()});
        assertUnresolved(UNVERIFIED, select(DIABETES));
    }

    @Test
    public void rejectsMalformedCodesMismatchedDetailAndDuplicateObservations() throws Exception {
        submitted("earlier", 100, treatment(DIABETES, CONTINUING));
        JSONObject latest = treatment(DIABETES, REFERRED);
        submitted("latest", 200, latest);
        for (JSONObject invalid : Arrays.asList(
                event(CLIENT, PrEP_FOLLOWUP_VISIT, "latest-submission",
                        observation(field(DIABETES), "wrong-concept", code(REFERRED))),
                event(CLIENT, PrEP_FOLLOWUP_VISIT, "latest-submission", observation(field(DIABETES), concept(DIABETES), 2)),
                event(CLIENT, PrEP_FOLLOWUP_VISIT, "latest-submission", latest, latest),
                event(CLIENT, "MARP Visit", "latest-submission", latest))) {
            sqlite.execSQL("UPDATE visits SET visit_json = ? WHERE visit_id = 'latest'", new Object[]{invalid.toString()});
            assertUnresolved(UNVERIFIED, select(DIABETES));
        }
        sqlite.execSQL("UPDATE visits SET visit_json = ? WHERE visit_id = 'latest'",
                new Object[]{event(CLIENT, PrEP_FOLLOWUP_VISIT, "latest-submission", latest).toString()});
        sqlite.execSQL("UPDATE visit_details SET json_details = NULL WHERE visit_id = 'latest'");
        assertUnresolved(UNVERIFIED, select(DIABETES));
        sqlite.execSQL("DELETE FROM visit_details WHERE visit_id = 'latest'");
        assertUnresolved(UNVERIFIED, select(DIABETES));
    }

    @Test
    public void rejectsAnUnmappedCodeEvenWhenTheEventAndDetailAgree() throws Exception {
        submitted("earlier", 100, treatment(DIABETES, CONTINUING));
        submitted("latest", 200, observation(field(DIABETES), concept(DIABETES), "unknown"));
        assertUnresolved(UNVERIFIED, select(DIABETES));
    }

    @Test
    public void duplicateNegativeDetailsCannotProveAbsenceOfTreatment() throws Exception {
        submitted("earlier", 100, treatment(DIABETES, CONTINUING));
        JSONObject negative = observation("diabetes", "diabetes", "not_diabetic");
        submitted("latest", 200, negative);
        putDetail("latest", 198, negative);
        assertUnresolved(UNVERIFIED, select(DIABETES));
    }

    @Test
    public void rejectsMultipleDetailRowsAndConflictingLegacyAndNewRepresentations() throws Exception {
        submitted("earlier", 100, treatment(DIABETES, CONTINUING));
        JSONObject answer = treatment(DIABETES, STARTED);
        submitted("latest", 200, answer);
        putDetail("latest", 198L, answer);
        assertUnresolved(UNVERIFIED, select(DIABETES));
        sqlite.execSQL("DELETE FROM visit_details WHERE visit_id = 'latest'");
        sqlite.execSQL("DELETE FROM prep_visit_state WHERE visit_id = 'latest'");
        sqlite.execSQL("DELETE FROM visits WHERE visit_id = 'latest'");
        submitted("mixed", 300, answer, observation("diabetes", "diabetes", "treated"));
        assertUnresolved(UNVERIFIED, select(DIABETES));
    }

    @Test
    public void rejectsTiedSubmissionsAndDuplicatePersistentIds() throws Exception {
        submitted("earlier", 100, treatment(DIABETES, CONTINUING));
        submitted("a", 200, treatment(DIABETES, STARTED));
        submitted("b", 200, treatment(DIABETES, CONTINUING));
        assertUnresolved(UNVERIFIED, select(DIABETES));
        submitted("latest", 300, treatment(DIABETES, NOT_STARTED));
        assertAnswer(select(DIABETES), NOT_STARTED, CAN_START, "latest-submission");
        putVisit("different-visit", "latest-submission", "other-client", PrEP_FOLLOWUP_VISIT, 290L, 300L, 301L,
                1, true, treatment(DIABETES, NOT_STARTED));
        assertUnresolved(UNVERIFIED, select(DIABETES));
        sqlite.execSQL("DELETE FROM visits WHERE visit_id = 'different-visit'");
        sqlite.execSQL("INSERT INTO visits SELECT * FROM visits WHERE visit_id = 'latest'");
        assertUnresolved(UNVERIFIED, select(DIABETES));
    }

    @Test
    public void contrastsBaseScreeningPresenceWithTreatmentEvidence() throws Exception {
        submitted("old", 100, observation("diabetes", "diabetes", "treated"));
        assertEquals("old-submission", PrEPScreeningHistory.priorSubmission(repository, CLIENT, null, null, NOW));
        assertEquals(VERIFIED_LEGACY, select(DIABETES).evidence);
        submitted("latest", 200, observation("diabetes", "diabetes", "not_treated"));
        sqlite.execSQL("UPDATE visit_details SET updated_at = 201 WHERE visit_id = 'latest'");
        assertEquals("old-submission", PrEPScreeningHistory.priorSubmission(repository, CLIENT, null, null, NOW));
        assertUnresolved(UNVERIFIED, select(DIABETES));
    }

    @Test
    public void acceptsExactProspectiveNegativeAcrossCarriedLockAndCutoff() throws Exception {
        prospectiveNegative(400);
        assertNoHistory(KIDNEY_DISEASE);
    }

    @Test
    public void excludesAnExactProspectiveSubmissionAtTheSelectedDraftCutoff() throws Exception {
        prospectiveKidney(400, "treated");
        putVisit("selected", "draft", CLIENT, PrEP_FOLLOWUP_VISIT, 400, 400, 401, 0, false);
        assertEquals(NO_EARLIER_ANSWER, select(KIDNEY_DISEASE, ALREADY_KNOWN, "selected", "draft").evidence);
        sqlite.execSQL("UPDATE visits SET created_at = 401 WHERE visit_id = 'selected'");
        Result after = select(KIDNEY_DISEASE, ALREADY_KNOWN, "selected", "draft");
        assertEquals(VERIFIED_LEGACY, after.evidence);
        assertEquals("prospective-submission", after.sourceSubmissionId);
    }

    @Test
    public void neverFallsBackIfProspectiveProofIsMissingOrInvalid() throws Exception {
        prospectiveNegative(400);
        sqlite.execSQL("UPDATE prep_submit_kidney_proof SET valid = 0");
        assertUnresolved(UNVERIFIED, select(KIDNEY_DISEASE));
        sqlite.execSQL("DELETE FROM prep_submit_kidney_proof");
        assertUnresolved(UNVERIFIED, select(KIDNEY_DISEASE));
        sqlite.execSQL("DROP TABLE prep_submit_kidney_proof");
        assertUnresolved(UNVERIFIED, select(KIDNEY_DISEASE));
        assertNoHistory(DIABETES);
        assertNoHistory(HYPERTENSION);
    }

    @Test
    public void rejectsProspectiveWrongIdentityContentAndDuplicates() throws Exception {
        prospectiveNegative(400);
        sqlite.execSQL("UPDATE prep_submit_kidney_proof SET client_id = 'wrong-client'");
        assertUnresolved(UNVERIFIED, select(KIDNEY_DISEASE));
        sqlite.execSQL("UPDATE prep_submit_kidney_proof SET client_id = ?", new Object[]{CLIENT});
        sqlite.execSQL("UPDATE prep_visit_state SET kidney_proof_submission = 'wrong-revision'");
        assertUnresolved(UNVERIFIED, select(KIDNEY_DISEASE));
        sqlite.execSQL("UPDATE prep_visit_state SET kidney_proof_submission = 'prospective-submission'");
        sqlite.execSQL("UPDATE visit_details SET visit_details_id = 'wrong-detail'");
        assertUnresolved(UNVERIFIED, select(KIDNEY_DISEASE));
        sqlite.execSQL("UPDATE visit_details SET visit_details_id = 'prospective-detail'");
        assertNoHistory(KIDNEY_DISEASE);
        sqlite.execSQL("INSERT INTO visit_details SELECT * FROM visit_details");
        assertUnresolved(UNVERIFIED, select(KIDNEY_DISEASE));
    }

    @Test
    public void rejectsAmbiguousProspectiveReceiptsEvenWhenTheirContentsAgree() throws Exception {
        prospectiveNegative(400);
        sqlite.execSQL("INSERT INTO prep_submit_kidney_proof SELECT * FROM prep_submit_kidney_proof");
        assertUnresolved(UNVERIFIED, select(KIDNEY_DISEASE));
    }

    @Test
    public void ignoresRetiredOrMissingReceiptForAnIndependentlyLaterVisit() throws Exception {
        prospectiveKidney(400, "treated");
        sqlite.execSQL("UPDATE prep_visit_state SET saved_at = 300 WHERE visit_id = 'prospective'");
        sqlite.execSQL("UPDATE prep_submit_kidney_proof SET valid = 0, clinic_lock = 300");
        submitted("earlier", 200, treatment(KIDNEY_DISEASE, CONTINUING));
        putVisit("selected", "draft", CLIENT, PrEP_FOLLOWUP_VISIT, 250, 250, 251, 0, false,
                observation("visit_type", "visit_type", "returning_client"));

        assertAnswer(select(KIDNEY_DISEASE, ALREADY_KNOWN, "selected", "draft"),
                CONTINUING, ON_TREATMENT, "earlier-submission");
        sqlite.execSQL("DELETE FROM prep_submit_kidney_proof");
        assertAnswer(select(KIDNEY_DISEASE, ALREADY_KNOWN, "selected", "draft"),
                CONTINUING, ON_TREATMENT, "earlier-submission");

        // Contradictory origin evidence cannot prove that the marked row is later.
        sqlite.execSQL("UPDATE prep_visit_state SET saved_at = 249 WHERE visit_id = 'prospective'");
        assertUnresolved(UNVERIFIED, select(KIDNEY_DISEASE, ALREADY_KNOWN, "selected", "draft"));
        sqlite.execSQL("UPDATE prep_visit_state SET saved_at = 300 WHERE visit_id = 'prospective'");
        sqlite.execSQL("UPDATE visits SET created_at = 249 WHERE visit_id = 'prospective'");
        assertUnresolved(UNVERIFIED, select(KIDNEY_DISEASE, ALREADY_KNOWN, "selected", "draft"));
    }

    @Test
    public void oneExactLegacyNegativeWithOldLockAllowsKnownOnlyOnSelectedReturningVisit() throws Exception {
        untimedKidneyNegative();
        Result result = select(KIDNEY_DISEASE, ALREADY_KNOWN, "selected", "draft");
        assertEquals("LEGACY_KIDNEY_NEGATIVE_UNTIMED", result.evidence.name());
        assertEquals(ALL, result.choices);
        assertEquals("legacy-submission", result.sourceSubmissionId);
        assertNull(result.previousAnswer);

        // A different condition or caller does not inherit this narrow fallback.
        assertUnresolved(UNVERIFIED, select(KIDNEY_DISEASE));
        assertNoHistory(DIABETES);
        assertNoHistory(HYPERTENSION);
        changeSelectedVisitType("new_client");
        assertUnresolved(UNVERIFIED, select(KIDNEY_DISEASE, ALREADY_KNOWN, "selected", "draft"));
        changeSelectedVisitType("transfer_in");
        assertUnresolved(UNVERIFIED, select(KIDNEY_DISEASE, ALREADY_KNOWN, "selected", "draft"));
    }

    @Test
    public void legacyNegativeAllowsOnlyTimingAmbiguity() throws Exception {
        untimedKidneyNegative();
        sqlite.execSQL("UPDATE visit_details SET updated_at = 600 WHERE visit_id = 'legacy'");
        assertReturningKidneyUnverified();

        sqlite.execSQL("UPDATE visit_details SET updated_at = 302, details = 'treated' WHERE visit_id = 'legacy'");
        assertReturningKidneyUnverified();

        sqlite.execSQL("UPDATE visit_details SET details = 'no_disease' WHERE visit_id = 'legacy'");
        assertEquals(ALL, select(KIDNEY_DISEASE, ALREADY_KNOWN, "selected", "draft").choices);
        sqlite.execSQL("INSERT INTO visit_details SELECT * FROM visit_details WHERE visit_id = 'legacy'");
        assertReturningKidneyUnverified();
        sqlite.execSQL("DELETE FROM visit_details WHERE rowid = (SELECT MAX(rowid) FROM visit_details)");
        sqlite.execSQL("UPDATE visits SET visit_json = '{}' WHERE visit_id = 'legacy'");
        assertReturningKidneyUnverified();
    }

    @Test
    public void scopeExcludesCompetingSupersededAndForeignLegacyEvidence() throws Exception {
        untimedKidneyNegative();
        JSONObject negative = observation("kidney_disease", "kidney_disease", "no_disease");
        submitted("other-negative", 270, negative);
        assertReturningKidneyUnverified();
        sqlite.execSQL("DELETE FROM visits WHERE visit_id = 'other-negative'");
        submitted("other-positive", 270, observation("kidney_disease", "kidney_disease", "treated"));
        assertReturningKidneyUnverified();
        sqlite.execSQL("DELETE FROM visits WHERE visit_id = 'other-positive'");
        JSONObject superseded = event(CLIENT, PrEP_FOLLOWUP_VISIT, "legacy-submission", negative)
                .put("details", new JSONObject().put("kituoniPrepSupersededSubmissions", "prior"));
        sqlite.execSQL("UPDATE visits SET visit_json = ? WHERE visit_id = 'legacy'", new Object[]{superseded.toString()});
        assertReturningKidneyUnverified();
        sqlite.execSQL("UPDATE visits SET base_entity_id = 'foreign' WHERE visit_id = 'legacy'");
        assertEquals(NO_EARLIER_ANSWER,
                select(KIDNEY_DISEASE, ALREADY_KNOWN, "selected", "draft").evidence);
        assertEquals(ALL, select(KIDNEY_DISEASE, ALREADY_KNOWN, "selected", "draft").choices);
    }

    @Test
    public void legacyNegativeWhenOnlyDetailTimingIsAmbiguousQualifies() throws Exception {
        untimedKidneyNegative();
        sqlite.execSQL("UPDATE prep_visit_state SET saved_at = 310 WHERE visit_id = 'legacy'");
        sqlite.execSQL("UPDATE visit_details SET updated_at = 320 WHERE visit_id = 'legacy'");
        assertEquals(ALL, select(KIDNEY_DISEASE, ALREADY_KNOWN, "selected", "draft").choices);
        sqlite.execSQL("UPDATE prep_visit_state SET saved_at = 'corrupt' WHERE visit_id = 'legacy'");
        assertReturningKidneyUnverified();
    }

    private void assertReturningKidneyUnverified() {
        assertUnresolved(UNVERIFIED, select(KIDNEY_DISEASE, ALREADY_KNOWN, "selected", "draft"));
    }

    private void untimedKidneyNegative() throws Exception {
        putVisit("legacy", "legacy-submission", CLIENT, PrEP_FOLLOWUP_VISIT, 300, 290, 350, 1, true,
                observation("kidney_disease", "kidney_disease", "no_disease"));
        sqlite.execSQL("UPDATE visit_details SET visit_details_id = ?, updated_at = 302 WHERE visit_id = 'legacy'",
                new Object[]{"legacy-detail"});
        putVisit("selected", "draft", CLIENT, PrEP_FOLLOWUP_VISIT, 500, 500, 501, 0, false,
                observation("visit_type", "visit_type", "returning_client"));
    }

    private void changeSelectedVisitType(String type) throws Exception {
        String json = event(CLIENT, PrEP_FOLLOWUP_VISIT, "draft",
                observation("visit_type", "visit_type", type)).toString();
        sqlite.execSQL("UPDATE visits SET visit_json = ?, pre_processed = ? WHERE visit_id = 'selected'",
                new Object[]{json, json});
    }

    private void prospectiveNegative(long capture) throws Exception {
        prospectiveKidney(capture, "no_disease");
    }

    private void prospectiveKidney(long capture, String answer) throws Exception {
        String visit = "prospective";
        String submission = "prospective-submission";
        String detail = "prospective-detail";
        String key = "kidney_disease";
        JSONObject observation = observation(key, key, answer);
        long created = 300;
        long lock = 290;
        long updated = 395;
        putVisit(visit, submission, CLIENT, PrEP_FOLLOWUP_VISIT, created, lock, updated, 1, true, observation);
        assertUnresolved(UNVERIFIED, select(KIDNEY_DISEASE)); // Unmarked evidence stays on the legacy path.
        sqlite.execSQL("UPDATE visit_details SET visit_details_id = ?", new Object[]{detail});
        sqlite.execSQL("ALTER TABLE prep_visit_state ADD COLUMN kidney_proof_submission TEXT");
        sqlite.execSQL("UPDATE prep_visit_state SET kidney_proof_submission = ?", new Object[]{submission});
        sqlite.execSQL("CREATE TABLE prep_submit_kidney_proof (visit_id TEXT, submission_id TEXT, client_id TEXT, "
                + "encounter TEXT, version INTEGER, valid INTEGER, clinic_lock INTEGER, captured_at INTEGER, "
                + "visit_created INTEGER, visit_updated INTEGER, event_sha TEXT, legacy_sha TEXT, treatment_sha TEXT)");
        sqlite.execSQL("INSERT INTO prep_submit_kidney_proof VALUES (?, ?, ?, ?, 1, 1, ?, ?, ?, ?, ?, ?, NULL)",
                new Object[]{visit, submission, CLIENT, PrEP_FOLLOWUP_VISIT, lock, capture, created, updated,
                        PrEPSubmitProof.eventDigest(event(CLIENT, PrEP_FOLLOWUP_VISIT, submission, observation).toString()),
                        PrEPSubmitProof.detailDigest(detail, key, null, answer, observation.toString(),
                                created + 1, created + 1)});
    }

    private void assertNoHistory(Condition condition) {
        Result newlyDetected = select(condition, NEWLY_DETECTED);
        assertEquals(NO_EARLIER_ANSWER, newlyDetected.evidence);
        assertEquals(CAN_START, newlyDetected.choices);
        Result alreadyKnown = select(condition, ALREADY_KNOWN);
        assertEquals(NO_EARLIER_ANSWER, alreadyKnown.evidence);
        assertEquals(ALL, alreadyKnown.choices);
        assertNull(alreadyKnown.previousAnswer);
        assertNull(alreadyKnown.sourceSubmissionId);
    }

    private void assertCurrentAnswer(String submission) {
        assertAnswer(select(DIABETES, ALREADY_KNOWN, "current", submission),
                CONTINUING, ON_TREATMENT, "earlier-submission");
    }

    private static void assertAnswer(Result result, Treatment answer, List<Treatment> choices, String submission) {
        assertEquals(VERIFIED_ANSWER, result.evidence);
        assertEquals(answer, result.previousAnswer);
        assertEquals(choices, result.choices);
        assertEquals(submission, result.sourceSubmissionId);
        assertNull(result.legacyCode);
    }

    private static void assertUnresolved(EvidenceState evidence, Result result) {
        assertEquals(evidence, result.evidence);
        assertTrue(result.choices.isEmpty());
        assertNull(result.previousAnswer);
        assertNull(result.legacyCode);
        assertNull(result.sourceSubmissionId);
    }

    private Result select(Condition condition) {
        return select(condition, ALREADY_KNOWN);
    }

    private Result select(Condition condition, ConditionContext context) {
        return select(condition, context, null, null);
    }

    private Result select(Condition condition, ConditionContext context, String visit, String submission) {
        long before = writes();
        Map<String, Treatment> codes = new HashMap<>();
        for (Treatment answer : Treatment.values()) {
            codes.put(code(answer), answer);
        }
        Result result = PrEPScreeningTreatmentHistory.select(repository, CLIENT, visit, submission, NOW, context,
                new TreatmentField(condition, field(condition), concept(condition), codes));
        assertEquals(before, writes());
        return result;
    }

    private long writes() {
        return DatabaseUtils.longForQuery(sqlite, "SELECT total_changes()", null);
    }

    private void submitted(String visit, long savedAt, JSONObject... observations) throws Exception {
        putVisit(visit, visit + "-submission", CLIENT, PrEP_FOLLOWUP_VISIT, savedAt - 10, savedAt, savedAt + 1,
                1, true, observations);
    }

    private void putVisit(String visit, String submission, String client, String encounter, long createdAt, long savedAt,
                          long updatedAt, int submitted, boolean processed, JSONObject... observations) throws Exception {
        String json = event(client, encounter, submission, observations).toString();
        sqlite.execSQL("INSERT INTO visits (visit_id, form_submission_id, base_entity_id, visit_type, "
                + "visit_json, pre_processed, processed, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                new Object[]{visit, submission, client, encounter, json, processed ? "" : json,
                        processed ? 1 : 0, createdAt, updatedAt});
        sqlite.execSQL("INSERT INTO prep_visit_state (visit_id, saved_at, submitted) VALUES (?, ?, ?)",
                new Object[]{visit, savedAt, submitted});
        for (JSONObject obs : observations) {
            putDetail(visit, createdAt + 1, obs);
        }
    }

    private void putDetail(String visit, long time, JSONObject obs) throws Exception {
        sqlite.execSQL("INSERT INTO visit_details (visit_id, visit_key, details, json_details, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?)", new Object[]{visit, obs.getString("formSubmissionField"),
                obs.getJSONArray("values").get(0), obs.toString(), time, time});
    }

    private void changeCurrent(String submission, long time, int state, boolean processed) throws Exception {
        JSONObject ownAnswer = treatment(DIABETES, DISCONTINUED);
        String json = event(CLIENT, PrEP_FOLLOWUP_VISIT, submission, ownAnswer).toString();
        sqlite.execSQL("UPDATE visits SET form_submission_id = ?, visit_json = ?, pre_processed = ?, "
                        + "processed = ?, updated_at = ? WHERE visit_id = 'current'",
                new Object[]{submission, json, processed ? "" : json, processed ? 1 : 0, time + 1});
        sqlite.execSQL("UPDATE prep_visit_state SET saved_at = ?, submitted = ? WHERE visit_id = 'current'",
                new Object[]{time, state});
        sqlite.execSQL("DELETE FROM visit_details WHERE visit_id = 'current'");
        putDetail("current", time - 1, ownAnswer);
    }

    private void setPending(JSONObject pending) {
        sqlite.execSQL("UPDATE visits SET pre_processed = ? WHERE visit_id = 'pending'",
                new Object[]{pending.toString()});
    }

    private static JSONObject event(String client, String encounter, String submission, JSONObject... observations)
            throws Exception {
        return new JSONObject().put("baseEntityId", client).put("eventType", encounter)
                .put("formSubmissionId", submission).put("obs", new JSONArray(Arrays.asList(observations)));
    }

    private static JSONObject treatment(Condition condition, Treatment answer) throws Exception {
        return observation(field(condition), concept(condition), code(answer));
    }

    private static JSONObject observation(String field, String concept, Object value) throws Exception {
        return new JSONObject().put("formSubmissionField", field).put("fieldCode", concept)
                .put("fieldType", "concept").put("values", new JSONArray().put(value));
    }

    private static String code(Treatment answer) {
        return "synthetic-" + answer.name();
    }

    private static String field(Condition condition) {
        return "synthetic-treatment-" + condition.name();
    }

    private static String concept(Condition condition) {
        return "synthetic-concept-" + condition.name();
    }

    private static Condition otherThan(Condition condition) {
        return condition == DIABETES ? HYPERTENSION : DIABETES;
    }

    private static String legacyField(Condition condition) {
        switch (condition) {
            case DIABETES:
                return "diabetes";
            case HYPERTENSION:
                return "blood_pressure";
            default:
                return "kidney_disease";
        }
    }

    @Implements(value = SQLiteDatabase.class, isInAndroidSdk = false)
    public static class ReadableCipher {
        private android.database.sqlite.SQLiteDatabase sqlite;

        @Implementation
        protected Cursor rawQuery(String sql, String[] args) {
            return sqlite.rawQuery(sql, args);
        }

        @Implementation
        protected void execSQL(String sql) {
            sqlite.execSQL(sql);
        }
    }
}
