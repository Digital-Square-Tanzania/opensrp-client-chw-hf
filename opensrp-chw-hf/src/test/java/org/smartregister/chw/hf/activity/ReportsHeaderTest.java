package org.smartregister.chw.hf.activity;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Paths;

import static org.junit.Assert.assertFalse;

public class ReportsHeaderTest {
    @Test
    public void reportHeaderDoesNotExposeInternalProcessingDates() throws Exception {
        assertFalse(Files.readString(Paths.get("src/main/res/layout/activity_reports.xml")).contains("textView_logs"));
        assertFalse(Files.readString(Paths.get("src/main/java/org/smartregister/chw/hf/activity/ReportsActivity.java"))
                .contains("event.getMessage()"));
    }
}
