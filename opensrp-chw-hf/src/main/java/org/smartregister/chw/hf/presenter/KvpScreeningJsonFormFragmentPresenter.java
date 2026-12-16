package org.smartregister.chw.hf.presenter;

import static com.vijay.jsonwizard.constants.JsonFormConstants.STEP1;
import static com.vijay.jsonwizard.utils.FormUtils.NATIIVE_FORM_DATE_FORMAT_PATTERN;
import static org.smartregister.chw.core.utils.CoreJsonFormUtils.ENCOUNTER_TYPE;
import static org.smartregister.client.utils.constants.JsonFormConstants.V_MAX;
import static org.smartregister.util.JsonFormUtils.FIELDS;
import static org.smartregister.util.JsonFormUtils.VALUE;

import android.app.ProgressDialog;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;

import com.vijay.jsonwizard.constants.JsonFormConstants;
import com.vijay.jsonwizard.fragments.JsonFormFragment;
import com.vijay.jsonwizard.interactors.JsonFormInteractor;
import com.vijay.jsonwizard.interfaces.JsonApi;
import com.vijay.jsonwizard.presenters.JsonWizardFormFragmentPresenter;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;
import com.vijay.jsonwizard.utils.Utils;
import com.vijay.jsonwizard.utils.ValidationStatus;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.PrEPInitiationActionHelper;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPActualDatePicker;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitiationDate;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPLenHistoryAppointment;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralAppointmentPicker;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralDispensingInputs;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralSupply;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningWeightCriterion;
import org.smartregister.chw.hf.fragment.KvpScreeningJsonFormFragment;
import org.smartregister.chw.hf.utils.MarpAgywScreening;
import org.smartregister.chw.hf.utils.MarpDiscordantCoupleScreening;
import org.smartregister.chw.hf.utils.MarpEnrollmentScreening;
import org.smartregister.chw.hf.utils.MarpOtherGroupsScreening;
import org.smartregister.chw.hf.utils.MarpPregnancyScreening;
import org.smartregister.chw.hf.utils.MarpPregnancyStatus;
import org.smartregister.chw.hf.utils.MarpSexualBehaviourScreening;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.family.util.JsonFormUtils;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import timber.log.Timber;

public class KvpScreeningJsonFormFragmentPresenter extends JsonWizardFormFragmentPresenter {
    private static final List<String> CLEARANCE_INPUTS = Arrays.asList(PrEPScreeningWeightCriterion.FIELD,
            "prep_crcl_serum_umol_l", "prep_crcl_serum_mg_dl", "prep_crcl_lab_ml_min");
    private static final List<String> VITAL_INPUTS = Arrays.asList(
            "diabetes_glucose_screened", "diabetes_glucose_known",
            "hypertension_systolic_screened", "hypertension_diastolic_screened",
            "hypertension_systolic_known", "hypertension_diastolic_known");
    private static final List<String> PREP_INITIATION_CHECKLISTS =
            Arrays.asList("poor_prep_adherence_reason", PrEPInitiationActionHelper.SIDE_EFFECTS);
    private final KvpScreeningJsonFormFragment formFragment;
    private boolean cleanupAndExit = false;
    private PrEPOralDispensingInputs oralDispensingInputs;

    public KvpScreeningJsonFormFragmentPresenter(KvpScreeningJsonFormFragment formFragment, JsonFormInteractor jsonFormInteractor) {
        super(formFragment, jsonFormInteractor);
        this.formFragment = formFragment;
    }

    public static int monthsBetween(Date date) {
        Calendar startCalendar = Calendar.getInstance();
        startCalendar.setTime(date);

        Calendar currentCalendar = Calendar.getInstance();
        currentCalendar.setTime(new Date());

        int yearsDifference = currentCalendar.get(Calendar.YEAR) - startCalendar.get(Calendar.YEAR);
        int monthsDifference = currentCalendar.get(Calendar.MONTH) - startCalendar.get(Calendar.MONTH);

        return (yearsDifference * 12) + monthsDifference;
    }

    @Override
    public void validateAndWriteValues() {
        JsonApi api = formFragment.getJsonApi();
        clearNotScreenedCreatinineDate(api);
        PrEPDispensing.preserveSelectedDate(api.getFormDataViews());
        super.validateAndWriteValues();
        if (isPrEPScreening(api.getmJSONObject())) {
            validateHivSource(api);
        }
        if (oralDispensingInputs != null) {
            oralDispensingInputs.validate(formFragment, getInvalidFields(), Utils.getFieldKeyPrefix(mStepName, getStepTitle()));
        }
    }

