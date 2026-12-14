package org.smartregister.chw.hf.activity;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.preference.PreferenceManager;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.webkit.WebView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.widget.PopupMenu;
import androidx.core.view.MenuItemCompat;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.ErrorCollector;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.CoreLibrary;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.utils.Constants;
import org.smartregister.chw.hf.utils.ReportUtils;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.util.Cache;

import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28, shadows = MarpMonthlyReportLocaleTest.NoReportData.class)
public class MarpMonthlyReportLocaleTest {
    @Rule public final ErrorCollector captions = new ErrorCollector();
    private CoreLibrary previousCore;

    @Before
    public void setUpTypefaceCache() {
        previousCore = ReflectionHelpers.getStaticField(CoreLibrary.class, "instance");
        CoreLibrary core = mock(CoreLibrary.class);
        org.smartregister.Context context = mock(org.smartregister.Context.class);
        when(core.context()).thenReturn(context);
        doReturn(mock(Cache.class)).when(context).typefaceCache();
        ReflectionHelpers.setStaticField(CoreLibrary.class, "instance", core);
    }

    @After
    public void restoreCore() {
        ReflectionHelpers.setStaticField(CoreLibrary.class, "instance", previousCore);
    }

    @Test
    public void kiswahiliAppOnEnglishDevice() {
        checkMonthlyRoute("en", "sw", "Ripoti za MARP", "Tazama Ripoti za MARP",
                "MARP Reports");
    }

    @Test
    public void englishAppOnKiswahiliDevice() {
        checkMonthlyRoute("sw", "en", "MARP Reports", "View Reports For MARP",
                "Ripoti za MARP");
    }

    @Test
    public void missedAppointmentsUsesTheAppLanguageOnEntryAndRefresh() {
        selectLanguages("en", "sw");
        KvpReportsActivity list = openReportsList();
        list.onResumption();
        String kiswahiliListTitle = "Ripoti ya Wateja Waliokosa Miadi";
        String kiswahiliToolbarTitle = "Miadi Iliyokosekana";
        String englishTitle = "Missed Appointments Report";
        TextView listEntry = list.findViewById(R.id.missedap_report_title);
        assertEquals(kiswahiliListTitle, listEntry.getText().toString());
        assertTrue(list.findViewById(R.id.kvp_missedap_report).performClick());
        Intent viewer = shadowOf(list).getNextStartedActivity();
        assertReportIntent(viewer, Constants.ReportConstants.ReportPaths.KVP_MISSEDAP_REPORT_PATH,
                R.string.kvp_missed_appointments_toolbar_title);
        try (ActivityController<KvpReportsViewActivity> controller = openViewer(viewer)) {
            KvpReportsViewActivity activity = controller.get();
            assertEquals(kiswahiliToolbarTitle, activity.toolBarTextView.getText().toString());
            Menu menu = new PopupMenu(activity, activity.toolBarTextView).getMenu();
            activity.onCreateOptionsMenu(menu);
            activity.onPrepareOptionsMenu(menu);
            assertEquals("Chapa", menu.findItem(R.id.action_print).getTitle());
            assertRefreshLabel(menu, "Onyesha ripoti upya");

            selectLanguages("sw", "en");
            assertTrue(activity.onOptionsItemSelected(menu.findItem(R.id.action_refresh)));
            assertEquals(englishTitle, activity.toolBarTextView.getText().toString());
            assertEquals("renderMissedAppointments()", shadowOf(activity.webView).getLastEvaluatedJavascript());
            activity.onPrepareOptionsMenu(menu);
            assertEquals("Print", menu.findItem(R.id.action_print).getTitle());
            assertRefreshLabel(menu, "Refresh report");

            selectLanguages("en", "sw");
            assertTrue(activity.onOptionsItemSelected(menu.findItem(R.id.action_refresh)));
            assertEquals(kiswahiliToolbarTitle, activity.toolBarTextView.getText().toString());
            activity.onPrepareOptionsMenu(menu);
            assertRefreshLabel(menu, "Onyesha ripoti upya");
        }
        selectLanguages("sw", "en");
        list.onResumption();
        assertEquals(englishTitle, listEntry.getText().toString());
        try (ActivityController<KvpReportsViewActivity> reopened = openViewer(viewer)) {
            assertEquals(englishTitle, reopened.get().toolBarTextView.getText().toString());
        }
    }

