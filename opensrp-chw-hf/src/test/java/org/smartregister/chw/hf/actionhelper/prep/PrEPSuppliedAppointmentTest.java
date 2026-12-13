package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment.Decision.CORRECT_SUPPLY;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment.Decision.ELAPSED_WINDOW;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment.Decision.INCOMPLETE_STOCK_OUT;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment.Decision.STOCK_OUT;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment.Decision.SUPPLIED;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment.Decision.WINDOW_ENDS_TODAY;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import com.google.gson.Gson;

import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

public class PrEPSuppliedAppointmentTest {
    private static final LocalDate CLINIC_DAY = new LocalDate(2026, 11, 29);
    private static final Gson GSON = new Gson();

    @Test
    public void exactOralLenAndLegacyInjectableUseTheSameWindow() throws Exception {
        for (String drug : List.of("tdf_ftc", "len", "injectable")) {
            Fixture fixture = new Fixture(drug, "29-11-2026", "30", null);
            PrEPSuppliedAppointment appointment = fixture.appointment();
            assertNotNull(appointment);
            assertTrue(appointment.allows("26-12-2026"));
            assertTrue(appointment.allows("01-01-2027"));
            assertFalse(appointment.allows("25-12-2026"));
            assertFalse(appointment.allows("02-01-2027"));
            assertFalse(appointment.allows("26-12-26"));
            assertFalse(appointment.hasSavedDate());
            JSONObject form = otherServices("Next {date}, {days} days, {min} to {max}.", "Within range");
            appointment.prepareOtherServices(form);
            assertEquals("29-12-2026", date(form).getString("value"));
            assertEquals("26-12-2026", date(form).getString("min_date"));
            assertEquals("01-01-2027", date(form).getString("max_date"));
            JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
            assertEquals("next_visit_date", fields.getJSONObject(0).getString("key"));
            assertEquals("Next 29-12-2026, 30 days, 26-12-2026 to 01-01-2027.",
                    fields.getJSONObject(1).getString("text"));
            assertEquals("Within range", date(form).getJSONArray("constraints").getJSONObject(1).getString("err"));
            assertEquals(drug, fixture.details.get("prep_drug_offered").get(0).getDetails());
        }
    }