    private void validateHivSource(JsonApi api) {
        JSONObject global = api.getmJSONObject().optJSONObject("global");
        if (global == null || !(global.optBoolean("prep_hiv_marp_suggestion") || global.optBoolean("prep_hiv_saved_source"))) {
            return;
        }
        JSONArray fields = api.getStep(STEP1).optJSONArray(FIELDS);
        String key = PrEPScreeningHivHistory.RESULT_SOURCE;
        View source = api.getFormDataView(STEP1 + ":" + key);
        if (source != null && source.isShown() && PrEPScreeningHivHistory.conflictsWithMarp(
                Utils.getValueAfterTranslation(JsonFormUtils.getFieldJSONObject(fields, PrEPScreeningHivHistory.TESTING)),
                Utils.getValueAfterTranslation(JsonFormUtils.getFieldJSONObject(fields, key)),
                Utils.getValueAfterTranslation(JsonFormUtils.getFieldJSONObject(fields, PrEPScreeningHivHistory.RESULT)),
                global.optString("prep_hiv_marp_suggested_result"))) {
            String message = JsonFormUtils.getFieldJSONObject(fields, "prep_hiv_source_conflict").optString("text");
            getInvalidFields().put(Utils.getFieldKeyPrefix(mStepName, getStepTitle()) + key,
                    new ValidationStatus(false, message, formFragment, source));
        }
    }

    @Override
    public void onSaveClick(LinearLayout mainView) {
        if (showNotInitiatedReasonsError(mainView)) {
            return;
        }
        super.onSaveClick(mainView);
        if (formFragment.getView() == null
                || Boolean.TRUE.equals(mainView.getTag(com.vijay.jsonwizard.R.id.skip_validation))) {
            return;
        }
        String prefix = Utils.getFieldKeyPrefix(mStepName, getStepTitle());
        if (isPrEPScreening(formFragment.getJsonApi().getmJSONObject())
                && getInvalidFields().containsKey(prefix + PrEPScreeningHivHistory.RESULT_SOURCE)) {
            View source = formFragment.getJsonApi().getFormDataView(STEP1 + ":" + PrEPScreeningHivHistory.RESULT_SOURCE);
            if (source != null && source.isShown()) {
                formFragment.scrollToView(source);
            }
        }
        scrollToInvalidVisitTypeField(prefix);
        if (!isPrEPInitiationChecklistStep()) {
            return;
        }
        for (String field : PREP_INITIATION_CHECKLISTS) {
            ValidationStatus status = getInvalidFields().get(prefix + field);
            updatePrEPChecklistError(field, status == null ? null : status.getErrorMessage());
        }
    }

    private boolean showNotInitiatedReasonsError(LinearLayout mainView) {
        if (!Boolean.TRUE.equals(mainView.getTag(com.vijay.jsonwizard.R.id.skip_validation))
                && formFragment.savesNotInitiatedOnStatusPage()) {
            View reasons = formFragment.getJsonApi().getFormDataView(
                    STEP1 + ":" + PrEPInitiationActionHelper.NOT_INITIATED_REASONS);
            if (reasons instanceof LinearLayout && reasons.isShown()) {
                ValidationStatus status = validate(formFragment, reasons, false);
                if (!status.isValid()) {
                    formFragment.updatePrEPChecklistError((LinearLayout) reasons, status.getErrorMessage());
                    formFragment.scrollToView(reasons);
                    return true;
                }
            }
        }
        return false;
    }

    private void scrollToInvalidVisitTypeField(String prefix) {
        JsonApi api = formFragment.getJsonApi();
        JSONObject form = api.getmJSONObject();
        if (STEP1.equals(mStepName) && "PrEP Visit Type".equals(form.optString(ENCOUNTER_TYPE))
                && Constants.PrEP_FOLLOWUP_FORMS.VISIT_TYPE.equals(form.optString("properties_file_name"))) {
            for (String field : List.of("place", "visit_type", MarpPregnancyStatus.FIELD)) {
                if (getInvalidFields().containsKey(prefix + field)) {
                    View input = api.getFormDataView(STEP1 + ":" + field);
                    if (input != null && input.isShown() && input.getParent() instanceof View) {
                        // The native radio group is nested inside the heading and answer row.
                        formFragment.scrollToView((View) input.getParent());
                        break;
                    }
                }
            }
        }
    }

