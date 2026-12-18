package org.smartregister.chw.hf.activity;

import org.smartregister.chw.hf.interactor.MarpPrEPLink;
import org.smartregister.chw.hf.interactor.LinkedMarpAnswers;
import static com.vijay.jsonwizard.constants.JsonFormConstants.FIELDS;
import static com.vijay.jsonwizard.constants.JsonFormConstants.IS_VISIBLE;
import static com.vijay.jsonwizard.constants.JsonFormConstants.STEP1;
import static org.smartregister.chw.hf.utils.JsonFormUtils.getFieldJSONObject;

import android.app.ProgressDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Toast;

import androidx.lifecycle.ViewModelProvider;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.constants.JsonFormConstants;
import com.vijay.jsonwizard.fragments.JsonWizardFormFragment;
import com.vijay.jsonwizard.utils.Utils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.chw.hf.interactor.PrEPRegistrationSave;
import org.smartregister.chw.hf.interactor.PrEPRegistrationSave.Outcome;
import org.smartregister.chw.hf.utils.MarpPrepRegistrationReadback.PregnancyAnswers;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.family.activity.FamilyWizardFormActivity;

public class PrEPRegistrationFormActivity extends FamilyWizardFormActivity {
    static final String SUBMISSION_ID = "prep_registration_submission";
    static final String ENROLLED = "prep_registration_enrolled";

    private static final String CONSENT = "agreed_to_use_prep";
    private static final String PREGNANCY = "is_the_client_pregnant";
    private static final String BREASTFEEDING = "is_the_client_breast_feeding";

    private PrEPRegistrationSave registrationSave;
    private ProgressDialog saveProgress;
    private String pendingPregnancy;
    private String pendingBreastfeeding;

    static void prepareSuggestions(Intent intent, JSONObject form, PregnancyAnswers answers) {
        JSONArray fields = registrationFields(form);
        intent.putExtra(PREGNANCY, existingOrSuggested(fields, PREGNANCY, answers.pregnancy));
        intent.putExtra(BREASTFEEDING, existingOrSuggested(fields, BREASTFEEDING, answers.breastfeeding));
    }

    private static String existingOrSuggested(JSONArray fields, String key, String suggestion) {
        String existing = Utils.getValueAfterTranslation(getFieldJSONObject(fields, key));
        return "yes".equals(existing) || "no".equals(existing) ? existing : suggestion;
    }

    private static JSONArray registrationFields(JSONObject form) {
        JSONObject step = form.optJSONObject(STEP1);
        return step == null ? null : step.optJSONArray(FIELDS);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        pendingPregnancy = savedInstanceState == null
                ? getIntent().getStringExtra(PREGNANCY) : savedInstanceState.getString(PREGNANCY);
        pendingBreastfeeding = savedInstanceState == null
                ? getIntent().getStringExtra(BREASTFEEDING) : savedInstanceState.getString(BREASTFEEDING);
        super.onCreate(savedInstanceState);
        registrationSave = new ViewModelProvider(this).get(PrEPRegistrationSave.class);
        registrationSave.outcome().observe(this, this::showSaveOutcome);
    }

    @Override
    public synchronized void initializeFormFragment() {
        RegistrationFragment fragment = new RegistrationFragment();
        Bundle arguments = new Bundle();
        arguments.putString(JsonFormConstants.JSON_FORM_KEY.STEPNAME, STEP1);
        fragment.setArguments(arguments);
        getSupportFragmentManager().beginTransaction().add(R.id.container, fragment).commit();
    }

