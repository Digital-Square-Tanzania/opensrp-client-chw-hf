package org.smartregister.chw.hf.interactor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_STRUCTURAL_SERVICE_VISIT;

import com.google.gson.Gson;

import org.junit.Test;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.time.Instant;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

public class PrEPOtherServicesVmmcPrefillTest {
    private static final String CLIENT = "synthetic-client";
    private static final String SUBMISSION = "synthetic-submission";
    private static final String SOURCE = "other_services_referrals_provided";
    private static final String DESTINATION = "services_and_referral";
    private static final String DESTINATION_OTHER = "services_and_referral_other";
    private static final Gson GSON = new Gson();

    @Test
    public void projectsOnlyReferralOtherAndExactSpecifyTextBeforeProcessing() {
        Event event = referral(observation(SOURCE, SOURCE, List.of("vmmc", "rch")),
                observation("other_services_provided", "other_services_provided", List.of("mental_health")));
        Visit source = row(event);
        String savedJson = source.getJson();

        Map<String, List<VisitDetail>> details = project(source);

        assertEquals(Set.of(DESTINATION, DESTINATION_OTHER), details.keySet());
        assertDetail(details, DESTINATION, "other");
        assertDetail(details, DESTINATION_OTHER, "VMMC");
        assertEquals(savedJson, source.getJson());
        assertEquals(SUBMISSION, source.getFormSubmissionId());
        assertFalse(source.getProcessed());
    }

    @Test
    public void projectsAnAlreadyProcessedValidReferral() {
        Visit source = validRow();
        source.setProcessed(true);

        assertFalse(project(source).isEmpty());
    }

    @Test
    public void rejectsMissingCandidatesAndSelectionContext() {
        assertTrue(PrEPOtherServicesVmmcPrefill.project(null, CLIENT, serviceDay()).isEmpty());
        assertTrue(PrEPOtherServicesVmmcPrefill.project(List.of(), CLIENT, serviceDay()).isEmpty());
        assertTrue(PrEPOtherServicesVmmcPrefill.project(List.of(validRow()), null, serviceDay()).isEmpty());
        assertTrue(PrEPOtherServicesVmmcPrefill.project(List.of(validRow()), " ", serviceDay()).isEmpty());
        assertTrue(PrEPOtherServicesVmmcPrefill.project(List.of(validRow()), CLIENT, null).isEmpty());
        assertTrue(project(validRow(), null).isEmpty());
    }

    @Test
    public void excludesDraftsEvenWhenTheyRetainAReferralEvent() {
        Visit draft = validRow();
        draft.setFormSubmissionId(null);

        assertTrue(project(draft).isEmpty());
        assertFalse(project(draft, validRow()).isEmpty());
    }

    @Test
    public void ignoresRowsForOtherClientsEncountersAndDays() {
        Visit otherClient = validRow();
        otherClient.setBaseEntityId(CLIENT.toUpperCase(Locale.ROOT));
        Visit otherEncounter = validRow();
        otherEncounter.setVisitType(KVP_STRUCTURAL_SERVICE_VISIT);
        Visit otherDay = validRow();
        otherDay.setDate(date("2026-11-26T20:59:59Z"));
        Visit missingDate = validRow();
        missingDate.setDate(null);

        assertTrue(project(otherClient, otherEncounter, otherDay, missingDate).isEmpty());
        assertFalse(project(otherClient, otherEncounter, otherDay, missingDate, validRow()).isEmpty());
    }

    @Test
    public void rejectsAmbiguousSubmittedRowsBeforeInspectingTheirEvents() {
        Visit duplicate = validRow();
        duplicate.setVisitId("another-visit");
        duplicate.setJson(null);

        assertTrue(project(validRow(), duplicate).isEmpty());
    }

    @Test
    public void requiresExactNonblankRowAndEventSubmissionIds() {
        for (String id : new String[]{null, "", " \t", SUBMISSION + " "}) {
            Visit source = validRow();
            source.setFormSubmissionId(id);
            source.setProcessed(true);
            assertTrue(project(source).isEmpty());

            Event event = validEvent();
            event.setFormSubmissionId(id);
            assertTrue(project(row(event)).isEmpty());
        }
        Visit missingVisitId = validRow();
        missingVisitId.setVisitId(" ");
        assertTrue(project(missingVisitId).isEmpty());
    }

