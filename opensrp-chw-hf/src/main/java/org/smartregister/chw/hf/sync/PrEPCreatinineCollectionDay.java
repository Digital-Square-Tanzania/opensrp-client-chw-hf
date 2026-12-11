package org.smartregister.chw.hf.sync;

import androidx.annotation.StringRes;

import org.smartregister.chw.hf.R;

/** Correctable violations of the documented date rules for a new ordinary collection. */
public final class PrEPCreatinineCollectionDay extends IllegalArgumentException {
    public enum Reason { OCCUPIED, REPLACEMENT_BEFORE_ORIGINAL, PARTLY_PROCESSED }

    public final Reason reason;

    PrEPCreatinineCollectionDay(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    @StringRes
    public int message() {
        switch (reason) {
            case PARTLY_PROCESSED:
                return R.string.prep_creatinine_projection_held;
            case REPLACEMENT_BEFORE_ORIGINAL:
                return R.string.prep_creatinine_replacement_before_original;
            default:
                return R.string.prep_creatinine_occupied_day;
        }
    }
}
