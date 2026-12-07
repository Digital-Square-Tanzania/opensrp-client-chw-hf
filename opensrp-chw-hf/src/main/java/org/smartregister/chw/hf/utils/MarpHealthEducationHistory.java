package org.smartregister.chw.hf.utils;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.anc.domain.VisitDetail;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;

public final class MarpHealthEducationHistory {
    private MarpHealthEducationHistory() {
    }

    public static List<String> topicLines(Map<String, List<VisitDetail>> details, ResourceBundle captions) {
        if (details == null) {
            return Collections.emptyList();
        }
        List<String> lines = new ArrayList<>();
        for (String topic : new LinkedHashSet<>(answers(details.get("health_education_provided"), true))) {
            if ("none".equals(topic)) {
                continue;
            }
            String topicLabel = caption(topic, "education_", details.get("others_health_education_provided"), captions);
            List<String> modes = new ArrayList<>();
            for (String mode : new LinkedHashSet<>(answers(details.get("health_education_delivery_modes_" + topic), true))) {
                modes.add(caption(mode, "education_delivery_", details.get("health_education_delivery_other_" + topic), captions));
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

    private static String caption(String code, String prefix, List<VisitDetail> otherDetails, ResourceBundle captions) {
        if ("other".equals(code)) {
            List<String> other = answers(otherDetails, false);
            if (!other.isEmpty()) {
                return other.get(0);
            }
        }
        String key = prefix + code;
        return captions.containsKey(key) ? captions.getString(key) : code;
    }

    private static List<String> answers(List<VisitDetail> details, boolean coded) {
        if (details == null) {
            return Collections.emptyList();
        }
        List<String> answers = new ArrayList<>();
        for (VisitDetail detail : details) {
            JSONArray values = savedValues(detail);
            if (values != null) {
                for (int i = 0; i < values.length(); i++) {
                    Object value = values.opt(i);
                    if (value instanceof String && StringUtils.isNotBlank((String) value)) {
                        answers.add(((String) value).trim());
                    }
                }
            } else if (StringUtils.isNotBlank(detail.getDetails())) {
                // Older visit rows can have only flattened values. Only coded answers are comma-separated.
                if (coded) {
                    for (String value : detail.getDetails().split(",")) {
                        if (StringUtils.isNotBlank(value)) {
                            answers.add(value.trim());
                        }
                    }
                } else {
                    answers.add(detail.getDetails().trim());
                }
            }
        }
        return answers;
    }

    private static JSONArray savedValues(VisitDetail detail) {
        if (StringUtils.isBlank(detail.getJsonDetails())) {
            return null;
        }
        try {
            return new JSONObject(detail.getJsonDetails()).optJSONArray("values");
        } catch (JSONException e) {
            return null;
        }
    }
}
