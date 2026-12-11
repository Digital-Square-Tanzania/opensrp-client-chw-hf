package org.smartregister.chw.hf.domain.kvp_reports;

import android.database.Cursor;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.LocalDate;
import org.smartregister.reporting.ReportingLibrary;

import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

final class KvpMonthlyReportTallies {

    private KvpMonthlyReportTallies() {
    }

    static Map<String, Integer> read(Date reportDate) {
        SQLiteDatabase db = ReportingLibrary.getInstance().getRepository().getReadableDatabase();
        LocalDate month = new LocalDate(reportDate.getTime()).withDayOfMonth(1);
        Map<String, Integer> tallies = new HashMap<>();

        // The WebView reads through a single committed snapshot, even if projection or the
        // daily generator is running concurrently. This transaction writes no report or cursor data.
        db.beginTransactionNonExclusive();
        try {
            try (Cursor rows = db.rawQuery("SELECT indicator_code, indicator_value FROM indicator_daily_tally"
                    + " WHERE indicator_code GLOB 'kvp-*' AND day >= ? AND day < ? ORDER BY day",
                    new String[]{month.toString(), month.plusMonths(1).toString()})) {
                while (rows.moveToNext()) {
                    tallies.put(rows.getString(0), rows.getInt(1));
                }
            }

            // These registered counts already operate at monthly grain. Evaluate them against
            // the same committed projection instead of selecting an arbitrary daily snapshot.
            for (Map.Entry<String, String> indicator : monthlyProjectionQueries(db).entrySet()) {
                String sql = indicator.getValue().replace("%s", month.toString());
                try (Cursor count = db.rawQuery(sql, null)) {
                    if (count.moveToFirst()) {
                        // A current zero must replace an older materialized positive count.
                        tallies.put(indicator.getKey(), count.getInt(0));
                    }
                }
            }
            db.setTransactionSuccessful();
            return tallies;
        } finally {
            db.endTransaction();
        }
    }

    private static Map<String, String> monthlyProjectionQueries(SQLiteDatabase db) {
        Map<String, String> queries = new LinkedHashMap<>();
        try (Cursor rows = db.rawQuery("SELECT indicator_code, indicator_query FROM indicator_queries"
                + " WHERE indicator_code GLOB 'kvp-*' AND indicator_is_multi_result = 0"
                + " AND (indicator_query LIKE '%ec_prep_followup%'"
                + " OR (indicator_code GLOB 'kvp-1-*'"
                + " AND instr(indicator_query, 'ec_kvp_bio_medical_services') > 0"
                + " AND instr(indicator_query, 'ekr.enrollment_date') > 0)) ORDER BY _id", null)) {
            while (rows.moveToNext()) {
                queries.put(rows.getString(0), rows.getString(1));
            }
        }
        return queries;
    }
}
