package org.smartregister.chw.hf.interactor;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.google.gson.Gson;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.Context;
import org.smartregister.CoreLibrary;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.activity.KvpBioMedicalServiceActivity;
import org.smartregister.chw.hf.activity.KvpStructuralServiceActivity;
import org.smartregister.chw.hf.utils.MarpEnrollmentDate;
import org.smartregister.chw.hf.utils.MarpPep;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.activity.BaseKvpVisitActivity;
import org.smartregister.chw.kvp.dao.KvpDao;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.chw.kvp.presenter.BaseKvpVisitPresenter;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.AppExecutors;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.dao.AbstractDao;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.sync.CloudantDataHandler;
import org.smartregister.util.FormUtils;
import org.smartregister.util.JsonFormUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
import static org.smartregister.chw.hf.interactor.MarpPepVisitInteractor.BIOMEDICAL;
import static org.smartregister.chw.hf.interactor.MarpPepVisitInteractor.STRUCTURAL;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_REGISTRATION;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28, shadows = {
        MarpPepScreeningAdmissionTest.DaoRows.class, MarpPepScreeningAdmissionTest.MemberData.class,
        MarpPepScreeningAdmissionTest.StockForms.class, MarpPepScreeningAdmissionTest.CloudantStore.class,
        MarpPepScreeningAdmissionTest.ScreeningDatabase.class
})
public class MarpPepScreeningAdmissionTest {
    private static final String CLIENT = "synthetic-pep-client";
    private static final String SCREENING_FIELD = "hiv_status_on_screening";
    private static final String EXACT = "synthetic-screening-submission";
    private static final Gson GSON = new Gson();

    private final VisitRepository visits = mock(VisitRepository.class);
    private final VisitDetailsRepository details = mock(VisitDetailsRepository.class);
    private final Map<String, Visit> cards = new LinkedHashMap<>();
    private final Map<String, List<VisitDetail>> cardDetails = new LinkedHashMap<>();
    private SQLiteDatabase events;
    private KvpLibrary previousKvp;
    private CoreLibrary previousCore;
    private FormUtils previousForms;

    @Before
    public void setUp() throws Exception {
        events = SQLiteDatabase.create(null);
        events.execSQL("CREATE TABLE event (baseEntityId TEXT, eventType TEXT, json TEXT, "
                + "formSubmissionId TEXT, eventDate INTEGER, dateCreated INTEGER)");
        net.zetetic.database.sqlcipher.SQLiteDatabase cipher =
                Shadow.newInstanceOf(net.zetetic.database.sqlcipher.SQLiteDatabase.class);
        ((ScreeningDatabase) Shadow.extract(cipher)).events = events;
        when(visits.getReadableDatabase()).thenReturn(cipher);
        when(visits.getWritableDatabase()).thenReturn(cipher);
        when(visits.getVisits(eq(CLIENT), anyString())).thenAnswer(call -> cardsOfType(call.getArgument(1)));
        when(visits.getLatestVisit(eq(CLIENT), anyString())).thenAnswer(call -> latest(call.getArgument(1)));
        when(visits.getVisitByVisitId(anyString())).thenAnswer(call -> cards.get(call.getArgument(0)));
        when(visits.getVisitByVisitId(eq(cipher), anyString())).thenAnswer(call -> cards.get(call.getArgument(1)));
        doAnswer(call -> {
            Visit visit = call.getArgument(0);
            cards.put(visit.getVisitId(), visit);
            return null;
        }).when(visits).addVisit(any(Visit.class));
        doAnswer(call -> {
            String id = call.getArgument(0);
            cards.remove(id);
            cardDetails.remove(id);
            return null;
        }).when(visits).deleteVisit(anyString());
        when(details.getVisits(anyString()))
                .thenAnswer(call -> cardDetails.getOrDefault(call.getArgument(0), List.of()));
        doAnswer(call -> {
            VisitDetail detail = call.getArgument(0);
            cardDetails.computeIfAbsent(detail.getVisitId(), id -> new ArrayList<>()).add(detail);
            return null;
        }).when(details).addVisitDetails(any(VisitDetail.class));

        previousKvp = ReflectionHelpers.getStaticField(KvpLibrary.class, "instance");
        previousCore = ReflectionHelpers.getStaticField(CoreLibrary.class, "instance");
        previousForms = ReflectionHelpers.getStaticField(FormUtils.class, "instance");
        FormUtils forms = mock(FormUtils.class);
        when(forms.getFormJson(anyString())).thenAnswer(call -> new JSONObject(Files.readString(
                Path.of("src/main/assets/json.form", call.getArgument(0) + ".json"))));
        ReflectionHelpers.setStaticField(FormUtils.class, "instance", forms);
        Context context = mock(Context.class);
        when(context.applicationContext()).thenReturn(RuntimeEnvironment.getApplication());
        when(context.allSharedPreferences()).thenReturn(mock(AllSharedPreferences.class));
        CoreLibrary.init(context);
        KvpLibrary.init(context, null, 67, 32);
        ReflectionHelpers.setField(KvpLibrary.getInstance(), "visitRepository", visits);
        ReflectionHelpers.setField(KvpLibrary.getInstance(), "visitDetailsRepository", details);
        DaoRows.hivResult = "";
        MemberData.enrolled = false;
    }

