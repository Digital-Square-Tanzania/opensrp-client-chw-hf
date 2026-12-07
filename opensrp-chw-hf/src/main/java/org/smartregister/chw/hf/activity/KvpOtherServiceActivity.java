package org.smartregister.chw.hf.activity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import com.vijay.jsonwizard.constants.JsonFormConstants;
import com.vijay.jsonwizard.domain.Form;

import org.json.JSONObject;
import org.smartregister.chw.core.task.RunnableTask;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.interactor.KvpOtherServiceInteractor;
import org.smartregister.chw.hf.schedulers.HfScheduleTaskExecutor;
import org.smartregister.chw.kvp.activity.BaseKvpVisitActivity;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.presenter.BaseKvpVisitPresenter;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.family.util.JsonFormUtils;
import org.smartregister.family.util.Utils;
import org.smartregister.util.LangUtils;

import java.util.Date;

public class KvpOtherServiceActivity extends BaseKvpVisitActivity {

    private static final String HISTORY_EDIT = "other_services_history_edit";
    private static final String SELECTED_VISIT = "other_services_visit_id";
    private static final String SELECTED_SUBMISSION = "other_services_submission_id";
    private static final String SELECTED_INSTANT = "other_services_visit_instant";

    public static void startKvpOtherServiceActivity(Activity activity, String baseEntityId, Boolean editMode) {
        activity.startActivity(visitIntent(activity, baseEntityId, editMode));
    }

    public static void startHistoryEdit(Activity activity, String baseEntityId, String visitId,
                                        String submissionId, long serviceInstant) {
        Intent intent = visitIntent(activity, baseEntityId, true);
        intent.putExtra(HISTORY_EDIT, true);
        intent.putExtra(SELECTED_VISIT, visitId);
        intent.putExtra(SELECTED_SUBMISSION, submissionId);
        intent.putExtra(SELECTED_INSTANT, serviceInstant);
        activity.startActivity(intent);
    }

    private static Intent visitIntent(Activity activity, String baseEntityId, Boolean editMode) {
        Intent intent = new Intent(activity, KvpOtherServiceActivity.class);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID, baseEntityId);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.EDIT_MODE, editMode);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.PROFILE_TYPE, Constants.PROFILE_TYPES.KVP_PROFILE);
        return intent;
    }

    @Override
    protected void registerPresenter() {
        Intent intent = getIntent();
        KvpOtherServiceInteractor interactor = intent.getBooleanExtra(HISTORY_EDIT, false)
                ? new KvpOtherServiceInteractor(intent.getStringExtra(SELECTED_VISIT),
                        intent.getStringExtra(SELECTED_SUBMISSION), intent.getLongExtra(SELECTED_INSTANT, Long.MIN_VALUE))
                : new KvpOtherServiceInteractor(Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT);
        presenter = new BaseKvpVisitPresenter(memberObject, this, interactor);
    }

    @Override
    public void startFormActivity(JSONObject jsonForm) {
        Form form = new Form();
        form.setActionBarBackground(org.smartregister.chw.core.R.color.family_actionbar);
        form.setWizard(false);

        Intent intent = new Intent(this, Utils.metadata().familyMemberFormActivity);
        intent.putExtra(org.smartregister.family.util.Constants.JSON_FORM_EXTRA.JSON, jsonForm.toString());
        intent.putExtra(org.smartregister.family.util.Constants.WizardFormActivity.EnableOnCloseDialog, false);
        intent.putExtra(JsonFormConstants.JSON_FORM_KEY.FORM, form);
        startActivityForResult(intent, JsonFormUtils.REQUEST_CODE_GET_JSON);
    }

    @Override
    public void submittedAndClose() {
        Runnable runnable = () -> HfScheduleTaskExecutor.getInstance().execute(memberObject.getBaseEntityId(), Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT, new Date());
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
        tvTitle.setText(R.string.other_services);
    }
}

