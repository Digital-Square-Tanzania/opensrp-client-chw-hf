package org.smartregister.chw.hf.activity;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.robolectric.shadows.ShadowLooper.idleMainLooper;
import static org.smartregister.chw.kvp.util.Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.preference.PreferenceManager;
import android.text.Spanned;
import android.text.style.BulletSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.gson.Gson;

import org.joda.time.DateTime;
import org.joda.time.LocalDate;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.anc.AncLibrary;
import org.smartregister.chw.anc.domain.Visit;
import org.smartregister.chw.anc.domain.VisitDetail;
import org.smartregister.chw.anc.repository.VisitDetailsRepository;
import org.smartregister.chw.anc.repository.VisitRepository;
import org.smartregister.chw.anc.util.NCUtils;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDirectHivStop;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.util.LangUtils;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.stream.Collectors;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28, qualifiers = "en")
public class PrEPPreferenceHistoryTest {
    private static final String CLIENT = "synthetic-client";
    private static final String APPOINTMENT = "next_visit_date";
    private static final String VISIT_TYPE = "visit_type";
    private static final String SIDE_EFFECTS = "prep_side_effects";
    private static final String OTHER_SIDE_EFFECT = "other_prep_side_effects";
    private static final String STATUS = "prep_status";
    private static final String STOPPING_REASONS = "reasons_stopping_prep";
    private static final String OTHER_STOPPING_REASON = "other_reason_stopping_prep";
    private static final String PREFERENCE = "prep_preferred_type";
    private static final String SPECIFICATION = "prep_preferred_type_other_specification";
    private static final String SPECIFIED = "MiXeD  name,  [Plan B]; Other (A/B).";
    private static final long FIXTURE_START = System.currentTimeMillis() - 60_000;
    private final VisitRepository visits = mock(VisitRepository.class);
    private final VisitDetailsRepository details = mock(VisitDetailsRepository.class);
    private final org.smartregister.chw.kvp.repository.VisitRepository drafts =
            mock(org.smartregister.chw.kvp.repository.VisitRepository.class);
    private final List<Visit> saved = new ArrayList<>();
    private HistoryActivity history;

    @Before
    public void setUp() throws Exception {
        AncLibrary anc = mock(AncLibrary.class);
        when(anc.visitRepository()).thenReturn(visits);
        when(anc.visitDetailsRepository()).thenReturn(details);
        setLibrary(AncLibrary.class, anc);

        KvpLibrary kvp = mock(KvpLibrary.class);
        when(kvp.visitRepository()).thenReturn(drafts);
        when(kvp.getSourceDateFormat()).thenReturn("dd-MM-yyyy");
        when(kvp.getSaveDateFormat()).thenReturn("yyyy-MM-dd");
        setLibrary(KvpLibrary.class, kvp);
    }

    @After
    public void tearDown() throws Exception {
        setLibrary(AncLibrary.class, null);
        setLibrary(KvpLibrary.class, null);
    }

    @Test
    public void rendersExactEnglishHistoryAndRoutesEdit() throws Exception {
        verifyHistory("en", "What type of PrEP does the client prefer?", "Oral PrEP (tablets)", "LEN (injection)",
                "Other", "Specify the preferred PrEP type");
    }

    @Test
    @Config(qualifiers = "sw")
    public void rendersExactKiswahiliHistoryAndRoutesEdit() throws Exception {
        verifyHistory("sw", "Mteja anapendelea aina gani ya PrEP?", "PrEP ya Vidonge", "LEN (sindano)",
                "Nyingine", "Taja aina ya PrEP aliyochagua mteja");
    }

    @Test
    public void rendersAppointmentInEnglishOnEnglishAndroid() throws Exception {
        verifyAppointments("en", "en", "Next Appointment Date:");
    }

    @Test
    public void rendersAppointmentInKiswahiliOnEnglishAndroid() throws Exception {
        verifyAppointments("en", "sw", "Tarehe ya hudhurio lijalo:");
    }

    @Test
    @Config(qualifiers = "sw")
    public void rendersAppointmentInEnglishOnKiswahiliAndroid() throws Exception {
        verifyAppointments("sw", "en", "Next Appointment Date:");
    }

    @Test
    @Config(qualifiers = "sw")
    public void rendersAppointmentInKiswahiliOnKiswahiliAndroid() throws Exception {
        verifyAppointments("sw", "sw", "Tarehe ya hudhurio lijalo:");
    }

    @Test
    @Config(qualifiers = "sw")
    public void rendersDefaultEnglishAppointmentWithoutAppPreference() throws Exception {
        verifyAppointments("sw", null, "Next Appointment Date:");
    }

    @Test
    @Config(qualifiers = "sw")
    public void rendersVisitTypeAndSideEffectFormCaptionsInEnglishOnKiswahiliAndroid() throws Exception {
        verifyVisitTypeAndSideEffects("en", "PrEP side effects:", List.of("New", "Return", "Transfer in",
                        "Visited a different facility (refill/outreach/transit)"),
                List.of("Nausea", "Abdominal pain", "Headache", "Diarrhoea", "Loss of appetite", "Dizziness",
                        "Mild swelling at injection site", "Pain at injection site", "Itching at injection site",
                        "Other", "None"));
    }

    @Test
    public void rendersVisitTypeAndSideEffectFormCaptionsInKiswahiliOnEnglishAndroid() throws Exception {
        String sideEffectsHeading = ResourceBundle.getBundle("prep_initiation", Locale.forLanguageTag("sw"))
                .getString("prep_side_effects_prompt");
        verifyVisitTypeAndSideEffects("sw", sideEffectsHeading, List.of("Mteja mpya", "Marudio", "Amehamia",
                        "Alitembelea kituo kingine (refill/outreach/transit)"),
                List.of("Kichefuchefu", "Maumivu ya tumbo", "Maumivu ya kichwa", "Kuharisha", "Kukosa hamu ya kula",
                        "Kizunguzungu", "Uvimbe mdogo sehemu iliyochomwa sindano", "Maumivu sehemu iliyochomwa sindano",
                        "Muwasho sehemu iliyochomwa sindano", "Nyingine", "Hamna"));
    }

