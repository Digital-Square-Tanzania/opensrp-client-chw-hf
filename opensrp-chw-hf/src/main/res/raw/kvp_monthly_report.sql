-- ?1 is the first day of the selected month. ?2 is the age reference day (the report run day).
WITH period AS (
    SELECT ?1 AS first_day, date(?1, '+1 month') AS next_month, ?2 AS age_day
),
clients AS (
    SELECT r.id AS client, r.client_group AS cohort, r.enrollment_date,
           CASE lower(m.gender) WHEN 'male' THEN 'ME' WHEN 'female' THEN 'KE' END AS sex,
           CAST(strftime('%Y', p.age_day) AS INTEGER) - CAST(strftime('%Y', m.dob) AS INTEGER)
             - (strftime('%m-%d', p.age_day) < strftime('%m-%d', m.dob)) AS age
    FROM ec_kvp_register r JOIN ec_family_member m ON m.base_entity_id = r.id CROSS JOIN period p
    WHERE date(m.dob) <= p.age_day
),
biomedical AS (
    SELECT b.*,
           substr(b.kvp_visit_date, 7, 4) || '-' || substr(b.kvp_visit_date, 4, 2)
             || '-' || substr(b.kvp_visit_date, 1, 2) AS service_day
    FROM ec_kvp_bio_medical_services b
),
registrations AS (
    -- A documented enrollment date wins, even when an older visit was processed later.
    SELECT b.entity_id,
           CASE WHEN nullif(trim(c.enrollment_date), '') IS NULL THEN b.service_day
                ELSE substr(c.enrollment_date, 7, 4) || '-' || substr(c.enrollment_date, 4, 2)
                       || '-' || substr(c.enrollment_date, 1, 2) END AS service_day
    FROM biomedical b JOIN clients c ON c.client = b.entity_id
    WHERE b.client_status = 'new_visit'
),
structural AS (
    SELECT s.entity_id, s.gbv_screening,
           substr(s.kvp_visit_date, 7, 4) || '-' || substr(s.kvp_visit_date, 4, 2)
             || '-' || substr(s.kvp_visit_date, 1, 2) AS service_day
    FROM ec_kvp_structural_services s
    WHERE s.kvp_visit_date GLOB '??-??-????'
),
prep AS (
    SELECT f.base_entity_id, f.entity_id, f.prep_status, f.visit_type, f.prep_drug_offered,
           ',' || replace(replace(trim(trim(coalesce(f.reasons_stopping_prep, '')), '[]'), ' ', ''), '"', '') || ',' AS reasons,
           substr(f.kvp_visit_date, 7, 4) || '-' || substr(f.kvp_visit_date, 4, 2)
             || '-' || substr(f.kvp_visit_date, 1, 2) AS service_day
    FROM ec_prep_followup f CROSS JOIN period p
    WHERE f.kvp_visit_date GLOB '??-??-????'
      AND service_day >= p.first_day AND service_day < p.next_month
      AND date(service_day, '+0 days') = service_day
),
start AS (
    SELECT * FROM prep WHERE prep_status = 'initiated' AND visit_type = 'new_client'
),
continuing AS (
    SELECT f.* FROM prep f
    WHERE f.prep_status = 'continuing' AND f.visit_type IN ('returning_client', 'transfer_in', 'visited_another_facility')
      AND NOT EXISTS (SELECT 1 FROM start n WHERE n.entity_id = f.entity_id)
),
stops AS (
    SELECT * FROM prep WHERE prep_status = 'discontinued_quit'
),
stop_reasons(indicator, reason) AS (
    VALUES ('stop-hiv','hiv_positive'), ('stop-side-effects','side_effect_or_allergy'),
           ('stop-adherence','poor_adherence'), ('stop-client-decision','client_decision'),
           ('stop-other','others'), ('stop-no-risk','not_at_risk')
),
-- Read documented HIV test dates and same-day pregnancy status from saved observations.
-- Use neither a sync timestamp nor a later clinical visit as evidence for an earlier period.
event_days(client, submission, type, day) AS (
    SELECT b.entity_id, b.base_entity_id, 'KVP Bio Medical Service Visit', b.service_day FROM biomedical b
    UNION ALL
    SELECT f.entity_id, f.base_entity_id, 'PrEP Follow-up Visit', f.service_day FROM prep f
    UNION ALL
    SELECT e.baseEntityId, e.formSubmissionId, e.eventType, date(e.eventDate, '+3 hours')
    FROM event e WHERE e.eventType = 'KVP Registration'
),
events AS (
    -- Clinical evidence must match the current processed submission. The audit event of a
    -- replaced Biomedical or PrEP visit can remain after its projection has been retired.
    SELECT d.*, CASE WHEN json_valid(e.json) THEN e.json END AS payload
    FROM event_days d JOIN event e ON e.baseEntityId = d.client
                                 AND e.formSubmissionId = d.submission AND e.eventType = d.type
    CROSS JOIN period p
    WHERE d.day >= p.first_day AND d.day < p.next_month AND date(d.day, '+0 days') = d.day
),
answers AS (
    SELECT e.client, e.type, e.day, e.submission,
           json_extract(o.value, '$.formSubmissionField') AS field,
           json_extract(o.value, '$.values[0]') AS answer
    FROM events e, json_each(e.payload, '$.obs') o
    WHERE json_extract(e.payload, '$.baseEntityId') = e.client
      AND json_extract(e.payload, '$.eventType') = e.type
      AND json_extract(e.payload, '$.formSubmissionId') = e.submission
      AND coalesce(json_extract(e.payload, '$.voided'), 0) = 0
      AND o.type = 'object' AND json_array_length(o.value, '$.values') = 1
      AND json_type(o.value, '$.values[0]') = 'text'
      AND json_extract(o.value, '$.formSubmissionField') IN
          ('pregnancy_breastfeeding_status', 'is_pregnant', 'is_breastfeeding',
           'tested_hiv', 'hiv_status', 'hiv_test_date', 'prep_hiv_testing', 'prep_hiv_result', 'prep_hiv_test_date')
),
hiv_results AS (
    SELECT client, day,
           max(CASE WHEN field IN ('hiv_test_date','prep_hiv_test_date') THEN answer END) AS test_day,
           max(CASE WHEN field IN ('hiv_status','prep_hiv_result') THEN answer END) AS result
    FROM answers
    WHERE type IN ('KVP Bio Medical Service Visit','PrEP Follow-up Visit')
    GROUP BY client, type, day, submission
    HAVING count(CASE WHEN field IN ('hiv_test_date','prep_hiv_test_date') THEN 1 END) = 1
       AND count(CASE WHEN field IN ('hiv_status','prep_hiv_result') THEN 1 END) = 1
       AND count(CASE WHEN field IN ('tested_hiv','prep_hiv_testing') THEN 1 END) = 1
       AND max(CASE WHEN type = 'KVP Bio Medical Service Visit' AND field = 'tested_hiv' AND answer = 'yes'
                  OR type = 'PrEP Follow-up Visit' AND field = 'prep_hiv_testing' AND answer = 'tested_received_results'
                   THEN 1 ELSE 0 END) = 1
),
hiv_tests AS (
    SELECT client, result, substr(test_day, 7, 4) || '-' || substr(test_day, 4, 2)
                             || '-' || substr(test_day, 1, 2) AS service_day
    FROM hiv_results
    WHERE test_day GLOB '??-??-????' AND service_day <= day
      AND result IN ('positive', 'negative', 'inconclusive', 'indeterminate')
),
pregnancy_evidence AS (
    SELECT client, day, CASE type WHEN 'KVP Bio Medical Service Visit' THEN 1 ELSE 2 END AS priority,
           answer AS status
    FROM answers
    WHERE type <> 'KVP Registration' AND field = 'pregnancy_breastfeeding_status'
      AND answer IN ('pregnant','breastfeeding','not_pregnant_not_breastfeeding')
    UNION ALL
    SELECT client, day, 3,
           CASE WHEN max(CASE WHEN field = 'is_pregnant' THEN answer END) = 'yes' THEN 'pregnant'
                WHEN max(CASE WHEN field = 'is_pregnant' THEN answer END) = 'no'
                 AND max(CASE WHEN field = 'is_breastfeeding' THEN answer END) = 'yes' THEN 'breastfeeding'
                WHEN max(CASE WHEN field = 'is_breastfeeding' THEN answer END) = 'no' THEN 'not_pregnant_not_breastfeeding'
                ELSE 'unknown' END
    FROM answers
    WHERE type = 'KVP Registration' AND field IN ('is_pregnant','is_breastfeeding') AND answer IN ('yes','no')
    GROUP BY client, day, submission
    HAVING count(CASE WHEN field = 'is_pregnant' THEN 1 END) = 1
       AND count(CASE WHEN field = 'is_breastfeeding' THEN 1 END) <= 1
),
pregnancy AS (
    SELECT e.client, e.day, CASE WHEN min(e.status) = max(e.status) THEN min(e.status) END AS status
    FROM pregnancy_evidence e
    WHERE e.priority = (SELECT min(p.priority) FROM pregnancy_evidence p WHERE p.client = e.client AND p.day = e.day)
    GROUP BY e.client, e.day
),
facts(indicator, client, service_day, quantity) AS (
    SELECT 'enrollment', entity_id, service_day, NULL FROM registrations
    UNION ALL SELECT 'gbv', entity_id, service_day, NULL FROM structural
        WHERE gbv_screening IN ('case_reported','referred','received_post_gbv_care')
    UNION ALL SELECT 'sti', entity_id, service_day, NULL FROM biomedical WHERE sti_screening IN ('positive','negative')
    UNION ALL SELECT 'hbv', entity_id, service_day, NULL FROM biomedical
        WHERE hep_b_testing IN ('yes','positive','negative','positive_and_referred')
    UNION ALL SELECT 'hcv', entity_id, service_day, NULL FROM biomedical
        WHERE hep_c_testing IN ('yes','positive','negative','positive_and_referred')
    UNION ALL SELECT 'prep-start', entity_id, service_day, NULL FROM start
    UNION ALL SELECT 'oral-start', entity_id, service_day, NULL FROM start WHERE prep_drug_offered = 'tdf_ftc'
    UNION ALL SELECT 'injectable-start', entity_id, service_day, NULL FROM start WHERE prep_drug_offered IN ('len','injectable')
    UNION ALL SELECT 'prep-continuing', entity_id, service_day, NULL FROM continuing
    UNION ALL SELECT 'oral-continuing', entity_id, service_day, NULL FROM continuing WHERE prep_drug_offered = 'tdf_ftc'
    UNION ALL SELECT 'injectable-continuing', entity_id, service_day, NULL FROM continuing WHERE prep_drug_offered IN ('len','injectable')
    UNION ALL SELECT 'prep-stop', entity_id, service_day, NULL FROM stops
    UNION ALL SELECT r.indicator, s.entity_id, s.service_day, NULL FROM stops s JOIN stop_reasons r
        ON instr(s.reasons, ',' || r.reason || ',') > 0
    UNION ALL SELECT 'family-planning', entity_id, service_day, NULL FROM biomedical
        WHERE family_planning_service IN ('pill','injectable','implanon','jadelle','iucd','tube_ligation','traditional','vasectomy')
    UNION ALL SELECT 'hiv-tested', client, service_day, NULL FROM hiv_tests
    UNION ALL SELECT 'hiv-positive', client, service_day, NULL FROM hiv_tests WHERE result = 'positive'
    UNION ALL SELECT 'tb', entity_id, service_day, NULL FROM biomedical WHERE tb_screening IN ('presumptive','not_presumptive')
    UNION ALL SELECT 'female-condoms', entity_id, service_day, CAST(number_of_female_condoms_issued AS INTEGER)
        FROM biomedical WHERE number_of_female_condoms_issued GLOB '[0-9]*' AND number_of_female_condoms_issued NOT GLOB '*[^0-9]*'
    UNION ALL SELECT 'male-condoms', entity_id, service_day, CAST(number_of_male_condoms_issued AS INTEGER)
        FROM biomedical WHERE number_of_male_condoms_issued GLOB '[0-9]*' AND number_of_male_condoms_issued NOT GLOB '*[^0-9]*'
),
bands AS (
    SELECT f.*, c.sex,
           CASE WHEN c.age < 10 THEN '<10' WHEN c.age >= 50 THEN '>=50'
                ELSE (c.age / 5 * 5) || '-' || (c.age / 5 * 5 + 4) END AS age_band,
           CASE WHEN c.cohort = 'pregnant_breastfeeding_high_risk'
                THEN CASE WHEN preg.status IN ('pregnant','breastfeeding') THEN preg.status
                          WHEN preg.status IS NULL OR preg.status = 'unknown' THEN 'pregnancy-unknown' END
                ELSE c.cohort END AS band
    FROM facts f JOIN clients c ON c.client = f.client CROSS JOIN period p
    LEFT JOIN pregnancy preg ON preg.client = f.client AND preg.day = f.service_day AND c.cohort = 'pregnant_breastfeeding_high_risk'
    WHERE f.service_day >= p.first_day AND f.service_day < p.next_month
      AND date(f.service_day, '+0 days') = f.service_day
      AND ((c.cohort IN ('pwid','pwud') AND c.sex IN ('ME','KE'))
        OR (c.cohort = 'fsw' AND c.sex = 'KE') OR (c.cohort = 'msm' AND c.sex = 'ME')
        OR (c.cohort = 'agyw' AND c.sex = 'KE' AND c.age BETWEEN 15 AND 24)
        OR (c.cohort IN ('fisherfolk','miners','serodiscordant_couple','long_distance_truck_drivers')
            AND c.sex IN ('ME','KE') AND c.age >= 15)
        OR (c.cohort = 'pregnant_breastfeeding_high_risk' AND c.sex = 'KE' AND c.age >= 15))
),
counts AS (
    SELECT indicator || '|' || band || '|' || sex || '|' || age_band AS cell, client, quantity
    FROM bands WHERE band IS NOT NULL AND band <> 'pregnancy-unknown'
    UNION ALL
    SELECT indicator || '|' || band, client, quantity FROM bands WHERE band IS NOT NULL
    UNION ALL
    SELECT indicator || '|total', client, quantity FROM bands WHERE band IS NOT NULL
)
SELECT cell, count(DISTINCT CASE WHEN quantity IS NULL THEN client END) + coalesce(sum(quantity), 0)
FROM counts GROUP BY cell ORDER BY cell
