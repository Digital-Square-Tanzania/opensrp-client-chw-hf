package org.smartregister.chw.hf.interactor;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;

import org.apache.commons.lang3.StringUtils;
import org.smartregister.chw.hf.utils.MarpVisitStatus;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

final class PrEPOtherServicesCondomPrefill {
    private static final String GIVEN = "condoms_given";
    private static final String TYPES = "type_of_issued_condoms";
    private static final String MALE = "male_condoms";
    private static final String FEMALE = "female_condoms";
    private static final String MALE_COUNT = "number_of_male_condoms_issued";
    private static final String FEMALE_COUNT = "number_of_female_condoms_issued";
    private static final Pattern NUMERIC_COUNT = Pattern.compile("[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+");
    private static final int MAX_COUNT = 999;

    private PrEPOtherServicesCondomPrefill() {
    }

    static Map<String, List<VisitDetail>> project(List<Visit> visits, String clientId, Calendar serviceDay) {
        if (visits == null || StringUtils.isBlank(clientId) || serviceDay == null) {
            return Collections.emptyMap();
        }

        Visit source = null;
        for (Visit visit : visits) {
            if (visit == null) {
                return Collections.emptyMap();
            }
            if (clientId.equals(visit.getBaseEntityId()) && KVP_BIO_MEDICAL_SERVICE_VISIT.equals(visit.getVisitType())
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
                || !KVP_BIO_MEDICAL_SERVICE_VISIT.equals(event.getEventType())
                || !source.getFormSubmissionId().equals(event.getFormSubmissionId()) || event.getObs() == null) {
            return Collections.emptyMap();
        }
        return projectObservations(event.getObs());
    }

    private static Map<String, List<VisitDetail>> projectObservations(List<Obs> observations) {
        List<Object> given = singleValues(observations, GIVEN);
        if (given.size() != 1) {
            return Collections.emptyMap();
        }
        Map<String, List<VisitDetail>> details = new LinkedHashMap<>();
        if ("no".equals(given.get(0))) {
            addDetail(details, GIVEN, given);
            return details;
        }
        if (!"yes".equals(given.get(0))) {
            return Collections.emptyMap();
        }

        List<Object> types = singleValues(observations, TYPES);
        if (types.isEmpty() || types.stream().anyMatch(code -> !MALE.equals(code) && !FEMALE.equals(code))
                || new HashSet<>(types).size() != types.size()) {
            return Collections.emptyMap();
        }

        addDetail(details, GIVEN, given);
        addDetail(details, TYPES, types);
        if (!addSelectedCount(details, observations, types, MALE, MALE_COUNT)
                || !addSelectedCount(details, observations, types, FEMALE, FEMALE_COUNT)) {
            return Collections.emptyMap();
        }
        return details;
    }

    private static boolean addSelectedCount(Map<String, List<VisitDetail>> details, List<Obs> observations,
                                            List<Object> types, String type, String key) {
        if (!types.contains(type)) {
            return true;
        }
        List<Object> counts = singleValues(observations, key);
        if (counts.size() != 1) {
            return false;
        }
        String count = String.valueOf(counts.get(0));
        // Match the MARP edit text's unsigned decimal input and inclusive 0–999 range.
        if (!NUMERIC_COUNT.matcher(count).matches() || Double.parseDouble(count) > MAX_COUNT) {
            return false;
        }
        addDetail(details, key, counts);
        return true;
    }

    private static List<Object> singleValues(List<Obs> observations, String key) {
        List<Object> values = null;
        for (Obs observation : observations) {
            if (observation == null) {
                return Collections.emptyList();
            }
            boolean submissionFieldMatches = key.equals(observation.getFormSubmissionField());
            boolean fieldCodeMatches = key.equals(observation.getFieldCode());
            if (submissionFieldMatches || fieldCodeMatches) {
                if (!submissionFieldMatches || !fieldCodeMatches || values != null
                        || observation.getValues() == null) {
                    return Collections.emptyList();
                }
                values = observation.getValues();
            }
        }
        return values == null ? Collections.emptyList() : values;
    }

    private static void addDetail(Map<String, List<VisitDetail>> details, String key, List<Object> values) {
        // Population only needs the key and coded value. The source's translated text can override that value.
        VisitDetail detail = new VisitDetail();
        detail.setVisitKey(key);
        detail.setDetails(NCUtil.getDetailsValue(detail, values.toString()));
        details.put(key, Collections.singletonList(detail));
    }
}
