package org.smartregister.chw.hf.fragment;

import static com.vijay.jsonwizard.constants.JsonFormConstants.STEPNAME;
import static org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity.STOPPING_REASON_FIELD;
import static org.smartregister.family.util.Constants.JSON_FORM_EXTRA.JSON;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;
import com.vijay.jsonwizard.fragments.JsonWizardFormFragment;
import com.vijay.jsonwizard.interactors.JsonFormInteractor;
import com.vijay.jsonwizard.presenters.JsonFormFragmentPresenter;
import com.vijay.jsonwizard.utils.FormUtils;
import com.vijay.jsonwizard.utils.Utils;
import com.vijay.jsonwizard.widgets.CheckBoxFactory;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.PrEPInitiationActionHelper;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.hf.presenter.KvpScreeningJsonFormFragmentPresenter;
import org.smartregister.chw.hf.utils.MarpEnrollmentScreening;
import org.smartregister.chw.hf.utils.MarpPregnancyScreening;
import org.smartregister.util.JsonFormUtils;

import java.util.ArrayList;
import java.util.List;

import timber.log.Timber;

public class KvpScreeningJsonFormFragment extends JsonWizardFormFragment {
    private static final Object PREP_CHECKLIST_ERROR_TAG = new Object();
    private Snackbar highRiskChecklistError;
    private TextView checklistError;
    private View restoringStoppingReasons;

    public static KvpScreeningJsonFormFragment getFormFragment(String stepName) {
        KvpScreeningJsonFormFragment jsonFormFragment = new KvpScreeningJsonFormFragment();
        Bundle bundle = new Bundle();
        bundle.putString(STEPNAME, stepName);
        jsonFormFragment.setArguments(bundle);
        return jsonFormFragment;
    }

    @Override
    protected JsonFormFragmentPresenter createPresenter() {
        return new KvpScreeningJsonFormFragmentPresenter(this, JsonFormInteractor.getInstance());
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        if (getJsonApi() instanceof KvpJsonWizardFormActivity) {
            KvpJsonWizardFormActivity activity = (KvpJsonWizardFormActivity) getJsonApi();
            String step = requireArguments().getString(STEPNAME);
            if (activity.isHistoryStoppingReasonsPage(step) && activity.restoresMixedStoppingReasons()) {
                restoringStoppingReasons = view;
            }
            activity.onPrEPScreeningPageCreated(activity.getmJSONObject(), view, step);
        }
        super.onViewCreated(view, savedInstanceState);
    }

    public boolean savesNotInitiatedOnStatusPage() {
        JSONObject form = getJsonApi().getmJSONObject();
        if (!"step1".equals(requireArguments().getString(STEPNAME))
                || !PrEPInitiationActionHelper.isOrdinaryInitiationForm(form)) {
            return false;
        }
        String selector = PrEPPreviousStart.DISCONTINUED_QUIT.equals(
                form.optJSONObject("global").optString(PrEPPreviousStart.STATUS))
                ? PrEPPreviousStart.ALTERNATE_STATUS : PrEPPreviousStart.PRIMARY_STATUS;
        return PrEPPreviousStart.NOT_INITIATED.equals(Utils.getValueAfterTranslation(
                JsonFormUtils.getFieldJSONObject(getStep("step1").optJSONArray("fields"), selector)));
    }

    @Override
    public void updateVisibilityOfNextAndSave(boolean showNext, boolean showSave) {
        if (savesNotInitiatedOnStatusPage()) {
            super.updateVisibilityOfNextAndSave(false, true);
        } else {
            super.updateVisibilityOfNextAndSave(showNext, showSave);
        }
    }

