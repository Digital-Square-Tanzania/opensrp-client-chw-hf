package org.smartregister.chw.hf.interactor;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT;

import org.apache.commons.lang3.StringUtils;
import org.smartregister.chw.hf.utils.MarpVisitStatus;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class PrEPOtherServicesVmmcPrefill {
    private static final String SOURCE_REFERRALS = "other_services_referrals_provided";
    private static final String DESTINATION_REFERRALS = "services_and_referral";
    private static final String DESTINATION_REFERRAL_OTHER = "services_and_referral_other";

    private PrEPOtherServicesVmmcPrefill() {
    }

    static Map<String, List<VisitDetail>> project(List<Visit> visits, String clientId, Calendar serviceDay) {
        return project(visits, clientId, serviceDay, false);
    }

    static Map<String, List<VisitDetail>> project(List<Visit> visits, String clientId, Calendar serviceDay,
                                                 boolean singleOnly) {
        if (visits == null || StringUtils.isBlank(clientId) || serviceDay == null) {
            return Collections.emptyMap();
        }

        Visit source = null;
        for (Visit visit : visits) {
            if (visit == null) {
                return Collections.emptyMap();
            }
            if (clientId.equals(visit.getBaseEntityId()) && KVP_OTHER_SERVICE_VISIT.equals(visit.getVisitType())
                    && MarpVisitStatus.isOnDate(visit.getDate(), serviceDay) && !MarpVisitStatus.isDraft(visit)) {
                if (source != null) {
                    return Collections.emptyMap();
                }
                source = visit;
            }
        }
        if (source == null || StringUtils.isBlank(source.getVisitId())
                || StringUtils.isBlank(source.getFormSubmissionId())) {
            return Collections.emptyMap();
        }

        Event event = MarpPepVisitInteractor.readEvent(source);
        if (event == null || !clientId.equals(event.getBaseEntityId())
                || !KVP_OTHER_SERVICE_VISIT.equals(event.getEventType())
                || !source.getFormSubmissionId().equals(event.getFormSubmissionId())
                || event.getObs() == null || !hasVmmcReferral(event.getObs(), singleOnly)) {
            return Collections.emptyMap();
        }

        return otherReferral("VMMC");
    }

    static Map<String, List<VisitDetail>> otherReferral(String caption) {
        Map<String, List<VisitDetail>> details = new LinkedHashMap<>();
        details.put(DESTINATION_REFERRALS, detail(DESTINATION_REFERRALS, "other"));
        details.put(DESTINATION_REFERRAL_OTHER, detail(DESTINATION_REFERRAL_OTHER, caption));
        return details;
    }

    private static boolean hasVmmcReferral(List<Obs> observations, boolean singleOnly) {
        Obs referrals = null;
        for (Obs observation : observations) {
            if (observation == null) {
                return false;
            }
            boolean submissionFieldMatches = SOURCE_REFERRALS.equals(observation.getFormSubmissionField());
            boolean fieldCodeMatches = SOURCE_REFERRALS.equals(observation.getFieldCode());
            if (submissionFieldMatches || fieldCodeMatches) {
                if (!submissionFieldMatches || !fieldCodeMatches || referrals != null) {
                    return false;
                }
                referrals = observation;
            }
        }
        if (referrals == null || referrals.getValues() == null) {
            return false;
        }
        List<Object> values = referrals.getValues();
        return values.contains("vmmc") && (!singleOnly || values.size() == 1);
    }

    private static List<VisitDetail> detail(String key, String value) {
        VisitDetail detail = new VisitDetail();
        detail.setVisitKey(key);
        detail.setDetails(value);
        return Collections.singletonList(detail);
    }
}
