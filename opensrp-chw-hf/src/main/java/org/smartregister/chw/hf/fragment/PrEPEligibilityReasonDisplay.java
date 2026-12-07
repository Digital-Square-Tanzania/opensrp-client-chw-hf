package org.smartregister.chw.hf.fragment;

import android.content.res.Resources;

import org.smartregister.chw.hf.R;

import java.util.Set;

public final class PrEPEligibilityReasonDisplay {
    // Declaration order is the Screening warning's display order.
    public enum Reason {
        AGE_BELOW_MINIMUM(R.string.prep_eligibility_reason_age_below_minimum),
        REQUIRED_HIV_TEST_NO_RESULT(R.string.prep_eligibility_reason_required_hiv_test_no_result),
        HIV_RESULT_NOT_NEGATIVE(R.string.prep_eligibility_reason_hiv_result_not_negative),
        WEIGHT_BELOW_MINIMUM(R.string.prep_eligibility_reason_weight_below_minimum),
        ACUTE_HIV_SYMPTOMS(R.string.prep_eligibility_reason_acute_hiv_symptoms);

        private final int labelResource;

        Reason(int labelResource) {
            this.labelResource = labelResource;
        }
    }

    private PrEPEligibilityReasonDisplay() {
    }

    /** Formats the current reasons using the Facility locale. An empty result signals clear and hide. */
    public static String format(Resources resources, Set<Reason> reasons) {
        if (reasons.isEmpty()) {
            return "";
        }

        StringBuilder labels = new StringBuilder();
        for (Reason reason : Reason.values()) {
            if (reasons.contains(reason)) {
                if (labels.length() > 0) {
                    labels.append("; ");
                }
                labels.append(resources.getString(reason.labelResource));
            }
        }
        return resources.getString(R.string.prep_eligibility_warning, labels.toString());
    }
}
