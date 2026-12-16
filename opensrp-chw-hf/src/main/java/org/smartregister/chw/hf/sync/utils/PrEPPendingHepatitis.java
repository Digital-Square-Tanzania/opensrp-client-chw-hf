package org.smartregister.chw.hf.sync.utils;

import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPCarriedAnswers.answer;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPCarriedAnswers.detail;
import static org.smartregister.chw.kvp.util.Constants.TABLES.PREP_HEPATITIS_AND_CRCL_TEST_RESULTS;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.util.PrEPHepatitisSpecimens;
import org.smartregister.chw.kvp.util.PrEPMarpHepatitis;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.util.JsonFormUtils;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Bind a follow-up to the exact previous sample. Never turn it into a new test. */
public final class PrEPPendingHepatitis {
    private static final List<String> VIRUSES = List.of("hbv", "hcv");

    private PrEPPendingHepatitis() {
    }

    public static void prepare(JSONObject form, SQLiteDatabase db, String client, String visitId,
                               Context context) throws JSONException {
        for (String virus : VIRUSES) {
            PrepTestResults.Row row = pending(db, client, visitId, virus);
            if (row == null) {
                continue;
            }
            form.getJSONObject("global").put("pending_" + virus, true);
            form.put(target(virus), selection(row));
            Map<String, String> values = new HashMap<>();
            values.put("base_entity_id", client);
            values.put("test_type", row.type);
            values.put("form_submission_id", row.submissionId);
            values.put("test_date", row.date);
            LocalDate day = HepatitisCollectionDate.documentedDay(client, values);
            if (day == null) {
                // A literal-Z legacy test_date is ambiguous. The exact visit can still date the pending request.
                try (Cursor visit = db.rawQuery("SELECT visit_date FROM visits WHERE base_entity_id = ?"
                        + " AND visit_id || '-' || ? = ? AND visit_date > 0",
                        new String[]{client, row.type, row.rowId})) {
                    if (visit.moveToFirst() && visit.getLong(0) > 0) {
                        day = PrEPScreeningHivHistory.clinicDay(visit.getLong(0));
                    }
                }
            }
            if (day != null) {
                String message = PrEPCreatinineCapture.translated(context, "prep_" + virus + "_pending_since");
                JsonFormUtils.getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), virus + "_pending")
                        .put("text", message.replace("{date}", day.toString("dd-MM-yyyy")));
            }
        }
    }

    private static PrepTestResults.Row pending(SQLiteDatabase db, String client, String visitId, String virus) {
        String type = "hbv".equals(virus) ? PrepTestResults.HBV : PrepTestResults.HCV;
        // Same-day MARP prefills own their specimen. A later visit must follow that link,
        // never create a second PrEP row for the same sample.
        String prior = "SELECT visit_json FROM visits WHERE base_entity_id = ? AND visit_id <> ?"
                + " AND visit_type = 'PrEP Follow-up Visit' AND processed = 1"
                + " AND (instr(visit_json, ?) > 0 OR instr(visit_json, ?) > 0)"
                + " ORDER BY CAST(visit_date AS INTEGER) DESC, rowid DESC LIMIT 1";
        try (Cursor visits = db.rawQuery(prior, new String[]{client, StringUtils.defaultString(visitId),
                PrEPMarpHepatitis.key(type), "tested_" + virus})) {
            if (visits.moveToFirst()) {
                String link = detail(JsonFormUtils.gson.fromJson(visits.getString(0), Event.class),
                        PrEPMarpHepatitis.key(type));
                if (StringUtils.isNotBlank(link)) {
                    PrEPMarpHepatitis.Source source = PrEPMarpHepatitis.linkedSources(db, client).values().stream()
                            .filter(candidate -> type.equals(candidate.type) && link.equals(candidate.link()))
                            .findFirst().orElse(null);
                    return source == null || StringUtils.isNotBlank(source.result)
                            ? null : PrepTestResults.linkedRow(client, source);
                }
            }
        }
        String sql = "SELECT base_entity_id, is_closed FROM " + PREP_HEPATITIS_AND_CRCL_TEST_RESULTS
                + " WHERE entity_id = ? AND test_type = ? AND base_entity_id <> ?"
                + " ORDER BY julianday(test_date) DESC, last_interacted_with DESC, rowid DESC LIMIT 1";
        try (Cursor cursor = db.rawQuery(sql, new String[]{client, type, visitId + "-" + type})) {
            if (!cursor.moveToFirst() || cursor.getInt(1) != 0) {
                return null;
            }
            PrepTestResults.Row row = PrepTestResults.find(db, client, cursor.getString(0), type);
            return row != null && StringUtils.isNotBlank(row.submissionId) && StringUtils.isBlank(row.result)
                    ? row : null;
        }
    }

    private static String target(String virus) {
        return "prep_pending_sample_" + virus;
    }

    private static String selection(PrepTestResults.Row row) {
        return new org.json.JSONArray(List.of(row.rowId, row.submissionId, StringUtils.defaultString(row.date))).toString();
    }

    public static void retain(Event event, Event card, JSONObject prepared) {
        for (String virus : VIRUSES) {
            String key = target(virus);
            if (event.getDetails() != null) {
                event.getDetails().remove(key);
            }
            if (prepared.has(key) && !"positive".equals(answer(card, "prep_hiv_result"))) {
                String choice = answer(card, virus + "_follow_up");
                if (!StringUtils.equalsAny(choice, "waiting", "yes", "lost")
                        || "yes".equals(choice) && !StringUtils.equalsAny(answer(card, virus + "_results"), "positive", "negative")) {
                    throw new IllegalArgumentException("Missing hepatitis follow-up");
                }
                event.addDetails(key, prepared.optString(key));
            }
        }
    }

    /** Called under the visit submission transaction, after the draft and collection checks. */
    public static void submit(SQLiteDatabase db, Visit visit, Event event, Date now) throws JSONException {
        submit(db, visit, event, now, PrEPCreatinineProfileStore::enqueue);
    }

    static void submit(SQLiteDatabase db, Visit visit, Event event, Date now, Writer writer) throws JSONException {
        for (String virus : VIRUSES) {
            String selected = detail(event, target(virus));
            if (selected.isEmpty() || "positive".equals(answer(event, "prep_hiv_result"))) {
                continue;
            }
            PrepTestResults.Row row = pending(db, visit.getBaseEntityId(), visit.getVisitId(), virus);
            if (row == null || !selection(row).equals(selected)) {
                throw new IllegalStateException("Hepatitis specimen changed. Reopen Screening.");
            }
            apply(db, row, answer(event, virus + "_follow_up"), answer(event, virus + "_results"),
                    now, writer);
        }
    }

    private static void apply(SQLiteDatabase db, PrepTestResults.Row row, String action, String result,
                      Date now, Writer writer) throws JSONException {
        if ("waiting".equals(action)) {
            return;
        }
        ContentValues values = new ContentValues();
        Event linked = null;
        if ("lost".equals(action)) {
            values.put("is_closed", 1);
        } else if ("yes".equals(action) && row.accepts(result)) {
            if (PrEPHepatitisSpecimens.isLocalSubmission(row.submissionId)) {
                PrEPHepatitisSpecimens.recordLocalResult(db, row.rowId, row.clientId, row.type, row.submissionId, result);
                return;
            }
            Event event = new Event();
            event.setEventType(row.eventType());
            event.setEntityType(row.resultTable());
            event.setEventDate(now);
            linked = row.linkResult(event, result);
            values.put("form_submission_id", linked.getFormSubmissionId());
            values.put("test_results", result);
        } else {
            throw new IllegalArgumentException("Invalid hepatitis follow-up");
        }
        if (db.update(row.resultTable(), values, "entity_id = ? AND base_entity_id = ? AND test_type = ?"
                + " AND form_submission_id = ? AND is_closed = 0 AND coalesce(trim(test_results), '') = ''",
                new String[]{row.clientId, row.rowId, row.type, row.submissionId}) != 1) {
            throw new IllegalStateException("The selected hepatitis result changed");
        }
        if (linked != null) {
            writer.write(linked);
        }
    }

    interface Writer {
        void write(Event event) throws JSONException;
    }
}