    @Test
    public void rejectsWrongEventClientOrEncounterAndMalformedEventJson() {
        Event event = validEvent();
        event.setBaseEntityId("different-client");
        assertTrue(project(row(event)).isEmpty());

        event = validEvent();
        event.setEventType(KVP_STRUCTURAL_SERVICE_VISIT);
        assertTrue(project(row(event)).isEmpty());

        Visit malformed = validRow();
        malformed.setJson("{");
        assertTrue(project(malformed).isEmpty());
    }

    @Test
    public void requiresOneObservationIdentifiedByBothSavedKeys() {
        assertTrue(project(row(referral(observation(SOURCE, "different-code", List.of("vmmc"))))).isEmpty());
        assertTrue(project(row(referral(observation("different-field", SOURCE, List.of("vmmc"))))).isEmpty());
        assertTrue(project(row(referral(observation("other_services_provided", "other_services_provided",
                List.of("vmmc"))))).isEmpty());
        assertTrue(project(row(referral(observation(SOURCE, SOURCE, List.of("vmmc")),
                observation(SOURCE, SOURCE, List.of("rch"))))).isEmpty());
        assertTrue(project(row(referral(null, observation(SOURCE, SOURCE, List.of("vmmc"))))).isEmpty());
    }

    @Test
    public void requiresTheExactCodedVmmcValue() {
        assertTrue(project(row(referral())).isEmpty());
        assertTrue(project(row(referral(observation(SOURCE, SOURCE, List.of())))).isEmpty());
        assertTrue(project(row(referral(observation(SOURCE, SOURCE, List.of("VMMC", "none", "rch"))))).isEmpty());
        assertTrue(project(row(referral(observation(SOURCE, SOURCE, Collections.singletonList(null))))).isEmpty());
    }

    @Test
    public void usesSelectedLocalDayAtEastAfricaMidnight() {
        Visit source = validRow();
        source.setDate(date("2026-11-26T21:00:00Z"));
        assertFalse(project(source).isEmpty());
        assertTrue(PrEPOtherServicesVmmcPrefill.project(List.of(source), CLIENT, serviceDay("UTC")).isEmpty());

        source.setDate(date("2026-11-26T20:59:59Z"));
        assertTrue(project(source).isEmpty());
    }

    private static Map<String, List<VisitDetail>> project(Visit... visits) {
        return PrEPOtherServicesVmmcPrefill.project(Arrays.asList(visits), CLIENT, serviceDay());
    }

    private static void assertDetail(Map<String, List<VisitDetail>> details, String key, String value) {
        assertEquals(1, details.get(key).size());
        VisitDetail detail = details.get(key).get(0);
        assertEquals(key, detail.getVisitKey());
        assertEquals(value, detail.getDetails());
        assertNull(detail.getHumanReadable());
        assertNull(detail.getJsonDetails());
    }

    private static Visit validRow() {
        return row(validEvent());
    }

    private static Event validEvent() {
        return referral(observation(SOURCE, SOURCE, List.of("vmmc")));
    }

    private static Event referral(Obs... observations) {
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setEventType(KVP_OTHER_SERVICE_VISIT);
        event.setFormSubmissionId(SUBMISSION);
        event.setObs(Arrays.asList(observations));
        return event;
    }

    private static Obs observation(String submissionField, String fieldCode, List<Object> values) {
        return new Obs().withFormSubmissionField(submissionField).withFieldCode(fieldCode).withValues(values);
    }

    private static Visit row(Event event) {
        Visit visit = new Visit();
        visit.setVisitId("synthetic-visit");
        visit.setBaseEntityId(CLIENT);
        visit.setVisitType(KVP_OTHER_SERVICE_VISIT);
        visit.setFormSubmissionId(SUBMISSION);
        visit.setDate(date("2026-11-26T21:30:00Z"));
        visit.setProcessed(false);
        visit.setJson(GSON.toJson(event));
        return visit;
    }

    private static Calendar serviceDay() {
        return serviceDay("Africa/Dar_es_Salaam");
    }

    private static Calendar serviceDay(String zone) {
        Calendar day = Calendar.getInstance(TimeZone.getTimeZone(zone));
        day.setTime(date("2026-11-27T05:00:00Z"));
        return day;
    }

    private static Date date(String instant) {
        return Date.from(Instant.parse(instant));
    }
}
