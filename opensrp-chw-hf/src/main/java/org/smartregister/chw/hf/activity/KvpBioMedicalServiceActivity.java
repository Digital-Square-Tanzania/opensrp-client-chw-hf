package org.smartregister.chw.hf.activity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import com.vijay.jsonwizard.constants.JsonFormConstants;
import com.vijay.jsonwizard.domain.Form;

import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.core.task.RunnableTask;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.interactor.KvpBioMedicalServiceInteractor;
import org.smartregister.chw.hf.schedulers.HfScheduleTaskExecutor;
import org.smartregister.chw.hf.utils.MarpHts;
import org.smartregister.chw.hf.utils.MarpPep;
import org.smartregister.chw.kvp.activity.BaseKvpVisitActivity;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.chw.kvp.presenter.BaseKvpVisitPresenter;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.family.util.JsonFormUtils;
import org.smartregister.family.util.Utils;
import org.smartregister.util.LangUtils;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

import timber.log.Timber;

public class KvpBioMedicalServiceActivity extends BaseKvpVisitActivity {

    private static final String SELECTED_VISIT_ID = "biomedical_visit_id";
    private static final String SELECTED_SUBMISSION_ID = "biomedical_submission_id";
    private static final String DRAFT_INSTANT = "biomedical_draft_instant";
    private static final String DRAFT_UPDATED_AT = "biomedical_draft_updated_at";
    private KvpBioMedicalServiceInteractor biomedicalInteractor;

    public static void startKvpBioMedicalServiceActivity(Activity activity, String baseEntityId,
                                                       String visitId, String submissionId) {
        Intent intent = visitIntent(activity, baseEntityId, true);
        intent.putExtra(SELECTED_VISIT_ID, visitId);
        intent.putExtra(SELECTED_SUBMISSION_ID, submissionId);
        activity.startActivity(intent);
    }

    public static void startServiceVisit(Activity activity, String baseEntityId, Visit draft) {
        Intent intent = visitIntent(activity, baseEntityId, false);
        if (draft != null) {
            intent.putExtra(SELECTED_VISIT_ID, draft.getVisitId());
            intent.putExtra(DRAFT_INSTANT, draft.getDate().getTime());
            intent.putExtra(DRAFT_UPDATED_AT, draft.getUpdatedAt().getTime());
        }
        activity.startActivity(intent);
    }

