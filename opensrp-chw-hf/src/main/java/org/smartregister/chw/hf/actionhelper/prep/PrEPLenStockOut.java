package org.smartregister.chw.hf.actionhelper.prep;

import android.content.Context;

import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PrEPLenStockOut {
    public static final String STOCK = "prep_len_stock_out";
    public static final String NO_SUPPLY = "prep_len_no_medicine_supplied";
    private static final String CONFIRM_REFERRAL = "prep_len_confirm_provider_referral";
    private static final String REFERRAL_PROOF = "prep_len_verified_referral_detail";
    private static final String APPOINTMENT_PROOF = "prep_len_verified_follow_up";
    private static final String APPOINTMENT = "next_visit_date";
    private static final String REFERRALS = "services_and_referral";
    private static final String REFERRAL_SPECIFY = "services_and_referral_other";
    private static final Set<String> DISPENSING = new HashSet<>(Arrays.asList(PrEPDispensing.DRUG,
            PrEPDispensing.OTHER_DRUG, PrEPDispensing.PILLS, PrEPDispensing.DATE, PrEPDispensing.DAYS));

    private PrEPLenStockOut() {
    }

    public static void prepare(JSONObject form, boolean acceptedInjectableOnly) throws JSONException {
        form.getJSONObject("global").put("prep_len_stock_out_available", acceptedInjectableOnly);
    }

    private static final String ACTIVE = "prep_stock_out_referral_active";
    private static final String PREFILLED = "prep_stock_out_prefilled_referral";
    private static final String VERIFIED = "prep_stock_out_referral_verified";

    public static void prepareReferral(JSONObject form, PrEPSuppliedAppointment appointment) throws JSONException {
        JSONObject global = form.getJSONObject("global");
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        JSONObject referrals = field(fields, REFERRALS);
        JSONObject specify = field(fields, REFERRAL_SPECIFY);
        JSONObject rules = new JSONObject().put("rules-engine", new JSONObject().put("ex-rules",
                new JSONObject().put("rules-file", "prep_other_services_stock_out_relevance.yml")));
        global.put(PREFILLED, specify.optString("value").trim())
                .put(VERIFIED, appointment.getDecision() == PrEPSuppliedAppointment.Decision.STOCK_OUT);
        referrals.put("v_required", required(global.getString("prep_stock_out_referral_required")));
        specify.put("v_required", required(global.getString("prep_stock_out_referral_required")));
        field(fields, PrEPSuppliedAppointment.DATE_FIELD).put("relevance", rules);
        field(fields, PrEPSuppliedAppointment.GUIDANCE_FIELD).put("relevance", rules);
        global.put(ACTIVE, true);
    }

    private static JSONObject field(JSONArray fields, String key) throws JSONException {
        JSONObject field = org.smartregister.util.JsonFormUtils.getFieldJSONObject(fields, key);
        if (field == null) {
            throw new JSONException("Missing stock-out field " + key);
        }
        return field;
    }

    private static JSONObject required(String message) throws JSONException {
        return new JSONObject().put("value", "true").put("err", message);
    }

    public static void showHistory(JSONObject form, Event saved, Context context) throws JSONException {
        if (!isRecorded(saved)) {
            return;
        }
        JSONObject template = new JSONObject().put("properties_file_name", "prep_initiation")
                .put("text", "{{prep_len_stock_out_saved_history}}");
        String label = new JSONObject(NativeFormLangUtils.getTranslatedString(template.toString(), context))
                .getString("text");
        String referral = provenReferral(saved) ? single(saved, REFERRAL_SPECIFY) : null;
        String appointment = single(saved, APPOINTMENT_PROOF);
        if (referral != null) {
            label += " · " + android.text.TextUtils.htmlEncode(referral);
        }
        if (appointment != null && appointment.equals(single(saved, APPOINTMENT))
                && PrEPScreeningHivHistory.parseFormDate(appointment) != null) {
            label += " · " + appointment;
        }
        form.getJSONObject("step2").getJSONArray("fields").put(new JSONObject()
                .put("key", "prep_len_stock_out_history").put("type", "toaster_notes")
                .put("toaster_type", "info").put("text", label));
    }

    public static void clearOutcomeProof(Set<String> changed) {
        changed.add(REFERRAL_PROOF);
        changed.add(APPOINTMENT_PROOF);
    }

    public enum OtherServicesError { REFERRAL, ACKNOWLEDGEMENT, DATE }

    public static final class OtherServicesValidation extends IllegalArgumentException {
        public final OtherServicesError error;

        private OtherServicesValidation(OtherServicesError error) {
            super(error.name());
            this.error = error;
        }
    }

    public static void prepareOtherServicesSave(Event card, Event prior, JSONObject prepared, Set<String> changed,
                                                PrEPSuppliedAppointment decision, LocalDate today)
            throws JSONException {
        JSONObject global = prepared.optJSONObject("global");
        if (decision == null || !decision.isStockOut() || global == null || !global.optBoolean(ACTIVE)
                || !hasProviderReferral(card)) {
            throw new OtherServicesValidation(OtherServicesError.REFERRAL);
        }

        String referral = single(card, REFERRAL_SPECIFY);
        String openingReferral = global.getString(PREFILLED);
        String priorReferral = StringUtils.trimToEmpty(single(prior, REFERRAL_SPECIFY));
        boolean alreadyVerified = decision.getDecision() == PrEPSuppliedAppointment.Decision.STOCK_OUT
                && referral.trim().equals(priorReferral);
        boolean unchangedPrefill = referral.trim().equals(openingReferral) || referral.trim().equals(priorReferral);
        boolean acknowledged = "yes".equals(single(card, CONFIRM_REFERRAL));
        if (unchangedPrefill && !alreadyVerified && !acknowledged) {
            throw new OtherServicesValidation(OtherServicesError.ACKNOWLEDGEMENT);
        }
        if (!decision.allows(card) || !hasFutureAppointment(card, today)) {
            throw new OtherServicesValidation(OtherServicesError.DATE);
        }

        // Both proofs are written on the same card, after every check succeeds.
        clearOutcomeProof(changed);
        changed.add(APPOINTMENT);
        changed.add(CONFIRM_REFERRAL);
        card.getObs().removeIf(obs -> CONFIRM_REFERRAL.equals(obs.getFormSubmissionField())
                || REFERRAL_PROOF.equals(obs.getFormSubmissionField())
                || APPOINTMENT_PROOF.equals(obs.getFormSubmissionField()));
        add(card, REFERRAL_PROOF, referral);
        add(card, APPOINTMENT_PROOF, single(card, APPOINTMENT));
    }

    public static PrEPSuppliedAppointment.StockOutEvidence evidence(Visit visit, Event event,
            Map<String, List<VisitDetail>> details, boolean accepted, LocalDate today) {
        if (!claimsNoSupply(event)) {
            return null;
        }
        boolean confirmed = provenReferral(event) && linked(visit, event, details, REFERRAL_PROOF)
                && linked(visit, event, details, REFERRAL_SPECIFY);
        String followUp = single(event, APPOINTMENT_PROOF);
        boolean dated = followUp != null && followUp.equals(single(event, APPOINTMENT))
                && linked(visit, event, details, APPOINTMENT_PROOF);
        return new PrEPSuppliedAppointment.StockOutEvidence(visit.getBaseEntityId(), visit.getVisitId(),
                visit.getVisitType(), visit.getFormSubmissionId(), today, accepted,
                "yes".equals(single(event, STOCK)) && linked(visit, event, details, STOCK),
                "yes".equals(single(event, NO_SUPPLY)) && linked(visit, event, details, NO_SUPPLY),
                confirmed ? "other" : null, dated ? followUp : null);
    }

    private static boolean linked(Visit visit, Event event, Map<String, List<VisitDetail>> details, String field) {
        return PrEPSuppliedAppointment.matchesDetail(visit, details, PrEPSuppliedAppointment.codedAnswer(event, field), field);
    }

    private static boolean provenReferral(Event event) {
        String proof = single(event, REFERRAL_PROOF);
        return proof != null && proof.equals(single(event, REFERRAL_SPECIFY)) && hasProviderReferral(event);
    }

    private static void add(Event card, String field, String value) {
        card.addObs(new Obs().withFormSubmissionField(field).withFieldCode(field)
                .withFieldType("concept").withFieldDataType("text").withParentCode("").withValue(value)
                .withHumanReadableValues(Collections.emptyList()));
    }

    public static boolean prepareSave(Event card, boolean acceptedInjectableOnly, Set<String> changed) {
        changed.add(STOCK);
        changed.add(NO_SUPPLY);
        String stock = single(card, STOCK);
        String supplied = single(card, NO_SUPPLY);
        if (!"yes".equals(stock)) {
            if ("yes".equals(supplied) || stock != null && !"no".equals(stock)) {
                throw new IllegalArgumentException("Confirm the LEN stock-out before saving no supply");
            }
            card.getObs().removeIf(obs -> NO_SUPPLY.equals(obs.getFormSubmissionField()));
            return false;
        }
        if (!acceptedInjectableOnly || !"continuing".equals(single(card, "prep_status"))
                || !"yes".equals(supplied) || PrEPScreeningInjectableRestriction.hasOralInitiationChoice(card)) {
            throw new IllegalArgumentException("The stock-out does not match the accepted continuing PrEP pathway");
        }
        changed.addAll(DISPENSING);
        changed.add(APPOINTMENT);
        card.getObs().removeIf(obs -> DISPENSING.contains(obs.getFormSubmissionField())
                || APPOINTMENT.equals(obs.getFormSubmissionField()));
        return true;
    }

    public static boolean claimsNoSupply(Event event) {
        return "yes".equals(single(event, STOCK)) || "yes".equals(single(event, NO_SUPPLY));
    }

    public static boolean isRecorded(Event event) {
        if (!"yes".equals(single(event, STOCK)) || !"yes".equals(single(event, NO_SUPPLY))
                || !"continuing".equals(single(event, "prep_status"))
                || PrEPScreeningInjectableRestriction.hasOralInitiationChoice(event)) {
            return false;
        }
        for (String field : DISPENSING) {
            if (single(event, field) != null) {
                return false;
            }
        }
        return true;
    }

    public static boolean hasFutureAppointment(Event event, LocalDate today) {
        LocalDate appointment = PrEPScreeningHivHistory.parseFormDate(single(event, APPOINTMENT));
        return appointment != null && appointment.isAfter(today);
    }

    public static boolean hasProviderReferral(Event event) {
        Obs referral = PrEPSuppliedAppointment.codedAnswer(event, REFERRALS);
        List<Object> selected = referral == null ? null : referral.getValues();
        return selected != null && selected.contains("other") && !selected.contains("none")
                && StringUtils.isNotBlank(single(event, REFERRAL_SPECIFY))
                && PrEPSuppliedAppointment.codedAnswer(event, REFERRAL_SPECIFY) != null;
    }

    public static void requireVerified(Event event, boolean acceptedInjectableOnly, LocalDate today,
                                       Map<String, List<VisitDetail>> details) {
        if (!claimsNoSupply(event)) {
            return;
        }
        if (!isRecorded(event) || !acceptedInjectableOnly || !provenReferral(event)
                || !hasFutureAppointment(event, today)
                || !matchesDetail(details, REFERRAL_PROOF, single(event, REFERRAL_PROOF))
                || !matchesDetail(details, APPOINTMENT_PROOF, single(event, APPOINTMENT))
                || !single(event, APPOINTMENT).equals(single(event, APPOINTMENT_PROOF))
                || !matchesDetail(details, STOCK, single(event, STOCK))
                || !matchesDetail(details, NO_SUPPLY, single(event, NO_SUPPLY))
                || !matchesDetail(details, REFERRAL_SPECIFY, single(event, REFERRAL_SPECIFY))
                || !matchesDetail(details, APPOINTMENT, single(event, APPOINTMENT))) {
            throw new IllegalStateException("Verify no supply, record the provider referral and choose a future appointment");
        }
    }

    private static boolean matchesDetail(Map<String, List<VisitDetail>> details, String key, String raw) {
        List<VisitDetail> answers = details.get(key);
        if (raw == null || answers == null || answers.size() != 1) {
            return false;
        }
        VisitDetail saved = answers.get(0);
        if (APPOINTMENT.equals(key)) {
            LocalDate day = PrEPScreeningHivHistory.parseFormDate(raw);
            String stored = saved.getDetails();
            // Normal visit details may use the repository date format.
            return raw.equals(stored) || day != null && day.toString().equals(stored);
        }
        return raw.equals(saved.getDetails());
    }

    private static String single(Event event, String key) {
        List<Object> values = answers(event, key);
        return values != null && values.size() == 1 && values.get(0) instanceof String
                ? (String) values.get(0) : null;
    }

    private static List<Object> answers(Event event, String key) {
        List<Object> values = null;
        if (event == null || event.getObs() == null) {
            return null;
        }
        for (Obs obs : event.getObs()) {
            if (key.equals(obs.getFormSubmissionField())) {
                if (values != null || obs.getValues() == null || obs.getValues().isEmpty()) {
                    throw new IllegalArgumentException("Ambiguous stock-out evidence");
                }
                values = obs.getValues();
            }
        }
        return values;
    }
}
