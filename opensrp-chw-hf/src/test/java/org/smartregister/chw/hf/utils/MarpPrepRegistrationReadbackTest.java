package org.smartregister.chw.hf.utils;

import android.app.Application;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.chw.hf.interactor.MarpPepServiceEntryTest.HostDatabase;
import org.smartregister.chw.hf.listener.KvpServiceActionHandler;
import org.smartregister.chw.hf.sync.utils.MarpBiomedicalVisitRevisions;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.MarpVisitProcessing;
import org.smartregister.chw.kvp.util.MarpVisitProcessing.Outcome;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.util.JsonFormUtils;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;
import java.util.function.Function;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.smartregister.chw.hf.utils.MarpPrepRegistrationEntry.CONSENT_DECLINED;
import static org.smartregister.chw.hf.utils.MarpPrepRegistrationEntry.HIDDEN;
import static org.smartregister.chw.hf.utils.MarpPrepRegistrationEntry.PENDING;
import static org.smartregister.chw.hf.utils.MarpPrepRegistrationEntry.REGISTERED;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_REGISTRATION;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_STRUCTURAL_SERVICE_VISIT;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class, manifest = Config.NONE, shadows = HostDatabase.class)
public class MarpPrepRegistrationReadbackTest {
    private static final String CLIENT = "synthetic-client";
    private static final Calendar TODAY = day(26, 9, 0);

    @Test
    public void latestLinkedPregnancyWinsWithoutReusingAnEarlierScreening() {
        Event bio = new Event().withEventDate(day(26, 8, 0).getTime());
        bio.addObs(new org.smartregister.clientandeventmodel.Obs().withFormSubmissionField("pregnancy_breastfeeding_status")
                .withValues(java.util.Collections.singletonList("pregnant")));
        Event registration = new Event().withEventDate(day(26, 7, 0).getTime());
        registration.addObs(new org.smartregister.clientandeventmodel.Obs().withFormSubmissionField("is_breastfeeding")
                .withValues(java.util.Collections.singletonList("yes")));
        assertEquals("pregnant", MarpPrepRegistrationReadback.latestStatus(TODAY, bio, registration));
        registration.setDateEdited(day(26, 10, 0).getTime());
        assertEquals("breastfeeding", MarpPrepRegistrationReadback.latestStatus(TODAY, bio, registration));
        registration.setEventDate(day(25, 7, 0).getTime());
        assertEquals("pregnant", MarpPrepRegistrationReadback.latestStatus(TODAY, bio, registration));
    }

    @Test
    public void persistedNewerBiomedicalNegativeAllowsEntryDespitePositiveScreeningAndEarlierPositive() throws Exception {
        assertPersistedResults("positive", "known_positive", "negative", PENDING);
    }

    @Test
    public void persistedNewerBiomedicalPositiveAndKnownPositiveBlockEntryDespiteEarlierNegative() throws Exception {
        assertPersistedResults("negative", "negative", "positive", HIDDEN);
        assertPersistedResults("negative", "negative", "known_positive", HIDDEN);
    }

    @Test
    public void noVisitDraftOnlyAndUnclosedVisitAreIneligible() throws Exception {
        List<Visit> cards = new ArrayList<>();
        assertEquals(HIDDEN, evaluate(cards, "negative", null, successful()));
        Visit draft = visit(KVP_BIO_MEDICAL_SERVICE_VISIT, 26, null);
        draft.setProcessed(false);
        draft.setFormSubmissionId(null);
        cards.add(draft);
        assertEquals(HIDDEN, evaluate(cards, "negative", null, successful()));
        cards = closedDay(26, null);
        cards.remove(3);
        assertEquals(HIDDEN, evaluate(cards, "negative", null, successful()));
    }

    @Test
    public void missingHtsRequiresAllFourExactLocalSuccessOutcomes() throws Exception {
        List<Visit> cards = closedDay(26, null);
        Visit biomedical = cards.get(0);
        for (Outcome unproven : Outcome.values()) {
            if (unproven != Outcome.LOCAL_SUCCESS) {
                assertEquals(HIDDEN, evaluate(cards, null, null,
                        visit -> visit == biomedical ? unproven : Outcome.LOCAL_SUCCESS));
                assertEquals(HIDDEN, evaluate(cards, null, null,
                        visit -> visit == cards.get(3) ? unproven : Outcome.LOCAL_SUCCESS));
            }
        }
        assertTrue(evaluate(cards, null, null, successful()).canRegister());
    }

