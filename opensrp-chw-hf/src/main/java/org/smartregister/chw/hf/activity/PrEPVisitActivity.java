package org.smartregister.chw.hf.activity;

import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPExternalHistory;
import org.smartregister.chw.hf.interactor.MarpPrEPLink;
import static org.smartregister.chw.core.utils.CoreConstants.JSON_FORM.isMultiPartForm;
import static org.smartregister.chw.fp.util.FamilyPlanningConstants.JSON_FORM_EXTRA.ENCOUNTER_TYPE;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.vijay.jsonwizard.constants.JsonFormConstants;
import com.vijay.jsonwizard.domain.Form;

import org.joda.time.DateTimeUtils;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.smartregister.chw.core.task.RunnableTask;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesActionHelper;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDirectHivStop;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing;
import org.smartregister.chw.hf.interactor.PrEPVisitInteractor;
import org.smartregister.chw.hf.interactor.PrEPVisitInteractor.SaveOutcome;
import org.smartregister.chw.hf.schedulers.HfScheduleTaskExecutor;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.activity.BaseKvpVisitActivity;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.chw.kvp.presenter.BaseKvpVisitPresenter;
import org.smartregister.chw.kvp.repository.VisitRepository.PrEPVisitDay;
import org.smartregister.chw.kvp.repository.VisitRepository.PrEPVisitStatus;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.family.util.Utils;
import org.smartregister.util.LangUtils;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TimeZone;
import java.util.UUID;
import java.util.function.Consumer;

import timber.log.Timber;

public class PrEPVisitActivity extends BaseKvpVisitActivity {

    static final int HISTORY_EDIT_REQUEST = 0x5100;
    static final String VISIT_ID = "prep_visit_id";
    static final String SUBMISSION_ID = "prep_expected_submission_id";
    private static final String OPENED_DAY = "prep_opened_day";
    private static final String HISTORY_EDIT = "prep_history_edit";
    private static final String ACTIVE_CARD = "prep_active_card";
    private static final String PREPARED_CARD = "prep_prepared_card";
    private static final String ACTIVE_ACTION = "prep_active_action";

    private static final String STOPPING_REASON_REQUEST = "prep_history_stopping_request";
    private static final int FIRST_STOPPING_REASON_REQUEST = 0x6000;
    private static final int LAST_STOPPING_REASON_REQUEST = 0x6fff;

    private PrEPVisitInteractor visitInteractor;
    private String activeCard;
    private String preparedCard;
    private JSONObject pendingPreparedForm;
    private String stoppingReasonLaunch;
    private int stoppingReasonRequest;
    private boolean saving;

    public static void startPrEPVisitActivity(Activity activity, String baseEntityId, Boolean editMode) {
        if (Boolean.TRUE.equals(editMode)) {
            PrEPVisitDay day = KvpLibrary.getInstance().visitRepository()
                    .getPrEPVisitDay(baseEntityId, new Date(DateTimeUtils.currentTimeMillis()), TimeZone.getDefault());
            if (day.getStatus() == PrEPVisitStatus.DRAFT || day.getStatus() == PrEPVisitStatus.RETAINED_UNPROCESSED) {
                continuePrEPVisitActivity(activity, baseEntityId, day.getVisitId(), day.getFormSubmissionId());
            }
            return;
        }
        launchVisit(activity, baseEntityId, null, null, false);
    }

    public static void continuePrEPVisitActivity(Activity activity, String baseEntityId, String visitId,
                                                 String submissionId) {
        if (visitId != null) {
            launchVisit(activity, baseEntityId, visitId, submissionId, false);
        }
    }

    public static void editHistoryVisit(Activity activity, String baseEntityId, String visitId, String submissionId) {
        launchVisit(activity, baseEntityId, visitId, submissionId, true);
    }