    @After
    public void tearDown() {
        events.close();
        ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", previousKvp);
        ReflectionHelpers.setStaticField(CoreLibrary.class, "instance", previousCore);
        ReflectionHelpers.setStaticField(FormUtils.class, "instance", previousForms);
    }

    @Test
    public void screeningPositiveHidesStructuralPepAfterSavingSexualViolence() throws Exception {
        saveScreening("Positive");
        KvpStructuralServiceInteractor interactor = new KvpStructuralServiceInteractor();
        KvpStructuralServiceActivity card = openStructural(interactor, false);
        assertNull(action(card, R.string.kvp_pep_assesment));
        saveSexualViolence(card);
        assertEquals(BaseKvpVisitAction.Status.COMPLETED, action(card, R.string.kvp_gbv_analysis).getActionStatus());
        assertPep(false, card);
        interactor.saveCurrentCard(false, CLIENT, card.getKvpVisitActions(), "");
        assertNull(latest(BIOMEDICAL));
        assertPep(false, openBiomedical(null));
    }

    @Test
    public void screeningPositiveHidesBiomedicalPepAfterSavingHtsWithoutResult() throws Exception {
        saveScreening("positive");
        KvpBioMedicalServiceActivity card = openBiomedical(null);
        saveHts(card, "");
        assertEquals(BaseKvpVisitAction.Status.COMPLETED, action(card, R.string.kvp_hts).getActionStatus());
        assertPep(false, card);
        verify(visits, never()).addVisit(any(Visit.class));
    }

    @Test
    public void missingNegativeAndUnverifiedScreeningAllowBothCards() throws Exception {
        assertBoth(true, "");
        saveScreening("negative");
        assertBoth(true, "");
        assertBoth(true, "negative");

        Event valid = event(CLIENT, KVP_REGISTRATION, EXACT, Map.of(SCREENING_FIELD, "positive"));
        replaceScreening("other-client", KVP_REGISTRATION, EXACT, valid);
        assertBoth(true, "");
        replaceScreening(CLIENT, BIOMEDICAL, EXACT, valid);
        assertBoth(true, "");
        replaceScreening(CLIENT, KVP_REGISTRATION, "mismatched-submission", valid);
        assertBoth(true, "");
        replaceScreening(CLIENT, KVP_REGISTRATION, EXACT,
                event("other-client", KVP_REGISTRATION, EXACT, Map.of(SCREENING_FIELD, "positive")));
        assertBoth(true, "");
        replaceScreening(CLIENT, KVP_REGISTRATION, EXACT,
                event(CLIENT, BIOMEDICAL, EXACT, Map.of(SCREENING_FIELD, "positive")));
        assertBoth(true, "");
        replaceScreening(CLIENT, KVP_REGISTRATION, EXACT,
                event(CLIENT, KVP_REGISTRATION, EXACT, Map.of("hiv_status", "positive")));
        assertBoth(true, "");
        replaceScreening(CLIENT, KVP_REGISTRATION, EXACT,
                event(CLIENT, KVP_REGISTRATION, EXACT, Map.of(SCREENING_FIELD, "known_positive")));
        assertBoth(true, "");
        replaceScreening(CLIENT, KVP_REGISTRATION, EXACT, valid);
        insertScreening(CLIENT, KVP_REGISTRATION, "tied-submission",
                event(CLIENT, KVP_REGISTRATION, "tied-submission", Map.of(SCREENING_FIELD, "negative")), 1);
        assertBoth(true, "");
        insertScreening(CLIENT, KVP_REGISTRATION, "newest-submission",
                event(CLIENT, KVP_REGISTRATION, "newest-submission", Map.of(SCREENING_FIELD, "negative")), 2);
        assertBoth(true, "");
        valid.addObs(new Obs().withFormSubmissionField(SCREENING_FIELD).withValue("negative"));
        replaceScreening(CLIENT, KVP_REGISTRATION, EXACT, valid);
        assertBoth(true, "");
    }

