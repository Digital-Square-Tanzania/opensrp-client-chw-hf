package org.smartregister.chw.hf.domain.kvp_reports;

import android.content.Context;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.dao.ReportDao;
import org.smartregister.chw.hf.domain.ReportObject;
import org.smartregister.util.LangUtils;

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

public class KvpMissedApReportObject extends ReportObject {

    private final Context context;

    public KvpMissedApReportObject(Date reportDate, Context context) {
        super(reportDate);
        this.context = context;
    }

    @Override
    public JSONObject getIndicatorData() throws JSONException {
        return displayData(ReportDao.getKvpMissedAp(getReportDate()), context);
    }

    static JSONObject displayData(List<Map<String, String>> clients, Context context) throws JSONException {
        Locale locale = "sw".equals(LangUtils.getLanguage(context)) ? new Locale("sw") : Locale.ROOT;
        ResourceBundle captions = ResourceBundle.getBundle("kvp_missed_appointments", locale);
        JSONArray dataArray = new JSONArray();
        int number = 0;
        for (Map<String, String> client : clients) {
            JSONObject row = new JSONObject();
            row.put("id", ++number);
            row.put("names", getKvpClientDetails(client, "names"));
            row.put("uic_id", getKvpClientDetails(client, "uic_id"));
            String sex = getKvpClientDetails(client, "gender");
            String code = sex.toLowerCase(Locale.ROOT);
            row.put("gender", captions.containsKey(code) ? captions.getString(code) : sex);
            row.put("age", getKvpClientDetails(client, "age"));
            row.put("last_visit_date", getKvpClientDetails(client, "last_visit_date"));
            row.put("most_recent_appointment_date", getKvpClientDetails(client, "most_recent_appointment_date"));
            row.put("days_dispenses_last_visit", getKvpClientDetails(client, "days_dispenses_last_visit"));
            dataArray.put(row);
        }

        JSONObject resultJsonObject = new JSONObject();
        resultJsonObject.put("reportData", dataArray);

        return resultJsonObject;
    }

    private static String getKvpClientDetails(Map<String, String> client, String key) {
        String details = client.get(key);
        if (StringUtils.isNotBlank(details)) {
            return details;
        }
        return "-";
    }

}