    @Override
    public void addFormElements(List<View> views) {
        super.addFormElements(views);
        View page = getView();
        if (page != null && getJsonApi() instanceof KvpJsonWizardFormActivity) {
            KvpJsonWizardFormActivity activity = (KvpJsonWizardFormActivity) getJsonApi();
            activity.attachPrEPScreeningWarning(page, views);
            if (activity.isHistoryStoppingReasonsPage(requireArguments().getString(STEPNAME))) {
                bindStoppingReasonClicks(views, page, activity);
            }
        }
        String step = requireArguments().getString(STEPNAME);
        if (page != null && "step2".equals(step)
                && PrEPInitiationActionHelper.isOrdinaryInitiationForm(getJsonApi().getmJSONObject())) {
            // The native factory posts restoration of saved checkbox values to the UI thread.
            page.post(() -> {
                if (getView() == page) {
                    refreshPrEPInjectionSiteOptions(step);
                }
            });
        }
    }

    @Override
    public void unCheck(String key, String option, CompoundButton box) {
        if (!isRestoringStoppingReason(key, box)) {
            super.unCheck(key, option, box);
        }
    }

    @Override
    public void unCheckAllExcept(String key, String option, CompoundButton box) {
        if (!isRestoringStoppingReason(key, box)) {
            super.unCheckAllExcept(key, option, box);
        }
    }

    private boolean isRestoringStoppingReason(String key, CompoundButton box) {
        return restoringStoppingReasons != null && restoringStoppingReasons == getView()
                && STOPPING_REASON_FIELD.equals(key) && !isPopup(box);
    }

    private static boolean isPopup(View view) {
        return Boolean.TRUE.equals(view.getTag(com.vijay.jsonwizard.R.id.extraPopup));
    }

    private void bindStoppingReasonClicks(List<View> views, View page, KvpJsonWizardFormActivity activity) {
        List<View> pendingInput = new ArrayList<>();
        for (View view : views) {
            bindStoppingReasonClick(view, page, activity, pendingInput);
        }
        if (restoringStoppingReasons == page) {
            // The pinned factory's initial UI tasks put their restore setters ahead of this callback.
            getJsonApi().getAppExecutors().mainThread().execute(() -> {
                if (restoringStoppingReasons == page) {
                    restoringStoppingReasons = null;
                    for (View box : pendingInput) {
                        box.setClickable(true);
                    }
                }
            });
        }
    }