    @Test
    public void historyReplacementDoesNotInheritAnEarlierSubmissionOutcome() throws Exception {
        List<Visit> cards = closedDay(26, "negative");
        Visit prior = cards.get(3);
        Visit replacement = visit(KVP_OTHER_SERVICE_VISIT, 26, null);
        replacement.setFormSubmissionId("new-other-submission");
        cards.set(3, replacement);
        assertEquals(prior.getVisitId(), replacement.getVisitId());
        assertEquals(HIDDEN, evaluate(cards, null, null,
                card -> card == replacement ? Outcome.ENQUEUE_INCOMPLETE : Outcome.LOCAL_SUCCESS));
        assertEquals(PENDING, evaluate(cards, null, null, successful()));

        cards.add(prior);
        assertEquals(HIDDEN, evaluate(cards, null, null, successful()));
    }

    @Test
    public void allCardsMustBelongToTheSameClientAndLocalDay() throws Exception {
        List<Visit> cards = closedDay(26, null);
        cards.get(3).setDate(day(25, 23, 59).getTime());
        assertEquals(HIDDEN, evaluate(cards, null, null, successful()));
        cards.set(3, visit(KVP_OTHER_SERVICE_VISIT, 26, null));
        cards.get(3).setBaseEntityId("another-client");
        assertEquals(HIDDEN, evaluate(cards, null, null, successful()));
    }

    @Test
    public void exactEarlierClosureSurvivesRolloverButUnverifiedNewBiomedicalBlocksEntry() throws Exception {
        List<Visit> cards = closedDay(25, "negative");
        assertEquals(PENDING, evaluate(cards, null, null, successful()));
        Visit newer = visit(KVP_BIO_MEDICAL_SERVICE_VISIT, 26, "negative");
        cards.add(newer);
        assertEquals(HIDDEN, evaluate(cards, null, null,
                card -> card == newer ? Outcome.QUEUED : Outcome.LOCAL_SUCCESS));
        assertEquals(HIDDEN, evaluate(cards, null, null,
                card -> card == newer ? Outcome.PROJECTION_FAILED : Outcome.LOCAL_SUCCESS));
        assertEquals(PENDING, evaluate(cards, null, null, successful()));
    }

    @Test
    public void newerDraftIsIgnoredButAmbiguousSubmittedBiomedicalBlocksEntry() throws Exception {
        List<Visit> cards = closedDay(25, "negative");
        Visit draft = visit(KVP_BIO_MEDICAL_SERVICE_VISIT, 26, "positive");
        draft.setProcessed(false);
        draft.setFormSubmissionId(null);
        cards.add(draft);
        assertEquals(PENDING, evaluate(cards, "negative", null, successful()));

        Visit first = visit(KVP_BIO_MEDICAL_SERVICE_VISIT, 26, "negative");
        Visit second = visit(KVP_BIO_MEDICAL_SERVICE_VISIT, 26, "negative");
        second.setVisitId("second-biomedical");
        second.setFormSubmissionId("second-biomedical-submission");
        second.setJson(second.getJson().replace(first.getFormSubmissionId(), second.getFormSubmissionId()));
        cards.add(first);
        cards.add(second);
        assertEquals(HIDDEN, evaluate(cards, "negative", null, successful()));
    }

    @Test
    public void newCardWithoutHtsKeepsTheEarlierRecordedExclusion() throws Exception {
        List<Visit> cards = closedDay(25, "known_positive");
        cards.addAll(closedDay(26, null));
        assertEquals(HIDDEN, evaluate(cards, "negative", null, successful()));
    }

    @Test
    public void exactHtsAndScreeningFallbackExclusionsAlsoSuppressConsentNoRetry() throws Exception {
        for (String result : new String[]{"positive", "known_positive", "inconclusive", "refused_results"}) {
            assertEquals(HIDDEN, evaluate(closedDay(26, result), "negative", false, successful()));
        }
        assertEquals(HIDDEN, evaluate(closedDay(26, null), "positive", false, successful()));
        assertEquals(CONSENT_DECLINED, evaluate(closedDay(26, "negative"), "positive", false, successful()));
    }

    @Test
    public void aRealMissingResultAllowsConsentNoRetryAndConfirmedRegistrationHasNoLaunch() throws Exception {
        assertEquals(CONSENT_DECLINED, evaluate(closedDay(26, null), null, false, successful()));
        assertTrue(evaluate(closedDay(26, "negative"), null, false, successful()).canRegister());
        MarpPrepRegistrationEntry registered = evaluate(new ArrayList<>(), "positive", true, successful());
        assertEquals(REGISTERED, registered);
        assertFalse(registered.canRegister());
    }

