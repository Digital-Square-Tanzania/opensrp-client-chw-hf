package org.smartregister.chw.hf.dao;

import android.database.Cursor;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.LocalDate;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

/** The latest accepted PrEP decisions and the appointment still open for each client. */
public final class PrEPSavedFollowUp {
    public static final String APPOINTMENT_OWNER = "kituoniPrepAppointmentOwner";
    public static final String INITIATION = "initiation";
    public static final String LEGACY_SUPPLY = "legacy_supply";
    public static final String OTHER_SERVICES = "other_services";
    public static final String REQUIRED_TEST_DECLINED = "kituoniPrepRequiredTestDeclined";

    private PrEPSavedFollowUp() {
    }

    public static Snapshot read(SQLiteDatabase db, String clientId, LocalDate day) {
        try (Cursor cursor = db.rawQuery("SELECT status, hiv_positive, previously_started, first_start_day, latest_test_day FROM ("
                + select(db, day, true) + ") WHERE entity_id = ?1", new String[]{clientId})) {
            if (cursor.moveToFirst()) {
                return new Snapshot(cursor.getString(0), cursor.getInt(1) == 1, cursor.getInt(2) == 1,
                        localDate(cursor.getString(3)), localDate(cursor.getString(4)));
            }
        }
        return new Snapshot(null, false, false, null, null);
    }

    private static LocalDate localDate(String isoDay) {
        return isoDay == null ? null : LocalDate.parse(isoDay);
    }

    public static String select(SQLiteDatabase db, LocalDate day) {
        return select(db, day, false);
    }

    private static String select(SQLiteDatabase db, LocalDate day, boolean singleClient) {
        return select(day, hasTable(db, "prep_visit_state"), hasTable(db, "visits"), hasTable(db, "event"),
                hasTable(db, "ec_prep_followup"), singleClient);
    }

