package org.smartregister.chw.hf.resources;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.smartregister.chw.anc.domain.VisitDetail;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.utils.MarpVisitCategories;
import org.smartregister.chw.hf.utils.MarpVisitHistory;
import org.smartregister.util.JsonFormUtils;
import org.w3c.dom.Document;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;

public class MarpRiskGroupWordingTest {
    private static final Path MAIN = Paths.get("src", "main");

    @Test
    public void englishClientStatusUsesRegisterLabelsAndStableCodes() throws Exception {
        assertLabels("values", "Other MARP categories", "Please pick at least one", List.of(
                "People who use drugs through non-injecting routes", "People who inject drugs",
                "Men at High Risk (MHR)", "Women at High Risk (WHR)", "Adolescent girls and young women",
                "Discordant partner", "Long-distance truck drivers", "Fisherfolk", "Miners",
                "Other key and vulnerable populations", "None"));
    }

    @Test
    public void kiswahiliClientStatusUsesRegisterLabelsAndStableCodes() throws Exception {
        assertLabels("values-sw", "Makundi mengine yaliyo katika hatari ya kupata maambukizi ya VVU",
                "Tafadhali chagua angalau moja", List.of(
                        "Watumiaji wa dawa za kulevya kwa njia nyingine", "Wajidunga dawa za kulevya",
                        "Mwanaume aliye katika hatari zaidi (MHR)", "Wanawake walio katika hatari zaidi(WHR)",
                        "Msichana rika balehe na mwanamke kijana", "Mwenza mwenye majibu kinzani",
                        "Madereva wa masafa marefu", "Wavuvi", "Wachimba madini", "Makundi mengine hatarishi", "Hakuna"));
    }

    @Test
    public void rendersStoredWhrCodeAndLegacyCaptionsInTheSelectedLanguage() throws Exception {
        for (Locale locale : List.of(Locale.ENGLISH, new Locale("sw"))) {
            boolean swahili = "sw".equals(locale.getLanguage());
            Document strings = readStrings(swahili ? "values-sw" : "values");
            Context context = mock(Context.class);
            Resources resources = mock(Resources.class);
            String packageName = "org.smartregister.chw.hf";
            when(context.getPackageName()).thenReturn(packageName);
            when(context.getResources()).thenReturn(resources);
            when(context.createConfigurationContext(any(Configuration.class))).thenReturn(context);
            when(resources.getConfiguration()).thenReturn(mock(Configuration.class));
            for (String name : List.of("marp_other_client_category", "marp_whr_enrollment_option")) {
                int id = R.string.class.getField(name).getInt(null);
                when(resources.getIdentifier(name, "string", packageName)).thenReturn(id);
                when(context.getString(id)).thenReturn(string(strings, name));
            }
            JSONObject form = readClientStatus();
            MarpVisitHistory history = new MarpVisitHistory(context, locale,
                    name -> "kvp_client_status".equals(name) ? form : null);
            String label = swahili ? "Wanawake walio katika hatari zaidi(WHR)" : "Women at High Risk (WHR)";
            String question = string(strings, "marp_other_client_category");

            VisitDetail coded = new VisitDetail();
            String original = "{\"values\":[\"fsw\"]}";
            coded.setJsonDetails(original);
            coded.setHumanReadable("Most-at-risk women (WHR)");
            assertHistoryAnswer(history, question, label, coded);
            assertEquals(original, coded.getJsonDetails());

            for (String oldLabel : List.of("Most-at-risk women (WHR)", "Mwanamke aliye katika hatari zaidi (WHR)")) {
                VisitDetail legacy = new VisitDetail();
                legacy.setDetails(oldLabel);
                assertHistoryAnswer(history, question, label, legacy);
                assertEquals(oldLabel, legacy.getDetails());
            }
        }
    }

    @Test
    public void monthlyReportLabelsTheExistingWhrIndicatorGroup() throws Exception {
        String report = Files.readString(MAIN.resolve("assets/reports/kvp_reports/kvp-monthly-report.html"));
        assertTrue(report.contains("<th colspan=\"12\">Wanawake walio katika hatari zaidi(WHR)</th>"));
        assertTrue(report.contains("id=\"kvp-1-fsw-jumla-both-ME-KE\""));
    }

    private static void assertHistoryAnswer(MarpVisitHistory history, String question, String label, VisitDetail detail) {
        Map<String, List<String>> displayed = new LinkedHashMap<>();
        history.render(Map.of("other_kvp_category", List.of(detail)), displayed::put);
        assertEquals(Map.of(question, List.of(label)), displayed);
    }

    private static void assertLabels(String folder, String question, String required, List<String> labels) throws Exception {
        Context context = mock(Context.class);
        Document strings = readStrings(folder);
        for (String name : List.of(
                "marp_other_client_category", "marp_other_category_required", "marp_other_category_none",
                "marp_pwud_enrollment_option", "marp_pwid_enrollment_option", "marp_mhr_enrollment_option",
                "marp_whr_enrollment_option", "marp_agyw_option", "marp_discordant_partner_option",
                "kvp_long_distance_truck_drivers", "kvp_fisherfolk", "kvp_miners",
                "kvp_other_key_and_vulnerable_populations")) {
            when(context.getString(R.string.class.getField(name).getInt(null))).thenReturn(string(strings, name));
        }
        JSONObject form = readClientStatus();
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        JSONObject category = JsonFormUtils.getFieldJSONObject(fields, "other_kvp_category");
        assertEquals("other_kvp_category", category.getString("openmrs_entity_id"));
        assertEquals("none", category.getJSONArray("exclusive").getString(0));
        assertEquals(1, category.getJSONArray("exclusive").length());
        assertEquals(true, category.getJSONObject("v_required").getBoolean("value"));

        List<String> codes = List.of("pwud", "pwid", "msm", "fsw", "agyw", "serodiscordant_couple",
                "long_distance_truck_drivers", "fisherfolk", "miners", "other_key_and_vulnerable_populations", "none");
        Map<String, String> displayed = new LinkedHashMap<>();
        for (String sex : List.of("male", "female")) {
            JSONObject localized = new JSONObject(category.toString());
            MarpVisitCategories.configure(localized, context, "", sex, 24);
            assertEquals(question, localized.getString("label"));
            assertEquals(required, localized.getJSONObject("v_required").getString("err"));
            JSONArray options = localized.getJSONArray("options");
            for (int i = 0; i < options.length(); i++) {
                JSONObject option = options.getJSONObject(i);
                String code = option.getString("key");
                assertEquals(code, option.getString("openmrs_entity_id"));
                displayed.put(code, option.getString("text"));
            }
        }
        assertEquals(codes.size(), displayed.size());
        for (int i = 0; i < codes.size(); i++) {
            assertEquals(labels.get(i), displayed.get(codes.get(i)));
        }

        // Existing profile and history readers still resolve the stored codes.
        assertEquals("MHR", string(strings, "kvp_msm"));
        assertEquals("WHR", string(strings, "kvp_fsw"));
        assertEquals("AGYW", string(strings, "kvp_agyw"));
    }

    private static Document readStrings(String folder) throws Exception {
        return DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(MAIN.resolve("res").resolve(folder).resolve("strings.xml").toFile());
    }

    private static JSONObject readClientStatus() throws Exception {
        return new JSONObject(Files.readString(MAIN.resolve("assets/json.form/kvp_client_status.json"),
                StandardCharsets.UTF_8));
    }

    private static String string(Document strings, String name) throws Exception {
        return XPathFactory.newInstance().newXPath()
                .evaluate("/resources/string[@name='" + name + "']", strings);
    }
}
