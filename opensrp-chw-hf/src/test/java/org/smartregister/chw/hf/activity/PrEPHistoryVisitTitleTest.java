package org.smartregister.chw.hf.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.ParameterizedRobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.annotation.Config;
import org.smartregister.chw.anc.AncLibrary;
import org.smartregister.chw.anc.domain.Visit;
import org.smartregister.chw.anc.domain.VisitDetail;
import org.smartregister.chw.anc.repository.VisitRepository;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.activity.PrEPPreferenceHistoryTest.HistoryActivity;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.util.LangUtils;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;

@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPHistoryVisitTitleTest {
    private static final String CLIENT = "synthetic-prep-history-client";
    private static final String STATUS = "prep_status";
    private static final String PRIMARY = "prep_status_not_discontinued";
    private static final String ALTERNATE = "prep_status_was_discontinued";
    private static final String VISIT_TYPE = "visit_type";
    private static final long FIRST_VISIT = 1_800_000_000_000L;
    private static final long DAY = 86_400_000L;

    private final String language;
    private final String initial;
    private final String followUp;
    private final String restart;
    private final String notInitiatedReason;
    private AncLibrary previousAncLibrary;

    @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
    public static Object[][] languages() {
        return new Object[][]{
                {"en", "PrEP Initial Visit", "PrEP Follow-up Visit", "PrEP Re-start Visit", "Out of stock"},
                {"sw", "Hudhurio la Kwanza la PrEP", "Hudhurio la Ufuatiliaji la PrEP",
                        "Hudhurio la Kuanza Tena PrEP", "Dawa zimeisha"},
        };
    }

    public PrEPHistoryVisitTitleTest(String language, String initial, String followUp, String restart,
                                    String notInitiatedReason) {
        this.language = language;
        this.initial = initial;
        this.followUp = followUp;
        this.restart = restart;
        this.notInitiatedReason = notInitiatedReason;
    }

    @Before
    public void prepareHistoryPresenter() throws Exception {
        AncLibrary library = mock(AncLibrary.class);
        VisitRepository repository = mock(VisitRepository.class);
        when(library.visitRepository()).thenReturn(repository);
        when(repository.getVisits(CLIENT, PrEP_FOLLOWUP_VISIT)).thenReturn(List.of());
        previousAncLibrary = swapAncLibrary(library);
    }

    @After
    public void restoreHistoryPresenter() throws Exception {
        swapAncLibrary(previousAncLibrary);
    }

    @Test
    public void showsEachSelectedVisitsTitleAndKeepsItsRecordedAnswersAndEditTarget() throws Exception {
        Visit initiated = visit("initiated", 0);
        savedEvent(initiated, "new_client", "initiated");
        // An adjacent visit can share the same service timestamp without sharing status or answers.
        Visit notInitiated = visit("not-initiated", 0);
        String reason = "reasons_not_initiating_prep";
        event(notInitiated, observation(VISIT_TYPE, "new_client"), observation(STATUS, "not_initiated"),
                observation(reason, "out_of_stock"));
        putDetail(notInitiated, reason, "out_of_stock", false);
        Visit continuing = visit("continuing", 1);
        savedEvent(continuing, "returning_client", "continuing");
        Visit discontinued = visit("discontinued", 2);
        savedEvent(discontinued, "returning_client", "discontinued_quit");
        Visit restarted = visit("restarted", 3);
        savedEvent(restarted, "returning_client", "re_start");
        HistoryActivity history = openHistory();
        List<Visit> visits = List.of(initiated, notInitiated, continuing, discontinued, restarted);
        LinearLayout cards = renderCards(history, visits);

        assertCard(cards.getChildAt(4), initiated, initial, View.GONE);
        assertCard(cards.getChildAt(3), notInitiated, initial, View.GONE);
        assertCard(cards.getChildAt(1), discontinued, followUp, View.GONE);
        assertCard(cards.getChildAt(2), continuing, followUp, View.GONE);
        assertCard(cards.getChildAt(0), restarted, restart, View.VISIBLE);
        assertTrue(hasAnswer(cards.getChildAt(3), notInitiatedReason));
        assertFalse(hasAnswer(cards.getChildAt(4), notInitiatedReason));
        assertCard(renderCards(history, visits).getChildAt(0), restarted, restart, View.VISIBLE);

        assertTrue(cards.getChildAt(0).findViewById(R.id.textview_edit).performClick());
        Intent edit = history.lastLaunch;
        assertEquals(PrEPVisitActivity.class.getName(), edit.getComponent().getClassName());
        assertEquals(CLIENT, edit.getStringExtra(BASE_ENTITY_ID));
        assertEquals(restarted.getVisitId(), edit.getStringExtra("prep_visit_id"));
        assertEquals(restarted.getFormSubmissionId(), edit.getStringExtra("prep_expected_submission_id"));
    }

    @Test
    public void readsExactProjectedAndLegacySelectors() throws Exception {
        Visit legacyMain = visit("legacy-main", 0);
        // Local detail JSON can be retained without the source event.
        putDetail(legacyMain, VISIT_TYPE, "new_client", true);
        putDetail(legacyMain, PRIMARY, "not_initiated", true);
        Visit legacyRestart = visit("legacy-alternate", 1);
        event(legacyRestart, observation(ALTERNATE, "re_start"));
        Visit flatRestart = visit("old-local-details", 2);
        putDetail(flatRestart, PRIMARY, "re_start", false);
        Visit sourceWins = visit("projected", 3);
        savedEvent(sourceWins, "returning_client", "re_start");
        putDetail(sourceWins, STATUS, "continuing", false);
        Visit canonicalWins = visit("canonical", 4);
        event(canonicalWins, observation(VISIT_TYPE, "new_client"), observation(STATUS, "initiated"),
                observation(ALTERNATE, "re_start"));
        HistoryActivity history = openHistory();
        LinearLayout cards = renderCards(history, List.of(legacyMain, legacyRestart, flatRestart, sourceWins,
                canonicalWins));

        assertCard(cards.getChildAt(3), legacyRestart, restart, View.GONE);
        assertCard(cards.getChildAt(0), canonicalWins, initial, View.VISIBLE);
        assertCard(cards.getChildAt(1), sourceWins, restart, View.GONE);
        assertCard(cards.getChildAt(2), flatRestart, restart, View.GONE);
        assertCard(cards.getChildAt(4), legacyMain, initial, View.GONE);
    }

    @Test
    public void keepsFallbackForMissingUnknownConflictingOrWrongVisitEvidence() throws Exception {
        Visit newOnly = visit("new-only", 0);
        putDetail(newOnly, VISIT_TYPE, "new_client", false);
        Visit returningNotInitiated = visit("returning", 1);
        savedEvent(returningNotInitiated, "returning_client", "not_initiated");
        Visit unknown = visit("unknown", 2);
        event(unknown, observation(VISIT_TYPE, "new_client"), observation(STATUS, "invented"),
                observation(ALTERNATE, "re_start"));
        Visit wrongRevision = visit("wrong-revision", 3);
        event(wrongRevision, observation(STATUS, "re_start"));
        wrongRevision.setFormSubmissionId("different-submission");
        putDetail(wrongRevision, STATUS, "re_start", true);
        Visit wrongOwner = visit("wrong-owner", 4);
        putDetail(wrongOwner, STATUS, "re_start", true).setVisitId(newOnly.getVisitId());
        Visit conflicting = visit("conflicting", 5);
        event(conflicting, observation(STATUS, "continuing"), observation(STATUS, "re_start"),
                observation(ALTERNATE, "re_start"));
        Visit conflictingAliases = visit("conflicting-aliases", 6);
        event(conflictingAliases, observation(PRIMARY, "continuing"), observation(ALTERNATE, "re_start"));
        Visit child = visit("child", 7);
        child.setVisitType("Synthetic test result");
        child.setParentVisitID(wrongOwner.getVisitId());
        event(child, observation(STATUS, "re_start"));

        List<Visit> visits = List.of(newOnly, returningNotInitiated, unknown, wrongRevision, wrongOwner,
                conflicting, conflictingAliases, child);
        LinearLayout cards = renderCards(openHistory(), visits);
        assertTrue(title(cards.getChildAt(0)).startsWith(child.getVisitType() + " 22-01-2027 "));
        for (int position = 1; position < cards.getChildCount(); position++) {
            Visit selected = visits.get(visits.size() - 1 - position);
            assertCard(cards.getChildAt(position), selected, followUp, position == 1 ? View.VISIBLE : View.GONE);
        }
    }

    private HistoryActivity openHistory() throws InterruptedException {
        LangUtils.saveLanguage(RuntimeEnvironment.getApplication(), language);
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
        assertEquals(List.of(), history.loaded);
        return history;
    }

    private LinearLayout renderCards(HistoryActivity history, List<Visit> visits) {
        return history.renderView(visits)
                .findViewById(org.smartregister.chw.core.R.id.linearLayoutHealthFacilityVisitDetails);
    }

    private static Visit visit(String id, int dayOffset) {
        Visit visit = new Visit();
        visit.setVisitId(id);
        visit.setBaseEntityId(CLIENT);
        visit.setFormSubmissionId("submission-" + id);
        visit.setVisitType(PrEP_FOLLOWUP_VISIT);
        visit.setDate(new Date(FIRST_VISIT + dayOffset * DAY));
        visit.setVisitDetails(new LinkedHashMap<>());
        return visit;
    }

    private static void savedEvent(Visit visit, String type, String status) throws JSONException {
        event(visit, observation(VISIT_TYPE, type), observation(STATUS, status));
        putDetail(visit, STATUS, status, false);
    }

    private static void event(Visit visit, JSONObject... answers) throws JSONException {
        visit.setJson(new JSONObject().put("baseEntityId", visit.getBaseEntityId())
                .put("formSubmissionId", visit.getFormSubmissionId()).put("eventType", visit.getVisitType())
                .put("obs", new JSONArray(List.of(answers))).toString());
    }

    private static JSONObject observation(String field, String code) throws JSONException {
        return new JSONObject().put("fieldCode", field).put("formSubmissionField", field)
                .put("fieldType", "concept").put("values", new JSONArray(List.of(code)));
    }

    private static VisitDetail putDetail(Visit visit, String field, String value, boolean hasJson) throws JSONException {
        VisitDetail detail = new VisitDetail();
        detail.setVisitId(visit.getVisitId());
        detail.setVisitKey(field);
        detail.setDetails(value);
        detail.setHumanReadable(value);
        if (hasJson) {
            detail.setJsonDetails(observation(field, value).toString());
        }
        visit.getVisitDetails().put(field, List.of(detail));
        return detail;
    }

    private void assertCard(View card, Visit visit, String heading, int editVisibility) {
        String day = PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime()).toString("dd-MM-yyyy");
        assertTrue(visit.getVisitId(), title(card).startsWith(heading + " " + day + " "));
        assertTrue(title(card), title(card).matches(".* [0-9]{2}:[0-9]{2}"));
        assertEquals(editVisibility, card.findViewById(R.id.textview_edit).getVisibility());
        // History displays the heading directly above the selected visit's answers in the same card.
        LinearLayout answers = card.findViewById(R.id.visit_details_layout);
        assertEquals(View.VISIBLE, answers.getVisibility());
    }

    private static String title(View card) {
        TextView title = card.findViewById(R.id.title);
        return title.getText().toString();
    }

    private static boolean hasAnswer(View card, String answer) {
        LinearLayout answers = card.findViewById(R.id.visit_details_layout);
        for (int index = 0; index < answers.getChildCount(); index++) {
            TextView row = (TextView) answers.getChildAt(index);
            if (row.getVisibility() == View.VISIBLE && row.getText().toString().endsWith("\n" + answer + "\n")) {
                return true;
            }
        }
        return false;
    }

    private static AncLibrary swapAncLibrary(AncLibrary library) throws ReflectiveOperationException {
        AncLibrary previous = ReflectionHelpers.getStaticField(AncLibrary.class, "instance");
        ReflectionHelpers.setStaticField(AncLibrary.class, "instance", library);
        return previous;
    }
}