    @Test
    public void displaysSavedMultipleEffectsAndLiteralOtherInEnglish() throws Exception {
        verifyMultipleSideEffects("en", "Dizziness", "Other");
    }

    @Test
    public void displaysSavedMultipleEffectsAndLiteralOtherInKiswahili() throws Exception {
        verifyMultipleSideEffects("sw", "Kizunguzungu", "Nyingine");
    }

    @Test
    public void preservesLiteralOtherWhenOnlyLegacyDetailsRemain() throws Exception {
        String literal = "  Legacy, [literal]\n  text  ";
        List<VisitDetail> legacy = seed("legacy-other", obs(SIDE_EFFECTS, "others"),
                obs(OTHER_SIDE_EFFECT, literal));
        saved.get(saved.size() - 1).setJson(null);
        for (VisitDetail detail : legacy) {
            detail.setJsonDetails(null);
        }

        View rendered = openHistory("sw");
        assertHistoryField(rendered, "legacy-other", R.string.prep_other_prep_side_effects, literal);
        assertHistoryField(rendered, "legacy-other", R.string.prep_prep_side_effects, "Nyingine");
        closeReadOnlyHistory(null);
    }

    @Test
    @Config(qualifiers = "sw")
    public void rendersStoppingAnswersInEnglishOnKiswahiliAndroid() throws Exception {
        verifyStoppingAnswers("sw", "en", "Discontinued", "Poor adherence", "Client's decision", "Not at risk");
    }

    @Test
    public void rendersStoppingAnswersInKiswahiliOnEnglishAndroid() throws Exception {
        verifyStoppingAnswers("en", "sw", "Ameacha", "Matumizi hafifu", "Mteja ameamua kuacha",
                "Mteja ameacha, hayupo katika hali hatarishi");
    }

    private void verifyStoppingAnswers(String device, String language, String quit, String poorAdherence,
                                       String clientDecision, String notAtRisk) throws Exception {
        Context application = RuntimeEnvironment.getApplication();
        assertEquals(device, application.getResources().getConfiguration().getLocales().get(0).getLanguage());
        new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(application))
                .saveLanguagePreference(language);

        Visit adjacent = seedProjected("adjacent", DateTime.parse("2026-11-29T08:00:00Z"),
                obs(STATUS, "discontinued_quit"), obs(STOPPING_REASONS, "not_at_risk"));
        Visit selected = seedProjected("selected", DateTime.parse("2026-12-09T08:00:00Z"),
                obs(STATUS, "discontinued_quit"), obs(STOPPING_REASONS, "poor_adherence", "client_decision"));
        assertTrue(selected.getProcessed());
        String selectedEvent = selected.getJson();
        String adjacentEvent = adjacent.getJson();

        String literal = "  MiXeD, nausea\n  [A/B]  ";
        seed("other", obs(STATUS, "discontinued_quit"), obs(STOPPING_REASONS, "others"),
                obs(OTHER_STOPPING_REASON, literal));
        List<VisitDetail> legacy = seed("legacy", obs(STATUS, "discontinued_quit"),
                obs(STOPPING_REASONS, "poor_adherence", "client_decision"));
        saved.get(saved.size() - 1).setJson(null);
        for (VisitDetail detail : legacy) {
            detail.setJsonDetails(null);
        }
        List<VisitDetail> legacyOther = seed("legacy-other", obs(STOPPING_REASONS, "others"),
                obs(OTHER_STOPPING_REASON, literal));
        saved.get(saved.size() - 1).setJson(null);
        for (VisitDetail detail : legacyOther) {
            detail.setJsonDetails(null);
        }
        seed("historical", obs(STATUS, "legacy_status"), obs(STOPPING_REASONS, "legacy_reason", "poor_adherence"));
        seed("unknown", obs(STOPPING_REASONS, "prompt"));

        List<String> statuses = List.of("initiated", "continuing", "re_start", "not_initiated");
        for (String status : statuses) {
            seed(status, obs(STATUS, status));
        }
        // A historical visit can contain selections that the current form no longer permits together.
        List<String> reasons = List.of("hiv_positive", "side_effect_or_allergy", "severe_adverse_event", "kidney_problem");
        seed("historical-reasons", obs(STOPPING_REASONS, reasons.toArray(new String[0])));

        View rendered = openHistory();
        assertEquals(language, history.getResources().getConfiguration().getLocales().get(0).getLanguage());
        TextView selectedTitle = row(rendered, "selected").findViewById(R.id.title);
        TextView adjacentTitle = row(rendered, "adjacent").findViewById(R.id.title);
        Locale appLocale = Locale.forLanguageTag(language);
        assertTrue(selectedTitle.getText().toString().contains(" 09-12-2026 "));
        assertTrue(adjacentTitle.getText().toString().contains(" 29-11-2026 "));
        ResourceBundle captions = ResourceBundle.getBundle("prep_initiation", appLocale);
        String statusCaption = captions.getString(STATUS + "_prompt");
        String stoppingCaption = history.getString(R.string.prep_reasons_stopping_prep);
        assertEquals(List.of(quit + "\n", poorAdherence + "\n" + clientDecision + "\n", notAtRisk + "\n"),
                List.of(historyAnswer(rendered, "selected", statusCaption),
                        historyAnswer(rendered, "selected", stoppingCaption),
                        historyAnswer(rendered, "adjacent", stoppingCaption)));
        assertHistoryField(rendered, "selected", R.string.prep_reasons_stopping_prep, poorAdherence, clientDecision);
        assertHistoryField(rendered, "legacy", statusCaption, quit);
        assertHistoryField(rendered, "legacy", R.string.prep_reasons_stopping_prep, poorAdherence, clientDecision);
        assertHistoryField(rendered, "other", R.string.prep_other_reason_stopping_prep, literal);
        assertHistoryField(rendered, "legacy-other", R.string.prep_other_reason_stopping_prep, literal);
        assertNull(historyField(rendered, "historical", statusCaption));
        assertHistoryField(rendered, "historical", R.string.prep_reasons_stopping_prep, poorAdherence);
        assertNull(historyField(rendered, "unknown", R.string.prep_reasons_stopping_prep));

