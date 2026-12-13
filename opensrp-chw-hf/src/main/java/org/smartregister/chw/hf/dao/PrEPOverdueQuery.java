package org.smartregister.chw.hf.dao;

import org.joda.time.LocalDate;

/** Selects Overdue membership supported by the current PrEP register and follow-up projections. */
public final class PrEPOverdueQuery {
    private PrEPOverdueQuery() {
    }

    /**
     * Returns one row per eligible client, with ISO visit and appointment days and the
     * appointment row's recorded supply. Callers can filter these rows by appointment day.
     */
    public static String select(LocalDate clinicDay) {
        return "WITH followups AS ("
                + " SELECT f.entity_id, f.prep_status, f.prep_pills_number,"
                + " CAST(f.last_interacted_with AS INTEGER) AS version,"
                + " f.next_visit_date, " + formDay("f.kvp_visit_date") + " AS visit_day,"
                + " " + formDay("f.next_visit_date") + " AS appointment_day,"
                + " instr(',' || replace(replace(trim(coalesce(f.reasons_stopping_prep, ''), '[]'),"
                + " ' ', ''), '\"', '') || ',', ',hiv_positive,') > 0 AS hiv_stop"
                + " FROM ec_prep_register r JOIN ec_prep_followup f ON f.entity_id = r.base_entity_id"
                + " WHERE r.is_closed IS 0 AND r.agreed_to_use_prep = 'yes'"
                + "), ordered AS ("
                + " SELECT *, rank() OVER (PARTITION BY entity_id ORDER BY visit_day DESC, version DESC) AS visit_order,"
                + " count(*) OVER (PARTITION BY entity_id, visit_day, version) AS same_order"
                + " FROM followups"
                + "), latest AS ("
                + " SELECT entity_id, max(visit_day) AS last_visit_day,"
                + " min(CASE WHEN prep_status IN ('discontinued_quit', 're_start')"
                + " THEN visit_order END) AS transition_order,"
                // A stop or restart ends the previous appointment even if no new date is present.
                + " min(CASE WHEN nullif(trim(next_visit_date), '') IS NOT NULL"
                + " OR prep_status IN ('discontinued_quit', 're_start') THEN visit_order END) AS appointment_order"
                + " FROM ordered GROUP BY entity_id"
                // An undated visit can't establish that the client missed their appointment.
                + " HAVING count(visit_day) = count(*) AND max(hiv_stop) = 0"
                + ") SELECT a.entity_id, l.last_visit_day, a.appointment_day, a.prep_pills_number"
                + " FROM latest l JOIN ordered a ON a.entity_id = l.entity_id AND a.visit_order = l.appointment_order"
                + " LEFT JOIN ordered transition ON transition.entity_id = l.entity_id"
                + " AND transition.visit_order = l.transition_order"
                + " WHERE a.same_order = 1 AND a.prep_status IS NOT 'discontinued_quit'"
                + " AND (l.transition_order IS NULL OR (transition.same_order = 1"
                + " AND transition.prep_status = 're_start' AND transition.visit_day < transition.appointment_day))"
                + " AND a.appointment_day < '" + clinicDay + "'"
                + " AND l.last_visit_day < a.appointment_day";
    }

    static String forReport(LocalDate month, LocalDate clinicDay) {
        LocalDate start = month.withDayOfMonth(1);
        return "SELECT member.base_entity_id, marp.uic_id, member.gender,"
                + " trim(coalesce(member.first_name, '') || coalesce(' ' || nullif(trim(member.middle_name), ''), '')"
                + " || ' ' || coalesce(member.last_name, '')) AS names,"
                + " CAST((julianday('" + clinicDay + "') - julianday(substr(member.dob, 1, 10))) / 365.25 AS INTEGER) AS age,"
                + " strftime('%d-%m-%Y', overdue.last_visit_day) AS last_visit_date,"
                + " strftime('%d-%m-%Y', overdue.appointment_day) AS most_recent_appointment_date,"
                + " overdue.prep_pills_number AS days_dispenses_last_visit"
                + " FROM (" + select(clinicDay) + ") overdue"
                + " JOIN ec_family_member member ON member.base_entity_id = overdue.entity_id COLLATE NOCASE"
                + " JOIN ec_family family ON family.base_entity_id = member.relational_id"
                + " LEFT JOIN ec_kvp_register marp ON marp.base_entity_id = overdue.entity_id"
                + " WHERE overdue.appointment_day >= '" + start + "'"
                + " AND overdue.appointment_day < '" + start.plusMonths(1) + "'"
                + " ORDER BY overdue.appointment_day, overdue.entity_id";
    }

    private static String formDay(String field) {
        String iso = "(substr(" + field + ", 7, 4) || '-' || substr(" + field + ", 4, 2)"
                + " || '-' || substr(" + field + ", 1, 2))";
        return "CASE WHEN " + field + " GLOB '[0-9][0-9]-[0-9][0-9]-[0-9][0-9][0-9][0-9]'"
                + " AND date(" + iso + ", '+0 days') = " + iso + " THEN " + iso + " END";
    }
}