    private void checkMonthlyRoute(String device, String app, String listTitle, String tileSubtitle,
                                   String deviceTitle) {
        selectLanguages(device, app);
        ReportsActivity reports = mountReports();
        View tile = reports.findViewById(R.id.kvp_reports);
        assertEquals(View.VISIBLE, tile.getVisibility());
        assertEquals(listTitle, ((TextView) tile.findViewById(R.id.textViewTitle_kvp)).getText().toString());
        assertEquals(tileSubtitle, ((TextView) tile.findViewById(R.id.textViewSubtitle_kvp)).getText().toString());

        View iconView = tile.findViewById(R.id.iv_kvp);
        assertTrue(iconView.isAttachedToWindow());
        AccessibilityNodeInfo icon = iconView.createAccessibilityNodeInfo();
        try {
            captions.checkThat("Reports icon accessibility description",
                    String.valueOf(icon.getContentDescription()), is(listTitle));
        } finally {
            icon.recycle();
        }

        KvpReportsActivity list = openReportsList(reports);
        TextView heading = list.findViewById(org.smartregister.chw.core.R.id.toolbar_title);
        assertEquals(listTitle, heading.getText().toString());
        assertTrue(list.findViewById(R.id.kvp_monthly_report).performClick());
        Intent viewer = shadowOf(list).getNextStartedActivity();
        assertReportIntent(viewer, Constants.ReportConstants.ReportPaths.KVP_REPORT_PATH, R.string.kvp_reports);

        RuntimeEnvironment.setQualifiers(device);
        try (ActivityController<KvpReportsViewActivity> controller = openViewer(viewer)) {
            KvpReportsViewActivity activity = controller.get();
            assertEquals(deviceTitle, activity.getString(R.string.kvp_reports));
            captions.checkThat("Actual monthly viewer title", activity.toolBarTextView.getText().toString(), is(listTitle));

            Menu menu = new PopupMenu(activity, activity.toolBarTextView).getMenu();
            activity.onCreateOptionsMenu(menu);
            MenuItem refresh = menu.findItem(R.id.action_refresh);
            CharSequence title = refresh.getTitle();
            CharSequence description = MenuItemCompat.getContentDescription(refresh);
            activity.onPrepareOptionsMenu(menu);
            assertEquals(title, refresh.getTitle());
            assertEquals(description, MenuItemCompat.getContentDescription(refresh));
        }
    }

    private static void assertRefreshLabel(Menu menu, String label) {
        MenuItem refresh = menu.findItem(R.id.action_refresh);
        assertEquals(label, refresh.getTitle());
        assertEquals(label, MenuItemCompat.getContentDescription(refresh));
    }

    private static void selectLanguages(String device, String app) {
        RuntimeEnvironment.setQualifiers(device);
        new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication()))
                .saveLanguagePreference(app);
    }

    private static ReportsActivity mountReports() {
        ActivityController<ReportsActivity> controller = Robolectric.buildActivity(ReportsActivity.class);
        ReportsActivity reports = controller.get();
        reports.setTheme(R.style.HFTheme_NoActionBar);
        reports.setContentView(R.layout.activity_reports);
        reports.setUpViews();
        controller.visible();
        return reports;
    }

    private static KvpReportsActivity openReportsList() {
        return openReportsList(mountReports());
    }

    private static KvpReportsActivity openReportsList(ReportsActivity reports) {
        assertTrue(reports.findViewById(R.id.kvp_reports).performClick());
        Intent intent = shadowOf(reports).getNextStartedActivity();
        assertNotNull(intent);
        assertEquals(KvpReportsActivity.class.getName(), intent.getComponent().getClassName());
        KvpReportsActivity list = Robolectric.buildActivity(KvpReportsActivity.class, intent).get();
        list.setTheme(R.style.HFTheme_NoActionBar);
        list.onCreation();
        return list;
    }

    private static void assertReportIntent(Intent viewer, String path, int title) {
        assertNotNull(viewer);
        assertEquals(KvpReportsViewActivity.class.getName(), viewer.getComponent().getClassName());
        assertEquals(path, viewer.getStringExtra(HfReportsViewActivity.ARG_REPORT_PATH));
        assertEquals(ReportUtils.getDefaultReportPeriod(), viewer.getStringExtra(HfReportsViewActivity.ARG_REPORT_DATE));
        assertEquals(Constants.ReportConstants.ReportTypes.KVP_REPORT,
                viewer.getStringExtra(HfReportsViewActivity.ARG_REPORT_TYPE));
        assertEquals(title, viewer.getIntExtra(HfReportsViewActivity.ARG_REPORT_TITLE, 0));
    }

    private static ActivityController<KvpReportsViewActivity> openViewer(Intent viewer) {
        ActivityController<KvpReportsViewActivity> controller = Robolectric.buildActivity(KvpReportsViewActivity.class, viewer);
        controller.get().setTheme(R.style.HFTheme_NoActionBar);
        return controller.create();
    }

    @Implements(ReportUtils.class)
    public static class NoReportData {
        // Exercise the viewer lifecycle and toolbar without loading clinical data.
        @Implementation
        protected static void loadReportView(String path, WebView webView, ProgressBar progress,
                                             Context context, String reportType) {
        }
    }
}