    @Test
    public void unreadableOrMismatchedBiomedicalPayloadDoesNotCountAsMissingHts() {
        List<Visit> cards = closedDay(26, null);
        Visit biomedical = cards.get(0);
        biomedical.setJson(biomedical.getJson().replace(biomedical.getFormSubmissionId(), "another-submission"));
        assertThrows(JSONException.class, () -> evaluate(cards, null, null, successful()));
        biomedical.setJson("{\"obs\":[]}");
        assertThrows(JSONException.class, () -> evaluate(cards, null, null, successful()));
    }

    @Test
    public void editedBiomedicalNegativeNeedsItsOwnEventAndProjectionBeforeRegistration() throws Exception {
        assertPersistedResults("positive", null, "negative", PENDING, true);
    }

    private static void assertPersistedResults(String screening, String earlierResult, String latestResult,
                                               MarpPrepRegistrationEntry expected) throws Exception {
        assertPersistedResults(screening, earlierResult, latestResult, expected, false);
    }

    private static void assertPersistedResults(String screening, String earlierResult, String latestResult,
                                               MarpPrepRegistrationEntry expected, boolean replaceBiomedical)
            throws Exception {
        try (SQLiteDatabase sqlite = SQLiteDatabase.create(null)) {
            var database = Shadow.newInstanceOf(net.zetetic.database.sqlcipher.SQLiteDatabase.class);
            ReflectionHelpers.setField(Shadow.<HostDatabase>extract(database), "database", sqlite);
            VisitRepository visits = new VisitRepository() {
                @Override
                public net.zetetic.database.sqlcipher.SQLiteDatabase getWritableDatabase() {
                    return database;
                }

                @Override
                public net.zetetic.database.sqlcipher.SQLiteDatabase getReadableDatabase() {
                    return database;
                }
            };
            KvpLibrary previous = ReflectionHelpers.getStaticField(KvpLibrary.class, "instance");
            KvpLibrary library = mock(KvpLibrary.class);
            when(library.visitRepository()).thenReturn(visits);
            ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", library);
            try {
                VisitRepository.createTable(database);
                sqlite.execSQL(VisitRepository.ADD_VISIT_GROUP_COLUMN);
                VisitDetailsRepository.createTable(database);
                sqlite.execSQL("CREATE TABLE event (baseEntityId TEXT, eventType TEXT, formSubmissionId TEXT, "
                        + "eventDate INTEGER, dateCreated INTEGER, json TEXT)");
                sqlite.execSQL("CREATE TABLE ec_prep_register (base_entity_id TEXT, agreed_to_use_prep TEXT)");

                String screeningId = "synthetic-screening-submission";
                String screeningJson = payload(KVP_REGISTRATION, screeningId, "hiv_status_on_screening", screening);
                storeEvent(sqlite, KVP_REGISTRATION, screeningId, day(24, 8, 0).getTimeInMillis(), screeningJson);
                List<Visit> earlier = closedDay(25, earlierResult);
                List<Visit> latest = closedDay(26, latestResult);
                if (replaceBiomedical) {
                    Visit biomedical = latest.get(0);
                    biomedical.setJson(biomedicalSnapshot(biomedical, biomedical.getFormSubmissionId()).toString());
                } else {
                    storeProcessedDay(sqlite, earlier);
                    assertEquals(earlier.get(0).getJson(), visits.getVisitByVisitId(earlier.get(0).getVisitId()).getJson());
                }
                storeProcessedDay(sqlite, latest);
                for (Visit card : latest) {
                    assertEquals(Outcome.LOCAL_SUCCESS, MarpVisitProcessing.getLocalOutcome(card));
                }

                MarpPrepRegistrationEntry entry = MarpPrepRegistrationReadback.read(visits, CLIENT, 28, TODAY);
                assertEquals(expected, entry);
                assertEquals(expected == PENDING, entry.canRegister());
                assertEquals(expected, MarpPrepRegistrationReadback.read(visits, CLIENT, 28, TODAY));
                assertEquals("positive".equals(screening),
                        MarpPrepRegistrationReadback.hasPositiveEnrollmentScreening(visits, CLIENT));
                try (var statement = sqlite.compileStatement("SELECT json FROM event WHERE formSubmissionId = ?")) {
                    statement.bindString(1, screeningId);
                    assertEquals(screeningJson, statement.simpleQueryForString());
                }
                Visit biomedical = latest.get(0);
                assertEquals(biomedical.getJson(), visits.getVisitByVisitId(biomedical.getVisitId()).getJson());
                if (replaceBiomedical) {
                    assertBiomedicalReplacementGate(sqlite, visits, latest);
                }
            } finally {
                ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", previous);
            }
        }
    }

