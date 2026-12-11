package org.smartregister.chw.hf.domain.kvp_reports;

import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.domain.ReportObject;

import java.util.Date;
import java.util.Map;

public class KvpMonthlyReportObject extends ReportObject {


    private final String[] kvpQuestionsGroups = new String[]{"1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13", "14-a",
            "14-b-i", "14-b-ii", "14-b-iii", "14-b-iv", "14-b-v", "14-b-vi",
            "15", "16-a","16-b","16-c","16-d", "18", "19", "20", "21", "22", "23",
            "17"
    };
    private final String[] kvpAgeGroups = new String[]{
            "<10", "10-14", "15-19", "20-24", "25-29", "30-34", "35-39", "40-44", "45-49", ">50"
    };
    private final String[] kvpGroups = new String[]{
            "pwid", "pwud", "fsw", "msm", "agyw", "mobile_population", "serodiscordant_couple", "other_vulnerable_population"
    };
    private final String[] kvpGenderGroups = new String[]{
            "ME", "KE"
    };

    public KvpMonthlyReportObject(Date reportDate) {
        super(reportDate);
    }

    @Override
    public JSONObject getIndicatorData() throws JSONException {
        Map<String, Integer> tallies = KvpMonthlyReportTallies.read(getReportDate());
        JSONObject jsonObject = new JSONObject();
        for (String question : kvpQuestionsGroups) {
            int questionTotal = 0;
            for (String group : kvpGroups) {
                int groupTotal = 0;
                for (String age : kvpAgeGroups) {
                    for (String gender : kvpGenderGroups) {
                        String code = "kvp-" + question + "-" + age + "-" + group + "-" + gender;
                        int value = tallies.getOrDefault(code, 0);
                        jsonObject.put(code, value);
                        groupTotal += value;
                    }
                }
                jsonObject.put("kvp-" + question + "-" + group + "-jumla-both-ME-KE", groupTotal);
                questionTotal += groupTotal;
            }
            jsonObject.put("kvp-" + question + "-jumla-kuu", questionTotal);
        }
        return jsonObject;
    }
}