    @Test
    public void existingBiomedicalAndPrepExclusionsRemainInForce() throws Exception {
        saveScreening("negative");
        for (String result : List.of("positive", "known_positive")) {
            DaoRows.hivResult = result;
            assertBoth(false, "");
            DaoRows.hivResult = "";
            KvpBioMedicalServiceActivity biomedical = openBiomedical(null);
            saveHts(biomedical, result);
            assertPep(false, biomedical);
            storeBiomedical(Map.of("tested_hiv", "yes", "hiv_status", result));
            KvpStructuralServiceActivity structural = openStructural(new KvpStructuralServiceInteractor(), false);
            saveSexualViolence(structural);
            assertPep(false, structural);
            cards.clear();
        }
        MemberData.enrolled = true;
        assertBoth(false, "negative");
    }

    @Test
    public void existingBiomedicalResultKeepsItsPriorBehaviorWithPositiveScreening() throws Exception {
        saveScreening("positive");
        DaoRows.hivResult = "negative";
        assertBoth(true, "");
        DaoRows.hivResult = "";
        KvpBioMedicalServiceActivity biomedical = openBiomedical(null);
        saveHts(biomedical, "negative");
        assertPep(true, biomedical);
        storeBiomedical(Map.of("tested_hiv", "yes", "hiv_status", "negative"));
        KvpStructuralServiceActivity structural = openStructural(new KvpStructuralServiceInteractor(), false);
        saveSexualViolence(structural);
        assertPep(true, structural);
    }

    @Test
    public void ordinaryBiomedicalHydratesTheStructuralDraftAfterHtsSave() throws Exception {
        Visit draft = saveStructuralAssessment();
        KvpBioMedicalServiceActivity ordinary = openBiomedicalDraft(draft);
        assertAssessment(ordinary, MarpPep.YES, MarpPep.PROVIDED);
        saveHts(ordinary, "");
        assertAssessment(ordinary, MarpPep.YES, MarpPep.PROVIDED);
        assertSame(draft, latest(BIOMEDICAL));
        assertNull(draft.getFormSubmissionId());
        assertEquals("community", MarpPepVisitInteractor.readEvent(draft).getObs().stream()
                .filter(obs -> MarpPep.SERVICE.equals(obs.getFormSubmissionField()))
                .findFirst().orElseThrow().getValues().get(0));
    }

    @Test
    public void ordinaryBiomedicalSubmitCompletesTheSameDraftWithoutRequiringPepResave() throws Exception {
        Visit draft = saveStructuralAssessment();
        KvpBioMedicalServiceActivity ordinary = openBiomedicalDraft(draft);
        saveHts(ordinary, "");
        submitBiomedical(ordinary);
        Visit submitted = latest(BIOMEDICAL);
        assertEquals(draft.getVisitId(), submitted.getVisitId());
        assertEquals(draft.getDate(), submitted.getDate());
        assertNotNull(submitted.getFormSubmissionId());
        assertEquals(1, cardsOfType(BIOMEDICAL).size());
        assertAssessment(openBiomedical(submitted), MarpPep.YES, MarpPep.PROVIDED);
    }

