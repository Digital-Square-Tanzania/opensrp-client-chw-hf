package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.DATE;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.DAYS;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing.DRUG;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/** Appointment decisions for an exact saved ordinary PrEP visit. */
public final class PrEPSuppliedAppointment {
    public static final String DATE_FIELD = "next_visit_date";
    public static final String GUIDANCE_FIELD = "prep_appointment_guidance";
    public static final String CLINIC_DAY = "prep_supplied_appointment_day";
    public static final String ELAPSED_ADMISSION = "prep_elapsed_appointment_admission_v1";
    private static final String ELAPSED_GUIDANCE = "prep_elapsed_appointment_guidance";
    private static final String RANGE_ERROR = "prep_supplied_appointment_range_error";
    private static final String FUTURE_ERROR = "next_visit_date_future";
    private static final String STATUS = "prep_status";
    private static final String REFERRAL = "services_and_referral";
    private static final List<String> REFERRAL_CODES = Arrays.asList(
            "rch", "psychosocial", "legal_service", "iga1", "pep", "sti", "vaccination", "other");
    private static final List<String> SUPPLY_FIELDS = Arrays.asList(
            DRUG, DATE, DAYS, PrEPDispensing.PILLS, PrEPDispensing.OTHER_DRUG);
    private static final DateTimeFormatter FORM_DATE = DateTimeFormat.forPattern("dd-MM-yyyy");
    private static final Gson GSON = new Gson();

    public enum Decision {
        SUPPLIED(null),
        STOCK_OUT(null),
        STOCK_OUT_REFERRAL_PENDING(null),
        ELAPSED_WINDOW(null),
        CORRECT_SUPPLY("prep_appointment_correct_supply"),
        INCOMPLETE_STOCK_OUT("prep_appointment_correct_stock_out"),
        WINDOW_ENDS_TODAY("prep_appointment_elapsed_window"),
        UNADMITTED_ELAPSED_WINDOW("prep_appointment_elapsed_window");

        private final String guidanceKey;

        Decision(String guidanceKey) {
            this.guidanceKey = guidanceKey;
        }
    }

    private final Decision decision;
    private final LocalDate clinicDay;
    private final LocalDate actualDay;
    private final PrEPAppointmentWindow window;
    private final String days;
    private final String savedDate;
    private final boolean initiationOwnsDate;
    /** Facts proved by the capture caller for this exact saved submission and clinic day. */
    public static final class StockOutEvidence {
        private final String clientId;
        private final String visitId;
        private final String encounterType;
        private final String submissionId;
        private final LocalDate clinicDay;
        private final boolean acceptedInjectableOnly;
        private final boolean lenStockOut;
        private final boolean noMedicineSupplied;
        private final String providerReferralCode;
        private final String providerSavedFollowUpDate;

        /** The follow-up date is present only after provider Save under this same stock-out outcome. */
        public StockOutEvidence(String clientId, String visitId, String encounterType, String submissionId,
                                LocalDate clinicDay, boolean acceptedInjectableOnly, boolean lenStockOut,
                                boolean noMedicineSupplied, String providerReferralCode,
                                String providerSavedFollowUpDate) {
            this.clientId = clientId;
            this.visitId = visitId;
            this.encounterType = encounterType;
            this.submissionId = submissionId;
            this.clinicDay = clinicDay;
            this.acceptedInjectableOnly = acceptedInjectableOnly;
            this.lenStockOut = lenStockOut;
            this.noMedicineSupplied = noMedicineSupplied;
            this.providerReferralCode = providerReferralCode;
            this.providerSavedFollowUpDate = providerSavedFollowUpDate;
        }

        private boolean appliesTo(Visit draft, LocalDate day) {
            return draft.getBaseEntityId().equals(clientId) && draft.getVisitId().equals(visitId)
                    && draft.getVisitType().equals(encounterType) && draft.getFormSubmissionId().equals(submissionId)
                    && day.equals(clinicDay);
        }
    }