    private void bindStoppingReasonClick(View view, View page, KvpJsonWizardFormActivity activity,
                                        List<View> pendingInput) {
        if (view instanceof CheckBox && STOPPING_REASON_FIELD.equals(view.getTag(com.vijay.jsonwizard.R.id.key))
                && !isPopup(view)) {
            view.setOnClickListener(clicked -> {
                if (getView() == page && restoringStoppingReasons == null) {
                    activity.recordStoppingReasonClick();
                }
            });
            if (restoringStoppingReasons == page) {
                view.setClickable(false);
                pendingInput.add(view);
            }
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                bindStoppingReasonClick(group.getChildAt(i), page, activity, pendingInput);
            }
        }
    }

    public void refreshPrEPInjectionSiteOptions(String step) {
        if (!"step2".equals(step)) {
            return;
        }
        JSONObject form = getJsonApi().getmJSONObject();
        if (!PrEPInitiationActionHelper.isOrdinaryInitiationForm(form)) {
            return;
        }
        try {
            String field = PrEPInitiationActionHelper.SIDE_EFFECTS;
            JSONObject checklist = JsonFormUtils.getFieldJSONObject(form.getJSONObject(step).getJSONArray("fields"), field);
            View dataView = getJsonApi().getFormDataView(step + ":" + field);
            if (checklist == null || !(dataView instanceof LinearLayout)) {
                return;
            }
            JSONArray options = checklist.getJSONArray("options");
            boolean eligible = PrEPInitiationActionHelper.allowsInjectionSiteOptions(form);
            LinearLayout rows = (LinearLayout) dataView;
            for (int i = 1; i < rows.getChildCount(); i++) {
                View row = rows.getChildAt(i);
                CheckBox checkbox = findOptionCheckbox(row);
                if (checkbox == null) {
                    continue;
                }
                Object key = checkbox.getTag(com.vijay.jsonwizard.R.id.childKey);
                JSONObject option = lenOnlyOption(options, key);
                if (option != null) {
                    if (!eligible) {
                        if (checkbox.isChecked()) {
                            checkbox.setChecked(false);
                        } else {
                            JSONArray selected = checklist.optJSONArray("value");
                            if (option.optBoolean("value") || (selected != null
                                    && FormUtils.getCurrentCheckboxValues(selected).contains(key))) {
                                // A restored value can exist before the native checkbox is checked.
                                getPresenter().onCheckedChanged(checkbox, false);
                            }
                        }
                    }
                    checkbox.setVisibility(eligible ? View.VISIBLE : View.GONE);
                    row.setVisibility(eligible ? View.VISIBLE : View.GONE);
                }
            }
        } catch (JSONException e) {
            Timber.d("PrEP side-effect checklist unavailable (%s)", e.getClass().getSimpleName());
        }
    }

    public static void collapseHiddenPrEPInjectionSiteRows(LinearLayout checklist) {
        // Native relevance shows the padded wrappers but leaves the checkbox visibility intact.
        // Reuse the suppression set by refreshPrEPInjectionSiteOptions without touching answers.
        for (int i = 1; i < checklist.getChildCount(); i++) {
            View row = checklist.getChildAt(i);
            CheckBox checkbox = findOptionCheckbox(row);
            if (checkbox != null && checkbox.getVisibility() == View.GONE) {
                row.setVisibility(View.GONE);
            }
        }
    }

    private static CheckBox findOptionCheckbox(View row) {
        if (row instanceof LinearLayout) {
            LinearLayout wrapper = (LinearLayout) row;
            for (int i = 0; i < wrapper.getChildCount(); i++) {
                if (wrapper.getChildAt(i) instanceof CheckBox) {
                    return (CheckBox) wrapper.getChildAt(i);
                }
            }
        }
        return null;
    }

    private static JSONObject lenOnlyOption(JSONArray options, Object key) {
        for (int i = 0; i < options.length(); i++) {
            JSONObject option = options.optJSONObject(i);
            if (option != null && option.optString("key").equals(key)) {
                return option.optBoolean(PrEPInitiationActionHelper.LEN_ONLY_OPTION) ? option : null;
            }
        }
        return null;
    }

    public void showHighRiskChecklistError(LinearLayout checklist, String message) {
        getJsonApi().getAppExecutors().mainThread().execute(() -> {
            if (getView() == null || !checklist.isAttachedToWindow() || CheckBoxFactory.isValid(checklist)) {
                return;
            }
            if (highRiskChecklistError == null || !highRiskChecklistError.isShownOrQueued()) {
                highRiskChecklistError = Snackbar.make(getMainView(), message, Snackbar.LENGTH_LONG);
                highRiskChecklistError.show();
            }
        });
    }

    public void showChecklistError(LinearLayout checklist, String message) {
        // Bottom Next validates on a Native Forms worker. Recheck the checklist on the UI thread.
        getJsonApi().getAppExecutors().mainThread().execute(() -> {
            if (getView() == null || !checklist.isAttachedToWindow() || !checklist.isShown()
                    || CheckBoxFactory.isValid(checklist)
                    || !(checklist.getChildAt(0) instanceof ConstraintLayout)) {
                return;
            }
            // Native Forms expects every child after the heading to be a checkbox row.
            ConstraintLayout heading = (ConstraintLayout) checklist.getChildAt(0);
            if (checklistError == null || checklistError.getParent() != heading) {
                checklistError = new TextView(heading.getContext());
                addChecklistErrorLabel(heading, checklistError);
            }
            checklistError.setText(message);
            checklistError.setVisibility(View.VISIBLE);
            scrollToView(checklist);
        });
    }

    public void updatePrEPChecklistError(LinearLayout checklist, @Nullable String message) {
        if (!(checklist.getChildAt(0) instanceof ConstraintLayout)) {
            return;
        }
        ConstraintLayout heading = (ConstraintLayout) checklist.getChildAt(0);
        TextView error = heading.findViewWithTag(PREP_CHECKLIST_ERROR_TAG);
        if (message == null || !checklist.isShown()) {
            if (error != null) {
                error.setVisibility(View.GONE);
            }
            return;
        }
        if (error == null) {
            error = new TextView(heading.getContext()) {
                @Override
                protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
                    super.onVisibilityChanged(changedView, visibility);
                    // Relevance can hide the group after the answer callback returns.
                    if (changedView != this && visibility != View.VISIBLE) {
                        setVisibility(View.GONE);
                    }
                }
            };
            error.setTag(PREP_CHECKLIST_ERROR_TAG);
            addChecklistErrorLabel(heading, error);
        }
        error.setText(message);
        error.setVisibility(View.VISIBLE);
    }

    private static void addChecklistErrorLabel(ConstraintLayout heading, TextView error) {
        error.setTextColor(ContextCompat.getColor(heading.getContext(),
                com.vijay.jsonwizard.R.color.toaster_note_red_icon));
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ConstraintLayout.LayoutParams params = new ConstraintLayout.LayoutParams(0,
                ConstraintLayout.LayoutParams.WRAP_CONTENT);
        params.topToBottom = com.vijay.jsonwizard.R.id.label_text;
        params.startToStart = com.vijay.jsonwizard.R.id.label_text;
        params.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID;
        heading.addView(error, params);
    }

    public void dismissChecklistError() {
        if (checklistError != null) {
            checklistError.setVisibility(View.GONE);
        }
    }

    @Override
    public void onDestroyView() {
        restoringStoppingReasons = null;
        if (getJsonApi() instanceof KvpJsonWizardFormActivity) {
            ((KvpJsonWizardFormActivity) getJsonApi()).detachPrEPScreeningWarning(getView());
        }
        checklistError = null;
        dismissHighRiskChecklistError();
        super.onDestroyView();
    }

    public void dismissHighRiskChecklistError() {
        if (highRiskChecklistError != null) {
            highRiskChecklistError.dismiss();
            highRiskChecklistError = null;
        }
    }

    @Override
    public void finishWithResult(Intent result) {
        String step = requireArguments().getString(STEPNAME);
        boolean isHighRiskOutcome = MarpPregnancyScreening.ENROLLMENT_STEP.equals(step)
                || MarpPregnancyScreening.NO_GROUP_STEP.equals(step);
        JSONObject currentForm = getJsonApi().getmJSONObject();
        boolean maternity = isHighRiskOutcome
                && MarpPregnancyScreening.isIntakeStep(currentForm, MarpPregnancyScreening.INTAKE_STEP);
        if (maternity || MarpEnrollmentScreening.isEnrollmentStep(currentForm, step)) {
            try {
                JSONObject form = new JSONObject(result.getStringExtra(JSON));
                boolean valid = maternity ? MarpPregnancyScreening.prepareEnrollmentResult(form, step)
                        : MarpEnrollmentScreening.prepareEnrollmentResult(form, step);
                if (!valid) {
                    showSnackBar(getString(R.string.marp_enrollment_result_invalid));
                    return;
                }
                result.putExtra(JSON, form.toString());
            } catch (JSONException e) {
                Timber.e("Unable to prepare the MARP enrollment result");
                showSnackBar(getString(R.string.marp_enrollment_result_invalid));
                return;
            }
        }
        if (savesNotInitiatedOnStatusPage()) {
            try {
                JSONObject form = new JSONObject(result.getStringExtra(JSON));
                // Detail answers may still be in the wizard state after returning from step 2.
                form.getJSONObject("step2").put("fields", new JSONArray());
                result.putExtra(JSON, form.toString());
            } catch (JSONException e) {
                Timber.e(e, "Could not save the Not initiated decision");
                showSnackBar(getString(org.smartregister.chw.kvp.R.string.error_unable_save_visit));
                return;
            }
        }
        if (getJsonApi() instanceof KvpJsonWizardFormActivity) {
            KvpJsonWizardFormActivity activity = (KvpJsonWizardFormActivity) getJsonApi();
            if (activity.isHistoryStoppingReasonsPage(step)) {
                activity.includeStoppingReasonResult(result);
            }
        }
        super.finishWithResult(result);
    }
}
