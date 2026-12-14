package org.smartregister.chw.hf.activity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.view.Menu;
import android.view.MenuItem;

import androidx.core.view.MenuItemCompat;

import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.utils.Constants;
import org.smartregister.util.LangUtils;

import java.util.Locale;

import static org.smartregister.chw.hf.utils.Constants.ReportConstants.ReportPaths.KVP_MISSEDAP_REPORT_PATH;


public class KvpReportsViewActivity extends HfReportsViewActivity {
    public static void startMe(Activity activity, String reportPath, String reportDate) {
        Intent intent = new Intent(activity, KvpReportsViewActivity.class);
        intent.putExtra(ARG_REPORT_PATH, reportPath);
        intent.putExtra(ARG_REPORT_DATE, reportDate);
        intent.putExtra(ARG_REPORT_TITLE, KVP_MISSEDAP_REPORT_PATH.equals(reportPath)
                ? R.string.kvp_missed_appointments_toolbar_title : R.string.kvp_reports);
        intent.putExtra(ARG_REPORT_TYPE, Constants.ReportConstants.ReportTypes.KVP_REPORT);
        activity.startActivity(intent);
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        if (KVP_MISSEDAP_REPORT_PATH.equals(reportPath)) {
            Context localizedContext = reportLanguageContext();
            MenuItem refresh = menu.findItem(R.id.action_refresh);
            String refreshLabel = localizedContext.getString(R.string.kvp_missed_appointments_refresh);
            refresh.setTitle(refreshLabel);
            MenuItemCompat.setContentDescription(refresh, refreshLabel);
            menu.findItem(R.id.action_print).setTitle(localizedContext.getString(R.string.print_report));
        }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.action_refresh && KVP_MISSEDAP_REPORT_PATH.equals(reportPath)) {
            toolBarTextView.setText(resolveReportTitle(reportTitle));
            invalidateOptionsMenu();
            webView.evaluateJavascript("renderMissedAppointments()", null);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected String resolveReportTitle(int titleResId) {
        return reportLanguageContext().getString(titleResId);
    }

    private Context reportLanguageContext() {
        Configuration configuration = new Configuration(getResources().getConfiguration());
        configuration.setLocale(Locale.forLanguageTag(LangUtils.getLanguage(getApplicationContext())));
        return createConfigurationContext(configuration);
    }
}
