package org.smartregister.chw.hf.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.shadows.ShadowLooper.idleMainLooper;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.kvp.util.Constants.PrEP_FOLLOWUP_FORMS.SCREENING;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.app.Application;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.gson.Gson;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.DateTime;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.annotation.Config;
import org.smartregister.chw.anc.AncLibrary;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDirectHivStop;
import org.smartregister.chw.hf.interactor.PrEPMedicalHistoryInteractor;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.repository.VisitRepository.PrEPVisitWrite;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.chw.kvp.util.VisitUtils;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.domain.db.EventClient;
import org.smartregister.repository.AllSharedPreferences;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.stream.Collectors;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPHivCtcHistoryTest {
    private static final String CLIENT = "synthetic-prep-hiv-ctc";
    private static final String TESTING = "prep_hiv_testing";
    private static final String RESULT = "prep_hiv_result";
    private static final String ENROLLED = "prep_ctc_enrolled";
    private static final String CTC_ID = "prep_ctc_id";
    private static final String RECEIVED = "tested_received_results";
    private static final String NUMBER = "90-12-0345-000678";
    private static final DateTime SERVICE = DateTime.parse("2026-12-08T10:00:00.123Z");
    private static final TimeZone CLINIC = TimeZone.getTimeZone("Africa/Dar_es_Salaam");

    private SQLiteDatabase database;
    private VisitRepository visits;
    private VisitDetailsRepository details;

    @Before
    public void openRepositories() throws Exception {
        assumeTrue("Use the SQLCipher JDBC host adapter", Boolean.getBoolean("prep.hiv.ctc.history.host"));
        database = SQLiteDatabase.openDatabase(":memory:", "", null, 0, null);
        visits = new VisitRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return database; }
            @Override public SQLiteDatabase getWritableDatabase() { return database; }
        };
        details = new VisitDetailsRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return database; }
        };
        VisitRepository.createTable(database);
        database.execSQL(VisitRepository.ADD_VISIT_GROUP_COLUMN);
        VisitDetailsRepository.createTable(database);

        KvpLibrary kvp = mock(KvpLibrary.class);
        when(kvp.visitRepository()).thenReturn(visits);
        when(kvp.visitDetailsRepository()).thenReturn(details);
        when(kvp.getSourceDateFormat()).thenReturn("dd-MM-yyyy");
        when(kvp.getSaveDateFormat()).thenReturn("yyyy-MM-dd");
        setLibrary(KvpLibrary.class, kvp);
        AncLibrary anc = mock(AncLibrary.class);
        when(anc.visitRepository()).thenReturn(new org.smartregister.chw.anc.repository.VisitRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return database; }
        });
        when(anc.visitDetailsRepository()).thenReturn(new org.smartregister.chw.anc.repository.VisitDetailsRepository() {
            @Override public SQLiteDatabase getReadableDatabase() { return database; }
        });
        setLibrary(AncLibrary.class, anc);
    }

    @After
    public void closeRepositories() throws Exception {
        if (database != null) {
            database.close();
            setLibrary(KvpLibrary.class, null);
            setLibrary(AncLibrary.class, null);
        }
    }

    @Test
    @Config(qualifiers = "sw")
    public void rendersSavedAndDownloadedAnswersInEnglish() throws Exception {
        verifyHistory("en", new HivLabels("HIV testing", "Tested and received results", "HIV status",
                        "Negative", "Positive", "Indeterminate", "Not tested", "Refused results"),
                new CtcLabels("Has the client been enrolled into CTC?", "Yes", "No", "CTC ID"),
                "PrEP status in this visit", "Stopped PrEP – HIV positive");
    }

    @Test
    @Config(qualifiers = "en")
    public void rendersSavedAndDownloadedAnswersInKiswahili() throws Exception {
        verifyHistory("sw", new HivLabels("Upimaji wa VVU", "Amepima na kupokea majibu", "Hali ya VVU",
                        "Hasi", "Chanya", "Majibu tata", "Hajapima", "Amekataa majibu"),
                new CtcLabels("Je, mteja ameandikishwa CTC?", "Ndiyo", "Hapana", "Namba ya CTC"),
                "Hali ya PrEP katika hudhurio", "Ameacha PrEP – ana VVU");
    }

    private static final class HivLabels {
        private final String testing;
        private final String received;
        private final String status;
        private final String negative;
        private final String positive;
        private final String indeterminate;
        private final String notTested;
        private final String refused;

        private HivLabels(String testing, String received, String status, String negative, String positive,
                          String indeterminate, String notTested, String refused) {
            this.testing = testing;
            this.received = received;
            this.status = status;
            this.negative = negative;
            this.positive = positive;
            this.indeterminate = indeterminate;
            this.notTested = notTested;
            this.refused = refused;
        }
    }

    private static final class CtcLabels {
        private final String enrolled;
        private final String yes;
        private final String no;
        private final String id;

        private CtcLabels(String enrolled, String yes, String no, String id) {
            this.enrolled = enrolled;
            this.yes = yes;
            this.no = no;
            this.id = id;
        }
    }

    private void verifyHistory(String language, HivLabels hiv, CtcLabels ctc, String prepStatus, String stopped)
            throws Exception {
        String testedRow = hiv.testing + "\n" + hiv.received;
        save("old-negative", 0, Map.of(TESTING, RECEIVED, RESULT, "negative"));
        Visit positiveVisit = save("positive-yes", 1,
                Map.of(TESTING, RECEIVED, RESULT, "positive", ENROLLED, "yes", CTC_ID, NUMBER));
        recordDirectStop(positiveVisit);
        download("remote-no", 2, Map.of(TESTING, RECEIVED, RESULT, "positive", ENROLLED, "no", CTC_ID, NUMBER));
        save("indeterminate", 3, Map.of(TESTING, RECEIVED, RESULT, "indeterminate"));
        save("untested", 4, Map.of(TESTING, "not_tested", RESULT, "positive", ENROLLED, "yes", CTC_ID, NUMBER));
        save("unconfirmed", 5, Map.of(TESTING, "refused_results", RESULT, "positive"));
        download("interview-only", 6, Map.of(RESULT, "positive", ENROLLED, "yes", CTC_ID, NUMBER));
        download("legacy-missing", 7, Map.of());
        save("tested-no-result", 8, Map.of(TESTING, RECEIVED));
        save("detail-only", 9, Map.of(TESTING, RECEIVED, RESULT, "positive", ENROLLED, "yes", CTC_ID, NUMBER));
        database.execSQL("UPDATE visits SET visit_json = NULL WHERE visit_id = 'detail-only'");
        save("missing-id", 10, Map.of(TESTING, RECEIVED, RESULT, "positive", ENROLLED, "yes"));
        download("remote-yes", 11, Map.of(TESTING, RECEIVED, RESULT, "positive", ENROLLED, "yes", CTC_ID, NUMBER));

        List<org.smartregister.chw.anc.domain.Visit> selected = new ArrayList<>(
                PrEPMedicalHistoryInteractor.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT));
        assertEquals(12, selected.size());
        assertEquals("old-negative-submitted", selected.get(0).getFormSubmissionId());
        assertEquals("detail-only-submitted", selected.get(9).getFormSubmissionId());
        assertEquals("remote-yes", selected.get(11).getFormSubmissionId());
        assertEquals(List.of(
                List.of(testedRow, hiv.status + "\n" + hiv.negative),
                List.of(testedRow, hiv.status + "\n" + hiv.positive, ctc.enrolled + "\n" + ctc.yes, ctc.id + "\n" + NUMBER,
                        prepStatus + "\n" + stopped),
                List.of(testedRow, hiv.status + "\n" + hiv.positive, ctc.enrolled + "\n" + ctc.no),
                List.of(testedRow, hiv.status + "\n" + hiv.indeterminate),
                List.of(hiv.testing + "\n" + hiv.notTested),
                List.of(hiv.testing + "\n" + hiv.refused),
                List.of(), List.of(), List.of(testedRow),
                List.of(testedRow, hiv.status + "\n" + hiv.positive, ctc.enrolled + "\n" + ctc.yes, ctc.id + "\n" + NUMBER),
                List.of(testedRow, hiv.status + "\n" + hiv.positive, ctc.enrolled + "\n" + ctc.yes),
                List.of(testedRow, hiv.status + "\n" + hiv.positive, ctc.enrolled + "\n" + ctc.yes, ctc.id + "\n" + NUMBER)),
                readHistory(language, selected, hiv.testing, hiv.status, ctc.enrolled, ctc.id, prepStatus));
    }

    @Test
    public void usesOnlyTheSelectedRevisionAfterHistoryEdit() throws Exception {
        Visit original = save("corrected", 0, Map.of(TESTING, RECEIVED, RESULT, "negative"));
        List<org.smartregister.chw.anc.domain.Visit> oldSelection = new ArrayList<>(
                PrEPMedicalHistoryInteractor.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT));
        oldSelection.get(0).setJson(null);
        Visit edited = snapshot("corrected", "corrected-edit", 0, Map.of(TESTING, "not_tested"));
        visits.replacePrEPHistoryVisit(original, edited, () -> {});
        assertNull(visits.getPrEPVisit(CLIENT, "corrected", original.getFormSubmissionId()));
        verifyStorage("corrected", "corrected-edit", Map.of(TESTING, "not_tested"), true);
        assertEquals(List.of(List.of()), readHistory("en", oldSelection, "HIV testing", "HIV status"));
        assertEquals(List.of(List.of("HIV testing\nNot tested")), readHistory("en", new ArrayList<>(
                PrEPMedicalHistoryInteractor.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)), "HIV testing", "HIV status"));
    }

    @Test
    public void ignoresConflictingObservationsAndAnEventForAnotherSubmission() throws Exception {
        save("conflicting", 0, Map.of(TESTING, RECEIVED, RESULT, "positive", ENROLLED, "yes", CTC_ID, NUMBER));
        save("foreign-submission", 1, Map.of(TESTING, RECEIVED, RESULT, "negative"));
        List<org.smartregister.chw.anc.domain.Visit> selected = new ArrayList<>(
                PrEPMedicalHistoryInteractor.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT));
        JSONObject event = new JSONObject(selected.get(0).getJson());
        event.getJSONArray("obs").put(new JSONObject().put("formSubmissionField", RESULT).put("fieldCode", RESULT)
                .put("values", new JSONArray().put("negative")));
        selected.get(0).setJson(event.toString());
        selected.get(1).setJson(new JSONObject(selected.get(1).getJson())
                .put("formSubmissionId", "superseded-submission").toString());
        assertEquals(List.of(List.of("HIV testing\nTested and received results"), List.of()),
                readHistory("en", selected, "HIV testing", "HIV status", "Has the client been enrolled into CTC?",
                        "CTC ID"));
    }

    private void recordDirectStop(Visit selected) throws Exception {
        Event event = new Gson().fromJson(selected.getJson(), Event.class);
        event.setFormSubmissionId("positive-stopped");
        event.addObs(observation("visit_type", "returning_client"));
        event.addObs(observation("should_initiate", "no"));
        event.addObs(observation("prep_hiv_test_date", "09-12-2026"));
        Visit stopped = NCUtil.eventToVisit(event, selected.getVisitId());
        Map<String, List<VisitDetail>> grouped = stopped.getVisitDetails();
        grouped.values().stream().flatMap(List::stream).forEach(detail -> {
            detail.setCreatedAt(selected.getDate());
            detail.setUpdatedAt(selected.getDate());
        });
        List<String> proof = List.of("visit_type", "should_initiate", TESTING, RESULT, "prep_hiv_test_date")
                .stream().map(field -> grouped.get(field).get(0).getVisitDetailsId()).collect(Collectors.toList());
        proof.add("09-12-2026");
        PrEPDirectHivStop.record(event, new Gson().toJson(proof));
        grouped.putAll(NCUtil.eventsObsToDetails(event.getObs().stream()
                .filter(obs -> List.of(PrEPDirectHivStop.STATUS, PrEPDirectHivStop.REASON)
                        .contains(obs.getFormSubmissionField())).collect(Collectors.toList()), selected.getVisitId(), CLIENT));
        stopped.setJson(KvpJsonFormUtils.gson.toJson(event));
        stopped.setPreProcessedJson(stopped.getJson());
        visits.replacePrEPHistoryVisit(selected, stopped, () -> {});
    }

    private static Obs observation(String field, String value) {
        return new Obs("concept", "text", field, "", List.of(value), List.of(), null, field);
    }

    private Visit save(String id, int day, Map<String, String> answers) throws Exception {
        Visit draft = snapshot(id, id + "-draft", day, answers);
        Date date = draft.getDate();
        visits.savePrEPVisit(draft, false, null, PrEPVisitWrite.SAVE_DRAFT, date, CLINIC, () -> true);
        verifyStorage(id, draft.getFormSubmissionId(), answers, true);
        assertTrue(PrEPMedicalHistoryInteractor.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT).stream()
                .noneMatch(visit -> id.equals(visit.getVisitId())));
        Visit accepted = snapshot(id, id + "-submitted", day, answers);
        visits.savePrEPVisit(accepted, true, draft.getFormSubmissionId(), PrEPVisitWrite.SUBMIT, date, CLINIC, () -> true);
        verifyStorage(id, accepted.getFormSubmissionId(), answers, true);
        return accepted;
    }

    private void download(String submission, int day, Map<String, String> answers) throws Exception {
        Event saved = returnedScreening(submission, day, answers);
        Gson gson = new Gson();
        org.smartregister.domain.Event downloaded = new org.smartregister.domain.Event()
                .withBaseEntityId(CLIENT).withFormSubmissionId(submission)
                .withEventType(PrEP_FOLLOWUP_VISIT).withEventDate(SERVICE.plusDays(day));
        if (saved.getObs() != null) {
            saved.getObs().forEach(obs ->
                    downloaded.addObs(gson.fromJson(gson.toJson(obs), org.smartregister.domain.Obs.class)));
        }
        NCUtil.processKvpVisit(new EventClient(downloaded, null), database);
        Visit projected = visits.getVisitByFormSubmissionID(submission);
        assertNotNull(projected);
        verifyStorage(projected.getVisitId(), submission, answers, false);
    }

    private Visit snapshot(String visitId, String submission, int day, Map<String, String> answers) throws Exception {
        return NCUtil.eventToVisit(returnedScreening(submission, day, answers), visitId);
    }

    private Event returnedScreening(String submission, int day, Map<String, String> answers) throws Exception {
        JSONObject form;
        try (var asset = RuntimeEnvironment.getApplication().getAssets().open("json.form/prep_screening.json")) {
            form = new JSONObject(new String(asset.readAllBytes(), StandardCharsets.UTF_8));
        }
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        for (Map.Entry<String, String> answer : answers.entrySet()) {
            getFieldJSONObject(fields, answer.getKey()).put("value", answer.getValue());
        }
        Event event = KvpJsonFormUtils.processVisitJsonForm(mock(AllSharedPreferences.class), CLIENT,
                PrEP_FOLLOWUP_VISIT, Map.of(SCREENING, form.toString()), "ec_prep_followup");
        event.setFormSubmissionId(submission);
        event.setEventDate(SERVICE.plusDays(day).toDate());
        return event;
    }

    private void verifyStorage(String visitId, String submission, Map<String, String> answers,
                               boolean hasDetailJson) throws Exception {
        Visit exact = visits.getPrEPVisit(CLIENT, visitId, submission);
        assertNotNull(exact);
        Event event = new Gson().fromJson(exact.getJson(), Event.class);
        Map<String, List<VisitDetail>> stored = VisitUtils.getVisitGroups(details.getPrEPVisitDetails(visitId));
        for (Map.Entry<String, String> answer : answers.entrySet()) {
            String key = answer.getKey();
            List<Object> observed = event.getObs().stream().filter(obs -> key.equals(obs.getFormSubmissionField()))
                    .flatMap(obs -> obs.getValues().stream()).collect(Collectors.toList());
            assertEquals(key + " on " + submission, List.of(answer.getValue()), observed);
            assertEquals(key, 1, stored.get(key).size());
            VisitDetail detail = stored.get(key).get(0);
            assertEquals(key, answer.getValue(), detail.getDetails());
            if (hasDetailJson) {
                assertEquals(key, answer.getValue(),
                        new JSONObject(detail.getJsonDetails()).getJSONArray("values").getString(0));
            }
        }
    }

    private List<List<String>> readHistory(String language, List<org.smartregister.chw.anc.domain.Visit> selected,
                                           String... captions) {
        Application application = RuntimeEnvironment.getApplication();
        new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(application))
                .saveLanguagePreference(language);
        PrEPPreferenceHistoryTest.HistoryActivity history =
                Robolectric.buildActivity(PrEPPreferenceHistoryTest.HistoryActivity.class).get();
        MemberObject member = new MemberObject();
        member.setBaseEntityId(CLIENT);
        PrEPMedicalHistoryActivity.startMe(history, member);
        history.initializePresenter();
        idleMainLooper();
        LinearLayout cards = history.renderView(selected)
                .findViewById(org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails);
        List<List<String>> values = new ArrayList<>();
        for (int card = cards.getChildCount() - 1; card >= 0; card--) {
            LinearLayout rows = cards.getChildAt(card).findViewById(R.id.visit_details_layout);
            List<String> screening = new ArrayList<>();
            for (int i = 0; i < rows.getChildCount(); i++) {
                TextView row = (TextView) rows.getChildAt(i);
                String text = row.getText().toString().trim();
                if (row.getVisibility() == View.VISIBLE && List.of(captions).stream()
                        .anyMatch(caption -> text.startsWith(caption + "\n"))) {
                    screening.add(text);
                }
            }
            values.add(screening);
        }
        return values;
    }

    private static void setLibrary(Class<?> type, Object library) {
        ReflectionHelpers.setStaticField(type, "instance", library);
    }
}
