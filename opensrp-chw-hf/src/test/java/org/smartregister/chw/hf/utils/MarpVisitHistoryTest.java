package org.smartregister.chw.hf.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.app.Application;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.anc.domain.Visit;
import org.smartregister.chw.anc.domain.VisitDetail;
import org.smartregister.chw.anc.util.NCUtils;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.util.JsonFormUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class MarpVisitHistoryTest {
    @Test
    public void issue407ClientStatusBeforeHtsAndOnlyVisibleAnswers() throws Exception {
        var displayed = rows(Map.of("client_status", recorded("new_visit"), "hiv_status", recorded("negative"),
                "tested_hiv", recorded("yes"), "hiv_test_date", recorded("2027-06-15"),
                "enrolled_to_prep", recorded("false")), Locale.ROOT);
        assertEquals(List.of("15-06-2027"), displayed.get("Actual HIV test date"));
        assertFalse(displayed.toString(), displayed.toString().contains("enrolled in PrEP"));
        assertFalse(displayed.toString(), displayed.keySet().iterator().next().contains("HIV"));
        var sections = new java.util.ArrayList<Integer>();
        new MarpVisitHistory(RuntimeEnvironment.getApplication(), Locale.ROOT, MarpVisitHistoryTest::form)
                .render(Map.of("client_status", recorded("new_visit"), "hiv_status", recorded("negative"),
                        "tb_screening", recorded("not_presumptive")), sections::add, (key, values) -> { });
        assertEquals(List.of(org.smartregister.chw.hf.R.string.kvp_client_status,
                org.smartregister.chw.hf.R.string.kvp_hts, org.smartregister.chw.hf.R.string.kvp_tb_screening), sections);
    }

    @Test
    public void rendersFollowUpCtcEnrollmentInBothLanguages() throws Exception {
        Map<String, List<VisitDetail>> visit = Map.of("ctc_enrolled", recorded("no"),
                MarpHts.KITS_DISTRIBUTED, recorded("yes"));
        Map<String, List<String>> english = rows(visit, Locale.ENGLISH);
        Map<String, List<String>> swahili = rows(visit, new Locale("sw"));
        assertEquals(List.of("No"), english.get("Has the client been enrolled in CTC services?"));
        assertEquals(List.of("Hapana"), swahili.get("Je, mteja ameandikishwa katika huduma za CTC?"));
        assertEquals(List.of("Yes"), english.get("Received HIV Self-Testing (HIVST) Kit"));
        assertEquals(List.of("Ndiyo"), swahili.get("Amepewa kitepe cha JIPIME"));
    }

    @Test
    public void localizesBothWaitingAnswersFromAnEarlierCodedVisit() throws Exception {
        JSONArray fields = form("kvp_hepatitis").getJSONObject("step1").getJSONArray("fields");
        Event earlier = new Event();
        for (String key : List.of("hep_b_result_given", "hep_c_result_given")) {
            JSONObject question = JsonFormUtils.getFieldJSONObject(fields, key);
            question.getJSONArray("options").getJSONObject(1).put("text", "No,waiting result");
            JsonFormUtils.addObservation(earlier, question.put("value", "no"));
        }
        Map<String, List<VisitDetail>> visit = NCUtils.eventsObsToDetails(
                earlier.getObs(), "synthetic-earlier-visit", "synthetic-client");
        VisitDetail hbv = visit.get("hep_b_result_given").get(0);
        VisitDetail hcv = visit.get("hep_c_result_given").get(0);
        String originalHbv = hbv.getJsonDetails();
        String originalHcv = hcv.getJsonDetails();
        assertEquals("no", new JSONObject(originalHbv).getJSONArray("values").getString(0));
        assertEquals("no", new JSONObject(originalHcv).getJSONArray("values").getString(0));

        assertEquals(Map.of("HBV result returned?", List.of("No, waiting result"),
                "HCV result returned?", List.of("No, waiting result")), rows(visit, Locale.ENGLISH));
        assertEquals(Map.of("Majibu ya HBV yamerudi?", List.of("Hapana, anasubiri majibu"),
                "Majibu ya HCV yamerudi?", List.of("Hapana, anasubiri majibu")), rows(visit, new Locale("sw")));
        assertEquals(originalHbv, hbv.getJsonDetails());
        assertEquals(originalHcv, hcv.getJsonDetails());
    }

    @Test
    public void onlyAddsHistoryRowsForRecordedWaitingAnswers() throws Exception {
        assertEquals(Map.of("HBV result returned?", List.of("No, waiting result")),
                rows(Map.of("hep_b_result_given", flattened("no"), "hep_c_result_given", recorded("yes")),
                        Locale.ENGLISH));
        assertEquals(Map.of(), rows(Map.of("hep_b_testing", recorded("no")), Locale.ENGLISH));
    }

    @Test
    public void projectsNativeCodesInBothLanguagesWithoutUsingTheSavedDisplayLanguage() throws Exception {
        Map<String, List<VisitDetail>> visit = Map.ofEntries(
                Map.entry("other_services_provided", recorded("mental_health")),
                Map.entry("other_services_referrals_provided", recorded("psychosocial", "legal_service")),
                Map.entry("gbv_screening", recorded("sexual_violence", "physical_violence")),
                Map.entry("testing_site", recorded("community")),
                Map.entry("hiv_status", recorded("negative")),
                Map.entry("previous_hiv_testing_method", recorded("hiv_cv_test")),
                Map.entry("tested_hiv", recorded(true)),
                Map.entry("kits_distributed", recorded(false)),
                Map.entry(MarpPep.PREP_ENROLMENT, recorded(false)),
                Map.entry("sti_screening", recorded("negative")),
                Map.entry("tb_screening", recorded("not_presumptive")),
                Map.entry("vmcc_provided", recorded("not_provided")),
                Map.entry("condoms_given", recorded("yes")),
                Map.entry("type_of_issued_condoms", recorded("male_condoms", "female_condoms")),
                Map.entry("number_of_male_condoms_issued", recorded(0)),
                Map.entry("number_of_female_condoms_issued", recorded(12)));

        Map<String, List<String>> english = rows(visit, Locale.ROOT);
        assertEquals(List.of("Psychosocial", "Legal services"), english.get("Referrals"));
        assertEquals(List.of("Negative"), english.get("HIV testing results"));
        assertEquals(List.of("Not provided"), english.get("VMMC service"));
        assertEquals(List.of("No"), english.get("Received HIV Self-Testing (HIVST) Kit"));

        Map<String, List<String>> swahili = rows(visit, new Locale("sw"));
        assertEquals(List.of("Afya ya akili na msaada wa kisaikolojia"), swahili.get("Huduma nyingine zilizotolewa"));
        assertEquals(List.of("Afya ya akili na msaada wa kisaikolojia", "Huduma za msaada wa kisheria"),
                swahili.get("Rufaa zilizotolewa"));
        assertEquals(List.of("Ukatili wa kingono", "Ukatili wa kimwili"), swahili.get("Ukatili aliofanyiwa"));
        assertEquals(List.of("Jamii"), swahili.get("Mahali huduma ya upimaji ilipofanyika"));
        assertEquals(List.of("Hasi"), swahili.get("Majibu baada ya kupima VVU"));
        assertEquals(List.of("Kipimo cha kawaida cha VVU"), swahili.get("Njia ya kupima VVU"));
        assertEquals(List.of("Ndiyo"), swahili.get("Amepima maambukizi ya VVU"));
        assertEquals(List.of("Hapana"), swahili.get("Amepewa kitepe cha JIPIME"));
        assertFalse(swahili.containsKey("Je, mteja amesajiliwa kupata huduma za PrEP?"));
        assertEquals(List.of("Hana dalili"), swahili.get("Uchunguzi magonjwa ya ngono"));
        assertEquals(List.of("Hana dalili"), swahili.get("Uchunguzi wa kifua kikuu"));
        assertEquals(List.of("Hajapewa"), swahili.get("Huduma ya tohara"));
        assertEquals(List.of("Ndiyo"), swahili.get("Je, mteja amepewa kondomu?"));
        assertEquals(List.of("Kondomu za kiume", "Kondomu za kike"), swahili.get("Chagua aina ya kondomu zilizotolewa"));
        assertEquals(List.of("0"), swahili.get("Idadi ya kondomu za kiume zilizotolewa:"));
        assertEquals(List.of("12"), swahili.get("Idadi ya kondomu za kike zilizotolewa:"));
    }

    @Test
    public void localizesSavedCervicalScreeningWithoutChangingTheVmmcAnswerOrSavedBytes() throws Exception {
        JSONObject field = form("kvp_cervical_cancer_screening").getJSONObject("step1")
                .getJSONArray("fields").getJSONObject(0);
        Event event = new Event();
        JsonFormUtils.addObservation(event, field.put("value", "not_screened"));
        Map<String, List<VisitDetail>> visit = new LinkedHashMap<>(NCUtils.eventsObsToDetails(
                event.getObs(), "synthetic-cervical-screening", "synthetic-client"));
        visit.put("vmcc_provided", recorded("not_provided"));
        visit.put("client_status", recorded("new_visit"));
        VisitDetail cervical = visit.get("cervical_cancer_screening").get(0);
        String original = cervical.getJsonDetails();
        String eventBytes = new com.google.gson.Gson().toJson(event);
        assertEquals("not_provided", new JSONObject(original).getJSONArray("values").getString(0));
        for (String device : List.of("en", "sw")) {
            RuntimeEnvironment.setQualifiers(device);
            Map<String, List<String>> english = rows(visit, Locale.ROOT);
            Map<String, List<String>> swahili = rows(visit, new Locale("sw"));
            assertEquals(List.of("Not provided"), english.get("Cervical cancer screening"));
            assertEquals(List.of("Haijatolewa"), swahili.get("Uchunguzi wa Saratani ya shingo ya kizazi"));
            assertEquals(List.of("Hajapewa"), swahili.get("Huduma ya tohara"));
            assertEquals(List.of("New"), english.get("Visit Type"));
            assertEquals(List.of("Mpya"), swahili.get("Aina ya hudhurio"));
        }
        assertEquals(original, cervical.getJsonDetails());
        assertEquals(eventBytes, new com.google.gson.Gson().toJson(event));
    }

    @Test
    public void recognizesHistoricalLabelsAndKeepsMissingAnswersAndFreeTextDistinct() throws Exception {
        Map<String, List<VisitDetail>> visit = Map.of(
                "testing_site", flattened("Health Facility"),
                "previous_hiv_testing_method", flattened("HIV conventional test"),
                "hiv_status", flattened("Negative"),
                "tb_screening", flattened("Not presumptive"),
                "vmcc_provided", flattened("Not provided"),
                "tested_hiv", recorded(),
                "other_previous_hiv_testing_method", recorded("  Provider note, negative  "),
                "other_services_referrals_provided", flattened("psychosocial, legal_services"),
                "ctc_number", recorded("00-00-0000-000001"));

        Map<String, List<String>> swahili = rows(visit, new Locale("sw"));
        assertEquals(List.of("Kituoni"), swahili.get("Mahali huduma ya upimaji ilipofanyika"));
        assertEquals(List.of("Kipimo cha kawaida cha VVU"), swahili.get("Njia ya kupima VVU"));
        assertEquals(List.of("Hasi"), swahili.get("Majibu baada ya kupima VVU"));
        assertEquals(List.of("Hana dalili"), swahili.get("Uchunguzi wa kifua kikuu"));
        assertEquals(List.of("Hajapewa"), swahili.get("Huduma ya tohara"));
        assertEquals(List.of("  Provider note, negative  "), swahili.get("Njia nyingine ya kupima VVU"));
        assertEquals(List.of("00-00-0000-000001"), swahili.get("Namba ya CTC (CTC ID #)"));
        assertEquals(List.of("Afya ya akili na msaada wa kisaikolojia", "Huduma za msaada wa kisheria"),
                swahili.get("Rufaa zilizotolewa"));
        assertFalse(swahili.containsKey("Amepima maambukizi ya VVU"));
        assertFalse(swahili.containsKey("Amepewa kitepe cha JIPIME"));
        assertEquals(List.of("Facility"), rows(visit, Locale.ROOT).get("HIV Testing Site"));
    }

    @Test
    public void displaysStoredKiswahiliLabelsInEnglishWhenTheSelectedLocaleChanges() {
        Map<String, List<VisitDetail>> visit = Map.of(
                "hiv_status", flattened("Hasi"),
                "tested_hiv", flattened("Hapana"),
                "gbv_screening", flattened("Ukatili wa kingono"),
                "vmcc_provided", flattened("Hajapewa"));

        Map<String, List<String>> english = rows(visit, Locale.ROOT);
        assertEquals(List.of("Negative"), english.get("HIV testing results"));
        assertEquals(List.of("No"), english.get("Has the client tested for HIV"));
        assertEquals(List.of("Sexual violence"), english.get("GBV Case Reported"));
        assertEquals(List.of("Not provided"), english.get("VMMC service"));
    }

    @Test
    public void reopeningTheSameBiomedicalVisitUsesFormCaptionsForVisitTypeKeysAndConceptIds() throws Exception {
        JSONArray options = form("kvp_client_status").getJSONObject("step1").getJSONArray("fields")
                .getJSONObject(0).getJSONArray("options");
        Map<String, List<String>> expected = Map.of(
                "new_client", List.of("New", "Mpya"),
                "transfer_in", List.of("Transfer in", "Amehamia"),
                "return", List.of("Return", "Marudio"));
        for (int index = 0; index < options.length(); index++) {
            JSONObject option = options.getJSONObject(index);
            String key = option.getString("key");
            for (String savedValue : List.of(key, option.getString("openmrs_entity_id"))) {
                Visit saved = new Visit();
                saved.setVisitDetails(Map.of("client_status", recorded(savedValue)));
                String original = saved.getVisitDetails().get("client_status").get(0).getJsonDetails();
                List<String> captions = expected.get(key);
                for (String android : List.of("en", "sw")) {
                    RuntimeEnvironment.setQualifiers(android);
                    assertEquals(List.of(captions.get(0)), rows(saved.getVisitDetails(), Locale.ROOT).get("Visit Type"));
                    assertEquals(List.of(captions.get(1)),
                            rows(saved.getVisitDetails(), new Locale("sw")).get("Aina ya hudhurio"));
                }
                assertEquals(original, saved.getVisitDetails().get("client_status").get(0).getJsonDetails());
            }
        }
    }

    private static Map<String, List<String>> rows(Map<String, List<VisitDetail>> details, Locale locale) {
        Map<String, List<String>> rows = new LinkedHashMap<>();
        new MarpVisitHistory(RuntimeEnvironment.getApplication(), locale, MarpVisitHistoryTest::form).render(details, rows::put);
        return rows;
    }

    private static JSONObject form(String name) {
        Path assets = Path.of("src/main/assets/json.form");
        if (!Files.exists(assets)) {
            assets = Path.of("opensrp-chw-hf", assets.toString());
        }
        try {
            return new JSONObject(Files.readString(assets.resolve(name + ".json")));
        } catch (IOException | JSONException e) {
            throw new AssertionError(e);
        }
    }

    private static List<VisitDetail> recorded(Object... values) throws Exception {
        VisitDetail row = new VisitDetail();
        row.setHumanReadable("Stale English label");
        row.setJsonDetails(new JSONObject().put("values", new JSONArray(List.of(values))).toString());
        return List.of(row);
    }

    private static List<VisitDetail> flattened(String value) {
        VisitDetail row = new VisitDetail();
        row.setDetails(value);
        return List.of(row);
    }
}