    private static Intent visitIntent(Activity activity, String baseEntityId, boolean editMode) {
        Intent intent = new Intent(activity, KvpBioMedicalServiceActivity.class);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID, baseEntityId);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.EDIT_MODE, editMode);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.PROFILE_TYPE, Constants.PROFILE_TYPES.KVP_PROFILE);
        return intent;
    }

    @Override
    protected void registerPresenter() {
        Intent intent = getIntent();
        biomedicalInteractor = new KvpBioMedicalServiceInteractor(getEditMode(),
                intent.getStringExtra(SELECTED_VISIT_ID), intent.getStringExtra(SELECTED_SUBMISSION_ID),
                intent.hasExtra(DRAFT_INSTANT) ? intent.getLongExtra(DRAFT_INSTANT, 0) : null,
                intent.hasExtra(DRAFT_UPDATED_AT) ? intent.getLongExtra(DRAFT_UPDATED_AT, 0) : null);
        presenter = new BaseKvpVisitPresenter(memberObject, this, biomedicalInteractor);
    }

    @Override
    public void startFormActivity(JSONObject jsonForm) {
        Form form = new Form();
        form.setActionBarBackground(org.smartregister.chw.core.R.color.family_actionbar);
        form.setWizard(false);

        boolean isHts = MarpHts.ENCOUNTER_TYPE.equals(jsonForm.optString("encounter_type"));
        if (isHts) {
            try {
                jsonForm = biomedicalInteractor.prepareHtsForm(jsonForm);
            } catch (JSONException e) {
                Timber.e(e, "Unable to display the MARP HTS suggestion");
            }
        } else if (MarpPep.ENCOUNTER_TYPE.equals(jsonForm.optString("encounter_type"))) {
            try {
                jsonForm = biomedicalInteractor.preparePepForm(jsonForm);
            } catch (JSONException e) {
                Timber.e(e, "Unable to display the saved MARP PEP assessment");
            }
        }
        Class<?> formActivity = isHts ? MarpHtsFormActivity.class : Utils.metadata().familyMemberFormActivity;
        Intent intent = new Intent(this, formActivity);
        intent.putExtra(org.smartregister.family.util.Constants.JSON_FORM_EXTRA.JSON, jsonForm.toString());
        intent.putExtra(org.smartregister.family.util.Constants.WizardFormActivity.EnableOnCloseDialog, false);
        intent.putExtra(JsonFormConstants.JSON_FORM_KEY.FORM, form);
        startActivityForResult(intent, JsonFormUtils.REQUEST_CODE_GET_JSON);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == Constants.REQUEST_CODE_GET_JSON && resultCode == RESULT_OK && data != null
                && getString(R.string.kvp_pep_assesment).equals(current_action)) {
            biomedicalInteractor.onPepFormSaved();
            redrawVisitUI();
        }
    }

    @Override
    public void submittedAndClose() {
        Runnable runnable = () -> HfScheduleTaskExecutor.getInstance().execute(memberObject.getBaseEntityId(), Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT, new Date());
        Utils.startAsyncTask(new RunnableTask(runnable), null);
        super.submittedAndClose();
    }

    @Override
    protected void attachBaseContext(Context base) {
        // get language from prefs
        String lang = LangUtils.getLanguage(base.getApplicationContext());
        super.attachBaseContext(LangUtils.setAppLocale(base, lang));
    }

    @Override
    public void redrawHeader(MemberObject memberObject) {
        tvTitle.setText(R.string.bio_medical_services);
    }

    @Override
    public void initializeActions(LinkedHashMap<String, BaseKvpVisitAction> map) {
        actionList.clear();

        // Keep the prerequisite rows first when actions are restored or rebuilt.
        if (map.containsKey(getString(R.string.kvp_client_status))) {
            BaseKvpVisitAction clientStatusAction = map.get(getString(R.string.kvp_client_status));
            actionList.put(getString(R.string.kvp_client_status), clientStatusAction);
        }

        if (map.containsKey(getString(R.string.kvp_hts))) {
            BaseKvpVisitAction htsAction = map.get(getString(R.string.kvp_hts));
            actionList.put(getString(R.string.kvp_hts), htsAction);
        }

        String pepTitle = getString(R.string.kvp_pep_assesment);
        String hepatitisTitle = getString(R.string.kvp_heptitis_test);
        BaseKvpVisitAction pepAction = map.get(pepTitle);
        boolean placePepAfterHepatitis = pepAction != null && map.containsKey(hepatitisTitle);
        if (pepAction != null && !placePepAfterHepatitis) {
            actionList.put(pepTitle, pepAction);
        }

        if (map.containsKey(getString(R.string.kvp_condom_provision))) {
            BaseKvpVisitAction condomProvisionAction = map.get(getString(R.string.kvp_condom_provision));
            actionList.put(getString(R.string.kvp_condom_provision), condomProvisionAction);
        }

        if (map.containsKey(getString(R.string.kvp_family_planning))) {
            BaseKvpVisitAction familyPlanningAction = map.get(getString(R.string.kvp_family_planning));
            actionList.put(getString(R.string.kvp_family_planning), familyPlanningAction);
        }

        for (Map.Entry<String, BaseKvpVisitAction> entry : map.entrySet()) {
            String title = entry.getKey();
            if (placePepAfterHepatitis && pepTitle.equals(title)) {
                continue;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                actionList.putIfAbsent(title, entry.getValue());
            } else {
                actionList.put(title, entry.getValue());
            }
            if (placePepAfterHepatitis && hepatitisTitle.equals(title)) {
                actionList.put(pepTitle, pepAction);
            }
        }

        if (mAdapter != null) {
            mAdapter.notifyDataSetChanged();
        }
        displayProgressBar(false);
        redrawVisitUI();
    }
}
