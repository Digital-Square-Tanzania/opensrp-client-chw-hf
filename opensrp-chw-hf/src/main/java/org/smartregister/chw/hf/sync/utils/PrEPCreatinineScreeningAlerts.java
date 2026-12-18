package org.smartregister.chw.hf.sync.utils;

import android.content.Context;

import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningDiabetes;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;

import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

/** Prepares display-only reminders for the ordinary numeric Screening question. */
public final class PrEPCreatinineScreeningAlerts {
    private PrEPCreatinineScreeningAlerts() {
    }

    public static void prepare(JSONObject form, SQLiteDatabase db, String client, String visit,
                               long now, Context context) throws JSONException {
        JSONObject global = form.getJSONObject("global");
        LocalDate clinicDay = PrEPScreeningHivHistory.clinicDay(now);
        PrEPCreatinineRestrictionEvidence.Measurement latest =
                PrEPCreatinineRestrictionEvidence.earlierMeasurements(db, client, visit, now, clinicDay).latest;
        if (latest != null && latest.low()) {
            boolean due = !clinicDay.isBefore(latest.collectionDay.plusWeeks(2));
            global.put("prep_crcl_repeat_alert_applicable", true);
            global.put("prep_crcl_repeat_due", due);
            if (due) {
                setNote(form, "prep_crcl_repeat_alert", "repeat", format(latest.collectionDay), context);
            } else {
                JSONObject tested = getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), "tested_crcl");
                tested.put("label", translated(context, "prep_crcl_record_early_result"));
                tested.remove("v_required");
            }
            return;
        }

        if (latest != null && !clinicDay.isBefore(latest.collectionDay.plusMonths(6))) {
            global.put("prep_crcl_diabetes_due", true);
            setNote(form, "prep_crcl_diabetes_alert", "diabetes", format(latest.collectionDay), context);
        }

        if (global.optBoolean("prep_crcl_linked_normal")) {
            // Retain the already verified linked sample as the anchor for the non-diabetic schedule.
            if (global.optBoolean("prep_crcl_linked_due")) {
                PrEPCreatinineSpecimens.State linked = PrEPCreatinineSpecimens.revision(
                        db, client, global.getString("prep_crcl_follow_up_revision"));
                if (linked != null && linked.collectionDay != null) {
                    annual(form, global, LocalDate.parse(linked.collectionDay), context);
                }
            }
        } else if (latest != null && !clinicDay.isBefore(latest.collectionDay.plusMonths(12))) {
            annual(form, global, latest.collectionDay, context);
        }

        String stage = global.optString("prep_crcl_no_result_stage");
        if ("before_start".equals(stage) || "due_by".equals(stage) || "overdue".equals(stage)) {
            setNote(form, "prep_crcl_no_result_alert", stage,
                    global.optString("prep_crcl_no_result_due_day"), context);
        }
    }

    /** Retain the serum request's existing relevance and update just its reminder text. */
    public static void prepareTransferReminder(JSONObject form, LocalDate start, LocalDate day,
                                               Context context) throws JSONException {
        JSONObject global = form.getJSONObject("global");
        if (!global.optBoolean(PrEPCreatinineCapture.SERUM_SCREENING)
                || !global.optString("prep_crcl_prior_window").isEmpty()
                || !global.optString("prep_crcl_pending_mode").isEmpty()) return;
        LocalDate due = start.plusMonths(3);
        setNote(form, "prep_crcl_request_test", day.isBefore(due) ? "due_by" : "overdue",
                due.toString("dd-MM-yyyy"), context);
    }

    public static boolean testDue(String noResultStage, boolean repeat, boolean diabetes,
                                  boolean annual, Object status, Object glucose, Object recordedGlucose) {
        return repeat || "before_start".equals(noResultStage) || "due_by".equals(noResultStage)
                || "overdue".equals(noResultStage) || (hasDiabetes(status, glucose, recordedGlucose) ? diabetes : annual);
    }

    public static boolean hasDiabetes(Object status, Object glucose, Object recordedGlucose) {
        return Boolean.TRUE.equals(PrEPScreeningDiabetes.diabetesContext(
                status == null ? null : status.toString(), glucose, recordedGlucose));
    }

    private static void annual(JSONObject form, JSONObject global, LocalDate collection, Context context)
            throws JSONException {
        global.put("prep_crcl_yearly_due", true);
        setNote(form, "prep_crcl_yearly_alert", "yearly", format(collection), context);
    }

    private static String format(LocalDate date) {
        return DateTimeFormat.forPattern("dd-MM-yyyy").print(date);
    }

    private static void setNote(JSONObject form, String field, String stage, String date, Context context)
            throws JSONException {
        String text = translated(context, "prep_crcl_alert_" + stage).replace("{d}", date);
        getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), field)
                .put("text", text).put("toaster_type", "before_start".equals(stage) ? "info" : "warning");
    }

    private static String translated(Context context, String key) throws JSONException {
        JSONObject template = new JSONObject().put("properties_file_name", "prep_screening")
                .put("text", "{{" + key + "}}");
        return new JSONObject(NativeFormLangUtils.getTranslatedString(template.toString(), context)).getString("text");
    }
}