    private static boolean hasTable(SQLiteDatabase db, String table) {
        try (Cursor cursor = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
                new String[]{table})) {
            return cursor.moveToFirst();
        }
    }

    static String select(LocalDate day, boolean hasState, boolean hasVisits, boolean hasEvents) {
        return select(day, hasState, hasVisits, hasEvents, true, false);
    }

    private static String select(LocalDate day, boolean hasState, boolean hasVisits, boolean hasEvents,
                                 boolean hasProjection, boolean singleClient) {
        // Profile and visit guards only need one client. Restrict before expanding JSON observations.
        String encounter = "'" + PrEP_FOLLOWUP_VISIT + "'";
        String local = hasVisits ? " SELECT v.base_entity_id, v.form_submission_id, v.visit_json,"
                + " date(v.visit_date / 1000, 'unixepoch', '+3 hours'), CAST(v.created_at AS INTEGER),"
                + " CAST(v.updated_at AS INTEGER), 1 FROM visits v"
                + (hasState ? " LEFT JOIN prep_visit_state s ON s.visit_id = v.visit_id" : "")
                + " WHERE v.visit_type = " + encounter
                + (singleClient ? " AND v.base_entity_id = ?1" : "")
                + (hasState ? " AND (s.submitted IN (1, 2) OR (s.visit_id IS NULL AND v.processed = 1))"
                             : " AND v.processed = 1") : "";
        String wire = hasEvents ? " SELECT e.baseEntityId, e.formSubmissionId, e.json,"
                + " date(e.eventDate, '+3 hours'), CAST(strftime('%s', e.eventDate) AS INTEGER) * 1000,"
                + " CAST(strftime('%s', e.eventDate) AS INTEGER) * 1000, 0"
                + " FROM event e WHERE e.eventType = " + encounter
                + (singleClient ? " AND e.baseEntityId = ?1" : "") : "";
        String raw = local + (hasVisits && hasEvents ? " UNION ALL" : "") + wire;
        if (raw.isEmpty()) {
            raw = "SELECT NULL,NULL,NULL,NULL,NULL,NULL,NULL WHERE 0";
        }
        return "WITH raw(entity_id, submission, payload, fallback_day, service_order, revision_order, local) AS ("
                + raw
                + "), exact AS (SELECT *, row_number() OVER (PARTITION BY entity_id, submission"
                + " ORDER BY local DESC, revision_order DESC) AS copy FROM raw"
                + " WHERE nullif(submission, '') IS NOT NULL AND nullif(entity_id, '') IS NOT NULL"
                + " AND json_valid(payload)"
                + " AND json_extract(payload, '$.baseEntityId') = entity_id"
                + " AND json_extract(payload, '$.formSubmissionId') = submission"
                + " AND json_extract(payload, '$.eventType') = " + encounter
                + "), answers AS (SELECT e.entity_id, e.submission, e.fallback_day, e.service_order, e.revision_order,"
                + " json_extract(e.payload, '$.details." + APPOINTMENT_OWNER + "') AS appointment_owner,"
                + " json_extract(e.payload, '$.details." + REQUIRED_TEST_DECLINED + "') = 'yes' AS required_declined,"
                + " json_extract(e.payload, '$.details.kituoniPrepSupersededSubmissions') AS ancestors,"
                + answer("kvp_visit_date", "visit_day_raw")
                + ", " + answer("prep_prior_start", "external_start_raw")
                + ", " + answer("prep_prior_type", "external_type")
                + ", " + answer("prep_prior_injection", "external_injection_raw")
                + ", " + answer("prep_prior_refill", "external_refill_raw")
                + ", " + answer("prep_prior_days", "external_days")
                + ", " + answer("prep_status", "status")
                + ", " + answer("next_visit_date", "appointment_raw")
                + ", " + answer("prep_days_supplied", "days_supplied")
                + ", " + answer("prep_hiv_testing", "testing")
                + ", " + answer("prep_hiv_result", "result")
                + ", " + answer("prep_hiv_test_date", "result_day_raw")
                + ", max(CASE WHEN o.key = 'reasons_stopping_prep' AND o.code = o.key"
                + " AND EXISTS (SELECT 1 FROM json_each(o.answers) WHERE value = 'hiv_positive') THEN 1 ELSE 0 END) AS hiv_stop"
                + " FROM exact e LEFT JOIN ("
                + " SELECT r.entity_id, r.submission, r.local, r.revision_order,"
                + " json_extract(o.value, '$.formSubmissionField') AS key,"
                + " json_extract(o.value, '$.fieldCode') AS code,"
                + " json_extract(o.value, '$.values') AS answers FROM exact r,"
                + " json_each(r.payload, '$.obs') o WHERE r.copy = 1 AND o.type = 'object'"
                + " ) o ON o.entity_id = e.entity_id AND o.submission = e.submission AND o.local = e.local"
                + " AND o.revision_order IS e.revision_order WHERE e.copy = 1 GROUP BY e.entity_id, e.submission"
                + "), exact_visits AS (SELECT *, coalesce(" + formDay("visit_day_raw") + ", fallback_day) AS visit_day"
                + ", " + formDay("external_start_raw") + " AS external_start"
                + ", CASE WHEN external_type = 'len' THEN date(" + formDay("external_injection_raw") + ", '+180 days')"
                + " WHEN external_type = 'oral' AND CAST(external_days AS INTEGER) > 0"
                + " THEN date(" + formDay("external_refill_raw") + ", '+' || external_days || ' days') END AS external_due"
                + " FROM answers), visits_and_legacy AS ("
                + " SELECT entity_id, submission, service_order, revision_order, visit_day, status,"
                + " CASE WHEN appointment_owner IN ('" + INITIATION + "', '" + LEGACY_SUPPLY + "')"
                + " OR (appointment_owner IS NULL AND status IN ('initiated', 'continuing', 're_start'))"
                + " THEN coalesce(" + formDay("appointment_raw") + ", external_due) END AS appointment_day,"
                + " appointment_owner IS NOT '" + OTHER_SERVICES + "' AND nullif(appointment_raw, '') IS NOT NULL"
                + " AND status IN ('initiated','continuing','re_start') OR (external_due IS NOT NULL"
                + " AND status IN ('continuing','re_start')) AS has_appointment,"
                + " coalesce(days_supplied, external_days) AS days_supplied, external_start,"
                + " CASE WHEN testing = 'tested_received_results' AND result IN ('positive','negative','indeterminate')"
                + " THEN result WHEN status = 'discontinued_quit' AND hiv_stop = 1 THEN 'positive' END AS hiv_result,"
                + " coalesce(" + formDay("result_day_raw") + ", visit_day) AS result_day, " + formDay("result_day_raw") + " AS test_day,"
                + " required_declined AND testing IN ('not_tested','refused_testing','refused_results') AS required_declined"
                + " FROM exact_visits v WHERE NOT EXISTS (SELECT 1 FROM exact_visits newer,"
                + " json_each(CASE WHEN json_valid(newer.ancestors) THEN newer.ancestors ELSE '[]' END) ancestor"
                + " WHERE newer.entity_id = v.entity_id AND newer.submission != v.submission"
                + " AND ancestor.value = v.submission)"
                + (hasProjection ? legacyProjection(singleClient) : "")
                // Only surviving submissions reach this point. A confirmed HIV stop is terminal even
                // after clock rollback or a stale restart. Other decisions retain their date ordering.
                + "), accepted AS (SELECT *, CASE WHEN status = 'discontinued_quit' AND hiv_result = 'positive'"
                + " THEN 1 ELSE 0 END AS hiv_stopped FROM visits_and_legacy"
                + " WHERE visit_day IS NULL OR visit_day <= '" + day + "' OR hiv_result = 'positive'"
                + "), ordered AS (SELECT *, row_number() OVER (PARTITION BY entity_id"
                + " ORDER BY hiv_stopped DESC, visit_day DESC, service_order DESC, revision_order DESC, submission DESC) AS visit_order,"
                + " row_number() OVER (PARTITION BY entity_id ORDER BY hiv_stopped DESC, (hiv_result IS NOT NULL) DESC,"
                + " result_day DESC, visit_day DESC, service_order DESC, revision_order DESC, submission DESC) AS hiv_order"
                + " FROM accepted"
                + "), state AS (SELECT entity_id, max(visit_day) AS last_visit_day,"
                + " min(CASE WHEN status IN ('initiated','continuing','re_start','discontinued_quit','not_initiated')"
                + " THEN visit_order END) AS status_order,"
                + " max(CASE WHEN hiv_order = 1 AND hiv_result = 'positive' THEN 1 ELSE 0 END) AS hiv_positive,"
                + " max(CASE WHEN external_start IS NOT NULL OR status IN ('initiated','continuing','re_start','discontinued_quit')"
                + " THEN 1 ELSE 0 END) AS previously_started,"
                + " min(CASE WHEN status = 'initiated' THEN visit_day ELSE external_start END) AS first_start_day,"
                + " max(CASE WHEN hiv_result IS NOT NULL AND test_day <= '" + day + "' THEN test_day END) AS latest_test_day,"
                + " min(CASE WHEN required_declined = 1 THEN visit_order END) AS refusal_order,"
                + " min(CASE WHEN hiv_result IS NOT NULL THEN visit_order END) AS test_order,"
                + " min(CASE WHEN status IN ('discontinued_quit','re_start') THEN visit_order END) AS transition_order,"
                + " count(*) = count(visit_day) AS all_visits_dated,"
                + " min(CASE WHEN has_appointment OR status IN ('discontinued_quit','re_start','not_initiated')"
                + " THEN visit_order END) AS appointment_order FROM ordered GROUP BY entity_id)"
                + " SELECT s.entity_id, x.status, s.hiv_positive, s.previously_started, s.first_start_day, s.latest_test_day, s.last_visit_day,"
                + " CASE WHEN x.status IS NOT 'discontinued_quit' AND x.status IS NOT 'not_initiated'"
                + " AND s.all_visits_dated AND (s.transition_order IS NULL OR t.status = 're_start')"
                + " AND a.visit_day < a.appointment_day THEN a.appointment_day END AS appointment_day,"
                + " a.days_supplied, (x.status IS NOT 'discontinued_quit' AND x.status IS NOT 'not_initiated'"
                + " AND s.refusal_order IS NOT NULL"
                + " AND (s.test_order IS NULL OR s.refusal_order < s.test_order)) AS test_due"
                + " FROM state s LEFT JOIN ordered x ON x.entity_id = s.entity_id AND x.visit_order = s.status_order"
                + " LEFT JOIN ordered a ON a.entity_id = s.entity_id AND a.visit_order = s.appointment_order"
                + " LEFT JOIN ordered t ON t.entity_id = s.entity_id AND t.visit_order = s.transition_order";
    }

    private static String legacyProjection(boolean singleClient) {
        // A projected date without a supply status can come from Other Services.
        String supplied = "f.prep_status IN ('initiated','continuing','re_start')";
        return " UNION ALL SELECT f.entity_id, 'projection:' || f.rowid,"
                + " 0, CAST(f.last_interacted_with AS INTEGER), " + formDay("f.kvp_visit_date") + ", f.prep_status,"
                + " CASE WHEN " + supplied
                + " THEN " + formDay("f.next_visit_date") + " END,"
                + " nullif(trim(f.next_visit_date), '') IS NOT NULL AND " + supplied + ","
                + " f.prep_pills_number, NULL,"
                + " CASE WHEN (f.prep_status = 'discontinued_quit' OR f.prep_status IS NULL)"
                + " AND instr(',' || replace(replace(trim(coalesce(f.reasons_stopping_prep, ''), '[]'), ' ', ''),"
                + " '\"', '') || ',', ',hiv_positive,') > 0 THEN 'positive' END,"
                + " " + formDay("f.kvp_visit_date") + ", NULL, 0 FROM ec_prep_followup f"
                + " WHERE NOT EXISTS (SELECT 1 FROM exact_visits v WHERE v.entity_id = f.entity_id"
                + " AND (v.submission = f.base_entity_id OR (v.visit_day = " + formDay("f.kvp_visit_date")
                + " AND v.status IS f.prep_status) OR EXISTS (SELECT 1 FROM"
                + " json_each(CASE WHEN json_valid(v.ancestors) THEN v.ancestors ELSE '[]' END)"
                + " WHERE value = f.base_entity_id)))"
                + (singleClient ? " AND f.entity_id = ?1" : "");
    }

    private static String answer(String key, String alias) {
        return " CASE WHEN count(CASE WHEN o.key = '" + key + "' THEN 1 END) = 1 THEN max(CASE"
                + " WHEN o.key = '" + key + "' AND o.key = o.code AND json_array_length(o.answers) = 1"
                + " AND json_type(o.answers, '$[0]') = 'text' THEN json_extract(o.answers, '$[0]') END) END AS " + alias;
    }

    static String formDay(String field) {
        String iso = "(substr(" + field + ", 7, 4) || '-' || substr(" + field + ", 4, 2)"
                + " || '-' || substr(" + field + ", 1, 2))";
        return "CASE WHEN " + field + " GLOB '[0-9][0-9]-[0-9][0-9]-[0-9][0-9][0-9][0-9]'"
                + " AND date(" + iso + ", '+0 days') = " + iso + " THEN " + iso + " END";
    }

    public static final class Snapshot {
        public final String status;
        public final boolean hivPositive;
        public final boolean previouslyStarted;

        public final LocalDate firstStartDay;
        public final LocalDate latestTestDay;

        private Snapshot(String status, boolean hivPositive, boolean previouslyStarted,
                         LocalDate firstStartDay, LocalDate latestTestDay) {
            this.status = status;
            this.hivPositive = hivPositive;
            this.previouslyStarted = previouslyStarted;
            this.firstStartDay = firstStartDay;
            this.latestTestDay = latestTestDay;
        }
    }
}
