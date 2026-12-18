package org.smartregister.chw.hf.activity;

import org.smartregister.chw.hf.interactor.LinkedMarpAnswers;
import org.smartregister.chw.hf.interactor.MarpPrEPLink;
import static org.smartregister.chw.hf.utils.Constants.REQUEST_FILTERS;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;

import com.vijay.jsonwizard.constants.JsonFormConstants;

import org.json.JSONObject;
import org.smartregister.chw.core.activity.CoreKvpRegisterActivity;
import org.smartregister.chw.core.custom_views.NavigationMenu;
import org.smartregister.chw.core.utils.CoreConstants;
import org.smartregister.chw.core.utils.FormUtils;
import org.smartregister.chw.hf.fragment.PrEPRegisterFragment;
import org.smartregister.chw.hf.utils.MarpPrepRegistrationReadback;
import org.smartregister.chw.hf.utils.MarpPrepRegistrationReadback.PregnancyAnswers;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.view.fragment.BaseRegisterFragment;

import java.util.UUID;

public class PrEPRegisterActivity extends CoreKvpRegisterActivity {
    private static final int REQUEST_PREP_REGISTRATION = 2245;
    private static final String FROM_MARP_PROFILE = "from_marp_profile";

    public static void startMe(Activity activity, String baseEntityId, String gender, int age) {
        startMe(activity, baseEntityId, gender, age, false);
    }

    static void startFromMarp(Activity activity, String baseEntityId, String gender, int age) {
        startMe(activity, baseEntityId, gender, age, true);
    }

    private static void startMe(Activity activity, String baseEntityId, String gender, int age, boolean fromMarp) {
        Intent intent = new Intent(activity, PrEPRegisterActivity.class);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID, baseEntityId);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.ACTION, Constants.ACTIVITY_PAYLOAD_TYPE.REGISTRATION);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.KVP_FORM_NAME, Constants.FORMS.PrEP_REGISTRATION);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.GENDER, gender);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.AGE, age);
        intent.putExtra(FROM_MARP_PROFILE, fromMarp);

        activity.startActivity(intent);
    }

    @Override
    public void startFormActivity(JSONObject jsonForm) {
        String encounterType = jsonForm.optString(JsonFormConstants.ENCOUNTER_TYPE);
        String bundleName = jsonForm.optString(JsonFormConstants.MLS.PROPERTIES_FILE_NAME);
        if (!Constants.EVENT_TYPE.PrEP_REGISTRATION.equals(encounterType)
                || !Constants.FORMS.PrEP_REGISTRATION.equals(bundleName)) {
            super.startFormActivity(jsonForm);
            return;
        }

        Intent intent = FormUtils.getStartFormActivity(jsonForm, null, this);
        intent.setClass(this, PrEPRegistrationFormActivity.class);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID, BASE_ENTITY_ID);
        // Keep one submission identity through a failed save, retry or form recreation.
        intent.putExtra(PrEPRegistrationFormActivity.SUBMISSION_ID, UUID.randomUUID().toString());
        JSONObject global = jsonForm.optJSONObject("global");
        if (getIntent().getBooleanExtra(FROM_MARP_PROFILE, false) && global != null
                && Constants.FEMALE.equalsIgnoreCase(global.optString("gender"))
                && BASE_ENTITY_ID != null
                && BASE_ENTITY_ID.equals(jsonForm.optString(org.smartregister.util.JsonFormUtils.ENTITY_ID))) {
            MarpPrEPLink link = MarpPrEPLink.read(KvpLibrary.getInstance().visitRepository(), BASE_ENTITY_ID);
            PregnancyAnswers answers = MarpPrepRegistrationReadback.fromStatus(
                    link.pregnancy(KvpLibrary.getInstance().visitRepository(), BASE_ENTITY_ID));
            if (answers.pregnancy != null || answers.breastfeeding != null) {
                PrEPRegistrationFormActivity.prepareSuggestions(intent, jsonForm, answers);
                try {
                    LinkedMarpAnswers.notice(jsonForm, this);
                    intent.putExtra(Constants.JSON_FORM_EXTRA.JSON, jsonForm.toString());
                    intent.putExtra(MarpPrEPLink.DAY, link.day.toString());
                } catch (org.json.JSONException invalidForm) {
                    throw new IllegalStateException(invalidForm);
                }
            }
        }
        intent.putExtra(JsonFormConstants.PERFORM_FORM_TRANSLATION, true);
        if (getFormConfig() != null) {
            intent.putExtra(JsonFormConstants.JSON_FORM_KEY.FORM, getFormConfig());
        }
        startActivityForResult(intent, REQUEST_PREP_REGISTRATION);
    }

    @Override
    protected BaseRegisterFragment getRegisterFragment() {
        return new PrEPRegisterFragment();
    }

    @Override
    protected void onResumption() {
        super.onResumption();
        NavigationMenu menu = NavigationMenu.getInstance(this, null, null);
        if (menu != null) {
            menu.getNavigationAdapter().setSelectedView(CoreConstants.DrawerMenu.PrEP);
        }
    }

    @SuppressLint("MissingSuperCall")
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQUEST_PREP_REGISTRATION) {
            if (resultCode == RESULT_OK && data != null && BASE_ENTITY_ID != null
                    && BASE_ENTITY_ID.equals(data.getStringExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID))) {
                if (data.getBooleanExtra(PrEPRegistrationFormActivity.ENROLLED, false)) {
                    PrEPProfileActivity.startProfile(this, BASE_ENTITY_ID);
                }
                // The profile that started registration stays immediately below the PrEP tab.
                finish();
            }
            return;
        }
        super.onActivityResultExtended(requestCode, resultCode, data);
        if (resultCode == Activity.RESULT_OK && requestCode == REQUEST_FILTERS) {
            ((PrEPRegisterFragment) mBaseFragment).onFiltersUpdated(requestCode, data);
        }
    }
}
