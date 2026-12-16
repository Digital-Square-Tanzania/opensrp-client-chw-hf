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
    static String select(LocalDate clinicDay, String savedFollowUp) {
        return "SELECT s.entity_id, s.last_visit_day, s.appointment_day, s.days_supplied"
                + " FROM (" + savedFollowUp + ") s"
                + " JOIN ec_prep_register r ON r.base_entity_id = s.entity_id"
                + " WHERE r.is_closed IS 0 AND r.agreed_to_use_prep = 'yes'"
                + " AND " + isOverdue("s", clinicDay);
    }

    public static String isDue(String alias, LocalDate clinicDay) {
        return alias + ".hiv_positive = 0 AND (" + alias + ".test_due = 1"
                + " OR (" + alias + ".appointment_day = '" + clinicDay + "'"
                + " AND " + alias + ".last_visit_day < " + alias + ".appointment_day))";
    }

    public static String isOverdue(String alias, LocalDate clinicDay) {
        return alias + ".hiv_positive = 0 AND " + alias + ".test_due = 0"
                + " AND " + alias + ".appointment_day < '" + clinicDay + "'"
                + " AND " + alias + ".last_visit_day < " + alias + ".appointment_day";
    }

    static LocalDate cutoff(LocalDate month, LocalDate today) {
        LocalDate end = month.dayOfMonth().withMaximumValue();
        return end.isBefore(today) ? end : today;
    }

    static String forReport(LocalDate clinicDay, String savedFollowUp) {
        return "SELECT member.base_entity_id, upper(marp.uic_id) AS uic_id, member.gender,"
                + " trim(coalesce(member.first_name, '') || coalesce(' ' || nullif(trim(member.middle_name), ''), '')"
                + " || ' ' || coalesce(member.last_name, '')) AS names,"
                + " CAST((julianday('" + clinicDay + "') - julianday(substr(member.dob, 1, 10))) / 365.25 AS INTEGER) AS age,"
                + " strftime('%d-%m-%Y', overdue.last_visit_day) AS last_visit_date,"
                + " strftime('%d-%m-%Y', overdue.appointment_day) AS most_recent_appointment_date,"
                + " overdue.days_supplied AS days_dispenses_last_visit"
                + " FROM (" + select(clinicDay, savedFollowUp) + ") overdue"
                + " JOIN ec_family_member member ON member.base_entity_id = overdue.entity_id COLLATE NOCASE"
                + " JOIN ec_family family ON family.base_entity_id = member.relational_id"
                + " LEFT JOIN ec_kvp_register marp ON marp.base_entity_id = overdue.entity_id"
                + " ORDER BY overdue.appointment_day DESC, overdue.entity_id";
    }

}
