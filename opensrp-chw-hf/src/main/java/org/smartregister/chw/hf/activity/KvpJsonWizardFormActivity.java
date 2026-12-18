package org.smartregister.chw.hf.activity;

import org.smartregister.chw.hf.interactor.LinkedMarpAnswers;
import static com.vijay.jsonwizard.constants.JsonFormConstants.ENCOUNTER_TYPE;
import static com.vijay.jsonwizard.constants.JsonFormConstants.FIELDS;
import static com.vijay.jsonwizard.constants.JsonFormConstants.IS_VISIBLE;
import static com.vijay.jsonwizard.constants.JsonFormConstants.KEY;
import static com.vijay.jsonwizard.constants.JsonFormConstants.MAX_DATE;
import static com.vijay.jsonwizard.constants.JsonFormConstants.MLS.PROPERTIES_FILE_NAME;
import static com.vijay.jsonwizard.constants.JsonFormConstants.OPTIONS_FIELD_NAME;
import static com.vijay.jsonwizard.constants.JsonFormConstants.STEP1;
import static com.vijay.jsonwizard.constants.JsonFormConstants.VALUE;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult.RECORDED_RAW;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult.RECORDED_UNIT;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult.SERUM_UNIT;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.COLLECTION_DAY;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.COLLECTION_DAY_FUTURE_ERROR;
import static org.smartregister.chw.hf.utils.JsonFormUtils.getFieldJSONObject;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.rengwuxian.materialedittext.MaterialEditText;
import com.rengwuxian.materialedittext.validation.METValidator;
import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.utils.Utils;

import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.hf.actionhelper.prep.PrEPInitiationActionHelper;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPCarriedAnswers;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitialScreeningReasons;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult;
import org.smartregister.chw.hf.fragment.KvpScreeningJsonFormFragment;
import org.smartregister.chw.hf.fragment.PrEPEligibilityReasonDisplay.Reason;
import org.smartregister.chw.hf.fragment.PrEPEligibilityWarningBinding;
import org.smartregister.chw.hf.utils.JsonFormUtils;
import org.smartregister.chw.hf.utils.MarpAgywScreening;
import org.smartregister.chw.hf.utils.MarpDiscordantCoupleScreening;
import org.smartregister.chw.hf.utils.MarpOtherGroupsScreening;
import org.smartregister.chw.hf.utils.MarpPregnancyScreening;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.PrEPMarpHepatitis;
import org.smartregister.family.activity.FamilyWizardFormActivity;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

public class KvpJsonWizardFormActivity extends FamilyWizardFormActivity {
    private static final DateTimeFormatter DATE_PICKER_FORMAT = DateTimeFormat.forPattern("dd-MM-yyyy");

    private static final String STOPPING_REASON_STEP = "step2";
    public static final String STOPPING_REASON_FIELD = "reasons_stopping_prep";
    private static final String OTHER_STOPPING_REASON_FIELD = "other_reason_stopping_prep";
    public static final String STOPPING_REASON_LAUNCH = "prep_history_stopping_launch";
    public static final String STOPPING_REASONS_EDITED = "prep_history_stopping_edited";

    private static final String PENDING_HBV_WAITING = "pending_hbv_waiting";
    private static final String PENDING_HEPATITIS_WAITING = "pending_hepatitis_waiting";
    private static final String PENDING_HBV_CODE = "pending_hbv_code";
    private static final String PENDING_HCV_CODE = "pending_hcv_code";
    private static final String HBV_TESTED = "tested_hbv";
    private static final String HBV_RETURNED = "hbv_result_given";
    private static final String HBV_RESULT = "hbv_results";
    private static final String HCV_TESTED = "tested_hcv";
    private static final String HCV_RETURNED = "hcv_result_given";
    private static final String HCV_RESULT = "hcv_results";
    private static final int RESTORE_HBV_TESTED = 1;
    private static final int RESTORE_HBV_RETURNED = 2;
    private static final int RESTORE_HCV_TESTED = 4;
    private static final int RESTORE_HCV_RETURNED = 8;
    private static final int RESTORE_HCV_RESULT = 16;
    private static final int RESTORE_HBV_RESULT = 32;
    private static final int RESTORE_HBV_WAITING = RESTORE_HBV_TESTED | RESTORE_HBV_RETURNED;
    private static final int RESTORE_HCV_WAITING = RESTORE_HCV_TESTED | RESTORE_HCV_RETURNED;
    private static final int RESTORE_HBV = RESTORE_HBV_WAITING | RESTORE_HBV_RESULT;
    private static final int RESTORE_HCV = RESTORE_HCV_WAITING | RESTORE_HCV_RESULT;

