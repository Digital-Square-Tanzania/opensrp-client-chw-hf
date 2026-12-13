package org.smartregister.chw.hf.sync.utils;

import androidx.annotation.StringRes;

import org.smartregister.chw.hf.R;

/** Correctable conflicts that block PrEP creatinine collection. */
public final class PrEPCreatinineCollectionDay extends IllegalArgumentException {
    public enum Reason { PENDING_EXISTS, OCCUPIED, REPLACEMENT_BEFORE_ORIGINAL, PARTLY_PROCESSED }

    public final Reason reason;

    PrEPCreatinineCollectionDay(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    @StringRes
    public int message() {
        switch (reason) {
            case PENDING_EXISTS:
                return R.string.prep_creatinine_pending_exists;
            case PARTLY_PROCESSED:
                return R.string.prep_creatinine_projection_held;
            case REPLACEMENT_BEFORE_ORIGINAL:
                return R.string.prep_creatinine_replacement_before_original;
            default:
                return R.string.prep_creatinine_occupied_day;
        }
    }
}