    private boolean isPrEPInitiationChecklistStep() {
        return "step2".equals(mStepName)
                && PrEPInitiationActionHelper.isOrdinaryInitiationForm(formFragment.getJsonApi().getmJSONObject());
    }

    private void updatePrEPChecklistError(String field, String message) {
        View view = formFragment.getJsonApi().getFormDataView(mStepName + ":" + field);
        if (view instanceof LinearLayout) {
            formFragment.updatePrEPChecklistError((LinearLayout) view, message);
        }
    }

    @Override
    public void addFormElements() {
        addFormElements(getView().getArguments().getString(JsonFormConstants.STEPNAME));
    }

    void addFormElements(String stepName) {
        final ProgressDialog dialog = new ProgressDialog(formFragment.getContext());
        dialog.setCancelable(false);
        dialog.setTitle(formFragment.getContext().getString(com.vijay.jsonwizard.R.string.loading));
        dialog.setMessage(formFragment.getContext().getString(com.vijay.jsonwizard.R.string.loading_form_message));
        dialog.show();
        mStepName = stepName;

        JSONObject step = getView().getStep(mStepName);
        if (step == null) {
            return;
        }
        JSONObject staleDate = notScreenedCreatinineDate(formFragment.getJsonApi());
        if (staleDate != null) {
            // Strip a saved default before Native Form hydrates the hidden widget on Continue.
            staleDate.remove(VALUE);
        }

        try {
            if (MarpAgywScreening.ENROLLMENT_STEP.equals(mStepName)) {
                MarpAgywScreening.refreshEligibility(formFragment.getJsonApi());
            }
            JSONObject currentJsonState = new JSONObject(getView().getCurrentJsonState());

            if (MarpEnrollmentScreening.isEnrollmentStep(currentJsonState, mStepName)) {
                MarpEnrollmentScreening.prepareStep(formFragment.getJsonApi(), currentJsonState, mStepName,
                        step, formFragment.getContext());
            } else if (Constants.EVENT_TYPE.KVP_REGISTRATION.equalsIgnoreCase(currentJsonState.getString(ENCOUNTER_TYPE))
                    && MarpPregnancyScreening.ENROLLMENT_STEP.equals(mStepName)) {
                JSONObject clientGroup = JsonFormUtils.getFieldJSONObject(step.optJSONArray(FIELDS), "client_group");
                clientGroup.put(VALUE, MarpPregnancyScreening.GROUP_CODE);
            } else if ("PrEP Initiation".equals(currentJsonState.optString(ENCOUNTER_TYPE)) && mStepName.equals("step2")) {
                    JSONObject prepStatusObj = JsonFormUtils.getFieldJSONObject(currentJsonState.getJSONObject("step1").getJSONArray(FIELDS), "prep_status");
                    String prepStatus = "";
                    if (prepStatusObj.has(VALUE)) {
                        prepStatus = prepStatusObj.getString(VALUE);
                    }
                    JSONObject originalPrepInitiationDateObj = JsonFormUtils.getFieldJSONObject(currentJsonState.getJSONObject("step1").getJSONArray(FIELDS), "original_prep_initiation_date_for_continuing_clients");
                    String originalPrepInitiationDate = "";
                    if (originalPrepInitiationDateObj.has(VALUE)) {
                        originalPrepInitiationDate = originalPrepInitiationDateObj.getString(VALUE);
                    }

                    JSONObject prepInitiationDateObj = JsonFormUtils.getFieldJSONObject(step.getJSONArray(FIELDS), PrEPInitiationDate.FIELD);
                    if (prepStatus.equalsIgnoreCase("initiated")) {
                        JSONObject global = currentJsonState.optJSONObject("global");
                        prepInitiationDateObj.put(VALUE, global == null ? ""
                                : global.optString(PrEPInitiationDate.FORM_DAY));
                    } else if (prepStatus.equalsIgnoreCase("continuing") || prepStatus.equalsIgnoreCase("re_start")) {
                        prepInitiationDateObj.put(VALUE, originalPrepInitiationDate);
                    } else {
                        prepInitiationDateObj.remove(VALUE);
                    }

                    try {
                        JSONObject numberOfPillsObj = JsonFormUtils.getFieldJSONObject(step.getJSONArray(FIELDS), "prep_pills_number");
                        if (prepStatus.equalsIgnoreCase("initiated") || prepInitiationDateObj.has(VALUE)) {
                            int monthsBetween = prepStatus.equalsIgnoreCase("initiated") ? 0 : monthsBetween(new SimpleDateFormat(
                                    NATIIVE_FORM_DATE_FORMAT_PATTERN, Locale.ENGLISH).parse(prepInitiationDateObj.getString(VALUE)));
                            String maxPills = monthsBetween >= 6 ? "90" : "30";
                            Locale locale = Locale.forLanguageTag(NativeFormLangUtils.getLanguage(formFragment.requireContext()));
                            String error = ResourceBundle.getBundle("prep_initiation", locale)
                                    .getString("prep_pills_max_" + maxPills);
                            numberOfPillsObj.put(V_MAX, new JSONObject().put(VALUE, maxPills).put("err", error));
                        }
                    } catch (Exception e) {
                        Timber.e(e);
                    }
            }

        } catch (JSONException e) {
            Timber.e(e);
        }

        JsonFormInteractor formInteractor = getInteractor();
        JSONObject global = formFragment.getJsonApi().getmJSONObject().optJSONObject("global");
        boolean supplyDetails = "step2".equals(mStepName) && global != null
                && global.optBoolean(PrEPOralSupply.ENABLED);
        boolean lenHistory = "step2".equals(mStepName) && global != null && global.has(PrEPLenHistoryAppointment.SERVICE_DAY);
        if (supplyDetails || lenHistory) {
            Locale locale = Locale.forLanguageTag(NativeFormLangUtils.getLanguage(formFragment.requireContext()));
            ResourceBundle copy = ResourceBundle.getBundle("prep_initiation", locale);
            formInteractor = new JsonFormInteractor(formInteractor.map);
            formInteractor.map.put(JsonFormConstants.DATE_PICKER,
                    lenHistory ? new PrEPLenHistoryAppointment(formFragment.getJsonApi(), copy)
                            : new PrEPOralAppointmentPicker(formFragment.getJsonApi(), locale, copy));
        } else if (isPrEPScreening(formFragment.getJsonApi().getmJSONObject())) {
            formInteractor = new JsonFormInteractor(formInteractor.map);
            formInteractor.map.put(JsonFormConstants.DATE_PICKER,
                    new PrEPActualDatePicker(PrEPScreeningHivHistory.ACTUAL_TEST_DATE,
                            PrEPScreeningHivHistory::clinicDay,
                            formFragment.getString(R.string.prep_hiv_actual_test_date_future)));
        }
        final JsonFormInteractor stepInteractor = formInteractor;
        try {
            mStepDetails = new JSONObject(step.toString());
            if (isPrEPInitiationChecklistStep() || supplyDetails) {
                // Keep native required and numeric validation. Apply regimen-specific bounds to the mounted inputs.
                JSONArray fields = mStepDetails.getJSONArray(FIELDS);
                JsonFormUtils.getFieldJSONObject(fields, PrEPDispensing.DAYS).remove("v_regex");
                JsonFormUtils.getFieldJSONObject(fields, PrEPDispensing.PILLS).remove(V_MAX);
                if (supplyDetails) {
                    JSONObject date = JsonFormUtils.getFieldJSONObject(fields, PrEPDispensing.DATE);
                    String clinicDay = global.getString(PrEPSuppliedAppointment.CLINIC_DAY);
                    date.put("max_date", clinicDay);
                    if (date.optString(VALUE).isEmpty()) {
                        date.put(VALUE, clinicDay);
                    }
                    // The appointment picker and mounted validator use the same live window as Save.
                    JsonFormUtils.getFieldJSONObject(fields, PrEPSuppliedAppointment.DATE_FIELD).remove("constraints");
                }
            }
            formFragment.getJsonApi().setNextStep(mStepName);
        } catch (JSONException e) {
            Timber.e(e);
        }
        formFragment.getJsonApi().getAppExecutors().diskIO().execute(new Runnable() {
            @Override
            public void run() {
                //fragment has been detached when skipping steps
                if (getView() == null || cleanupAndExit) {
                    dismissDialog(dialog);
                    return;
                }
                final List<View> views = stepInteractor
                        .fetchFormElements(mStepName, formFragment, mStepDetails, getView().getCommonListener(),
                                false);
                if (cleanupAndExit) {
                    dismissDialog(dialog);
                    return;
                }
                formFragment.getJsonApi().initializeDependencyMaps();

                formFragment.getJsonApi().getAppExecutors().mainThread().execute(new Runnable() {
                    @Override
                    public void run() {
                        dismissDialog(dialog);
                        if (getView() != null && !cleanupAndExit) {
                            getView().addFormElements(views);
                            attachScreeningInputWatchers();
                            formFragment.getJsonApi().invokeRefreshLogic(null, false, null, null, mStepName, false);
                            if (formFragment.getJsonApi().skipBlankSteps()) {
                                Utils.checkIfStepHasNoSkipLogic(formFragment);
                                if (mStepName.equals(JsonFormConstants.STEP1) && !formFragment.getJsonApi().isPreviousPressed()) {
                                    formFragment.getJsonApi().getAppExecutors().diskIO().execute(new Runnable() {
                                        @Override
                                        public void run() {
                                            formFragment.skipLoadedStepsOnNextPressed();
                                        }
                                    });
                                }
                            }
                            if (isPrEPInitiationChecklistStep() || supplyDetails || lenHistory) {
                                formFragment.getJsonApi().getAppExecutors().mainThread().execute(() -> {
                                    if (getView() != null && !cleanupAndExit) {
                                        if (lenHistory) {
                                            PrEPLenHistoryAppointment.bind(formFragment.getJsonApi());
                                        } else {
                                            bindPrEPOralDispensingInputs();
                                        }
                                    }
                                });
                            }
                            String next = mStepDetails.optString(JsonFormConstants.NEXT);
                            formFragment.getJsonApi().setNextStep(next);
                            refreshPrEPInitiationNavigation();
                        }
                    }
                });
            }
        });
    }

