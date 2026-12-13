package org.smartregister.chw.hf.utils;

import android.app.Application;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class PrEPStatusLabelTest {
    private static final String[] STATUS = {"initiated", "continuing", "re_start", "discontinued_quit", "not_initiated"};

    @Test
    public void profileAndRegisterUseTheSameSavedStatusCaptionsInBothLanguages() {
        assertLabels("en", "Initiated", "Continuing", "Re-started", "Discontinued", "Not initiated");
        assertLabels("sw", "Ameanzishwa", "Anaendelea", "Ameanza tena", "Ameacha", "Hajaanzishwa");
    }

    private void assertLabels(String locale, String... labels) {
        RuntimeEnvironment.setQualifiers(locale);
        TextView caption = new TextView(RuntimeEnvironment.getApplication());
        for (int i = 0; i < STATUS.length; i++) {
            PrEPStatusLabel.bind(caption, STATUS[i]);
            assertEquals(labels[i], caption.getText().toString());
        }
    }
}
