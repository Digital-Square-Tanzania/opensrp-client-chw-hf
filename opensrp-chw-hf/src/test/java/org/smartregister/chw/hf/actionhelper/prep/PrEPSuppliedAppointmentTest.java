package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import com.google.gson.Gson;

import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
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
    public void leavesInvalidDurationMissingMedicineAndEarlierSupplyUnresolved() {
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

    private static final class Fixture {
        final Visit visit = new Visit();
        final Map<String, List<VisitDetail>> details = new HashMap<>();

        Fixture(String drug, String date, String days, String appointment) {
            Event event = new Event();
            event.setBaseEntityId("client");
            event.setFormSubmissionId("submission");
            event.setEventType(PrEP_FOLLOWUP_VISIT);
            add(event, "prep_status", "continuing", "continuing");
            add(event, "prep_drug_offered", drug, drug);
            add(event, "prep_dispensing_date", date, PrEPScreeningHivHistory.parseFormDate(date).toString());
            add(event, "prep_days_supplied", days, days);
            if (appointment != null) {
                add(event, "next_visit_date", appointment, PrEPScreeningHivHistory.parseFormDate(appointment).toString());
            }
            visit.setBaseEntityId("client");
            visit.setVisitId("visit");
            visit.setFormSubmissionId("submission");
            visit.setVisitType(PrEP_FOLLOWUP_VISIT);
            visit.setProcessed(false);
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
    }
}
