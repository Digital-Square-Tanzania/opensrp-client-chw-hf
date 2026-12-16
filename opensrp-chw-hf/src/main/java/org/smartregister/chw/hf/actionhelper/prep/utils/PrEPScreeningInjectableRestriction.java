package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.KNOWN_KIDNEY_DISEASE;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import com.google.gson.Gson;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningActionHelper;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineRestrictionEvidence;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineRestrictionEvidence.Finding;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PrEPScreeningInjectableRestriction {
    private static final Gson GSON = new Gson();
    private static final String VISIT_TYPE = "visit_type";
    private static final String TRANSFER_IN = "transfer_in";
    private static final String RETURN = "returning_client";
    private static final String ELIGIBILITY = "should_initiate";
    private static final String TRANSFER_OPTIONAL_HIV = "prep_transfer_optional_hiv";
    private static final String FOLLOW_UP_HIV_DECISION = "prep_follow_up_hiv_decision";
    private static final String TESTING = PrEPScreeningHivHistory.TESTING;
    private static final String RESULT = PrEPScreeningHivHistory.RESULT;

    public enum Reason {
        LOW_CLEARANCE(null),
        VALID_CLEARANCE(null),
        KIDNEY_DISEASE(null),
        DIABETES_WITHOUT_QUALIFYING_CLEARANCE(null),
        DIABETES_TREATMENT("diabetes_treatment", "discontinued", "referred"),
        HYPERTENSION_TREATMENT("hypertension_treatment", "discontinued", "referred"),
        NEPHROTOXIC_MEDICINE("nephrotoxic_drugs", "yes");

        private final String field;
        private final List<String> codes;

        Reason(String field, String... codes) {
            this.field = field;
            this.codes = Arrays.asList(codes);
        }

        public boolean matches(String answer) {
            return answer != null && codes.contains(answer);
        }
    }

    private PrEPScreeningInjectableRestriction() {
    }

    /** Reads positive reasons from an already selected ordinary draft. Empty means no verified positive here. */
    public static Set<Reason> verifiedReasons(VisitRepository repository, Visit draft,
                                              Map<String, List<VisitDetail>> details, String clientId,
                                              String visitId, String submissionId, LocalDate clinicDay) {
        return verifiedReasons(repository, draft, details, clientId, visitId, submissionId, clinicDay, clinicDay);
    }

    /** Uses the verified service day to bound saved evidence, keeping renal cadence on the live clinic day. */
    public static Set<Reason> verifiedReasons(VisitRepository repository, Visit draft,
                                              Map<String, List<VisitDetail>> details, String clientId,
                                              String visitId, String submissionId, LocalDate serviceDay,
                                              LocalDate clinicDay) {
        Set<Reason> reasons = EnumSet.noneOf(Reason.class);
        if (draft == null || !Boolean.FALSE.equals(draft.getProcessed()) || clinicDay == null
                || serviceDay == null || serviceDay.isAfter(clinicDay)
                || StringUtils.isAnyBlank(clientId, visitId, submissionId)
                || !clientId.equals(draft.getBaseEntityId()) || !visitId.equals(draft.getVisitId())
                || !submissionId.equals(draft.getFormSubmissionId()) || !PrEP_FOLLOWUP_VISIT.equals(draft.getVisitType())) {
            return reasons;
        }

        Event event;
        LocalDate screeningDay;
        LocalDate renalServiceDay;
        try {
            event = PrEPInitialScreeningReasons.selectedEvent(draft);
            if (event == null || event.getObs() == null || !PrEPInitialScreeningReasons.matchesStagedEvent(draft)) {
                return reasons;
            }
            if (PrEPInitialScreeningReasons.draftHasEligibleScreening(draft, details)) {
                // Keep the established first-Screening lookup on the live or original day.
                screeningDay = sameDayDetail(details, PrEPScreeningWeightCriterion.FIELD, draft, clinicDay)
                        ? clinicDay : serviceDay;
                renalServiceDay = screeningDay;
            } else {
                screeningDay = acceptedFollowUpDay(draft, details, event, serviceDay, clinicDay);
                renalServiceDay = serviceDay;
            }
            if (screeningDay == null || !sameDayDetail(details, PrEPScreeningWeightCriterion.FIELD, draft, screeningDay)) {
                return reasons;
            }
        } catch (RuntimeException invalidSnapshot) {
            return reasons;
        }
        boolean serumScreening = PrEPCreatinineRestrictionEvidence.isSerumKidneyAnswer(
                verifiedCurrentAnswer(draft, details, event, screeningDay, KNOWN_KIDNEY_DISEASE));
        for (Reason reason : Reason.values()) {
            if (reason.field == null || (reason == Reason.NEPHROTOXIC_MEDICINE && serumScreening)) {
                continue;
            }
            String answer = singleCodedAnswer(event, reason.field);
            if (reason.matches(answer) && sameDayDetail(details, reason.field, draft, screeningDay)
                    && linkedAnswer(details.get(reason.field).get(0), reason.field, answer)
                    && (reason != Reason.HYPERTENSION_TREATMENT || hasApplicableHypertension(draft, details, event, screeningDay))) {
                reasons.add(reason);
            }
        }
        if (repository != null) {
            PrEPCreatinineRestrictionEvidence.Evidence renal =
                    PrEPCreatinineRestrictionEvidence.evaluate(
                            repository, draft, event, details, renalServiceDay, screeningDay, clinicDay);
            if (renal.numericKidneyEvidence != null && renal.numericKidneyEvidence.low()) {
                reasons.add(Reason.LOW_CLEARANCE);
            } else if (renal.kidneyDiseaseOrLowClearance == Finding.PRESENT) {
                reasons.add(Reason.KIDNEY_DISEASE);
            }
            if ((reasons.contains(Reason.DIABETES_TREATMENT) || reasons.contains(Reason.HYPERTENSION_TREATMENT))
                    && PrEPCreatinineRestrictionEvidence.hasRecentClearance(renal, repository, draft, clinicDay,
                            reasons.contains(Reason.DIABETES_TREATMENT))) {
                reasons.add(Reason.VALID_CLEARANCE);
            }
            if (renal.diabetesWithoutQualifyingClearance == Finding.PRESENT) {
                reasons.add(Reason.DIABETES_WITHOUT_QUALIFYING_CLEARANCE);
            }
        }
        return reasons;
    }

    private static boolean hasApplicableHypertension(Visit draft, Map<String, List<VisitDetail>> details,
                                                     Event event, LocalDate day) {
        String statusField = PrEPScreeningHypertension.STATUS;
        if (!hasObservation(event, statusField) && !details.containsKey(statusField)) {
            // Older accepted drafts may contain just the canonical treatment code.
            return true;
        }
        String status = verifiedCurrentAnswer(draft, details, event, day, statusField);
        return PrEPScreeningHypertension.treatmentBranch(status,
                verifiedCurrentAnswer(draft, details, event, day, PrEPScreeningHypertension.SYSTOLIC),
                verifiedCurrentAnswer(draft, details, event, day, PrEPScreeningHypertension.DIASTOLIC)) != null;
    }

    private static String verifiedCurrentAnswer(Visit draft, Map<String, List<VisitDetail>> details,
                                                Event event, LocalDate day, String field) {
        String answer = singleCodedAnswer(event, field);
        return linkedDetail(draft, details, event, field, answer, day) == null ? null : answer;
    }

    /**
     * Records the application's optional HIV decision on the Screening detail, not in the synced event.
     * The Visit Type detail ID survives unrelated saves, but changes when the Visit Type card is saved.
     */
    public static void recordFollowUpHivEvidence(Visit replacement, Event screening, JSONObject prepared,
                                                  LocalDate clinicDay) {
        recordFollowUpHivEvidence(replacement, screening, prepared, clinicDay, clinicDay);
    }

    public static void recordFollowUpHivEvidence(Visit replacement, Event screening, JSONObject prepared,
                                                  LocalDate serviceDay, LocalDate clinicDay) {
        JSONObject global = prepared.optJSONObject("global");
        if (global == null || !Boolean.FALSE.equals(global.opt("prep_hiv_first_test_required"))
                || "required".equals(global.optString("prep_hiv_follow_up_timing"))) {
            return;
        }
        Map<String, List<VisitDetail>> details = replacement.getVisitDetails();
        Event event = PrEPInitialScreeningReasons.selectedEvent(replacement);
        String visitType = singleCodedAnswer(event, VISIT_TYPE);
        if (!isFollowUpType(visitType)) {
            return;
        }

        VisitDetail type = linkedVisitType(replacement, details, event, visitType, serviceDay, clinicDay);
        VisitDetail eligibility = linkedDetail(replacement, details, event, ELIGIBILITY, "yes", clinicDay);
        if (type == null || eligibility == null || !"yes".equals(singleCodedAnswer(screening, ELIGIBILITY))
                || eligibility.getCreatedAt().before(type.getUpdatedAt())) {
            return;
        }
        String testing = singleCodedAnswer(screening, TESTING);
        boolean optionalUnanswered = RETURN.equals(visitType)
                && "optional".equals(global.optString("prep_hiv_follow_up_timing"))
                && unrecordedHivTesting(screening) && unrecordedHivTesting(event)
                && !details.containsKey(TESTING) && !details.containsKey(RESULT);
        boolean noResultSelected = optionalWithoutResult(screening, testing)
                && linkedDetail(replacement, details, event, TESTING, testing, clinicDay) != null
                && !hasObservation(event, RESULT) && !details.containsKey(RESULT);
        if (optionalUnanswered || noResultSelected) {
            eligibility.setPreProcessedType(FOLLOW_UP_HIV_DECISION);
            eligibility.setPreProcessedJson(hivDecision(type, testing));
        }
    }

    public static void enforceHivEligibility(Event screening, JSONObject prepared) {
        JSONObject global = prepared.optJSONObject("global");
        if (global == null || !global.optBoolean("prep_part18_ordinary_screening")
                || !"yes".equals(singleCodedAnswer(screening, ELIGIBILITY))) {
            return;
        }
        String testing = singleCodedAnswer(screening, TESTING);
        String result = singleCodedAnswer(screening, RESULT);
        boolean needsResult = global.optBoolean("prep_hiv_first_test_required", true)
                || "required".equals(global.optString("prep_hiv_follow_up_timing"));
        if (("tested_received_results".equals(testing) || needsResult || hasObservation(screening, RESULT))
                && !("tested_received_results".equals(testing) && "negative".equals(result))) {
            // KVP uses the persisted eligibility to determine which cards are needed at Process.
            for (Obs answer : screening.getObs()) {
                if (ELIGIBILITY.equals(answer.getFormSubmissionField()) && ELIGIBILITY.equals(answer.getFieldCode())
                        && "concept".equals(answer.getFieldType())) {
                    answer.setValues(Collections.singletonList("no"));
                    return;
                }
            }
        }
    }

    public static boolean isFollowUpType(String visitType) {
        return TRANSFER_IN.equals(visitType) || RETURN.equals(visitType);
    }

    public static boolean hasAcceptedFollowUpScreening(Visit draft, Map<String, List<VisitDetail>> details,
                                                       LocalDate clinicDay) {
        return hasAcceptedFollowUpScreening(draft, details, clinicDay, clinicDay);
    }

    public static boolean hasAcceptedFollowUpScreening(Visit draft, Map<String, List<VisitDetail>> details,
                                                       LocalDate serviceDay, LocalDate clinicDay) {
        if (draft == null || !Boolean.FALSE.equals(draft.getProcessed())
                || serviceDay == null || clinicDay == null || serviceDay.isAfter(clinicDay)
                || !PrEP_FOLLOWUP_VISIT.equals(draft.getVisitType())) {
            return false;
        }
        try {
            return PrEPInitialScreeningReasons.matchesStagedEvent(draft)
                    && acceptedFollowUpDay(draft, details, PrEPInitialScreeningReasons.selectedEvent(draft),
                            serviceDay, clinicDay) != null;
        } catch (RuntimeException invalidSnapshot) {
            return false;
        }
    }

    /** Binds an HIV stop to the saved Returning type and the actual Positive Screening. */
    static String positiveReturningScreening(Visit visit, Map<String, List<VisitDetail>> details,
                                             LocalDate latestDay, boolean staged) {
        if (visit == null || visit.getDate() == null || StringUtils.isNotBlank(visit.getParentVisitID())) {
            return null;
        }
        try {
            Event event = PrEPInitialScreeningReasons.selectedEvent(visit);
            if (event == null || staged && !PrEPInitialScreeningReasons.matchesStagedEvent(visit)) {
                return null;
            }
            LocalDate serviceDay = PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime());
            LocalDate screeningDay = detailDay(details, ELIGIBILITY);
            if (screeningDay == null || screeningDay.isBefore(serviceDay) || screeningDay.isAfter(latestDay)) {
                return null;
            }
            VisitDetail type = linkedVisitType(visit, details, event, RETURN, serviceDay, screeningDay);
            VisitDetail eligibility = linkedDetail(visit, details, event, ELIGIBILITY, "no", screeningDay);
            VisitDetail testing = linkedDetail(visit, details, event, TESTING, "tested_received_results", screeningDay);
            VisitDetail result = linkedDetail(visit, details, event, RESULT, "positive", screeningDay);
            String dateField = PrEPScreeningHivHistory.TEST_DATE;
            String answer = singleCodedAnswer(event, dateField);
            LocalDate testDay = PrEPScreeningHivHistory.parseFormDate(answer);
            List<VisitDetail> dates = details.getOrDefault(dateField, Collections.emptyList());
            if (type == null || eligibility == null || testing == null || result == null
                    || testDay == null || testDay.isAfter(screeningDay) || dates.size() != 1
                    || !sameDayDetail(details, dateField, visit, screeningDay)
                    || !testDay.toString().equals(dates.get(0).getDetails())
                    || !answer.equals(codedAnswer(GSON.fromJson(dates.get(0).getJsonDetails(), Obs.class), dateField))
                    || eligibility.getCreatedAt().before(type.getUpdatedAt())
                    || testing.getCreatedAt().before(type.getUpdatedAt())
                    || result.getCreatedAt().before(type.getUpdatedAt())
                    || dates.get(0).getCreatedAt().before(type.getUpdatedAt())) {
                return null;
            }
            return GSON.toJson(Arrays.asList(type.getVisitDetailsId(), eligibility.getVisitDetailsId(),
                    testing.getVisitDetailsId(), result.getVisitDetailsId(), dates.get(0).getVisitDetailsId(), answer));
        } catch (RuntimeException invalidSnapshot) {
            return null;
        }
    }

    private static LocalDate acceptedFollowUpDay(Visit draft, Map<String, List<VisitDetail>> details, Event event,
                                                  LocalDate serviceDay, LocalDate latestDay) {
        LocalDate screeningDay = detailDay(details, ELIGIBILITY);
        String weight = singleCodedAnswer(event, PrEPScreeningWeightCriterion.FIELD);
        if (screeningDay == null || screeningDay.isBefore(serviceDay) || screeningDay.isAfter(latestDay)
                || !PrEPScreeningWeightCriterion.passes(weight)
                || linkedDetail(draft, details, event, PrEPScreeningWeightCriterion.FIELD, weight, screeningDay) == null) {
            return null;
        }
        return eligibleFollowUp(draft, details, event, serviceDay, screeningDay) ? screeningDay : null;
    }

    private static boolean eligibleFollowUp(Visit draft, Map<String, List<VisitDetail>> details, Event event,
                                            LocalDate serviceDay, LocalDate clinicDay) {
        String visitType = singleCodedAnswer(event, VISIT_TYPE);
        if (!isFollowUpType(visitType) || unsuitableAnswer(draft, details, event, "acute_hiv", "no", clinicDay)) {
            return false;
        }
        VisitDetail type = linkedVisitType(draft, details, event, visitType, serviceDay, clinicDay);
        VisitDetail eligibility = linkedDetail(draft, details, event, ELIGIBILITY, "yes", clinicDay);
        if (type == null || eligibility == null || eligibility.getCreatedAt().before(type.getUpdatedAt())) {
            return false;
        }
        String testing = singleCodedAnswer(event, TESTING);
        if ("tested_received_results".equals(testing)) {
            return linkedDetail(draft, details, event, TESTING, testing, clinicDay) != null
                    && linkedDetail(draft, details, event, RESULT, "negative", clinicDay) != null;
        }

        if (details.containsKey(RESULT) || hasObservation(event, RESULT)) {
            return false;
        }
        boolean savedDecision = FOLLOW_UP_HIV_DECISION.equals(eligibility.getPreProcessedType())
                && hivDecision(type, testing).equals(eligibility.getPreProcessedJson());
        if (testing == null) {
            return RETURN.equals(visitType) && savedDecision
                    && unrecordedHivTesting(event) && !details.containsKey(TESTING);
        }
        boolean priorTransferDecision = TRANSFER_IN.equals(visitType)
                && TRANSFER_OPTIONAL_HIV.equals(eligibility.getPreProcessedType())
                && GSON.toJson(type.getVisitDetailsId()).equals(eligibility.getPreProcessedJson());
        return (savedDecision || priorTransferDecision) && optionalWithoutResult(event, testing)
                && linkedDetail(draft, details, event, TESTING, testing, clinicDay) != null;
    }

    private static boolean unsuitableAnswer(Visit draft, Map<String, List<VisitDetail>> details, Event event,
                                            String field, String allowedAnswer, LocalDate clinicDay) {
        return hasObservation(event, field)
                ? linkedDetail(draft, details, event, field, allowedAnswer, clinicDay) == null
                : details.containsKey(field);
    }

    private static String hivDecision(VisitDetail type, String testing) {
        return GSON.toJson(Arrays.asList(type.getVisitDetailsId(), testing));
    }

    private static boolean unrecordedHivTesting(Event event) {
        return event != null && !hasObservation(event, TESTING) && !hasObservation(event, RESULT);
    }

    private static boolean hasObservation(Event event, String field) {
        return event != null && event.getObs() != null && event.getObs().stream().anyMatch(obs -> obs != null
                && (field.equals(obs.getFormSubmissionField()) || field.equals(obs.getFieldCode())));
    }

    private static boolean optionalWithoutResult(Event event, String testing) {
        return StringUtils.isNotBlank(testing) && !"tested_received_results".equals(testing)
                && PrEPScreeningActionHelper.hivAllowsInitiation(testing, null, false)
                && !hasObservation(event, RESULT);
    }

    private static VisitDetail linkedVisitType(Visit draft, Map<String, List<VisitDetail>> details, Event event,
                                               String answer, LocalDate serviceDay, LocalDate screeningDay) {
        LocalDate typeDay = detailDay(details, VISIT_TYPE);
        return typeDay == null || typeDay.isBefore(serviceDay) || typeDay.isAfter(screeningDay)
                ? null : linkedDetail(draft, details, event, VISIT_TYPE, answer, typeDay);
    }

    private static LocalDate detailDay(Map<String, List<VisitDetail>> details, String field) {
        List<VisitDetail> rows = details == null ? null : details.get(field);
        VisitDetail detail = rows == null || rows.size() != 1 ? null : rows.get(0);
        return detail == null || detail.getCreatedAt() == null ? null
                : PrEPScreeningHivHistory.clinicDay(detail.getCreatedAt().getTime());
    }

    private static VisitDetail linkedDetail(Visit draft, Map<String, List<VisitDetail>> details, Event event,
                                           String field, String answer, LocalDate clinicDay) {
        if (answer == null || !answer.equals(singleCodedAnswer(event, field))
                || !sameDayDetail(details, field, draft, clinicDay)) {
            return null;
        }
        VisitDetail detail = details.get(field).get(0);
        return linkedAnswer(detail, field, answer) ? detail : null;
    }

    /** Detects the two prohibited Initiation choices without matching the allergy checklist. */
    public static boolean hasOralInitiationChoice(Event event) {
        return hasInitiationChoice(event, "prep_preferred_type", "oral_prep") || hasOralDispensingChoice(event);
    }

    public static boolean hasOralDispensingChoice(Event event) {
        return hasInitiationChoice(event, PrEPDispensing.DRUG, "tdf_ftc");
    }

    public static boolean hasInvalidLowClearanceRoute(Event event) {
        String preference = singleCodedAnswer(event, "prep_preferred_type");
        return hasInitiationChoice(event, "prep_preferred_type", "oral_prep") || PrEPDispensing.isDispensing(event)
                && !"len_injection".equals(preference) && !"other".equals(preference);
    }

    private static boolean hasInitiationChoice(Event event, String field, String code) {
        return event != null && event.getObs() != null
                && event.getObs().stream().anyMatch(obs -> hasChoice(obs, field, code));
    }

    private static boolean hasChoice(Obs obs, String field, String code) {
        return obs != null && (field.equals(obs.getFormSubmissionField()) || field.equals(obs.getFieldCode()))
                && obs.getValues() != null && obs.getValues().contains(code);
    }

    private static boolean sameDayDetail(Map<String, List<VisitDetail>> details, String field, Visit draft,
                                         LocalDate clinicDay) {
        List<VisitDetail> rows = details == null ? null : details.get(field);
        VisitDetail row = rows != null && rows.size() == 1 ? rows.get(0) : null;
        return row != null && StringUtils.isNotBlank(row.getVisitDetailsId())
                && draft.getVisitId().equals(row.getVisitId()) && field.equals(row.getVisitKey())
                && (row.getBaseEntityId() == null || draft.getBaseEntityId().equals(row.getBaseEntityId()))
                && sameClinicDay(row.getCreatedAt(), clinicDay) && sameClinicDay(row.getUpdatedAt(), clinicDay)
                && !row.getUpdatedAt().before(row.getCreatedAt());
    }

    private static boolean sameClinicDay(Date date, LocalDate clinicDay) {
        return date != null && clinicDay.equals(PrEPScreeningHivHistory.clinicDay(date.getTime()));
    }

    static String singleCodedAnswer(Event event, String field) {
        if (event == null || event.getObs() == null) {
            return null;
        }
        Obs match = null;
        for (Obs observation : event.getObs()) {
            if (observation != null && (field.equals(observation.getFormSubmissionField())
                    || field.equals(observation.getFieldCode()))) {
                if (match != null) {
                    return null;
                }
                match = observation;
            }
        }
        return codedAnswer(match, field);
    }

    private static boolean linkedAnswer(VisitDetail detail, String field, String answer) {
        if (!answer.equals(detail.getDetails())) {
            return false;
        }
        try {
            return answer.equals(codedAnswer(GSON.fromJson(detail.getJsonDetails(), Obs.class), field));
        } catch (RuntimeException invalidDetail) {
            return false;
        }
    }

    private static String codedAnswer(Obs observation, String field) {
        if (observation == null || !field.equals(observation.getFormSubmissionField())
                || !field.equals(observation.getFieldCode()) || !"concept".equals(observation.getFieldType())) {
            return null;
        }
        List<Object> values = observation.getValues();
        return values != null && values.size() == 1 && values.get(0) instanceof String ? (String) values.get(0) : null;
    }
}