    @Test
    public void ordinaryBiomedicalExplicitNoClearsTheDraftOutcome() throws Exception {
        Visit draft = saveStructuralAssessment();
        KvpBioMedicalServiceActivity ordinary = openBiomedicalDraft(draft);
        saveHts(ordinary, "");
        JSONObject assessment = new JSONObject(action(ordinary, R.string.kvp_pep_assesment).getJsonPayload());
        field(assessment, MarpPep.NEED).put("value", MarpPep.NO);
        saveForm(ordinary, R.string.kvp_pep_assesment, assessment);
        submitBiomedical(ordinary);
        Visit submitted = latest(BIOMEDICAL);
        assertEquals(draft.getVisitId(), submitted.getVisitId());
        assertAssessment(openBiomedical(submitted), MarpPep.NO, "");
    }

    @Test
    public void ordinaryBiomedicalRejectsChangedAndAmbiguousDrafts() throws Exception {
        Visit draft = saveStructuralAssessment();
        KvpBioMedicalServiceActivity ordinary = openBiomedicalDraft(draft);
        assertAssessment(ordinary, MarpPep.YES, MarpPep.PROVIDED);
        Visit revision = GSON.fromJson(GSON.toJson(draft), Visit.class);
        revision.setDate(draft.getDate());
        revision.setUpdatedAt(new Date(draft.getUpdatedAt().getTime() + 1));
        cards.put(revision.getVisitId(), revision);
        assertThrows(IllegalStateException.class, () -> submitBiomedical(ordinary));
        assertSame(revision, latest(BIOMEDICAL));

        Visit duplicate = GSON.fromJson(GSON.toJson(draft), Visit.class);
        duplicate.setVisitId("ambiguous-biomedical-draft");
        cards.put(duplicate.getVisitId(), duplicate);
        KvpBioMedicalServiceActivity ambiguous = openBiomedicalDraft(draft);
        assertAssessment(ambiguous, "", "");
        assertThrows(IllegalStateException.class, () -> submitBiomedical(ambiguous));
        assertEquals(2, cardsOfType(BIOMEDICAL).size());
    }

    @Test
    public void ordinaryBiomedicalLeavesNonmatchingDraftAndProcessedCardOutOfHydration() throws Exception {
        Visit draft = saveStructuralAssessment();
        Date sourceInstant = latest(STRUCTURAL).getDate();
        draft.setDate(new Date(sourceInstant.getTime() - 48L * 60 * 60 * 1000));
        assertAssessment(openBiomedicalDraft(draft), "", "");
        draft.setDate(new Date(sourceInstant.getTime() + 1));
        assertAssessment(openBiomedicalDraft(draft), "", "");
        draft.setDate(sourceInstant);
        draft.setBaseEntityId("other-synthetic-client");
        assertAssessment(openBiomedicalDraft(draft), "", "");
        draft.setBaseEntityId(CLIENT);
        Event assessment = MarpPepVisitInteractor.readEvent(draft);
        String exactJson = draft.getJson();
        assessment.setBaseEntityId("other-synthetic-client");
        draft.setJson(GSON.toJson(assessment));
        assertAssessment(openBiomedicalDraft(draft), "", "");
        draft.setJson(exactJson);
        draft.setFormSubmissionId("submitted-biomedical");
        draft.setProcessed(true);
        assertAssessment(openBiomedicalDraft(draft), "", "");
        assertAssessment(openBiomedical(draft), MarpPep.YES, MarpPep.PROVIDED);
    }