    private static void launchVisit(Activity activity, String clientId, String visitId, String submissionId,
                                    boolean historyEdit) {
        Intent intent = new Intent(activity, PrEPVisitActivity.class);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID, clientId);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.PROFILE_TYPE, Constants.PROFILE_TYPES.PrEP_PROFILE);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.EDIT_MODE, visitId != null);
        intent.putExtra(VISIT_ID, visitId);
        intent.putExtra(SUBMISSION_ID, submissionId);
        intent.putExtra(OPENED_DAY, PrEPVisitInteractor.deviceDay(new Date(DateTimeUtils.currentTimeMillis()), TimeZone.getDefault()));
        if (!historyEdit && activity.getIntent().hasExtra(MarpPrEPLink.DAY)) {
            intent.putExtra(MarpPrEPLink.DAY, activity.getIntent().getStringExtra(MarpPrEPLink.DAY));
        }
        intent.putExtra(HISTORY_EDIT, historyEdit);
        if (historyEdit) {
            activity.startActivityForResult(intent, HISTORY_EDIT_REQUEST);
        } else {
            activity.startActivity(intent);
        }
    }

    @Override
    protected void onCreate(Bundle state) {
        if (state != null) {
            getIntent().putExtra(VISIT_ID, state.getString(VISIT_ID));
            getIntent().putExtra(SUBMISSION_ID, state.getString(SUBMISSION_ID));
            activeCard = state.getString(ACTIVE_CARD);
            preparedCard = state.getString(PREPARED_CARD);
            current_action = state.getString(ACTIVE_ACTION);
            stoppingReasonLaunch = state.getString(KvpJsonWizardFormActivity.STOPPING_REASON_LAUNCH);
            stoppingReasonRequest = state.getInt(STOPPING_REASON_REQUEST);
        }
        super.onCreate(state);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString(VISIT_ID, getIntent().getStringExtra(VISIT_ID));
        state.putString(SUBMISSION_ID, getIntent().getStringExtra(SUBMISSION_ID));
        state.putString(ACTIVE_CARD, activeCard);
        state.putString(PREPARED_CARD, preparedCard);
        state.putString(ACTIVE_ACTION, current_action);
        state.putString(KvpJsonWizardFormActivity.STOPPING_REASON_LAUNCH, stoppingReasonLaunch);
        state.putInt(STOPPING_REASON_REQUEST, stoppingReasonRequest);
    }

    @Override
    protected void registerPresenter() {
        Intent intent = getIntent();
        visitInteractor = new PrEPVisitInteractor(intent.getStringExtra(OPENED_DAY),
                intent.getBooleanExtra(HISTORY_EDIT, false), intent.getStringExtra(VISIT_ID),
                intent.getStringExtra(SUBMISSION_ID));
        visitInteractor.bindServiceDay(intent.getStringExtra(MarpPrEPLink.DAY));
        presenter = new BaseKvpVisitPresenter(memberObject, this, visitInteractor);
    }

    @Override
    public void startForm(BaseKvpVisitAction action) {
        if (saving || !action.isEnabled()) {
            return;
        }
        pendingPreparedForm = null;
        stoppingReasonLaunch = null;
        String formName = action.getFormName();
        if (PrEPDirectHivStop.CARD.equals(formName)) {
            confirmDirectHivStop(action);
            return;
        }
        boolean screening = Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(formName);
        boolean otherServices = Constants.PrEP_FOLLOWUP_FORMS.OTHER_SERVICES.equals(formName);
        boolean requiresStiPreparation = screening || otherServices;
        if (!Constants.PrEP_FOLLOWUP_FORMS.VISIT_TYPE.equals(formName)
                && !Constants.PrEP_FOLLOWUP_FORMS.INITIATION.equals(formName)
                && !PrEPDispensing.HISTORY_FORM.equals(formName)
                && !requiresStiPreparation) {
            activeCard = formName;
            super.startForm(action);
            return;
        }

        // Reloading the asset by name would skip translations, filtering and retained answers.
        try {
            String payload = action.getJsonPayload();
            if (payload == null) {
                throw new JSONException("Missing prepared PrEP form");
            }
            JSONTokener json = new JSONTokener(payload);
            JSONObject jsonForm = new JSONObject(json);
            int stepCount = jsonForm.optInt(JsonFormConstants.COUNT);
            String encounterType = jsonForm.optString(ENCOUNTER_TYPE);
            if (json.nextClean() != '\0' || stepCount < 1 || encounterType.isEmpty()) {
                throw new JSONException("Incomplete prepared PrEP form");
            }
            if ((screening && !"PrEP Screening".equals(encounterType))
                    || (otherServices && !"PrEP Other Services".equals(encounterType))) {
                throw new JSONException("Unexpected encounter type for prepared PrEP form");
            }
            for (int step = 1; step <= stepCount; step++) {
                if (jsonForm.getJSONObject("step" + step).getJSONArray(JsonFormConstants.FIELDS).length() == 0) {
                    throw new JSONException("Empty step in prepared PrEP form");
                }
            }
            if (requiresStiPreparation && !PrEPOtherServicesActionHelper.hasPreparedStiFields(jsonForm, formName)) {
                throw new JSONException("Missing or inconsistent PrEP STI field preparation");
            }
            if (otherServices) {
                BaseKvpVisitAction.KvpVisitActionHelper actionHelper = action.getKvpVisitActionHelper();
                if (actionList.get(action.getTitle()) != action
                        || !(actionHelper instanceof PrEPOtherServicesActionHelper)) {
                    throw new JSONException("Other Services form does not match the selected visit");
                }
                PrEPOtherServicesActionHelper helper = (PrEPOtherServicesActionHelper) actionHelper;
                if (!helper.matchesPreparedStiScope(jsonForm)) {
                    throw new JSONException("Other Services form does not match the selected visit");
                }
                pendingPreparedForm = jsonForm;
                visitInteractor.prepareOtherServicesLaunch(jsonForm, launchForm -> {
                    if (pendingPreparedForm != jsonForm || isFinishing() || isDestroyed()) {
                        return;
                    }
                    pendingPreparedForm = null;
                    if (actionList.get(action.getTitle()) != action) {
                        reportPreparedFormError(formName,
                                new IllegalStateException("The prepared Other Services card is stale"));
                        return;
                    }
                    launchPreparedForm(formName, action.getTitle(), launchForm);
                });
            } else if (screening) {
                startPreparedScreening(action, jsonForm);
            } else if (Constants.PrEP_FOLLOWUP_FORMS.INITIATION.equals(formName)
                    || Constants.PrEP_FOLLOWUP_FORMS.VISIT_TYPE.equals(formName)) {
                pendingPreparedForm = jsonForm;
                Consumer<JSONObject> onReady = launchForm -> {
                    if (pendingPreparedForm != jsonForm || saving || isFinishing() || isDestroyed()) {
                        return;
                    }
                    pendingPreparedForm = null;
                    if (launchForm == null || actionList.get(action.getTitle()) != action) {
                        reportPreparedFormError(formName, new IllegalStateException("PrEP card selection changed"));
                        return;
                    }
                    launchPreparedForm(formName, action.getTitle(), launchForm);
                };
                if (Constants.PrEP_FOLLOWUP_FORMS.VISIT_TYPE.equals(formName)) {
                    visitInteractor.prepareVisitTypeLaunch(action, jsonForm, onReady);
                } else {
                    visitInteractor.prepareInitiationLaunch(action, jsonForm, onReady);
                }
            } else {
                launchPreparedForm(formName, action.getTitle(), jsonForm);
            }
        } catch (JSONException | RuntimeException e) {
            reportPreparedFormError(formName, e);
        }
    }

    private void confirmDirectHivStop(BaseKvpVisitAction action) {
        String visitId = getIntent().getStringExtra(VISIT_ID);
        String submissionId = getIntent().getStringExtra(SUBMISSION_ID);
        if (actionList.get(action.getTitle()) != action || visitId == null || submissionId == null) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.prep_direct_hiv_stop)
                .setMessage(R.string.prep_direct_hiv_stop_confirmation)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.prep_direct_hiv_stop_save, (dialog, which) -> {
                    if (saving || actionList.get(action.getTitle()) != action) {
                        return;
                    }
                    saving = true;
                    redrawVisitUI();
                    displayProgressBar(true);
                    visitInteractor.saveDirectHivStop(action, visitId, submissionId, (outcome, savedId, savedSubmission) -> {
                        if (!isFinishing() && !isDestroyed()) {
                            if (outcome == SaveOutcome.SAVED) {
                                getIntent().putExtra(VISIT_ID, savedId);
                                getIntent().putExtra(SUBMISSION_ID, savedSubmission);
                            }
                            finishSave(outcome);
                        }
                    });
                }).show();
    }

    private void startPreparedScreening(BaseKvpVisitAction action, JSONObject prepared) {
        Intent intent = getIntent();
        String clientId = intent.getStringExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID);
        String visitId = intent.getStringExtra(VISIT_ID);
        String submissionId = intent.getStringExtra(SUBMISSION_ID);
        TimeZone zone = TimeZone.getDefault();
        pendingPreparedForm = prepared;
        visitInteractor.prepareScreeningLaunch(action, prepared, clientId, visitId, submissionId, zone, launchForm -> {
            if (pendingPreparedForm != prepared || saving || isFinishing() || isDestroyed()) {
                return;
            }
            pendingPreparedForm = null;
            Intent current = getIntent();
            if (launchForm == null
                    || actionList.get(action.getTitle()) != action
                    || !Objects.equals(clientId, current.getStringExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID))
                    || !Objects.equals(visitId, current.getStringExtra(VISIT_ID))
                    || !Objects.equals(submissionId, current.getStringExtra(SUBMISSION_ID))
                    || !visitInteractor.isScreeningSelectionCurrent(clientId, visitId, submissionId, zone)) {
                reportPreparedFormError(action.getFormName(), new IllegalStateException("PrEP Screening selection changed"));
                return;
            }
            launchPreparedForm(action.getFormName(), action.getTitle(), launchForm);
        });
    }

    private void launchPreparedForm(String formName, String title, JSONObject jsonForm) {
        activeCard = formName;
        current_action = title;
        try {
            startFormActivity(jsonForm);
        } catch (RuntimeException e) {
            reportPreparedFormError(formName, e);
        }
    }

    private void reportPreparedFormError(String formName, Exception error) {
        pendingPreparedForm = null;
        activeCard = null;
        current_action = null;
        preparedCard = null;
        stoppingReasonLaunch = null;
        Timber.e("Could not launch prepared PrEP form %s (%s)", formName, error.getClass().getSimpleName());
        int message = Constants.PrEP_FOLLOWUP_FORMS.INITIATION.equals(formName)
                ? R.string.prep_initiation_launch_error
                : org.smartregister.chw.kvp.R.string.error_unable_save_visit;
        displayToast(getString(message));
    }

    @Override
    protected void onPause() {
        pendingPreparedForm = null;
        super.onPause();
    }

    @Override
    public void startFormActivity(JSONObject jsonForm) {
        preparedCard = jsonForm.toString();
        Form form = new Form();
        form.setActionBarBackground(org.smartregister.chw.core.R.color.family_actionbar);
        form.setWizard(false);

        Intent intent = new Intent(this, KvpJsonWizardFormActivity.class);

        if (isMultiPartForm(jsonForm)) {
            form.setWizard(true);
            form.setNavigationBackground(org.smartregister.chw.core.R.color.family_navigation);
            if (KvpJsonWizardFormActivity.isPrEPInitiationForm(jsonForm)) {
                form.setName(getString(R.string.prep_initiation_wizard_title));
            }
            form.setNextLabel(getResources().getString(org.smartregister.chw.core.R.string.next));
            form.setPreviousLabel(getResources().getString(org.smartregister.chw.core.R.string.back));
        }

        intent.putExtra(org.smartregister.family.util.Constants.JSON_FORM_EXTRA.JSON, jsonForm.toString());
        intent.putExtra(org.smartregister.family.util.Constants.WizardFormActivity.EnableOnCloseDialog, false);
        intent.putExtra(JsonFormConstants.JSON_FORM_KEY.FORM, form);
        if ("PrEP Visit Type".equals(jsonForm.optString(ENCOUNTER_TYPE))
                && Constants.PrEP_FOLLOWUP_FORMS.VISIT_TYPE.equals(
                        jsonForm.optString(JsonFormConstants.MLS.PROPERTIES_FILE_NAME))) {
            intent.putExtra(JsonFormConstants.PERFORM_FORM_TRANSLATION, true);
        }
        stoppingReasonLaunch = null;
        String selection = stoppingReasonSelection();
        if (selection != null && KvpJsonWizardFormActivity.isPrEPInitiationForm(jsonForm)
                && (KvpJsonWizardFormActivity.hasMixedStoppingReasons(jsonForm)
                || visitInteractor.hasStagedLegacyStoppingReasons())) {
            stoppingReasonLaunch = UUID.randomUUID().toString();
            intent.putExtra(KvpJsonWizardFormActivity.STOPPING_REASON_LAUNCH, selection + stoppingReasonLaunch);
            // Cancellations have no result extras. A separate request code identifies each launch.
            stoppingReasonRequest = stoppingReasonRequest >= FIRST_STOPPING_REASON_REQUEST
                    && stoppingReasonRequest < LAST_STOPPING_REASON_REQUEST
                    ? stoppingReasonRequest + 1 : FIRST_STOPPING_REASON_REQUEST;
            startActivityForResult(intent, stoppingReasonRequest);
        } else {
            startActivityForResult(intent, Constants.REQUEST_CODE_GET_JSON);
        }
    }

    private String stoppingReasonSelection() {
        Intent intent = getIntent();
        String client = intent.getStringExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID);
        String visit = intent.getStringExtra(VISIT_ID);
        String submission = intent.getStringExtra(SUBMISSION_ID);
        if (!intent.getBooleanExtra(HISTORY_EDIT, false) || !Constants.PrEP_FOLLOWUP_FORMS.INITIATION.equals(activeCard)
                || client == null || client.isEmpty() || visit == null || visit.isEmpty()
                || submission == null || submission.isEmpty()) {
            return null;
        }
        return client + "/" + visit + "/" + submission + "/";
    }

    @Override
    public void submittedAndClose() {
        Runnable runnable = () -> HfScheduleTaskExecutor.getInstance().execute(memberObject.getBaseEntityId(), Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT, new Date());
        Utils.startAsyncTask(new RunnableTask(runnable), null);
        if (getIntent().getBooleanExtra(HISTORY_EDIT, false)) {
            returnHistorySelection(getIntent().getStringExtra(VISIT_ID), getIntent().getStringExtra(SUBMISSION_ID));
            close();
        } else {
            super.submittedAndClose();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        boolean stoppingReasonResult = requestCode >= FIRST_STOPPING_REASON_REQUEST
                && requestCode <= LAST_STOPPING_REASON_REQUEST;
        String expectedLaunch = null;
        if (stoppingReasonResult) {
            if (stoppingReasonLaunch == null || requestCode != stoppingReasonRequest) {
                return;
            }
            String selection = stoppingReasonSelection();
            if (selection != null) {
                expectedLaunch = selection + stoppingReasonLaunch;
            }
            stoppingReasonLaunch = null;
            requestCode = Constants.REQUEST_CODE_GET_JSON;
        } else if (requestCode == Constants.REQUEST_CODE_GET_JSON && stoppingReasonLaunch != null) {
            return;
        }
        if (requestCode != Constants.REQUEST_CODE_GET_JSON || resultCode != Activity.RESULT_OK) {
            super.onActivityResult(requestCode, resultCode, data);
            return;
        }
        if (saving) {
            return;
        }
        String payload = data == null ? null : data.getStringExtra(Constants.JSON_FORM_EXTRA.JSON);
        if (payload == null || activeCard == null || preparedCard == null) {
            finishSave(SaveOutcome.FAILED);
            return;
        }
        if (Constants.PrEP_FOLLOWUP_FORMS.VISIT_TYPE.equals(activeCard)) {
            try {
                int error = PrEPExternalHistory.validation(new JSONObject(preparedCard), new JSONObject(payload),
                        PrEPScreeningHivHistory.clinicDay());
                if (error != 0) {
                    displayToast(getString(error));
                    launchPreparedForm(activeCard, getString(R.string.prep_visit_type), new JSONObject(payload));
                    return;
                }
            } catch (JSONException malformed) {
                finishSave(SaveOutcome.FAILED);
                return;
            }
        }
        saving = true;
        redrawVisitUI();
        displayProgressBar(true);
        Boolean reasonsEdited = null;
        if (expectedLaunch != null
                && expectedLaunch.equals(data.getStringExtra(KvpJsonWizardFormActivity.STOPPING_REASON_LAUNCH))
                && KvpJsonWizardFormActivity.isPrEPInitiationForm(payload)) {
            Object value = data.getExtras().get(KvpJsonWizardFormActivity.STOPPING_REASONS_EDITED);
            if (value instanceof Boolean) {
                reasonsEdited = (Boolean) value;
            }
        }
        visitInteractor.saveCard(activeCard, preparedCard, payload, reasonsEdited, (outcome, visitId, submissionId) -> {
            if (!isFinishing() && !isDestroyed()) {
                if (outcome == SaveOutcome.SAVED) {
                    getIntent().putExtra(VISIT_ID, visitId);
                    getIntent().putExtra(SUBMISSION_ID, submissionId);
                    if (getIntent().getBooleanExtra(HISTORY_EDIT, false)) {
                        super.onActivityResult(Constants.REQUEST_CODE_GET_JSON, resultCode, data);
                    }
                }
                finishSave(outcome);
            }
        });
    }

    @Override
    public void submitVisit() {
        if (!canSubmit()) {
            return;
        }
        pendingPreparedForm = null;
        saving = true;
        redrawVisitUI();
        displayProgressBar(true);
        visitInteractor.submitSelectedVisit((outcome, visitId, submissionId) -> {
            if (!isFinishing() && !isDestroyed()) {
                finishSave(outcome);
                if (outcome == SaveOutcome.REOPENED_FOR_INITIATION) {
                    returnHistorySelection(visitId, submissionId);
                    continuePrEPVisitActivity(this, memberObject.getBaseEntityId(), visitId, submissionId);
                    finish();
                } else if (outcome == SaveOutcome.SAVED) {
                    if (getIntent().getBooleanExtra(HISTORY_EDIT, false)) {
                        getIntent().putExtra(VISIT_ID, visitId).putExtra(SUBMISSION_ID, submissionId);
                    }
                    submittedAndClose();
                }
            }
        });
    }

    private void returnHistorySelection(String visitId, String submissionId) {
        setResult(Activity.RESULT_OK, new Intent()
                .putExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID,
                        getIntent().getStringExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID))
                .putExtra(VISIT_ID, visitId)
                .putExtra(SUBMISSION_ID, submissionId));
    }

    private void finishSave(SaveOutcome outcome) {
        saving = false;
        redrawVisitUI();
        displayProgressBar(false);
        if (outcome == SaveOutcome.SCREENING_REQUIRED) {
            displayToast(getString(R.string.prep_save_screening_before_submit));
        } else if (outcome == SaveOutcome.INITIATION_REQUIRED) {
            displayToast(getString(R.string.prep_save_initiation_before_submit));
        } else if (outcome == SaveOutcome.OTHER_SERVICES_REQUIRED) {
            displayToast(getString(R.string.prep_save_other_services_before_submit));
        } else if (outcome == SaveOutcome.INITIATION_AND_OTHER_SERVICES_REQUIRED) {
            displayToast(getString(R.string.prep_save_initiation_and_other_services_before_submit));
        } else if (outcome == SaveOutcome.DISPENSING_DETAILS_REQUIRED) {
            displayToast(getString(getIntent().getBooleanExtra(HISTORY_EDIT, false)
                    ? R.string.prep_save_history_dispensing_before_submit
                    : R.string.prep_dispensing_pair_required));
        } else if (outcome == SaveOutcome.SUPPLY_CORRECTION_REQUIRED) {
            showAppointmentMessage("prep_appointment_correct_supply");
        } else if (outcome == SaveOutcome.SUPPLY_WINDOW_ELAPSED) {
            showAppointmentMessage("prep_appointment_elapsed_window");
        } else if (outcome == SaveOutcome.STOCK_OUT_REFERRAL_REQUIRED) {
            showAppointmentMessage("prep_appointment_correct_stock_out");
        } else if (outcome == SaveOutcome.STOCK_OUT_ACTUAL_REFERRAL_REQUIRED) {
            showAppointmentMessage("prep_stock_out_referral_required");
        } else if (outcome == SaveOutcome.STOCK_OUT_DATE_REQUIRED) {
            showAppointmentMessage("next_visit_date_future");
        } else if (outcome == SaveOutcome.HIV_TEST_DATE_FUTURE) {
            displayToast(getString(R.string.prep_hiv_actual_test_date_future));
        } else if (outcome == SaveOutcome.CREATININE_PENDING_EXISTS) {
            displayToast(getString(R.string.prep_creatinine_pending_exists));
        } else if (outcome == SaveOutcome.CREATININE_DAY_OCCUPIED) {
            displayToast(getString(R.string.prep_creatinine_occupied_day));
        } else if (outcome == SaveOutcome.CREATININE_REPLACEMENT_BEFORE_ORIGINAL) {
            displayToast(getString(R.string.prep_creatinine_replacement_before_original));
        } else if (outcome == SaveOutcome.INJECTABLE_ONLY) {
            showInjectableOnlyRejection(getIntent().getStringExtra(VISIT_ID), getIntent().getStringExtra(SUBMISSION_ID));
        } else if (outcome == SaveOutcome.FAILED) {
            displayToast(getString(org.smartregister.chw.kvp.R.string.error_unable_save_visit));
        }
    }

    private void showAppointmentMessage(String key) {
        try {
            JSONObject message = new JSONObject().put("properties_file_name", "prep_other_services")
                    .put("text", "{{" + key + "}}");
            displayToast(new JSONObject(com.vijay.jsonwizard.utils.NativeFormLangUtils
                    .getTranslatedString(message.toString(), this)).getString("text"));
        } catch (JSONException e) {
            displayToast(getString(R.string.prep_save_other_services_before_submit));
        }
    }

    private void showInjectableOnlyRejection(String visitId, String submissionId) {
        if (getIntent().getBooleanExtra(HISTORY_EDIT, false)) {
            return;
        }
        visitInteractor.readAcceptedScreeningWarning(visitId, submissionId, message -> {
            if (!saving && !isFinishing() && !isDestroyed()
                    && Objects.equals(visitId, getIntent().getStringExtra(VISIT_ID))
                    && Objects.equals(submissionId, getIntent().getStringExtra(SUBMISSION_ID))) {
                new AlertDialog.Builder(this).setMessage(message)
                        .setPositiveButton(android.R.string.ok, null).show();
            }
        });
    }

    private boolean visitTypeComplete() {
        BaseKvpVisitAction action = actionList.get(getString(R.string.prep_visit_type));
        return action != null && action.getActionStatus() == BaseKvpVisitAction.Status.COMPLETED;
    }

    private boolean canSubmit() {
        return !saving && visitTypeComplete() && visitInteractor != null && !visitInteractor.isInitialScreeningRequired();
    }

    @Override
    public void redrawVisitUI() {
        super.redrawVisitUI();
        // Disabled refill cards can accompany a valid Screening-only submission.
        boolean canSubmit = canSubmit();
        tvSubmit.setEnabled(canSubmit);
        tvSubmit.setOnClickListener(canSubmit ? this : null);
        tvSubmit.setTextColor(ContextCompat.getColor(this,
                canSubmit ? org.smartregister.chw.kvp.R.color.white : org.smartregister.chw.kvp.R.color.light_grey));
    }

    @Override
    public void initializeActions(LinkedHashMap<String, BaseKvpVisitAction> map) {
        actionList.clear();
        for (int title : new int[]{R.string.prep_visit_type, R.string.prep_screening}) {
            String key = getString(title);
            if (map.containsKey(key)) {
                actionList.put(key, map.get(key));
            }
        }
        for (Map.Entry<String, BaseKvpVisitAction> entry : map.entrySet()) {
            actionList.putIfAbsent(entry.getKey(), entry.getValue());
        }
        redrawVisitUI();
        displayProgressBar(saving);
    }

    @Override
    protected void attachBaseContext(Context base) {
        // get language from prefs
        String lang = LangUtils.getLanguage(base.getApplicationContext());
        super.attachBaseContext(LangUtils.setAppLocale(base, lang));
    }

}

