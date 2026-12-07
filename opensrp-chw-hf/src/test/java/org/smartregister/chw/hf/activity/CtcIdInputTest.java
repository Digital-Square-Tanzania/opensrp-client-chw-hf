package org.smartregister.chw.hf.activity;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.text.Editable;
import android.widget.EditText;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class CtcIdInputTest {
    @Test
    public void masksDigitsAndRejectsUnsupportedCharactersAndOverflow() {
        EditText field = new EditText(RuntimeEnvironment.getApplication());
        CtcIdInput.bind(field);
        Editable text = field.getText();

        text.append("01").append("x").append("-").append("0");
        assertEquals("01-0", text.toString());
        text.append("20304000123");
        assertEquals("01-02-0304-000123", text.toString());
        text.append("4");
        assertEquals("01-02-0304-000123", text.toString());
        text.replace(0, 2, "+");
        assertEquals("01-02-0304-000123", text.toString());
        text.delete(text.length() - 1, text.length());
        assertEquals("01-02-0304-00012", text.toString());
    }

    @Test
    public void restoresRawAndFormattedValuesWithLeadingZeroes() {
        EditText field = new EditText(RuntimeEnvironment.getApplication());
        CtcIdInput.bind(field);

        field.setText("01020304000123");
        assertEquals("01-02-0304-000123", field.getText().toString());
        field.setText("00-02-0304-000123");
        assertEquals("00-02-0304-000123", field.getText().toString());
    }
}
