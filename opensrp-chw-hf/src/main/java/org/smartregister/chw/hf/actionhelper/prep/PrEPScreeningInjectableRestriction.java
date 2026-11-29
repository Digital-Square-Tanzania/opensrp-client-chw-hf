package org.smartregister.chw.hf.actionhelper.prep;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import com.google.gson.Gson;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Arrays;
import java.util.Date;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PrEPScreeningInjectableRestriction {
    private static final Gson GSON = new Gson();

    public enum Reason {
        DIABETES_TREATMENT("diabetes_treatment", "discontinued", "referred"),
        HYPERTENSION_TREATMENT("hypertension_treatment", "discontinued", "referred"),
        NEPHROTOXIC_MEDICINE("nephrotoxic_drugs", "yes");

        private final String field;
        private final List<String> codes;

        Reason(String field, String... codes) {
            this.field = field;
            this.codes = Arrays.asList(codes);
        }
    }

    private PrEPScreeningInjectableRestriction() {
    }

    /** Reads positive reasons from an already selected ordinary draft. Empty means no verified positive here. */
    public static Set<Reason> verifiedReasons(Visit draft, Map<String, List<VisitDetail>> details, String clientId,
                                              String visitId, String submissionId, LocalDate clinicDay) {
        Set<Reason> reasons = EnumSet.noneOf(Reason.class);
        if (draft == null || !Boolean.FALSE.equals(draft.getProcessed()) || clinicDay == null
                || StringUtils.isAnyBlank(clientId, visitId, submissionId)
                || !clientId.equals(draft.getBaseEntityId()) || !visitId.equals(draft.getVisitId())
                || !submissionId.equals(draft.getFormSubmissionId()) || !PrEP_FOLLOWUP_VISIT.equals(draft.getVisitType())
                || !sameDayDetail(details, PrEPScreeningWeightCriterion.FIELD, draft, clinicDay)
                || !PrEPInitialScreeningReasons.draftHasEligibleScreening(draft, details)) {
            return reasons;
        }

        // The strict eligibility reader has already matched the saved and staged event identities and snapshots.
        Event event = GSON.fromJson(draft.getJson(), Event.class);
        for (Reason reason : Reason.values()) {
            String answer = singleCodedAnswer(event, reason.field);
            if (answer != null && reason.codes.contains(answer) && sameDayDetail(details, reason.field, draft, clinicDay)
                    && linkedAnswer(details.get(reason.field).get(0), reason.field, answer)) {
                reasons.add(reason);
            }
        }
        return reasons;
    }

    /** Detects the two prohibited Initiation choices without matching the allergy checklist. */
    public static boolean hasOralInitiationChoice(Event event) {
        if (event == null || event.getObs() == null) {
            return false;
        }
        for (Obs obs : event.getObs()) {
            if (hasChoice(obs, "prep_preferred_type", "oral_prep") || hasChoice(obs, PrEPDispensing.DRUG, "tdf_ftc")) {
                return true;
            }
        }
        return false;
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

    private static String singleCodedAnswer(Event event, String field) {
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
