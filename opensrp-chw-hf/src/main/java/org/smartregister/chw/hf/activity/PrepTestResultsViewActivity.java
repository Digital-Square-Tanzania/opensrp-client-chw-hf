package org.smartregister.chw.hf.activity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import com.vijay.jsonwizard.constants.JsonFormConstants;
import com.vijay.jsonwizard.domain.Form;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONObject;
import org.smartregister.chw.core.utils.CoreJsonFormUtils;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.dao.PrepCreatinineResults;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.hf.fragment.PrepHepatitisTestResultsFragment;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.activity.BaseTestResultsViewActivity;
import org.smartregister.chw.kvp.fragment.BaseTestResultsFragment;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.DBConstants;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.chw.kvp.util.PrEPHepatitisSpecimens;
import org.smartregister.chw.kvp.util.PrEPMarpHepatitis;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.domain.Obs;
import org.smartregister.domain.db.EventClient;
import org.smartregister.family.util.Utils;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.sync.ClientProcessorForJava;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import timber.log.Timber;

public class PrepTestResultsViewActivity extends BaseTestResultsViewActivity {
    private static final String INCLUDE_MARP = "INCLUDE_MARP";
    private static final String TEST_TYPE = "TEST_TYPE";
    private static final String SELECTED_SUBMISSION_ID = "SELECTED_SUBMISSION_ID";
    private static final String SELECTED_MARP_LINK = "SELECTED_MARP_LINK";
    private static final String SELECTED_CREATININE_DATE = "SELECTED_CREATININE_DATE";
    private static final String SELECTED_CREATININE_CATEGORY = "SELECTED_CREATININE_CATEGORY";
    private static final String SELECTED_CREATININE_SPECIMEN = "SELECTED_CREATININE_SPECIMEN";

    private String baseEntityId;
    private boolean includeMarp;
    private boolean restoring;