        for (String status : statuses) {
            assertHistoryField(rendered, status, statusCaption, captions.getString(STATUS + "_" + status));
        }
        assertHistoryField(rendered, "other", R.string.prep_reasons_stopping_prep,
                captions.getString(STOPPING_REASONS + "_others"));
        assertHistoryField(rendered, "historical-reasons", R.string.prep_reasons_stopping_prep,
                reasons.stream().map(code -> captions.getString(STOPPING_REASONS + "_" + code)).toArray(String[]::new));

        Visit selectedHistory = history.loaded.stream()
                .filter(visit -> selected.getVisitId().equals(visit.getVisitId())).findFirst().orElseThrow();
        assertEquals(selected.getFormSubmissionId(), selectedHistory.getFormSubmissionId());
        assertEquals(selected.getDate(), selectedHistory.getDate());
        assertSavedDetail(selectedHistory, STOPPING_REASONS, "poor_adherence, client_decision");
        closeReadOnlyHistory(null);
        assertEquals(selectedEvent, selected.getJson());
        assertEquals(adjacentEvent, adjacent.getJson());
    }

    private String historyAnswer(View summary, String id, String title) {
        TextView field = historyField(summary, id, title);
        assertNotNull(id + " " + title, field);
        return field.getText().toString().substring(title.length() + 1);
    }

    @Test
    public void keepsTheSpecialHistoryDisplayForAProcessedDirectHivStop() throws Exception {
        String id = "direct-stop";
        Date date = new Date(FIXTURE_START);
        LocalDate clinicDay = PrEPScreeningHivHistory.clinicDay(date.getTime());
        String testDate = clinicDay.toString("dd-MM-yyyy");
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setFormSubmissionId("submission-" + id);
        event.setEventType(PrEP_FOLLOWUP_VISIT);
        event.setEventDate(date);
        event.addObs(obs(VISIT_TYPE, "returning_client"));
        event.addObs(obs("should_initiate", "no"));
        event.addObs(obs("prep_hiv_testing", "tested_received_results"));
        event.addObs(obs("prep_hiv_result", "positive"));
        event.addObs(obs("prep_hiv_test_date", testDate));
        Gson gson = new Gson();
        PrEPDirectHivStop.record(event, gson.toJson(List.of(VISIT_TYPE, "should_initiate", "prep_hiv_testing",
                "prep_hiv_result", "prep_hiv_test_date", testDate)));

        org.smartregister.chw.kvp.domain.Visit exact = NCUtil.eventToVisit(event, id);
        exact.setProcessed(true);
        List<org.smartregister.chw.kvp.domain.VisitDetail> exactDetails = exact.getVisitDetails().values().stream()
                .flatMap(List::stream).collect(Collectors.toList());
        for (org.smartregister.chw.kvp.domain.VisitDetail detail : exactDetails) {
            detail.setVisitDetailsId(detail.getVisitKey());
            detail.setCreatedAt(date);
            detail.setUpdatedAt(date);
        }
        exact.getVisitDetails().get("prep_hiv_test_date").get(0).setDetails(clinicDay.toString());
        org.smartregister.chw.kvp.repository.VisitDetailsRepository exactRepository =
                mock(org.smartregister.chw.kvp.repository.VisitDetailsRepository.class);
        when(KvpLibrary.getInstance().visitDetailsRepository()).thenReturn(exactRepository);
        when(exactRepository.getPrEPVisitDetails(id)).thenReturn(exactDetails);
        when(drafts.getPrEPVisit(CLIENT, id, exact.getFormSubmissionId())).thenReturn(exact);
        Visit displayed = gson.fromJson(gson.toJson(exact), Visit.class);
        saved.add(displayed);
        when(details.getVisits(id)).thenReturn(exactDetails.stream()
                .map(detail -> gson.fromJson(gson.toJson(detail), VisitDetail.class)).collect(Collectors.toList()));

        View rendered = openHistory("sw");
        assertHistoryField(rendered, id, "Hali ya PrEP katika hudhurio", "Ameacha PrEP – ana VVU");
        assertNull(historyField(rendered, id, R.string.prep_reasons_stopping_prep));
        assertEquals(View.GONE, row(rendered, id).findViewById(R.id.textview_edit).getVisibility());
    }

    private void verifyVisitTypeAndSideEffects(String language, String sideEffectsHeading, List<String> types,
                                               List<String> effects) throws Exception {
        List<String> visitCodes = List.of("new_client", "returning_client", "transfer_in", "visited_another_facility");
        List<String> effectCodes = List.of("nausea", "abdominal_pain", "headache", "diarrhea", "loss_of_appetite",
                "dizziness", "mild_swelling_at_injection_site", "pain_at_injection_site", "itching_at_injection_site",
                "others", "no_side_effects");
        Visit p8 = seedProjected("processed-p8", obs(VISIT_TYPE, "returning_client"),
                obs(SIDE_EFFECTS, "no_side_effects"));
        assertTrue(p8.getProcessed());
        String p8Event = p8.getJson();
        for (String code : visitCodes) {
            seed("type-" + code, obs(VISIT_TYPE, code));
        }
        for (String code : effectCodes) {
            seed("effect-" + code, obs(SIDE_EFFECTS, code));
        }

        List<VisitDetail> legacy = seed("legacy-code-only", obs(VISIT_TYPE, "transfer_in"),
                obs(SIDE_EFFECTS, "nausea"));
        saved.get(saved.size() - 1).setJson(null);
        for (VisitDetail detail : legacy) {
            detail.setJsonDetails(null);
            detail.setHumanReadable("caption saved in a different language");
        }
        seed("unknown-and-missing", obs(VISIT_TYPE, "historical_type"), obs(SIDE_EFFECTS, " "));
        seed("unknown-effect", obs(SIDE_EFFECTS, "historical_effect"));
        seed("unknown-comma-effect", obs(SIDE_EFFECTS, "historical_effect, nausea"));
        seed("missing", obs(APPOINTMENT, "01-01-2027"));

        View rendered = openHistory(language);
        assertEquals(List.of(history.getString(R.string.prep_visit_type) + "\n" + types.get(1) + "\n",
                sideEffectsHeading + "\n" + effects.get(10) + "\n"),
                rowText(rendered, "processed-p8"));
        for (int i = 0; i < visitCodes.size(); i++) {
            assertHistoryField(rendered, "type-" + visitCodes.get(i), R.string.prep_visit_type, types.get(i));
        }
        for (int i = 0; i < effectCodes.size(); i++) {
            assertHistoryField(rendered, "effect-" + effectCodes.get(i), R.string.prep_prep_side_effects, effects.get(i));
        }
        assertHistoryField(rendered, "legacy-code-only", R.string.prep_visit_type, types.get(2));
        assertHistoryField(rendered, "legacy-code-only", R.string.prep_prep_side_effects, effects.get(0));
        assertNull(historyField(rendered, "unknown-and-missing", R.string.prep_visit_type));
        assertNull(historyField(rendered, "unknown-and-missing", R.string.prep_prep_side_effects));
        assertNull(historyField(rendered, "unknown-effect", R.string.prep_prep_side_effects));
        assertNull(historyField(rendered, "unknown-comma-effect", R.string.prep_prep_side_effects));
        assertNull(historyField(rendered, "missing", R.string.prep_visit_type));
        assertNull(historyField(rendered, "missing", R.string.prep_prep_side_effects));
        closeReadOnlyHistory(null);
        assertEquals(p8Event, p8.getJson());
    }

    private void verifyMultipleSideEffects(String language, String dizziness, String other) throws Exception {
        String literal = "  MiXeD, nausea\n  [A/B] & $5  ";
        DateTime selectedTime = new DateTime(Instant.parse("2026-11-29T08:00:00.550Z").toEpochMilli());
        Visit selected = seedProjected("processed-selected", selectedTime,
                obs(SIDE_EFFECTS, "dizziness", "others", "legacy_effect"), obs(OTHER_SIDE_EFFECT, literal));
        String adjacentText = "Different, literal\ntext ";
        Visit adjacent = seedAppointmentVisit("adjacent", "2026-11-29T08:00:00.551Z",
                obs(SIDE_EFFECTS, "others"), obs(OTHER_SIDE_EFFECT, adjacentText));
        Visit draft = seedAppointmentVisit("draft", "2026-11-29T08:00:00.552Z",
                obs(SIDE_EFFECTS, "others"), obs(OTHER_SIDE_EFFECT, "draft text"));
        when(drafts.isPrEPVisitDraft("draft")).thenReturn(true);
        String selectedEvent = selected.getJson();
        String adjacentEvent = adjacent.getJson();

        View rendered = openHistory(language);
        assertHistoryField(rendered, "processed-selected", R.string.prep_prep_side_effects,
                dizziness, other);
        assertHistoryField(rendered, "processed-selected", R.string.prep_other_prep_side_effects, literal);
        assertHistoryField(rendered, "adjacent", R.string.prep_prep_side_effects, other);
        assertHistoryField(rendered, "adjacent", R.string.prep_other_prep_side_effects, adjacentText);
        Visit displayed = history.loaded.get(0);
        assertEquals(selected.getVisitId(), displayed.getVisitId());
        assertEquals(selected.getFormSubmissionId(), displayed.getFormSubmissionId());
        assertEquals(selected.getDate().getTime(), displayed.getDate().getTime());
        assertEquals(adjacent.getFormSubmissionId(), history.loaded.get(1).getFormSubmissionId());
        assertEquals(adjacent.getDate().getTime(), history.loaded.get(1).getDate().getTime());
        assertFalse(history.loaded.stream().anyMatch(visit -> draft.getVisitId().equals(visit.getVisitId())));
        assertSavedDetail(displayed, SIDE_EFFECTS, "dizziness, others, legacy_effect");
        closeReadOnlyHistory(draft);
        assertEquals(selectedEvent, selected.getJson());
        assertEquals(adjacentEvent, adjacent.getJson());
    }

    private void closeReadOnlyHistory(Visit draft) {
        history.onBackPressed();
        assertTrue(history.isFinishing());
        verify(visits).getVisits(CLIENT, PrEP_FOLLOWUP_VISIT);
        for (Visit stored : saved) {
            verify(drafts).isPrEPVisitDraft(stored.getVisitId());
            if (stored != draft) {
                verify(visits).getChildEvents(stored.getVisitId());
                verify(details).getVisits(stored.getVisitId());
            }
        }
        verifyNoMoreInteractions(visits, details, drafts);
    }

    private void assertHistoryField(View summary, String id, int title, String... values) {
        assertHistoryField(summary, id, history.getString(title), values);
    }

    private void assertHistoryField(View summary, String id, String title, String... values) {
        TextView field = historyField(summary, id, title);
        assertNotNull(id + " " + title, field);
        Spanned text = (Spanned) field.getText();
        assertEquals(id, title + "\n" + String.join("\n", values) + "\n", text.toString());
        assertEquals(id, values.length > 1 ? values.length : 0,
                text.getSpans(0, text.length(), BulletSpan.class).length);
    }

    private TextView historyField(View summary, String id, int title) {
        return historyField(summary, id, history.getString(title));
    }

    private TextView historyField(View summary, String id, String title) {
        LinearLayout fields = row(summary, id).findViewById(R.id.visit_details_layout);
        String heading = title + "\n";
        for (int index = 0; index < fields.getChildCount(); index++) {
            TextView field = (TextView) fields.getChildAt(index);
            if (field.getVisibility() == View.VISIBLE && field.getText().toString().startsWith(heading)) {
                return field;
            }
        }
        return null;
    }

    private void verifyAppointments(String device, String language, String caption)
            throws Exception {
        Context application = RuntimeEnvironment.getApplication();
        assertEquals(device, application.getResources().getConfiguration().getLocales().get(0).getLanguage());
        if (language != null) {
            // Store only the app preference so History must apply it at its own Context boundary.
            new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(application))
                    .saveLanguagePreference(language);
        }

        Visit historical = seedAppointmentVisit("historical", "2026-10-01T10:00:00Z",
                obs(APPOINTMENT, "31-10-2026"));
        Visit oral = seedAppointmentVisit("oral", "2026-11-29T08:00:00Z", obs(APPOINTMENT, "01-01-2027"),
                obs(PrEPDispensing.DRUG, "tdf_ftc"), obs(PrEPDispensing.DATE, "29-11-2026"),
                obs(PrEPDispensing.DAYS, "30"), obs(PrEPDispensing.PILLS, "30"));
        Visit len = seedAppointmentVisit("len", "2026-11-29T09:00:00Z", obs(APPOINTMENT, "25-12-2026"),
                obs(PrEPDispensing.DRUG, "len"), obs(PrEPDispensing.DATE, "28-11-2026"),
                obs(PrEPDispensing.DAYS, "30"));
        seedAppointmentVisit("blank-date", "2026-11-27T10:00:00Z",
                obs(APPOINTMENT, " "), obs("visit_type", "synthetic-visit-type"));
        seedAppointmentVisit("absent-date", "2026-11-28T10:00:00Z",
                obs("visit_type", "synthetic-visit-type"));
        seedAppointmentVisit("invalid-date", "2026-11-26T10:00:00Z", obs(APPOINTMENT, "2027-02-29"));
        seedAppointmentVisit("ambiguous-date", "2026-11-25T10:00:00Z", obs(APPOINTMENT, "01/02/2027"));
        seedAppointmentVisit("duplicate-date", "2026-11-24T10:00:00Z",
                obs(APPOINTMENT, "01-02-2027"), obs(APPOINTMENT, "03-02-2027"));
        List<String> originalEvents = List.of(historical.getJson(), oral.getJson(), len.getJson());

        View rendered = openHistory();

        assertAppointment(rendered, historical, originalEvents.get(0), caption, "2026-10-31", "31-10-2026");
        Visit selectedOral = assertAppointment(rendered, oral, originalEvents.get(1), caption, "2027-01-01", "01-01-2027");
        assertSavedDetail(selectedOral, PrEPDispensing.DRUG, "tdf_ftc");
        assertSavedDetail(selectedOral, PrEPDispensing.DATE, "2026-11-29");
        assertSavedDetail(selectedOral, PrEPDispensing.DAYS, "30");
        assertSavedDetail(selectedOral, PrEPDispensing.PILLS, "30");
        Visit selectedLen = assertAppointment(rendered, len, originalEvents.get(2), caption, "2026-12-25", "25-12-2026");
        assertSavedDetail(selectedLen, PrEPDispensing.DRUG, "len");
        assertSavedDetail(selectedLen, PrEPDispensing.DATE, "2026-11-28");
        assertSavedDetail(selectedLen, PrEPDispensing.DAYS, "30");
        assertEquals(List.of(), rowText(rendered, "blank-date"));
        assertEquals(List.of(), rowText(rendered, "absent-date"));
        assertEquals(List.of(), rowText(rendered, "invalid-date"));
        assertEquals(List.of(), rowText(rendered, "ambiguous-date"));
        assertEquals(List.of(), rowText(rendered, "duplicate-date"));
        closeReadOnlyHistory(null);
    }

    private Visit assertAppointment(View rendered, Visit original, String eventJson, String caption,
                                    String storedDate, String displayedDate) {
        String id = original.getVisitId();
        Visit selected = history.loaded.stream().filter(visit -> id.equals(visit.getVisitId()))
                .findFirst().orElseThrow();
        assertEquals(CLIENT, selected.getBaseEntityId());
        assertEquals("event-" + id, selected.getEventId());
        assertEquals("submission-" + id, selected.getFormSubmissionId());
        byte[] eventBytes = eventJson.getBytes(StandardCharsets.UTF_8);
        assertArrayEquals(eventBytes, original.getJson().getBytes(StandardCharsets.UTF_8));
        assertArrayEquals(eventBytes, selected.getJson().getBytes(StandardCharsets.UTF_8));
        assertSavedDetail(selected, APPOINTMENT, storedDate);
        assertEquals(List.of(caption + "\n" + displayedDate + "\n"), rowText(rendered, id).stream()
                .filter(text -> text.startsWith("Next Appointment Date:") || text.startsWith("Tarehe ya hudhurio lijalo:"))
                .collect(Collectors.toList()));
        return selected;
    }

    private void assertSavedDetail(Visit selected, String key, String expected) {
        List<VisitDetail> savedDetails = selected.getVisitDetails().get(key);
        assertEquals(1, savedDetails.size());
        assertEquals(selected.getVisitId(), savedDetails.get(0).getVisitId());
        assertEquals(key, savedDetails.get(0).getVisitKey());
        assertArrayEquals(expected.getBytes(StandardCharsets.UTF_8),
                savedDetails.get(0).getDetails().getBytes(StandardCharsets.UTF_8));
    }

    private void verifyHistory(String language, String question, String oral, String len, String other,
                               String prompt) throws Exception {
        seed("legacy", obs("prep_drug_offered", "injectable"));
        seed("other", obs(PREFERENCE, "other"), obs(SPECIFICATION, SPECIFIED));
        seed("len", obs(PREFERENCE, "len_injection"), obs(SPECIFICATION, "stale specification"));
        seed("cleared", obs(PREFERENCE, "other"));
        seedProjected("projected", obs(PREFERENCE, "other"), obs(SPECIFICATION, SPECIFIED));
        seedProjected("dispensed-len", obs("prep_drug_offered", "len"));
        seed("dispensed-oral", obs("prep_drug_offered", "tdf_ftc"));
        seed("dispensed-other", obs("prep_drug_offered", "other_drugs"),
                obs("other_prep_drug_offered", SPECIFIED));
        seed("missing-drug", obs("other_prep_drug_offered", SPECIFIED));
        Visit wrongSubmission = seedProjected("wrong-drug-submission", obs("prep_drug_offered", "injectable"));
        wrongSubmission.setJson(new JSONObject(wrongSubmission.getJson())
                .put("formSubmissionId", "different-submission").toString());
        seed("latest", obs(PREFERENCE, "oral_prep"), obs("prep_drug_offered", "injectable"));
        String raw = saved.get(saved.size() - 1).getJson();
        Visit child = seedChild("child", obs(PREFERENCE, "other"), obs(SPECIFICATION, "child specification"));
        when(visits.getChildEvents("latest")).thenReturn(List.of(child));
        View rendered = openHistory(language);

        String drugLabel = "LEN (lenacapavir)";
        String drug = history.getString(R.string.prep_prep_drug_offered) + "\n" + drugLabel + "\n";
        String drugQuestion = history.getString(R.string.prep_prep_drug_offered) + "\n";
        assertEquals(List.of(drug), rowText(rendered, "legacy"));
        assertEquals(List.of(drug), rowText(rendered, "dispensed-len"));
        assertEquals(List.of(drugQuestion + "TDF/FTC\n"), rowText(rendered, "dispensed-oral"));
        assertEquals(List.of(drugQuestion + other + "\n",
                history.getString(R.string.prep_history_dispensed_specification) + "\n" + SPECIFIED + "\n"),
                rowText(rendered, "dispensed-other"));
        assertEquals(List.of(), rowText(rendered, "missing-drug"));
        assertEquals(List.of(), rowText(rendered, "wrong-drug-submission"));
        assertEquals(List.of(question + "\n" + other + "\n", prompt + "\n" + SPECIFIED + "\n"),
                rowText(rendered, "other"));
        assertEquals(List.of(question + "\n" + len + "\n"), rowText(rendered, "len"));
        assertEquals(List.of(question + "\n" + other + "\n"), rowText(rendered, "cleared"));
        assertEquals(rowText(rendered, "other"), rowText(rendered, "projected"));
        assertEquals(List.of(question + "\n" + oral + "\n", drug), rowText(rendered, "latest"));
        assertEquals(List.of(), rowText(rendered, "child"));

        View edit = row(rendered, "latest").findViewById(R.id.textview_edit);
        assertEquals(View.VISIBLE, edit.getVisibility());
        assertEquals(View.GONE, row(rendered, "other").findViewById(R.id.textview_edit).getVisibility());
        assertEquals(View.GONE, row(rendered, "child").findViewById(R.id.textview_edit).getVisibility());
        assertTrue(edit.performClick());
        Intent launch = history.lastLaunch;
        assertEquals(PrEPVisitActivity.class.getName(), launch.getComponent().getClassName());
        assertEquals(CLIENT, launch.getStringExtra(BASE_ENTITY_ID));
        assertEquals("latest", launch.getStringExtra("prep_visit_id"));
        assertEquals("submission-latest", launch.getStringExtra("prep_expected_submission_id"));
        assertTrue(launch.getBooleanExtra("prep_history_edit", false));

        BaseKvpVisitAction activeCard = mock(BaseKvpVisitAction.class);
        Robolectric.buildActivity(EditActivity.class, launch).get().cancelCard(activeCard);
        verify(activeCard).evaluateStatus();

        verify(visits).getVisits(CLIENT, PrEP_FOLLOWUP_VISIT);
        for (Visit savedVisit : saved) {
            verify(drafts).isPrEPVisitDraft(savedVisit.getVisitId());
            verify(visits).getChildEvents(savedVisit.getVisitId());
            verify(details).getVisits(savedVisit.getVisitId());
        }
        verify(details).getVisits("child");
        verifyNoMoreInteractions(visits, details, drafts, activeCard);
        assertEquals(raw, saved.get(saved.size() - 1).getJson());
        assertTrue(raw.contains("\"injectable\""));
    }

    @Test
    public void missingAndAmbiguousObservationsDoNotSupplyAnAnswer() throws Exception {
        seed("unknown", obs(PREFERENCE, "injectable"), obs(SPECIFICATION, SPECIFIED));
        seed("no-preference", obs(SPECIFICATION, SPECIFIED));
        seed("multiple-preferences", obs(PREFERENCE, "oral_prep", "other"), obs(SPECIFICATION, SPECIFIED));
        seed("duplicate-preferences", obs(PREFERENCE, "other"), obs(PREFERENCE, "other"));
        seed("blank", obs(PREFERENCE, "other"), obs(SPECIFICATION, " \u00a0\u0085 "));
        seed("multiple-text", obs(PREFERENCE, "other"), obs(SPECIFICATION, "Name", "Variant"));
        seed("duplicate-text", obs(PREFERENCE, "other"), obs(SPECIFICATION, "Same"), obs(SPECIFICATION, "Same"));
        seed("punctuation", obs(PREFERENCE, "other"), obs(SPECIFICATION, "[], $b|"));
        seedSpecification("malformed-json").setJsonDetails("{");
        seedSpecification("wrong-visit").setVisitId("different");
        seedSpecification("wrong-owner").setBaseEntityId("different-client");
        seedProjected("no-json", obs(PREFERENCE, "other"), obs(SPECIFICATION, SPECIFIED)).setJson(null);
        Visit wrongSubmission = seedProjected("wrong-submission", obs(PREFERENCE, "other"),
                obs(SPECIFICATION, SPECIFIED));
        wrongSubmission.setJson(new JSONObject(wrongSubmission.getJson())
                .put("formSubmissionId", "different-submission").toString());
        seedProjected("projected-multiple", obs(PREFERENCE, "other"), obs(SPECIFICATION, "Name", "Variant"));

        View rendered = openHistory("en");
        String other = "What type of PrEP does the client prefer?\nOther\n";
        for (String id : List.of("unknown", "no-preference", "multiple-preferences", "duplicate-preferences",
                "no-json", "wrong-submission")) {
            assertEquals(id, List.of(), rowText(rendered, id));
        }
        for (String id : List.of("blank", "multiple-text", "duplicate-text", "projected-multiple")) {
            assertEquals(id, List.of(other), rowText(rendered, id));
        }
        for (String id : List.of("malformed-json", "wrong-visit", "wrong-owner")) {
            assertEquals(id, List.of(other, "Specify the preferred PrEP type\n" + SPECIFIED + "\n"),
                    rowText(rendered, id));
        }
        assertEquals(List.of(other, "Specify the preferred PrEP type\n[], $b|\n"), rowText(rendered, "punctuation"));
    }

    @Test
    public void exactHistoryDisplaysMeasuredWeightOrTheLegacyAnswerWithoutWrites() throws Exception {
        var measured = seed("measured-weight", obs("client_weight", "35.01"), obs("weight_35_or_above", "no"));
        var legacy = seed("legacy-weight-only", obs("weight_35_or_above", "yes"));
        var absent = seed("absent-weight");
        for (String language : List.of("en", "sw")) {
            boolean sw = "sw".equals(language);
            View rendered = openHistory(language);
            assertEquals(List.of((sw ? "Uzito wa mteja (kg)" : "Client weight (kg)") + "\n35.01\n"),
                    rowText(rendered, "measured-weight"));
            assertEquals(List.of(sw ? "Ana uzito wa kilo 35 au zaidi:\nNdiyo\n" : "Weighs 35 KG or above:\nYes\n"),
                    rowText(rendered, "legacy-weight-only"));
            assertEquals(List.of(), rowText(rendered, "absent-weight"));
        }
        assertEquals(2, measured.size());
        assertEquals(1, legacy.size());
        assertEquals("weight_35_or_above", legacy.get(0).getVisitKey());
        assertEquals("yes", legacy.get(0).getDetails());
        assertTrue(absent.isEmpty());
    }

    @Test
    public void historyEditReturnReloadsOnlyTheChangedVisitInBothLanguages() throws Exception {
        for (String language : List.of("en", "sw")) {
            saved.clear();
            String reasons = "reasons_not_initiating_prep";
            String other = "other_reason_not_initiating_prep";
            seed("older", obs("prep_status", "not_initiated"), obs(reasons, "other"), obs(other, "Older note"));
            seed("selected", obs("prep_status", "not_initiated"),
                    obs(reasons, "not_ready_to_start", "other"), obs(other, "Original note"));
            View summary = openHistory(language);
            List<String> adjacent = rowText(summary, "older");
            assertTrue(rowText(summary, "selected").toString().contains("Original note"));
            View edit = row(summary, "selected").findViewById(R.id.textview_edit);
            assertTrue(edit.performClick());
            assertEquals("History must request an edit result", 0x5100, history.lastRequest);

            List<Visit> original = history.loaded;
            Intent result = new Intent().putExtra(BASE_ENTITY_ID, CLIENT)
                    .putExtra("prep_visit_id", "selected")
                    .putExtra("prep_expected_submission_id", "submission-selected");
            history.deliverEditResult(history.lastRequest, android.app.Activity.RESULT_OK, result);
            assertTrue(edit.performClick());
            history.deliverEditResult(history.lastRequest, android.app.Activity.RESULT_CANCELED, null);
            assertTrue(edit.performClick());
            history.deliverEditResult(history.lastRequest, android.app.Activity.RESULT_OK,
                    new Intent(result).putExtra("prep_visit_id", "older").putExtra("prep_expected_submission_id", "unrelated"));
            idleMainLooper();
            org.junit.Assert.assertSame(original, history.loaded);

            Visit revised = makeVisit("selected", PrEP_FOLLOWUP_VISIT, null, new ArrayList<>(),
                    obs("prep_status", "not_initiated"), obs(reasons, "continue_with_counselling", "other"),
                    obs(other, "Updated note"));
            revised.setFormSubmissionId("replacement");
            revised.setJson(new org.json.JSONObject(revised.getJson()).put("formSubmissionId", "replacement").toString());
            saved.set(1, revised);
            history.loaded = null;
            assertTrue(edit.performClick());
            history.deliverEditResult(history.lastRequest, android.app.Activity.RESULT_OK,
                    result.putExtra("prep_expected_submission_id", "replacement"));
            long deadline = System.nanoTime() + 5_000_000_000L;
            while (history.loaded == null && System.nanoTime() < deadline) {
                idleMainLooper();
                Thread.sleep(10);
            }
            assertNotNull("Returning to History must reload the changed observation", history.loaded);
            View refreshed = history.renderView(history.loaded);
            String selected = rowText(refreshed, "selected").toString();
            assertTrue(selected, selected.contains("Updated note"));
            assertTrue(selected, selected.contains("sw".equals(language)
                    ? "Anaendelea na ushauri nasaha" : "Continue with counselling"));
            assertFalse(selected, selected.contains("Original note"));
            assertEquals(adjacent, rowText(refreshed, "older"));
        }
    }

    private View openHistory(String language) throws InterruptedException {
        LangUtils.saveLanguage(RuntimeEnvironment.getApplication(), language);
        View view = openHistory();
        assertEquals(language, history.getResources().getConfiguration().getLocales().get(0).getLanguage());
        return view;
    }

    private View openHistory() throws InterruptedException {
        when(visits.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)).thenReturn(saved);
        history = Robolectric.buildActivity(HistoryActivity.class).get();
        MemberObject member = new MemberObject();
        member.setBaseEntityId(CLIENT);
        PrEPMedicalHistoryActivity.startMe(history, member);
        history.initializePresenter();
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (history.loaded == null && System.nanoTime() < deadline) {
            idleMainLooper();
            Thread.sleep(10);
        }
        assertNotNull("History presenter did not return the selected client's rows", history.loaded);
        return history.renderView(history.loaded);
    }

    private View row(View summary, String id) {
        LinearLayout rows = summary.findViewById(org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails);
        for (int index = 0; index < history.loaded.size(); index++) {
            if (id.equals(history.loaded.get(index).getVisitId())) {
                return rows.getChildAt(rows.getChildCount() - 1 - index);
            }
        }
        throw new AssertionError("Missing History row " + id);
    }

    private List<String> rowText(View summary, String id) {
        LinearLayout fields = row(summary, id).findViewById(R.id.visit_details_layout);
        List<String> visible = new ArrayList<>();
        for (int index = 0; index < fields.getChildCount(); index++) {
            TextView field = (TextView) fields.getChildAt(index);
            if (field.getVisibility() == View.VISIBLE && field.getText() instanceof Spanned) {
                Spanned text = (Spanned) field.getText();
                visible.add(text.toString());
            }
        }
        return visible;
    }

    private VisitDetail seedSpecification(String id) throws Exception {
        return seed(id, obs(PREFERENCE, "other"), obs(SPECIFICATION, SPECIFIED)).stream()
                .filter(detail -> SPECIFICATION.equals(detail.getVisitKey())).findFirst().orElseThrow();
    }

    private List<VisitDetail> seed(String id, Obs... observations) throws Exception {
        List<VisitDetail> stored = new ArrayList<>();
        saved.add(makeVisit(id, PrEP_FOLLOWUP_VISIT, null, stored, observations));
        return stored;
    }

    private Visit seedChild(String id, Obs... observations) throws Exception {
        return makeVisit(id, "VMMC Services", "latest", new ArrayList<>(), observations);
    }

    private Visit seedProjected(String id, Obs... observations) throws Exception {
        return seedProjected(id, new DateTime(FIXTURE_START + saved.size() * 1000L), observations);
    }

    private Visit seedProjected(String id, DateTime date, Obs... observations) throws Exception {
        org.smartregister.domain.Event event = new org.smartregister.domain.Event()
                .withBaseEntityId(CLIENT).withFormSubmissionId("submission-" + id)
                .withEventType(PrEP_FOLLOWUP_VISIT)
                .withEventDate(date);
        Gson gson = new Gson();
        for (Obs observation : observations) {
            event.addObs(gson.fromJson(gson.toJson(observation), org.smartregister.domain.Obs.class));
        }
        Visit visit = NCUtils.eventToVisit(event);
        List<VisitDetail> stored = new ArrayList<>();
        for (List<VisitDetail> group : visit.getVisitDetails().values()) {
            for (VisitDetail detail : group) {
                assertNull(detail.getJsonDetails());
                detail.setVisitId(id);
                stored.add(detail);
            }
        }
        visit.setVisitId(id);
        visit.setVisitDetails(null);
        when(details.getVisits(id)).thenReturn(stored);
        saved.add(visit);
        return visit;
    }

    private Visit makeVisit(String id, String encounter, String parent, List<VisitDetail> stored,
                            Obs... observations) throws Exception {
        Date date = new Date(FIXTURE_START + saved.size() * 1000L);
        return makeVisit(id, encounter, parent, stored, date, observations);
    }

    private Visit seedAppointmentVisit(String id, String timestamp, Obs... observations) throws Exception {
        Visit visit = makeVisit(id, PrEP_FOLLOWUP_VISIT, null, new ArrayList<>(),
                Date.from(Instant.parse(timestamp)), observations);
        saved.add(visit);
        return visit;
    }

    private Visit makeVisit(String id, String encounter, String parent, List<VisitDetail> stored,
                            Date date, Obs... observations) throws Exception {
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setEventId("event-" + id);
        event.setFormSubmissionId("submission-" + id);
        event.setEventType(encounter);
        event.setEventDate(date);
        for (Obs observation : observations) {
            event.addObs(observation);
        }
        org.smartregister.chw.kvp.domain.Visit mapped = NCUtil.eventToVisit(event, id);
        mapped.setParentVisitID(parent);
        Gson gson = new Gson();
        for (List<org.smartregister.chw.kvp.domain.VisitDetail> group : mapped.getVisitDetails().values()) {
            for (org.smartregister.chw.kvp.domain.VisitDetail detail : group) {
                stored.add(gson.fromJson(gson.toJson(detail), VisitDetail.class));
            }
        }
        when(details.getVisits(id)).thenReturn(stored);
        Visit visit = gson.fromJson(gson.toJson(mapped), Visit.class);
        visit.setDate(date);
        visit.setVisitDetails(null);
        return visit;
    }

    private static Obs obs(String key, String... values) {
        return new Obs().withFormSubmissionField(key).withFieldCode(key).withFieldType("concept")
                .withFieldDataType("text").withValues(new ArrayList<>(List.of(values)))
                .withHumanReadableValues(new ArrayList<>());
    }

    private static void setLibrary(Class<?> type, Object value) throws Exception {
        Field field = type.getDeclaredField("instance");
        field.setAccessible(true);
        field.set(null, value);
    }

    public static class HistoryActivity extends PrEPMedicalHistoryActivity {
        List<Visit> loaded;
        Intent lastLaunch;
        int lastRequest = -1;

        @Override public void onDataReceived(List<Visit> data) { loaded = data; }
        @Override public void displayLoadingState(boolean loading) { }
        @Override public void startActivity(Intent intent) { lastLaunch = intent; }
        @Override public void startActivityForResult(Intent intent, int requestCode) {
            lastLaunch = intent;
            lastRequest = requestCode;
        }
        void deliverEditResult(int request, int result, Intent data) {
            onActivityResult(request, result, data);
        }

        @Override
        public LayoutInflater getLayoutInflater() {
            LayoutInflater visitInflater = LayoutInflater.from(this).cloneInContext(this);
            visitInflater.setFactory((name, context, attrs) -> name.endsWith("CustomFontTextView")
                    ? new TextView(context, attrs) : null);
            return new LayoutInflater(this) {
                @Override public LayoutInflater cloneInContext(Context context) { return this; }

                @Override
                public View inflate(int resource, ViewGroup root) {
                    return resource == R.layout.medical_history_visit
                            ? visitInflater.inflate(resource, root, false) : historyShell();
                }
            };
        }

        private View historyShell() {
            LinearLayout shell = new LinearLayout(this);
            for (int id : new int[]{
                    org.smartregister.chw.core.R.id.linearLayoutLastVisit,
                    org.smartregister.chw.core.R.id.linearLayoutAncCard,
                    org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisit,
                    org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails,
            }) {
                LinearLayout placeholder = new LinearLayout(this);
                placeholder.setId(id);
                shell.addView(placeholder);
            }
            for (int id : new int[]{
                    org.smartregister.chw.core.R.id.customFontTextViewLastVisit,
                    org.smartregister.chw.core.R.id.customFontTextViewHealthFacilityVisitTitle,
            }) {
                TextView placeholder = new TextView(this);
                placeholder.setId(id);
                shell.addView(placeholder);
            }
            return shell;
        }
    }

    public static class EditActivity extends PrEPVisitActivity {
        void cancelCard(BaseKvpVisitAction activeCard) {
            current_action = "Initiation";
            actionList.put(current_action, activeCard);
            onActivityResult(Constants.REQUEST_CODE_GET_JSON, Activity.RESULT_CANCELED, null);
        }
    }
}
