package org.smartregister.chw.hf.activity;

import android.view.View;
import android.widget.EditText;

import com.vijay.jsonwizard.R;

import org.smartregister.chw.hf.utils.MarpHts;
import org.smartregister.family.activity.FamilyWizardFormActivity;

public class MarpHtsFormActivity extends FamilyWizardFormActivity {
    @Override
    public void addFormDataView(View view) {
        super.addFormDataView(view);
        if (!(view instanceof EditText) || !MarpHts.CTC_NUMBER.equals(view.getTag(R.id.key))) {
            return;
        }

        CtcIdInput.bind((EditText) view);
    }
}
