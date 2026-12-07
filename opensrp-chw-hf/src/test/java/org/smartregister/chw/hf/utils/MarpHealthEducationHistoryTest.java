package org.smartregister.chw.hf.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.smartregister.chw.anc.domain.VisitDetail;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

public class MarpHealthEducationHistoryTest {
    @Test
    public void formatsOnlyTheSelectedVisitsTopicsWithTheirOwnLocalizedModes() throws Exception {
        Map<String, List<VisitDetail>> selected = Map.of(
                "health_education_provided", saved("sti", "tb", "other"),
                "others_health_education_provided", saved("Synthetic topic, with detail"),
                "health_education_delivery_modes_sti", saved("leaflets", "other"),
                "health_education_delivery_other_sti", saved("Group session, STI"),
                "health_education_delivery_modes_tb", saved("television"),
                "health_education_delivery_other_tb", saved("Stale channel"),
                "health_education_delivery_modes_other", saved("health_care_provider"),
                "health_education_delivery_modes_prep", saved("leaflets"));
        Map<String, List<VisitDetail>> otherVisit = Map.of(
                "health_education_provided", saved("sti"),
                "health_education_delivery_modes_sti", saved("television"));

        assertEquals(List.of("STI — Mode of delivery: Television"), topics(otherVisit, Locale.ROOT));
        assertEquals(List.of("STI — Mode of delivery: Leaflets, Group session, STI",
                "TB — Mode of delivery: Television",
                "Synthetic topic, with detail — Mode of delivery: Health-care provider"),
                topics(selected, Locale.ROOT));
        assertEquals(List.of("Magonjwa ya Ngono — Njia ya utoaji: Vipeperushi, Group session, STI",
                "Kifua Kikuu — Njia ya utoaji: Televisheni",
                "Synthetic topic, with detail — Njia ya utoaji: Mtoa huduma za Afya"),
                topics(selected, new Locale("sw")));
    }

    @Test
    public void olderTopicsDisplayWithoutModeAndKeepRecordedFreeText() {
        Map<String, List<VisitDetail>> older = Map.of(
                "health_education_provided", flattened("hbv_hcv, other"),
                "others_health_education_provided", flattened("Synthetic topic, with detail"),
                "iec_sbcc_materials", flattened("3"));

        assertEquals(List.of("HBV & HCV", "Synthetic topic, with detail"), topics(older, Locale.ROOT));
        assertEquals(List.of("Homa ya Ini B&C", "Synthetic topic, with detail"), topics(older, new Locale("sw")));
    }

    @Test
    public void omitsVisitsWithoutSelectedTopics() throws Exception {
        assertTrue(topics(null, Locale.ROOT).isEmpty());
        assertTrue(topics(Map.of(), Locale.ROOT).isEmpty());
        assertTrue(topics(Map.of("health_education_provided", saved("none"),
                "health_education_delivery_modes_sti", saved("leaflets")), Locale.ROOT).isEmpty());
    }

    private static List<String> topics(Map<String, List<VisitDetail>> details, Locale locale) {
        return MarpHealthEducationHistory.topicLines(details, ResourceBundle.getBundle("kvp_health_education", locale));
    }

    private static List<VisitDetail> saved(String... values) throws Exception {
        VisitDetail detail = new VisitDetail();
        detail.setDetails(String.join(", ", values));
        detail.setJsonDetails(new JSONObject().put("values", new JSONArray(List.of(values))).toString());
        return List.of(detail);
    }

    private static List<VisitDetail> flattened(String value) {
        VisitDetail detail = new VisitDetail();
        detail.setDetails(value);
        return List.of(detail);
    }
}
