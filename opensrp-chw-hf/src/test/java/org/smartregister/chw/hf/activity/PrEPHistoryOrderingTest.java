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
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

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
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.activity.PrEPPreferenceHistoryTest.HistoryActivity;
import org.smartregister.chw.hf.interactor.PrEPMedicalHistoryInteractor;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.util.LangUtils;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28, qualifiers = "en")
public class PrEPHistoryOrderingTest {
    private static final String CLIENT = "synthetic-client";
    private static final long DECEMBER = Instant.parse("2026-12-10T08:00:00Z").toEpochMilli();
    private static final long JANUARY = DECEMBER + 2_764_800_711L;
    private static final String APPOINTMENT = "next_visit_date";
    private final VisitRepository visits = mock(VisitRepository.class);
    private final VisitDetailsRepository details = mock(VisitDetailsRepository.class);
    private final org.smartregister.chw.kvp.repository.VisitRepository drafts =
            mock(org.smartregister.chw.kvp.repository.VisitRepository.class);
    private Object originalAnc;
    private Object originalKvp;

    @Before
    public void installRepositories() throws Exception {
        AncLibrary anc = mock(AncLibrary.class);
        when(anc.visitRepository()).thenReturn(visits);
        when(anc.visitDetailsRepository()).thenReturn(details);
        originalAnc = swapLibrary(AncLibrary.class, anc);
        KvpLibrary kvp = mock(KvpLibrary.class);
        when(kvp.visitRepository()).thenReturn(drafts);
        when(kvp.getSourceDateFormat()).thenReturn("dd-MM-yyyy");
        when(kvp.getSaveDateFormat()).thenReturn("yyyy-MM-dd");
        originalKvp = swapLibrary(KvpLibrary.class, kvp);
    }

    @After
    public void restoreRepositories() throws Exception {
        swapLibrary(AncLibrary.class, originalAnc);
        swapLibrary(KvpLibrary.class, originalKvp);
    }

    @Test
    public void sortsRecordedLongGapInBothInputOrders() {
        Visit older = visit("december", DECEMBER, "13-12-2026");
        Visit newer = visit("january", JANUARY, "14-01-2028");

        assertOrder(List.of(older, newer), "december", "january");
        assertOrder(List.of(newer, older), "december", "january");
    }

    @Test
    public void sortsShortAndSameDayGapsAndKeepsTiedRevisionPrecedence() {
        Visit yesterday = visit("yesterday", DECEMBER - 86_400_000L, "11-12-2026");
        Visit olderSameDay = visit("earlier", DECEMBER - 1, "12-12-2026");
        Visit firstTie = visit("first-tie", DECEMBER, "13-12-2026");
        Visit lastTie = visit("last-tie", DECEMBER, "14-12-2026");

        assertOrder(List.of(firstTie, olderSameDay, lastTie, yesterday),
                "yesterday", "earlier", "first-tie", "last-tie");
        assertOrder(List.of(lastTie, yesterday, firstTie, olderSameDay),
                "yesterday", "earlier", "last-tie", "first-tie");
    }

    @Test
    public void rendersLatestFirstWithExactEditAndKeepsOlderSummariesReadOnly() throws Exception {
        Visit november = visit("november", Instant.parse("2026-11-30T08:00:00Z").toEpochMilli(), "01-12-2026");
        november.setFormSubmissionId(null);
        Visit december8 = visit("december-8", DECEMBER - 2 * 86_400_000L, "07-01-2027");
        Visit december9 = visit("december-9", DECEMBER - 86_400_000L, "13-12-2026");
        Visit december10 = visit("december-10", DECEMBER, "20-12-2026");
        Visit january = visit("january", JANUARY, "14-01-2028");
        Visit draft = visit("draft", JANUARY + 86_400_000L, "16-01-2028");
        when(drafts.isPrEPVisitDraft("draft")).thenReturn(true);
        when(visits.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT))
                .thenReturn(List.of(november, december8, december9, december10, january, draft));

