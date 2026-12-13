package org.smartregister.chw.hf.interactor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_STRUCTURAL_SERVICE_VISIT;

import com.google.gson.Gson;

import org.json.JSONObject;
import org.junit.Test;
import org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesActionHelper;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.JsonFormUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PrEPOtherServicesReferralDayTest {
    private static final String CLIENT = "synthetic-referral-client";
    private static final String REFERRALS = "other_services_referrals_provided";
    private static final Instant BEFORE_MIDNIGHT = Instant.parse("2026-12-12T20:59:00Z");
    private static final Instant AFTER_MIDNIGHT = Instant.parse("2026-12-12T21:01:00Z");
    private static final Gson GSON = new Gson();

    @Test
    public void matchesTheStoredPrEPVisitDayAcrossFacilityMidnight() {
        Visit earlier = referral("earlier", BEFORE_MIDNIGHT, "mat");
        earlier.setUpdatedAt(Date.from(AFTER_MIDNIGHT));
        Visit later = referral("later", AFTER_MIDNIGHT, "legal_service");
        var earlierDayCards = completedCards(BEFORE_MIDNIGHT, earlier, later);
        assertSame(earlier, latest(earlierDayCards, Date.from(BEFORE_MIDNIGHT)));
        assertNull(latest(earlierDayCards, Date.from(AFTER_MIDNIGHT)));

        var laterDayCards = completedCards(AFTER_MIDNIGHT, earlier, later);
        assertSame(later, latest(laterDayCards, Date.from(AFTER_MIDNIGHT)));
        assertNull(latest(laterDayCards, Date.from(BEFORE_MIDNIGHT)));
    }

    @Test
    public void requiresTheSameClientsFourDatedSubmittedCards() {
        Date date = Date.from(AFTER_MIDNIGHT);
        Visit valid = referral("valid", AFTER_MIDNIGHT, "sti");
        assertNull(latest(Map.of(), date));
        assertNull(latest(completedCards(AFTER_MIDNIGHT, valid), null));

        var incomplete = completedCards(AFTER_MIDNIGHT, valid);
        incomplete.remove(KVP_STRUCTURAL_SERVICE_VISIT);
        assertNull(latest(incomplete, date));

        Visit differentClient = card("different", KVP_STRUCTURAL_SERVICE_VISIT, AFTER_MIDNIGHT, "none");
        differentClient.setBaseEntityId("another-synthetic-client");
        incomplete.put(KVP_STRUCTURAL_SERVICE_VISIT, List.of(differentClient));
        assertNull(latest(incomplete, date));

        Visit malformed = card("different-day", KVP_STRUCTURAL_SERVICE_VISIT, BEFORE_MIDNIGHT, "none");
        malformed.setDate(date);
        incomplete.put(KVP_STRUCTURAL_SERVICE_VISIT, List.of(malformed));
        assertNull(latest(incomplete, date));

        Visit draft = card("draft", KVP_STRUCTURAL_SERVICE_VISIT, AFTER_MIDNIGHT, "none");
        draft.setFormSubmissionId(null);
        incomplete.put(KVP_STRUCTURAL_SERVICE_VISIT, List.of(draft));
        assertNull(latest(incomplete, date));
    }

    @Test
    public void rejectsUndatedAndMismatchedSourcesRegardlessOfEditOrDownloadTime() {
        Date date = Date.from(AFTER_MIDNIGHT);
        Visit earlier = referral("older-download", BEFORE_MIDNIGHT, "legal_service");
        earlier.setUpdatedAt(date);
        Visit tomorrow = referral("next-day", AFTER_MIDNIGHT.plusSeconds(86400), "legal_service");
        Visit wrongEventDay = referral("row-moved-by-edit", BEFORE_MIDNIGHT, "legal_service");
        wrongEventDay.setDate(date);
        Visit undatedRow = referral("undated-row", AFTER_MIDNIGHT, "legal_service");
        undatedRow.setDate(null);
        Visit undatedEvent = referral("undated-event", AFTER_MIDNIGHT, "legal_service");
        Event event = GSON.fromJson(undatedEvent.getJson(), Event.class);
        event.setEventDate(null);
        undatedEvent.setJson(GSON.toJson(event));
        Visit wrongEventClient = referral("wrong-event-client", AFTER_MIDNIGHT, "legal_service");
        event = GSON.fromJson(wrongEventClient.getJson(), Event.class);
        event.setBaseEntityId("another-synthetic-client");
        wrongEventClient.setJson(GSON.toJson(event));

        assertNull(latest(completedCards(AFTER_MIDNIGHT,
                earlier, tomorrow, wrongEventDay, undatedRow, undatedEvent, wrongEventClient), date));
    }

    @Test
    public void prefersTheLatestSavedSameDayAnswerOverTheLatestDownload() {
        Date date = Date.from(AFTER_MIDNIGHT);
        Visit original = referral("original", AFTER_MIDNIGHT, "legal_service");
        original.setUpdatedAt(Date.from(AFTER_MIDNIGHT.plusSeconds(172800)));
        Visit corrected = referral("corrected", AFTER_MIDNIGHT, "mat", "iga1", "pep");
        Event event = GSON.fromJson(corrected.getJson(), Event.class);
        event.setDateEdited(Date.from(AFTER_MIDNIGHT.plusSeconds(86400)));
        corrected.setJson(GSON.toJson(event));

        assertSame(corrected, latest(completedCards(AFTER_MIDNIGHT, original, corrected), date));
        assertSame(corrected, latest(completedCards(AFTER_MIDNIGHT, corrected, original), date));
        assertNull(latest(completedCards(AFTER_MIDNIGHT, original,
                referral("ambiguous", AFTER_MIDNIGHT, "sti")), date));
    }

    @Test
    public void usesExplicitNoneAndNeverFallsBackAfterAPepOnlyCorrection() throws Exception {
        Date date = Date.from(AFTER_MIDNIGHT);
        var day = PrEPOtherServicesCodedReferralPrefill.referralDay(date);
        JSONObject prepared = new JSONObject(Files.readString(
                Path.of("src/main/assets/json.form/prep_other_services.json")));
        Visit earlier = referral("actual-referral", AFTER_MIDNIGHT, "legal_service");
        Visit pepOnly = referral("pep-only", AFTER_MIDNIGHT.plusSeconds(30), "pep");
        Visit none = referral("explicit-none", AFTER_MIDNIGHT.plusSeconds(60), "none", "mat", "legal_service");
        Visit latest = latest(completedCards(AFTER_MIDNIGHT, earlier, pepOnly), date);
        assertSame(pepOnly, latest);
        assertTrue(PrEPOtherServicesCodedReferralPrefill.withAdditionalReferrals(
                prepared, Map.of(), List.of(latest), CLIENT, day, null).isEmpty());

        latest = latest(completedCards(AFTER_MIDNIGHT, earlier, pepOnly, none), date);
        var projected = PrEPOtherServicesCodedReferralPrefill.withAdditionalReferrals(
                prepared, Map.of(), List.of(latest), CLIENT, day, null);
        assertEquals(1, projected.size());
        assertEquals("none", projected.get("services_and_referral").get(0).getDetails());
    }

    @Test
    public void projectsExplicitNoOtherServicesSeparatelyFromReferrals() throws Exception {
        Date date = Date.from(AFTER_MIDNIGHT);
        var day = PrEPOtherServicesCodedReferralPrefill.referralDay(date);
        JSONObject prepared = new JSONObject(Files.readString(
                Path.of("src/main/assets/json.form/prep_other_services.json")));
        Visit source = referral("mat-without-services", AFTER_MIDNIGHT, "mat");
        Event event = GSON.fromJson(source.getJson(), Event.class);
        Obs servicesAnswer = new Obs().withFormSubmissionField("other_services_provided")
                .withFieldCode("other_services_provided").withValues(new ArrayList<>(List.of("none")));
        event.addObs(servicesAnswer);
        source.setJson(GSON.toJson(event));
        Visit exact = latest(completedCards(AFTER_MIDNIGHT, source), date);
        assertSame(source, exact);
        var services = PrEPOtherServicesMentalHealthPrefill.project(prepared, List.of(exact), CLIENT, day);
        assertTrue("The explicit service None must carry independently of MAT referral", services.containsKey("services"));
        assertEquals("none", services.get("services").get(0).getDetails());
        JSONObject launch = PrEPOtherServicesActionHelper.withMarpSuggestions(prepared, Map.of(), Map.of(), services);
        JSONObject field = JsonFormUtils.getFieldJSONObject(launch.getJSONObject("step1").getJSONArray("fields"), "services");
        assertEquals("none", field.getJSONArray("value").getString(0));
        assertTrue(PrEPOtherServicesMentalHealthPrefill.project(launch, List.of(exact), CLIENT, day).isEmpty());
        assertTrue(PrEPOtherServicesMentalHealthPrefill.project(
                prepared, List.of(exact), CLIENT,
                PrEPOtherServicesCodedReferralPrefill.referralDay(Date.from(BEFORE_MIDNIGHT))).isEmpty());
        servicesAnswer.getValues().add("mental_health");
        source.setJson(GSON.toJson(event));
        assertTrue(PrEPOtherServicesMentalHealthPrefill.project(prepared, List.of(source), CLIENT, day).isEmpty());
    }

    @Test
    public void retainsTheClinicalInstantForTheLegacyMarpWireFormat() {
        Visit legacy = referral("legacy", BEFORE_MIDNIGHT, "none");
        Event event = GSON.fromJson(legacy.getJson(), Event.class);
        legacy.setJson(JsonFormUtils.gson.toJson(event));
        assertSame(legacy, latest(completedCards(BEFORE_MIDNIGHT, legacy), Date.from(BEFORE_MIDNIGHT)));
    }

    private static Visit latest(Map<String, List<Visit>> cards, Date prepDate) {
        return PrEPOtherServicesCodedReferralPrefill.latestCompletedSource(
                type -> cards.getOrDefault(type, List.of()), CLIENT,
                PrEPOtherServicesCodedReferralPrefill.referralDay(prepDate));
    }

    private static Map<String, List<Visit>> completedCards(Instant date, Visit... referrals) {
        Map<String, List<Visit>> cards = new HashMap<>();
        for (String type : List.of(KVP_BIO_MEDICAL_SERVICE_VISIT, KVP_BEHAVIORAL_SERVICE_VISIT,
                KVP_STRUCTURAL_SERVICE_VISIT)) {
            cards.put(type, List.of(card(type, type, date, "none")));
        }
        cards.put(KVP_OTHER_SERVICE_VISIT, List.of(referrals));
        return cards;
    }

    private static Visit referral(String id, Instant date, String... codes) {
        return card(id, KVP_OTHER_SERVICE_VISIT, date, codes);
    }

    private static Visit card(String id, String type, Instant date, String... codes) {
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setEventType(type);
        event.setEventDate(Date.from(date));
        event.setDateCreated(Date.from(date));
        event.setFormSubmissionId(id + "-submission");
        event.setObs(List.of(new Obs().withFormSubmissionField(REFERRALS).withFieldCode(REFERRALS)
                .withValues(new ArrayList<>(List.of(codes)))));

        Visit visit = new Visit();
        visit.setVisitId(id + "-visit");
        visit.setBaseEntityId(CLIENT);
        visit.setVisitType(type);
        visit.setDate(Date.from(date));
        visit.setFormSubmissionId(event.getFormSubmissionId());
        visit.setJson(GSON.toJson(event));
        return visit;
    }
}
