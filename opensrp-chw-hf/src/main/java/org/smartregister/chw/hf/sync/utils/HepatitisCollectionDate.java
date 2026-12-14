package org.smartregister.chw.hf.sync.utils;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.kvp.util.DBConstants;
import org.smartregister.chw.kvp.util.PrEPHepatitisSpecimens;

import java.util.Map;
import java.util.regex.Pattern;

/** Read-only evidence for the hepatitis collection-day label. */
public final class HepatitisCollectionDate {
    private static final String ISO_DAY = "[0-9]{4}-[0-9]{2}-[0-9]{2}";
    private static final Pattern DATE_ONLY = Pattern.compile(ISO_DAY);
    private static final Pattern EXPLICIT_OFFSET = Pattern.compile(
            ISO_DAY + "T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\\.[0-9]{1,3})?[+-][0-9]{2}:?[0-9]{2}");

    private HepatitisCollectionDate() {
    }

    public static boolean isHepatitis(String type) {
        return PrepTestResults.HBV.equals(type) || PrepTestResults.HCV.equals(type);
    }

    /** Returns a documented hepatitis specimen day from the displayed row. */
    public static LocalDate documentedDay(String profileClient, Map<String, String> row) {
        String type = row.get(DBConstants.KEY.HEPATITIS_TEST_TYPE);
        String revision = row.get("form_submission_id");
        String raw = row.get(DBConstants.KEY.TEST_DATE);
        if (StringUtils.isAnyBlank(profileClient, raw)
                || !profileClient.equals(row.get(DBConstants.KEY.BASE_ENTITY_ID)) || !isHepatitis(type)
                || PrEPHepatitisSpecimens.isLocalSubmission(revision)) {
            return null;
        }

        try {
            if (DATE_ONLY.matcher(raw).matches()) {
                return LocalDate.parse(raw);
            }
            if (EXPLICIT_OFFSET.matcher(raw).matches()) {
                return DateTime.parse(raw).withZone(DateTimeZone.getDefault()).toLocalDate();
            }
        } catch (IllegalArgumentException e) {
            return null;
        }
        // The pinned registration writers can use a literal-Z visit timestamp as test_date.
        return null;
    }
}
