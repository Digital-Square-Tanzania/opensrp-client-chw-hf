package org.smartregister.chw.hf.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.shadows.ShadowLooper.idleMainLooper;
import static org.smartregister.chw.kvp.util.Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import android.app.Application;
import android.content.Intent;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.joda.time.DateTime;
import org.json.JSONException;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.anc.AncLibrary;
import org.smartregister.chw.anc.domain.Visit;
import org.smartregister.chw.anc.domain.VisitDetail;
import org.smartregister.chw.anc.repository.VisitDetailsRepository;
import org.smartregister.chw.anc.repository.VisitRepository;
import org.smartregister.chw.anc.util.NCUtils;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.domain.Event;
import org.smartregister.domain.Obs;
import org.smartregister.repository.AllSharedPreferences;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPHistoryDisplayTest {
    private static final String CLIENT = "synthetic-history-display";
    private static final DateTime VISIT_TIME = DateTime.parse("2026-12-09T21:15:43.123Z");
    private static final String STATUS = "prep_status";

    private final VisitRepository visits = mock(VisitRepository.class);
    private final VisitDetailsRepository details = mock(VisitDetailsRepository.class);
    private TimeZone originalTimeZone;

    @Before
    public void setUp() throws Exception {
        originalTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));

        AncLibrary anc = mock(AncLibrary.class);
        when(anc.visitRepository()).thenReturn(visits);
        when(anc.visitDetailsRepository()).thenReturn(details);
        setLibrary(AncLibrary.class, anc);

        KvpLibrary kvp = mock(KvpLibrary.class);
        when(kvp.visitRepository()).thenReturn(mock(org.smartregister.chw.kvp.repository.VisitRepository.class));
        setLibrary(KvpLibrary.class, kvp);
    }

    @After
    public void tearDown() throws Exception {
        TimeZone.setDefault(originalTimeZone);
        setLibrary(AncLibrary.class, null);
        setLibrary(KvpLibrary.class, null);
    }

    @Test
    @Config(qualifiers = "sw")
    public void rendersEnglishHistoryOnKiswahiliAndroid() throws Exception {
        verifyHistory("en", "sw", "PrEP Follow-up Visit", "Thursday, December 10, 2026", "Discontinued/Quit",
                List.of("PrEP status in this visit\nNot initiated", "Service provision site\nFacility",
                        "Kidney disease\nHas no kidney disease", "Tested for Serum Creatinine (CrCL)\nNo",
                        "Symptoms of acute HIV infection\nNo", "Tested for HCV\nYes", "Tested for HBV\nNo",
                        "Is the client using medicine/drugs which affect kidney (Nephrotoxic drugs)\nNo"));
    }

    @Test
    @Config(qualifiers = "en")
    public void rendersKiswahiliHistoryOnEnglishAndroid() throws Exception {
        verifyHistory("sw", "en", "Hudhurio la ufuatiliaji wa PrEP", "Alhamisi, 10 Desemba 2026", "Ameacha",
                List.of("Hali ya PrEP katika hudhurio\nHajaanza", "Mahali\nKituo cha kutolea huduma za afya",
                        "Ugonjwa wa figo\nHana ugonjwa wa figo", "Amefanyiwa kipimo cha kreatinini katika damu (CrCl)\nHapana",
                        "Dalili za maambukizi mapya ya VVU\nHapana", "Amefanyiwa kipimo cha HCV\nNdiyo",
                        "Amefanyiwa kipimo cha HBV\nHapana", "Je, mteja anatumia dawa zinazoathiri figo?\nHapana"));
    }

    private void verifyHistory(String appLanguage, String androidLanguage, String visitTitle, String clinicDate,
                               String adjacentStatus, List<String> expectedRows) throws Exception {
        Application application = RuntimeEnvironment.getApplication();
        assertEquals(androidLanguage, application.getResources().getConfiguration().getLocales().get(0).getLanguage());
        new AllSharedPreferences(PreferenceManager.getDefaultSharedPreferences(application))
                .saveLanguagePreference(appLanguage);

        Visit older = seed("older", VISIT_TIME.minusDays(7),
                observation(STATUS, "discontinued_quit"), observation("reasons_stopping_prep", "poor_adherence"));
        Visit selected = seed("selected", VISIT_TIME,
                observation(STATUS, "not_initiated"), observation("place", "facility"),
                observation("kidney_disease", "no_disease"), observation("tested_crcl", "no"),
                observation("acute_hiv", "no"), observation("tested_hcv", "yes"),
                observation("tested_hbv", "no"), observation("nephrotoxic_drugs", "no"),
                observation("hbv_results", "negative"), observation("hcv_results", "positive"));
        String selectedEvent = selected.getJson();
        when(visits.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)).thenReturn(List.of(selected, older));

        PrEPPreferenceHistoryTest.HistoryActivity history =
                Robolectric.buildActivity(PrEPPreferenceHistoryTest.HistoryActivity.class).get();
        MemberObject member = new MemberObject();
        member.setBaseEntityId(CLIENT);
        PrEPMedicalHistoryActivity.startMe(history, member);
        history.initializePresenter();
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (history.loaded == null && System.nanoTime() < deadline) {
            idleMainLooper();
            Thread.sleep(10);
        }
        assertNotNull("History presenter returned no visits", history.loaded);
        assertEquals(appLanguage, history.getResources().getConfiguration().getLocales().get(0).getLanguage());
        LinearLayout rows = history.renderView(history.loaded)
                .findViewById(org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails);
        assertEquals(2, rows.getChildCount());
        assertEquals("older", history.loaded.get(0).getVisitId());
        assertEquals("selected", history.loaded.get(1).getVisitId());

        View selectedRow = rows.getChildAt(0);
        View olderRow = rows.getChildAt(1);
        String header = title(selectedRow);
        List<String> rendered = details(selectedRow);
        List<String> olderDetails = details(olderRow);
        System.out.println("History " + appLanguage + "/" + androidLanguage + " " + header
                + " | " + String.join(" | ", rendered).replace("\n", " / "));
        System.out.println("Adjacent " + appLanguage + "/" + androidLanguage + " " + title(olderRow)
                + " | " + String.join(" | ", olderDetails).replace("\n", " / "));

        assertEquals(View.GONE, olderRow.findViewById(R.id.textview_edit).getVisibility());
        assertTrue(selectedRow.findViewById(R.id.textview_edit).performClick());
        Intent edit = history.lastLaunch;
        assertEquals(PrEPVisitActivity.class.getName(), edit.getComponent().getClassName());
        assertEquals(CLIENT, edit.getStringExtra(BASE_ENTITY_ID));
        assertEquals("selected", edit.getStringExtra(PrEPVisitActivity.VISIT_ID));
        assertEquals("submission-selected", edit.getStringExtra(PrEPVisitActivity.SUBMISSION_ID));
        assertEquals(PrEPVisitActivity.HISTORY_EDIT_REQUEST, history.lastRequest);
        assertEquals(VISIT_TIME.toDate(), history.loaded.get(1).getDate());
        assertEquals(VISIT_TIME.toDate(), selected.getDate());
        assertEquals(selectedEvent, selected.getJson());
        assertEquals("not_initiated", history.loaded.get(1).getVisitDetails().get(STATUS).get(0).getDetails());

        assertTrue(olderDetails.toString(), olderDetails.stream().anyMatch(row -> row.endsWith("\n" + adjacentStatus)));
        assertTrue(rendered.toString(), rendered.containsAll(expectedRows));
        assertTrue(rendered.toString(), rendered.contains("HCV results:\nPositive"));
        assertTrue(rendered.toString(), rendered.contains("HBV results:\nNegative"));
        assertTrue(header, header.startsWith(visitTitle + " " + clinicDate));
        assertTrue(header, header.contains(":15:43") && header.endsWith("EAT"));
    }

    private Visit seed(String id, DateTime time, Obs... observations) throws JSONException {
        Event event = new Event().withBaseEntityId(CLIENT).withFormSubmissionId("submission-" + id)
                .withEventType(PrEP_FOLLOWUP_VISIT).withEventDate(time);
        for (Obs observation : observations) {
            event.addObs(observation);
        }
        Visit visit = NCUtils.eventToVisit(event);
        visit.setVisitId(id);
        List<VisitDetail> stored = new ArrayList<>();
        for (List<VisitDetail> group : visit.getVisitDetails().values()) {
            for (VisitDetail detail : group) {
                detail.setVisitId(id);
                stored.add(detail);
            }
        }
        visit.setVisitDetails(null);
        when(details.getVisits(id)).thenReturn(stored);
        return visit;
    }

    private static Obs observation(String field, String code) {
        return new Obs().withFormSubmissionField(field).withFieldCode(field).withFieldType("concept")
                .withFieldDataType("text").withValues(new ArrayList<>(List.of(code)))
                .withHumanReadableValues(new ArrayList<>());
    }

    private static String title(View row) {
        return ((TextView) row.findViewById(R.id.title)).getText().toString();
    }

    private static List<String> details(View row) {
        LinearLayout layout = row.findViewById(R.id.visit_details_layout);
        List<String> rendered = new ArrayList<>();
        for (int index = 0; index < layout.getChildCount(); index++) {
            TextView detail = (TextView) layout.getChildAt(index);
            if (detail.getVisibility() == View.VISIBLE && detail.length() != 0) {
                rendered.add(detail.getText().toString().trim());
            }
        }
        return rendered;
    }

    private static void setLibrary(Class<?> type, Object instance) throws Exception {
        Field field = type.getDeclaredField("instance");
        field.setAccessible(true);
        field.set(null, instance);
    }
}
