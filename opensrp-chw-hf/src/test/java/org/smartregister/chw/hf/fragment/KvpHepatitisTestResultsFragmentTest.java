package org.smartregister.chw.hf.fragment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.Button;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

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
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowSystemClock;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.Context;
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
import org.smartregister.commonregistry.CommonPersonObject;
import org.smartregister.commonregistry.CommonPersonObjectClient;
import org.smartregister.commonregistry.CommonRepository;
import org.smartregister.repository.Repository;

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
        assertKnownLabels("Homa ya Ini B", "Hasi", "Homa ya Ini C", "Chanya");
        selectLanguage("en");
        assertKnownLabels("Hepatitis B", "Negative", "Hepatitis C", "Positive");
        selectLanguage(null);
        assertKnownLabels("Hepatitis B", "Negative", "Hepatitis C", "Positive");
        selectLanguage("unsupported");
        assertKnownLabels("Hepatitis B", "Negative", "Hepatitis C", "Positive");
    }

    private void assertKnownLabels(String hbv, String negative, String hcv, String positive) {
        try (Fixture fixture = new Fixture(false)) {
            fixture.bind("hbv", "hep_b", "negative", 0);
            String hbvRow = fixture.row.testType.getText() + " / " + fixture.row.testResult.getText();
            fixture.bind("hcv", "hep_c", "PoSiTiVe", 0);
            String hcvRow = fixture.row.testType.getText() + " / " + fixture.row.testResult.getText();
            assertEquals(hbv + " / " + negative + ", " + hcv + " / " + positive,
                    hbvRow + ", " + hcvRow);
        }
    }

    @Test
    public void reusesRowWithOriginalClientAndCorrectEditOrRecordAction() throws JSONException {
        RuntimeEnvironment.setQualifiers("sw");
        selectLanguage("sw");
        try (Fixture fixture = new Fixture(false)) {
            Map<String, String> edited = fixture.bind("edit-hbv", "hep_b", "negative", 0);
            assertEquals(View.VISIBLE, fixture.row.testResultsWrapper.getVisibility());
            assertEquals(View.VISIBLE, fixture.row.dueWrapper.getVisibility());
            assertEquals(new SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(new Date()),
                    fixture.row.testDate.getText().toString());
            assertSame(edited, fixture.click(true, "Hepatitis B").getColumnmaps());

            Map<String, String> pending = fixture.bind("record-hcv", "hep_c", null, 0);
            assertEquals("Homa ya Ini C", fixture.row.testType.getText().toString());
            assertEquals("", fixture.row.testResult.getText().toString());
            assertEquals(View.GONE, fixture.row.testResultsWrapper.getVisibility());
            assertEquals(View.VISIBLE, fixture.row.dueWrapper.getVisibility());
            assertEquals(fixture.row.itemView.getContext().getString(R.string.record_results),
                    fixture.row.recordTestResults.getText().toString());
            assertSame(pending, fixture.click(false, "Hepatitis C").getColumnmaps());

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
    public void failedDateBindingDoesNotRetainPreviousRowOrClickTarget() {
        selectLanguage("en");
        try (Fixture fixture = new Fixture(false)) {
            fixture.bind("valid-hbv", "hep_b", "negative", 0);
            fixture.bind("bad-date", "hep_c", "positive", "invalid-date");
            assertNull(fixture.row.recordTestResults.getTag());
            assertEquals("", fixture.row.testType.getText().toString());
            assertEquals("Collection date unverified", fixture.row.testDate.getText().toString());
            assertEquals(View.GONE, fixture.row.testResultsWrapper.getVisibility());
            assertEquals(View.GONE, fixture.row.dueWrapper.getVisibility());
        }
    }

    @Test
    public void prepAdapterStillUsesItsOwnResultBinder() {
        RuntimeEnvironment.setQualifiers("en");
        selectLanguage("sw");
        try (Fixture fixture = new Fixture(true)) {
            fixture.bind("prep-hbv", "hep_b", "negative", 0);
            assertEquals("Hepatitis B", fixture.row.testType.getText().toString());
            assertEquals("Negative", fixture.row.testResult.getText().toString());
        }
    }

    @Test
    public void prepProfileShowsTheScreeningDayForTheExactPendingHbv() {
        inEastAfricaTime(() -> {
            try (Fixture fixture = new Fixture(true)) {
                Map<String, String> selected = fixture.bind("screening-hep_b", PrepTestResults.HBV, null,
                        LATE_EAT_WALL_TIME, "1", LOCAL_HEPATITIS_REVISION);
                assertEquals("01-12-2026", fixture.row.testDate.getText().toString());
                assertEquals(View.GONE, fixture.row.testResultsWrapper.getVisibility());
                assertEquals(View.VISIBLE, fixture.row.dueWrapper.getVisibility());
                assertEquals(fixture.row.itemView.getContext().getString(org.smartregister.chw.hf.R.string.prep_record_test_results),
                        fixture.row.recordTestResults.getText().toString());
                assertSame(selected, fixture.clickPrepRow().getColumnmaps());
            }
        });
    }

    @Test
    public void marpCombinedListShowsTheLocalHcvDayAndKeepsTheEditCutoff() {
        inEastAfricaTime(() -> {
            try (Fixture fixture = new Fixture(true, true)) {
                Map<String, String> selected = fixture.bind("screening-hep_c", PrepTestResults.HCV, null,
                        LATE_EAT_WALL_TIME, "1", LOCAL_HEPATITIS_REVISION);
                assertEquals("01-12-2026", fixture.row.testDate.getText().toString());
                assertSame(selected, fixture.clickPrepRow().getColumnmaps());

                // KVP's edit predicate reads the JVM's Calendar clock. The stored wire time
                // advances one calendar day when parsed as an instant for this predicate.
                LocalDate today = new DateTime(Calendar.getInstance().getTimeInMillis()).toLocalDate();
                LocalDate collected = today.minusDays(30);
                String lateClock = "T21:21:29.626Z";
                fixture.bind("recent-hep_c", PrepTestResults.HCV, "negative",
                        collected + lateClock, "1", LOCAL_HEPATITIS_REVISION);
                assertEquals(collected.toString("dd-MM-yyyy"), fixture.row.testDate.getText().toString());
                assertEquals(View.VISIBLE, fixture.row.testResultsWrapper.getVisibility());
                assertEquals(View.VISIBLE, fixture.row.dueWrapper.getVisibility());
                assertEquals(fixture.row.itemView.getContext().getString(R.string.edit),
                        fixture.row.recordTestResults.getText().toString());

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
                assertEquals("Collection date unverified", prep.row.testDate.getText().toString());
                Map<String, String> linked = prep.bind("linked-hep_b", PrepTestResults.HBV, null,
                        LATE_EAT_WALL_TIME, KvpHepatitisTestResultsFragmentModel.LINKED_MARP_RESULT, "marp-registration");
                assertEquals("Collection date unverified", prep.row.testDate.getText().toString());
                assertSame(linked, prep.clickPrepRow().getColumnmaps());
                prep.bind("linked-hep_c", PrepTestResults.HCV, null, "2026-12-02T01:00:00.000+05:00",
                        KvpHepatitisTestResultsFragmentModel.LINKED_MARP_RESULT, "marp-registration");
                assertEquals("01-12-2026", prep.row.testDate.getText().toString());
                prep.bind("offset-hep_c", PrepTestResults.HCV, null, "2026-12-01T21:21:29.626+0000",
                        "1", "offset-registration");
                assertEquals("02-12-2026", prep.row.testDate.getText().toString());
                prep.bind("date-only-hep_c", PrepTestResults.HCV, null, "2026-12-01", "1", "older-registration");
                assertEquals("01-12-2026", prep.row.testDate.getText().toString());

                legacy.bind("marp-hep_b", PrepTestResults.HBV, null, LATE_EAT_WALL_TIME);
                assertEquals("Collection date unverified", legacy.row.testDate.getText().toString());
                legacy.bind("marp-hep_c", PrepTestResults.HCV, null, "2026-12-01T21:21:29.626+0000");
                assertEquals("02-12-2026", legacy.row.testDate.getText().toString());
                assertEquals(View.VISIBLE, legacy.row.dueWrapper.getVisibility());
            }
        });
    }

    @Test
    public void allHepatitisRoutesRebindTheUnverifiedLabelInTheSelectedLanguage() {
        RuntimeEnvironment.setQualifiers("en");
        inEastAfricaTime(() -> {
            try (Fixture prep = new Fixture(true);
                 Fixture combined = new Fixture(true, true);
                 Fixture legacy = new Fixture(false)) {
                for (String language : new String[]{"en", "sw", "en"}) {
                    selectLanguage(language);
                    String unverified = "sw".equals(language)
                            ? "Tarehe ya ukusanyaji wa sampuli haijathibitishwa" : "Collection date unverified";
                    for (Fixture route : new Fixture[]{prep, combined, legacy}) {
                        for (String virus : new String[]{PrepTestResults.HBV, PrepTestResults.HCV}) {
                            Map<String, String> selected = route.bind("historical-" + virus, virus, "positive",
                                    LATE_EAT_WALL_TIME, "0", "imported-revision");
                            assertEquals(unverified, route.row.testDate.getText().toString());
                            assertEquals(View.VISIBLE, route.row.testResultsWrapper.getVisibility());
                            assertSame(selected, ((CommonPersonObjectClient) route.row.recordTestResults.getTag())
                                    .getColumnmaps());

                            route.bind("missing-" + virus, virus, null, null, "0", "undated-revision");
                            assertEquals(unverified, route.row.testDate.getText().toString());
                            assertEquals(View.GONE, route.row.testResultsWrapper.getVisibility());
                            assertEquals(route == legacy ? View.GONE : View.VISIBLE, route.row.dueWrapper.getVisibility());
                            if (route == legacy) {
                                assertNull(route.row.recordTestResults.getTag());
                            } else {
                                assertEquals("missing-" + virus,
                                        route.clickPrepRow().getColumnmaps().get(DBConstants.KEY.ENTITY_ID));
                            }

                            route.bind("documented-" + virus, virus, null, "2026-12-01", "0", "dated-revision");
                            assertEquals("01-12-2026", route.row.testDate.getText().toString());
                        }
                    }
                }
            }
        });
    }

    @Test
    public void unverifiedLabelKeepsTheOriginalEditBoundaryAndTarget() throws JSONException {
        selectLanguage("en");
        try (Fixture legacy = new Fixture(false)) {
            LocalDate today = new DateTime(Calendar.getInstance().getTimeInMillis()).toLocalDate();
            String editableDate = today.minusDays(29) + "T12:00:00.000Z";
            Map<String, String> edited = legacy.bind("earlier-hbv", PrepTestResults.HBV, "negative", editableDate);
            assertEquals("Collection date unverified", legacy.row.testDate.getText().toString());
            assertEquals("Negative", legacy.row.testResult.getText().toString());
            assertEquals(View.VISIBLE, legacy.row.dueWrapper.getVisibility());
            assertSame(edited, legacy.click(true, "Hepatitis B").getColumnmaps());

            legacy.bind("cutoff-hcv", PrepTestResults.HCV, "positive", today.minusDays(30) + "T12:00:00.000Z");
            assertEquals("Collection date unverified", legacy.row.testDate.getText().toString());
            assertEquals("Positive", legacy.row.testResult.getText().toString());
            assertEquals(View.GONE, legacy.row.dueWrapper.getVisibility());
        }
    }

    @Test
    @Config(shadows = AllClientsMarpRegisterRouteTest.CipherDatabase.class)
    public void processedHepatitisLabelRequiresTheExactSourceAndProjection() {
        selectLanguage("en");
        inEastAfricaTime(() -> {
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
                        assertEquals("01-12-2026", route.row.testDate.getText().toString());
                        assertEquals(View.VISIBLE, route.row.dueWrapper.getVisibility());
                        assertSame(selected, ((CommonPersonObjectClient) route.row.recordTestResults.getTag())
                                .getColumnmaps());

                        route.bind(specimen, type, null, LATE_EAT_WALL_TIME, "2", "foreign-revision");
                        assertEquals("Collection date unverified", route.row.testDate.getText().toString());
                    }

                    sqlite.execSQL("UPDATE event SET json = ? WHERE formSubmissionId = ?",
                            new Object[]{parentEvent.replace("21:21:", "20:21:"), parent});
                    for (Fixture route : new Fixture[]{prep, combined, legacy}) {
                        route.bind(specimen, type, null, LATE_EAT_WALL_TIME, "2", registration);
                        assertEquals("Collection date unverified", route.row.testDate.getText().toString());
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
                        assertEquals("02-12-2026", route.row.testDate.getText().toString());
                    }
                }
            } finally {
                ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", original);
            }
        });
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
                assertCreatinineRow(fixture, first, "24-11-2026");
                fixture.bind(second.row, PrepTestResults.CRCL, null, second.projectedDate, "1", second.projectionSubmission);
                assertCreatinineRow(fixture, second, "01-12-2026");
                fixture.bind("screening-hep_b", PrepTestResults.HBV, null, LATE_EAT_WALL_TIME, "1", "registration");
                assertEquals("Collection date unverified", fixture.row.testDate.getText().toString());
                assertEquals(View.VISIBLE, fixture.row.itemView.findViewById(R.id.test_date_title).getVisibility());
                assertTrue(fixture.row.recordTestResults.getTag() instanceof CommonPersonObjectClient);
            }
        });
    }

    private static PrepCreatinineResults.Selection creatinineSelection(String row, LocalDate collection, String specimen) {
        PrepTestResults.Row projection = PrepTestResults.renderedCreatinine(
                CLIENT_ID, row, "revision-" + row, LATE_EAT_WALL_TIME, null);
        return new PrepCreatinineResults.Selection(projection, "visit-" + row, "source-" + row,
                specimen, collection, PrepCreatinineResults.CollectionProvenance.PROVIDER_DOCUMENTED,
                PrepCreatinineResults.SpecimenStatus.PENDING, null, null, false);
    }

    private static void assertCreatinineRow(Fixture fixture, PrepCreatinineResults.Selection selection, String day) {
        assertEquals(fixture.row.itemView.getContext().getString(org.smartregister.chw.hf.R.string.prep_creatinine_specimen_label,
                day, selection.specimenIdentifier), fixture.row.testDate.getText().toString());
        assertEquals(View.GONE, fixture.row.testResultsWrapper.getVisibility());
        assertEquals(View.VISIBLE, fixture.row.dueWrapper.getVisibility());
        Object tag = fixture.row.recordTestResults.getTag();
        assertSame(selection, ReflectionHelpers.getField(tag, "selection"));
        CommonPersonObjectClient client = ReflectionHelpers.getField(tag, "client");
        assertEquals(selection.row, client.getColumnmaps().get(DBConstants.KEY.ENTITY_ID));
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
        private final ActivityController<FragmentActivity> controller;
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

            controller = Robolectric.buildActivity(FragmentActivity.class).create();
            FragmentActivity activity = controller.get();
            fragment = prep ? new PrepFragment(context) : new LegacyFragment(context);
            Bundle arguments = new Bundle();
            arguments.putString(KvpHepatitisTestResultsFragment.BASE_ENTITY_ID, CLIENT_ID);
            arguments.putBoolean("INCLUDE_MARP", includeMarp);
            fragment.setArguments(arguments);
            activity.getSupportFragmentManager().beginTransaction().add(fragment, null).commitNow();
            fragment.tablename = TABLE;
            fragment.clientsView = new RecyclerView(activity);
            fragment.initializeAdapter(Collections.emptySet());
            assertSame(fragment.clientAdapter, fragment.clientsView.getAdapter());

            // Isolate the row binder from the rest of the register and its custom font resources.
            RelativeLayout item = new RelativeLayout(activity);
            addView(item, new TextView(activity), R.id.test_type);
            addView(item, new TextView(activity), R.id.test_date);
            addView(item, new TextView(activity), R.id.test_date_title);
            RelativeLayout results = new RelativeLayout(activity);
            addView(item, results, R.id.rlTestResultsWrapper);
            addView(results, new TextView(activity), R.id.result);
            RelativeLayout due = new RelativeLayout(activity);
            addView(item, due, R.id.due_button_wrapper);
            Button button = new Button(activity);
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

        CommonPersonObjectClient click(boolean edit, String formTitle) throws JSONException {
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
            assertEquals(formTitle, form.getJSONObject("step1").getString("title"));
            if (edit) {
                assertEquals(clicked.get(FORM_SUBMISSION_ID), form.getString(FORM_SUBMISSION_ID));
            } else {
                assertFalse(form.has(FORM_SUBMISSION_ID));
            }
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
