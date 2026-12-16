package org.smartregister.chw.hf.utils;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.joda.time.format.ISODateTimeFormat;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;

import java.util.regex.Pattern;

public final class VisitHistoryDate {
    private static final Pattern ISO_DAY = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");

    private VisitHistoryDate() {
    }

    public static String formatDate(String value) {
        String date = StringUtils.trimToEmpty(value);
        LocalDate day;
        if (ISO_DAY.matcher(date).matches()) {
            try {
                day = ISODateTimeFormat.date().parseLocalDate(date);
            } catch (IllegalArgumentException e) {
                return "";
            }
        } else {
            day = PrEPScreeningHivHistory.parseFormDate(date);
        }
        return day == null || day.getYear() < 1 ? "" : day.toString("dd-MM-yyyy");
    }
}