    private void bindPrEPOralDispensingInputs() {
        JSONObject pills = JsonFormUtils.getFieldJSONObject(getView().getStep(mStepName).optJSONArray(FIELDS),
                PrEPDispensing.PILLS);
        int otherPillLimit = pills.optJSONObject(V_MAX).optInt(VALUE, 90);
        Locale locale = Locale.forLanguageTag(NativeFormLangUtils.getLanguage(formFragment.requireContext()));
        oralDispensingInputs = new PrEPOralDispensingInputs(formFragment.getJsonApi(), otherPillLimit,
                ResourceBundle.getBundle("prep_initiation", locale));
    }

    private void dismissDialog(ProgressDialog dialog) {
        if (dialog.isShowing()) {
            dialog.dismiss();
        }

    }

    private boolean isNumericScreening(JsonApi api) {
        return hasScreeningFlag(api, "prep_crcl_numeric");
    }

    private boolean hasScreeningFlag(JsonApi api, String flag) {
        JSONObject form = api.getmJSONObject();
        JSONObject global = form.optJSONObject("global");
        return isPrEPScreening(form) && global != null && global.optBoolean(flag);
    }

    private boolean isPrEPScreening(JSONObject form) {
        return STEP1.equals(mStepName) && "PrEP Screening".equals(form.optString(ENCOUNTER_TYPE))
                && Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(form.optString("properties_file_name"));
    }

