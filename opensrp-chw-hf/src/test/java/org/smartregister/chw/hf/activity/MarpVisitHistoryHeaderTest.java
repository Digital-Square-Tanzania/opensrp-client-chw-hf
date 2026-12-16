package org.smartregister.chw.hf.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.smartregister.chw.anc.domain.Visit;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.Constants;

import java.util.Date;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application.class, sdk = 28)
public class MarpVisitHistoryHeaderTest {
    @Test
    @Config(qualifiers = "sw-w240dp-mdpi")
    public void longKiswahiliTitlesAndDateWrapBesideHaririForAllFourServices() {
        assertHeaders("HARIRI");
    }

    @Test
    @Config(qualifiers = "en-w240dp-mdpi")
    public void englishHeadersWrapAndBehavioralEditReopensTheSelectedVisit() {
        Activity activity = assertHeaders("EDIT");
        Intent launched = Shadows.shadowOf(activity).getNextStartedActivity();
        assertEquals(KvpBehavioralServiceActivity.class.getName(), launched.getComponent().getClassName());
        assertEquals("synthetic-client", launched.getStringExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID));
        assertEquals("selected-visit", launched.getStringExtra("behavioral_history_visit_id"));
        assertTrue(launched.getBooleanExtra(Constants.ACTIVITY_PAYLOAD.EDIT_MODE, false));
    }

    @Test
    public void otherServicesEditRequiresItsSubmissionAndPassesTheRepositoryInstant() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        LayoutInflater inflater = historyInflater(activity);
        VisitRepository repository = mock(VisitRepository.class);
        Date date = new Date();
        Visit visit = visit(Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT, date, "other-services-visit");
        org.smartregister.chw.kvp.domain.Visit latest = new org.smartregister.chw.kvp.domain.Visit();
        latest.setVisitId(visit.getVisitId());
        latest.setFormSubmissionId("replaced-submission");
        latest.setDate(new Date(date.getTime() + 123));
        when(repository.getLatestVisit(visit.getBaseEntityId(), visit.getVisitType())).thenReturn(latest);

        View stale = inflater.inflate(R.layout.medical_history_visit, null);
        KvpMedicalHistoryActivity.bindVisitHeader(stale, activity, visit, repository);
        View staleEdit = stale.findViewById(R.id.textview_edit);
        assertEquals(View.GONE, staleEdit.getVisibility());
        assertFalse(staleEdit.performClick());

        latest.setFormSubmissionId(visit.getFormSubmissionId());
        View row = inflater.inflate(R.layout.medical_history_visit, null);
        KvpMedicalHistoryActivity.bindVisitHeader(row, activity, visit, repository);
        assertTrue(row.findViewById(R.id.textview_edit).performClick());
        Intent launched = Shadows.shadowOf(activity).getNextStartedActivity();
        assertEquals(KvpOtherServiceActivity.class.getName(), launched.getComponent().getClassName());
        assertEquals(visit.getVisitId(), launched.getStringExtra("other_services_visit_id"));
        assertEquals(visit.getFormSubmissionId(), launched.getStringExtra("other_services_submission_id"));
        assertEquals(latest.getDate().getTime(), launched.getLongExtra("other_services_visit_instant", -1));
    }

    private static Activity assertHeaders(String editLabel) {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        LayoutInflater inflater = historyInflater(activity);
        VisitRepository repository = mock(VisitRepository.class);
        Map<String, Integer> titles = Map.of(
                Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT, R.string.marp_biomedical_service_visit,
                Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT, R.string.marp_behavioral_service_visit,
                Constants.EVENT_TYPE.KVP_STRUCTURAL_SERVICE_VISIT, R.string.marp_structural_service_visit,
                Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT, R.string.marp_other_service_visit);
        Date date = new Date();

        for (Map.Entry<String, Integer> service : titles.entrySet()) {
            Visit visit = visit(service.getKey(), date, "selected-visit");
            org.smartregister.chw.kvp.domain.Visit latest = new org.smartregister.chw.kvp.domain.Visit();
            latest.setVisitId(visit.getVisitId());
            latest.setFormSubmissionId(visit.getFormSubmissionId());
            latest.setDate(date);
            when(repository.getLatestVisit(visit.getBaseEntityId(), visit.getVisitType())).thenReturn(latest);

            View row = inflater.inflate(R.layout.medical_history_visit, null);
            KvpMedicalHistoryActivity.bindVisitHeader(row, activity, visit, repository);
            row.measure(View.MeasureSpec.makeMeasureSpec(240, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            row.layout(0, 0, row.getMeasuredWidth(), row.getMeasuredHeight());

            TextView title = row.findViewById(R.id.title);
            TextView edit = row.findViewById(R.id.textview_edit);
            assertEquals(activity.getString(service.getValue()) + " " + org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory.clinicDay(date.getTime()).toString("dd-MM-yyyy"), title.getText().toString());
            assertTrue(title.getLineCount() > 1);
            assertEquals(title.length(), title.getLayout().getLineEnd(title.getLineCount() - 1));
            for (int i = 0; i < title.getLineCount(); i++) {
                assertEquals(0, title.getLayout().getEllipsisCount(i));
            }
            assertTrue(title.getBottom() <= ((View) title.getParent()).getHeight());
            assertEquals(View.VISIBLE, edit.getVisibility());
            assertEquals(editLabel, edit.getTransformationMethod().getTransformation(edit.getText(), edit).toString());
            assertTrue(title.getRight() <= edit.getLeft());
            if (Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT.equals(service.getKey())) {
                assertTrue(edit.performClick());
                View earlier = inflater.inflate(R.layout.medical_history_visit, null);
                KvpMedicalHistoryActivity.bindVisitHeader(earlier, activity,
                        visit(service.getKey(), date, "older-visit"), repository);
                View olderEdit = earlier.findViewById(R.id.textview_edit);
                assertEquals(View.GONE, olderEdit.getVisibility());
                assertFalse(olderEdit.performClick());
            }
        }
        return activity;
    }

    private static LayoutInflater historyInflater(Activity activity) {
        LayoutInflater inflater = LayoutInflater.from(activity).cloneInContext(activity);
        inflater.setFactory((name, context, attrs) -> name.endsWith("CustomFontTextView")
                ? new TextView(context, attrs) : null);
        return inflater;
    }

    private static Visit visit(String type, Date date, String id) {
        Visit visit = new Visit();
        visit.setVisitId(id);
        visit.setBaseEntityId("synthetic-client");
        visit.setVisitType(type);
        visit.setFormSubmissionId(id + "-submission");
        visit.setDate(date);
        return visit;
    }
}