    private PrEPSuppliedAppointment(Decision decision, LocalDate clinicDay, LocalDate actualDay,
                                   PrEPAppointmentWindow window, String days, String savedDate,
                                   boolean initiationOwnsDate) {
        this.decision = decision;
        this.clinicDay = clinicDay;
        this.actualDay = actualDay;
        this.window = window;
        this.days = days;
        this.savedDate = savedDate;
        this.initiationOwnsDate = initiationOwnsDate;
    }

    /**
     * Compatibility for the existing same-day writer. Use evaluateSavedDraft for the full decision.
     */
    public static PrEPSuppliedAppointment fromSavedDraft(Visit draft, Map<String, List<VisitDetail>> details,
                                                        String client, String visit, String submission,
                                                        LocalDate clinicDay) {
        PrEPSuppliedAppointment result = evaluateSavedDraft(draft, details, client, visit, submission, clinicDay, null);
        return result != null && result.decision == Decision.SUPPLIED && result.actualDay.equals(clinicDay)
                ? result : null;
    }

    /**
     * The caller resolves the unique active ordinary draft and reads details from its exact saved
     * submission. Stock-out evidence comes from persisted explicit choices and provider referral
     * confirmation. A referral suggested by a different visit does not qualify.
     *
     * @return the applicable appointment decision, or null when no Part 27 branch is proved
     */
    public static PrEPSuppliedAppointment evaluateSavedDraft(Visit draft, Map<String, List<VisitDetail>> details,
            String client, String visit, String submission, LocalDate clinicDay, StockOutEvidence stockOut) {
        if (draft == null || details == null || clinicDay == null || StringUtils.isAnyBlank(client, visit, submission)
                || !client.equals(draft.getBaseEntityId()) || !visit.equals(draft.getVisitId())
                || !submission.equals(draft.getFormSubmissionId()) || !PrEP_FOLLOWUP_VISIT.equals(draft.getVisitType())
                || !Boolean.FALSE.equals(draft.getProcessed())) {
            return null;
        }

        boolean explicitNoSupply = stockOut != null && stockOut.noMedicineSupplied && stockOut.appliesTo(draft, clinicDay);
        try {
            JsonObject canonical = GSON.fromJson(draft.getJson(), JsonObject.class);
            JsonObject pending = GSON.fromJson(draft.getPreProcessedJson(), JsonObject.class);
            Event event = GSON.fromJson(canonical, Event.class);
            Event staged = GSON.fromJson(pending, Event.class);
            boolean supplyFields = SUPPLY_FIELDS.stream().anyMatch(field ->
                    details.containsKey(field) || hasObservation(event, field) || hasObservation(staged, field));
            String status = value(codedAnswer(event, STATUS));
            boolean dispensingClaimed = supplyFields || claimsDispensing(event) || claimsDispensing(staged)
                    || detailClaims(details, STATUS, PrEPSuppliedAppointment::isDispensingStatus);
            if (!explicitNoSupply && !dispensingClaimed) {
                return null;
            }
            Decision correction = explicitNoSupply && !supplyFields
                    ? Decision.INCOMPLETE_STOCK_OUT : Decision.CORRECT_SUPPLY;
            if (!matchesSnapshot(event, canonical, pending, client, submission)
                    || !matchesDetail(draft, details, codedAnswer(event, STATUS), STATUS)) {
                return blocked(correction, clinicDay);
            }

            Obs appointment = codedAnswer(event, DATE_FIELD);
            String savedDate = matchesDetail(draft, details, appointment, DATE_FIELD) ? value(appointment) : null;
            if (explicitNoSupply) {
                if (supplyFields) {
                    return blocked(Decision.CORRECT_SUPPLY, clinicDay);
                }
                if ("discontinued_quit".equals(status) || "not_initiated".equals(status)) {
                    return null;
                }
                if (!"continuing".equals(status) || !stockOut.acceptedInjectableOnly || !stockOut.lenStockOut
                        || hasOralPreference(event, details)) {
                    return blocked(Decision.INCOMPLETE_STOCK_OUT, clinicDay);
                }
                if (!matchesProviderReferral(draft, details, event, stockOut.providerReferralCode)) {
                    return blocked(Decision.STOCK_OUT_REFERRAL_PENDING, clinicDay);
                }
                String stockOutDate = Objects.equals(savedDate, stockOut.providerSavedFollowUpDate) ? savedDate : null;
                return new PrEPSuppliedAppointment(Decision.STOCK_OUT, clinicDay, null, null, null, stockOutDate, false);
            }

            LocalDate actualDay = actualDay(event);
            String days = value(codedAnswer(event, DAYS));
            PrEPAppointmentWindow window = supplyWindow(event, actualDay, clinicDay, days);
            if (window == null || !matchesSupplyDetails(draft, details, event)) {
                return blocked(Decision.CORRECT_SUPPLY, clinicDay);
            }
            Decision outcome = Decision.SUPPLIED;
            boolean initiationOwnsDate = PrEPOralSupply.usesWindow(event);
            if (!initiationOwnsDate && window.getLatestDate().isBefore(clinicDay)) {
                outcome = Decision.ELAPSED_WINDOW;
            } else if (!window.hasSelectableDate()) {
                // The last calendar date is today, so the original window has not fully passed.
                outcome = Decision.WINDOW_ENDS_TODAY;
            }
            return new PrEPSuppliedAppointment(outcome, clinicDay, actualDay, window, days, savedDate, initiationOwnsDate);
        } catch (RuntimeException e) {
            return blocked(explicitNoSupply ? Decision.INCOMPLETE_STOCK_OUT : Decision.CORRECT_SUPPLY, clinicDay);
        }
    }