    private static void assertBiomedicalReplacementGate(SQLiteDatabase sqlite, VisitRepository visits, List<Visit> cards)
            throws Exception {
        Visit original = cards.get(0);
        String revision = "synthetic-edited-biomedical";
        JSONObject amended = biomedicalSnapshot(original, revision);
        Event previousEvent = JsonFormUtils.gson.fromJson(original.getJson(), Event.class);
        Event amendedEvent = JsonFormUtils.gson.fromJson(amended.toString(), Event.class);
        previousEvent.setEventDate(original.getDate());
        amendedEvent.setEventDate(original.getDate());
        MarpBiomedicalVisitRevisions.linkReplacement(amendedEvent, previousEvent, original);
        amended.put("details", new JSONObject(amendedEvent.getDetails()));
        JSONObject staged = new JSONObject(amended.toString()).put("eventDate", original.getDate().getTime());
        Visit amendment = visit(KVP_BIO_MEDICAL_SERVICE_VISIT, 26, "negative");
        amendment.setFormSubmissionId(revision);
        amendment.setProcessed(false);
        amendment.setCreatedAt(original.getDate());
        amendment.setUpdatedAt(TODAY.getTime());
        amendment.setJson(amended.toString());
        amendment.setPreProcessedJson(staged.toString());
        MarpBiomedicalVisitRevisions.replaceLocal(visits, original, amendment, amendedEvent);

        Visit replacement = visits.getVisitByVisitId(original.getVisitId());
        assertEquals(revision, replacement.getFormSubmissionId());
        assertEquals(original.getDate(), replacement.getDate());
        JSONArray retained = new JSONObject(replacement.getJson()).getJSONArray("obs");
        JSONArray toProcess = new JSONObject(replacement.getPreProcessedJson()).getJSONArray("obs");
        assertEquals("negative", retained.getJSONObject(0).getJSONArray("values").getString(0));
        assertTrue(MarpBiomedicalCompletion.isComplete(replacement, "Male", retained));
        assertTrue(MarpBiomedicalCompletion.isComplete(replacement, "Male", toProcess));
        assertEquals(Outcome.STALE_OR_INVALID, MarpVisitProcessing.getLocalOutcome(original));
        for (Visit other : cards.subList(1, cards.size())) {
            assertEquals(Outcome.LOCAL_SUCCESS, MarpVisitProcessing.getLocalOutcome(other));
        }
        assertTrue(MarpVisitStatus.read(visits, CLIENT, TODAY).isCompleteToday());
        assertEquals(Outcome.NOT_ENQUEUED, MarpVisitProcessing.getLocalOutcome(replacement));
        assertTrue(new KvpServiceActionHandler().canOfferProcessVisit(replacement));
        assertEquals(HIDDEN, MarpPrepRegistrationReadback.read(visits, CLIENT, 28, TODAY));
        assertEquals(HIDDEN, MarpPrepRegistrationReadback.read(visits, CLIENT, 28, day(27, 9, 0)));

        storeEvent(sqlite, KVP_BIO_MEDICAL_SERVICE_VISIT, revision, replacement.getDate().getTime(), amended.toString());
        assertEquals(Outcome.ENQUEUE_INCOMPLETE, MarpVisitProcessing.getLocalOutcome(replacement));
        sqlite.execSQL("UPDATE visits SET processed = 1 WHERE visit_id = ?", new Object[]{original.getVisitId()});
        assertEquals(Outcome.QUEUED, MarpVisitProcessing.getLocalOutcome(replacement));
        assertEquals(HIDDEN, MarpPrepRegistrationReadback.read(visits, CLIENT, 28, day(27, 9, 0)));

        sqlite.execSQL("INSERT INTO ec_kvp_bio_medical_services VALUES (?, ?)", new Object[]{revision, CLIENT});
        assertEquals(Outcome.LOCAL_SUCCESS, MarpVisitProcessing.getLocalOutcome(replacement));
        assertEquals(PENDING, MarpPrepRegistrationReadback.read(visits, CLIENT, 28, TODAY));
        assertEquals(PENDING, MarpPrepRegistrationReadback.read(visits, CLIENT, 28, day(27, 9, 0)));
        sqlite.execSQL("INSERT INTO ec_prep_register VALUES (?, 'yes')", new Object[]{CLIENT});
        assertEquals(REGISTERED, MarpPrepRegistrationReadback.read(visits, CLIENT, 28, day(27, 9, 0)));
    }