        LangUtils.saveLanguage(RuntimeEnvironment.getApplication(), "en");
        HistoryActivity history = Robolectric.buildActivity(HistoryActivity.class).get();
        MemberObject member = new MemberObject();
        member.setBaseEntityId(CLIENT);
        PrEPMedicalHistoryActivity.startMe(history, member);
        history.initializePresenter();
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (history.loaded == null && System.nanoTime() < deadline) {
            idleMainLooper();
            Thread.sleep(10);
        }
        assertNotNull("History presenter did not deliver rows", history.loaded);
        View rendered = history.renderView(history.loaded);
        LinearLayout rows = rendered.findViewById(org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails);
        assertEquals(5, rows.getChildCount());
        assertRow(rows.getChildAt(0), january, "14-01-2028", View.VISIBLE);
        assertRow(rows.getChildAt(1), december10, "20-12-2026", View.GONE);
        assertRow(rows.getChildAt(2), december9, "13-12-2026", View.GONE);
        assertRow(rows.getChildAt(3), december8, "07-01-2027", View.GONE);
        assertRow(rows.getChildAt(4), november, "01-12-2026", View.GONE);

        assertTrue(rows.getChildAt(0).findViewById(R.id.textview_edit).performClick());
        Intent launch = history.lastLaunch;
        assertEquals(PrEPVisitActivity.class.getName(), launch.getComponent().getClassName());
        assertEquals(CLIENT, launch.getStringExtra(BASE_ENTITY_ID));
        assertEquals(january.getVisitId(), launch.getStringExtra("prep_visit_id"));
        assertEquals(january.getFormSubmissionId(), launch.getStringExtra("prep_expected_submission_id"));
        assertTrue(launch.getBooleanExtra("prep_history_edit", false));
    }

    private void assertOrder(List<Visit> input, String... expectedIds) {
        when(visits.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)).thenReturn(input);
        assertEquals(List.of(expectedIds), PrEPMedicalHistoryInteractor.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)
                .stream().map(Visit::getVisitId).collect(Collectors.toList()));
    }

    private Visit visit(String visitId, long instant, String appointment) {
        Visit visit = new Visit();
        visit.setBaseEntityId(CLIENT);
        visit.setVisitType(PrEP_FOLLOWUP_VISIT);
        visit.setVisitId(visitId);
        visit.setFormSubmissionId("submission-" + visitId);
        visit.setDate(new Date(instant));
        VisitDetail detail = new VisitDetail();
        detail.setVisitId(visitId);
        detail.setVisitKey(APPOINTMENT);
        detail.setDetails(appointment);
        detail.setHumanReadable(appointment);
        when(details.getVisits(visitId)).thenReturn(List.of(detail));
        return visit;
    }

    private static void assertRow(View row, Visit visit, String appointment, int editVisibility) {
        TextView title = row.findViewById(R.id.title);
        String day = PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime()).toString("dd-MM-yyyy");
        assertTrue(title.getText().toString().startsWith("PrEP Follow-up Visit " + day + " "));
        assertEquals(editVisibility, row.findViewById(R.id.textview_edit).getVisibility());
        LinearLayout fields = row.findViewById(R.id.visit_details_layout);
        List<String> visible = new ArrayList<>();
        for (int index = 0; index < fields.getChildCount(); index++) {
            TextView field = (TextView) fields.getChildAt(index);
            if (field.getVisibility() == View.VISIBLE && field.length() > 0) {
                visible.add(field.getText().toString());
            }
        }
        assertEquals(List.of("PrEP Other Services", "Next Appointment Date:\n" + appointment + "\n"), visible);
    }

    private static Object swapLibrary(Class<?> type, Object value) throws Exception {
        Field instance = type.getDeclaredField("instance");
        instance.setAccessible(true);
        Object previous = instance.get(null);
        instance.set(null, value);
        return previous;
    }
}