    /** Apply the ordinary writer's admission proof; older visits retain their recorded appointment. */
    public PrEPSuppliedAppointment requireElapsedAdmission(Visit visit) {
        if (decision != Decision.ELAPSED_WINDOW || hasElapsedAdmission(visit)) {
            return this;
        }
        return new PrEPSuppliedAppointment(Decision.UNADMITTED_ELAPSED_WINDOW,
                clinicDay, actualDay, window, days, savedDate, false);
    }

    /** Only Initiation Save may admit an exact new draft that has never recorded an appointment. */
    public void recordElapsedAdmission(Visit replacement, Visit previous,
                                       Map<String, List<VisitDetail>> previousDetails) throws JSONException {
        JSONObject canonical = new JSONObject(replacement.getJson());
        JSONObject pending = new JSONObject(replacement.getPreProcessedJson());
        JSONObject canonicalDetails = canonical.optJSONObject("details");
        JSONObject pendingDetails = pending.optJSONObject("details");
        if (decision == Decision.ELAPSED_WINDOW && hasElapsedAdmission(replacement)) {
            return;
        }
        if (canonicalDetails != null) {
            canonicalDetails.remove(ELAPSED_ADMISSION);
        }
        if (pendingDetails != null) {
            pendingDetails.remove(ELAPSED_ADMISSION);
        }
        if (decision == Decision.ELAPSED_WINDOW && createdOnClinicDay(replacement, clinicDay)
                && (previous == null || replacement.getVisitId().equals(previous.getVisitId())
                    && replacement.getBaseEntityId().equals(previous.getBaseEntityId())
                    && previousHadNoAppointment(previous, previousDetails))) {
            if (canonicalDetails == null) {
                canonicalDetails = new JSONObject();
                canonical.put("details", canonicalDetails);
            }
            if (pendingDetails == null) {
                pendingDetails = new JSONObject();
                pending.put("details", pendingDetails);
            }
            String admission = elapsedAdmission(replacement);
            canonicalDetails.put(ELAPSED_ADMISSION, admission);
            pendingDetails.put(ELAPSED_ADMISSION, admission);
        }
        replacement.setJson(canonical.toString());
        replacement.setPreProcessedJson(pending.toString());
    }