    public static class RegistrationFragment extends JsonWizardFormFragment {
        @Override
        public void finishWithResult(Intent result) {
            // This receives the validated, confirmed Native Form result while its answers are still mounted.
            PrEPRegistrationFormActivity activity = (PrEPRegistrationFormActivity) requireActivity();
            activity.registrationSave.save(
                    activity.getIntent().getStringExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID),
                    activity.getIntent().getStringExtra(SUBMISSION_ID),
                    result.getStringExtra(Constants.JSON_FORM_EXTRA.JSON),
                    activity.getIntent().getStringExtra(MarpPrEPLink.DAY));
        }
    }

    private void showSaveOutcome(Outcome outcome) {
        if (outcome == Outcome.SAVING) {
            saveProgress = ProgressDialog.show(this, null,
                    getString(org.smartregister.chw.kvp.R.string.saving_dialog_title), true, false);
            return;
        }
        dismissSaveProgress();
        if (outcome == Outcome.FAILED) {
            Toast.makeText(this, org.smartregister.chw.hf.R.string.prep_registration_save_error, Toast.LENGTH_LONG).show();
            return;
        }
        Intent result = new Intent()
                .putExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID,
                        getIntent().getStringExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID))
                .putExtra(ENROLLED, outcome == Outcome.ENROLLED);
        setResult(RESULT_OK, result);
        finish();
    }

    private void dismissSaveProgress() {
        if (saveProgress != null) {
            saveProgress.dismiss();
            saveProgress = null;
        }
    }

    @Override
    protected void onDestroy() {
        dismissSaveProgress();
        super.onDestroy();
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(PREGNANCY, pendingPregnancy);
        outState.putString(BREASTFEEDING, pendingBreastfeeding);
    }

    @Override
    protected void toggleViewVisibility(View view, boolean visible, boolean popup) {
        super.toggleViewVisibility(view, visible, popup);
        if (!visible || popup) {
            return;
        }
        Object address = view.getTag(R.id.address);
        if ((pendingPregnancy != null && (STEP1 + ":" + PREGNANCY).equals(address))
                || (pendingBreastfeeding != null && (STEP1 + ":" + BREASTFEEDING).equals(address))) {
            // Finish the current relevance pass before checking a radio that can trigger another pass.
            view.post(() -> applySuggestion(view, (String) address));
        }
    }

    private void applySuggestion(View view, String address) {
        boolean pregnancy = (STEP1 + ":" + PREGNANCY).equals(address);
        String pending = pregnancy ? pendingPregnancy : pendingBreastfeeding;
        View dataView = getFormDataView(address);
        if (pending == null || !(dataView instanceof RadioGroup)
                || (dataView != view && dataView.getParent() != view)
                || !dataView.isShown()) {
            return;
        }
        JSONArray fields = registrationFields(getmJSONObject());
        JSONObject field = getFieldJSONObject(fields, pregnancy ? PREGNANCY : BREASTFEEDING);
        if (field == null || !field.optBoolean(IS_VISIBLE)
                || !"yes".equals(Utils.getValueAfterTranslation(getFieldJSONObject(fields, CONSENT)))
                || (!pregnancy && !"no".equals(Utils.getValueAfterTranslation(getFieldJSONObject(fields, PREGNANCY))))) {
            return;
        }

        // Reapply linked answers after consent changes since Native Form clears hidden radios.
        boolean linked = getIntent().hasExtra(MarpPrEPLink.DAY);
        if (linked) {
            for (RadioButton option : Utils.getRadioButtons((RadioGroup) dataView)) {
                if (pending.equals(option.getTag(R.id.childKey))) {
                    if (!option.isChecked()) option.setChecked(true);
                    LinkedMarpAnswers.lock(dataView);
                    break;
                }
            }
            return;
        }
        if (pregnancy) {
            pendingPregnancy = null;
        } else {
            pendingBreastfeeding = null;
        }
        if (!Utils.getValueAfterTranslation(field).isEmpty()) {
            return;
        }
        RadioButton suggested = null;
        for (RadioButton option : Utils.getRadioButtons((RadioGroup) dataView)) {
            if (option.isChecked()) {
                return;
            }
            if (option.isEnabled() && pending.equals(option.getTag(R.id.childKey))) {
                suggested = option;
            }
        }
        if (suggested != null) {
            suggested.setChecked(true);
        }
    }
}
