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
-- Synced services may have no local visit. Exclude only the matching pending submission.
pending_visits AS MATERIALIZED (
    SELECT base_entity_id AS client, form_submission_id AS submission FROM visits WHERE processed = 0
),
biomedical AS (
    SELECT b.*,
           substr(b.kvp_visit_date, 7, 4) || '-' || substr(b.kvp_visit_date, 4, 2)
             || '-' || substr(b.kvp_visit_date, 1, 2) AS service_day
    FROM ec_kvp_bio_medical_services b
    WHERE NOT EXISTS (SELECT 1 FROM pending_visits v WHERE v.client = b.entity_id AND v.submission = b.base_entity_id)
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
    WHERE glob('??-??-????', s.kvp_visit_date)
      AND NOT EXISTS (SELECT 1 FROM pending_visits v WHERE v.client = s.entity_id AND v.submission = s.base_entity_id)
),
prep_history AS (
    SELECT f.base_entity_id, f.entity_id, f.prep_status, f.visit_type, f.prep_drug_offered,
           ',' || replace(replace(trim(trim(coalesce(f.reasons_stopping_prep, '')), '[]'), ' ', ''), '"', '') || ',' AS reasons,
           substr(f.kvp_visit_date, 7, 4) || '-' || substr(f.kvp_visit_date, 4, 2)
             || '-' || substr(f.kvp_visit_date, 1, 2) AS service_day
    FROM ec_prep_followup f
    WHERE glob('??-??-????', f.kvp_visit_date) AND date(service_day, '+0 days') = service_day
      -- Apply the processing gate before a draft can count or supersede a processed visit.
      AND NOT EXISTS (SELECT 1 FROM pending_visits v WHERE v.client = f.entity_id AND v.submission = f.base_entity_id)
),
prep AS (
    SELECT h.* FROM current_prep_history h CROSS JOIN period p
    WHERE h.service_day >= p.first_day AND h.service_day < p.next_month
),
start AS (
    SELECT * FROM prep WHERE prep_status = 'initiated' AND visit_type = 'new_client'
),
continuing AS (
    SELECT f.* FROM prep f JOIN documented_pickups p USING (entity_id, base_entity_id)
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
-- Use the current processed projection and its exact event. Audit copies of superseded
-- submissions may remain in the event store and must never become additional pickups.
prep_event_copies AS MATERIALIZED (
    SELECT DISTINCT h.base_entity_id AS submission, h.entity_id AS client,
           CASE WHEN json_valid(e.json) THEN e.json END AS payload,
           julianday(e.eventDate) AS encounter_time
    FROM prep_history h JOIN event e ON e.baseEntityId = h.entity_id
        AND e.formSubmissionId = h.base_entity_id AND e.eventType = 'PrEP Follow-up Visit'
    WHERE nullif(h.base_entity_id, '') IS NOT NULL
),
prep_events AS MATERIALIZED (
    SELECT a.* FROM prep_event_copies a
    WHERE json_extract(a.payload, '$.baseEntityId') = a.client
      AND json_extract(a.payload, '$.formSubmissionId') = a.submission
      AND json_extract(a.payload, '$.eventType') = 'PrEP Follow-up Visit'
      AND coalesce(json_extract(a.payload, '$.voided'), 0) = 0
      AND (SELECT count(*) FROM prep_event_copies c
           WHERE c.client = a.client AND c.submission = a.submission) = 1
),
current_prep_history AS MATERIALIZED (
    SELECT h.*, e.payload, e.encounter_time
    FROM prep_history h LEFT JOIN prep_events e ON e.client = h.entity_id AND e.submission = h.base_entity_id
    WHERE NOT EXISTS (
        SELECT 1 FROM prep_events replacement, json_each(
            CASE WHEN json_valid(json_extract(replacement.payload, '$.details.kituoniPrepSupersededSubmissions'))
                 THEN json_extract(replacement.payload, '$.details.kituoniPrepSupersededSubmissions') END
        ) ancestor
        WHERE replacement.client = h.entity_id AND ancestor.value = h.base_entity_id
    )
),
prep_observations AS (
    SELECT h.entity_id, h.base_entity_id, o.value AS observation,
           json_extract(o.value, '$.formSubmissionField') AS field,
           json_extract(o.value, '$.values[0]') AS answer
    FROM current_prep_history h, json_each(h.payload, '$.obs') o
    WHERE o.type = 'object'
),
prep_answers AS (
    SELECT entity_id, base_entity_id, field,
           CASE WHEN count(*) = 1 THEN max(CASE WHEN json_extract(observation, '$.fieldCode') = field
               AND json_extract(observation, '$.fieldType') = 'concept'
               AND json_array_length(observation, '$.values') = 1
               AND json_type(observation, '$.values[0]') = 'text' THEN answer END) END AS answer
    FROM prep_observations
    WHERE field IN ('visit_type','prep_status','prep_drug_offered','other_prep_drug_offered',
                    'prep_dispensing_date','prep_days_supplied','prep_initiation_date','prep_pills_number',
                    'prep_len_no_medicine_supplied','prep_hiv_testing','prep_hiv_result','prep_ctc_enrolled',
                    'should_initiate', 'health_edu_sti_provided', 'sti_rti_screening', 'tested_hbv', 'tested_hcv')
    GROUP BY entity_id, base_entity_id, field
),
prep_decisions AS (
    SELECT entity_id, base_entity_id,
           max(CASE WHEN field = 'visit_type' THEN answer END) AS visit_type,
           max(CASE WHEN field = 'prep_status' THEN answer END) AS status,
           max(CASE WHEN field = 'prep_drug_offered' THEN answer END) AS drug,
           max(CASE WHEN field = 'other_prep_drug_offered' THEN answer END) AS other_drug,
           max(CASE WHEN field = 'prep_days_supplied' THEN answer END) AS duration,
           max(CASE WHEN field = 'prep_pills_number' THEN answer END) AS pills,
           max(CASE WHEN field = 'prep_dispensing_date' THEN answer END) AS pickup_raw,
           max(CASE WHEN field = 'prep_initiation_date' THEN answer END) AS initiation_raw,
           max(CASE WHEN field = 'prep_len_no_medicine_supplied' THEN answer END) AS no_supply,
           max(CASE WHEN field = 'prep_hiv_testing' THEN answer END) AS hiv_testing,
           max(CASE WHEN field = 'prep_hiv_result' THEN answer END) AS hiv_result,
           max(CASE WHEN field = 'prep_ctc_enrolled' THEN answer END) AS ctc_enrolled,
           max(CASE WHEN field = 'should_initiate' THEN answer END) AS eligible,
           max(CASE WHEN field = 'health_edu_sti_provided' THEN answer END) AS education,
           max(CASE WHEN field = 'sti_rti_screening' THEN answer END) AS sti,
           max(CASE WHEN field = 'tested_hbv' THEN answer END) AS hbv,
           max(CASE WHEN field = 'tested_hcv' THEN answer END) AS hcv
    FROM prep_answers GROUP BY entity_id, base_entity_id
),
screenings AS (
    -- A synced visit can lack local detail rows. Require evidence of Screening on its exact event.
    SELECT h.entity_id, h.service_day, a.education, a.sti, a.hbv, a.hcv, a.hiv_result,
           CASE WHEN a.hiv_testing = 'tested_received_results' AND a.hiv_result = 'positive' THEN 'INELIGIBLE'
                WHEN count(d.rowid) = 1 THEN
                   CASE json_extract(CASE WHEN json_valid(d.preprocessed_details) THEN d.preprocessed_details END, '$.outcome')
                   WHEN 'INELIGIBLE' THEN 'INELIGIBLE'
                   WHEN 'ELIGIBLE' THEN CASE WHEN a.hiv_testing = 'tested_received_results'
                                             AND a.hiv_result = 'negative' THEN 'ELIGIBLE' END END
                WHEN a.eligible = 'yes' THEN 'ELIGIBLE'
           END AS outcome
    FROM current_prep_history h JOIN prep_decisions a USING (entity_id, base_entity_id)
    LEFT JOIN visits v ON v.form_submission_id = h.base_entity_id AND v.base_entity_id = h.entity_id
        AND v.visit_type = 'PrEP Follow-up Visit' AND v.processed = 1 AND v.pre_processed = ''
        AND date(v.visit_date / 1000, 'unixepoch', '+3 hours') = h.service_day
    LEFT JOIN visit_details d ON d.visit_id = v.visit_id AND d.visit_key = 'client_weight'
        AND d.preprocessed_type = 'prep_initial_screening_disposition'
    WHERE a.visit_type = h.visit_type
      AND coalesce(a.hiv_testing, a.eligible, a.sti, a.hbv, a.hcv, a.education, d.visit_id) IS NOT NULL
    GROUP BY h.entity_id, h.service_day, h.base_entity_id
),
screening_services AS (
    SELECT * FROM screenings WHERE coalesce(hiv_result, '') <> 'positive'
),
course_visits AS (
    SELECT h.*, sum(CASE WHEN prep_status IN ('initiated','re_start','discontinued_quit')
                         THEN 1 ELSE 0 END) OVER (PARTITION BY entity_id
        ORDER BY service_day, encounter_time, base_entity_id ROWS UNBOUNDED PRECEDING) AS course
    FROM current_prep_history h
    WHERE prep_status IN ('initiated','re_start','continuing','discontinued_quit','not_initiated')
),
documented_pickups AS MATERIALIZED (
    SELECT h.*, CASE WHEN a.drug = 'tdf_ftc' THEN 'oral'
                     WHEN a.drug IN ('len','injectable') THEN 'injectable' ELSE 'other' END AS product,
           substr(a.pickup_raw, 7, 4) || '-' || substr(a.pickup_raw, 4, 2)
             || '-' || substr(a.pickup_raw, 1, 2) AS pickup_day,
           substr(a.initiation_raw, 7, 4) || '-' || substr(a.initiation_raw, 4, 2)
             || '-' || substr(a.initiation_raw, 1, 2) AS initiation_day
    FROM course_visits h JOIN prep_decisions a USING (entity_id, base_entity_id)
    WHERE a.status = h.prep_status AND a.status IN ('initiated','continuing','re_start')
      AND coalesce(a.hiv_result, '') <> 'positive'
      AND a.visit_type = h.visit_type AND a.drug = h.prep_drug_offered
      AND ((a.drug IN ('tdf_ftc','len','injectable') AND nullif(trim(a.other_drug), '') IS NULL)
        OR (a.drug = 'other_drugs' AND nullif(trim(a.other_drug), '') IS NOT NULL))
      AND (a.no_supply IS NULL OR a.no_supply <> 'yes')
      AND glob('[0-9]*', a.duration) AND NOT glob('*[^0-9]*', a.duration)
      AND CAST(a.duration AS INTEGER) BETWEEN 1 AND 365
      AND glob('??-??-????', a.pickup_raw) AND date(pickup_day, '+0 days') = pickup_day
      AND pickup_day <= h.service_day
),
restart_supplies AS (
    SELECT entity_id, pickup_day AS count_day, product,
           coalesce(json_extract(payload, '$.details.kituoniPrepLateLenRestart'), '') = 'yes' AS late_len
    FROM documented_pickups WHERE prep_status = 're_start'
    UNION ALL
    -- Older oral visits documented pills issued without an actual pickup-day field.
    -- They support the monthly continuing count by service day, but never time a return or switch.
    SELECT h.entity_id, h.service_day, 'oral', 0
    FROM current_prep_history h JOIN prep_decisions a USING (entity_id, base_entity_id)
    WHERE a.status = 're_start' AND a.status = h.prep_status AND a.visit_type = h.visit_type
      AND a.drug = 'tdf_ftc' AND a.drug = h.prep_drug_offered AND (a.no_supply IS NULL OR a.no_supply <> 'yes')
      AND coalesce(a.hiv_result, '') <> 'positive'
      AND glob('[0-9]*', a.pills) AND NOT glob('*[^0-9]*', a.pills) AND CAST(a.pills AS INTEGER) > 0
      AND NOT EXISTS (SELECT 1 FROM prep_answers r WHERE r.entity_id = h.entity_id
            AND r.base_entity_id = h.base_entity_id AND r.field IN ('prep_dispensing_date','prep_days_supplied'))
),
reporting_restarts AS (
    SELECT d.* FROM restart_supplies d
    WHERE NOT EXISTS (SELECT 1 FROM start n WHERE n.entity_id = d.entity_id)
),
pickup_history AS (
    SELECT d.*,
           max(CASE WHEN prep_status = 'initiated' AND visit_type = 'new_client'
                        THEN CASE WHEN date(initiation_day, '+0 days') = initiation_day
                                      AND initiation_day <= service_day
                                      AND strftime('%d-%m-%Y', initiation_day)
                                          = json_extract(payload, '$.details.kituoniPrepInitiatedClinicDay')
                                  THEN initiation_day ELSE pickup_day END
                    WHEN prep_status = 're_start' THEN pickup_day END) OVER course_window AS anchor_day,
           max(CASE WHEN (prep_status = 'initiated' AND visit_type = 'new_client') OR prep_status = 're_start'
                    THEN product END) OVER course_window AS anchor_product,
           lag(product) OVER pickup_order AS previous_product,
           lag(pickup_day) OVER pickup_order AS previous_pickup_day,
           count(*) OVER (PARTITION BY entity_id, pickup_day) AS pickups_that_day
    FROM documented_pickups d
    WINDOW course_window AS (PARTITION BY entity_id, course),
           pickup_order AS (PARTITION BY entity_id, course ORDER BY pickup_day, service_day, encounter_time, base_entity_id)
),
biomedical_ctc_confirmation AS (
    SELECT b.entity_id, b.service_day
    FROM biomedical b JOIN event e ON e.baseEntityId = b.entity_id
        AND e.eventType = 'KVP Bio Medical Service Visit' AND e.formSubmissionId = b.base_entity_id
    CROSS JOIN json_each(CASE WHEN json_valid(e.json) THEN e.json END, '$.obs') o
    WHERE o.type = 'object'
      AND json_extract(o.value, '$.formSubmissionField') = 'ctc_enrolled'
      AND json_extract(o.value, '$.fieldCode') = 'ctc_enrolled'
      AND json_extract(o.value, '$.fieldType') = 'concept'
      AND json_array_length(o.value, '$.values') = 1
      AND json_extract(o.value, '$.values[0]') IN ('yes','no')
      AND json_extract(e.json, '$.baseEntityId') = b.entity_id
      AND json_extract(e.json, '$.formSubmissionId') = b.base_entity_id
      AND json_extract(e.json, '$.eventType') = 'KVP Bio Medical Service Visit'
      AND coalesce(json_extract(e.json, '$.voided'), 0) = 0
    GROUP BY b.entity_id, b.service_day, b.base_entity_id
    HAVING count(*) = 1 AND max(json_extract(o.value, '$.values[0]')) = 'yes'
),
ctc_confirmations AS (
    SELECT b.entity_id,
           CASE WHEN date(b.service_day, '+0 days') = b.service_day THEN b.service_day END AS service_day,
           b.ctc_services IN ('enrolled_but_not_on_arv','enrolled_and_on_arv') AS ctc,
           b.ctc_services = 'enrolled_and_on_arv' AS art
    FROM biomedical b WHERE b.ctc_services IN ('enrolled_but_not_on_arv','enrolled_and_on_arv')
    UNION ALL
    SELECT entity_id, CASE WHEN date(service_day, '+0 days') = service_day THEN service_day END, 1, 0
    FROM biomedical_ctc_confirmation
    UNION ALL
    SELECT h.entity_id, h.service_day, 1, 0
    FROM current_prep_history h JOIN prep_decisions a USING (entity_id, base_entity_id)
    WHERE a.ctc_enrolled = 'yes'
),
first_confirmations AS (
    SELECT entity_id,
           CASE WHEN count(CASE WHEN ctc THEN 1 END) = count(CASE WHEN ctc THEN service_day END)
                THEN min(CASE WHEN ctc THEN service_day END) END AS ctc_day,
           CASE WHEN count(CASE WHEN art THEN 1 END) = count(CASE WHEN art THEN service_day END)
                THEN min(CASE WHEN art THEN service_day END) END AS art_day
    FROM ctc_confirmations GROUP BY entity_id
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
    WHERE glob('??-??-????', test_day) AND service_day <= day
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
-- Count each service once on the same visit day. Never join an unrelated month by client alone.
prevention AS (
    SELECT b.entity_id, b.service_day,
        CASE WHEN b.sti_screening IN ('positive','negative') OR p.sti = 1 THEN 1 ELSE 0 END
      + CASE WHEN b.tb_screening IN ('presumptive','not_presumptive') THEN 1 ELSE 0 END
      + CASE WHEN b.hep_b_testing IN ('yes','positive','negative','positive_and_referred')
               OR b.hep_c_testing IN ('yes','positive','negative','positive_and_referred')
               OR p.hepatitis = 1 THEN 1 ELSE 0 END
      + CASE WHEN CAST(b.number_of_male_condoms_issued AS INTEGER) > 0
               OR CAST(b.number_of_female_condoms_issued AS INTEGER) > 0 THEN 1 ELSE 0 END
      + CASE WHEN b.family_planning_service IN ('pill','injectable','implanon','jadelle','iucd',
               'tube_ligation','traditional','vasectomy') THEN 1 ELSE 0 END
      + CASE WHEN b.mat_provided IN ('provided','yes') THEN 1 ELSE 0 END
      + CASE WHEN b.pep_provision = 'provided' THEN 1 ELSE 0 END
      + CASE WHEN p.entity_id IS NOT NULL THEN 1 ELSE 0 END
      + EXISTS(SELECT 1 FROM structural s WHERE s.entity_id = b.entity_id AND s.service_day = b.service_day
               AND trim(s.gbv_screening) NOT IN ('','not_assessed','not_screened'))
      + EXISTS(SELECT 1 FROM ec_kvp_behavioral_services e
               WHERE e.entity_id = b.entity_id AND e.kvp_visit_date = b.kvp_visit_date
               AND CAST(e.iec_sbcc_materials AS INTEGER) > 0
               AND NOT EXISTS (SELECT 1 FROM pending_visits v
                               WHERE v.client = e.entity_id AND v.submission = e.base_entity_id)) AS services
    FROM biomedical b
    LEFT JOIN (SELECT entity_id, service_day, max(sti IN ('positive','negative')) AS sti,
                      max(hbv = 'yes' OR hcv = 'yes') AS hepatitis
               FROM screening_services GROUP BY entity_id, service_day) p USING (entity_id, service_day)
    WHERE (b.tested_hiv = 'yes' AND b.hiv_status IN ('positive','negative')) OR b.kits_distributed = 'yes'
),
facts(indicator, client, service_day, quantity) AS (
    SELECT 'enrollment', entity_id, service_day, NULL FROM registrations
    UNION ALL SELECT 'minimum-package', entity_id, service_day, NULL FROM prevention WHERE services >= 4
    UNION ALL SELECT 'prep-assessed', entity_id, service_day, NULL FROM screenings
    UNION ALL SELECT 'sti', entity_id, service_day, NULL FROM screening_services WHERE sti IN ('positive','negative')
    UNION ALL SELECT 'hbv', entity_id, service_day, NULL FROM screening_services WHERE hbv = 'yes'
    UNION ALL SELECT 'hcv', entity_id, service_day, NULL FROM screening_services WHERE hcv = 'yes'
    UNION ALL SELECT 'prep-eligible', entity_id, service_day, NULL FROM screenings WHERE outcome = 'ELIGIBLE'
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
    -- A forced restart after a lapse in LEN coverage is distinct from routine continuation.
    UNION ALL SELECT 'prep-len-restart', entity_id, count_day, NULL FROM reporting_restarts WHERE late_len
    UNION ALL SELECT 'prep-continuing', entity_id, count_day, NULL FROM reporting_restarts WHERE NOT late_len
    UNION ALL SELECT CASE product WHEN 'oral' THEN 'oral-continuing' ELSE 'injectable-continuing' END,
                     entity_id, count_day, NULL FROM reporting_restarts WHERE NOT late_len AND product IN ('oral','injectable')
    UNION ALL SELECT 'oral-return-one-month', entity_id, pickup_day, NULL FROM pickup_history
        WHERE prep_status = 'continuing' AND product = 'oral' AND product = anchor_product
          AND date(pickup_day, 'start of month') = date(anchor_day, 'start of month', '+1 month')
    UNION ALL SELECT CASE product WHEN 'oral' THEN 'oral-return-six-months' ELSE 'injectable-return-six-months' END,
                     entity_id, pickup_day, NULL FROM pickup_history
        WHERE prep_status = 'continuing' AND product IN ('oral','injectable') AND product = anchor_product
          AND date(pickup_day, 'start of month') = date(anchor_day, 'start of month', '+6 months')
    UNION ALL SELECT CASE product WHEN 'injectable' THEN 'oral-to-injectable' ELSE 'injectable-to-oral' END,
                     entity_id, pickup_day, NULL FROM pickup_history h
        WHERE prep_status = 'continuing' AND product IN ('oral','injectable') AND previous_product IN ('oral','injectable')
          AND NOT EXISTS (SELECT 1 FROM course_visits boundary
              WHERE boundary.entity_id = h.entity_id AND boundary.course = h.course
                AND boundary.prep_status = 'discontinued_quit')
          AND product <> previous_product AND pickup_day > previous_pickup_day AND pickups_that_day = 1
          AND (SELECT count(*) FROM documented_pickups d
               WHERE d.entity_id = h.entity_id AND d.pickup_day = h.previous_pickup_day) = 1
    UNION ALL SELECT 'ctc-enrollment', entity_id, ctc_day, NULL FROM first_confirmations
    UNION ALL SELECT 'art-initiation', entity_id, art_day, NULL FROM first_confirmations
    UNION ALL SELECT 'prep-stop', entity_id, service_day, NULL FROM stops
    UNION ALL SELECT r.indicator, s.entity_id, s.service_day, NULL FROM stops s JOIN stop_reasons r
        ON instr(s.reasons, ',' || r.reason || ',') > 0
    UNION ALL SELECT 'family-planning', entity_id, service_day, NULL FROM biomedical
        WHERE family_planning_service IN ('pill','injectable','implanon','jadelle','iucd','tube_ligation','traditional','vasectomy')
    UNION ALL SELECT 'hiv-tested', client, service_day, NULL FROM hiv_tests
    UNION ALL SELECT 'hiv-positive', client, service_day, NULL FROM hiv_tests WHERE result = 'positive'
    UNION ALL SELECT 'tb', entity_id, service_day, NULL FROM biomedical WHERE tb_screening IN ('presumptive','not_presumptive')
    UNION ALL SELECT 'female-condoms', entity_id, service_day, CAST(number_of_female_condoms_issued AS INTEGER)
        FROM biomedical WHERE glob('[0-9]*', number_of_female_condoms_issued) AND NOT glob('*[^0-9]*', number_of_female_condoms_issued)
    UNION ALL SELECT 'male-condoms', entity_id, service_day, CAST(number_of_male_condoms_issued AS INTEGER)
        FROM biomedical WHERE glob('[0-9]*', number_of_male_condoms_issued) AND NOT glob('*[^0-9]*', number_of_male_condoms_issued)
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