    private static boolean previousHadNoAppointment(Visit previous, Map<String, List<VisitDetail>> details) {
        try {
            JsonObject canonical = GSON.fromJson(previous.getJson(), JsonObject.class);
            JsonObject pending = GSON.fromJson(previous.getPreProcessedJson(), JsonObject.class);
            Event event = GSON.fromJson(canonical, Event.class);
            return matchesSnapshot(event, canonical, pending, previous.getBaseEntityId(), previous.getFormSubmissionId())
                    && !details.containsKey(DATE_FIELD) && !hasObservation(event, DATE_FIELD);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean hasElapsedAdmission(Visit visit) {
        if (!createdOnClinicDay(visit, clinicDay)) {
            return false;
        }
        Event event = GSON.fromJson(visit.getJson(), Event.class);
        return event.getDetails() != null && elapsedAdmission(visit).equals(event.getDetails().get(ELAPSED_ADMISSION));
    }

    private String elapsedAdmission(Visit visit) {
        return visit.getVisitId() + "|" + clinicDay + "|" + actualDay + "|" + days;
    }

    private static boolean createdOnClinicDay(Visit visit, LocalDate day) {
        return visit != null && visit.getCreatedAt() != null
                && day.equals(PrEPScreeningHivHistory.clinicDay(visit.getCreatedAt().getTime()));
    }

    /** The processing receipt must queue the same admitted appointment as the submitted visit. */
    public static void verifyElapsedProcessing(Visit submitted, Map<String, List<VisitDetail>> details, Event primary) {
        LocalDate entryDay = PrEPScreeningHivHistory.clinicDay(submitted.getDate().getTime());
        PrEPSuppliedAppointment saved = evaluateSavedDraft(submitted, details, submitted.getBaseEntityId(),
                submitted.getVisitId(), submitted.getFormSubmissionId(), entryDay, null);
        if (saved == null || saved.decision != Decision.ELAPSED_WINDOW || !saved.hasElapsedAdmission(submitted)
                || !saved.hasSavedDate() || primary.getDetails() == null
                || !saved.elapsedAdmission(submitted).equals(primary.getDetails().get(ELAPSED_ADMISSION))
                || !submitted.getBaseEntityId().equals(primary.getBaseEntityId())
                || !submitted.getFormSubmissionId().equals(primary.getFormSubmissionId())
                || !PrEP_FOLLOWUP_VISIT.equals(primary.getEventType())
                || !saved.actualDay.equals(actualDay(primary))
                || !saved.days.equals(value(codedAnswer(primary, DAYS)))
                || !saved.savedDate.equals(value(codedAnswer(primary, DATE_FIELD)))) {
            throw new IllegalStateException("The submitted late PrEP appointment or its evidence changed");
        }
    }

    public static boolean hasElapsedAdmissionMarker(Event event) {
        return event != null && event.getDetails() != null && event.getDetails().containsKey(ELAPSED_ADMISSION);
    }

    /** Rebuild the recorded range from the selected row as it was entered, without today's clock. */
    public static PrEPSuppliedAppointment readElapsedHistory(Visit visit) {
        if (visit == null || visit.getCreatedAt() == null || visit.getVisitDetails() == null
                || !PrEP_FOLLOWUP_VISIT.equals(visit.getVisitType())) {
            return null;
        }
        try {
            Event event = GSON.fromJson(visit.getJson(), Event.class);
            if (event == null || StringUtils.isAnyBlank(visit.getBaseEntityId(), visit.getVisitId(),
                    visit.getFormSubmissionId()) || !visit.getBaseEntityId().equals(event.getBaseEntityId())
                    || !visit.getFormSubmissionId().equals(event.getFormSubmissionId())
                    || !PrEP_FOLLOWUP_VISIT.equals(event.getEventType())
                    || !matchesDetail(visit, visit.getVisitDetails(), codedAnswer(event, STATUS), STATUS)
                    || !matchesSupplyDetails(visit, visit.getVisitDetails(), event)) {
                return null;
            }
            LocalDate entered = PrEPScreeningHivHistory.clinicDay(visit.getCreatedAt().getTime());
            LocalDate dispensed = actualDay(event);
            String duration = value(codedAnswer(event, DAYS));
            PrEPAppointmentWindow range = supplyWindow(event, dispensed, entered, duration);
            Obs appointment = codedAnswer(event, DATE_FIELD);
            if (range == null || !range.getLatestDate().isBefore(entered)
                    || !matchesDetail(visit, visit.getVisitDetails(), appointment, DATE_FIELD)) {
                return null;
            }
            PrEPSuppliedAppointment recorded = new PrEPSuppliedAppointment(
                    Decision.ELAPSED_WINDOW, entered, dispensed, range, duration, value(appointment), false);
            return recorded.hasElapsedAdmission(visit) ? recorded : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static PrEPSuppliedAppointment blocked(Decision decision, LocalDate clinicDay) {
        return new PrEPSuppliedAppointment(decision, clinicDay, null, null, null, null, false);
    }

    private static boolean matchesSnapshot(Event event, JsonObject canonical, JsonObject pending,
                                           String client, String submission) {
        return event != null && pending != null && client.equals(event.getBaseEntityId())
                && submission.equals(event.getFormSubmissionId()) && PrEP_FOLLOWUP_VISIT.equals(event.getEventType())
                && Arrays.asList("baseEntityId", "eventType", "formSubmissionId", "obs", "details").stream()
                        .allMatch(field -> Objects.equals(canonical.get(field), pending.get(field)));
    }

    /** Validates the same-day fields of an ordinary Initiation result before it is saved. */
    public static boolean hasSameDaySupply(Event event, LocalDate clinicDay) {
        return clinicDay != null && clinicDay.equals(actualDay(event)) && hasValidSupply(event, clinicDay);
    }

    /** Checks the returned Initiation values before writing. Use evaluateSavedDraft for persisted provenance. */
    public static boolean hasValidSupply(Event event, LocalDate clinicDay) {
        return supplyWindow(event, actualDay(event), clinicDay, value(codedAnswer(event, DAYS))) != null;
    }

    private static PrEPAppointmentWindow supplyWindow(Event event, LocalDate actualDay, LocalDate clinicDay, String days) {
        if (!isDispensingStatus(value(codedAnswer(event, STATUS)))) {
            return null;
        }
        String medicine = PrEPDispensing.clinicalMedicine(value(codedAnswer(event, DRUG)));
        String other = value(codedAnswer(event, PrEPDispensing.OTHER_DRUG));
        if ("other_drugs".equals(medicine) ? other == null : hasObservation(event, PrEPDispensing.OTHER_DRUG)
                || !("tdf_ftc".equals(medicine) || PrEPDispensing.LEN.equals(medicine))) {
            return null;
        }
        return PrEPOralSupply.usesWindow(event) ? PrEPOralSupply.window(event, clinicDay)
                : PrEPAppointmentWindow.fromSavedSupply(actualDay, clinicDay, days);
    }

    private static LocalDate actualDay(Event event) {
        return PrEPScreeningHivHistory.parseFormDate(value(codedAnswer(event, DATE)));
    }

    private static boolean matchesSupplyDetails(Visit draft, Map<String, List<VisitDetail>> details, Event event) {
        for (String field : Arrays.asList(DRUG, DATE, DAYS)) {
            if (!matchesDetail(draft, details, codedAnswer(event, field), field)) {
                return false;
            }
        }
        if (PrEPOralSupply.usesWindow(event)) {
            String route = PrEPOralDispensing.ROUTE;
            if (!matchesDetail(draft, details, codedAnswer(event, route), route)) {
                return false;
            }
            for (String field : PrEPOralSupply.ANSWERS) {
                if ((hasObservation(event, field) || details.containsKey(field))
                        && !matchesDetail(draft, details, codedAnswer(event, field), field)) {
                    return false;
                }
            }
        }
        String other = PrEPDispensing.OTHER_DRUG;
        return "other_drugs".equals(value(codedAnswer(event, DRUG)))
                ? matchesDetail(draft, details, codedAnswer(event, other), other) : !details.containsKey(other);
    }

    private static boolean isDispensingStatus(Object status) {
        return "initiated".equals(status) || "continuing".equals(status) || "re_start".equals(status);
    }

    private static boolean claimsDispensing(Event event) {
        return event != null && event.getObs() != null && event.getObs().stream().anyMatch(obs ->
                matchesField(obs, STATUS) && obs.getValues() != null
                        && obs.getValues().stream().anyMatch(PrEPSuppliedAppointment::isDispensingStatus));
    }

    private static boolean hasObservation(Event event, String field) {
        return event != null && event.getObs() != null
                && event.getObs().stream().anyMatch(obs -> matchesField(obs, field));
    }

    private static boolean hasOralPreference(Event event, Map<String, List<VisitDetail>> details) {
        String field = "prep_preferred_type";
        return (event.getObs() != null && event.getObs().stream().anyMatch(obs ->
                matchesField(obs, field) && obs.getValues() != null && obs.getValues().contains("oral_prep")))
                || detailClaims(details, field, "oral_prep"::equals);
    }

    private static boolean detailClaims(Map<String, List<VisitDetail>> details, String field,
                                       Predicate<String> matches) {
        List<VisitDetail> rows = details.get(field);
        return rows != null && rows.stream().anyMatch(row -> row != null && matches.test(row.getDetails()));
    }

    private static boolean matchesProviderReferral(Visit draft, Map<String, List<VisitDetail>> details,
                                                   Event event, String providerCode) {
        Obs referral = codedAnswer(event, REFERRAL);
        List<Object> codes = referral == null ? null : referral.getValues();
        if (providerCode == null || codes == null || !codes.contains(providerCode) || !REFERRAL_CODES.containsAll(codes)
                || new HashSet<>(codes).size() != codes.size()
                || !matchesDetail(draft, details, referral, REFERRAL, KvpJsonFormUtils.cleanString(codes.toString()))) {
            return false;
        }
        return (!codes.contains("other") || matchesDetail(draft, details,
                codedAnswer(event, "services_and_referral_other"), "services_and_referral_other"))
                && (!codes.contains("vaccination") || matchesDetail(draft, details,
                codedAnswer(event, "vaccination"), "vaccination"));
    }

    public Decision getDecision() {
        return decision;
    }

    /** Reuse the form bundle's localized correction message for the ordinary Submit outcome. */
    public String getCorrectionKey() {
        return decision.guidanceKey;
    }

    public LocalDate getActualDispensingDay() {
        return actualDay;
    }

    /** Returns the verified Part 21 duration in its saved form. */
    public String getDaysSupplied() {
        return days;
    }

    public LocalDate getOriginalWindowStart() {
        return window == null ? null : window.getOriginalEarliestDate();
    }

    public LocalDate getOriginalWindowEnd() {
        return window == null ? null : window.getLatestDate();
    }

    /** Validates the returned date from an already scoped Other Services card. */
    public boolean allows(Event card) {
        return allows(value(codedAnswer(card, DATE_FIELD)));
    }

    public boolean allows(String date) {
        LocalDate enteredDate = PrEPScreeningHivHistory.parseFormDate(date);
        return requiresFutureDate() ? enteredDate != null && enteredDate.isAfter(clinicDay)
                : decision == Decision.SUPPLIED && window.allows(enteredDate);
    }

    public boolean isStockOut() {
        return decision == Decision.STOCK_OUT || decision == Decision.STOCK_OUT_REFERRAL_PENDING;
    }

    private boolean requiresFutureDate() {
        return isStockOut() || decision == Decision.ELAPSED_WINDOW;
    }

    /** Returns the exact saved appointment in form format, independent of current date validation. */
    public String getVerifiedSavedAppointment() {
        return savedDate;
    }

    public boolean hasSavedDate() {
        return allows(savedDate);
    }

    public boolean initiationOwnsDate() {
        return initiationOwnsDate;
    }

    public void prepareOtherServices(JSONObject form) throws JSONException {
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        if (initiationOwnsDate) {
            removeField(fields, DATE_FIELD);
            removeField(fields, GUIDANCE_FIELD);
            return;
        }
        JSONObject appointment = getFieldJSONObject(fields, DATE_FIELD);
        JSONObject guidance = getFieldJSONObject(fields, GUIDANCE_FIELD);
        JSONObject global = form.getJSONObject("global");
        if ((decision != Decision.SUPPLIED && guidance == null)
                || (decision.guidanceKey == null && appointment == null)) {
            throw new JSONException("Missing PrEP appointment fields in Other Services");
        }
        if (decision.guidanceKey != null) {
            guidance.put("text", global.getString(decision.guidanceKey));
            removeField(fields, DATE_FIELD);
            return;
        }
        if (requiresFutureDate()) {
            if (isStockOut()) {
                guidance.put("text", global.getString("prep_stock_out_appointment_guidance"));
            } else if (decision == Decision.ELAPSED_WINDOW) {
                guidance.put("text", global.getString(ELAPSED_GUIDANCE)
                        .replace("{min}", format(getOriginalWindowStart()))
                        .replace("{max}", format(getOriginalWindowEnd())));
            }
            appointment.remove("max_date");
            appointment.remove("value");
            appointment.put("min_date", format(clinicDay.plusDays(1)))
                    .put("constraints", new JSONArray().put(
                            dateConstraint("greaterThan", format(clinicDay), global.getString(FUTURE_ERROR))));
            if (hasSavedDate()) {
                appointment.put("value", savedDate);
            }
            return;
        }
        String earliest = FORM_DATE.print(window.getEarliestDate());
        String latest = FORM_DATE.print(window.getLatestDate());
        String suggested = FORM_DATE.print(window.getSuggestedDate());
        String error = global.getString(RANGE_ERROR);
        appointment.remove("value");
        if (hasSavedDate() || window.allows(window.getSuggestedDate())) {
            appointment.put("value", hasSavedDate() ? savedDate : suggested);
        }
        appointment.put("min_date", earliest).put("max_date", latest)
                .put("constraints", new JSONArray()
                        .put(dateConstraint("greaterThanEqualTo", earliest, error))
                        .put(dateConstraint("lessThanEqualTo", latest, error)));
        removeField(fields, GUIDANCE_FIELD);
    }

    private static void removeField(JSONArray fields, String key) throws JSONException {
        for (int i = fields.length() - 1; i >= 0; i--) {
            if (key.equals(fields.getJSONObject(i).optString("key"))) {
                fields.remove(i);
            }
        }
    }

    public static String format(LocalDate date) {
        return FORM_DATE.print(date);
    }

    /** Use the processed visit's dispensing window even when the appointment is now in the past. */
    public static void prepareHistoryDate(JSONObject initiation, Event stored, LocalDate serviceDay) throws JSONException {
        String saved = PrEPDispensing.value(stored, DATE_FIELD);
        PrEPAppointmentWindow window;
        if (PrEPOralSupply.usesWindow(stored)) {
            window = PrEPOralSupply.window(stored, serviceDay);
            if (PrEPOralSupply.usesNonOralWindow(stored)) {
                // Reopen the same calendar against the visit day, even after the window has elapsed.
                initiation.getJSONObject("global").put(PrEPOralSupply.ENABLED, true).put(CLINIC_DAY, format(serviceDay));
                return;
            }
        } else if (PrEPDispensing.isDispensing(stored) && !PrEPLenStockOut.claimsNoSupply(stored)
                && PrEPDispensing.LEN.equals(PrEPDispensing.clinicalMedicine(PrEPDispensing.value(stored, DRUG)))) {
            JSONObject global = initiation.getJSONObject("global");
            String date = PrEPDispensing.value(stored, DATE);
            String days = PrEPDispensing.value(stored, DAYS);
            if (global.has(PrEPLenHistoryAppointment.SERVICE_DAY)) {
                // Reopening an already saved local edit must use the three staged answers together.
                JSONArray fields = initiation.getJSONObject("step2").getJSONArray("fields");
                date = getFieldJSONObject(fields, DATE).optString("value");
                days = getFieldJSONObject(fields, DAYS).optString("value");
                saved = getFieldJSONObject(fields, DATE_FIELD).optString("value");
            }
            window = PrEPLenHistoryAppointment.window(serviceDay, date, days);
            if (window != null) {
                global.put(PrEPLenHistoryAppointment.SERVICE_DAY, format(serviceDay));
            }
        } else {
            return;
        }
        if (window == null || !window.allows(PrEPScreeningHivHistory.parseFormDate(saved))) {
            return;
        }
        JSONObject field = getFieldJSONObject(initiation.getJSONObject("step2").getJSONArray("fields"), DATE_FIELD);
        String error = field.getJSONArray("constraints").getJSONObject(0).getString("err");
        field.put("value", saved).put("min_date", format(window.getEarliestDate()))
                .put("max_date", format(window.getLatestDate())).put("constraints", historyConstraints(window, error));
    }

    static JSONArray historyConstraints(PrEPAppointmentWindow window, String error) throws JSONException {
        return new JSONArray()
                .put(dateConstraint("greaterThanEqualTo", format(window.getEarliestDate()), error))
                .put(dateConstraint("lessThanEqualTo", format(window.getLatestDate()), error));
    }

    private static JSONObject dateConstraint(String comparison, String date, String error) throws JSONException {
        return new JSONObject().put("type", "date").put("ex", comparison + "(., \"" + date + "\")").put("err", error);
    }

    static boolean matchesDetail(Visit draft, Map<String, List<VisitDetail>> details, Obs observation,
                                 String field) {
        String raw = value(observation);
        if (DATE.equals(field) || DATE_FIELD.equals(field)) {
            LocalDate date = PrEPScreeningHivHistory.parseFormDate(raw);
            raw = date == null ? null : date.toString();
        }
        return matchesDetail(draft, details, observation, field, raw);
    }

    private static boolean matchesDetail(Visit draft, Map<String, List<VisitDetail>> details, Obs observation,
                                         String field, String normalized) {
        List<VisitDetail> rows = details.get(field);
        VisitDetail row = rows != null && rows.size() == 1 ? rows.get(0) : null;
        if (observation == null || row == null || normalized == null || !normalized.equals(row.getDetails())
                || !field.equals(row.getVisitKey()) || !draft.getVisitId().equals(row.getVisitId())
                || StringUtils.isBlank(row.getVisitDetailsId())
                || (row.getBaseEntityId() != null && !draft.getBaseEntityId().equals(row.getBaseEntityId()))) {
            return false;
        }
        try {
            return GSON.toJsonTree(observation).equals(GSON.fromJson(row.getJsonDetails(), JsonObject.class));
        } catch (JsonParseException e) {
            return false;
        }
    }

    static Obs codedAnswer(Event event, String field) {
        Obs selected = null;
        if (event == null || event.getObs() == null) {
            return null;
        }
        for (Obs obs : event.getObs()) {
            if (matchesField(obs, field)) {
                if (selected != null || !field.equals(obs.getFormSubmissionField()) || !field.equals(obs.getFieldCode())
                        || !"concept".equals(obs.getFieldType())) {
                    return null;
                }
                selected = obs;
            }
        }
        return selected;
    }

    private static boolean matchesField(Obs observation, String field) {
        return observation != null && (field.equalsIgnoreCase(observation.getFormSubmissionField())
                || field.equalsIgnoreCase(observation.getFieldCode()));
    }

    static String value(Obs obs) {
        if (obs == null || obs.getValues() == null || obs.getValues().size() != 1
                || !(obs.getValues().get(0) instanceof String)) {
            return null;
        }
        String raw = (String) obs.getValues().get(0);
        return StringUtils.isNotBlank(raw) ? raw : null;
    }
}
