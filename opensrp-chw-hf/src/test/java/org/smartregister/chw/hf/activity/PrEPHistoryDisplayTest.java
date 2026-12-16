package org.smartregister.chw.hf.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.shadows.ShadowLooper.idleMainLooper;
import static org.smartregister.chw.kvp.util.Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import android.app.Application;
import android.content.Intent;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.joda.time.DateTime;
import org.json.JSONArray;
import org.json.JSONException;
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
import org.smartregister.chw.anc.util.VisitUtils;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.domain.Event;
import org.smartregister.domain.Obs;
import org.smartregister.repository.AllSharedPreferences;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.TimeZone;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPHistoryDisplayTest {
    private static final String CLIENT = "synthetic-history-display";
    private static final DateTime VISIT_TIME = DateTime.parse("2026-12-09T21:15:43.123Z");
    private static final String STATUS = "prep_status";

    private final VisitRepository visits = mock(VisitRepository.class);
    private final VisitDetailsRepository details = mock(VisitDetailsRepository.class);
    private TimeZone originalTimeZone;

    @Before
    public void setUp() throws Exception {
        originalTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));

        AncLibrary anc = mock(AncLibrary.class);
        when(anc.visitRepository()).thenReturn(visits);
        when(anc.visitDetailsRepository()).thenReturn(details);
        when(anc.getSourceDateFormat()).thenReturn("dd-MM-yyyy");
        when(anc.getSaveDateFormat()).thenReturn("yyyy-MM-dd");
        setLibrary(AncLibrary.class, anc);

        KvpLibrary kvp = mock(KvpLibrary.class);
        when(kvp.visitRepository()).thenReturn(mock(org.smartregister.chw.kvp.repository.VisitRepository.class));
        setLibrary(KvpLibrary.class, kvp);
    }

    @After
    public void tearDown() throws Exception {
        TimeZone.setDefault(originalTimeZone);
        setLibrary(AncLibrary.class, null);
        setLibrary(KvpLibrary.class, null);
    }

    @Test
    @Config(qualifiers = "sw")
    public void rendersEnglishHistoryOnKiswahiliAndroid() throws Exception {
        verifyHistory("en", "sw", "PrEP Follow-up Visit", "10-12-2026", "Discontinued",
                List.of("PrEP status in this visit\nNot initiated", "Service provision site\nFacility",
                        "Kidney disease\nHas no kidney disease", "Kidney screening\nNot Screened",
                        "Symptoms of acute HIV infection\nNo", "Tested for HCV\nYes", "Tested for HBV\nNo",
                        "Is the client using medicine/drugs which affect kidney (Nephrotoxic drugs)\nNo"));
    }

    @Test
    @Config(qualifiers = "en")
    public void rendersKiswahiliHistoryOnEnglishAndroid() throws Exception {
        verifyHistory("sw", "en", "Hudhurio la Ufuatiliaji la PrEP", "10-12-2026", "Ameacha",
                List.of("Hali ya PrEP katika hudhurio\nHajaanzishwa", "Mahali\nKituo cha kutolea huduma za afya",
                        "Ugonjwa wa figo\nHana ugonjwa wa figo", "Uchunguzi wa figo\nHajachunguzwa",
                        "Dalili za maambukizi mapya ya VVU\nHapana", "Amefanyiwa kipimo cha HCV\nNdio",
                        "Amefanyiwa kipimo cha HBV\nHapana", "Je, mteja anatumia dawa zinazoathiri figo?\nHapana"));
    }

    @Test
    @Config(qualifiers = "sw")
    public void groupsTheSelectedEnglishVisitInFormOrder() throws Exception {
        verifyGroups("en", List.of("PrEP Visit Type", "PrEP Screening", "PrEP Initiation", "PrEP Other Services"),
                "Diabetes screening", "Client weight (kg)", "Nephrotoxic", "No", "None");
    }

    @Test
    @Config(qualifiers = "en")
    public void groupsTheSelectedKiswahiliVisitInFormOrder() throws Exception {
        verifyGroups("sw", List.of("Aina ya Hudhurio la PrEP", "Uchunguzi wa ustahili wa dawa kinga",
                "Kuanzisha dawa kinga (PrEP)", "Huduma nyingine za PrEP"),
                "Uchunguzi wa Kisukari", "Uzito wa mteja (kg)", "dawa zinazoathiri figo", "Hapana", "Hakuna");
    }

    @Test
    public void issue368ReadsTheHistoricalPregnancyCodesWithoutWriting() throws Exception {
        Visit legacy = seed("legacy-pregnancy", VISIT_TIME, observation(STATUS, "continuing"),
                observation("visit_type", "returning_client"),
                observation("pregnancy_breast_feeding_status", "breast_feeding"));
        Visit current = seed("visit-type-pregnancy", VISIT_TIME.plusHours(1), observation(STATUS, "initiated"),
                observation("visit_type", "new_client"),
                observation("pregnancy_breastfeeding_status", "not_pregnant_not_breastfeeding"));
        String legacyEvent = legacy.getJson();
        String currentEvent = current.getJson();
        when(visits.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)).thenReturn(List.of(legacy, current));

        for (String language : List.of("en", "sw")) {
            new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(
                    RuntimeEnvironment.getApplication())).saveLanguagePreference(language);
            PrEPPreferenceHistoryTest.HistoryActivity history = openHistory();
            LinearLayout cards = history.renderView(history.loaded)
                    .findViewById(org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails);
            List<String> currentRows = details(cards.getChildAt(0));
            List<String> legacyRows = details(cards.getChildAt(1));
            assertEquals(List.of("sw".equals(language) ? "Hali ya ujauzito/kunyonyesha\nHana ujauzito"
                    : "Pregnancy/Breastfeeding status\nNot pregnant"), pregnancyRows(currentRows));
            assertEquals(List.of("sw".equals(language) ? "Hali ya ujauzito/kunyonyesha\nAnanyonyesha"
                    : "Pregnancy and Breastfeeding status\nBreastfeeding"), pregnancyRows(legacyRows));
            assertTrue(cards.getChildAt(0).findViewById(R.id.textview_edit).performClick());
            assertEquals(current.getVisitId(), history.lastLaunch.getStringExtra(PrEPVisitActivity.VISIT_ID));
            assertEquals(current.getFormSubmissionId(), history.lastLaunch.getStringExtra(PrEPVisitActivity.SUBMISSION_ID));
        }
        assertEquals(currentEvent, current.getJson());
        assertEquals(legacyEvent, legacy.getJson());
    }

    @Test
    public void issue394PositiveCorrectionOnlyShowsHivAndCtcInScreening() throws Exception {
        Visit corrected = seed("corrected-positive", VISIT_TIME,
                observation("prep_hiv_testing", "tested_received_results"),
                observation("prep_hiv_result", "positive"), observation("prep_ctc_enrolled", "no"),
                observation("prep_hiv_actual_test_date", "2028-06-17"),
                observation("diabetes_screening", "not_screened"), observation("hypertension_screening", "not_screened"),
                observation("client_weight", "60"), observation("prep_known_kidney_disease", "no"),
                observation("nephrotoxic_drugs", "yes"), observation("tested_hbv", "no"),
                observation("tested_hcv", "no"), observation("tested_crcl", "no"));
        when(visits.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)).thenReturn(List.of(corrected));
        String original = corrected.getJson();
        for (String language : List.of("en", "sw")) {
            new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication()))
                    .saveLanguagePreference(language);
            PrEPPreferenceHistoryTest.HistoryActivity history = openHistory();
            LinearLayout cards = history.renderView(history.loaded)
                    .findViewById(org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails);
            List<String> rows = details(cards.getChildAt(0));
            assertTrue(rows.toString(), rows.stream().anyMatch(row -> row.endsWith("\n17-06-2028")));
            assertEquals(rows.toString(), 4, rows.stream().filter(row -> row.contains("\n")).count());
            assertEquals(original, corrected.getJson());
        }
    }

    @Test
    public void issue409DistinguishesResultStatusSerumAndClearanceInInitialHistory() throws Exception {
        Visit stored = seed("initial-crcl", VISIT_TIME.withDate(2026, 12, 16), observation(STATUS, "initiated"),
                observation("visit_type", "new_client"), observation("tested_crcl", "yes"),
                observation("crcl_result_given", "yes"), observation("prep_crcl_collection_day", "2026-12-16"),
                observation("prep_crcl_serum_unit", "mg_dl"), observation("prep_crcl_serum_mg_dl", "0.8"),
                observation("prep_crcl_canonical_ml_min", "100.72"));
        when(visits.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)).thenReturn(List.of(stored));
        Application app = RuntimeEnvironment.getApplication();
        for (String language : List.of("en", "sw")) {
            new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(app)).saveLanguagePreference(language);
            var history = openHistory();
            LinearLayout cards = history.renderView(history.loaded)
                    .findViewById(org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails);
            List<String> rows = details(cards.getChildAt(0));
            boolean sw = "sw".equals(language);
            String status = sw ? "Majibu ya creatinine" : "Creatinine result";
            assertEquals(rows.toString(), 1, rows.stream().filter(row -> row.startsWith(status + "\n")).count());
            assertTrue(rows.toString(), rows.contains(status + (sw ? "\nMajibu yapo" : "\nResult available")));
            assertTrue(rows.toString(), rows.contains((sw ? "Majibu ya Serum creatinine" : "Serum creatinine result")
                    + "\n0.8 mg/dL"));
            assertTrue(rows.toString(), rows.contains((sw ? "Kiwango cha uchujaji wa kreatinini (CrCl)"
                    : "Creatinine clearance (CrCl)") + "\n100.72 mL/min"));
        }
    }

    @Test
    public void issue409ReadsCanonicalTreatmentDateAndKidneyFields() throws Exception {
        Visit stored = seed("screened", VISIT_TIME, observation(STATUS, "continuing"),
                observation("prep_hiv_testing", "tested_received_results"), observation("prep_hiv_result", "negative"),
                observation("prep_hiv_test_date", "2026-12-09"), observation("diabetes_screening", "screened"),
                observation("diabetes_glucose_screened", "11.4"), observation("diabetes_treatment", "started"),
                observation("tested_crcl", "yes"), observation("crcl_result_given", "yes"),
                observation("prep_crcl_collection_day", "2026-12-09"), observation("prep_crcl_serum_unit", "umol_l"),
                observation("prep_crcl_serum_umol_l", "150"), observation("prep_crcl_canonical_ml_min", "49"));
        when(visits.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)).thenReturn(List.of(stored));
        Application app = RuntimeEnvironment.getApplication();
        new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(app)).saveLanguagePreference("en");
        var history = openHistory();
        LinearLayout cards = history.renderView(history.loaded)
                .findViewById(org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails);
        String shown = details(cards.getChildAt(0)).toString();
        for (String token : List.of("Actual HIV test date", "09-12-2026", "Started treatment", "Kidney screening",
                "Specimen collection date", "Result available", "150", "49 mL/min")) {
            assertTrue(shown, shown.contains(token));
        }
        assertTrue(shown, shown.contains("Screened (Tested for Serum Creatinine)"));
        assertFalse(shown, shown.contains("Tested for Serum Creatinine (CrCL)"));
        assertTrue(shown, shown.contains("Negative") && shown.indexOf("Negative") < shown.indexOf("Actual HIV test date"));
        assertTrue(shown, shown.contains("11.4") && shown.indexOf("11.4") < shown.indexOf("Started treatment"));
    }

    @Test
    public void issue385ReadsStoredOutOfRangeBloodPressureWithoutChangingIt() throws Exception {
        Visit stored = seed("historical-blood-pressure", VISIT_TIME, observation(STATUS, "continuing"),
                observation("hypertension_screening", "screened"),
                observation("hypertension_systolic", "900"), observation("hypertension_diastolic", "201"));
        when(visits.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)).thenReturn(List.of(stored));
        String originalEvent = stored.getJson();
        Application app = RuntimeEnvironment.getApplication();
        for (String language : List.of("en", "sw")) {
            new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(app))
                    .saveLanguagePreference(language);
            PrEPPreferenceHistoryTest.HistoryActivity history = openHistory();
            Visit selected = history.loaded.get(0);
            PrEPHistoryAnswers answers = new PrEPHistoryAnswers(selected, "continuing", false);
            assertEquals("900", answers.answer("hypertension_systolic"));
            assertEquals("201", answers.answer("hypertension_diastolic"));
            assertEquals(originalEvent, selected.getJson());
            assertEquals(originalEvent, stored.getJson());
        }
    }

    private static List<String> pregnancyRows(List<String> rows) {
        return rows.stream().filter(row -> row.contains("Pregnancy") || row.contains("ujauzito/kunyonyesha"))
                .collect(Collectors.toList());
    }

    private void verifyGroups(String language, List<String> headings, String diabetes, String weight,
                              String nephrotoxic, String no, String none)
            throws Exception {
        Visit partial = seed("older", VISIT_TIME, observation("condoms_given", "yes"),
                observation("prep_preferred_type", "oral_prep"), observation("visit_type", "new_client"),
                observation("reasons_not_initiating_prep", "other"),
                observation("other_reason_not_initiating_prep", "Synthetic reason 2027-01-11"),
                observation(STATUS, "not_initiated"), observation("place", "community_outreach"));
        Visit full = seed("selected", VISIT_TIME, observation("services_and_referral", "none"),
                observation("next_visit_date", "2027-01-11"), observation("condoms_given", "no"),
                observation("number_of_male_condoms_issued", "1234"),
                observation("prep_preferred_type", "oral_prep"), observation(STATUS, "initiated"),
                observation("client_weight", "65"), observation("nephrotoxic_drugs", "no"),
                observation("prep_hiv_new_test", "no"),
                observation("prep_hiv_testing", "tested_received_results"),
                observation("prep_hiv_result", "negative"),
                observation("prep_hiv_actual_test_date", "2026-12-09"),
                observation("prep_dispensing_date", "2026-12-12"),
                observation("diabetes_glucose_known", "555"),
                observation("diabetes_screening", "not_screened"), observation("hbv_test_date", "2026-12-10"),
                observation("visit_type", "new_client"), observation("place", "facility"));
        full.setJson(new JSONObject(full.getJson()).put("details", new JSONObject()
                .put("prep_other_services_rule", "condoms").put("kituoniPrepAppointmentOwner", "initiation")).toString());
        when(visits.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)).thenReturn(List.of(partial, full));

        Application application = RuntimeEnvironment.getApplication();
        new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(application)).saveLanguagePreference(language);
        PrEPPreferenceHistoryTest.HistoryActivity history = openHistory();
        LinearLayout cards = history.renderView(history.loaded)
                .findViewById(org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails);
        List<String> fullRows = details(cards.getChildAt(0));
        List<String> partialRows = details(cards.getChildAt(1));
        System.out.println(language + " full " + fullRows + " partial " + partialRows);
        assertEquals(headings,
                fullRows.stream().filter(row -> !row.contains("\n")).collect(Collectors.toList()));
        assertEquals(List.of(headings.get(0), headings.get(2)),
                partialRows.stream().filter(row -> !row.contains("\n")).collect(Collectors.toList()));
        assertTrue(fullRows.toString(), position(fullRows, diabetes) < position(fullRows, weight));
        assertTrue(position(fullRows, weight) < position(fullRows, nephrotoxic));
        assertTrue(position(fullRows, "09-12-2026") < fullRows.indexOf(headings.get(2)));
        assertTrue(position(fullRows, "12-12-2026") < position(fullRows, "11-01-2027"));
        assertTrue(position(fullRows, "11-01-2027") < fullRows.indexOf(headings.get(3)));
        assertEquals(1, fullRows.stream().filter(row -> row.endsWith("\n11-01-2027")).count());
        assertTrue(fullRows.stream().anyMatch(row -> row.endsWith("\n" + no)));
        assertTrue(fullRows.stream().anyMatch(row -> row.endsWith("\n" + none)));
        assertTrue(fullRows.stream().noneMatch(row -> row.contains("1234") || row.contains("555")
                || row.contains("2026-12-10") || row.contains("10-12-2026")));
        assertTrue(partialRows.stream().anyMatch(row -> row.endsWith("\nSynthetic reason 2027-01-11")));
        assertTrue(cards.getChildAt(0).findViewById(R.id.textview_edit).performClick());
        assertEquals("selected", history.lastLaunch.getStringExtra(PrEPVisitActivity.VISIT_ID));
        assertEquals("submission-selected", history.lastLaunch.getStringExtra(PrEPVisitActivity.SUBMISSION_ID));
    }

    @Test
    @Config(qualifiers = "en")
    public void opensActualSavedCheckboxesAndKeepsAnEditedSubmissionSeparate() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        AllSharedPreferences preferences = new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(app));
        preferences.saveLanguagePreference("en");
        JSONArray fields = PrEPHistoryAnswers.forms(app).get("prep_other_services");
        JSONArray returned = new JSONArray();
        for (int i = 0; i < fields.length(); i++) {
            JSONObject field = fields.getJSONObject(i);
            if ("condoms_given".equals(field.optString("key"))) {
                returned.put(field.put("value", "no"));
            } else if ("services_and_referral".equals(field.optString("key"))) {
                field.put("value", "none");
                JSONArray options = field.getJSONArray("options");
                for (int option = 0; option < options.length(); option++) {
                    JSONObject choice = options.getJSONObject(option);
                    choice.put("value", "none".equals(choice.optString("key")));
                }
                returned.put(field);
            }
        }
        JSONObject form = new JSONObject().put("encounter_type", "PrEP Other Services")
                .put("metadata", new JSONObject().put("encounter_location", "synthetic"))
                .put("step1", new JSONObject().put("fields", returned));
        org.smartregister.clientandeventmodel.Event encoded = KvpJsonFormUtils.processVisitJsonForm(
                preferences, CLIENT, PrEP_FOLLOWUP_VISIT, Map.of("prep_other_services", form.toString()), "ec_prep_followup");
        assertNotNull(encoded);
        Visit original = seed("selected", VISIT_TIME, observation("condoms_given", "yes"),
                observation("services_and_referral", "other"),
                observation("services_and_referral_other", "Stale previous answer"));
        JSONObject written = new JSONObject(new com.google.gson.Gson().toJson(encoded))
                .put("formSubmissionId", "submission-edited").put("details", new JSONObject()
                        .put("prep_other_services_rule", "condoms").put("kituoniPrepAppointmentOwner", "legacy_supply"));
        written.getJSONArray("obs").put(new JSONObject().put("formSubmissionField", "next_visit_date")
                .put("fieldCode", "next_visit_date").put("values", new JSONArray().put("2027-01-12")));
        original.setJson(written.toString());
        original.setFormSubmissionId("submission-edited");
        when(visits.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)).thenReturn(List.of(original));

        PrEPPreferenceHistoryTest.HistoryActivity history = openHistory();
        LinearLayout cards = history.renderView(history.loaded)
                .findViewById(org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails);
        List<String> rows = details(cards.getChildAt(0));
        assertEquals(written.getJSONArray("obs").toString(), List.of("PrEP Other Services", "Was the client given condoms?\nNo",
                "Referrals provided\nNone", "Next visit date\n12-01-2027"), rows);
        assertTrue(cards.getChildAt(0).findViewById(R.id.textview_edit).performClick());
        assertEquals("submission-edited", history.lastLaunch.getStringExtra(PrEPVisitActivity.SUBMISSION_ID));
    }

    @Test
    public void reopensSameDayLegacyServiceAnswersInTheAppLanguageWithoutWriting() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        Visit earlier = seed("same-day-earlier", VISIT_TIME.minusMinutes(10),
                observation("cervical_cancer_screening", "screened"));
        Visit later = seed("same-day-later", VISIT_TIME,
                observation("cervical_cancer_screening", "not_provided"),
                observation("vmcc_provided", "not_provided"),
                observation("client_status", "new_visit"),
                observation("other_kvp_category", "most-at-risk_women_(whr)"),
                observation("other_services_referrals_provided", "legal_services")
                        .withValues(new ArrayList<>(List.of("legal_services", "psychosocial"))),
                observation("other_other_services_referrals_provided", "negative, some_key-vAGYW"));
        String earlierEvent = earlier.getJson();
        String laterEvent = later.getJson();
        when(visits.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)).thenReturn(List.of(earlier, later));

        for (String appLanguage : List.of("en", "sw")) {
            boolean swahili = "sw".equals(appLanguage);
            RuntimeEnvironment.setQualifiers(swahili ? "en" : "sw");
            new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(app))
                    .saveLanguagePreference(appLanguage);
            PrEPPreferenceHistoryTest.HistoryActivity history = openHistory();
            LinearLayout cards = history.renderView(history.loaded)
                    .findViewById(org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails);
            List<String> selected = details(cards.getChildAt(0));
            List<String> adjacent = details(cards.getChildAt(1));
            assertTrue(selected.toString(), selected.contains(swahili
                    ? "Uchunguzi wa Saratani ya shingo ya kizazi\nHaijatolewa" : "Cervical cancer screening\nNot provided"));
            assertTrue(adjacent.toString(), adjacent.contains(swahili
                    ? "Uchunguzi wa Saratani ya shingo ya kizazi\nAmechunguzwa" : "Cervical cancer screening\nScreened"));
            assertTrue(selected.toString(), selected.contains(swahili ? "Huduma ya tohara\nHajapewa" : "VMMC service\nNot provided"));
            assertTrue(selected.toString(), selected.contains(swahili ? "Aina ya hudhurio\nMpya" : "Visit Type\nNew"));
            assertTrue(selected.toString(), selected.stream().anyMatch(row -> row.endsWith("\nnegative, some_key-vAGYW")));
            assertTrue(selected.toString(), selected.contains(swahili
                    ? "Rufaa zilizotolewa\nHuduma za msaada wa kisheria\nAfya ya akili na msaada wa kisaikolojia"
                    : "Referrals\nLegal services\nPsychosocial"));
            assertTrue(selected.toString(), selected.stream().anyMatch(row -> row.endsWith(swahili
                    ? "\nWanawake walio katika hatari zaidi(WHR)" : "\nWomen at High Risk (WHR)")));
            assertEquals(earlierEvent, history.loaded.get(0).getJson());
            assertEquals(laterEvent, history.loaded.get(1).getJson());
            assertEquals("not_provided", history.loaded.get(1).getVisitDetails()
                    .get("cervical_cancer_screening").get(0).getDetails());
            assertTrue(cards.getChildAt(0).findViewById(R.id.textview_edit).performClick());
            assertEquals(later.getFormSubmissionId(), history.lastLaunch.getStringExtra(PrEPVisitActivity.SUBMISSION_ID));
        }
        assertEquals(earlierEvent, earlier.getJson());
        assertEquals(laterEvent, later.getJson());
    }

    @Test
    public void legacyChildCardUsesItsFieldCaptionsAndKeepsProviderText() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        Visit parent = seed("parent", VISIT_TIME, observation("visit_type", "new_client"));
        Visit child = seed("child", VISIT_TIME,
                observation("cervical_cancer_screening", "not_provided"),
                observation("visit_type", "visited_another_facility"),
                observation("other_prep_side_effects", "negative, custom-key"),
                observation("prep_status", "re_start"),
                observation("next_visit_date", "2027-01-11"));
        child.setParentVisitID(parent.getVisitId());
        child.setVisitDetails(VisitUtils.getVisitGroups(details.getVisits(child.getVisitId())));
        // The legacy card can have a date-only projection independently of the event timestamp.
        child.getVisitDetails().get("next_visit_date").get(0).setDetails("2027-01-11");
        when(visits.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)).thenReturn(List.of(parent));
        String original = child.getJson();
        for (String appLanguage : List.of("en", "sw")) {
            boolean swahili = "sw".equals(appLanguage);
            RuntimeEnvironment.setQualifiers(swahili ? "en" : "sw");
            new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(app))
                    .saveLanguagePreference(appLanguage);
            PrEPPreferenceHistoryTest.HistoryActivity history = openHistory();
            LinearLayout cards = history.renderView(List.of(parent, child))
                    .findViewById(org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails);
            List<String> rows = details(cards.getChildAt(0));
            assertTrue(rows.toString(), rows.stream().anyMatch(row -> row.endsWith(
                    swahili ? "\nHaijatolewa" : "\nNot provided")));
            assertTrue(rows.toString(), rows.stream().anyMatch(row -> row.endsWith(swahili
                    ? "\nAlitembelea kituo kingine (refill/outreach/transit)"
                    : "\nVisited a different facility (refill/outreach/transit)")));
            assertTrue(rows.toString(), rows.stream().anyMatch(row -> row.endsWith(
                    swahili ? "\nAmeanza tena" : "\nRe-start")));
            assertTrue(rows.toString(), rows.stream().anyMatch(row -> row.endsWith("\nnegative, custom-key")));
            assertTrue(rows.toString(), rows.stream().anyMatch(row -> row.endsWith("\n11-01-2027")));
            assertEquals(original, child.getJson());
            assertEquals("not_provided", child.getVisitDetails().get("cervical_cancer_screening").get(0).getDetails());
        }
    }

    private static int position(List<String> rows, String text) {
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).contains(text)) {
                return i;
            }
        }
        throw new AssertionError("Missing " + text + " in " + rows);
    }

    private void verifyHistory(String appLanguage, String androidLanguage, String visitTitle, String clinicDate,
                               String adjacentStatus, List<String> expectedRows) throws Exception {
        Application application = RuntimeEnvironment.getApplication();
        assertEquals(androidLanguage, application.getResources().getConfiguration().getLocales().get(0).getLanguage());
        new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(application))
                .saveLanguagePreference(appLanguage);

        Visit older = seed("older", VISIT_TIME.minusDays(7),
                observation(STATUS, "discontinued_quit"), observation("reasons_stopping_prep", "poor_adherence"));
        Visit selected = seed("selected", VISIT_TIME,
                observation(STATUS, "not_initiated"), observation("place", "facility"),
                observation("kidney_disease", "no_disease"), observation("tested_crcl", "no"),
                observation("acute_hiv", "no"), observation("tested_hcv", "yes"),
                observation("tested_hbv", "no"), observation("nephrotoxic_drugs", "no"),
                observation("hbv_results", "negative"), observation("hcv_results", "positive"));
        String selectedEvent = selected.getJson();
        when(visits.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)).thenReturn(List.of(selected, older));

        PrEPPreferenceHistoryTest.HistoryActivity history = openHistory();
        assertEquals(appLanguage, history.getResources().getConfiguration().getLocales().get(0).getLanguage());
        LinearLayout rows = history.renderView(history.loaded)
                .findViewById(org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails);
        assertEquals(2, rows.getChildCount());
        assertEquals("older", history.loaded.get(0).getVisitId());
        assertEquals("selected", history.loaded.get(1).getVisitId());

        View selectedRow = rows.getChildAt(0);
        View olderRow = rows.getChildAt(1);
        String header = title(selectedRow);
        List<String> rendered = details(selectedRow);
        List<String> olderDetails = details(olderRow);
        System.out.println("History " + appLanguage + "/" + androidLanguage + " " + header
                + " | " + String.join(" | ", rendered).replace("\n", " / "));
        System.out.println("Adjacent " + appLanguage + "/" + androidLanguage + " " + title(olderRow)
                + " | " + String.join(" | ", olderDetails).replace("\n", " / "));

        assertEquals(View.GONE, olderRow.findViewById(R.id.textview_edit).getVisibility());
        assertTrue(selectedRow.findViewById(R.id.textview_edit).performClick());
        Intent edit = history.lastLaunch;
        assertEquals(PrEPVisitActivity.class.getName(), edit.getComponent().getClassName());
        assertEquals(CLIENT, edit.getStringExtra(BASE_ENTITY_ID));
        assertEquals("selected", edit.getStringExtra(PrEPVisitActivity.VISIT_ID));
        assertEquals("submission-selected", edit.getStringExtra(PrEPVisitActivity.SUBMISSION_ID));
        assertEquals(PrEPVisitActivity.HISTORY_EDIT_REQUEST, history.lastRequest);
        assertEquals(VISIT_TIME.toDate(), history.loaded.get(1).getDate());
        assertEquals(VISIT_TIME.toDate(), selected.getDate());
        assertEquals(selectedEvent, selected.getJson());
        assertEquals("not_initiated", history.loaded.get(1).getVisitDetails().get(STATUS).get(0).getDetails());

        assertTrue(olderDetails.toString(), olderDetails.stream().anyMatch(row -> row.endsWith("\n" + adjacentStatus)));
        assertTrue(rendered.toString(), rendered.containsAll(expectedRows));
        String hcvResult = "sw".equals(appLanguage) ? "Majibu ya kipimo cha HCV\nChanya" : "HCV results\nPositive";
        assertTrue(rendered.toString(), rendered.contains(hcvResult));
        // This historical HCV result had no result-received flag. The conflicting HBV result is stale.
        assertFalse(rendered.toString(), rendered.stream().anyMatch(row -> row.contains("HBV results")
                || row.contains("Majibu ya kipimo cha HBV")));
        assertTrue(header, header.startsWith(visitTitle + " " + clinicDate));
        assertTrue(header, header.endsWith(" 00:15"));
    }

    private PrEPPreferenceHistoryTest.HistoryActivity openHistory() throws InterruptedException {
        PrEPPreferenceHistoryTest.HistoryActivity history =
                Robolectric.buildActivity(PrEPPreferenceHistoryTest.HistoryActivity.class).get();
        MemberObject member = new MemberObject();
        member.setBaseEntityId(CLIENT);
        PrEPMedicalHistoryActivity.startMe(history, member);
        history.initializePresenter();
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (history.loaded == null && System.nanoTime() < deadline) {
            idleMainLooper();
            Thread.sleep(10);
        }
        assertNotNull("History presenter returned no visits", history.loaded);
        return history;
    }

    private Visit seed(String id, DateTime time, Obs... observations) throws JSONException {
        Event event = new Event().withBaseEntityId(CLIENT).withFormSubmissionId("submission-" + id)
                .withEventType(PrEP_FOLLOWUP_VISIT).withEventDate(time);
        for (Obs observation : observations) {
            event.addObs(observation);
        }
        Visit visit = NCUtils.eventToVisit(event);
        visit.setVisitId(id);
        List<VisitDetail> stored = new ArrayList<>();
        for (List<VisitDetail> group : visit.getVisitDetails().values()) {
            for (VisitDetail detail : group) {
                detail.setVisitId(id);
                stored.add(detail);
            }
        }
        visit.setVisitDetails(null);
        when(details.getVisits(id)).thenReturn(stored);
        return visit;
    }

    private static Obs observation(String field, String code) {
        return new Obs().withFormSubmissionField(field).withFieldCode(field).withFieldType("concept")
                .withFieldDataType("text").withValues(new ArrayList<>(List.of(code)))
                .withHumanReadableValues(new ArrayList<>());
    }

    private static String title(View row) {
        return ((TextView) row.findViewById(R.id.title)).getText().toString();
    }

    private static List<String> details(View row) {
        LinearLayout layout = row.findViewById(R.id.visit_details_layout);
        List<String> rendered = new ArrayList<>();
        for (int index = 0; index < layout.getChildCount(); index++) {
            TextView detail = (TextView) layout.getChildAt(index);
            if (detail.getVisibility() == View.VISIBLE && detail.length() != 0) {
                rendered.add(detail.getText().toString().trim());
            }
        }
        return rendered;
    }

    private static void setLibrary(Class<?> type, Object instance) throws Exception {
        Field field = type.getDeclaredField("instance");
        field.setAccessible(true);
        field.set(null, instance);
    }
}