    private JSONObject notScreenedCreatinineDate(JsonApi api) {
        if (!hasScreeningFlag(api, "prep_crcl_ordinary")) {
            return null;
        }
        JSONArray fields = api.getStep(STEP1).optJSONArray(FIELDS);
        JSONObject tested = JsonFormUtils.getFieldJSONObject(fields, "tested_crcl");
        if (tested != null && "no".equals(Utils.getValueAfterTranslation(tested))) {
            return JsonFormUtils.getFieldJSONObject(fields, "crcl_test_date");
        }
        return null;
    }

    private void clearNotScreenedCreatinineDate(JsonApi api) {
        JSONObject date = notScreenedCreatinineDate(api);
        if (date != null) {
            try {
                View dateInput = api.getFormDataView(STEP1 + ":crcl_test_date");
                if (dateInput instanceof EditText && ((EditText) dateInput).length() > 0) {
                    // Reset the hidden widget so reselecting Tested can write the same day's default again.
                    ((EditText) dateInput).setText("");
                }
                org.smartregister.chw.hf.utils.JsonFormUtils.clearFormValue(api, STEP1, date);
            } catch (JSONException e) {
                Timber.e(e, "Could not clear the current Not Screened creatinine date");
            }
        }
    }

    private void attachScreeningInputWatchers() {
        JsonApi api = formFragment.getJsonApi();
        if (!isPrEPScreening(api.getmJSONObject())) {
            return;
        }
        List<String> inputs = new ArrayList<>(VITAL_INPUTS);
        inputs.addAll(isNumericScreening(api) ? CLEARANCE_INPUTS
                : Collections.singletonList(PrEPScreeningWeightCriterion.FIELD));
        for (String key : inputs) {
            View view = api.getFormDataView(STEP1 + ":" + key);
            if (view instanceof EditText) {
                EditText input = (EditText) view;
                input.addTextChangedListener(new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence text, int start, int count, int after) {
                    }

                    @Override
                    public void onTextChanged(CharSequence text, int start, int before, int count) {
                    }

                    @Override
                    public void afterTextChanged(Editable text) {
                        clearRejectedScreeningInput(api, key, input);
                    }
                });
            }
        }
    }

    private void clearRejectedScreeningInput(JsonApi api, String key, EditText input) {
        if (cleanupAndExit || !input.isShown() || !input.isEnabled()
                || api.getFormDataView(STEP1 + ":" + key) != input) {
            return;
        }
        JSONObject field = JsonFormUtils.getFieldJSONObject(api.getStep(STEP1).optJSONArray(FIELDS), key);
        String stored = field == null ? "" : field.optString(VALUE);
        if (!stored.isEmpty() && !stored.contentEquals(input.getText())
                && !validate(formFragment, input, false).isValid()) {
            try {
                // Native Form keeps the previous fact when its text watcher rejects the new text.
                org.smartregister.chw.hf.utils.JsonFormUtils.clearFormValue(api, STEP1, field);
            } catch (JSONException e) {
                Timber.e(e, "Could not clear the previous creatinine calculation input");
            }
        }
    }

    @Override
    public void cleanUp() {
        cleanupAndExit = true;
        oralDispensingInputs = null;
        super.cleanUp();
    }

    @Override
    public boolean onNextClick(LinearLayout mainViews) {
        if (MarpPregnancyScreening.HIGH_RISK_STEP.equals(mStepName)) {
            String address = mStepName + ":" + MarpPregnancyScreening.CHECKLIST_FIELD;
            View checklist = formFragment.getJsonApi().getFormDataView(address);
            if (checklist instanceof LinearLayout) {
                ValidationStatus status = validate(formFragment, checklist, true);
                if (!status.isValid()) {
                    formFragment.showHighRiskChecklistError((LinearLayout) checklist, status.getErrorMessage());
                    return false;
                }
            }
        }
        String checklistKey = getRequiredChecklistKey();
        if (checklistKey != null) {
            View checklist = formFragment.getJsonApi().getFormDataView(mStepName + ":" + checklistKey);
            if (checklist instanceof LinearLayout && checklist.isShown()) {
                ValidationStatus status = validate(formFragment, checklist, false);
                if (!status.isValid()) {
                    formFragment.showChecklistError((LinearLayout) checklist, status.getErrorMessage());
                    return false;
                }
            }
        }
        return super.onNextClick(mainViews);
    }

    @Override
    public void onCheckedChanged(CompoundButton button, boolean isChecked) {
        super.onCheckedChanged(button, isChecked);
        String checklistKey = getRequiredChecklistKey();
        Object changedKey = button.getTag(com.vijay.jsonwizard.R.id.key);
        if (isChecked && oralDispensingInputs != null) {
            oralDispensingInputs.radioChanged(changedKey, button.getTag(com.vijay.jsonwizard.R.id.childKey));
        }
        if (isChecked && (PrEPPreviousStart.PRIMARY_STATUS.equals(changedKey)
                || PrEPPreviousStart.ALTERNATE_STATUS.equals(changedKey))) {
            refreshPrEPInitiationNavigation();
        }
        if (isChecked && PrEPInitiationActionHelper.NOT_INITIATED_REASONS.equals(changedKey)
                && formFragment.savesNotInitiatedOnStatusPage()) {
            updatePrEPChecklistError(PrEPInitiationActionHelper.NOT_INITIATED_REASONS, null);
        }
        if (isChecked && button instanceof CheckBox && PREP_INITIATION_CHECKLISTS.contains(changedKey)
                && isPrEPInitiationChecklistStep()) {
            updatePrEPChecklistError((String) changedKey, null);
        }
        if (isChecked && PrEPDispensing.DRUG.equals(changedKey)) {
            formFragment.refreshPrEPInjectionSiteOptions(mStepName);
        }
        if (isChecked && "tested_crcl".equals(changedKey)) {
            clearNotScreenedCreatinineDate(formFragment.getJsonApi());
        }
        if (isChecked && button.isShown() && "prep_crcl_serum_unit".equals(changedKey)) {
            JsonApi api = formFragment.getJsonApi();
            if (isNumericScreening(api)) {
                for (String key : CLEARANCE_INPUTS) {
                    View view = api.getFormDataView(STEP1 + ":" + key);
                    if (view instanceof EditText) {
                        clearRejectedScreeningInput(api, key, (EditText) view);
                    }
                }
            }
        }
        boolean changedSchool = MarpAgywScreening.CHECKLIST_FIELD.equals(checklistKey)
                && MarpAgywScreening.SCHOOL_FIELD.equals(changedKey);
        if (isChecked && checklistKey != null && (checklistKey.equals(changedKey) || changedSchool)) {
            formFragment.dismissChecklistError();
        }
        if (MarpPregnancyScreening.HIGH_RISK_STEP.equals(mStepName) && isChecked
                && MarpPregnancyScreening.CHECKLIST_FIELD.equals(button.getTag(com.vijay.jsonwizard.R.id.key))) {
            formFragment.dismissHighRiskChecklistError();
        }
    }

    private void refreshPrEPInitiationNavigation() {
        JsonApi api = formFragment.getJsonApi();
        if (STEP1.equals(mStepName) && formFragment.getView() != null
                && PrEPInitiationActionHelper.isOrdinaryInitiationForm(api.getmJSONObject())) {
            boolean saveHere = formFragment.savesNotInitiatedOnStatusPage();
            api.setNextStep(saveHere ? "" : api.getStep(STEP1).optString(JsonFormConstants.NEXT));
            if (formFragment.getMenu() != null) {
                formFragment.updateVisibilityOfNextAndSave(!saveHere, saveHere);
            }
        }
    }

    private String getRequiredChecklistKey() {
        JSONObject form = formFragment.getJsonApi().getmJSONObject();
        if (MarpAgywScreening.isScreeningStep(form, mStepName)) {
            return MarpAgywScreening.CHECKLIST_FIELD;
        }
        if (MarpOtherGroupsScreening.isScreeningStep(form, mStepName)) {
            return MarpOtherGroupsScreening.CHECKLIST_FIELD;
        }
        if (MarpDiscordantCoupleScreening.isScreeningStep(form, mStepName)) {
            return MarpDiscordantCoupleScreening.PARTNER_PARAMETERS;
        }
        return null;
    }

    @Override
    public boolean executeRefreshLogicForNextStep() {
        if (formFragment.savesNotInitiatedOnStatusPage()) {
            return true;
        }
        JsonApi api = formFragment.getJsonApi();
        JSONObject form = api.getmJSONObject();
        String next;
        if (MarpPregnancyScreening.isIntakeStep(form, mStepName)) {
            next = MarpPregnancyScreening.nextStep(form);
        } else if (MarpPregnancyScreening.HIGH_RISK_STEP.equals(mStepName)
                && MarpPregnancyScreening.isIntakeStep(form, MarpPregnancyScreening.INTAKE_STEP)) {
            next = MarpPregnancyScreening.highRiskOutcome(form);
        } else {
            try {
                next = MarpSexualBehaviourScreening.nextStepAfterNo(api, mStepName);
            } catch (JSONException e) {
                Timber.e(e, "Could not prepare the MARP Sexual Behaviour route");
                return true;
            }
            if (next.isEmpty()) {
                return super.executeRefreshLogicForNextStep();
            }
        }
        if (next.isEmpty() || !form.has(next)) {
            return true;
        }
        api.setNextStep(next);
        return super.executeRefreshLogicForNextStep();
    }

    @Override
    protected boolean moveToNextWizardStep() {
        final String nextStep = getFormFragment().getJsonApi().nextStep();
        if (!"".equals(nextStep)) {
            JsonFormFragment next = KvpScreeningJsonFormFragment.getFormFragment(nextStep);
            getView().hideKeyBoard();
            getView().transactThis(next);
        }
        return false;
    }
}
