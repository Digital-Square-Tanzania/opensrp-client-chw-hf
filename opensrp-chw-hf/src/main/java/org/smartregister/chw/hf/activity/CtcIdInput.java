package org.smartregister.chw.hf.activity;

import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.Selection;
import android.text.Spanned;
import android.text.TextWatcher;
import android.widget.EditText;

import org.smartregister.chw.hf.utils.MarpHts;

import java.util.Arrays;
import java.util.regex.Pattern;

/** Shared native input mask for the two visit forms that capture a CTC ID. */
final class CtcIdInput implements InputFilter, TextWatcher {
    private static final int MAX_DIGITS = 14;
    private static final Pattern DIGITS = Pattern.compile("[0-9]+");
    private static final Pattern FORMATTED_ID = Pattern.compile("[0-9]{2}-[0-9]{2}-[0-9]{4}-[0-9]{6}");

    private boolean formatting;

    static void bind(EditText field) {
        CtcIdInput mask = new CtcIdInput();
        field.setRawInputType(InputType.TYPE_CLASS_NUMBER);
        InputFilter[] filters = field.getFilters();
        InputFilter[] withMask = Arrays.copyOf(filters, filters.length + 1);
        withMask[filters.length] = mask;
        field.setFilters(withMask);
        field.addTextChangedListener(mask);
        mask.afterTextChanged(field.getText());
    }

    @Override
    public CharSequence filter(CharSequence source, int start, int end, Spanned dest, int destStart, int destEnd) {
        if (formatting || start == end) {
            return null;
        }
        CharSequence insertion = source.subSequence(start, end);
        if ((!DIGITS.matcher(insertion).matches() && !FORMATTED_ID.matcher(insertion).matches())
                || countDigits(dest, 0, destStart) + countDigits(insertion, 0, insertion.length())
                + countDigits(dest, destEnd, dest.length()) > MAX_DIGITS) {
            return dest.subSequence(destStart, destEnd);
        }
        return null;
    }

    @Override
    public void beforeTextChanged(CharSequence text, int start, int count, int after) {
    }

    @Override
    public void onTextChanged(CharSequence text, int start, int before, int count) {
    }

    @Override
    public void afterTextChanged(Editable text) {
        if (formatting) {
            return;
        }
        String value = text.toString();
        String digits = value.replace("-", "");
        if (digits.length() > MAX_DIGITS || (!digits.isEmpty() && !DIGITS.matcher(digits).matches())) {
            return;
        }
        String masked = MarpHts.maskCtcDigits(digits);
        if (masked.equals(value)) {
            return;
        }

        int selection = Selection.getSelectionEnd(text);
        int digitsBeforeCaret = countDigits(text, 0, selection);
        int caret = 0;
        while (digitsBeforeCaret > 0) {
            if (masked.charAt(caret++) != '-') {
                digitsBeforeCaret--;
            }
        }
        formatting = true;
        try {
            text.replace(0, text.length(), masked);
            if (selection >= 0) {
                Selection.setSelection(text, caret);
            }
        } finally {
            formatting = false;
        }
    }

    private static int countDigits(CharSequence text, int start, int end) {
        int count = 0;
        for (int index = start; index < end; index++) {
            char character = text.charAt(index);
            if (character >= '0' && character <= '9') {
                count++;
            }
        }
        return count;
    }
}
