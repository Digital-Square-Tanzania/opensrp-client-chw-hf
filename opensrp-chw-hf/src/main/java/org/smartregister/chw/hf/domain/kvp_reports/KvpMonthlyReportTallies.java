package org.smartregister.chw.hf.domain.kvp_reports;

import android.content.Context;
import android.database.Cursor;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.LocalDate;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.R;
import org.smartregister.reporting.ReportingLibrary;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

final class KvpMonthlyReportTallies {

    private KvpMonthlyReportTallies() {
    }

    static JSONObject read(Context context, LocalDate month, LocalDate ageDay) throws JSONException {
        SQLiteDatabase db = ReportingLibrary.getInstance().getRepository().getReadableDatabase();
        JSONObject tallies = new JSONObject();
        // A single SELECT reads one committed snapshot without refreshing or overwriting stored tallies.
        try (Cursor rows = db.rawQuery(query(context), new String[]{month.toString(), ageDay.toString()})) {
            while (rows.moveToNext()) {
                tallies.put(rows.getString(0), rows.getLong(1));
            }
        }
        return tallies;
    }

    private static String query(Context context) {
        try (BufferedReader source = new BufferedReader(new InputStreamReader(
                context.getResources().openRawResource(R.raw.kvp_monthly_report), StandardCharsets.UTF_8))) {
            StringBuilder sql = new StringBuilder();
            String line;
            while ((line = source.readLine()) != null) {
                sql.append(line).append('\n');
            }
            return sql.toString();
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read the MARPs monthly report query", e);
        }
    }
}
