package org.smartregister.chw.hf.interactor;

import static org.smartregister.chw.hf.interactor.PrEPOtherServicesMentalHealthPrefill.DESTINATION_SERVICES;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONObject;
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

final class PrEPOtherServicesTypedOtherPrefill {
    private static final String SOURCE_SERVICES = "other_services_provided";
    private static final String SOURCE_TEXT = "others_services_provided";
    private static final String DESTINATION_TEXT = "services_and_referrals";
    private static final String OTHER = "other";

    private PrEPOtherServicesTypedOtherPrefill() {
    }

    // Call with the prepared form after the existing saved-card and completed-day checks.
    static Map<String, List<VisitDetail>> project(JSONObject prepared, List<Visit> visits,
                                                 String clientId, Calendar serviceDay) {
        if (!hasUnansweredOtherService(prepared)) {
            return Collections.emptyMap();
        }
        Visit source = findSubmittedVisit(visits, clientId, serviceDay);
        if (source == null) {
            return Collections.emptyMap();
        }
        Event event = MarpPepVisitInteractor.readEvent(source);
        if (event == null || !clientId.equals(event.getBaseEntityId())
                || !KVP_OTHER_SERVICE_VISIT.equals(event.getEventType())
                || !source.getFormSubmissionId().equals(event.getFormSubmissionId())) {
            return Collections.emptyMap();
        }

        if (!OTHER.equals(singleSavedValue(event.getObs(), SOURCE_SERVICES))) {
            return Collections.emptyMap();
        }
        String text = singleSavedValue(event.getObs(), SOURCE_TEXT);
        if (StringUtils.isBlank(text)) {
            return Collections.emptyMap();
        }
        Map<String, List<VisitDetail>> suggestions = new LinkedHashMap<>();
        suggestions.put(DESTINATION_SERVICES, detail(DESTINATION_SERVICES, OTHER));
        suggestions.put(DESTINATION_TEXT, detail(DESTINATION_TEXT, text));
        return suggestions;
    }

    private static Visit findSubmittedVisit(List<Visit> visits, String clientId, Calendar serviceDay) {
        if (visits == null || StringUtils.isBlank(clientId) || serviceDay == null) {
            return null;
        }
        Visit source = null;
        for (Visit visit : visits) {
            if (visit == null) {
                return null;
            }
            if (clientId.equals(visit.getBaseEntityId()) && KVP_OTHER_SERVICE_VISIT.equals(visit.getVisitType())
                    && MarpVisitStatus.isOnDate(visit.getDate(), serviceDay) && !MarpVisitStatus.isDraft(visit)) {
                if (source != null) {
                    return null;
                }
                source = visit;
            }
        }
        return source != null && StringUtils.isNotBlank(source.getVisitId())
                && StringUtils.isNotBlank(source.getFormSubmissionId()) ? source : null;
    }

    private static String singleSavedValue(List<Obs> observations, String key) {
        if (observations == null) {
            return null;
        }
        String value = null;
        for (Obs observation : observations) {
            if (observation == null) {
                return null;
            }
            boolean matchesSubmissionField = key.equals(observation.getFormSubmissionField());
            boolean matchesFieldCode = key.equals(observation.getFieldCode());
            if (!matchesSubmissionField && !matchesFieldCode) {
                continue;
            }
            List<Object> values = observation.getValues();
            if (value != null || !matchesSubmissionField || !matchesFieldCode || values == null
                    || values.size() != 1 || !(values.get(0) instanceof String)) {
                return null;
            }
            value = (String) values.get(0);
        }
        return value;
    }

    private static boolean hasUnansweredOtherService(JSONObject form) {
        if (form == null || form.optInt("count") != 1) {
            return false;
        }
        JSONObject step = form.optJSONObject("step1");
        JSONArray fields = step == null ? null : step.optJSONArray("fields");
        JSONObject services = uniqueByKey(fields, DESTINATION_SERVICES);
        JSONObject text = uniqueByKey(fields, DESTINATION_TEXT);
        // An explicit value can represent an edit or a deliberate clear.
        if (!isEditable(services, DESTINATION_SERVICES) || !"check_box".equals(services.optString("type"))
                || services.has("value") || !isEditable(text, DESTINATION_TEXT)
                || !"edit_text".equals(text.optString("type")) || text.has("value") || !isRelevantToOther(text)) {
            return false;
        }
        JSONArray options = services.optJSONArray("options");
        JSONObject other = uniqueByKey(options, OTHER);
        if (!isEditable(other, OTHER)) {
            return false;
        }
        for (int i = 0; i < options.length(); i++) {
            JSONObject option = options.optJSONObject(i);
            if (StringUtils.isBlank(option.optString("key")) || option.optBoolean("value")) {
                return false;
            }
        }
        return true;
    }

    private static boolean isEditable(JSONObject item, String key) {
        return item != null && key.equals(item.optString("openmrs_entity_id"))
                && !item.optBoolean("read_only") && item.optBoolean("editable", true);
    }

    private static boolean isRelevantToOther(JSONObject text) {
        JSONObject relevance = text.optJSONObject("relevance");
        JSONObject condition = relevance == null || relevance.length() != 1
                ? null : relevance.optJSONObject("step1:" + DESTINATION_SERVICES);
        JSONArray rules = condition == null ? null : condition.optJSONArray("ex-checkbox");
        JSONObject rule = rules == null || rules.length() != 1 ? null : rules.optJSONObject(0);
        JSONArray choices = rule == null ? null : rule.optJSONArray("or");
        return choices != null && choices.length() == 1 && OTHER.equals(choices.optString(0));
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

    private static List<VisitDetail> detail(String key, String value) {
        VisitDetail detail = new VisitDetail();
        detail.setVisitKey(key);
        detail.setDetails(value);
        return Collections.singletonList(detail);
    }
}
