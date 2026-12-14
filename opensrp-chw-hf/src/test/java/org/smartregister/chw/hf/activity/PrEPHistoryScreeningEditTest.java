package org.smartregister.chw.hf.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.shadows.ShadowLooper.idleMainLooper;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.assertRejected;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.save;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.select;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.widget;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningPresentationTest.settle;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.database.MatrixCursor;
import android.widget.EditText;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

import com.google.gson.Gson;
import com.vijay.jsonwizard.customviews.DatePickerDialog;
import com.vijay.jsonwizard.fragments.JsonFormFragment;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.smartregister.CoreLibrary;
import org.smartregister.chw.anc.AncLibrary;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.interactor.PrEPVisitInteractor;
import org.smartregister.chw.kvp.util.PrEPVisitsUtil;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.contract.BaseKvpVisitContract;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.interactor.BaseKvpVisitInteractor;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.dao.AbstractDao;
import org.smartregister.family.FamilyLibrary;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.repository.Repository;
import org.smartregister.sync.CloudantDataHandler;
import org.smartregister.chw.kvp.util.AppExecutors;
import org.smartregister.util.LangUtils;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import java.util.Map;
import java.util.stream.Collectors;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPHistoryScreeningEditTest {
    private static final String CLIENT = "synthetic-screening-client";
    private static final String VISIT = "selected-screening";
    private static final String DIABETES = "diabetes_screening";
    private static final String GLUCOSE = "diabetes_glucose_screened";
    private static final String HYPERTENSION = "hypertension_screening";
    private static final String SYSTOLIC = "hypertension_systolic";
    private static final String DIASTOLIC = "hypertension_diastolic";

    private final VisitRepository visits = mock(VisitRepository.class);
    private final VisitDetailsRepository details = mock(VisitDetailsRepository.class);
    private final org.smartregister.chw.anc.repository.VisitRepository historyVisits =
            mock(org.smartregister.chw.anc.repository.VisitRepository.class);
    private final Map<Field, Object> replacedSingletons = new HashMap<>();

    @Before
    public void installRepositories() throws Exception {
        AncLibrary anc = mock(AncLibrary.class);
        when(anc.visitRepository()).thenReturn(historyVisits);
        when(anc.visitDetailsRepository()).thenReturn(mock(org.smartregister.chw.anc.repository.VisitDetailsRepository.class));
        replaceSingleton(AncLibrary.class, "instance", anc);
        KvpLibrary library = mock(KvpLibrary.class);
        replaceSingleton(KvpLibrary.class, "instance", library);
        when(library.visitRepository()).thenReturn(visits);
        when(library.visitDetailsRepository()).thenReturn(details);
        when(library.getSourceDateFormat()).thenReturn("dd-MM-yyyy");
        when(library.getSaveDateFormat()).thenReturn("yyyy-MM-dd");
        org.smartregister.Context context = mock(org.smartregister.Context.class);
        when(context.allSharedPreferences()).thenReturn(mock(AllSharedPreferences.class));
        when(library.context()).thenReturn(context);
        when(context.applicationContext()).thenReturn(RuntimeEnvironment.getApplication());
        replaceSingleton(CloudantDataHandler.class, "instance", mock(CloudantDataHandler.class));
        CoreLibrary core = mock(CoreLibrary.class);
        when(core.context()).thenReturn(context);
        replaceSingleton(CoreLibrary.class, "instance", core);
        FamilyLibrary family = mock(FamilyLibrary.class);
        when(family.context()).thenReturn(context);
        replaceSingleton(FamilyLibrary.class, "instance", family);
        doCallRealMethod().when(visits).getPrEPVisit(anyString(), anyString(), anyString());

        SQLiteDatabase db = mock(SQLiteDatabase.class);
        when(db.rawQuery(anyString(), any())).thenAnswer(call -> new MatrixCursor(new String[]{"value"}));
        when(db.query(anyString(), any(), anyString(), any(), any(), any(), any(), any()))
                .thenAnswer(call -> new MatrixCursor(call.getArgument(1)));
        when(db.query(anyString(), any(), anyString(), any(), any(), any(), any()))
                .thenAnswer(call -> new MatrixCursor(call.getArgument(1)));
        when(visits.getReadableDatabase()).thenReturn(db);
        when(visits.getWritableDatabase()).thenReturn(db);
        Repository daoRepository = mock(Repository.class);
        when(daoRepository.getReadableDatabase()).thenReturn(db);
        replaceSingleton(AbstractDao.class, "repository", daoRepository);
    }

    @After
    public void restoreRepositories() throws Exception {
        for (var slot : replacedSingletons.entrySet()) {
            slot.getKey().set(null, slot.getValue());
        }
    }

    private void replaceSingleton(Class<?> owner, String name, Object singleton) throws Exception {
        Field slot = field(owner, name);
        replacedSingletons.put(slot, slot.get(null));
        slot.set(null, singleton);
    }

    @Test
    public void selectedScreeningRejectsInvalidGlucoseWithoutClassifyingOrSavingIt() throws Exception {
        for (String language : List.of("sw", "en")) {
            Visit selected = saveOrdinaryScreeningAfterVisitType(language, false);
            Visit adjacent = completed("adjacent-glucose", "adjacent-glucose-" + language,
                    new Date(selected.getDate().getTime() - 1), "5.2", "135", "85");
            HistorySelection history = openHistory(language, selected, adjacent);
            assertTrue(history.row.findViewById(R.id.textview_edit).performClick());
            Intent selection = history.host.lastLaunch;
            var host = Robolectric.buildActivity(EditHost.class, selection).get();
            var interactor = start(host, selection, selected, true);
            host.startScreening();
            var launch = Shadows.shadowOf(host).getNextStartedActivityForResult();
            assertNotNull(host.message, launch);
            try (var controller = Robolectric.buildActivity(KvpJsonWizardFormActivity.class, launch.intent)) {
                controller.get().setTheme(R.style.HFTheme_NoActionBar);
                KvpJsonWizardFormActivity wizard = controller.setup().get();
                settle(wizard);
                EditText input = widget(wizard, EditText.class, GLUCOSE, null);
                assertReading(wizard, GLUCOSE, "6.4");
                assertChecked(wizard, HYPERTENSION, "screened");
                assertReading(wizard, SYSTOLIC + "_screened", "120");
                assertReading(wizard, DIASTOLIC + "_screened", "80");
                assertTrue(input.requestFocus());
                String rangeError = "sw".equals(language) ? "Weka kiwango cha sukari kati ya 0.6 na 35 mmol/L"
                        : "Enter a blood glucose between 0.6 and 35 mmol/L";
                for (String invalid : List.of("35.1", "0.5", "1200")) {
                    typeGlucose(wizard, input, invalid);
                    assertEquals(rangeError, input.getError());
                    assertRejected(wizard, GLUCOSE, rangeError);
                    settle(wizard);
                    assertEquals(rangeError, input.getError());
                    assertEquals(selected.getJson(), visits.getVisitByVisitId(VISIT).getJson());
                    assertFalse(invalid, widget(wizard, View.class, "diabetes_high", null).isShown());
                    assertFalse(invalid, widget(wizard, View.class, "diabetes_normal", null).isShown());
                    assertFalse(invalid, widget(wizard, View.class, "diabetes_treatment_new", null).isShown());
                }
                for (String valid : List.of("0.6", "6.4", "11.0", "11.09", "35")) {
                    typeGlucose(wizard, input, valid);
                    assertNull(valid, input.getError());
                    boolean high = List.of("11.09", "35").contains(valid);
                    assertEquals(valid, high, widget(wizard, View.class, "diabetes_high", null).isShown());
                    assertEquals(valid, !high, widget(wizard, View.class, "diabetes_normal", null).isShown());
                }
                typeGlucose(wizard, input, "6.5");
                assertScreenedPressure(wizard);
                save(wizard);
                var result = Shadows.shadowOf(wizard);
                host.returnFromWizard(launch.requestCode, result.getResultCode(), result.getResultIntent());
            }
            assertEquals(selected.getJson(), visits.getVisitByVisitId(VISIT).getJson());
            interactor.submitSelectedVisit((outcome, id, submission) -> assertEquals(
                    PrEPVisitInteractor.SaveOutcome.SAVED, outcome));
            idleMainLooper();
            Visit corrected = visits.getVisitByVisitId(VISIT);
            assertEquals("6.5", answer(corrected, GLUCOSE));
            for (String key : List.of(HYPERTENSION, SYSTOLIC, DIASTOLIC, "client_weight", "prep_hiv_result",
                    "prep_known_kidney_disease", "nephrotoxic_drugs", "tested_crcl")) {
                assertEquals(key, answer(selected, key), answer(corrected, key));
            }
            assertSummary(language, corrected, adjacent, "120", "80");
            Visit reopened = edit(corrected, openHistory(language, corrected, adjacent), false);
            assertEquals(corrected.getJson(), reopened.getJson());
            assertEquals(adjacent.getJson(), visits.getVisitByVisitId(adjacent.getVisitId()).getJson());
        }
    }

    private static void assertScreenedPressure(KvpJsonWizardFormActivity wizard) {
        assertChecked(wizard, HYPERTENSION, "screened");
        assertReading(wizard, SYSTOLIC + "_screened", "120");
        assertReading(wizard, DIASTOLIC + "_screened", "80");
    }

    private static void checkPressureValidation(KvpJsonWizardFormActivity wizard, String language) throws Exception {
        boolean kiswahili = "sw".equals(language);
        String systolicKey = SYSTOLIC + "_screened";
        String diastolicKey = DIASTOLIC + "_screened";
        EditText systolic = widget(wizard, EditText.class, systolicKey, null);
        EditText diastolic = widget(wizard, EditText.class, diastolicKey, null);
        String systolicError = kiswahili ? "Weka kipimo cha systolic kati ya 60 na 260 mmHg"
                : "Enter a systolic value between 60 and 260 mmHg";
        String diastolicError = kiswahili ? "Weka kipimo cha diastolic kati ya 40 na 200 mmHg"
                : "Enter a diastolic value between 40 and 200 mmHg";
        assertTrue(systolic.getHint().toString().contains("mmHg"));
        assertTrue(diastolic.getHint().toString().contains("mmHg"));
        for (String invalid : List.of("59", "261")) {
            systolic.setText(invalid);
            settle(wizard);
            assertEquals(systolicError, systolic.getError());
            assertNull(diastolic.getError());
            assertOnlyRejected(wizard, systolicKey, systolicError);
        }
        systolic.setText("120");
        for (String invalid : List.of("39", "201")) {
            diastolic.setText(invalid);
            settle(wizard);
            assertEquals(diastolicError, diastolic.getError());
            assertNull(systolic.getError());
            assertOnlyRejected(wizard, diastolicKey, diastolicError);
        }
        diastolic.setText("120");
        systolic.setText("80");
        settle(wizard);
        String orderError = kiswahili ? "Kipimo cha diastolic hakiwezi kuwa kikubwa kuliko systolic."
                : "Diastolic BP cannot be greater than systolic BP value.";
        assertEquals(orderError, diastolic.getError());
        assertNull(systolic.getError());
        assertOnlyRejected(wizard, diastolicKey, orderError);
        systolic.setText("120");
        diastolic.setText("80");
        settle(wizard);
        assertScreenedPressure(wizard);
        assertNull(systolic.getError());
        assertNull(diastolic.getError());
    }

    private static void assertOnlyRejected(KvpJsonWizardFormActivity wizard, String field, String error) {
        assertRejected(wizard, field, error);
        var fragment = (JsonFormFragment) wizard.getSupportFragmentManager()
                .findFragmentById(com.vijay.jsonwizard.R.id.container);
        assertEquals("Only " + field + " should block Save", 1, fragment.getPresenter().getInvalidFields().size());
    }

    private static void typeGlucose(KvpJsonWizardFormActivity wizard, EditText input, String value) throws Exception {
        input.getText().clear();
        for (char digit : value.toCharArray()) {
            input.getText().append(digit);
        }
        settle(wizard);
        assertEquals(value, input.getText().toString());
    }

    @Test
    public void selectedHistoryShowsCanonicalPressureInEnglishAndKiswahili() throws Exception {
        for (String language : List.of("en", "sw")) {
            Visit selected = completed(VISIT, "submission-a", new Date(1797134401000L), "6.4", "120", "80");
            Visit adjacent = completed("adjacent-screening", "submission-b", new Date(1797134400000L), "5.2", "135", "85");
            assertSummary(language, selected, adjacent, "120", "80");
        }
    }

    @Test
    public void editsOnlyTheSelectedScreeningAndPreservesOtherAnswersInBothLanguages() throws Exception {
        for (String language : List.of("en", "sw")) {
            Visit selected = saveOrdinaryScreeningAfterVisitType(language, false);
            Visit adjacent = completed("adjacent-screening", "submission-b-" + language,
                    new Date(selected.getDate().getTime() - 1), "5.2", "135", "85");
            String original = selected.getJson();
            String competing = adjacent.getJson();

            Visit unchanged = edit(selected, openHistory(language, selected, adjacent), false);
            assertEquals(selected.getFormSubmissionId(), unchanged.getFormSubmissionId());
            assertEquals(original, unchanged.getJson());
            assertSummary(language, unchanged, adjacent, "120", "80");

            Visit corrected = edit(unchanged, openHistory(language, unchanged, adjacent), true, language);
            assertEquals(VISIT, corrected.getVisitId());
            assertNotEquals(selected.getFormSubmissionId(), corrected.getFormSubmissionId());
            assertEquals("not_screened", answer(corrected, HYPERTENSION));
            assertEquals("screened", answer(corrected, DIABETES));
            assertEquals("6.4", answer(corrected, GLUCOSE));
            assertEquals("65", answer(corrected, "client_weight"));
            assertEquals("no", answer(corrected, "prep_known_kidney_disease"));
            assertEquals("no", answer(corrected, "nephrotoxic_drugs"));
            assertEquals("no", answer(corrected, "tested_crcl"));
            assertEquals("negative", answer(corrected, "prep_hiv_result"));
            assertTrue(answer(corrected, SYSTOLIC).isBlank());
            assertTrue(answer(corrected, DIASTOLIC).isBlank());
            assertSummary(language, corrected, adjacent, "", "");
            Visit reopened = edit(corrected, openHistory(language, corrected, adjacent), false);
            assertEquals(corrected.getFormSubmissionId(), reopened.getFormSubmissionId());
            assertEquals(competing, visits.getVisitByVisitId(adjacent.getVisitId()).getJson());
        }
    }

    @Test
    public void unchangedAndChangedSelectedScreeningKeepOriginalPendingCaptureInBothLanguages() throws Exception {
        String date = LocalDate.now(ZoneId.of("Africa/Dar_es_Salaam"))
                .format(DateTimeFormatter.ofPattern("dd-MM-uuuu", Locale.ROOT));
        for (String language : List.of("en", "sw")) {
            Visit selected = saveOrdinaryScreeningAfterVisitType(language, true);
            Visit adjacent = completed("other-screening", "other-screening-" + language,
                    new Date(selected.getDate().getTime() - 1), "5.2", "135", "85");

            Visit unchanged = edit(selected, openHistory(language, selected, adjacent), false);
            for (String captureField : List.of("tested_crcl", "crcl_result_given", "prep_crcl_documented_specimen",
                    "prep_crcl_collection_documented", "prep_crcl_collection_day")) {
                assertEquals(captureField, answer(selected, captureField), answer(unchanged, captureField));
            }
            assertEquals(selected.getFormSubmissionId(), unchanged.getFormSubmissionId());
            assertEquals(selected.getJson(), unchanged.getJson());

            Visit changed = edit(unchanged, openHistory(language, unchanged, adjacent), true);
            assertNotEquals(selected.getFormSubmissionId(), changed.getFormSubmissionId());
            assertEquals("not_screened", answer(changed, HYPERTENSION));
            assertEquals("yes", answer(changed, "tested_crcl"));
            assertEquals("no", answer(changed, "crcl_result_given"));
            assertEquals("yes", answer(changed, "prep_crcl_documented_specimen"));
            assertEquals("yes", answer(changed, "prep_crcl_collection_documented"));
            assertEquals(date, answer(changed, "prep_crcl_collection_day"));
            assertEquals("negative", answer(changed, "prep_hiv_result"));
            assertEquals("6.4", answer(changed, GLUCOSE));
            assertEquals("35", answer(changed, "client_weight"));
            assertEquals(adjacent.getJson(), visits.getVisitByVisitId(adjacent.getVisitId()).getJson());
            assertSummary(language, changed, adjacent, "", "");
        }
    }

    @Test
    public void ordinaryScreeningKeepsPressureWhenGlucoseIsCorrected() throws Exception {
        for (String language : List.of("en", "sw")) {
            Visit saved = saveOrdinaryScreeningAfterVisitType(language, false, true);
            assertEquals("80", answer(saved, DIASTOLIC));
        }
    }

    private Visit saveOrdinaryScreeningAfterVisitType(String language, boolean pending) throws Exception {
        return saveOrdinaryScreeningAfterVisitType(language, pending, false);
    }

    private Visit saveOrdinaryScreeningAfterVisitType(String language, boolean pending, boolean checkCorrections)
            throws Exception {
        var app = RuntimeEnvironment.getApplication();
        RuntimeEnvironment.setQualifiers(language);
        LangUtils.saveLanguage(app, language);
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setEventType(PrEP_FOLLOWUP_VISIT);
        event.setEventDate(new Date());
        event.setFormSubmissionId("draft-" + language);
        PrEPVisitsUtil.markCondomCompletionRule(event);
        event.addObs(new Obs("concept", "text", "visit_type", "", List.of("new_client"),
                List.of("New"), null, "visit_type"));
        event.addObs(new Obs("concept", "text", "place", "", List.of("facility"),
                List.of("Facility"), null, "place"));
        Visit draft = NCUtil.eventToVisit(event, VISIT);
        bind(draft);
        draft.setProcessed(false);
        when(visits.getPrEPDraft(anyString(), anyString(), anyString(), any(), any())).thenAnswer(
                call -> visits.getPrEPVisit(call.getArgument(0), call.getArgument(1), call.getArgument(2)));
        doAnswer(call -> {
            bind(call.getArgument(0));
            return null;
        }).when(visits).savePrEPVisit(any(), anyBoolean(), anyString(), any(), any(),
                any(), any(), anyBoolean(), any());
        var launcher = Robolectric.buildActivity(Activity.class).get();
        PrEPVisitActivity.continuePrEPVisitActivity(launcher, CLIENT, VISIT, draft.getFormSubmissionId());
        Intent selection = Shadows.shadowOf(launcher).getNextStartedActivity();
        var host = Robolectric.buildActivity(EditHost.class, selection).get();
        start(host, selection, draft, false);
        host.startScreening();
        var launch = Shadows.shadowOf(host).getNextStartedActivityForResult();
        assertNotNull(host.message, launch);
        try (var controller = Robolectric.buildActivity(KvpJsonWizardFormActivity.class, launch.intent)) {
            controller.get().setTheme(R.style.HFTheme_NoActionBar);
            KvpJsonWizardFormActivity wizard = controller.setup().get();
            select(wizard, "prep_hiv_testing", "tested_received_results");
            select(wizard, "prep_hiv_result", "negative");
            chooseClinicDate(wizard, "prep_hiv_actual_test_date");
            select(wizard, DIABETES, "screened");
            settle(wizard);
            if (checkCorrections) {
                assertFalse(widget(wizard, RadioButton.class, HYPERTENSION, "screened").isShown());
            }
            widget(wizard, EditText.class, GLUCOSE, null).setText("6.4");
            settle(wizard);
            select(wizard, HYPERTENSION, "screened");
            widget(wizard, EditText.class, SYSTOLIC + "_screened", null).setText("120");
            widget(wizard, EditText.class, DIASTOLIC + "_screened", null).setText("80");
            widget(wizard, EditText.class, "client_weight", null).setText(pending ? "35" : "65");
            settle(wizard);
            select(wizard, "acute_hiv", "no");
            select(wizard, "prep_known_kidney_disease", "no");
            select(wizard, "nephrotoxic_drugs", "no");
            select(wizard, "tested_crcl", pending ? "yes" : "no");
            if (pending) {
                select(wizard, "crcl_result_given", "no");
                select(wizard, "prep_crcl_collection_documented", "yes");
                chooseClinicDate(wizard, "prep_crcl_collection_day");
            }
            select(wizard, "tested_hbv", "no");
            select(wizard, "tested_hcv", "no");
            select(wizard, "health_edu_sti_provided", "no");
            select(wizard, "sti_rti_screening", "not_screened");
            if (checkCorrections) {
                EditText glucose = widget(wizard, EditText.class, GLUCOSE, null);
                String rangeError = "sw".equals(language) ? "Weka kiwango cha sukari kati ya 0.6 na 35 mmol/L"
                        : "Enter a blood glucose between 0.6 and 35 mmol/L";
                assertScreenedPressure(wizard);
                typeGlucose(wizard, glucose, "35.1");
                assertOnlyRejected(wizard, GLUCOSE, rangeError);
                assertFalse(widget(wizard, View.class, "diabetes_high", null).isShown());
                assertEquals(draft.getJson(), visits.getVisitByVisitId(VISIT).getJson());
                typeGlucose(wizard, glucose, "6.4");
                assertScreenedPressure(wizard);
            }
            save(wizard);
            var result = Shadows.shadowOf(wizard);
            host.returnFromWizard(launch.requestCode, result.getResultCode(), result.getResultIntent());
        }
        Visit saved = visits.getVisitByVisitId(VISIT);
        assertEquals(host.message, "6.4", answer(saved, GLUCOSE));
        assertEquals("120", answer(saved, SYSTOLIC));
        if (!checkCorrections) {
            assertEquals("80", answer(saved, DIASTOLIC));
        }
        return saved;
    }

    private Visit edit(Visit selected, HistorySelection history, boolean change) throws Exception {
        return edit(selected, history, change, null);
    }

    private Visit edit(Visit selected, HistorySelection history, boolean change, String pressureValidationLanguage)
            throws Exception {
        assertTrue(history.row.findViewById(R.id.textview_edit).performClick());
        Intent selection = history.host.lastLaunch;
        assertEquals(selected.getVisitId(), selection.getStringExtra(PrEPVisitActivity.VISIT_ID));
        assertEquals(selected.getFormSubmissionId(), selection.getStringExtra(PrEPVisitActivity.SUBMISSION_ID));
        var host = Robolectric.buildActivity(EditHost.class, selection).get();
        var interactor = start(host, selection, selected, true);
        host.startScreening();
        var launch = Shadows.shadowOf(host).getNextStartedActivityForResult();
        assertNotNull(host.message, launch);

        try (var controller = Robolectric.buildActivity(KvpJsonWizardFormActivity.class, launch.intent)) {
            controller.get().setTheme(R.style.HFTheme_NoActionBar);
            KvpJsonWizardFormActivity wizard = controller.setup().get();
            settle(wizard);
            assertChecked(wizard, DIABETES, "screened");
            assertReading(wizard, GLUCOSE, answer(selected, GLUCOSE));
            assertChecked(wizard, "prep_known_kidney_disease", "no");
            String status = answer(selected, HYPERTENSION);
            assertChecked(wizard, HYPERTENSION, status);
            if ("screened".equals(status)) {
                assertReading(wizard, SYSTOLIC + "_screened", "120");
                assertReading(wizard, DIASTOLIC + "_screened", "80");
            }
            if (pressureValidationLanguage != null) {
                checkPressureValidation(wizard, pressureValidationLanguage);
            }
            if (change) {
                select(wizard, HYPERTENSION, "not_screened");
                settle(wizard);
            }
            if (change || "not_screened".equals(status)) {
                assertFalse(widget(wizard, EditText.class, SYSTOLIC + "_screened", null).isShown());
                assertFalse(widget(wizard, EditText.class, DIASTOLIC + "_screened", null).isShown());
                assertReading(wizard, GLUCOSE, answer(selected, GLUCOSE));
            }
            save(wizard);
            var result = Shadows.shadowOf(wizard);
            host.returnFromWizard(launch.requestCode, result.getResultCode(), result.getResultIntent());
        }
        interactor.submitSelectedVisit((outcome, id, submission) -> {
            assertEquals(PrEPVisitInteractor.SaveOutcome.SAVED, outcome);
            assertEquals(VISIT, id);
            assertEquals(visits.getVisitByVisitId(VISIT).getFormSubmissionId(), submission);
        });
        idleMainLooper();
        return visits.getVisitByVisitId(VISIT);
    }

    private static PrEPVisitInteractor start(EditHost host, Intent selection, Visit selected, boolean historyEdit)
            throws Exception {
        var interactor = new PrEPVisitInteractor(selection.getStringExtra("prep_opened_day"), historyEdit,
                selected.getVisitId(), selected.getFormSubmissionId());
        ReflectionHelpers.setField(BaseKvpVisitInteractor.class, interactor, "appExecutors",
                new AppExecutors(Runnable::run, Runnable::run, Runnable::run));
        ReflectionHelpers.setField(PrEPVisitActivity.class, host, "visitInteractor", interactor);
        MemberObject member = new MemberObject();
        member.setBaseEntityId(CLIENT);
        member.setGender("Male");
        var callback = mock(BaseKvpVisitContract.InteractorCallBack.class);
        doAnswer(call -> {
            host.attach(call.getArgument(0));
            return null;
        }).when(callback).preloadActions(any());
        interactor.calculateActions(host, member, callback);
        return interactor;
    }

    private static void chooseClinicDate(KvpJsonWizardFormActivity wizard, String field) throws Exception {
        settle(wizard);
        assertTrue(widget(wizard, EditText.class, field, null).performClick());
        idleMainLooper();
        DatePickerDialog picker = (DatePickerDialog) wizard.getFragmentManager().findFragmentByTag("DatePickerFactory");
        assertNotNull(picker);
        LocalDate day = LocalDate.now(ZoneId.of("Africa/Dar_es_Salaam"));
        picker.getDatePicker().updateDate(day.getYear(), day.getMonthValue() - 1, day.getDayOfMonth());
        assertTrue(picker.getView().findViewById(R.id.ok_button).performClick());
        settle(wizard);
    }

    private static void assertChecked(KvpJsonWizardFormActivity wizard, String key, String value) {
        RadioButton radio = widget(wizard, RadioButton.class, key, value);
        assertTrue(key, radio.isShown() && radio.isChecked());
    }

    private static void assertReading(KvpJsonWizardFormActivity wizard, String key, String value) {
        EditText input = widget(wizard, EditText.class, key, null);
        assertTrue(key, input.isShown());
        assertEquals(key, value, input.getText().toString());
    }

    private void assertSummary(String language, Visit selected, Visit adjacent, String systolic, String diastolic)
            throws Exception {
        HistorySelection history = openHistory(language, selected, adjacent);
        var fields = (LinearLayout) history.row.findViewById(R.id.visit_details_layout);
        var bundle = PrEPHistoryAnswers.bundle(PrEPHistoryAnswers.SCREENING, Locale.forLanguageTag(language));
        assertSummaryField(fields, bundle.getString("prep_diabetes_screening"), bundle.getString("prep_diabetes_screened"));
        assertSummaryField(fields, bundle.getString("prep_hypertension_screening"),
                bundle.getString("prep_hypertension_" + answer(selected, HYPERTENSION)));
        assertSummaryField(fields, bundle.getString("prep_hypertension_systolic"), systolic);
        assertSummaryField(fields, bundle.getString("prep_diabetes_glucose"), answer(selected, GLUCOSE));
        assertSummaryField(fields, bundle.getString("prep_hypertension_diastolic"), diastolic);
    }

    private HistorySelection openHistory(String language, Visit selected, Visit adjacent) throws Exception {
        RuntimeEnvironment.setQualifiers(language);
        LangUtils.saveLanguage(RuntimeEnvironment.getApplication(), language);
        var host = Robolectric.buildActivity(PrEPPreferenceHistoryTest.HistoryActivity.class).get();
        MemberObject member = new MemberObject();
        member.setBaseEntityId(CLIENT);
        PrEPMedicalHistoryActivity.startMe(host, member);
        when(historyVisits.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT))
                .thenReturn(List.of(toHistory(selected), toHistory(adjacent)));
        host.initializePresenter();
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (host.loaded == null && System.nanoTime() < deadline) {
            idleMainLooper();
            Thread.sleep(10);
        }
        assertNotNull(host.loaded);
        assertEquals(selected.getVisitId(), host.loaded.get(host.loaded.size() - 1).getVisitId());
        assertEquals(selected.getFormSubmissionId(), host.loaded.get(host.loaded.size() - 1).getFormSubmissionId());
        var rows = (LinearLayout) host.renderView(host.loaded)
                .findViewById(org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails);
        return new HistorySelection(host, rows.getChildAt(0));
    }

    private static class HistorySelection {
        final PrEPPreferenceHistoryTest.HistoryActivity host;
        final View row;

        HistorySelection(PrEPPreferenceHistoryTest.HistoryActivity host, View row) {
            this.host = host;
            this.row = row;
        }
    }

    private static void assertSummaryField(LinearLayout fields, String caption, String value) {
        List<String> entries = IntStream.range(0, fields.getChildCount())
                .mapToObj(index -> ((TextView) fields.getChildAt(index)).getText().toString())
                .filter(text -> text.startsWith(caption + "\n")).collect(Collectors.toList());
        assertEquals(caption, value.isEmpty() ? List.of() : List.of(caption + "\n" + value + "\n"), entries);
    }

    private Visit completed(String id, String submission, Date date, String glucose, String systolic, String diastolic)
            throws Exception {
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setEventType(PrEP_FOLLOWUP_VISIT);
        event.setFormSubmissionId(submission);
        event.setEventDate(date);
        PrEPVisitsUtil.markCondomCompletionRule(event);
        Map.ofEntries(Map.entry("visit_type", "new_client"), Map.entry("place", "facility"),
                Map.entry("prep_hiv_testing", "not_tested"), Map.entry(DIABETES, "screened"),
                Map.entry(GLUCOSE, glucose), Map.entry(HYPERTENSION, "screened"), Map.entry(SYSTOLIC, systolic),
                Map.entry(DIASTOLIC, diastolic), Map.entry("client_weight", "65"), Map.entry("acute_hiv", "no"),
                Map.entry("nephrotoxic_drugs", "no"), Map.entry("tested_crcl", "no"),
                Map.entry("kidney_disease", "no_disease"), Map.entry("tested_hbv", "no"),
                Map.entry("tested_hcv", "no"), Map.entry("sti_rti_screening", "not_screened"),
                Map.entry("health_edu_sti_provided", "no"), Map.entry("should_initiate", "yes"),
                Map.entry("prep_hiv_allows_initiation", "no"))
                .forEach((key, value) -> event.addObs(new Obs("concept", "text",
                        GLUCOSE.equals(key) ? "diabetes_glucose" : key, "", List.of(value), List.of(value), null, key)));
        Visit visit = NCUtil.eventToVisit(event, id);
        bind(visit);
        doAnswer(call -> {
            Visit replacement = call.getArgument(1);
            bind(replacement);
            ((Runnable) call.getArgument(2)).run();
            return null;
        }).when(visits).replacePrEPHistoryVisit(any(), any(), any());
        return visit;
    }

    private void bind(Visit visit) {
        visit.setProcessed(true);
        when(visits.getVisitByVisitId(visit.getVisitId())).thenReturn(visit);
        when(details.getPrEPVisitDetails(visit.getVisitId())).thenReturn(visit.getVisitDetails().values().stream()
                .flatMap(List::stream).collect(Collectors.toList()));
    }

    private static org.smartregister.chw.anc.domain.Visit toHistory(Visit visit) {
        org.smartregister.chw.anc.domain.Visit item = new org.smartregister.chw.anc.domain.Visit();
        item.setVisitId(visit.getVisitId());
        item.setBaseEntityId(visit.getBaseEntityId());
        item.setVisitType(visit.getVisitType());
        item.setFormSubmissionId(visit.getFormSubmissionId());
        item.setDate(visit.getDate());
        item.setJson(visit.getJson());
        return item;
    }

    private static String answer(Visit visit, String field) {
        Event event = new Gson().fromJson(visit.getJson(), Event.class);
        return event.getObs().stream().filter(obs -> field.equals(obs.getFormSubmissionField()))
                .flatMap(obs -> obs.getValues().stream()).map(Object::toString).findFirst().orElse("");
    }

    public static class EditHost extends PrEPVisitActivity {
        private String message;

        void attach(Map<String, BaseKvpVisitAction> actions) {
            actionList.putAll(actions);
        }

        void startScreening() {
            var action = actionList.get(getString(R.string.prep_screening));
            assertNotNull(message, action);
            startForm(action);
            idleMainLooper();
        }

        void returnFromWizard(int request, int result, Intent data) {
            onActivityResult(request, result, data);
        }

        @Override public void redrawVisitUI() {
            // This host checks the Screening save rather than redrawing the visit.
        }
        @Override public void displayProgressBar(boolean state) {
            // The test host runs callbacks synchronously.
        }
        @Override public void displayToast(String text) { message = text; }
    }
}