    @Test
    public void sameDayIsTheFacilityClinicDayEvenWhenDeviceDatesDisagree() {
        long instant = Instant.parse("2026-11-28T22:05:00Z").toEpochMilli();
        TimeZone old = TimeZone.getDefault();
        try {
            for (String zone : List.of("Pacific/Honolulu", "Asia/Tokyo", "Pacific/Kiritimati")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone));
                LocalDate clinicDay = PrEPScreeningHivHistory.clinicDay(instant);
                assertEquals(CLINIC_DAY, clinicDay);
                Fixture exact = new Fixture("len", "29-11-2026", "30", null);
                Fixture previousDay = new Fixture("len", "28-11-2026", "30", null);
                assertNotNull(PrEPSuppliedAppointment.fromSavedDraft(exact.visit, exact.details,
                        "client", "visit", "submission", clinicDay));
                assertNull(PrEPSuppliedAppointment.fromSavedDraft(previousDay.visit, previousDay.details,
                        "client", "visit", "submission", clinicDay));
            }
        } finally {
            TimeZone.setDefault(old);
        }
    }

    @Test
    public void revalidatesTheSelectedDateAfterADurationReplacement() throws Exception {
        Fixture original = new Fixture("len", "29-11-2026", "30", "27-12-2026");
        JSONObject form = otherServices("Hudhurio {date} ({days}) {min}–{max}", "Chagua tarehe ndani ya muda");
        original.appointment().prepareOtherServices(form);
        assertEquals("27-12-2026", date(form).getString("value"));
        assertTrue(original.appointment().hasSavedDate());

        Fixture replaced = new Fixture("len", "29-11-2026", "60", "27-12-2026");
        PrEPSuppliedAppointment recomputed = replaced.appointment();
        assertFalse(recomputed.hasSavedDate());
        assertFalse(recomputed.allows("27-12-2026"));
        recomputed.prepareOtherServices(form);
        assertEquals("28-01-2027", date(form).getString("value"));
        assertEquals("25-01-2027", date(form).getString("min_date"));
        assertEquals("31-01-2027", date(form).getString("max_date"));
        assertEquals("Chagua tarehe ndani ya muda", date(form).getJSONArray("constraints").getJSONObject(0).getString("err"));
    }

    @Test
    public void requiresExactPendingAndNormalizedSupplyEvidence() {
        Fixture fixture = new Fixture("len", "29-11-2026", "30", null);
        assertNull(PrEPSuppliedAppointment.fromSavedDraft(fixture.visit, fixture.details,
                "foreign", "visit", "submission", CLINIC_DAY));
        assertNull(PrEPSuppliedAppointment.fromSavedDraft(fixture.visit, fixture.details,
                "client", "visit", "stale", CLINIC_DAY));
        fixture.visit.setPreProcessedJson(fixture.visit.getJson().replace("\"len\"", "\"tdf_ftc\""));
        assertNull(fixture.appointment());
        fixture.visit.setPreProcessedJson(fixture.visit.getJson());
        VisitDetail original = fixture.details.get("prep_dispensing_date").get(0);
        original.setDetails("29-11-2026");
        assertNull(fixture.appointment());
        original.setDetails("2026-11-29");
        fixture.details.get("prep_dispensing_date").add(original);
        assertNull(fixture.appointment());
        fixture.details.remove("prep_dispensing_date");
        assertNull(fixture.appointment());
    }

    @Test
    public void sameDayCompatibilityLeavesInvalidOrEarlierSupplyUnresolved() {
        for (String duration : new String[]{null, "0", "366", "12.5", "abc"}) {
            assertNull(new Fixture("len", "29-11-2026", duration, null).appointment());
        }
        assertNull(new Fixture("len_injection", "29-11-2026", "30", null).appointment());
        assertNull(new Fixture("len", "28-11-2026", "30", null).appointment());
        assertNull(new Fixture("other_drugs", "29-11-2026", "30", null).appointment());
    }

    @Test
    public void submitProofDoesNotUseAnUnverifiedAppointmentDetail() {
        Fixture fixture = new Fixture("tdf_ftc", "29-11-2026", "30", "27-12-2026");
        fixture.details.get("next_visit_date").get(0).setVisitId("different-visit");
        PrEPSuppliedAppointment appointment = fixture.appointment();
        assertNotNull(appointment);
        assertFalse(appointment.hasSavedDate());
    }

    @Test
    public void earlierExactSupplyAcceptsBothEndsAndRecomputesAfterCorrection() {
        LocalDate clinicDay = new LocalDate(2026, 11, 12);
        Fixture earlier = new Fixture("len", "10-11-2026", "30", "07-12-2026");
        assertFalse(PrEPSuppliedAppointment.hasSameDaySupply(earlier.event, clinicDay));
        assertTrue(PrEPSuppliedAppointment.hasValidSupply(earlier.event, clinicDay));
        PrEPSuppliedAppointment appointment = earlier.evaluate(clinicDay, null);
        assertEquals(SUPPLIED, appointment.getDecision());
        assertTrue(appointment.hasSavedDate());
        assertTrue(appointment.allows("07-12-2026"));
        assertTrue(appointment.allows("13-12-2026"));
        assertFalse(appointment.allows("06-12-2026"));
        assertFalse(appointment.allows("14-12-2026"));

        Fixture changed = new Fixture("len", "11-11-2026", "45", "07-12-2026");
        PrEPSuppliedAppointment replacement = changed.evaluate(clinicDay, null);
        assertEquals(SUPPLIED, replacement.getDecision());
        assertFalse(replacement.hasSavedDate());
        assertFalse(replacement.allows("07-12-2026"));
        assertTrue(replacement.allows("26-12-2026"));
    }

    @Test
    public void elapsedWindowRequiresNewFutureAppointmentAndRetainsVerifiedSupplyForReadback() {
        LocalDate clinicDay = new LocalDate(2026, 12, 15);
        Fixture fresh = new Fixture("len", "10-11-2026", "30", null);
        PrEPSuppliedAppointment elapsed = fresh.evaluate(clinicDay, null);
        assertEquals(ELAPSED_WINDOW, elapsed.getDecision());
        assertNull(elapsed.getCorrectionKey());
        assertEquals(new LocalDate(2026, 11, 10), elapsed.getActualDispensingDay());
        assertEquals("30", elapsed.getDaysSupplied());
        assertEquals(new LocalDate(2026, 12, 7), elapsed.getOriginalWindowStart());
        assertEquals(new LocalDate(2026, 12, 13), elapsed.getOriginalWindowEnd());
        assertNull(elapsed.getVerifiedSavedAppointment());
        for (String invalid : new String[]{null, "", "13-12-2026", "14-12-2026", "15-12-2026", "16/12/2026"}) {
            assertFalse(elapsed.allows(invalid));
        }
        assertTrue(elapsed.allows("16-12-2026"));
        assertTrue(elapsed.allows("14-01-2027"));
        assertFalse(elapsed.hasSavedDate());

        Fixture reopened = new Fixture("len", "10-11-2026", "30", "16-12-2026");
        PrEPSuppliedAppointment exact = reopened.evaluate(clinicDay, null);
        assertTrue(exact.hasSavedDate());
        assertEquals("16-12-2026", exact.getVerifiedSavedAppointment());
        reopened.details.get("next_visit_date").get(0).setVisitId("other-visit");
        assertFalse(reopened.evaluate(clinicDay, null).hasSavedDate());
        assertNull(reopened.evaluate(clinicDay, null).getVerifiedSavedAppointment());
        Fixture stale = new Fixture("len", "10-11-2026", "30", "13-12-2026");
        PrEPSuppliedAppointment staleDate = stale.evaluate(clinicDay, null);
        assertEquals("13-12-2026", staleDate.getVerifiedSavedAppointment());
        assertFalse(staleDate.hasSavedDate());
    }

    @Test
    public void futureSliceLastClinicDayAndUnverifiedPairKeepSeparateDecisions() {
        Fixture fixture = new Fixture("len", "10-11-2026", "30", null);
        PrEPSuppliedAppointment stillOpen = fixture.evaluate(new LocalDate(2026, 12, 12), null);
        assertEquals(SUPPLIED, stillOpen.getDecision());
        assertEquals(new LocalDate(2026, 12, 7), stillOpen.getOriginalWindowStart());
        assertFalse(stillOpen.allows("12-12-2026"));
        assertTrue(stillOpen.allows("13-12-2026"));
        assertFalse(stillOpen.allows("14-12-2026"));

        PrEPSuppliedAppointment endsToday = fixture.evaluate(new LocalDate(2026, 12, 13), null);
        assertEquals(WINDOW_ENDS_TODAY, endsToday.getDecision());
        assertFalse(endsToday.allows("14-12-2026"));

        fixture.details.remove("prep_days_supplied");
        PrEPSuppliedAppointment correction = fixture.evaluate(new LocalDate(2026, 12, 15), null);
        assertEquals(CORRECT_SUPPLY, correction.getDecision());
        assertNull(correction.getOriginalWindowStart());
        assertFalse(correction.allows("16-12-2026"));
    }

    @Test
    public void claimedDispensingWithConflictingOrMissingEvidenceBlocksManualDates() {
        for (Fixture fixture : List.of(
                new Fixture("len", null, "30", "27-12-2026"),
                new Fixture("len", "29-11-2026", null, "27-12-2026"),
                new Fixture("len", "30-11-2026", "30", "27-12-2026"),
                new Fixture(null, null, null, "27-12-2026"))) {
            assertCorrection(fixture);
        }
        Fixture mismatched = new Fixture("len", "29-11-2026", "30", "27-12-2026");
        Fixture other = new Fixture("len", "28-11-2026", "60", null);
        VisitDetail otherDuration = other.details.get("prep_days_supplied").get(0);
        otherDuration.setVisitId("other-visit");
        mismatched.details.put("prep_days_supplied", List.of(otherDuration));
        assertCorrection(mismatched);
        Fixture pending = new Fixture("len", "29-11-2026", "30", null);
        pending.visit.setPreProcessedJson(pending.visit.getJson().replace("submission", "old-submission"));
        assertCorrection(pending);
        Fixture duplicate = new Fixture("len", "29-11-2026", "30", null);
        duplicate.add(duplicate.event, "prep_days_supplied", "60", "60");
        duplicate.persist();
        assertCorrection(duplicate);
    }

    @Test
    public void confirmedStockOutRequiresOnlyFutureDateAndAnExactSavedReopen() {
        Fixture newStockOut = Fixture.stockOut("continuing", "sti", null);
        PrEPSuppliedAppointment fresh = newStockOut.evaluate(CLINIC_DAY, evidence("sti"));
        assertEquals(STOCK_OUT, fresh.getDecision());
        assertFalse(fresh.hasSavedDate());
        assertFalse(fresh.allows((String) null));
        assertFalse(fresh.allows("28-11-2026"));
        assertFalse(fresh.allows("29-11-2026"));
        assertTrue(fresh.allows("30-11-2026"));
        assertTrue(fresh.allows("01-07-2027"));

        Fixture reopened = Fixture.stockOut("continuing", "sti", "30-11-2026");
        assertFalse(reopened.evaluate(CLINIC_DAY, evidence("sti")).hasSavedDate());
        assertTrue(reopened.evaluate(CLINIC_DAY, evidence("sti", "30-11-2026")).hasSavedDate());
        reopened.details.get("next_visit_date").get(0).setVisitId("another-visit");
        assertFalse(reopened.evaluate(CLINIC_DAY, evidence("sti", "30-11-2026")).hasSavedDate());
    }

    @Test
    public void stockOutEvidenceRequiresAcceptedScreeningScopeAndProviderReferral() {
        Fixture fixture = Fixture.stockOut("continuing", "sti", null);
        assertEquals(PrEPSuppliedAppointment.Decision.STOCK_OUT_REFERRAL_PENDING, fixture.evaluate(CLINIC_DAY, evidence(null)).getDecision());
        assertEquals(PrEPSuppliedAppointment.Decision.STOCK_OUT_REFERRAL_PENDING, fixture.evaluate(CLINIC_DAY, evidence("pep")).getDecision());
        assertEquals(PrEPSuppliedAppointment.Decision.STOCK_OUT_REFERRAL_PENDING, Fixture.stockOut("continuing", null, null)
                .evaluate(CLINIC_DAY, evidence("sti")).getDecision());
        assertEquals(PrEPSuppliedAppointment.Decision.STOCK_OUT_REFERRAL_PENDING, Fixture.stockOut("continuing", "none", null)
                .evaluate(CLINIC_DAY, evidence("none")).getDecision());
        assertEquals(CORRECT_SUPPLY, fixture.evaluate(CLINIC_DAY, null).getDecision());
        for (PrEPSuppliedAppointment.StockOutEvidence stale : List.of(
                evidence("client", "other", PrEP_FOLLOWUP_VISIT, "submission", CLINIC_DAY, true, true, true),
                evidence("other", "visit", PrEP_FOLLOWUP_VISIT, "submission", CLINIC_DAY, true, true, true),
                evidence("client", "visit", "other", "submission", CLINIC_DAY, true, true, true),
                evidence("client", "visit", PrEP_FOLLOWUP_VISIT, "stale", CLINIC_DAY, true, true, true),
                evidence("client", "visit", PrEP_FOLLOWUP_VISIT, "submission", CLINIC_DAY.minusDays(1), true, true, true),
                evidence("client", "visit", PrEP_FOLLOWUP_VISIT, "submission", CLINIC_DAY, true, true, false))) {
            assertEquals(CORRECT_SUPPLY, fixture.evaluate(CLINIC_DAY, stale).getDecision());
        }
        for (PrEPSuppliedAppointment.StockOutEvidence incomplete : List.of(
                evidence("client", "visit", PrEP_FOLLOWUP_VISIT, "submission", CLINIC_DAY, false, true, true),
                evidence("client", "visit", PrEP_FOLLOWUP_VISIT, "submission", CLINIC_DAY, true, false, true))) {
            assertEquals(INCOMPLETE_STOCK_OUT, fixture.evaluate(CLINIC_DAY, incomplete).getDecision());
        }
        VisitDetail referral = fixture.details.get("services_and_referral").get(0);
        fixture.details.get("services_and_referral").add(referral);
        assertEquals(PrEPSuppliedAppointment.Decision.STOCK_OUT_REFERRAL_PENDING,
                fixture.evaluate(CLINIC_DAY, evidence("sti")).getDecision());
        fixture.details.get("services_and_referral").remove(1);
        referral.setVisitId("previous");
        assertEquals(PrEPSuppliedAppointment.Decision.STOCK_OUT_REFERRAL_PENDING,
                fixture.evaluate(CLINIC_DAY, evidence("sti")).getDecision());
    }

    @Test
    public void trueQuitAndNotInitiatedStaySeparateFromStockOutAndSupply() {
        assertNull(Fixture.stockOut("discontinued_quit", "sti", "30-11-2026").evaluate(CLINIC_DAY, evidence("sti")));
        assertNull(Fixture.stockOut("not_initiated", "sti", null).evaluate(CLINIC_DAY, null));
        Fixture actual = new Fixture("len", "29-11-2026", "30", null);
        assertEquals(SUPPLIED, actual.evaluate(CLINIC_DAY, null).getDecision());
        assertEquals(CORRECT_SUPPLY, actual.evaluate(CLINIC_DAY, evidence("sti")).getDecision());
        Fixture oral = Fixture.stockOut("continuing", "sti", null);
        oral.add(oral.event, "prep_preferred_type", "oral_prep", "oral_prep");
        oral.persist();
        assertEquals(INCOMPLETE_STOCK_OUT, oral.evaluate(CLINIC_DAY, evidence("sti")).getDecision());
        assertEquals(ELAPSED_WINDOW, new Fixture("len", "01-11-2026", "1", null)
                .evaluate(CLINIC_DAY, null).getDecision());
    }

    private static void assertCorrection(Fixture fixture) {
        PrEPSuppliedAppointment decision = fixture.evaluate(CLINIC_DAY, null);
        assertEquals(CORRECT_SUPPLY, decision.getDecision());
        assertFalse(decision.allows("27-12-2026"));
        assertFalse(decision.hasSavedDate());
    }

    static PrEPSuppliedAppointment.StockOutEvidence evidence(String referral) {
        return evidence(referral, null);
    }

    static PrEPSuppliedAppointment.StockOutEvidence evidence(String referral, String savedFollowUp) {
        return new PrEPSuppliedAppointment.StockOutEvidence("client", "visit", PrEP_FOLLOWUP_VISIT, "submission",
                CLINIC_DAY, true, true, true, referral, savedFollowUp);
    }

    private static PrEPSuppliedAppointment.StockOutEvidence evidence(String client, String visit, String encounter,
            String submission, LocalDate day, boolean injectableOnly, boolean stockOut, boolean noSupply) {
        return new PrEPSuppliedAppointment.StockOutEvidence(client, visit, encounter, submission, day,
                injectableOnly, stockOut, noSupply, "sti", null);
    }

    private static JSONObject otherServices(String guidance, String error) throws Exception {
        return new JSONObject().put("global", new JSONObject().put("prep_supplied_appointment_guidance", guidance)
                .put("prep_supplied_appointment_range_error", error))
                .put("step1", new JSONObject().put("fields", new JSONArray()
                        .put(new JSONObject().put("key", "prep_appointment_guidance"))
                        .put(new JSONObject().put("key", "next_visit_date"))));
    }

    private static JSONObject date(JSONObject form) throws Exception {
        return form.getJSONObject("step1").getJSONArray("fields").getJSONObject(0);
    }

    @Test
    public void admitExactLateNewDraftAndReopenItsOwnFutureDate() throws Exception {
        LocalDate entered = new LocalDate(2026, 12, 15);
        Fixture original = new Fixture("len", null, null, null);
        Fixture admitted = new Fixture("len", "10-11-2026", "30", null);
        admitted.visit.setCreatedAt(java.util.Date.from(Instant.parse("2026-12-15T09:00:00Z")));
        PrEPSuppliedAppointment exact = admitted.evaluate(entered, null);
        assertEquals(PrEPSuppliedAppointment.Decision.UNADMITTED_ELAPSED_WINDOW,
                exact.requireElapsedAdmission(admitted.visit).getDecision());
        exact.recordElapsedAdmission(admitted.visit, original.visit, original.details);
        exact = admitted.evaluate(entered, null).requireElapsedAdmission(admitted.visit);
        assertEquals(ELAPSED_WINDOW, exact.getDecision());
        assertNull(exact.getCorrectionKey());
        assertFalse(exact.hasSavedDate());
        assertFalse(exact.allows("15-12-2026"));
        assertTrue(exact.allows("16-12-2026"));

        Fixture selected = new Fixture("len", "10-11-2026", "30", "16-12-2026");
        selected.visit.setCreatedAt(admitted.visit.getCreatedAt());
        String admission = new JSONObject(admitted.visit.getJson()).getJSONObject("details")
                .getString(PrEPSuppliedAppointment.ELAPSED_ADMISSION);
        selected.event.addDetails(PrEPSuppliedAppointment.ELAPSED_ADMISSION, admission);
        selected.persist();
        selected.visit.setVisitDetails(selected.details);
        assertTrue(selected.evaluate(entered, null).requireElapsedAdmission(selected.visit).hasSavedDate());
        selected.visit.setDate(selected.visit.getCreatedAt());
        PrEPSuppliedAppointment.verifyElapsedProcessing(selected.visit, selected.details, selected.event);
        Fixture wrongQueued = new Fixture("len", "10-11-2026", "30", "17-12-2026");
        wrongQueued.event.addDetails(PrEPSuppliedAppointment.ELAPSED_ADMISSION, admission);
        org.junit.Assert.assertThrows(IllegalStateException.class, () ->
                PrEPSuppliedAppointment.verifyElapsedProcessing(selected.visit, selected.details, wrongQueued.event));
        selected.visit.setProcessed(true);
        PrEPSuppliedAppointment history = PrEPSuppliedAppointment.readElapsedHistory(selected.visit);
        assertNotNull(history);
        assertEquals("16-12-2026", history.getVerifiedSavedAppointment());
        assertEquals(new LocalDate(2026, 12, 7), history.getOriginalWindowStart());
        assertEquals(new LocalDate(2026, 12, 13), history.getOriginalWindowEnd());

        selected.details.remove("prep_days_supplied");
        assertNull(PrEPSuppliedAppointment.readElapsedHistory(selected.visit));
    }

    @Test
    public void preexistingAppointmentAndOldDraftCannotAcquireElapsedAdmission() throws Exception {
        LocalDate entered = new LocalDate(2026, 12, 15);
        Fixture alreadyAppointed = new Fixture("tdf_ftc", "10-11-2026", "30", "13-12-2026");
        alreadyAppointed.visit.setCreatedAt(java.util.Date.from(Instant.parse("2026-12-15T10:00:00Z")));
        PrEPSuppliedAppointment late = alreadyAppointed.evaluate(entered, null);
        late.recordElapsedAdmission(alreadyAppointed.visit, alreadyAppointed.visit, alreadyAppointed.details);
        late = alreadyAppointed.evaluate(entered, null).requireElapsedAdmission(alreadyAppointed.visit);
        assertEquals(PrEPSuppliedAppointment.Decision.UNADMITTED_ELAPSED_WINDOW, late.getDecision());
        assertEquals("13-12-2026", late.getVerifiedSavedAppointment());
        assertFalse(late.allows("16-12-2026"));

        Fixture oldDraft = new Fixture("tdf_ftc", "10-11-2026", "30", null);
        oldDraft.visit.setCreatedAt(java.util.Date.from(Instant.parse("2026-12-12T10:00:00Z")));
        oldDraft.evaluate(entered, null).recordElapsedAdmission(oldDraft.visit, null, Collections.emptyMap());
        assertEquals(PrEPSuppliedAppointment.Decision.UNADMITTED_ELAPSED_WINDOW,
                oldDraft.evaluate(entered, null).requireElapsedAdmission(oldDraft.visit).getDecision());
    }

    @Test
    public void admissionCannotMoveToAnotherVisitOrDispensingPair() {
        LocalDate entered = new LocalDate(2026, 12, 15);
        Fixture changed = new Fixture("len", "10-11-2026", "29", "16-12-2026");
        changed.visit.setCreatedAt(java.util.Date.from(Instant.parse("2026-12-15T09:00:00Z")));
        for (String marker : List.of("visit|2026-12-15|2026-11-10|30",
                "foreign|2026-12-15|2026-11-10|29", "visit|2026-12-14|2026-11-10|29")) {
            changed.event.addDetails(PrEPSuppliedAppointment.ELAPSED_ADMISSION, marker);
            changed.persist();
            assertEquals(PrEPSuppliedAppointment.Decision.UNADMITTED_ELAPSED_WINDOW,
                    changed.evaluate(entered, null).requireElapsedAdmission(changed.visit).getDecision());
        }
    }

    static final class Fixture {
        final Visit visit = new Visit();
        final Event event = new Event();
        final Map<String, List<VisitDetail>> details = new HashMap<>();

        Fixture(String drug, String date, String days, String appointment) {
            this("continuing", drug, date, days, appointment, null);
        }

        private Fixture(String status, String drug, String date, String days, String appointment, String referral) {
            event.setBaseEntityId("client");
            event.setFormSubmissionId("submission");
            event.setEventType(PrEP_FOLLOWUP_VISIT);
            add(event, "prep_status", status, status);
            add(event, "prep_drug_offered", drug, drug);
            if (date != null) {
                add(event, "prep_dispensing_date", date, PrEPScreeningHivHistory.parseFormDate(date).toString());
            }
            add(event, "prep_days_supplied", days, days);
            add(event, "services_and_referral", referral, referral);
            if (appointment != null) {
                add(event, "next_visit_date", appointment, PrEPScreeningHivHistory.parseFormDate(appointment).toString());
            }
            visit.setBaseEntityId("client");
            visit.setVisitId("visit");
            visit.setFormSubmissionId("submission");
            visit.setVisitType(PrEP_FOLLOWUP_VISIT);
            visit.setProcessed(false);
            persist();
        }

        static Fixture stockOut(String status, String referral, String appointment) {
            return new Fixture(status, null, null, null, appointment, referral);
        }

        void persist() {
            visit.setJson(GSON.toJson(event));
            visit.setPreProcessedJson(visit.getJson());
        }

        private void add(Event event, String key, String raw, String normalized) {
            if (raw != null) {
                Obs obs = new Obs("concept", "text", key, "", Collections.singletonList(raw),
                        Collections.emptyList(), null, key);
                event.addObs(obs);
                VisitDetail detail = new VisitDetail();
                detail.setVisitId("visit");
                detail.setVisitKey(key);
                detail.setVisitDetailsId(key + "-detail");
                detail.setDetails(normalized);
                detail.setJsonDetails(GSON.toJson(obs));
                details.put(key, new ArrayList<>(Collections.singletonList(detail)));
            }
        }

        PrEPSuppliedAppointment appointment() {
            return PrEPSuppliedAppointment.fromSavedDraft(visit, details, "client", "visit", "submission", CLINIC_DAY);
        }

        PrEPSuppliedAppointment evaluate(LocalDate day, PrEPSuppliedAppointment.StockOutEvidence evidence) {
            return PrEPSuppliedAppointment.evaluateSavedDraft(visit, details, "client", "visit", "submission", day,
                    evidence);
        }
    }
}
