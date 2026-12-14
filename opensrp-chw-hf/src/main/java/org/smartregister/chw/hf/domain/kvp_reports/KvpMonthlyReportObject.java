package org.smartregister.chw.hf.domain.kvp_reports;

import android.content.Context;

import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.domain.ReportObject;
import org.smartregister.util.LangUtils;

import java.util.Date;

public class KvpMonthlyReportObject extends ReportObject {

    private final Context context;

    public KvpMonthlyReportObject(Date reportDate, Context context) {
        super(reportDate);
        this.context = context;
    }

    @Override
    public JSONObject getIndicatorData() throws JSONException {
        LocalDate month = new LocalDate(getReportDate().getTime()).withDayOfMonth(1);
        JSONObject tallies = KvpMonthlyReportTallies.read(context, month, LocalDate.now(DateTimeZone.UTC));
        tallies.put("language", LangUtils.getLanguage(context.getApplicationContext()));
        return tallies;
    }
}
