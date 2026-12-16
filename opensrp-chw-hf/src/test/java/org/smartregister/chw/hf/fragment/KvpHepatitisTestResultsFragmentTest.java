package org.smartregister.chw.hf.fragment;

import static android.app.Activity.RESULT_OK;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;
import static org.smartregister.chw.pmtct.util.DBConstants.KEY.FORM_SUBMISSION_ID;

import android.app.Application;
import android.content.Intent;
import android.database.MatrixCursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.RadioButton;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.vijay.jsonwizard.NativeFormLibrary;
import com.vijay.jsonwizard.constants.JsonFormConstants;
import com.vijay.jsonwizard.fragments.JsonFormFragment;
import com.vijay.jsonwizard.utils.FormUtils;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.fakes.RoboMenuItem;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowSystemClock;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.Context;
import org.smartregister.CoreLibrary;
import org.smartregister.chw.core.utils.CoreConstants;
import org.smartregister.family.domain.FamilyMetadata;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult;
import org.smartregister.chw.hf.activity.KvpTestResultsViewActivity;
import org.smartregister.chw.hf.dao.PrepCreatinineResults;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.hf.model.KvpHepatitisTestResultsFragmentModel;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.R;
import org.smartregister.chw.kvp.provider.TestResultsViewProvider;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.DBConstants;
import org.smartregister.client.utils.contract.ClientFormContract;
import org.smartregister.commonregistry.CommonPersonObject;
import org.smartregister.commonregistry.CommonPersonObjectClient;
import org.smartregister.commonregistry.CommonRepository;
import org.smartregister.family.FamilyLibrary;
import org.smartregister.family.activity.FamilyWizardFormActivity;
import org.smartregister.repository.Repository;
import org.smartregister.util.JsonFormUtils;
import org.smartregister.view.activity.MultiLanguageActivity;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.time.Duration;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class KvpHepatitisTestResultsFragmentTest {
    private static final String CLIENT_ID = "synthetic-client";
    private static final String TABLE = "synthetic-hepatitis-results";
    private static final String LATE_EAT_WALL_TIME = "2026-12-01T21:21:29.626Z";
    private static final String LOCAL_HEPATITIS_REVISION = "prep-local-specimen:synthetic-revision";

    @Test
    public void reopensInSelectedAppLanguageOnEnglishDevice() {
        assertReopensInSelectedAppLanguage("en");
    }

    @Test
    public void reopensInSelectedAppLanguageOnKiswahiliDevice() {
        assertReopensInSelectedAppLanguage("sw");
    }

    private void assertReopensInSelectedAppLanguage(String device) {
        RuntimeEnvironment.setQualifiers(device);
        selectLanguage("sw");
        assertKnownLabels("Homa ya Ini B", "Hasi", "Homa ya Ini C", "Chanya", "Hakiki", "Andika majibu");
        selectLanguage("en");
        assertKnownLabels("Hepatitis B", "Negative", "Hepatitis C", "Positive", "EDIT", "Record Results");
        selectLanguage(null);
        assertKnownLabels("Hepatitis B", "Negative", "Hepatitis C", "Positive", "EDIT", "Record Results");
        selectLanguage("unsupported");
        assertKnownLabels("Hepatitis B", "Negative", "Hepatitis C", "Positive", "EDIT", "Record Results");
    }

    private void assertKnownLabels(String hbv, String negative, String hcv, String positive, String edit, String record) {
        try (Fixture fixture = new Fixture(false)) {
            fixture.bind("pending-hcv", "hep_c", null, 0);
            assertEquals(record, fixture.row.recordTestResults.getText().toString());
            fixture.bind("hbv", "hep_b", "negative", 0);
            String hbvRow = fixture.row.testType.getText() + " / " + fixture.row.testResult.getText();
            assertEquals(edit, fixture.row.recordTestResults.getText().toString());
            assertEquals(edit, fixture.row.recordTestResults.createAccessibilityNodeInfo().getText().toString());
            assertTrue(fixture.row.recordTestResults.isClickable());
            fixture.bind("hcv", "hep_c", "PoSiTiVe", 0);
            String hcvRow = fixture.row.testType.getText() + " / " + fixture.row.testResult.getText();
            assertEquals(hbv + " / " + negative + ", " + hcv + " / " + positive,
                    hbvRow + ", " + hcvRow);
            fixture.bind("pending-hbv", "hep_b", null, 0);
            assertEquals(record, fixture.row.recordTestResults.getText().toString());
            assertEquals(record, fixture.row.recordTestResults.createAccessibilityNodeInfo().getText().toString());
            assertEquals("", fixture.row.testResult.getText().toString());
        }
    }

    @Test
    public void reusesRowWithOriginalClientAndCorrectEditOrRecordAction() throws Exception {
        RuntimeEnvironment.setQualifiers("sw");
        selectLanguage("sw");
        try (Fixture fixture = new Fixture(false)) {
            Map<String, String> edited = fixture.bind("edit-hbv", "hep_b", "negative", 0);
            assertEquals(View.VISIBLE, fixture.row.testResultsWrapper.getVisibility());
            assertEquals(View.VISIBLE, fixture.row.dueWrapper.getVisibility());
            assertEquals(new SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(new Date()),
                    fixture.row.testDate.getText().toString());
            assertSame(edited, fixture.click(true, "b", null).getColumnmaps());

            Map<String, String> pending = fixture.bind("record-hcv", "hep_c", null, 0);
            assertEquals("Homa ya Ini C", fixture.row.testType.getText().toString());
            assertEquals("", fixture.row.testResult.getText().toString());
            assertEquals(View.GONE, fixture.row.testResultsWrapper.getVisibility());
            assertEquals(View.VISIBLE, fixture.row.dueWrapper.getVisibility());
            assertEquals("Andika majibu", fixture.row.recordTestResults.getText().toString());
            assertSame(pending, fixture.click(false, "c", null).getColumnmaps());

            fixture.bind("blank", "hep_b", "  ", 45);
            assertEquals("", fixture.row.testResult.getText().toString());
            assertEquals(View.GONE, fixture.row.testResultsWrapper.getVisibility());
            assertEquals(View.VISIBLE, fixture.row.dueWrapper.getVisibility());

            fixture.bind("old", "legacy-type", "indeterminate", 45);
            assertEquals("legacy-type", fixture.row.testType.getText().toString());
            assertEquals("indeterminate", fixture.row.testResult.getText().toString());
            assertEquals(View.VISIBLE, fixture.row.testResultsWrapper.getVisibility());
            assertEquals(View.GONE, fixture.row.dueWrapper.getVisibility());
        }
    }

    @Test
    public void invalidDateKeepsTheCurrentResultWithoutAPreviousClickTarget() {
        selectLanguage("en");
        try (Fixture fixture = new Fixture(false)) {
            fixture.bind("valid-hbv", "hep_b", "negative", 0);
            fixture.bind("bad-date", "hep_c", "positive", "invalid-date");
            assertNull(fixture.row.recordTestResults.getTag());
            assertEquals("Hepatitis C", fixture.row.testType.getText().toString());
            assertEquals("Positive", fixture.row.testResult.getText().toString());
            assertCollectionDate(fixture, null);
            assertEquals(View.VISIBLE, fixture.row.testResultsWrapper.getVisibility());
            assertEquals(View.GONE, fixture.row.dueWrapper.getVisibility());
        }
    }

    @Test
    public void prepRowsFollowTheAppLanguageAndFitANarrowScreen() {
        RuntimeEnvironment.setQualifiers("en");
        selectLanguage("sw");
        try (Fixture fixture = new Fixture(true)) {
            fixture.bind("prep-hbv", "hep_b", "negative", 0);
            assertEquals("Homa ya Ini B", fixture.row.testType.getText().toString());
            assertEquals("Hasi", fixture.row.testResult.getText().toString());
            assertEquals("Hakiki", fixture.row.recordTestResults.getText().toString());

            fixture.bind("prep-hcv", PrepTestResults.HCV, null, null, "1", "registration");
            assertEquals("Homa ya Ini C", fixture.row.testType.getText().toString());
            assertEquals("Inasubiri majibu", fixture.row.testResult.getText().toString());
            assertEquals("Andika majibu", fixture.row.recordTestResults.getText().toString());
            assertStackedRow(fixture.row);
        }
    }

    private static void assertStackedRow(TestResultsViewProvider.RegisterViewHolder row) {
        View item = row.itemView;
        float density = item.getResources().getDisplayMetrics().density;
        int width = Math.round(320 * density);
        item.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        item.layout(0, 0, width, item.getMeasuredHeight());
        assertTrue(row.testResult.getWidth() >= width - Math.round(32 * density));
        assertTrue(row.dueWrapper.getTop() >= row.testResultsWrapper.getBottom());
        assertTrue(row.recordTestResults.getHeight() >= Math.round(48 * density));
        for (TextView field : new TextView[]{row.testType, row.testDate, row.testResult}) {
            assertNull(field.getEllipsize());
            assertTrue(field.getMaxLines() != 1);
        }
    }

    @Test
    public void prepProfileShowsWaitingForResultWithTheExactRecordAction() {
        RuntimeEnvironment.setQualifiers("en");
        selectLanguage("en");
        try (Fixture fixture = new Fixture(true)) {
            for (String type : List.of(PrepTestResults.HBV, PrepTestResults.HCV)) {
                Map<String, String> selected = fixture.bind("dated-" + type, type, null,
                        "2026-12-01", "1", "documented-specimen");
                assertCollectionDate(fixture, "Collection date · 01-12-2026");
                assertEquals(View.VISIBLE, fixture.row.testResultsWrapper.getVisibility());
                assertEquals("Waiting for result", fixture.row.testResult.getText().toString());
                assertEquals(View.VISIBLE, fixture.row.dueWrapper.getVisibility());
                assertEquals("Record Results", fixture.row.recordTestResults.getText().toString());
                assertSame(selected, fixture.clickPrepRow().getColumnmaps());
            }
        }
    }

    @Test
    public void prepLocalSpecimenDoesNotShowItsVisitTimestampAsCollectionDate() {
        selectLanguage("en");
        TimeZone originalZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
        try {
            try (Fixture fixture = new Fixture(true)) {
                for (String type : List.of(PrepTestResults.HBV, PrepTestResults.HCV)) {
                    for (String result : new String[]{null, "positive"}) {
                        fixture.bind("screening-" + type, type, result, LATE_EAT_WALL_TIME,
                                "1", LOCAL_HEPATITIS_REVISION);
                        assertEquals(View.VISIBLE, fixture.row.itemView.findViewById(R.id.rlTestDateWrapper).getVisibility());
                        assertEquals("Date not recorded", fixture.row.testDate.getText().toString());
                    }
                }
            }
        } finally {
            TimeZone.setDefault(originalZone);
        }
    }

    @Test
    public void marpCombinedListHidesTheLocalVisitDateAndKeepsTheEditCutoff() {
        selectLanguage("en");
        inEastAfricaTime(() -> {
            try (Fixture fixture = new Fixture(true, true)) {
                Map<String, String> selected = fixture.bind("screening-hep_c", PrepTestResults.HCV, null,
                        LATE_EAT_WALL_TIME, "1", LOCAL_HEPATITIS_REVISION);
                assertCollectionDate(fixture, null);
                assertSame(selected, fixture.clickPrepRow().getColumnmaps());

                // KVP's edit predicate reads the JVM's Calendar clock. The stored wire time
                // advances one calendar day when parsed as an instant for this predicate.
                LocalDate today = new DateTime(Calendar.getInstance().getTimeInMillis()).toLocalDate();
                LocalDate collected = today.minusDays(30);
                String lateClock = "T21:21:29.626Z";
                fixture.bind("recent-hep_c", PrepTestResults.HCV, "negative",
                        collected + lateClock, "1", LOCAL_HEPATITIS_REVISION);
                assertCollectionDate(fixture, null);
                assertEquals(View.VISIBLE, fixture.row.testResultsWrapper.getVisibility());
                assertEquals(View.VISIBLE, fixture.row.dueWrapper.getVisibility());
                assertEquals("Edit", fixture.row.recordTestResults.getText().toString());

                fixture.bind("old-hep_c", PrepTestResults.HCV, "negative",
                        collected.minusDays(1) + lateClock, "1", LOCAL_HEPATITIS_REVISION);
                assertEquals(View.GONE, fixture.row.dueWrapper.getVisibility());
            }
        });
    }

    @Test
    public void ambiguousHepatitisRowsDifferFromDocumentedOffsetsAndDays() {
        selectLanguage("en");
        inEastAfricaTime(() -> {
            try (Fixture prep = new Fixture(true); Fixture legacy = new Fixture(false)) {
                prep.bind("projected-hep_b", PrepTestResults.HBV, null, LATE_EAT_WALL_TIME, "1", "registration");
                assertCollectionDate(prep, "Date not recorded");
                Map<String, String> linked = prep.bind("linked-hep_b", PrepTestResults.HBV, null,
                        LATE_EAT_WALL_TIME, KvpHepatitisTestResultsFragmentModel.LINKED_MARP_RESULT, "marp-registration");
                assertCollectionDate(prep, "Date not recorded");
                assertSame(linked, prep.clickPrepRow().getColumnmaps());
                prep.bind("linked-hep_c", PrepTestResults.HCV, null, "2026-12-02T01:00:00.000+05:00",
                        KvpHepatitisTestResultsFragmentModel.LINKED_MARP_RESULT, "marp-registration");
                assertCollectionDate(prep, "Collection date · 01-12-2026");
                prep.bind("offset-hep_c", PrepTestResults.HCV, null, "2026-12-01T21:21:29.626+0000",
                        "1", "offset-registration");
                assertCollectionDate(prep, "Collection date · 02-12-2026");
                prep.bind("date-only-hep_c", PrepTestResults.HCV, null, "2026-12-01", "1", "older-registration");
                assertCollectionDate(prep, "Collection date · 01-12-2026");

                legacy.bind("marp-hep_b", PrepTestResults.HBV, null, LATE_EAT_WALL_TIME);
                assertCollectionDate(legacy, null);
                legacy.bind("marp-hep_c", PrepTestResults.HCV, null, "2026-12-01T21:21:29.626+0000");
                assertEquals("02-12-2026", legacy.row.testDate.getText().toString());
                assertEquals(View.VISIBLE, legacy.row.dueWrapper.getVisibility());
            }
        });
    }

    @Test
    public void hepatitisDateVisibilityAndTextRebindOnEnglishAndroid() {
        assertHepatitisDateVisibility("en");
    }

    @Test
    public void hepatitisDateVisibilityAndTextRebindOnKiswahiliAndroid() {
        assertHepatitisDateVisibility("sw");
    }

    private void assertHepatitisDateVisibility(String androidLanguage) {
        RuntimeEnvironment.setQualifiers(androidLanguage);
        inEastAfricaTime(() -> {
            try (Fixture prep = new Fixture(true);
                 Fixture combined = new Fixture(true, true);
                 Fixture legacy = new Fixture(false)) {
                for (String language : new String[]{"en", "sw"}) {
                    selectLanguage(language);
                    String notRecorded = "sw".equals(language) ? "Tarehe haijarekodiwa" : "Date not recorded";
                    String pending = "sw".equals(language) ? "Inasubiri majibu" : "Waiting for result";
                    for (Fixture route : new Fixture[]{prep, combined, legacy}) {
                        String missingDate = route == prep ? notRecorded : null;
                        String collection = "sw".equals(language) ? "Tarehe ya kuchukua sampuli" : "Collection date";
                        String dated = route == legacy ? "01-12-2026" : collection + " · 01-12-2026";
                        for (String virus : new String[]{PrepTestResults.HBV, PrepTestResults.HCV}) {
                            for (String origin : List.of("1", KvpHepatitisTestResultsFragmentModel.LINKED_MARP_RESULT)) {
                                assertDatedHepatitis(route, virus, origin, dated, route == prep, route == legacy, language, pending);
                                assertUndatedHepatitis(route, virus, origin, missingDate, route == prep, pending);
                            }
                        }
                    }
                }
                combined.bind("prep-local-hbv", PrepTestResults.HBV, null, null, "1", "undated-prep-revision");
                assertCollectionDate(combined, null);
                combined.bind("prep-local-hcv", PrepTestResults.HCV, "negative", LATE_EAT_WALL_TIME,
                        "1", LOCAL_HEPATITIS_REVISION);
                assertCollectionDate(combined, null);
                legacy.bind("other-test", "legacy-type", "indeterminate", 0);
                assertEquals(View.VISIBLE, legacy.row.itemView.findViewById(R.id.rlTestDateWrapper).getVisibility());
            }
        });
    }

    private void assertDatedHepatitis(Fixture route, String virus, String origin, String dated, boolean prep,
                                       boolean legacy, String language, String pending) {
        String specimen = "dated-" + virus;
        route.bind(specimen, virus, null, "2026-12-01", origin, "registration");
        assertCollectionDate(route, dated);
        assertEquals(prep ? View.VISIBLE : View.GONE,
                route.row.testResultsWrapper.getVisibility());
        assertEquals(legacy ? View.GONE : View.VISIBLE,
                route.row.dueWrapper.getVisibility());
        if (prep) {
            assertEquals(pending, route.row.testResult.getText().toString());
        }

        route.bind(specimen, virus, "positive", "2026-12-01", origin, "result-revision");
        assertCollectionDate(route, dated);
        assertEquals(View.VISIBLE, route.row.testResultsWrapper.getVisibility());
        if (prep) {
            assertEquals("sw".equals(language) ? "Chanya" : "Positive",
                    route.row.testResult.getText().toString());
        }
    }

    private void assertUndatedHepatitis(Fixture route, String virus, String origin, String missingDate,
                                         boolean prep, String pending) {
        route.bind("missing-" + virus, virus, null, null, origin, "registration");
        assertCollectionDate(route, missingDate);
        if (prep) {
            assertEquals(pending, route.row.testResult.getText().toString());
            assertEquals(View.VISIBLE, route.row.dueWrapper.getVisibility());
        }
        Map<String, String> selected = route.bind("ambiguous-" + virus, virus, null,
                LATE_EAT_WALL_TIME, origin, "registration");
        assertCollectionDate(route, missingDate);
        assertEquals(prep ? View.VISIBLE : View.GONE,
                route.row.testResultsWrapper.getVisibility());
        assertSame(selected, ((CommonPersonObjectClient) route.row.recordTestResults
                .getTag()).getColumnmaps());
    }

    private static void assertCollectionDate(Fixture fixture, String expected) {
        View dateLine = fixture.row.itemView.findViewById(R.id.rlTestDateWrapper);
        assertEquals(expected == null ? View.GONE : View.VISIBLE, dateLine.getVisibility());
        assertEquals(expected == null ? "" : expected, fixture.row.testDate.getText().toString());
    }

    @Test
    public void hiddenCollectionDateKeepsTheOriginalEditBoundaryAndTarget() throws Exception {
        selectLanguage("en");
        try (Fixture legacy = new Fixture(false)) {
            LocalDate today = new DateTime(Calendar.getInstance().getTimeInMillis()).toLocalDate();
            String editableDate = today.minusDays(29) + "T12:00:00.000Z";
            Map<String, String> edited = legacy.bind("earlier-hbv", PrepTestResults.HBV, "negative", editableDate);
            assertCollectionDate(legacy, null);
            assertEquals("Negative", legacy.row.testResult.getText().toString());
            assertEquals(View.VISIBLE, legacy.row.dueWrapper.getVisibility());
            assertSame(edited, legacy.click(true, "b", null).getColumnmaps());

            legacy.bind("cutoff-hcv", PrepTestResults.HCV, "positive", today.minusDays(30) + "T12:00:00.000Z");
            assertCollectionDate(legacy, null);
            assertEquals("Positive", legacy.row.testResult.getText().toString());
            assertEquals(View.GONE, legacy.row.dueWrapper.getVisibility());
        }
    }

    @Test
    public void standaloneWizardsUseTheAppLanguageOnEnglishAndroid() throws Exception {
        assertStandaloneWizards("en");
    }

    @Test
    public void standaloneWizardsUseTheAppLanguageOnKiswahiliAndroid() throws Exception {
        assertStandaloneWizards("sw");
    }

    private void assertStandaloneWizards(String androidLanguage) throws Exception {
        Locale previousLocale = Locale.getDefault();
        ClientFormContract.Dao previousDao = NativeFormLibrary.getInstance().getClientFormDao();
        try {
            for (String language : List.of("en", "sw")) {
                RuntimeEnvironment.setQualifiers(androidLanguage);
                Locale.setDefault(Locale.forLanguageTag(androidLanguage));
                selectLanguage(language);
                Application application = ApplicationProvider.getApplicationContext();
                assertEquals(androidLanguage, application.getResources().getConfiguration().locale.getLanguage());
                assertEquals(language, NativeFormLangUtils.getLanguage(application));
                for (boolean deployed : List.of(false, true)) {
                    ClientFormContract.Dao dao = mock(ClientFormContract.Dao.class);
                    NativeFormLibrary.getInstance().setClientFormDao(dao);
                    try (Fixture fixture = new Fixture(false)) {
                        for (String virus : List.of("c", "b")) {
                            String version = deployed ? "synthetic-repository-" + virus : null;
                            if (deployed) {
                                String formName = "kvp_hepatitis_" + virus + "_results";
                                String identity = "sw".equals(language) ? formName + "-sw" : formName;
                                JSONObject raw = new FormUtils().getFormJson(application, formName);
                                ClientFormContract.Model form = mock(ClientFormContract.Model.class);
                                when(form.getJson()).thenReturn(raw.toString());
                                when(form.getVersion()).thenReturn(version);
                                when(dao.getActiveClientFormByIdentifier(identity)).thenReturn(form);
                            }
                            String specimen = "standalone-hep-" + virus;
                            String type = "hep_" + virus;
                            fixture.bind(specimen, type, null, 0);
                            fixture.click(false, virus, version);
                            for (String savedResult : List.of("negative", "positive")) {
                                fixture.bind(specimen, type, savedResult, 0);
                                fixture.click(true, virus, version);
                            }
                        }
                    }
                }
            }
        } finally {
            NativeFormLibrary.getInstance().setClientFormDao(previousDao);
            Locale.setDefault(previousLocale);
        }
    }

    @Test
    @Config(shadows = AllClientsMarpRegisterRouteTest.CipherDatabase.class)
    public void neitherProfileShowsAVisitDerivedDateEvenWithAnExactSourceAndProjection() {
        selectLanguage("en");
        TimeZone originalZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
        try {
            KvpLibrary original = ReflectionHelpers.getStaticField(KvpLibrary.class, "instance");
            try (SQLiteDatabase sqlite = SQLiteDatabase.create(null);
                 Fixture prep = new Fixture(true);
                 Fixture combined = new Fixture(true, true);
                 Fixture legacy = new Fixture(false)) {
                ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", null);
                KvpLibrary.init(mock(Context.class), mock(Repository.class), 67, 1);
                VisitRepository visits = mock(VisitRepository.class);
                ReflectionHelpers.setField(KvpLibrary.getInstance(), "visitRepository", visits);
                net.zetetic.database.sqlcipher.SQLiteDatabase cipher =
                        Shadow.newInstanceOf(net.zetetic.database.sqlcipher.SQLiteDatabase.class);
                ReflectionHelpers.setField(Shadow.extract(cipher), "sqlite", sqlite);
                when(visits.getReadableDatabase()).thenReturn(cipher);
                sqlite.execSQL("CREATE TABLE visits (visit_id TEXT, form_submission_id TEXT, visit_date TEXT,"
                        + " visit_json TEXT, base_entity_id TEXT, visit_type TEXT, processed INTEGER)");
                sqlite.execSQL("CREATE TABLE event (formSubmissionId TEXT, baseEntityId TEXT, eventType TEXT, json TEXT)");
                sqlite.execSQL("CREATE TABLE " + Constants.TABLES.KVP_HEPATITIS_TEST_RESULTS
                        + " (base_entity_id TEXT, entity_id TEXT, test_type TEXT, form_submission_id TEXT,"
                        + " test_date TEXT, test_results TEXT, is_closed INTEGER)");

                String encounter = Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
                String registrationType = "Hepatitis Test Results Registration";
                for (String type : new String[]{PrepTestResults.HBV, PrepTestResults.HCV}) {
                    String visit = "visit-" + type;
                    String parent = "primary-" + type;
                    String specimen = visit + "-" + type;
                    String registration = UUID.nameUUIDFromBytes(("marp:" + type + ":" + visit + ":" + parent)
                            .getBytes(StandardCharsets.UTF_8)).toString();
                    String parentEvent = new JSONObject(Map.of("formSubmissionId", parent, "baseEntityId", CLIENT_ID,
                            "eventType", encounter, "eventDate", LATE_EAT_WALL_TIME,
                            "obs", List.of(observation(type + "_testing", "yes")))).toString();
                    String registrationEvent = new JSONObject(Map.of("formSubmissionId", registration,
                            "baseEntityId", CLIENT_ID, "eventType", registrationType,
                            "details", Map.of("marp_parent_visit_id", visit, "marp_parent_submission_id", parent),
                            "obs", List.of(observation("visit_id", specimen), observation("test_type", type),
                                    observation("test_date", LATE_EAT_WALL_TIME)))).toString();
                    sqlite.execSQL("INSERT INTO visits VALUES (?, ?, ?, ?, ?, ?, 1)",
                            new Object[]{visit, parent, 1796149289626L, parentEvent, CLIENT_ID, encounter});
                    sqlite.execSQL("INSERT INTO event VALUES (?, ?, ?, ?)",
                            new Object[]{parent, CLIENT_ID, encounter, parentEvent.replace(".626Z", ".000Z")});
                    sqlite.execSQL("INSERT INTO event VALUES (?, ?, ?, ?)",
                            new Object[]{registration, CLIENT_ID, registrationType, registrationEvent});
                    sqlite.execSQL("INSERT INTO " + Constants.TABLES.KVP_HEPATITIS_TEST_RESULTS
                                    + " VALUES (?, ?, ?, ?, ?, NULL, 0)",
                            new Object[]{specimen, CLIENT_ID, type, registration, LATE_EAT_WALL_TIME});

                    for (Fixture route : new Fixture[]{prep, combined, legacy}) {
                        Map<String, String> selected = route.bind(specimen, type, null, LATE_EAT_WALL_TIME,
                                KvpHepatitisTestResultsFragmentModel.LINKED_MARP_RESULT, registration);
                        assertCollectionDate(route, route == prep ? "Date not recorded" : null);
                        assertEquals(View.VISIBLE, route.row.dueWrapper.getVisibility());
                        assertSame(selected, ((CommonPersonObjectClient) route.row.recordTestResults.getTag())
                                .getColumnmaps());

                        route.bind(specimen, type, null, LATE_EAT_WALL_TIME, "2", "foreign-revision");
                        assertCollectionDate(route, route == prep ? "Date not recorded" : null);
                    }

                    sqlite.execSQL("UPDATE event SET json = ? WHERE formSubmissionId = ?",
                            new Object[]{parentEvent.replace("21:21:", "20:21:"), parent});
                    for (Fixture route : new Fixture[]{prep, combined, legacy}) {
                        route.bind(specimen, type, null, LATE_EAT_WALL_TIME, "2", registration);
                        assertCollectionDate(route, route == prep ? "Date not recorded" : null);
                    }

                    // Same specimen and date bytes, but the retained visit and queued primary
                    // now corroborate the UTC interpretation using the MARP serialization contract.
                    String utcParent = parentEvent.replace(LATE_EAT_WALL_TIME, "2026-12-02T00:21:29.626Z");
                    sqlite.execSQL("UPDATE visits SET visit_date = ?, visit_json = ? WHERE visit_id = ?",
                            new Object[]{1796160089626L, utcParent, visit});
                    sqlite.execSQL("UPDATE event SET json = ? WHERE formSubmissionId = ?",
                            new Object[]{utcParent.replace(".626Z", ".000Z"), parent});
                    for (Fixture route : new Fixture[]{prep, combined, legacy}) {
                        route.bind(specimen, type, null, LATE_EAT_WALL_TIME, "2", registration);
                        assertCollectionDate(route, route == prep ? "Date not recorded" : null);
                    }
                }
            } finally {
                ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", original);
            }
        } finally {
            TimeZone.setDefault(originalZone);
        }
    }

    private static Map<String, Object> observation(String field, String value) {
        return Map.of("fieldCode", field, "values", List.of(value));
    }

    @Test
    @Config(application = SpecimenApplication.class)
    public void prepCreatinineRecycledRowUsesTheExactSpecimenCollectionDayAndTag() {
        selectLanguage("en");
        inEastAfricaTime(() -> {
            SpecimenApplication application = ApplicationProvider.getApplicationContext();
            PrepCreatinineResults.Selection first = creatinineSelection(
                    "screening-one-crcl", new LocalDate(2026, 11, 24), "lab-one");
            PrepCreatinineResults.Selection second = creatinineSelection(
                    "screening-two-crcl", new LocalDate(2026, 12, 1), "lab-two");
            Map<String, PrepCreatinineResults.Selection> selections = Map.of(first.row, first, second.row, second);
            when(application.store.read(any())).thenAnswer(call ->
                    selections.get(call.<PrepTestResults.Row>getArgument(0).rowId));
            try (Fixture fixture = new Fixture(true)) {
                fixture.bind(first.row, PrepTestResults.CRCL, null, first.projectedDate, "1", first.projectionSubmission);
                assertCreatinineRow(fixture, first, "Collection date · 24-11-2026\nSpecimen ID · lab-one");
                fixture.bind(second.row, PrepTestResults.CRCL, null, second.projectedDate, "1", second.projectionSubmission);
                assertCreatinineRow(fixture, second, "Collection date · 01-12-2026\nSpecimen ID · lab-two");
                fixture.bind("screening-hep_b", PrepTestResults.HBV, null, LATE_EAT_WALL_TIME, "1", "registration");
                assertCollectionDate(fixture, "Date not recorded");
                assertEquals("Hepatitis B", fixture.row.testType.getText().toString());
                assertEquals(View.VISIBLE, fixture.row.testResultsWrapper.getVisibility());
                assertStackedRow(fixture.row);
                assertTrue(fixture.row.recordTestResults.getTag() instanceof CommonPersonObjectClient);
            }
        });
    }

    private static PrepCreatinineResults.Selection creatinineSelection(String row, LocalDate collection, String specimen) {
        PrepTestResults.Row projection = PrepTestResults.renderedCreatinine(
                CLIENT_ID, row, "revision-" + row, LATE_EAT_WALL_TIME, null);
        return new PrepCreatinineResults.Selection(projection, "visit-" + row, "source-" + row,
                specimen, collection, collection == null ? null
                        : PrepCreatinineResults.CollectionProvenance.PROVIDER_DOCUMENTED,
                PrepCreatinineResults.SpecimenStatus.PENDING, null, null, false);
    }

    private static void assertCreatinineRow(Fixture fixture, PrepCreatinineResults.Selection selection, String details) {
        assertEquals(details, fixture.row.testDate.getText().toString());
        assertEquals(View.VISIBLE, fixture.row.testResultsWrapper.getVisibility());
        assertEquals("Waiting for result", fixture.row.testResult.getText().toString());
        assertEquals(View.VISIBLE, fixture.row.dueWrapper.getVisibility());
        Object tag = fixture.row.recordTestResults.getTag();
        assertSame(selection, ReflectionHelpers.getField(tag, "selection"));
        CommonPersonObjectClient client = ReflectionHelpers.getField(tag, "client");
        assertEquals(selection.row, client.getColumnmaps().get(DBConstants.KEY.ENTITY_ID));
    }

    @Test
    @Config(application = SpecimenApplication.class)
    public void prepCreatinineCardShowsDocumentedDetailsInEnglish() {
        assertCreatinineCard("en", "Creatinine clearance (CrCl)", "Collection date", "Waiting for result",
                "Serum creatinine result", "Result date");
    }

    @Test
    @Config(application = SpecimenApplication.class)
    public void prepCreatinineCardShowsDocumentedDetailsInKiswahili() {
        assertCreatinineCard("sw", "Kiwango cha usafishaji wa creatinine (CrCl)", "Tarehe ya kuchukua sampuli",
                "Inasubiri majibu", "Majibu ya Serum creatinine", "Tarehe ya majibu");
    }

    private void assertCreatinineCard(String language, String testName, String collectionLabel, String waitingLabel,
                                      String serumLabel, String resultDateLabel) {
        RuntimeEnvironment.setQualifiers("en");
        selectLanguage(language);
        SpecimenApplication application = ApplicationProvider.getApplicationContext();
        LocalDate collected = new LocalDate(2026, 11, 24);
        PrepCreatinineResults.Selection waiting = creatinineSelection("waiting", collected, null);
        PrepCreatinineResults.Selection legacyWait = creatinineSelection("legacy-wait", null, null);
        PrepCreatinineResults.Selection micromoles = serumSelection("umol_l", "150", "serum_cg", collected);
        PrepCreatinineResults.Selection milligrams = serumSelection("mg_dl", "1.7", "serum_cg", collected);
        PrepCreatinineResults.Selection legacySerum = serumSelection("mg_dl", "1.0", "serum", collected);
        Map<String, PrepCreatinineResults.Selection> selections = Map.of(waiting.row, waiting, legacyWait.row, legacyWait,
                micromoles.row, micromoles, milligrams.row, milligrams, legacySerum.row, legacySerum,
                "wrong-row", waiting);
        when(application.store.read(any())).thenAnswer(call ->
                selections.get(call.<PrepTestResults.Row>getArgument(0).rowId));

        try (Fixture fixture = new Fixture(true)) {
            bindCreatinine(fixture, waiting);
            assertEquals(testName, fixture.row.testType.getText().toString());
            assertTrue(fixture.row.testType.getMaxLines() > 1);
            assertCollectionDate(fixture, collectionLabel + " · 24-11-2026");
            assertEquals(waitingLabel, fixture.row.testResult.getText().toString());
            assertEquals(View.VISIBLE, fixture.row.testResultsWrapper.getVisibility());

            bindCreatinine(fixture, legacyWait);
            assertCollectionDate(fixture, null);
            assertEquals(waitingLabel, fixture.row.testResult.getText().toString());

            fixture.bind("wrong-row", PrepTestResults.CRCL, null, waiting.projectedDate, "1", waiting.projectionSubmission);
            assertCollectionDate(fixture, null);
            assertEquals(waitingLabel, fixture.row.testResult.getText().toString());
            assertEquals(View.GONE, fixture.row.dueWrapper.getVisibility());

            bindCreatinine(fixture, micromoles);
            assertCollectionDate(fixture, collectionLabel + " · 24-11-2026");
            assertEquals("CrCl 47.37 mL/min\n" + serumLabel + " 150 µmol/L\n" + resultDateLabel + " · 27-11-2026",
                    fixture.row.testResult.getText().toString());
            assertSame(micromoles, ReflectionHelpers.getField(fixture.row.recordTestResults.getTag(), "selection"));

            bindCreatinine(fixture, milligrams);
            assertStackedRow(fixture.row);
            assertEquals("CrCl 47.44 mL/min\n" + serumLabel + " 1.7 mg/dL\n" + resultDateLabel + " · 27-11-2026",
                    fixture.row.testResult.getText().toString());
            assertSame(milligrams, ReflectionHelpers.getField(fixture.row.recordTestResults.getTag(), "selection"));

            bindCreatinine(fixture, legacySerum);
            assertEquals("CrCl 60.00 mL/min\n" + serumLabel + " 1.0 mg/dL",
                    fixture.row.testResult.getText().toString());

            Map<String, String> thresholds = Map.of("less_than_60", "< 60 ml/min", "greater_than_60", "> 60 ml/min");
            for (Map.Entry<String, String> threshold : thresholds.entrySet()) {
                Map<String, String> saved = fixture.bind("category", PrepTestResults.CRCL, threshold.getKey(),
                        LATE_EAT_WALL_TIME, "1", "legacy");
                assertCollectionDate(fixture, null);
                assertEquals(threshold.getValue(), fixture.row.testResult.getText().toString());
                assertTrue(fixture.row.recordTestResults.getTag() instanceof CommonPersonObjectClient);
                assertEquals(threshold.getKey(), saved.get(DBConstants.KEY.HEP_TEST_RESULTS));
            }
        }
    }

    private static void bindCreatinine(Fixture fixture, PrepCreatinineResults.Selection specimen) {
        fixture.bind(specimen.row, PrepTestResults.CRCL, specimen.projectedResult,
                specimen.projectedDate, "1", specimen.projectionSubmission);
    }

    private static PrepCreatinineResults.Selection serumSelection(String unit, String raw, String method,
                                                                 LocalDate collection) {
        boolean legacy = "serum".equals(method);
        String weight = legacy ? "60" : "61";
        String age = legacy ? "68" : "28";
        String sex = legacy ? "male" : "female";
        String clearance = PrEPScreeningCreatinineResult.canonicalClearance(method, null, age, sex, weight,
                unit, raw, raw);
        PrepTestResults.Row projection = PrepTestResults.renderedCreatinine(CLIENT_ID, "row-" + method + "-" + unit,
                "revision-" + method + "-" + unit, LATE_EAT_WALL_TIME, clearance);
        PrepCreatinineResults.Result result = new PrepCreatinineResults.Result(method, unit, raw, weight, age, sex,
                clearance, legacy ? "at_least_60" : "below_60");
        return new PrepCreatinineResults.Selection(projection, "visit-" + method, "source-" + unit, null,
                collection, PrepCreatinineResults.CollectionProvenance.PROVIDER_DOCUMENTED,
                PrepCreatinineResults.SpecimenStatus.COMPLETED, result, "saved-" + method + "-" + unit, null, true,
                legacy ? null : new LocalDate(2026, 11, 27));
    }

    private static void inEastAfricaTime(Runnable check) {
        TimeZone original = TimeZone.getDefault();
        DateTimeZone originalJoda = DateTimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
        DateTimeZone.setDefault(DateTimeZone.forID("Africa/Dar_es_Salaam"));
        try {
            check.run();
        } finally {
            DateTimeZone.setDefault(originalJoda);
            TimeZone.setDefault(original);
        }
    }

    private void selectLanguage(String language) {
        PreferenceManager.getDefaultSharedPreferences(ApplicationProvider.getApplicationContext())
                .edit().putString("locale", language).commit();
    }

    private static final class Fixture implements AutoCloseable {
        private final ActivityController<? extends FragmentActivity> controller;
        private final KvpHepatitisTestResultsFragment fragment;
        private final CommonRepository repository = mock(CommonRepository.class);
        private final MatrixCursor cursor = new MatrixCursor(new String[0]);
        private final TestResultsViewProvider.RegisterViewHolder row;

        Fixture(boolean prep) {
            this(prep, false);
        }

        Fixture(boolean prep, boolean includeMarp) {
            Context context = mock(Context.class);
            when(context.IsUserLoggedOut()).thenReturn(false);
            when(context.commonrepository(TABLE)).thenReturn(repository);

            controller = prep ? Robolectric.buildActivity(FragmentActivity.class).create()
                    : Robolectric.buildActivity(MultiLanguageActivity.class).create();
            FragmentActivity activity = controller.get();
            fragment = prep ? new PrepFragment(context) : new LegacyFragment(context);
            Bundle arguments = new Bundle();
            arguments.putString(KvpHepatitisTestResultsFragment.BASE_ENTITY_ID, CLIENT_ID);
            arguments.putBoolean("INCLUDE_MARP", includeMarp);
            fragment.setArguments(arguments);
            activity.getSupportFragmentManager().beginTransaction().add(fragment, null).commitNow();
            fragment.tablename = TABLE;
            fragment.clientsView = new RecyclerView(activity);
            fragment.clientsView.setLayoutManager(new LinearLayoutManager(activity));
            fragment.initializeAdapter(Collections.emptySet());
            assertSame(fragment.clientAdapter, fragment.clientsView.getAdapter());

            if (prep) {
                row = (TestResultsViewProvider.RegisterViewHolder) fragment.clientAdapter.onCreateViewHolder(
                        fragment.clientsView, org.smartregister.cursoradapter.RecyclerViewCursorAdapter.Type.ITEM.ordinal());
                return;
            }

            // Isolate the row binder from the rest of the register and its custom font resources.
            RelativeLayout item = new RelativeLayout(activity);
            addView(item, new TextView(activity), R.id.test_type);
            RelativeLayout date = new RelativeLayout(activity);
            addView(item, date, R.id.rlTestDateWrapper);
            addView(date, new TextView(activity), R.id.test_date);
            addView(date, new TextView(activity), R.id.test_date_title);
            RelativeLayout results = new RelativeLayout(activity);
            addView(item, results, R.id.rlTestResultsWrapper);
            addView(results, new TextView(activity), R.id.result);
            RelativeLayout due = new RelativeLayout(activity);
            addView(item, due, R.id.due_button_wrapper);
            Button button = new Button(activity);
            button.setAllCaps(false); // Match test_result_list_row.xml.
            button.setText(R.string.record_results);
            addView(due, button, R.id.record_test_results_button);
            row = new TestResultsViewProvider(activity, null, null, Collections.emptySet())
                    .new RegisterViewHolder(item);
        }

        Map<String, String> bind(String id, String type, String result, int daysAgo) {
            Date date = new Date(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(daysAgo));
            return bind(id, type, result, new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).format(date));
        }

        Map<String, String> bind(String id, String type, String result, String date) {
            return bind(id, type, result, date, null, "submission-" + id);
        }

        Map<String, String> bind(String id, String type, String result, String date, String origin, String revision) {
            Map<String, String> columns = new HashMap<>();
            columns.put(DBConstants.KEY.BASE_ENTITY_ID, CLIENT_ID);
            columns.put(DBConstants.KEY.ENTITY_ID, id);
            columns.put(FORM_SUBMISSION_ID, revision);
            columns.put(KvpHepatitisTestResultsFragmentModel.IS_PREP_RESULT, origin);
            columns.put(DBConstants.KEY.HEPATITIS_TEST_TYPE, type);
            columns.put(DBConstants.KEY.HEP_TEST_RESULTS, result);
            columns.put(DBConstants.KEY.TEST_DATE, date);
            Map<String, String> original = new HashMap<>(columns);
            CommonPersonObject source = new CommonPersonObject(id, null, Collections.emptyMap(), TABLE);
            source.setColumnmaps(columns);
            when(repository.readAllcommonforCursorAdapter(cursor)).thenReturn(source);

            fragment.clientAdapter.onBindViewHolder(row, cursor);
            assertEquals(original, columns);
            return columns;
        }

        CommonPersonObjectClient clickPrepRow() {
            Object clientTag = row.recordTestResults.getTag();
            assertSame(KvpHepatitisTestResultsFragment.CLICK_VIEW_NORMAL, row.recordTestResults.getTag(R.id.VIEW_ID));
            ShadowSystemClock.advanceBy(Duration.ofSeconds(6));
            assertTrue(row.recordTestResults.performClick());
            PrepFragment prep = (PrepFragment) fragment;
            assertSame(clientTag, prep.clicked);
            return prep.clicked;
        }

        CommonPersonObjectClient click(boolean edit, String virus, String version) throws Exception {
            LegacyFragment legacy = (LegacyFragment) fragment;
            Object clientTag = row.recordTestResults.getTag();
            assertSame(KvpHepatitisTestResultsFragment.CLICK_VIEW_NORMAL,
                    row.recordTestResults.getTag(R.id.VIEW_ID));
            ShadowSystemClock.advanceBy(Duration.ofSeconds(6));
            assertTrue(row.recordTestResults.performClick());
            assertSame(clientTag, legacy.clicked);
            assertEquals(edit, legacy.edit);
            Map<String, String> clicked = legacy.clicked.getColumnmaps();
            Intent intent = shadowOf(controller.get()).getNextStartedActivity();
            assertEquals(KvpTestResultsViewActivity.class.getName(), intent.getComponent().getClassName());
            assertEquals(CLIENT_ID, intent.getStringExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID));
            assertEquals(clicked.get(DBConstants.KEY.ENTITY_ID),
                    intent.getStringExtra(Constants.ACTIVITY_PAYLOAD.PARENT_FORM_ENTITY_ID));
            JSONObject form = new JSONObject(intent.getStringExtra(Constants.ACTIVITY_PAYLOAD.KVP_FORM_NAME));
            assertEquals("KVP Hepatitis Results", form.getString("encounter_type"));
            assertEquals(version, form.optString(JsonFormConstants.FORM_VERSION, null));
            if (edit) {
                assertEquals(clicked.get(FORM_SUBMISSION_ID), form.getString(FORM_SUBMISSION_ID));
            } else {
                assertFalse(form.has(FORM_SUBMISSION_ID));
            }
            assertRenderedWizard(intent, virus, edit, clicked);
            return legacy.clicked;
        }

        @Override
        public void close() {
            cursor.close();
            controller.destroy();
        }

        private static void addView(RelativeLayout parent, View child, int id) {
            child.setId(id);
            parent.addView(child);
        }
    }

    private static void assertRenderedWizard(Intent intent, String virus, boolean edit, Map<String, String> row)
            throws Exception {
        Application application = ApplicationProvider.getApplicationContext();
        String language = NativeFormLangUtils.getLanguage(application);
        boolean kiswahili = "sw".equals(language);
        Locale previousLocale = Locale.getDefault();
        CoreLibrary previousCore = ReflectionHelpers.getStaticField(CoreLibrary.class, "instance");
        FamilyLibrary previousFamily = ReflectionHelpers.getStaticField(FamilyLibrary.class, "instance");
        try (var launcher = Robolectric.buildActivity(KvpTestResultsViewActivity.class, intent)) {
            CoreLibrary.init(Context.getInstance().updateApplicationContext(application));
            CoreConstants.JSON_FORM.setLocaleAndAssetManager(Locale.forLanguageTag(language), application.getAssets());
            FamilyLibrary.init(CoreLibrary.getInstance().context(), new FamilyMetadata(FamilyWizardFormActivity.class,
                    FamilyWizardFormActivity.class, null, "", false), 67, 32);
            launcher.get().setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
            ReflectionHelpers.callInstanceMethod(launcher.get(), "onCreation");
            var launched = shadowOf(launcher.get()).getNextStartedActivityForResult();
            assertEquals(Constants.REQUEST_CODE_GET_JSON, launched.requestCode);
            assertEquals(FamilyWizardFormActivity.class.getName(), launched.intent.getComponent().getClassName());
            assertTrue(launched.intent.getBooleanExtra(JsonFormConstants.PERFORM_FORM_TRANSLATION, false));
            try (var renderer = Robolectric.buildActivity(FamilyWizardFormActivity.class, launched.intent)) {
                FamilyWizardFormActivity wizard = renderer.get();
                wizard.setTheme(org.smartregister.chw.hf.R.style.HFTheme_NoActionBar);
                renderer.setup();
                settle(wizard);
                String capital = virus.toUpperCase(Locale.ROOT);
                TextView title = wizard.findViewById(com.vijay.jsonwizard.R.id.step_title);
                assertEquals((kiswahili ? "Homa ya ini aina ya " : "Hepatitis ") + capital, title.getText().toString());
                String key = "hep_" + virus + "_result";
                ViewGroup options = (ViewGroup) wizard.getFormDataView("step1:" + key);
                assertNotNull(key, options);
                TextView label = ((View) options.getParent()).findViewById(com.vijay.jsonwizard.R.id.label_text);
                String acronym = "H" + capital + "V";
                assertTrue(label.isShown());
                assertEquals(kiswahili ? "Majibu ya kipimo cha " + acronym : "Client " + acronym + " test result",
                        label.getText().toString().replaceFirst(" \\*$", ""));
                RadioButton positive = radio(options, 0);
                RadioButton negative = radio(options, 1);
                assertEquals(kiswahili ? "Chanya" : "Positive", positive.getText().toString());
                assertEquals(kiswahili ? "Hasi" : "Negative", negative.getText().toString());
                assertTrue(positive.isShown() && negative.isShown());
                String savedCode = edit ? row.get(DBConstants.KEY.HEP_TEST_RESULTS) : "negative";
                assertEquals("Positive selection for " + key, edit && "positive".equals(savedCode), positive.isChecked());
                assertEquals("Negative selection for " + key, edit && "negative".equals(savedCode), negative.isChecked());
                if (!edit) {
                    negative.performClick();
                    settle(wizard);
                }
                JsonFormFragment fragment = (JsonFormFragment) wizard.getSupportFragmentManager()
                        .findFragmentById(com.vijay.jsonwizard.R.id.container);
                fragment.onOptionsItemSelected(new RoboMenuItem(com.vijay.jsonwizard.R.id.action_save));
                settle(wizard);
                assertEquals(RESULT_OK, shadowOf(wizard).getResultCode());
                JSONObject saved = new JSONObject(shadowOf(wizard).getResultIntent().getStringExtra(Constants.JSON_FORM_EXTRA.JSON));
                var fields = saved.getJSONObject("step1").getJSONArray("fields");
                assertEquals(savedCode, JsonFormUtils.getFieldJSONObject(fields, key).getString("value"));
                assertEquals(savedCode, JsonFormUtils.getFieldJSONObject(fields, "test_results").getString("value"));
                assertEquals(edit ? row.get(FORM_SUBMISSION_ID) : null, saved.optString(FORM_SUBMISSION_ID, null));
            }
        } finally {
            ReflectionHelpers.setStaticField(CoreLibrary.class, "instance", previousCore);
            ReflectionHelpers.setStaticField(FamilyLibrary.class, "instance", previousFamily);
            Locale.setDefault(previousLocale);
        }
    }

    private static RadioButton radio(ViewGroup options, int index) {
        View row = options.getChildAt(index);
        return row.findViewById((Integer) row.getTag(com.vijay.jsonwizard.R.id.native_radio_button_view_id));
    }

    private static void settle(FamilyWizardFormActivity wizard) throws InterruptedException {
        CountDownLatch idle = new CountDownLatch(1);
        wizard.getAppExecutors().diskIO().execute(idle::countDown);
        assertTrue(idle.await(5, TimeUnit.SECONDS));
        shadowOf(Looper.getMainLooper()).idle();
    }

    public static final class LegacyFragment extends KvpHepatitisTestResultsFragment {
        private final Context context;
        private CommonPersonObjectClient clicked;
        private boolean edit;

        LegacyFragment(Context context) {
            this.context = context;
        }

        @Override
        protected Context context() {
            return context;
        }

        @Override
        protected void initializePresenter() {
            // The adapter gets its rows from the synthetic repository.
        }

        @Override
        public void openResultsForm(CommonPersonObjectClient client) {
            clicked = client;
            edit = false;
            super.openResultsForm(client);
        }

        @Override
        protected void openEditResultsForm(CommonPersonObjectClient client) {
            clicked = client;
            edit = true;
            super.openEditResultsForm(client);
        }
    }

    public static final class PrepFragment extends PrepHepatitisTestResultsFragment {
        private final Context context;
        private CommonPersonObjectClient clicked;

        PrepFragment(Context context) {
            this.context = context;
        }

        @Override
        protected Context context() {
            return context;
        }

        @Override
        protected void initializePresenter() {
            // The adapter gets its rows from the synthetic repository.
        }

        @Override
        public void openResultsForm(CommonPersonObjectClient client) {
            clicked = client;
        }
    }

    public static final class SpecimenApplication extends Application implements PrepCreatinineResults.StoreProvider {
        private final PrepCreatinineResults.Store store = mock(PrepCreatinineResults.Store.class);

        @Override
        public PrepCreatinineResults.Store creatinineResults() {
            return store;
        }
    }
}
