package org.smartregister.chw.hf.domain.kvp_reports;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.util.LangUtils;

import java.util.List;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class KvpMissedApReportDisplayTest {
    @Test
    public void rendersStoredSexUsingTheAppLanguageAndLeavesReportSourceRowsIntact() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        List<Map<String, String>> saved = List.of(
                Map.of("gender", "Male", "names", "Synthetic name", "last_visit_date", "11-01-2027"),
                Map.of("gender", "Female"), Map.of("gender", " "), Map.of());
        for (String language : List.of("sw", "en")) {
            boolean swahili = "sw".equals(language);
            RuntimeEnvironment.setQualifiers(swahili ? "en" : "sw");
            LangUtils.saveLanguage(context, language);
            JSONObject report = KvpMissedApReportObject.displayData(saved, context);
            assertEquals(language, report.getString("report_language"));
            assertEquals(swahili ? "Ripoti ya Wateja Waliokosa Miadi" : "Missed Appointments Report",
                    report.getString("report_title"));
            assertEquals(swahili ? "Jinsia" : "Sex", report.getString("sex"));
            JSONArray rows = report.getJSONArray("reportData");
            assertEquals(swahili ? "Me" : "Male", rows.getJSONObject(0).getString("gender"));
            assertEquals(swahili ? "Ke" : "Female", rows.getJSONObject(1).getString("gender"));
            assertEquals("-", rows.getJSONObject(2).getString("gender"));
            assertEquals("-", rows.getJSONObject(3).getString("gender"));
            assertEquals("Synthetic name", rows.getJSONObject(0).getString("names"));
            assertEquals("11-01-2027", rows.getJSONObject(0).getString("last_visit_date"));
            assertEquals("Male", saved.get(0).get("gender"));
            assertEquals("Female", saved.get(1).get("gender"));
        }
    }
}
