package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.open;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.select;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPPreferredTypeFormTest.widget;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningKidneyTreatment.FIELD;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningKidneyTreatment.KNOWN;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningKidneyTreatment.NEW;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningTreatmentHistory.ConditionContext.ALREADY_KNOWN;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningTreatmentHistory.ConditionContext.NEWLY_DETECTED;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.app.Application;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.EditText;
import android.widget.RadioButton;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.fragments.JsonFormFragment;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import net.zetetic.database.DatabaseErrorHandler;
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook;

import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.fakes.RoboMenuItem;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningTreatmentHistory.ConditionContext;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.util.JsonFormUtils;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28, shadows = PrEPScreeningTreatmentHistoryTest.ReadableCipher.class)
public class PrEPScreeningKidneyTreatmentTest {
    private static final String CLIENT = "synthetic-kidney-client";
    private static final String LEGACY = "kidney_disease";
    private static final String EVIDENCE = "prep_kidney_treatment_evidence";
    private static final String UNVERIFIED_NOTE = FIELD + "_unverified";
    private static final List<String> ALL = Arrays.asList("started", "continuing", "discontinued", "referred", "not_started");
    private static final List<String> CAN_START = Arrays.asList("started", "referred", "not_started");
    private static final List<String> ON_TREATMENT = Arrays.asList("continuing", "discontinued", "referred");
    private static final long NOW = 1000;

    private SQLiteDatabase storage;
    private VisitRepository visits;

    @Before
    public void createStore() {
        storage = SQLiteDatabase.create(null);
        net.zetetic.database.sqlcipher.SQLiteDatabase cipher = ReflectionHelpers.callConstructor(
                net.zetetic.database.sqlcipher.SQLiteDatabase.class, from(String.class, ":memory:"),
                from(byte[].class, new byte[0]), from(int.class, 0),
                from(net.zetetic.database.sqlcipher.SQLiteDatabase.CursorFactory.class, null),
                from(DatabaseErrorHandler.class, null), from(SQLiteDatabaseHook.class, null));
        ReflectionHelpers.setField(Shadow.extract(cipher), "sqlite", storage);
        VisitRepository.createTable(cipher);
        VisitDetailsRepository.createTable(cipher);
        storage.execSQL("CREATE TABLE prep_visit_state "
                + "(visit_id TEXT PRIMARY KEY NOT NULL, saved_at INTEGER NOT NULL, submitted INTEGER NOT NULL)");
        visits = mock(VisitRepository.class);
        when(visits.getReadableDatabase()).thenReturn(cipher);
        when(visits.getWritableDatabase()).thenThrow(new AssertionError("Choice preparation is read-only"));
    }

    @After
    public void closeStore() {
        if (storage != null) {
            storage.close();
        }
    }