    @Test
    public void ordinaryBiomedicalRejectsChangedOrAmbiguousStructuralSource() throws Exception {
        Visit draft = saveStructuralAssessment();
        KvpBioMedicalServiceActivity ordinary = openBiomedicalDraft(draft);
        assertAssessment(ordinary, MarpPep.YES, MarpPep.PROVIDED);
        Visit source = latest(STRUCTURAL);
        Visit revisedSource = GSON.fromJson(GSON.toJson(source), Visit.class);
        revisedSource.setFormSubmissionId("revised-structural-source");
        cards.put(revisedSource.getVisitId(), revisedSource);
        assertThrows(IllegalStateException.class, () -> submitBiomedical(ordinary));

        revisedSource.setVisitId("another-structural-source");
        cards.put(source.getVisitId(), source);
        cards.put(revisedSource.getVisitId(), revisedSource);
        KvpBioMedicalServiceActivity ambiguous = openBiomedicalDraft(draft);
        saveHts(ambiguous, "");
        assertAssessment(ambiguous, "", "");
        assertThrows(IllegalStateException.class, () -> submitBiomedical(ambiguous));
        assertSame(draft, latest(BIOMEDICAL));
    }

    @Test
    public void exactHistoryStillDistinguishesLegacyReceivedAndNotProvided() throws Exception {
        for (String legacy : List.of(MarpPep.PROVIDED, MarpPep.NOT_PROVIDED)) {
            Visit selected = storeBiomedical(Map.of(MarpPep.SERVICE, legacy));
            KvpBioMedicalServiceActivity history = openBiomedical(selected);
            KvpBioMedicalServiceInteractor interactor = ReflectionHelpers.getField(history, "biomedicalInteractor");
            JSONObject stored = new JSONObject(action(history, R.string.kvp_pep_assesment).getJsonPayload());
            JSONObject display = interactor.preparePepForm(stored);
            boolean received = MarpPep.PROVIDED.equals(legacy);
            assertEquals(received ? MarpPep.YES : "", field(display, MarpPep.NEED).optString("value"));
            assertEquals(received ? MarpPep.PROVIDED : "", field(display, MarpPep.SERVICE).optString("value"));
            if (received) {
                saveForm(history, R.string.kvp_pep_assesment, display);
            }
            Event replacement = event(CLIENT, BIOMEDICAL, "replacement", Map.of());
            interactor.prepareEvent(replacement);
            assertEquals("", MarpEnrollmentDate.observation(replacement, MarpPep.NEED));
            assertEquals(legacy, MarpEnrollmentDate.observation(replacement, MarpPep.SERVICE));
        }
    }

    private Visit saveStructuralAssessment() throws Exception {
        KvpStructuralServiceInteractor interactor = new KvpStructuralServiceInteractor();
        KvpStructuralServiceActivity structural = openStructural(interactor, false);
        saveSexualViolence(structural);
        JSONObject assessment = new JSONObject(action(structural, R.string.kvp_pep_assesment).getJsonPayload());
        field(assessment, MarpPep.NEED).put("value", MarpPep.YES);
        field(assessment, MarpPep.SERVICE).put("value", MarpPep.PROVIDED);
        saveForm(structural, R.string.kvp_pep_assesment, assessment);
        interactor.saveCurrentCard(false, CLIENT, structural.getKvpVisitActions(), "");
        Visit draft = latest(BIOMEDICAL);
        assertNotNull(draft);
        assertEquals(latest(STRUCTURAL).getDate(), draft.getDate());
        return draft;
    }

    private static void submitBiomedical(KvpBioMedicalServiceActivity activity) throws Exception {
        KvpBioMedicalServiceInteractor interactor = ReflectionHelpers.getField(activity, "biomedicalInteractor");
        interactor.saveCurrentCard(false, CLIENT, activity.getKvpVisitActions(), "");
    }

    private static void assertAssessment(BaseKvpVisitActivity card, String need, String service) {
        assertPep(true, card);
        String payload = action(card, R.string.kvp_pep_assesment).getJsonPayload();
        assertEquals(need, MarpPep.payloadAnswer(payload, MarpPep.NEED));
        assertEquals(service, MarpPep.payloadAnswer(payload, MarpPep.SERVICE));
    }