    public static void startList(Context context, String clientId, boolean includeMarp) {
        Intent intent = new Intent(context, PrepTestResultsViewActivity.class);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID, clientId);
        intent.putExtra(INCLUDE_MARP, includeMarp);
        context.startActivity(intent);
    }

    public static void startResultsForm(Context context, JSONObject form, PrepTestResults.Row row) {
        startResultsForm(context, form, row, null);
    }

    public static void startResultsForm(Context context, JSONObject form, PrepTestResults.Row row,
                                        PrepCreatinineResults.Selection specimen) {
        Intent intent = new Intent(context, PrepTestResultsViewActivity.class);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.KVP_FORM_NAME, form.toString());
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID, row.clientId);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.PARENT_FORM_ENTITY_ID, row.rowId);
        intent.putExtra(TEST_TYPE, row.type);
        intent.putExtra(SELECTED_SUBMISSION_ID, row.submissionId);
        intent.putExtra(SELECTED_MARP_LINK, row.marpLink);
        if (row.isCreatinine()) {
            intent.putExtra(SELECTED_CREATININE_DATE, row.date);
            intent.putExtra(SELECTED_CREATININE_CATEGORY, row.result);
            if (specimen != null) {
                intent.putExtra(SELECTED_CREATININE_SPECIMEN, specimen);
            }
        }
        context.startActivity(intent);
    }

    public static int title(String clientId, boolean includeMarp) {
        if (includeMarp) {
            return R.string.marp_hepatitis_test_results_title;
        }
        return PrepTestResults.hasCreatinine(clientId) ? R.string.prep_test_results
                : R.string.prep_hepatitis_test_results;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        restoring = savedInstanceState != null;
        super.onCreate(savedInstanceState);
    }

    @Override
    public BaseTestResultsFragment getBaseFragment() {
        return PrepHepatitisTestResultsFragment.newInstance(baseEntityId, includeMarp);
    }

    @Override
    protected void onCreation() {
        String json = getIntent().getStringExtra(Constants.ACTIVITY_PAYLOAD.KVP_FORM_NAME);
        baseEntityId = getIntent().getStringExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID);
        includeMarp = getIntent().getBooleanExtra(INCLUDE_MARP, false);

        if (StringUtils.isBlank(baseEntityId)) {
            finish();
        } else if (StringUtils.isBlank(json)) {
            super.onCreation();
            findViewById(R.id.back).setOnClickListener(view -> finish());
        } else if (!restoring) {
            try {
                startFormActivity(new JSONObject(json));
            } catch (Exception e) {
                Timber.e(e);
                showSaveError();
                finish();
            }
        }
    }

    @Override
    public void startFormActivity(JSONObject jsonObject) {
        Intent intent = new Intent(this, Utils.metadata().familyMemberFormActivity);
        intent.putExtra(Constants.JSON_FORM_EXTRA.JSON, jsonObject.toString());

        Form form = new Form();
        form.setName(getString(R.string.prep_test_results));
        form.setActionBarBackground(org.smartregister.chw.core.R.color.family_actionbar);
        form.setNavigationBackground(org.smartregister.chw.core.R.color.family_navigation);
        form.setHomeAsUpIndicator(org.smartregister.chw.core.R.mipmap.ic_cross_white);
        form.setPreviousLabel(getString(org.smartregister.chw.core.R.string.back));
        intent.putExtra(JsonFormConstants.JSON_FORM_KEY.FORM, form);

        startActivityForResult(intent, Constants.REQUEST_CODE_GET_JSON);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != Constants.REQUEST_CODE_GET_JSON) {
            return;
        }
        if (resultCode == Activity.RESULT_OK) {
            try {
                saveResult(data == null ? null : data.getStringExtra(Constants.JSON_FORM_EXTRA.JSON));
            } catch (PrepCreatinineResults.WriterUnavailable e) {
                Toast.makeText(this, R.string.prep_creatinine_waiting_unavailable, Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                if (getIntent().hasExtra(SELECTED_CREATININE_SPECIMEN)) {
                    Timber.w("Could not save the selected creatinine result (%s)", e.getClass().getSimpleName());
                } else {
                    Timber.e(e);
                }
                showSaveError();
            }
        }
        finish();
    }

    private void saveResult(String json) throws Exception {
        String rowId = getIntent().getStringExtra(Constants.ACTIVITY_PAYLOAD.PARENT_FORM_ENTITY_ID);
        String type = getIntent().getStringExtra(TEST_TYPE);
        String selectedSubmissionId = getIntent().getStringExtra(SELECTED_SUBMISSION_ID);
        String selectedMarpLink = getIntent().getStringExtra(SELECTED_MARP_LINK);
        if (getIntent().hasExtra(SELECTED_CREATININE_SPECIMEN)) {
            PrepCreatinineResults.Selection selected = (PrepCreatinineResults.Selection)
                    getIntent().getSerializableExtra(SELECTED_CREATININE_SPECIMEN);
            if (selected == null || !PrepTestResults.CRCL.equals(type) || selectedMarpLink != null
                    || !Objects.equals(baseEntityId, selected.client) || !Objects.equals(rowId, selected.row)
                    || !Objects.equals(selectedSubmissionId, selected.projectionSubmission)) {
                throw new IllegalStateException("The creatinine form selection changed");
            }
            PrepCreatinineResults.save(PrepCreatinineResults.store(this),
                    (client, row) -> PrepTestResults.find(client, row, PrepTestResults.CRCL), selected,
                    new JSONObject(json), PrEPScreeningHivHistory.clinicDay(),
                    PrepCreatinineResults.registration(baseEntityId));
            return;
        }
        ClientProcessorForJava processor = NCUtil.getClientProcessorForJava();
        synchronized (processor) {
            PrepTestResults.Row row = findSelection(rowId, type, selectedMarpLink);
            if (row == null || !Objects.equals(selectedSubmissionId, row.submissionId)
                    || (row.marpLink != null && !row.canRecordLinkedMarpResult())) {
                throw new IllegalStateException("The selected test changed or is unavailable for editing");
            }
            if (row.isCreatinine() && PrepCreatinineResults.readSelected(
                    PrepCreatinineResults.store(this), row) != null) {
                throw new IllegalStateException("Reopen the exact creatinine editor before saving");
            }
            if (row.isCreatinine() && (!row.canEditCreatinineCategory()
                    || !row.matchesCreatinineSelection(selectedSubmissionId,
                    getIntent().getStringExtra(SELECTED_CREATININE_DATE),
                    getIntent().getStringExtra(SELECTED_CREATININE_CATEGORY)))) {
                throw new IllegalStateException("The selected creatinine result cannot be edited");
            }
            String answer = CoreJsonFormUtils.getValue(new JSONObject(json), row.answerKey());
            if (!row.accepts(answer)) {
                throw new IllegalArgumentException("Missing or invalid PrEP test result");
            }
            if (answer.equals(row.result)) {
                return;
            }
            if (PrEPHepatitisSpecimens.isLocalSubmission(row.submissionId)) {
                PrEPHepatitisSpecimens.recordLocalResult(
                        KvpLibrary.getInstance().visitRepository().getWritableDatabase(),
                        row.rowId, row.clientId, row.type, row.submissionId, answer);
                return;
            }
            AllSharedPreferences preferences = org.smartregister.util.Utils.getAllSharedPreferences();
            Event event = row.linkResult(org.smartregister.chw.pmtct.util.JsonFormUtils.processJsonForm(
                    preferences, json, row.resultTable()), answer);

            List<String> ids = Collections.singletonList(event.getFormSubmissionId());
            List<EventClient> queued = NCUtil.getSyncHelper().getEvents(ids);
            if (queued.isEmpty()) {
                NCUtil.addEvent(preferences, event);
                queued = NCUtil.getSyncHelper().getEvents(ids);
            }
            if (!matchesSelection(row, answer, queued)) {
                throw new IllegalStateException("Could not read the queued test result");
            }
            processor.processClient(queued);

            PrepTestResults.Row saved = findSelection(rowId, type, selectedMarpLink);
            if (saved == null || !event.getFormSubmissionId().equals(saved.submissionId)
                    || !answer.equals(saved.result) || (row.isCreatinine() && !Objects.equals(row.date, saved.date))) {
                throw new IllegalStateException("The saved test result could not be verified");
            }
        }
    }

    private PrepTestResults.Row findSelection(String rowId, String type, String marpLink) {
        if (marpLink == null) {
            return PrepTestResults.find(baseEntityId, rowId, type);
        }
        PrepTestResults.Row row = PrepTestResults.findLinkedMarp(baseEntityId, rowId, type);
        return row != null && marpLink.equals(row.marpLink) ? row : null;
    }

    private boolean matchesSelection(PrepTestResults.Row row, String answer, List<EventClient> queued) {
        if (queued.size() != 1) {
            return false;
        }
        org.smartregister.domain.Event event = queued.get(0).getEvent();
        boolean matchesRow = event != null && row.clientId.equals(event.getBaseEntityId())
                && row.eventType().equals(event.getEventType()) && event.getObs() != null
                && event.getObs().stream().anyMatch(obs -> DBConstants.KEY.VISIT_ID.equals(obs.getFieldCode())
                        && row.rowId.equals(obs.getValue()))
                && event.getObs().stream().anyMatch(obs -> DBConstants.KEY.HEPATITIS_TEST_TYPE.equals(obs.getFieldCode())
                        && row.type.equals(obs.getValue()));
        if (matchesRow && row.isCreatinine()) {
            return row.resultTable().equals(event.getEntityType())
                    && hasExactObservation(event, DBConstants.KEY.VISIT_ID, row.rowId)
                    && hasExactObservation(event, DBConstants.KEY.HEPATITIS_TEST_TYPE, row.type)
                    && hasExactObservation(event, DBConstants.KEY.TEST_DATE, row.date)
                    && hasExactObservation(event, DBConstants.KEY.HEP_TEST_RESULTS, answer);
        }
        if (!matchesRow || row.marpLink == null) {
            return matchesRow;
        }
        return row.resultTable().equals(event.getEntityType())
                && event.getDetails() != null
                && row.marpLink.equals(event.getDetails().get(PrEPMarpHepatitis.key(row.type)))
                && event.getObs().stream().anyMatch(obs -> DBConstants.KEY.HEP_TEST_RESULTS.equals(obs.getFieldCode())
                        && answer.equals(obs.getValue()));
    }

    private boolean hasExactObservation(org.smartregister.domain.Event event, String fieldCode, String value) {
        List<Obs> observations = event.getObs().stream()
                .filter(obs -> fieldCode.equals(obs.getFieldCode()))
                .collect(Collectors.toList());
        return StringUtils.isBlank(value) ? observations.isEmpty()
                : observations.size() == 1 && value.equals(observations.get(0).getValue());
    }

    private void showSaveError() {
        Toast.makeText(this, R.string.prep_test_result_save_error, Toast.LENGTH_LONG).show();
    }
}
