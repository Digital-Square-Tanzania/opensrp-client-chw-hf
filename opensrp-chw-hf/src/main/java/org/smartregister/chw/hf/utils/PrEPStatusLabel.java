package org.smartregister.chw.hf.utils;

import android.view.View;
import android.widget.TextView;

import androidx.annotation.StringRes;

import org.smartregister.chw.hf.R;

public final class PrEPStatusLabel {
    private PrEPStatusLabel() {
    }

    public static void bind(TextView view, String code) {
        int label = label(code);
        view.setVisibility(label == 0 ? View.GONE : View.VISIBLE);
        if (label != 0) {
            view.setText(label);
        }
    }

    @StringRes
    static int label(String code) {
        switch (code == null ? "" : code) {
            case "initiated":
                return R.string.prep_saved_initiated;
            case "continuing":
                return R.string.prep_saved_continuing;
            case "re_start":
                return R.string.prep_saved_restarted;
            case "discontinued_quit":
                return R.string.prep_saved_discontinued;
            case "not_initiated":
                return R.string.prep_saved_not_initiated;
            default:
                return 0;
        }
    }
}