    @Test
    public void sharedReviewKeepsTheSinglePriorAssessmentInSelectedHistory() throws Exception {
        Visit existing = storeBiomedical(Map.of("tested_hiv", "no", MarpPep.NEED, MarpPep.NO));
        KvpStructuralServiceInteractor interactor = new KvpStructuralServiceInteractor();
        KvpStructuralServiceActivity structural = openStructural(interactor, false);
        saveSexualViolence(structural);
        assertReview(structural);
        interactor.saveCurrentCard(false, CLIENT, structural.getKvpVisitActions(), "");

        KvpBioMedicalServiceActivity history = openBiomedical(existing);
        assertReview(history);
        saveScreening("positive");
        assertReview(openBiomedical(existing));
        assertSame(existing, latest(BIOMEDICAL));
        KvpStructuralServiceInteractor edit = new KvpStructuralServiceInteractor();
        KvpStructuralServiceActivity priorStructural = openStructural(edit, true);
        assertReview(priorStructural);
        JSONObject assessment = new JSONObject(action(priorStructural, R.string.kvp_pep_assesment).getJsonPayload());
        field(assessment, MarpPep.NEED).put("value", MarpPep.YES);
        field(assessment, MarpPep.SERVICE).put("value", MarpPep.PROVIDED);
        saveForm(priorStructural, R.string.kvp_pep_assesment, assessment);
        edit.saveCurrentCard(true, CLIENT, priorStructural.getKvpVisitActions(), "");

        Visit reviewed = latest(BIOMEDICAL);
        assertEquals(1, cardsOfType(BIOMEDICAL).size());
        assertEquals(existing.getVisitId(), reviewed.getVisitId());
        assertEquals(existing.getDate(), reviewed.getDate());
        assertEquals(1, MarpPepVisitInteractor.readEvent(reviewed).getObs().stream()
                .filter(obs -> MarpPep.NEED.equals(obs.getFormSubmissionField())).count());
        for (BaseKvpVisitActivity card : List.of(openBiomedical(reviewed),
                openStructural(new KvpStructuralServiceInteractor(), true))) {
            assertPep(true, card);
            BaseKvpVisitAction pep = action(card, R.string.kvp_pep_assesment);
            assertNull(pep.getSubTitle());
            assertEquals(MarpPep.YES, MarpPep.payloadAnswer(pep.getJsonPayload(), MarpPep.NEED));
            assertEquals(MarpPep.PROVIDED, MarpPep.payloadAnswer(pep.getJsonPayload(), MarpPep.SERVICE));
        }
    }

    private void assertBoth(boolean expected, String biomedicalResult) throws Exception {
        KvpStructuralServiceActivity structural = openStructural(new KvpStructuralServiceInteractor(), false);
        saveSexualViolence(structural);
        assertPep(expected, structural);
        KvpBioMedicalServiceActivity biomedical = openBiomedical(null);
        saveHts(biomedical, biomedicalResult);
        assertPep(expected, biomedical);
    }

    private KvpStructuralServiceActivity openStructural(KvpStructuralServiceInteractor interactor, boolean editing) {
        return open(KvpStructuralServiceActivity.class, interactor, "structuralInteractor", editing);
    }

    private KvpBioMedicalServiceActivity openBiomedical(Visit selected) {
        String visitId = selected == null ? null : selected.getVisitId();
        String submission = selected == null ? null : selected.getFormSubmissionId();
        return open(KvpBioMedicalServiceActivity.class,
                new KvpBioMedicalServiceInteractor(selected != null, visitId, submission, null, null),
                "biomedicalInteractor", selected != null);
    }

    private KvpBioMedicalServiceActivity openBiomedicalDraft(Visit draft) {
        return open(KvpBioMedicalServiceActivity.class,
                new KvpBioMedicalServiceInteractor(false, draft.getVisitId(), null,
                        draft.getDate().getTime(), draft.getUpdatedAt().getTime()),
                "biomedicalInteractor", false);
    }

