package org.smartregister.chw.hf.interactor;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.utils.MarpVisitStatus;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class PrEPOtherServicesIecPrefill {
    private static final String TOPICS = "health_education_provided";
    private static final String DELIVERY_MODES = "health_education_delivery_modes_";
    private static final String DELIVERY_OTHER = "health_education_delivery_other_";
    private static final String OTHER = "other";
    private static final String CHANNELS = "prep_iec_communication_channels";
    private static final String OTHER_TEXT = "prep_iec_communication_channel_other";
    private static final String PREFILL_NOTICE = "prep_condom_prefill_notice";
    // The order in kvp_health_education.json, independent of saved selection order.
    private static final List<String> TOPIC_CODES = Arrays.asList("sti", "hbv_hcv", "tb", "gbv", "prep", "pep",
            "vmmc", "cacx", "drug_disorder", "hiv_aids", OTHER);
    private static final List<String> CHANNEL_CODES = Arrays.asList("leaflets", "health_care_provider", "television", OTHER);
    private static final Result EMPTY = new Result(Collections.emptySet(), Collections.emptyMap());

    private PrEPOtherServicesIecPrefill() {
    }

    static JSONObject withSuggestion(JSONObject prepared, Result result) throws JSONException {
        if (result.channelCodes.isEmpty() || prepared.optInt("count") != 1) {
            return prepared;
        }

        JSONObject copy = new JSONObject(prepared.toString());
        JSONObject step = copy.getJSONObject("step1");
        JSONArray fields = step.getJSONArray("fields");
        JSONObject channels = blankField(fields, CHANNELS, "check_box");
        JSONObject otherText = blankField(fields, OTHER_TEXT, "edit_text");
        if (channels == null || otherText == null) {
            return prepared;
        }

        JSONArray options = channels.getJSONArray("options");
        Set<String> optionCodes = new HashSet<>();
        JSONArray selection = new JSONArray();
        for (int i = 0; i < options.length(); i++) {
            JSONObject option = options.getJSONObject(i);
            String code = option.getString("key");
            if (!CHANNEL_CODES.contains(code) || !code.equals(option.optString("openmrs_entity_id"))
                    || !optionCodes.add(code) || option.optBoolean("value")) {
                return prepared;
            }
            if (result.channelCodes.contains(code)) {
                option.put("value", true);
                selection.put(code);
            }
        }
        if (optionCodes.size() != CHANNEL_CODES.size()) {
            return prepared;
        }

        channels.put("value", selection);
        if (!result.otherTextByTopic.isEmpty()) {
            otherText.put("value", String.join("\n", result.otherTextByTopic.values()));
        }
        // If another suggestion already displayed the notice, there is no template left to insert.
        JSONObject notice = copy.optJSONObject(PREFILL_NOTICE);
        if (notice != null) {
            copy.remove(PREFILL_NOTICE);
            JSONArray withNotice = new JSONArray().put(notice);
            for (int i = 0; i < fields.length(); i++) {
                withNotice.put(fields.getJSONObject(i));
            }
            step.put("fields", withNotice);
        }
        return copy;
    }

    private static JSONObject blankField(JSONArray fields, String key, String type) throws JSONException {
        JSONObject match = null;
        for (int i = 0; i < fields.length(); i++) {
            JSONObject field = fields.getJSONObject(i);
            if (!key.equals(field.optString("key"))) {
                continue;
            }
            Object value = field.opt("value");
            boolean blank = field.isNull("value") || (value instanceof String && ((String) value).isEmpty())
                    || (value instanceof JSONArray && ((JSONArray) value).length() == 0);
            if (match != null || !blank || !type.equals(field.optString("type"))
                    || !key.equals(field.optString("openmrs_entity_id"))
                    || field.optBoolean("read_only") || !field.optBoolean("editable", true)) {
                return null;
            }
            match = field;
        }
        return match;
    }

    static Result project(List<Visit> visits, String clientId, Calendar serviceDay) {
        if (visits == null || StringUtils.isBlank(clientId) || serviceDay == null) {
            return EMPTY;
        }

        Visit source = null;
        for (Visit visit : visits) {
            if (visit == null) {
                return EMPTY;
            }
            if (clientId.equals(visit.getBaseEntityId()) && KVP_BEHAVIORAL_SERVICE_VISIT.equals(visit.getVisitType())
                    && MarpVisitStatus.isOnDate(visit.getDate(), serviceDay) && !MarpVisitStatus.isDraft(visit)) {
                if (source != null) {
                    return EMPTY;
                }
                source = visit;
            }
        }
        if (source == null || StringUtils.isBlank(source.getVisitId())
                || StringUtils.isBlank(source.getFormSubmissionId())) {
            return EMPTY;
        }

        Event event = MarpPepVisitInteractor.readEvent(source);
        if (event == null || !clientId.equals(event.getBaseEntityId())
                || !KVP_BEHAVIORAL_SERVICE_VISIT.equals(event.getEventType())
                || !source.getFormSubmissionId().equals(event.getFormSubmissionId()) || event.getObs() == null) {
            return EMPTY;
        }
        return projectObservations(event.getObs());
    }

    private static Result projectObservations(List<Obs> observations) {
        List<Object> topics = singleValues(observations, TOPICS);
        if (topics.isEmpty() || topics.contains("none")) {
            return EMPTY;
        }

        Set<String> channels = new HashSet<>();
        Map<String, String> otherTextByTopic = new LinkedHashMap<>();
        for (String topic : TOPIC_CODES) {
            if (!topics.contains(topic)) {
                continue;
            }
            List<Object> modes = singleValues(observations, DELIVERY_MODES + topic);
            for (String channel : CHANNEL_CODES) {
                if (modes.contains(channel)) {
                    channels.add(channel);
                }
            }
            if (modes.contains(OTHER)) {
                List<Object> values = singleValues(observations, DELIVERY_OTHER + topic);
                Object value = values.size() == 1 ? values.get(0) : null;
                if (value instanceof String && StringUtils.isNotBlank((String) value)) {
                    otherTextByTopic.put(topic, (String) value);
                }
            }
        }
        return new Result(channels, otherTextByTopic);
    }

    private static List<Object> singleValues(List<Obs> observations, String key) {
        List<Object> values = null;
        for (Obs observation : observations) {
            if (observation == null) {
                return Collections.emptyList();
            }
            // The writer uses both keys. The loader and saved-card readers index different keys.
            boolean submissionFieldMatches = key.equals(observation.getFormSubmissionField());
            boolean fieldCodeMatches = key.equals(observation.getFieldCode());
            if (submissionFieldMatches || fieldCodeMatches) {
                if (!submissionFieldMatches || !fieldCodeMatches || values != null || observation.getValues() == null) {
                    return Collections.emptyList();
                }
                values = observation.getValues();
            }
        }
        return values == null ? Collections.emptyList() : values;
    }

    static final class Result {
        private final Set<String> channelCodes;
        private final Map<String, String> otherTextByTopic;

        private Result(Set<String> channelCodes, Map<String, String> otherTextByTopic) {
            this.channelCodes = Collections.unmodifiableSet(channelCodes);
            this.otherTextByTopic = Collections.unmodifiableMap(otherTextByTopic);
        }

        Set<String> getChannelCodes() {
            return channelCodes;
        }

        Map<String, String> getOtherTextByTopic() {
            return otherTextByTopic;
        }
    }
}