    private static JSONObject biomedicalSnapshot(Visit visit, String submission) throws JSONException {
        JSONObject snapshot = new JSONObject(payload(KVP_BIO_MEDICAL_SERVICE_VISIT, submission, "hiv_status", "negative"))
                .put("eventDate", JsonFormUtils.gson.toJsonTree(visit.getDate()).getAsString());
        JSONArray obs = snapshot.getJSONArray("obs");
        obs.put(observation("client_status", "new_visit"));
        obs.put(observation("other_kvp_category", "none"));
        obs.put(observation("tested_hiv", "yes"));
        return snapshot;
    }

    private static JSONObject observation(String field, String value) throws JSONException {
        return new JSONObject().put("fieldCode", field).put("values", new JSONArray().put(value));
    }

    private static void storeProcessedDay(SQLiteDatabase sqlite, List<Visit> cards) {
        List<String> tables = List.of("ec_kvp_bio_medical_services", "ec_kvp_behavioral_services",
                "ec_kvp_structural_services", "ec_kvp_other_services");
        for (int index = 0; index < cards.size(); index++) {
            Visit card = cards.get(index);
            long date = card.getDate().getTime();
            sqlite.execSQL("INSERT INTO visits (visit_id, visit_type, base_entity_id, visit_date, visit_json, "
                    + "form_submission_id, processed, updated_at, created_at) VALUES (?, ?, ?, ?, ?, ?, 1, ?, ?)",
                    new Object[]{card.getVisitId(), card.getVisitType(), CLIENT, date, card.getJson(),
                            card.getFormSubmissionId(), date, date});
            storeEvent(sqlite, card.getVisitType(), card.getFormSubmissionId(), date, card.getJson());
            String table = tables.get(index);
            sqlite.execSQL("CREATE TABLE IF NOT EXISTS " + table + " (base_entity_id TEXT, entity_id TEXT)");
            sqlite.execSQL("INSERT INTO " + table + " VALUES (?, ?)", new Object[]{card.getFormSubmissionId(), CLIENT});
        }
    }

    private static void storeEvent(SQLiteDatabase sqlite, String type, String submission, long date, String json) {
        sqlite.execSQL("INSERT INTO event VALUES (?, ?, ?, ?, ?, ?)",
                new Object[]{CLIENT, type, submission, date, date, json});
    }

    private static MarpPrepRegistrationEntry evaluate(List<Visit> cards, String screening, Boolean consent,
                                                       Function<Visit, Outcome> outcome) throws JSONException {
        return MarpPrepRegistrationReadback.evaluate(cards, CLIENT, 28, TODAY, screening, consent, outcome);
    }

    private static Function<Visit, Outcome> successful() {
        return visit -> Outcome.LOCAL_SUCCESS;
    }

    private static List<Visit> closedDay(int serviceDate, String result) {
        List<Visit> cards = new ArrayList<>();
        cards.add(visit(KVP_BIO_MEDICAL_SERVICE_VISIT, serviceDate, result));
        cards.add(visit(KVP_BEHAVIORAL_SERVICE_VISIT, serviceDate, null));
        cards.add(visit(KVP_STRUCTURAL_SERVICE_VISIT, serviceDate, null));
        cards.add(visit(KVP_OTHER_SERVICE_VISIT, serviceDate, null));
        return cards;
    }

    private static Visit visit(String type, int serviceDate, String result) {
        Visit visit = new Visit();
        visit.setBaseEntityId(CLIENT);
        visit.setVisitType(type);
        visit.setDate(day(serviceDate, 0, 1).getTime());
        visit.setVisitId(type + "-" + serviceDate);
        visit.setFormSubmissionId(visit.getVisitId() + "-submission");
        visit.setProcessed(true);
        visit.setJson(payload(type, visit.getFormSubmissionId(), "hiv_status", result));
        return visit;
    }

    private static String payload(String type, String submission, String field, String result) {
        String observations = result == null ? "[]" : "[{\"fieldCode\":" + JSONObject.quote(field)
                + ",\"values\":[" + JSONObject.quote(result) + "]}]";
        return "{\"baseEntityId\":\"" + CLIENT + "\",\"eventType\":\"" + type
                + "\",\"formSubmissionId\":\"" + submission + "\",\"obs\":" + observations + "}";
    }

    private static Calendar day(int date, int hour, int minute) {
        Calendar time = Calendar.getInstance(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
        time.clear();
        time.set(2026, Calendar.NOVEMBER, date, hour, minute);
        return time;
    }
}
