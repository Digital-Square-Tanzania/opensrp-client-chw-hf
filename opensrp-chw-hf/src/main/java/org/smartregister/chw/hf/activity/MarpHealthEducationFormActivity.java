package org.smartregister.chw.hf.activity;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static com.vijay.jsonwizard.constants.JsonFormConstants.FIRST_STEP_NAME;
import static com.vijay.jsonwizard.constants.JsonFormConstants.MLS.PROPERTIES_FILE_NAME;
import static com.vijay.jsonwizard.constants.JsonFormConstants.STEPNAME;

import android.os.Bundle;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.fragments.JsonWizardFormFragment;

import org.json.JSONObject;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.family.activity.FamilyWizardFormActivity;

import java.util.ArrayList;
import java.util.List;

public class MarpHealthEducationFormActivity extends FamilyWizardFormActivity {
    private static final String TOPICS = "health_education_provided";
    private static final String TOPIC_OTHER = "others_health_education_provided";
    private static final String MODES = "health_education_delivery_modes_";
    private static final String MODE_OTHER = "health_education_delivery_other_";

    static boolean supports(JSONObject form) {
        return Constants.KVP_BEHAVIORAL_SERVICE_FORMS.KVP_HEALTH_EDUCATION
                .equals(form.optString(PROPERTIES_FILE_NAME));
    }

    @Override
    protected void initializeFormFragmentCore() {
        TopicFormFragment fragment = new TopicFormFragment();
        Bundle arguments = new Bundle();
        arguments.putString(STEPNAME, FIRST_STEP_NAME);
        fragment.setArguments(arguments);
        getSupportFragmentManager().beginTransaction().add(R.id.container, fragment).commit();
    }

    public static class TopicFormFragment extends JsonWizardFormFragment {
        @Override
        public void addFormElements(List<View> views) {
            List<View> page = new ArrayList<>(views);
            View topics = getField(TOPICS);
            if (topics instanceof LinearLayout) {
                LinearLayout checklist = (LinearLayout) topics;
                for (int i = 1; i < checklist.getChildCount(); i++) {
                    LinearLayout row = (LinearLayout) checklist.getChildAt(i);
                    CheckBox topic = (CheckBox) row.getChildAt(0);
                    String code = (String) topic.getTag(R.id.childKey);
                    View modes = getField(MODES + code);
                    if (page.remove(modes)) {
                        // Native required and exclusive checks expect the topic checkbox first in its original row.
                        row.setOrientation(LinearLayout.VERTICAL);
                        topic.setLayoutParams(new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
                        row.addView(modes, questionLayout(row));
                        moveText(page, row, MODE_OTHER + code);
                        if ("other".equals(code)) {
                            moveText(page, row, TOPIC_OTHER);
                        }
                    }
                }
            }
            super.addFormElements(page);
        }

        private void moveText(List<View> page, LinearLayout row, String key) {
            View root = getField(key);
            while (root != null && root.getParent() instanceof View) {
                root = (View) root.getParent();
            }
            if (page.remove(root)) {
                row.addView(root, questionLayout(row));
            }
        }

        private LinearLayout.LayoutParams questionLayout(LinearLayout row) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            params.setMarginStart(row.getPaddingEnd());
            return params;
        }

        private View getField(String key) {
            return getJsonApi().getFormDataView(FIRST_STEP_NAME + ":" + key);
        }
    }
}