    private static <T extends BaseKvpVisitActivity> T open(Class<T> type, MarpPepVisitInteractor interactor,
                                                           String field, boolean editing) {
        MemberObject client = new MemberObject();
        client.setBaseEntityId(CLIENT);
        client.setGender(Constants.MALE);
        ReflectionHelpers.setField(interactor, "memberObject", client);
        ReflectionHelpers.setField(interactor, "appExecutors",
                new AppExecutors(Runnable::run, Runnable::run, Runnable::run));
        T activity = mock(type, CALLS_REAL_METHODS);
        Application context = RuntimeEnvironment.getApplication();
        doReturn(context).when(activity).getContext();
        doReturn(context.getResources()).when(activity).getResources();
        doReturn(editing).when(activity).getEditMode();
        doNothing().when(activity).displayProgressBar(anyBoolean());
        doNothing().when(activity).redrawHeader(client);
        doNothing().when(activity).redrawVisitUI();
        ReflectionHelpers.setField(activity, "actionList", new LinkedHashMap<>());
        ReflectionHelpers.setField(activity, field, interactor);
        new BaseKvpVisitPresenter(client, activity, interactor).initialize();
        return activity;
    }

    private static void saveSexualViolence(KvpStructuralServiceActivity activity) throws Exception {
        JSONObject form = new JSONObject(action(activity, R.string.kvp_gbv_analysis).getJsonPayload());
        JSONObject gbv = field(form, "gbv_screening").put("value", new JSONArray(List.of(MarpPep.SEXUAL_VIOLENCE)));
        JSONArray options = gbv.getJSONArray("options");
        for (int index = 0; index < options.length(); index++) {
            JSONObject option = options.getJSONObject(index);
            option.put("value", MarpPep.SEXUAL_VIOLENCE.equals(option.getString("key")));
        }
        field(form, "post_gbv_care_provision").put("value", "yes");
        saveForm(activity, R.string.kvp_gbv_analysis, form);
    }

    private static void saveHts(KvpBioMedicalServiceActivity activity, String result) throws Exception {
        JSONObject form = new JSONObject(action(activity, R.string.kvp_hts).getJsonPayload());
        field(form, "tested_hiv").put("value", result.isEmpty() ? "no" : "yes");
        if (result.isEmpty()) {
            field(form, "hiv_status").remove("value");
        } else {
            field(form, "hiv_status").put("value", result);
        }
        saveForm(activity, R.string.kvp_hts, form);
    }

