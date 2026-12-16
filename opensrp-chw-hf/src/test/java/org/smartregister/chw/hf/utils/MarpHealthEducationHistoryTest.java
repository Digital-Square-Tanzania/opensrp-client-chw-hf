package org.smartregister.chw.hf.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.smartregister.chw.anc.domain.Visit;
import org.smartregister.chw.anc.domain.VisitDetail;
import org.smartregister.chw.kvp.util.Constants.EVENT_TYPE;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.ArrayList;
import java.util.Date;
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

    @Test
    public void readsTheExactSelectedSnapshotEvenWhenItsBehavioralRowsAreMissing() throws Exception {
        Visit older = selected("older", "older", observation("health_education_provided", "TB"),
                observation("health_education_delivery_modes_tb", "Television"));
        Visit selected = selected("selected", "selected", observation("health_education_provided", "sti", "tb"),
                observation("health_education_delivery_modes_sti", "leaflets"),
                observation("health_education_delivery_modes_tb", "other"),
                observation("health_education_delivery_other_tb", "Synthetic session, TB"),
                observation("health_education_delivery_modes_prep", "television"),
                observation("health_education_delivery_other_sti", "Stale STI text"));
        Visit empty = selected("empty", "empty", observation("health_education_provided", "none"),
                observation("health_education_delivery_modes_sti", "leaflets"));
        empty.setVisitDetails(Map.of("health_education_provided", flattened("sti")));
        Visit noEducation = selected("no-education", "no-education");
        Visit mismatched = selected("other-snapshot", "empty");
        mismatched.setJson(selected.getJson());

        assertEquals(List.of("TB — Mode of delivery: Television"), selectedTopics(older, Locale.ROOT));
        assertEquals(List.of("STI — Mode of delivery: Leaflets", "TB — Mode of delivery: Synthetic session, TB"),
                selectedTopics(selected, Locale.ROOT));
        assertEquals(List.of("Magonjwa ya Ngono — Njia ya utoaji: Vipeperushi",
                "Kifua Kikuu — Njia ya utoaji: Synthetic session, TB"),
                selectedTopics(selected, new Locale("sw")));
        assertTrue(selectedTopics(empty, Locale.ROOT).isEmpty());
        assertTrue(selectedTopics(noEducation, Locale.ROOT).isEmpty());
        assertTrue(selectedTopics(mismatched, Locale.ROOT).isEmpty());
    }

    @Test
    public void acceptsSelectedOlderRowsWithoutASnapshotAndIgnoresInactiveModes() {
        Visit older = new Visit();
        older.setVisitType(EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT);
        older.setVisitDetails(Map.of(
                "health_education_provided", flattened("Drug use disorder, Others"),
                "others_health_education_provided", flattened("Synthetic education, detail"),
                "health_education_delivery_modes_sti", flattened("leaflets"),
                "health_education_delivery_modes_other", flattened("false")));
        assertEquals(List.of("Drug use disorders", "Synthetic education, detail"),
                selectedTopics(older, Locale.ROOT));
    }

    private static Visit selected(String id, String submission, Obs... observations) throws Exception {
        Event event = new Event();
        event.setBaseEntityId("synthetic-client");
        event.setFormSubmissionId(submission);
        event.setEventType(EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT);
        event.setEventDate(new Date());
        event.setObs(new ArrayList<>(List.of(observations)));
        org.smartregister.chw.kvp.domain.Visit saved = NCUtil.eventToVisit(event, id);
        // Model a History row with its saved event but without projected visit_details rows.
        saved.setVisitDetails(Map.of());
        Gson gson = new Gson();
        return gson.fromJson(gson.toJson(saved), Visit.class);
    }

    private static Obs observation(String key, String... answers) {
        return new Obs("concept", "text", key, "", new ArrayList<>(List.of(answers)), List.of(), null, key);
    }

    private static List<String> selectedTopics(Visit visit, Locale locale) {
        return MarpHealthEducationHistory.selectedTopicLines(visit,
                ResourceBundle.getBundle("kvp_health_education", locale));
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