    @Test
    public void earlierLegacyMappingsUseLocalizedChoicesAndLeaveTheCurrentControlBlank() throws Exception {
        for (String language : Arrays.asList("en", "sw")) {
            String label = "en".equals(language) ? "Kidney disease treatment" : "Matibabu ya ugonjwa wa figo";
            String continuing = "en".equals(language) ? "Continuing treatment" : "Anaendelea na matibabu";
            for (String prior : Arrays.asList("treated", "not_treated")) {
                visit("earlier", CLIENT, 100, 1, true, observation(LEGACY, prior));
                JSONObject form = form(language);
                prepare(form, null, null, null);
                List<String> expected = "treated".equals(prior) ? ON_TREATMENT : ALL;
                assertEquals(expected, choices(form, KNOWN));
                assertEquals(expected, choices(form, NEW));
                assertEquals(label, field(form, KNOWN).getString("label"));
                assertEquals("", field(form, KNOWN).optString("value"));
                assertEquals("", field(form, NEW).optString("value"));
                assertEquals(Arrays.asList("treated", "not_treated", "no_disease"), choices(form, LEGACY));
                assertEquals(prior, DatabaseUtils.stringForQuery(storage,
                        "SELECT details FROM visit_details WHERE visit_id = 'earlier'", null));

                try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                    KvpJsonWizardFormActivity activity = controller.get();
                    enterScreening(activity);
                    select(activity, LEGACY, prior);
                    settle(activity);
                    RadioButton option = option(activity, KNOWN, "continuing");
                    assertTrue(option.isShown());
                    assertEquals(continuing, option.getText().toString());
                    assertFalse(option.isChecked());
                    assertFalse(option(activity, NEW, "continuing").isShown());
                    assertRequired(activity, KNOWN, true);
                    select(activity, KNOWN, "continuing");
                    assertRequired(activity, KNOWN, false);
                    assertEquals("continuing", field(activity.getmJSONObject(), KNOWN).getString("value"));
                }
                clearStore();
            }
        }
    }

    @Test
    public void newPositiveFindingUsesCurrentResultAndRequiresAnExplicitChoiceInBothLanguages() throws Exception {
        for (String language : Arrays.asList("en", "sw")) {
            JSONObject form = form(language);
            prepare(form, null, null, null);
            assertEquals(CAN_START, choices(form, NEW));
            assertEquals(ALL, choices(form, KNOWN));
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                enterScreening(activity);
                assertTreatmentHidden(activity);
                select(activity, LEGACY, "no_disease");
                select(activity, "nephrotoxic_drugs", "no");
                select(activity, "tested_crcl", "yes");
                select(activity, "crcl_result_given", "no");
                settle(activity);
                assertTreatmentHidden(activity);
                select(activity, "crcl_result_given", "yes");
                select(activity, "prep_crcl_method", "lab");
                enterClearance(activity, "60");
                assertTreatmentHidden(activity);
                enterClearance(activity, "59.999");
                RadioButton started = option(activity, NEW, "started");
                assertTrue(started.isShown());
                assertEquals("en".equals(language) ? "Started treatment" : "Ameanza matibabu",
                        started.getText().toString());
                assertFalse(started.isChecked());
                assertFalse(option(activity, KNOWN, "started").isShown());
                assertRequired(activity, NEW, true);
                select(activity, NEW, "started");
                assertRequired(activity, NEW, false);
                select(activity, "crcl_result_given", "no");
                settle(activity);
                assertTreatmentHidden(activity);
                select(activity, "crcl_result_given", "yes");
                select(activity, "prep_crcl_method", "lab");
                enterClearance(activity, "");
                assertTreatmentHidden(activity);
                select(activity, "tested_crcl", "no");
                settle(activity);
                assertTreatmentHidden(activity);
            }
        }
    }

    @Test
    public void allCanonicalEarlierAnswersUseExistingPart11Choices() throws Exception {
        for (String prior : ALL) {
            visit("earlier", CLIENT, 100, 1, true, observation(FIELD, prior));
            JSONObject form = form("en");
            prepare(form, null, null, null);
            List<String> expected = "referred".equals(prior) ? ALL
                    : ("started".equals(prior) || "continuing".equals(prior)) ? ON_TREATMENT : CAN_START;
            assertEquals(expected, choices(form, KNOWN));
            assertEquals(expected, choices(form, NEW));
            assertEquals("", field(form, KNOWN).optString("value"));
            clearStore();
        }
    }

    @Test
    public void restoresOnlyTheExactCurrentAnswerWithoutCountingItAsEarlierHistory() throws Exception {
        visit("earlier", CLIENT, 100, 1, true, observation(LEGACY, "treated"));
        JSONObject selected = observation(FIELD, "discontinued");
        visit("current", CLIENT, 300, 0, false, selected);
        VisitDetail detail = new VisitDetail();
        detail.setVisitId("current");
        detail.setVisitKey(FIELD);
        detail.setBaseEntityId(CLIENT);
        detail.setDetails("discontinued");
        detail.setJsonDetails(selected.toString());
        for (ConditionContext context : Arrays.asList(ALREADY_KNOWN, NEWLY_DETECTED)) {
            JSONObject form = form("sw");
            prepare(form, "current", List.of(detail), context);
            assertEquals(ON_TREATMENT, choices(form, KNOWN));
            assertEquals(ON_TREATMENT, choices(form, NEW));
            assertEquals("discontinued", field(form, context == ALREADY_KNOWN ? KNOWN : NEW).getString("value"));
            assertEquals("", field(form, context == ALREADY_KNOWN ? NEW : KNOWN).optString("value"));
        }
        for (String language : Arrays.asList("en", "sw")) {
            JSONObject reopened = form(language);
            field(reopened, "diabetes_screening").put("value", "not_screened");
            field(reopened, "hypertension_screening").put("value", "not_screened");
            field(reopened, LEGACY).put("value", "treated");
            prepare(reopened, "current", List.of(detail), ALREADY_KNOWN);
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(reopened)) {
                KvpJsonWizardFormActivity activity = controller.get();
                settle(activity);
                RadioButton restored = option(activity, KNOWN, "discontinued");
                assertTrue(restored.isShown());
                assertTrue(restored.isChecked());
            }
        }

        JSONObject unsupported = form("en");
        prepare(unsupported, "current", List.of(detail), null);
        assertUnverified(unsupported);
        detail.setBaseEntityId("other-client");
        JSONObject crossed = form("en");
        prepare(crossed, "current", List.of(detail), ALREADY_KNOWN);
        assertUnverified(crossed);
        detail.setBaseEntityId(CLIENT);
        detail.setDetails("referred");
        JSONObject mismatch = form("en");
        prepare(mismatch, "current", List.of(detail), ALREADY_KNOWN);
        assertUnverified(mismatch);
    }

    @Test
    public void excludesOtherClientsConditionsDraftsFutureRowsAndTheCurrentLegacyAnswer() throws Exception {
        visit("other", "other-client", 100, 1, true, observation(LEGACY, "treated"));
        visit("other-conditions", CLIENT, 200, 1, true,
                observation("diabetes", "treated"), observation("blood_pressure", "treated"));
        visit("draft", CLIENT, 250, 0, false, observation(LEGACY, "treated"));
        visit("current", CLIENT, 400, 1, true, observation(LEGACY, "treated"));
        visit("future", CLIENT, NOW + 20, 1, true, observation(LEGACY, "treated"));
        JSONObject form = form("en");
        prepare(form, "current", null, null);
        assertEquals(ALL, choices(form, KNOWN));
        assertEquals(CAN_START, choices(form, NEW));
        assertEquals("", field(form, KNOWN).optString("value"));
    }

    @Test
    public void unknownKidneyStatusDoesNotEstablishKnownDisease() {
        assertFalse(PrEPScreeningKidneyTreatment.hasKnownDisease(null));
        assertFalse(PrEPScreeningKidneyTreatment.hasKnownDisease(""));
        assertFalse(PrEPScreeningKidneyTreatment.hasKnownDisease("no_disease"));
        assertFalse(PrEPScreeningKidneyTreatment.hasKnownDisease("unknown"));
    }

    @Test
    public void eventConverterRequiresExplicitCanonicalNormalization() throws Exception {
        JSONObject form = form("en");
        Event event = new Event();
        JsonFormUtils.addObservation(event, field(form, LEGACY).put("value", "treated"));
        JsonFormUtils.addObservation(event, field(form, KNOWN).put("value", "continuing"));
        assertEquals(List.of("treated"), event.getObs().get(0).getValues());
        assertEquals(1, event.getObs().size());

        Event normalized = new Event();
        JSONObject canonical = new JSONObject(field(form, KNOWN).toString())
                .put("key", FIELD).put("openmrs_entity", "concept").put("openmrs_entity_id", FIELD);
        JsonFormUtils.addObservation(normalized, canonical);
        assertEquals(1, normalized.getObs().size());
        assertEquals(FIELD, normalized.getObs().get(0).getFieldCode());
        assertEquals("concept", normalized.getObs().get(0).getFieldType());
        assertEquals("continuing", NCUtil.eventsObsToDetails(normalized.getObs(), "synthetic-visit", CLIENT)
                .get(FIELD).get(0).getDetails());
    }

    @Test
    public void conflictingHistoryHoldsChoicesAndLegacyHistoryKeepsTheRawRadio() throws Exception {
        visit("mixed", CLIENT, 100, 1, true, observation(LEGACY, "treated"), observation(FIELD, "continuing"));
        JSONObject form = form("sw");
        prepare(form, null, null, null);
        assertUnverified(form);
        try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
            KvpJsonWizardFormActivity activity = controller.get();
            enterScreening(activity);
            select(activity, LEGACY, "treated");
            settle(activity);
            assertTreatmentHidden(activity);
            assertTrue(widget(activity, View.class, UNVERIFIED_NOTE, null).isShown());
        }

        JSONObject historical = form("en");
        field(historical, LEGACY).put("value", "not_treated");
        String legacyRadio = field(historical, LEGACY).toString();
        PrEPScreeningKidneyTreatment.prepare(historical, false, null, null, null, null, NOW, null, null);
        assertEquals(legacyRadio, field(historical, LEGACY).toString());
        assertEquals("off", historical.getJSONObject("global").getString(EVIDENCE));
    }

    @Test
    public void exactSaveWritesDedicatedAnswerAndNextVisitRecognizesItsProvenContext() throws Exception {
        for (String language : Arrays.asList("en", "sw")) {
            visit("prior", CLIENT, 100, 1, true, observation(LEGACY, "treated"));
            JSONObject prepared = form(language);
            prepare(prepared, null, null, null);
            JSONObject returned = new JSONObject(prepared.toString());
            Event saved = new Event();
            JsonFormUtils.addObservation(saved, field(returned, "hypertension_screening").put("value", "screened"));
            JsonFormUtils.addObservation(saved, field(returned, LEGACY).put("value", "treated"));
            java.util.Set<String> changed = new java.util.HashSet<>();
            org.junit.Assert.assertThrows(IllegalArgumentException.class, () ->
                    PrEPScreeningKidneyTreatment.prepareSave(saved, prepared, returned, changed, visits, CLIENT, null, NOW));
            field(returned, KNOWN).put("value", "started");
            org.junit.Assert.assertThrows(IllegalArgumentException.class, () ->
                    PrEPScreeningKidneyTreatment.prepareSave(saved, prepared, returned, changed, visits, CLIENT, null, NOW));
            field(returned, KNOWN).put("value", "discontinued");
            PrEPScreeningKidneyTreatment.prepareSave(saved, prepared, returned, changed, visits, CLIENT, null, NOW);
            assertTrue(changed.contains(FIELD));
            assertEquals("discontinued", NCUtil.eventsObsToDetails(saved.getObs(), "current", CLIENT).get(FIELD).get(0).getDetails());
            assertEquals("treated", NCUtil.eventsObsToDetails(saved.getObs(), "current", CLIENT).get(LEGACY).get(0).getDetails());

            visit("current", CLIENT, 200, 1, false,
                    observation(LEGACY, "treated"), observation(FIELD, "discontinued"));
            Visit row = visits.getPrEPVisit(CLIENT, "current", "current-submission");
            JSONObject snapshot = new JSONObject(row.getJson()).put("details", new JSONObject(saved.getDetails()));
            row.setJson(snapshot.toString());
            row.setPreProcessedJson(snapshot.toString());
            storage.execSQL("UPDATE visits SET visit_json = ?, pre_processed = ? WHERE visit_id = 'current'",
                    new Object[]{row.getJson(), row.getPreProcessedJson()});
            JSONObject next = form(language);
            prepare(next, null, null, null);
            assertEquals(CAN_START, choices(next, KNOWN));
            assertEquals("", field(next, KNOWN).optString("value"));
            assertEquals("treated", DatabaseUtils.stringForQuery(storage,
                    "SELECT details FROM visit_details WHERE visit_id = 'prior'", null));
            clearStore();
        }
    }

    @Test
    public void newlyDetectedChoiceRequiresCanonicalBelowSixtyAndRejectsAnInactiveValue() throws Exception {
        JSONObject prepared = form("sw");
        prepare(prepared, null, null, null);
        JSONObject returned = new JSONObject(prepared.toString());
        Event card = new Event();
        JsonFormUtils.addObservation(card, field(returned, "hypertension_screening").put("value", "screened"));
        JsonFormUtils.addObservation(card, field(returned, LEGACY).put("value", "no_disease"));
        JsonFormUtils.addObservation(card, field(returned, "nephrotoxic_drugs").put("value", "no"));
        JsonFormUtils.addObservation(card, field(returned, "tested_crcl").put("value", "yes"));
        JsonFormUtils.addObservation(card, field(returned, "crcl_result_given").put("value", "yes"));
        field(returned, NEW).put("value", "started");
        java.util.Set<String> changed = new java.util.HashSet<>();
        org.junit.Assert.assertThrows(IllegalArgumentException.class, () ->
                PrEPScreeningKidneyTreatment.prepareSave(card, prepared, returned, changed, visits, CLIENT, null, NOW));
        card.addObs(new org.smartregister.clientandeventmodel.Obs().withFieldCode("prep_crcl_exact_outcome")
                .withFormSubmissionField("prep_crcl_exact_outcome").withFieldType("formsubmissionField")
                .withValue("below_60").withHumanReadableValues(java.util.Collections.emptyList()));
        PrEPScreeningKidneyTreatment.prepareSave(card, prepared, returned, changed, visits, CLIENT, null, NOW);
        assertEquals("started", NCUtil.eventsObsToDetails(card.getObs(), "current", CLIENT).get(FIELD).get(0).getDetails());
        JSONObject canonical = new JSONObject(new com.google.gson.Gson().toJson(card));
        assertEquals(ConditionContext.NEWLY_DETECTED,
                PrEPScreeningKidneyTreatment.verifiedContext(canonical, "no_disease", "started"));
    }

    @Test
    public void untimedLegacyNegativeExposesOnlyTheKnownChoiceInBothLanguages() throws Exception {
        visit("earlier", CLIENT, 100, 1, true, observation(LEGACY, "no_disease"));
        storage.execSQL("UPDATE prep_visit_state SET saved_at = 89 WHERE visit_id = 'earlier'");
        storage.execSQL("UPDATE visit_details SET visit_details_id = 'earlier-kidney' WHERE visit_id = 'earlier'");
        visit("selected", CLIENT, 200, 0, false, observation("visit_type", "returning_client"));
        for (String language : Arrays.asList("en", "sw")) {
            JSONObject form = form(language);
            prepare(form, "selected", null, null);
            assertEquals("legacy_known_only", form.getJSONObject("global").getString(EVIDENCE));
            assertEquals(ALL, choices(form, KNOWN));
            assertEquals(CAN_START, choices(form, NEW));
            try (ActivityController<KvpJsonWizardFormActivity> controller = open(form)) {
                KvpJsonWizardFormActivity activity = controller.get();
                enterScreening(activity);
                select(activity, LEGACY, "not_treated");
                settle(activity);
                RadioButton continuing = option(activity, KNOWN, "continuing");
                assertTrue(continuing.isShown());
                assertEquals("en".equals(language) ? "Continuing treatment" : "Anaendelea na matibabu",
                        continuing.getText().toString());
                assertFalse(continuing.isChecked());
                assertRequired(activity, KNOWN, true);
                select(activity, LEGACY, "no_disease");
                select(activity, "nephrotoxic_drugs", "no");
                select(activity, "tested_crcl", "yes");
                select(activity, "crcl_result_given", "yes");
                select(activity, "prep_crcl_method", "lab");
                enterClearance(activity, "59");
                assertTreatmentHidden(activity);
                assertTrue(widget(activity, View.class, UNVERIFIED_NOTE, null).isShown());
            }
        }

        // A Save under the held newly-detected branch must not carry a known-condition choice.
        JSONObject prepared = form("en");
        prepare(prepared, "selected", null, null);
        JSONObject returned = new JSONObject(prepared.toString());
        Event card = new Event();
        JsonFormUtils.addObservation(card, field(returned, "hypertension_screening").put("value", "screened"));
        JsonFormUtils.addObservation(card, field(returned, LEGACY).put("value", "no_disease"));
        JsonFormUtils.addObservation(card, field(returned, "nephrotoxic_drugs").put("value", "no"));
        JsonFormUtils.addObservation(card, field(returned, "tested_crcl").put("value", "yes"));
        JsonFormUtils.addObservation(card, field(returned, "crcl_result_given").put("value", "yes"));
        card.addObs(new org.smartregister.clientandeventmodel.Obs().withFieldCode("prep_crcl_exact_outcome")
                .withFormSubmissionField("prep_crcl_exact_outcome").withFieldType("formsubmissionField")
                .withValue("below_60").withHumanReadableValues(java.util.Collections.emptyList()));
        java.util.Set<String> changed = new java.util.HashSet<>();
        Visit selected = visits.getPrEPVisit(CLIENT, "selected", "selected-submission");
        PrEPScreeningKidneyTreatment.prepareSave(card, prepared, returned, changed, visits, CLIENT, selected, NOW);
        assertTrue(changed.contains(FIELD));
        assertFalse(card.getObs().stream().anyMatch(obs -> FIELD.equals(obs.getFormSubmissionField())));
        field(returned, NEW).put("value", "started");
        org.junit.Assert.assertThrows(IllegalStateException.class, () ->
                PrEPScreeningKidneyTreatment.prepareSave(card, prepared, returned, changed, visits, CLIENT, selected, NOW));
    }

    private void prepare(JSONObject form, String selected, List<VisitDetail> details, ConditionContext savedContext)
            throws Exception {
        long writes = DatabaseUtils.longForQuery(storage, "SELECT total_changes()", null);
        PrEPScreeningKidneyTreatment.prepare(form, true, visits, CLIENT, selected,
                selected == null ? null : selected + "-submission", NOW, details, savedContext);
        assertEquals(writes, DatabaseUtils.longForQuery(storage, "SELECT total_changes()", null));
    }

    private static void assertUnverified(JSONObject form) throws Exception {
        assertEquals("unverified", form.getJSONObject("global").getString(EVIDENCE));
        assertEquals("", field(form, KNOWN).optString("value"));
        assertEquals("", field(form, NEW).optString("value"));
    }

    private void visit(String id, String client, long time, int submitted, boolean processed, JSONObject... observations)
            throws Exception {
        String submission = id + "-submission";
        String json = new JSONObject().put("baseEntityId", client).put("formSubmissionId", submission)
                .put("eventType", PrEP_FOLLOWUP_VISIT).put("obs", new JSONArray(Arrays.asList(observations))).toString();
        String pending = processed ? "" : json;
        storage.execSQL("INSERT INTO visits (visit_id, form_submission_id, base_entity_id, visit_type, visit_json, "
                        + "pre_processed, processed, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                new Object[]{id, submission, client, PrEP_FOLLOWUP_VISIT, json, pending,
                        processed ? 1 : 0, time - 10, time + 1});
        storage.execSQL("INSERT INTO prep_visit_state VALUES (?, ?, ?)", new Object[]{id, time, submitted});
        for (JSONObject obs : observations) {
            storage.execSQL("INSERT INTO visit_details (visit_id, visit_key, details, json_details, created_at, updated_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?)", new Object[]{id, obs.getString("formSubmissionField"),
                            obs.getJSONArray("values").getString(0), obs.toString(), time - 5, time - 5});
        }
        Visit row = new Visit();
        row.setVisitId(id);
        row.setBaseEntityId(client);
        row.setFormSubmissionId(submission);
        row.setJson(json);
        row.setPreProcessedJson(pending);
        when(visits.getPrEPVisit(client, id, submission)).thenReturn(row);
    }

    private void clearStore() {
        storage.execSQL("DELETE FROM visit_details");
        storage.execSQL("DELETE FROM prep_visit_state");
        storage.execSQL("DELETE FROM visits");
    }

    private static JSONObject observation(String field, String code) throws Exception {
        return new JSONObject().put("formSubmissionField", field).put("fieldCode", field)
                .put("fieldType", "concept").put("values", new JSONArray().put(code));
    }

    private static JSONObject form(String language) throws Exception {
        RuntimeEnvironment.setQualifiers(language);
        Application app = RuntimeEnvironment.getApplication();
        PreferenceManager.getDefaultSharedPreferences(app).edit().putString("locale", language).commit();
        try (InputStream asset = app.getAssets().open("json.form/prep_screening.json")) {
            JSONObject form = new JSONObject(NativeFormLangUtils.getTranslatedString(
                    new String(asset.readAllBytes(), StandardCharsets.UTF_8), app));
            form.getJSONObject("global").put("should_record_crcl_tests", true);
            PrEPScreeningCreatinineResult.prepareWithRegistration(
                    form, true, "1957-11-30", "male", new LocalDate(2026, 11, 29));
            return form;
        }
    }

    private static JSONObject field(JSONObject form, String key) throws Exception {
        return getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), key);
    }

    private static List<String> choices(JSONObject form, String key) throws Exception {
        JSONArray options = field(form, key).getJSONArray("options");
        List<String> codes = new ArrayList<>();
        for (int i = 0; i < options.length(); i++) {
            codes.add(options.getJSONObject(i).getString("key"));
        }
        return codes;
    }

    private static void enterScreening(KvpJsonWizardFormActivity activity) {
        select(activity, "diabetes_screening", "not_screened");
        select(activity, "hypertension_screening", "not_screened");
    }

    private static RadioButton option(KvpJsonWizardFormActivity activity, String key, String code) {
        return widget(activity, RadioButton.class, key, code);
    }

    private static void assertTreatmentHidden(KvpJsonWizardFormActivity activity) {
        assertFalse(widget(activity, View.class, KNOWN, null).isShown());
        assertFalse(widget(activity, View.class, NEW, null).isShown());
    }

    private static void enterClearance(KvpJsonWizardFormActivity activity, String value) throws Exception {
        EditText clearance = widget(activity, EditText.class, "prep_crcl_lab_ml_min", null);
        assertTrue(clearance.isShown());
        clearance.setText(value);
        settle(activity);
    }

    private static void assertRequired(KvpJsonWizardFormActivity activity, String key, boolean expected) throws Exception {
        JsonFormFragment fragment = (JsonFormFragment) activity.getSupportFragmentManager()
                .findFragmentById(R.id.container);
        fragment.onOptionsItemSelected(new RoboMenuItem(R.id.action_save));
        settle(activity);
        assertEquals(expected, fragment.getPresenter().getInvalidFields().keySet().stream()
                .anyMatch(invalid -> invalid.endsWith(":" + key)));
    }

    private static void settle(KvpJsonWizardFormActivity activity) throws Exception {
        for (int i = 0; i < 2; i++) {
            CountDownLatch queue = new CountDownLatch(1);
            activity.getAppExecutors().diskIO().execute(queue::countDown);
            assertTrue(queue.await(5, TimeUnit.SECONDS));
            Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
        }
    }
}