    private static JSONObject field(JSONObject form, String key) throws Exception {
        return JsonFormUtils.getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), key);
    }

    private static void saveForm(BaseKvpVisitActivity activity, int label, JSONObject form) {
        ReflectionHelpers.setField(activity, "current_action", activity.getString(label));
        Intent result = new Intent().putExtra(Constants.JSON_FORM_EXTRA.JSON, form.toString());
        ReflectionHelpers.callInstanceMethod(activity, "onActivityResult",
                from(int.class, Constants.REQUEST_CODE_GET_JSON), from(int.class, Activity.RESULT_OK),
                from(Intent.class, result));
    }

    private static BaseKvpVisitAction action(BaseKvpVisitActivity activity, int label) {
        return activity.getKvpVisitActions().get(activity.getString(label));
    }

    private static void assertPep(boolean expected, BaseKvpVisitActivity activity) {
        long count = activity.getKvpVisitActions().values().stream()
                .filter(row -> Constants.KVP_BIO_MEDICAL_SERVICE_FORMS.KVP_PrEP_PEP.equals(row.getFormName())).count();
        assertEquals(activity.getClass().getSimpleName(), expected ? 1 : 0, count);
    }

    private static void assertReview(BaseKvpVisitActivity activity) {
        assertPep(true, activity);
        BaseKvpVisitAction assessment = action(activity, R.string.kvp_pep_assesment);
        assertEquals(MarpPep.NO, MarpPep.payloadAnswer(assessment.getJsonPayload(), MarpPep.NEED));
        assertEquals(activity.getString(R.string.marp_pep_review_needed), assessment.getSubTitle());
    }

    private void saveScreening(String result) {
        replaceScreening(CLIENT, KVP_REGISTRATION, EXACT,
                event(CLIENT, KVP_REGISTRATION, EXACT, Map.of(SCREENING_FIELD, result)));
    }

    private void replaceScreening(String client, String type, String submission, Event payload) {
        events.delete("event", null, null);
        insertScreening(client, type, submission, payload, 1);
    }

    private void insertScreening(String client, String type, String submission, Event payload, int date) {
        events.execSQL("INSERT INTO event VALUES (?, ?, ?, ?, ?, ?)",
                new Object[]{client, type, GSON.toJson(payload), submission, date, date});
    }

    private static Event event(String client, String type, String submission, Map<String, String> answers) {
        Event event = new Event();
        event.setBaseEntityId(client);
        event.setEventType(type);
        event.setFormSubmissionId(submission);
        event.setEventDate(new Date());
        answers.forEach((field, answer) -> event.addObs(new Obs().withFieldCode(field)
                .withFormSubmissionField(field).withValue(answer).withHumanReadableValues(List.of())));
        return event;
    }

    private Visit storeBiomedical(Map<String, String> answers) {
        Event event = event(CLIENT, BIOMEDICAL, "synthetic-biomedical-submission", answers);
        Visit visit = new Visit();
        visit.setVisitId("synthetic-biomedical-card");
        visit.setBaseEntityId(CLIENT);
        visit.setVisitType(BIOMEDICAL);
        visit.setDate(event.getEventDate());
        visit.setFormSubmissionId(event.getFormSubmissionId());
        visit.setJson(GSON.toJson(event));
        cards.put(visit.getVisitId(), visit);
        cardDetails.put(visit.getVisitId(), answers.entrySet().stream().map(entry -> {
            VisitDetail detail = new VisitDetail();
            detail.setVisitId(visit.getVisitId());
            detail.setVisitKey(entry.getKey());
            detail.setDetails(entry.getValue());
            return detail;
        }).collect(Collectors.toList()));
        return visit;
    }

    private List<Visit> cardsOfType(String type) {
        return cards.values().stream().filter(visit -> CLIENT.equals(visit.getBaseEntityId())
                && type.equals(visit.getVisitType())).collect(Collectors.toList());
    }

    private Visit latest(String type) {
        return cardsOfType(type).stream().max(Comparator.comparing(Visit::getDate)).orElse(null);
    }

    @Implements(AbstractDao.class)
    public static class DaoRows {
        static String hivResult;

        @Implementation
        protected static List<Map<String, Object>> readData(String sql, String[] args) {
            return List.of();
        }

        @Implementation
        @SuppressWarnings("unchecked")
        protected static <T> List<T> readData(String sql, AbstractDao.DataMap<T> mapper) {
            return sql.startsWith("SELECT hiv_status ") ? (List<T>) List.of(hivResult) : List.of();
        }
    }

    @Implements(KvpDao.class)
    public static class MemberData {
        static boolean enrolled;

        @Implementation
        protected static String getDominantKVPGroup(String id) {
            return "";
        }

        @Implementation
        protected static MemberObject getPrEPMember(String id) {
            return enrolled ? new MemberObject() : null;
        }
    }

    @Implements(org.smartregister.chw.core.utils.FormUtils.class)
    public static class StockForms {
        @Implementation
        protected static FormUtils getFormUtils() throws Exception {
            return FormUtils.getInstance(RuntimeEnvironment.getApplication());
        }
    }

    @Implements(CloudantDataHandler.class)
    public static class CloudantStore {
        @Implementation
        protected static CloudantDataHandler getInstance(android.content.Context context) {
            return null;
        }
    }

    @Implements(net.zetetic.database.sqlcipher.SQLiteDatabase.class)
    public static class ScreeningDatabase {
        private SQLiteDatabase events;

        @Implementation
        protected Cursor rawQuery(String sql, String[] args) {
            return events.rawQuery(sql, args);
        }

        @Implementation
        protected boolean inTransaction() {
            return events.inTransaction();
        }

        @Implementation
        protected void beginTransactionNonExclusive() {
            events.beginTransactionNonExclusive();
        }

        @Implementation
        protected void setTransactionSuccessful() {
            events.setTransactionSuccessful();
        }

        @Implementation
        protected void endTransaction() {
            events.endTransaction();
        }
    }
}
