package org.smartregister.chw.hf.utils;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.anc.domain.Visit;
import org.smartregister.chw.anc.domain.VisitDetail;
import org.smartregister.chw.kvp.util.Constants.EVENT_TYPE;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

public final class MarpHealthEducationHistory {
    private static final String TOPICS = "health_education_provided";
    private static final String TOPIC_OTHER = "others_health_education_provided";
    private static final String MODES = "health_education_delivery_modes_";
    private static final String MODE_OTHER = "health_education_delivery_other_";
    private static final List<String> TOPIC_CODES = List.of("sti", "hbv_hcv", "tb", "gbv", "prep", "pep",
            "vmmc", "cacx", "drug_disorder", "hiv_aids", "other", "none");
    private static final List<String> MODE_CODES = List.of("leaflets", "health_care_provider", "television", "other");
    private static final Map<String, String> LEGACY_TOPICS = Map.of("others", "other",
            "drug_use_disorder", "drug_disorder", "hbv_and_hcv", "hbv_hcv", "hiv_and_aids_couple", "hiv_aids");

    private MarpHealthEducationHistory() {
    }

    public static List<String> selectedTopicLines(Visit selected, ResourceBundle captions) {
        Map<String, List<VisitDetail>> snapshot = educationSnapshot(selected);
        return topicLines(snapshot.isEmpty() ? selected.getVisitDetails() : snapshot, captions);
    }

    private static Map<String, List<VisitDetail>> educationSnapshot(Visit visit) {
        if (!EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT.equals(visit.getVisitType())
                || StringUtils.isBlank(visit.getJson()) || StringUtils.isBlank(visit.getFormSubmissionId())
                || StringUtils.isBlank(visit.getBaseEntityId())) {
            return Collections.emptyMap();
        }
        try {
            JSONObject event = new JSONObject(visit.getJson());
            if (!visit.getBaseEntityId().equals(event.optString("baseEntityId"))
                    || !visit.getFormSubmissionId().equals(event.optString("formSubmissionId"))
                    || !visit.getVisitType().equals(event.optString("eventType"))) {
                return Collections.emptyMap();
            }
            Map<String, List<VisitDetail>> education = new HashMap<>();
            JSONArray observations = event.optJSONArray("obs");
            for (int i = 0; observations != null && i < observations.length(); i++) {
                JSONObject observation = observations.optJSONObject(i);
                if (observation == null) {
                    continue;
                }
                String key = observation.optString("fieldCode");
                if (TOPICS.equals(key) || TOPIC_OTHER.equals(key) || key.startsWith(MODES) || key.startsWith(MODE_OTHER)) {
                    VisitDetail detail = new VisitDetail();
                    detail.setJsonDetails(observation.toString());
                    education.computeIfAbsent(key, unused -> new ArrayList<>()).add(detail);
                }
            }
            // Keep the event's topic and mode answers together when present. Older rows can carry
            // education details without an equivalent event snapshot.
            return education;
        } catch (JSONException e) {
            return Collections.emptyMap();
        }
    }

    public static List<String> topicLines(Map<String, List<VisitDetail>> details, ResourceBundle captions) {
        if (details == null) {
            return Collections.emptyList();
        }
        ResourceBundle english = ResourceBundle.getBundle("kvp_health_education", Locale.ROOT);
        ResourceBundle swahili = ResourceBundle.getBundle("kvp_health_education", new Locale("sw"));
        List<String> lines = new ArrayList<>();
        for (String topic : selection(details.get(TOPICS), TOPIC_CODES, "education_", english, swahili, LEGACY_TOPICS)) {
            if ("none".equals(topic)) {
                continue;
            }
            String topicLabel = label(topic, "education_", details.get(TOPIC_OTHER), captions);
            List<String> modes = new ArrayList<>();
            for (String mode : selection(details.get(MODES + topic), MODE_CODES, "education_delivery_",
                    english, swahili, Collections.emptyMap())) {
                modes.add(label(mode, "education_delivery_", details.get(MODE_OTHER + topic), captions));
            }
            if (modes.isEmpty()) {
                // Visits saved before per-topic delivery was recorded still have their topics.
                lines.add(topicLabel);
            } else {
                lines.add(topicLabel + " — " + captions.getString("education_history_delivery")
                        + ": " + String.join(", ", modes));
            }
        }
        return lines;
    }

    private static LinkedHashSet<String> selection(List<VisitDetail> details, List<String> codes, String prefix,
                                                    ResourceBundle english, ResourceBundle swahili,
                                                    Map<String, String> aliases) {
        LinkedHashSet<String> selected = new LinkedHashSet<>();
        for (String value : MarpVisitHistory.recordedAnswers(details, true)) {
            String normalized = MarpVisitHistory.code(value);
            if ("false".equals(normalized) || "true".equals(normalized)) {
                continue;
            }
            String key = aliases.getOrDefault(normalized, normalized);
            String resolved = value;
            for (String known : codes) {
                if (known.equals(key) || matches(normalized, english.getString(prefix + known))
                        || matches(normalized, swahili.getString(prefix + known))) {
                    resolved = known;
                    break;
                }
            }
            selected.add(resolved);
        }
        return selected;
    }

    private static boolean matches(String normalized, String caption) {
        return normalized.equals(MarpVisitHistory.code(caption));
    }

    private static String label(String code, String prefix, List<VisitDetail> otherDetails, ResourceBundle captions) {
        if ("other".equals(code)) {
            List<String> other = MarpVisitHistory.recordedAnswers(otherDetails, false);
            if (!other.isEmpty()) {
                return other.get(0);
            }
        }
        String key = prefix + code;
        return captions.containsKey(key) ? captions.getString(key) : code;
    }
}
