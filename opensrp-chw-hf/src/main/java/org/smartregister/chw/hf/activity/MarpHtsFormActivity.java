package org.smartregister.chw.hf.activity;

import android.view.View;

import org.json.JSONObject;
import org.smartregister.chw.hf.utils.MarpHts;
import org.smartregister.family.activity.FamilyWizardFormActivity;

/** Uses a separate activity so Biomedical HTS can return its result to the visit. */
public class MarpHtsFormActivity extends FamilyWizardFormActivity {
    @Override
    public void setmJSONObject(JSONObject form) {
        CtcIdInput.clearInvalidPrefill(form, MarpHts.CTC_NUMBER);
        super.setmJSONObject(form);
    }

    @Override
    public void addFormDataView(View view) {
        super.addFormDataView(view);
        CtcIdInput.bindRequiredCaption(view, MarpHts.CTC_NUMBER);
    }
}