    private static final List<String> RETIRED_GROUPS = Arrays.asList(
            "prisoner", "rumandee", "mobile_population", "other_vulnerable_population");
    private static final List<String> RETIRED_QUESTIONS = Arrays.asList(
            "prisoner_or_rumandee", "is_prisoner", "is_rumandee", "mobile_population", "is_mobile_population",
            "is_ovp_kvp");
    private static final List<String> RETIRED_PROMPTS = Arrays.asList(
            "prompt_for_prisoners_kvp", "prompt_for_rumandee_kvp", "prompt_for_mobile_population_kvp");

    private final PrEPEligibilityWarningBinding prepWarning = new PrEPEligibilityWarningBinding(
            task -> getAppExecutors().mainThread().execute(task),
            (view, visible) -> super.toggleViewVisibility(view, visible, false));

    @Nullable
    private String pendingSerumReading;
    private boolean stoppingReasonsEdited;
    private boolean awaitingInitialForm = true;
    @Nullable
    private Bundle restoredFormState;
    private int pendingHepatitis;
    @Nullable
    private String pendingHbvCode;
    @Nullable
    private String pendingHcvCode;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        stoppingReasonsEdited = savedInstanceState != null && savedInstanceState.getBoolean(STOPPING_REASONS_EDITED);
        restoredFormState = savedInstanceState;
        super.onCreate(savedInstanceState);
        restoredFormState = null;
        if (isPrEPVisitForm()) {
            getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(this::applyMarpLocks);
            resetFocus();
        }
    }

    private void applyMarpLocks() {
        JSONObject step = getStep(STEP1);
        JSONArray fields = step == null ? null : step.optJSONArray(FIELDS);
        for (int index = 0; fields != null && index < fields.length(); index++) {
            JSONObject field = fields.optJSONObject(index);
            if (field != null && field.optBoolean(LinkedMarpAnswers.LOCK)) {
                LinkedMarpAnswers.lock(getFormDataView(STEP1 + ":" + field.optString("key")));
            }
        }
    }

    @Override
    public void resetFocus() {
        if (!isPrEPVisitForm()) {
            super.resetFocus();
            return;
        }

        // Native Forms calls resetFocus after mounting each page and normally focuses a 1 dp EditText.
        // Give the wizard container initial focus so its editors can still take focus on deliberate input.
        ViewGroup container = findViewById(R.id.container);
        findViewById(R.id.default_focus_view).setVisibility(View.INVISIBLE);
        container.setFocusableInTouchMode(true);
        container.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        container.requestFocus();

        InputMethodManager inputMethod = getSystemService(InputMethodManager.class);
        if (inputMethod != null && container.getWindowToken() != null) {
            inputMethod.hideSoftInputFromWindow(container.getWindowToken(), 0);
        }
    }

    private boolean isPrEPVisitForm() {
        JSONObject form = getmJSONObject();
        if (form == null) {
            return false;
        }
        String formName = form.optString(PROPERTIES_FILE_NAME);
        return Constants.PrEP_FOLLOWUP_FORMS.VISIT_TYPE.equals(formName)
                || Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(formName)
                || Constants.PrEP_FOLLOWUP_FORMS.INITIATION.equals(formName)
                || Constants.PrEP_FOLLOWUP_FORMS.OTHER_SERVICES.equals(formName);
    }

    static boolean isPrEPInitiationForm(String payload) {
        try {
            return isPrEPInitiationForm(new JSONObject(payload));
        } catch (JSONException e) {
            return false;
        }
    }

    static boolean isPrEPInitiationForm(JSONObject form) {
        return stoppingReasonsField(form) != null;
    }

    @Nullable
    private static JSONObject stoppingReasonsField(JSONObject form) {
        if (form == null || !"PrEP Initiation".equals(form.optString("encounter_type"))
                || !Constants.PrEP_FOLLOWUP_FORMS.INITIATION.equals(form.optString(PROPERTIES_FILE_NAME))) {
            return null;
        }
        JSONObject step = form.optJSONObject(STOPPING_REASON_STEP);
        JSONArray fields = step == null ? null : step.optJSONArray(FIELDS);
        JSONObject field = fields == null ? null : getFieldJSONObject(fields, STOPPING_REASON_FIELD);
        return field != null && "check_box".equals(field.optString("type")) ? field : null;
    }

    static boolean hasMixedStoppingReasons(JSONObject form) {
        JSONObject reasons = stoppingReasonsField(form);
        JSONArray options = reasons == null ? null : reasons.optJSONArray(OPTIONS_FIELD_NAME);
        boolean hiv = false;
        boolean other = false;
        for (int i = 0; options != null && i < options.length(); i++) {
            JSONObject option = options.optJSONObject(i);
            if (option != null && option.optBoolean(VALUE)) {
                if ("hiv_positive".equals(option.optString(KEY))) {
                    hiv = true;
                } else {
                    other = true;
                }
            }
        }
        return hiv && other;
    }

    public boolean isHistoryStoppingReasonsPage(String step) {
        return STOPPING_REASON_STEP.equals(step) && getIntent().getStringExtra(STOPPING_REASON_LAUNCH) != null
                && stoppingReasonsField(getmJSONObject()) != null;
    }

    public boolean restoresMixedStoppingReasons() {
        return hasMixedStoppingReasons(getmJSONObject());
    }

    public void recordStoppingReasonClick() {
        stoppingReasonsEdited = true;
    }

    public void includeStoppingReasonResult(Intent result) {
        result.putExtra(STOPPING_REASON_LAUNCH, getIntent().getStringExtra(STOPPING_REASON_LAUNCH));
        result.putExtra(STOPPING_REASONS_EDITED, stoppingReasonsEdited);
    }

    @Override
    public void setmJSONObject(JSONObject form) {
        if (form != getmJSONObject()) {
            pendingSerumReading = null;
            if (form != null && "PrEP Screening".equals(form.optString(ENCOUNTER_TYPE))
                    && Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(form.optString(PROPERTIES_FILE_NAME))) {
                CtcIdInput.clearInvalidPrefill(form, "prep_ctc_id");
            }
            pendingHbvCode = null;
            pendingHcvCode = null;
            pendingHepatitis = awaitingInitialForm
                    ? initialCarriedHepatitis(form, "hbv", PrepTestResults.HBV, RESTORE_HBV_WAITING)
                    | initialCarriedHepatitis(form, "hcv", PrepTestResults.HCV, RESTORE_HCV_WAITING)
                    : 0;
            awaitingInitialForm = false;
        }
        if (form != null && Constants.EVENT_TYPE.KVP_REGISTRATION.equalsIgnoreCase(form.optString("encounter_type"))) {
            discardRetiredScreeningGroups(form);
        }
        prepWarning.setForm(form);
        super.setmJSONObject(form);
        if (PrEPInitialScreeningReasons.hasContext(form)) {
            setPrEPScreeningReasonSource(form, () -> PrEPInitialScreeningReasons.currentReasons(form));
        }
    }

    private int initialCarriedHepatitis(@Nullable JSONObject form, String virus, String resultType, int waitingMask) {
        if (!hasCarriedHepatitis(form, virus, resultType)) {
            return 0;
        }
        JSONObject global = form.optJSONObject("global");
        JSONObject step = form.optJSONObject(STEP1);
        if (global == null || !global.optBoolean("should_record_" + virus + "_tests") || step == null) {
            return 0;
        }
        boolean hcv = PrepTestResults.HCV.equals(resultType);
        int restoreMask = hcv ? RESTORE_HCV : RESTORE_HBV;
        if (restoredFormState != null) {
            // Native Form saves the live answers, including any cleared when a field was hidden.
            int pending = restoredFormState.getInt(PENDING_HEPATITIS_WAITING,
                    restoredFormState.getInt(PENDING_HBV_WAITING));
            if (hcv) {
                pendingHcvCode = restoredFormState.getString(PENDING_HCV_CODE);
            } else {
                pendingHbvCode = restoredFormState.getString(PENDING_HBV_CODE);
            }
            return pending & restoreMask;
        }
        return initialPreparedHepatitis(step, virus, hcv, waitingMask, restoreMask);
    }

    private boolean hasCarriedHepatitis(@Nullable JSONObject form, String virus, String resultType) {
        return form != null && "PrEP Screening".equals(form.optString(ENCOUNTER_TYPE))
                && (PrEPCarriedAnswers.hasSuggestion(form, "tested_" + virus)
                    || !form.optString(PrEPMarpHepatitis.key(resultType)).trim().isEmpty());
    }

    private int initialPreparedHepatitis(JSONObject step, String virus, boolean hcv, int waitingMask, int restoreMask) {
        // The prepared launch supplies the carried codes before the dependent widgets become visible.
        JSONArray fields = step.optJSONArray(FIELDS);
        JSONObject result = getFieldJSONObject(fields, virus + "_results");
        if (result == null
                || !"yes".equals(Utils.getValueAfterTranslation(getFieldJSONObject(fields, "tested_" + virus)))) {
            return 0;
        }
        String returned = Utils.getValueAfterTranslation(getFieldJSONObject(fields, virus + "_result_given"));
        String code = Utils.getValueAfterTranslation(result);
        if ("no".equals(returned) && code.isEmpty()) {
            return waitingMask;
        }
        if ("yes".equals(returned) && !code.trim().isEmpty()
                && getFieldJSONObject(result.optJSONArray(OPTIONS_FIELD_NAME), code) != null) {
            if (hcv) {
                pendingHcvCode = code;
            } else {
                pendingHbvCode = code;
            }
            return restoreMask;
        }
        return 0;
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STOPPING_REASONS_EDITED, stoppingReasonsEdited);
        if (pendingHepatitis != 0) {
            outState.putInt(PENDING_HEPATITIS_WAITING, pendingHepatitis);
            if ((pendingHepatitis & RESTORE_HBV) != 0 && pendingHbvCode != null) {
                outState.putString(PENDING_HBV_CODE, pendingHbvCode);
            }
            if ((pendingHepatitis & RESTORE_HCV) != 0 && pendingHcvCode != null) {
                outState.putString(PENDING_HCV_CODE, pendingHcvCode);
            }
        }
    }

    /**
     * Supplies the current authoritative reasons for this exact Screening form. The source runs on
     * the main thread and returns a complete, stable set for the latest committed state. Return
     * null while a result is unavailable, or an empty set when the result has no reasons. Call
     * again to refresh after a source update outside the widget write path.
     */
    @MainThread
    public void setPrEPScreeningReasonSource(JSONObject form, @Nullable Supplier<Set<Reason>> source) {
        prepWarning.setReasonSource(form, source);
    }

    @MainThread
    public void onPrEPScreeningPageCreated(JSONObject form, View page, String step) {
        prepWarning.openPage(form, page, step);
    }

    @MainThread
    public void attachPrEPScreeningWarning(View page, List<View> views) {
        prepWarning.attach(page, views);
    }

    @MainThread
    public void detachPrEPScreeningWarning(View page) {
        prepWarning.detach(page);
    }

    @Override
    protected void onDestroy() {
        pendingHepatitis = 0;
        pendingHbvCode = null;
        pendingHcvCode = null;
        prepWarning.setForm(null);
        super.onDestroy();
    }

    // Remove answers from older form snapshots before Native Forms indexes fields or restores the UI.
    private static void discardRetiredScreeningGroups(JSONObject form) {
        boolean female = form.has("step9");
        JSONObject otherGroups = form.optJSONObject(female ? "step7" : "step6");
        JSONObject enrollment = form.optJSONObject(female ? "step9" : "step8");
        if (otherGroups == null || enrollment == null) {
            return;
        }
        JSONArray fields = enrollment.optJSONArray(FIELDS);
        JSONObject group = getFieldJSONObject(fields, "client_group");
        if (group == null) {
            return;
        }

        boolean hadRetiredQuestions = removeEntries(otherGroups.optJSONArray(FIELDS), RETIRED_QUESTIONS);
        removeEntries(fields, RETIRED_PROMPTS);
        removeEntries(group.optJSONArray(OPTIONS_FIELD_NAME), RETIRED_GROUPS);
        boolean retiredSelection = RETIRED_GROUPS.contains(Utils.getValueAfterTranslation(group));
        if (retiredSelection) {
            group.remove(VALUE);
        }
        JSONObject secondaryGroups = getFieldJSONObject(fields, "other_screened_client_group");
        String secondary = secondaryGroups == null ? "" : secondaryGroups.optString(VALUE);
        if (hadRetiredQuestions || retiredSelection || RETIRED_GROUPS.stream().anyMatch(secondary::contains)) {
            // Recalculate the outcome and secondary groups from the current screening rules.
            JSONObject shouldEnroll = getFieldJSONObject(fields, "should_enroll");
            if (shouldEnroll != null) {
                shouldEnroll.remove(VALUE);
            }
            if (secondaryGroups != null) {
                secondaryGroups.remove(VALUE);
            }
        }
    }

    private static boolean removeEntries(JSONArray entries, List<String> keys) {
        if (entries == null) {
            return false;
        }
        int previousSize = entries.length();
        for (int i = previousSize - 1; i >= 0; i--) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry != null && keys.contains(entry.optString(KEY))) {
                entries.remove(i);
            }
        }
        return entries.length() < previousSize;
    }

    @Override
    public synchronized void initializeFormFragment() {
        String step = MarpPregnancyScreening.firstStep(getmJSONObject());
        KvpScreeningJsonFormFragment formFragment = KvpScreeningJsonFormFragment.getFormFragment(step);
        getSupportFragmentManager().beginTransaction()
                .add(com.vijay.jsonwizard.R.id.container, formFragment).commitAllowingStateLoss();
    }

    @Override
    public void addFormDataView(View view) {
        super.addFormDataView(view);
        CtcIdInput.bindRequiredCaption(view, "prep_ctc_id");
        if (!(view instanceof MaterialEditText)) {
            return;
        }
        Object address = view.getTag(R.id.address);
        configurePrEPInput((MaterialEditText) view);
        PrEPBloodPressureInput.bind(this, (MaterialEditText) view);
        if (!isPrEPScreeningSerumForm()) {
            return;
        }
        if ((STEP1 + ":" + COLLECTION_DAY).equals(address)) {
            bindCollectionDay((MaterialEditText) view);
        } else if (("step1:" + PrEPScreeningCreatinineResult.rawField("umol_l")).equals(address)) {
            bindSerumReading((MaterialEditText) view, "umol_l");
        } else if (("step1:" + PrEPScreeningCreatinineResult.rawField("mg_dl")).equals(address)) {
            bindSerumReading((MaterialEditText) view, "mg_dl");
        }
    }

    private void configurePrEPInput(MaterialEditText input) {
        String encounter = getmJSONObject().optString(ENCOUNTER_TYPE);
        if (!"PrEP Screening".equals(encounter) && !"PrEP Initiation".equals(encounter)) {
            return;
        }
        if ((input.getInputType() & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_NUMBER) {
            // Length filters and Native Form validators are independent of the visual counter.
            input.setMaxCharacters(0);
            input.setMinCharacters(0);
        }
        // Keep the full translated question and required marker in the same relevance-controlled row.
        if (!"PrEP Initiation".equals(encounter) || !String.valueOf(input.getTag(R.id.address)).startsWith("step2:")
                || android.text.TextUtils.isEmpty(input.getHint()) || !(input.getParent() instanceof RelativeLayout)) {
            return;
        }
        RelativeLayout row = (RelativeLayout) input.getParent();
        TextView caption = new TextView(this);
        caption.setId(View.generateViewId());
        caption.setLabelFor(input.getId());
        caption.setText(input.getHint());
        caption.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, input.getTextSize());
        caption.setTextColor(input.getTextColors());
        caption.setPaddingRelative(input.getPaddingStart(), 0, input.getPaddingEnd(), 0);
        row.addView(caption, 0, new RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.WRAP_CONTENT));
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) input.getLayoutParams();
        params.removeRule(RelativeLayout.ALIGN_PARENT_TOP);
        params.addRule(RelativeLayout.BELOW, caption.getId());
        input.setLayoutParams(params);
        input.setFloatingLabel(MaterialEditText.FLOATING_LABEL_NONE);
        input.setHint("");
    }

    private void bindCollectionDay(MaterialEditText date) {
        JSONObject field = (JSONObject) date.getTag(R.id.json_object);
        if (field == null || !field.has(COLLECTION_DAY_FUTURE_ERROR)) {
            return;
        }
        LocalDate visitDay = DATE_PICKER_FORMAT.parseLocalDate(field.optString(MAX_DATE));
        // Native Form's max_date caps the picker. Save runs the widget validators and writes the
        // locale-independent tag, so check both the displayed entry and the value Save will write.
        date.addValidator(new METValidator(field.optString(COLLECTION_DAY_FUTURE_ERROR)) {
            @Override
            public boolean isValid(@NonNull CharSequence text, boolean isEmpty) {
                return !date.isShown() || (!isAfterVisitDay(text.toString(), visitDay)
                        && !isAfterVisitDay((String) date.getTag(R.id.locale_independent_value), visitDay));
            }
        });
    }

    private static boolean isAfterVisitDay(String value, LocalDate visitDay) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        try {
            return DATE_PICKER_FORMAT.parseLocalDate(value).isAfter(visitDay);
        } catch (IllegalArgumentException invalidDate) {
            return false;
        }
    }

    private boolean isPrEPScreeningSerumForm() {
        JSONObject form = getmJSONObject();
        return form != null && Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(form.optString(PROPERTIES_FILE_NAME))
                && form.optJSONObject("global") != null && form.optJSONObject("global").optBoolean("prep_crcl_numeric");
    }

    private String selectedSerumUnit() {
        return Utils.getValueAfterTranslation(getFieldJSONObject(getStep(STEP1).optJSONArray(FIELDS), SERUM_UNIT));
    }

    private void bindSerumReading(MaterialEditText reading, String unit) {
        String fieldKey = PrEPScreeningCreatinineResult.rawField(unit);
        JSONObject field = getFieldJSONObject(getStep(STEP1).optJSONArray(FIELDS), fieldKey);
        JSONObject global = getmJSONObject().optJSONObject("global");
        METValidator range = new METValidator(field.optJSONObject("v_numeric").optString("err")) {
            @Override
            public boolean isValid(@NonNull CharSequence text, boolean isEmpty) {
                return PrEPScreeningCreatinineResult.acceptsScreeningReading(unit, text.toString(),
                        global.optString(RECORDED_UNIT), global.optString(RECORDED_RAW));
            }
        };
        reading.addValidator(range);
        reading.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {
                // React only after the edit is complete.
            }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                // React only after the edit is complete.
            }

            @Override
            public void afterTextChanged(Editable text) {
                if (unit.equals(selectedSerumUnit()) && !range.isValid(text, text.length() == 0)) {
                    // Native Form skips writes for invalid text. Clear the prior fact so its CrCl cannot linger.
                    try {
                        writeValue(STEP1, fieldKey, "", "", "", "", false);
                    } catch (JSONException e) {
                        throw new IllegalStateException("Cannot clear the invalid serum creatinine reading", e);
                    }
                }
            }
        });
    }

    private View serumReading(String unit) {
        String field = PrEPScreeningCreatinineResult.rawField(unit);
        return field == null ? null : getFormDataView(STEP1 + ":" + field);
    }

    @Override
    protected void widgetsWriteValue(String step, String key, String value, String entityParent,
                                     String entity, String entityId, boolean popup) throws JSONException {
        if (!popup && STEP1.equals(step) && SERUM_UNIT.equals(key) && isPrEPScreeningSerumForm()) {
            String previousUnit = selectedSerumUnit();
            if (!previousUnit.equals(value)) {
                View previous = serumReading(previousUnit);
                if (!(previous instanceof MaterialEditText) || serumReading(value) == null) {
                    pendingSerumReading = null;
                } else if (pendingSerumReading == null) {
                    pendingSerumReading = ((MaterialEditText) previous).getText().toString();
                }
            }
        }
        if (!popup && STEP1.equals(step) && "no".equals(value)) {
            if (HBV_TESTED.equals(key) || (HBV_RETURNED.equals(key) && pendingHbvCode != null)) {
                pendingHepatitis &= ~RESTORE_HBV;
            } else if (HCV_TESTED.equals(key) || (HCV_RETURNED.equals(key) && pendingHcvCode != null)) {
                pendingHepatitis &= ~RESTORE_HCV;
            }
        }
        JSONObject form = getmJSONObject();
        if (!popup && MarpPregnancyScreening.isIntakeStep(form, step)) {
            String previousRoute = MarpPregnancyScreening.nextStep(form);
            super.widgetsWriteValue(step, key, value, entityParent, entity, entityId, false);
            MarpPregnancyScreening.discardBranchAnswers(this, previousRoute, MarpPregnancyScreening.nextStep(form));
        } else {
            super.widgetsWriteValue(step, key, value, entityParent, entity, entityId, popup);
            if (!popup && !value.isEmpty()) {
                MarpDiscordantCoupleScreening.onRadioAnswerChanged(this, step, key);
                MarpAgywScreening.onRadioAnswerChanged(this, step, key);
            }
            if (!popup && form != null && "step1".equals(step) && "drug_use".equals(key) && "no".equals(value)
                    && Constants.EVENT_TYPE.KVP_REGISTRATION.equalsIgnoreCase(form.optString("encounter_type"))) {
                JSONObject injectionStep = form.optJSONObject("step2");
                if (injectionStep != null) {
                    JsonFormUtils.clearFormValue(this, "step2", JsonFormUtils.getFieldJSONObject(
                            injectionStep.optJSONArray("fields"), "drug_injection"));
                    JsonFormUtils.clearFormValue(this, "step2", JsonFormUtils.getFieldJSONObject(
                            injectionStep.optJSONArray("fields"), "is_pwid"));
                }
            }
        }
        if (!popup && STEP1.equals(step)) {
            prepWarning.refresh(form);
        }
        if (!popup && OTHER_STOPPING_REASON_FIELD.equals(key) && isHistoryStoppingReasonsPage(step)) {
            JSONObject other = getFieldJSONObject(form.getJSONObject(step).optJSONArray(FIELDS), key);
            if (other != null) {
                // Native Forms trims field writes. Keep the History input verbatim in the wizard state.
                other.put(VALUE, value);
            }
        }
    }

    @Override
    protected void checkBoxWriteValue(String step, String parentKey, String childObjectKey,
                                      String childKey, String value, boolean popup) throws JSONException {
        super.checkBoxWriteValue(step, parentKey, childObjectKey, childKey, value, popup);
        JSONObject form = getmJSONObject();
        if (!popup && MarpDiscordantCoupleScreening.PARTNER_PARAMETERS.equals(parentKey)
                && MarpDiscordantCoupleScreening.isScreeningStep(form, step)) {
            MarpDiscordantCoupleScreening.refreshEligibility(this);
        }
        if (!popup && MarpAgywScreening.CHECKLIST_FIELD.equals(parentKey)
                && MarpAgywScreening.isScreeningStep(form, step)) {
            MarpAgywScreening.refreshEligibility(this);
        }
        if (!popup && MarpOtherGroupsScreening.CHECKLIST_FIELD.equals(parentKey)
                && MarpOtherGroupsScreening.isScreeningStep(form, step)) {
            MarpOtherGroupsScreening.refreshEligibility(this, step);
        }
        if (!popup && MarpPregnancyScreening.HIGH_RISK_STEP.equals(step)
                && MarpPregnancyScreening.CHECKLIST_FIELD.equals(parentKey)
                && MarpPregnancyScreening.HIGH_RISK_STEP.equals(MarpPregnancyScreening.nextStep(form))
                && !MarpPregnancyScreening.ENROLLMENT_STEP.equals(MarpPregnancyScreening.highRiskOutcome(form))) {
            MarpPregnancyScreening.discardBranchAnswers(this, MarpPregnancyScreening.ENROLLMENT_STEP, "");
        }
    }

    @Override
    protected void toggleViewVisibility(View view, boolean visible, boolean popup) {
        if (!popup && prepWarning.handlesNativeVisibility(view, visible)) {
            return;
        }
        super.toggleViewVisibility(view, visible, popup);
        if (visible && !popup && pendingSerumReading != null && view instanceof MaterialEditText
                && view == serumReading(selectedSerumUnit())) {
            // Native Form clears hidden input values. Move the text when the new unit's field is shown.
            MaterialEditText reading = (MaterialEditText) view;
            String raw = pendingSerumReading;
            pendingSerumReading = null;
            reading.setText(raw);
        }
        if (visible && !popup && view instanceof LinearLayout
                && ("step2:" + PrEPInitiationActionHelper.SIDE_EFFECTS).equals(view.getTag(R.id.address))
                && PrEPInitiationActionHelper.isOrdinaryInitiationForm(getmJSONObject())) {
            KvpScreeningJsonFormFragment.collapseHiddenPrEPInjectionSiteRows((LinearLayout) view);
        }
        if (visible && !popup && pendingHepatitis != 0) {
            restoreLinkedAnswer(view, HBV_TESTED, RESTORE_HBV_TESTED, "yes");
            restoreLinkedAnswer(view, HBV_RETURNED, RESTORE_HBV_RETURNED, pendingHbvCode == null ? "no" : "yes");
            if (pendingHbvCode != null) {
                restoreLinkedAnswer(view, HBV_RESULT, RESTORE_HBV_RESULT, pendingHbvCode);
            }
            restoreLinkedAnswer(view, HCV_TESTED, RESTORE_HCV_TESTED, "yes");
            restoreLinkedAnswer(view, HCV_RETURNED, RESTORE_HCV_RETURNED, pendingHcvCode == null ? "no" : "yes");
            if (pendingHcvCode != null) {
                restoreLinkedAnswer(view, HCV_RESULT, RESTORE_HCV_RESULT, pendingHcvCode);
            }
        }
        if (visible && !popup && view instanceof ViewGroup && "client_group".equals(view.getTag(R.id.key))
                && Constants.EVENT_TYPE.KVP_REGISTRATION.equalsIgnoreCase(getmJSONObject().optString("encounter_type"))) {
            selectSoleEnrollmentOption((ViewGroup) view);
        }
    }

    private void restoreLinkedAnswer(View view, String key, int pending, String answer) {
        String address = STEP1 + ":" + key;
        if ((pendingHepatitis & pending) == 0 || !address.equals(view.getTag(R.id.address))) {
            return;
        }
        // A callback for an old page cannot supply the currently registered radio group.
        View group = getFormDataView(address);
        if (!(group instanceof RadioGroup) || (group != view && group.getParent() != view)
                || !group.isEnabled() || group.getVisibility() != View.VISIBLE) {
            return;
        }
        JSONObject step = getmJSONObject().optJSONObject(STEP1);
        JSONObject field = step == null ? null : getFieldJSONObject(step.optJSONArray(FIELDS), key);
        if (field == null || !field.optBoolean(IS_VISIBLE)) {
            return;
        }
        // Consume before the stock listener writes the answer and re-evaluates relevance.
        pendingHepatitis &= ~pending;
        if (!Utils.getValueAfterTranslation(field).isEmpty()) {
            return;
        }
        RadioButton suggested = null;
        for (RadioButton option : Utils.getRadioButtons((RadioGroup) group)) {
            if (option.isChecked()) {
                return;
            }
            if (option.isEnabled() && answer.equals(option.getTag(R.id.childKey))) {
                suggested = option;
            }
        }
        if (suggested != null) {
            suggested.setChecked(true);
        }
    }

    static void selectSoleEnrollmentOption(ViewGroup group) {
        List<RadioButton> options = Utils.getRadioButtons(group);
        if (options.size() == 1) {
            RadioButton option = options.get(0);
            // Use the widget after relevance makes it available so Save validates the checked radio.
            if (option.isEnabled() && !option.isChecked()) {
                option.setChecked(true);
            }
        }
    }
}
