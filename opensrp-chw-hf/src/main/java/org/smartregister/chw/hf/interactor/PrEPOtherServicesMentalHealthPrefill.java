package org.smartregister.chw.hf.interactor;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.chw.hf.utils.MarpVisitStatus;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Map;

final class PrEPOtherServicesMentalHealthPrefill {
    private static final String SOURCE_SERVICES = "other_services_provided";
    static final String DESTINATION_SERVICES = "services";
    private static final String MENTAL_HEALTH = "mental_health";
    private static final String RCH = "rch";
    private static final String NONE = "none";

    private PrEPOtherServicesMentalHealthPrefill() {
    }

    static Map<String, List<VisitDetail>> project(List<Visit> visits, String clientId, Calendar serviceDay) {
        return project(visits, clientId, serviceDay, Collections.singletonList(MENTAL_HEALTH));
    }

    // Call after the saved-card and completed-day checks with the registration-filtered form.
    static Map<String, List<VisitDetail>> project(JSONObject prepared, List<Visit> visits,
                                                 String clientId, Calendar serviceDay) {
        JSONArray options = unansweredServiceOptions(prepared);
        List<String> available = new ArrayList<>();
        if (hasEditableOption(options, MENTAL_HEALTH)) {
            available.add(MENTAL_HEALTH);
        }
        if (hasEditableOption(options, RCH)) {
            available.add(RCH);
        }
        if (hasEditableOption(options, NONE)) {
            available.add(NONE);
        }
        return project(visits, clientId, serviceDay, available);
    }

    private static Map<String, List<VisitDetail>> project(List<Visit> visits, String clientId, Calendar serviceDay,
                                                          List<String> available) {
        if (available.isEmpty() || visits == null || StringUtils.isBlank(clientId) || serviceDay == null) {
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
                || !source.getFormSubmissionId().equals(event.getFormSubmissionId()) || event.getObs() == null) {
            return Collections.emptyMap();
        }

        List<Object> savedValues = exactServiceValues(event.getObs());
        if (savedValues.contains(NONE) && !Collections.singletonList(NONE).equals(savedValues)) {
            return Collections.emptyMap();
        }
        List<String> codes = new ArrayList<>(available);
        codes.retainAll(savedValues);
        if (codes.isEmpty()) {
            return Collections.emptyMap();
        }
        VisitDetail detail = new VisitDetail();
        detail.setVisitKey(DESTINATION_SERVICES);
        detail.setDetails(StringUtils.join(codes, ","));
        return Collections.singletonMap(DESTINATION_SERVICES, Collections.singletonList(detail));
    }

    private static List<Object> exactServiceValues(List<Obs> observations) {
        Obs services = null;
        for (Obs observation : observations) {
            if (observation == null) {
                return Collections.emptyList();
            }
            boolean submissionFieldMatches = SOURCE_SERVICES.equals(observation.getFormSubmissionField());
            boolean fieldCodeMatches = SOURCE_SERVICES.equals(observation.getFieldCode());
            if (submissionFieldMatches || fieldCodeMatches) {
                if (!submissionFieldMatches || !fieldCodeMatches || services != null) {
                    return Collections.emptyList();
                }
                services = observation;
            }
        }
        return services == null || services.getValues() == null ? Collections.emptyList() : services.getValues();
    }

    // The caller resolves the exact visit and passes saved card presence, including blank answers.
    static boolean canSuggest(JSONObject prepared, boolean cardAlreadySaved) {
        return !cardAlreadySaved && hasEditableOption(unansweredServiceOptions(prepared), MENTAL_HEALTH);
    }

    private static JSONArray unansweredServiceOptions(JSONObject prepared) {
        if (prepared.optInt("count") != 1) {
            return null;
        }
        JSONObject step = prepared.optJSONObject("step1");
        JSONObject field = uniqueByKey(step == null ? null : step.optJSONArray("fields"), DESTINATION_SERVICES);
        if (field == null || !"check_box".equals(field.optString("type"))
                || !DESTINATION_SERVICES.equals(field.optString("openmrs_entity_id"))
                || field.optBoolean("read_only") || !field.optBoolean("editable", true)) {
            return null;
        }
        Object value = field.opt("value");
        if (!field.isNull("value") && !"".equals(value)
                && !(value instanceof JSONArray && ((JSONArray) value).length() == 0)) {
            return null;
        }
        JSONArray options = field.optJSONArray("options");
        for (int i = 0; options != null && i < options.length(); i++) {
            JSONObject option = options.optJSONObject(i);
            if (option == null || StringUtils.isBlank(option.optString("key")) || option.optBoolean("value")) {
                return null;
            }
        }
        return options;
    }

    private static boolean hasEditableOption(JSONArray options, String code) {
        JSONObject option = uniqueByKey(options, code);
        return option != null && code.equals(option.optString("openmrs_entity_id"))
                && !option.optBoolean("read_only") && option.optBoolean("editable", true);
    }

    private static JSONObject uniqueByKey(JSONArray items, String key) {
        JSONObject match = null;
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) {
                return null;
            }
            if (key.equals(item.optString("key"))) {
                if (match != null) {
                    return null;
                }
                match = item;
            }
        }
        return match;
    }
}
