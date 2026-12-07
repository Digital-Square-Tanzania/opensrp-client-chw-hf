package org.smartregister.chw.hf.activity;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;

import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.utils.Constants;
import org.smartregister.util.LangUtils;

import java.util.Locale;


public class KvpReportsViewActivity extends HfReportsViewActivity {
    public static void startMe(Activity activity, String reportPath, String reportDate) {
        Intent intent = new Intent(activity, KvpReportsViewActivity.class);
        intent.putExtra(ARG_REPORT_PATH, reportPath);
        intent.putExtra(ARG_REPORT_DATE, reportDate);
        intent.putExtra(ARG_REPORT_TITLE, reportPath.contains("missed") ? R.string.kvp_prep_missap_reports_subtitle : R.string.kvp_reports_subtitle);
        intent.putExtra(ARG_REPORT_TYPE, Constants.ReportConstants.ReportTypes.KVP_REPORT);
        activity.startActivity(intent);
    }

    @Override
    protected String resolveReportTitle(int titleResId) {
        if (titleResId != R.string.kvp_reports_subtitle) {
            return super.resolveReportTitle(titleResId);
        }

        Configuration configuration = new Configuration(getResources().getConfiguration());
        configuration.setLocale(Locale.forLanguageTag(LangUtils.getLanguage(getApplicationContext())));
        return createConfigurationContext(configuration).getString(titleResId);
    }
}
