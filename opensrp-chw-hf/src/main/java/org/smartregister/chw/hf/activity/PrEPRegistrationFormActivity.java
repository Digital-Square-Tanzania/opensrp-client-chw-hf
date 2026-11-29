package org.smartregister.chw.hf.activity;

import static com.vijay.jsonwizard.constants.JsonFormConstants.FIELDS;
import static com.vijay.jsonwizard.constants.JsonFormConstants.IS_VISIBLE;
import static com.vijay.jsonwizard.constants.JsonFormConstants.STEP1;
import static org.smartregister.chw.hf.utils.JsonFormUtils.getFieldJSONObject;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.utils.Utils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.chw.hf.utils.MarpPrepRegistrationReadback.PregnancyAnswers;
import org.smartregister.family.activity.FamilyWizardFormActivity;

public class PrEPRegistrationFormActivity extends FamilyWizardFormActivity {
    private static final String CONSENT = "agreed_to_use_prep";
    private static final String PREGNANCY = "is_the_client_pregnant";
    private static final String BREASTFEEDING = "is_the_client_breast_feeding";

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
                || !dataView.isEnabled() || !dataView.isShown()) {
            return;
        }
        JSONArray fields = registrationFields(getmJSONObject());
        JSONObject field = getFieldJSONObject(fields, pregnancy ? PREGNANCY : BREASTFEEDING);
        if (field == null || !field.optBoolean(IS_VISIBLE)
                || !"yes".equals(Utils.getValueAfterTranslation(getFieldJSONObject(fields, CONSENT)))
                || (!pregnancy && !"no".equals(Utils.getValueAfterTranslation(getFieldJSONObject(fields, PREGNANCY))))) {
            return;
        }

        // Native Form clears hidden answers. Once offered, a suggestion must never refill that field.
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
