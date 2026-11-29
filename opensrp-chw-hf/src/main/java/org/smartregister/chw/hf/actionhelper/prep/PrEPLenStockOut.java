package org.smartregister.chw.hf.actionhelper.prep;

import android.content.Context;

import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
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

    public static void prepareReferral(JSONObject form, Event saved, Context context) throws JSONException {
        JSONObject field = new JSONObject().put("key", CONFIRM_REFERRAL)
                .put("type", "native_radio").put("openmrs_entity", "concept")
                .put("openmrs_entity_id", CONFIRM_REFERRAL)
                .put("label", "{{prep_len_stock_out_referral_confirmation}}")
                .put("options", new JSONArray()
                        .put(referralOption("yes")).put(referralOption("no")));
        if (provenReferral(saved)) {
            field.put("value", "yes");
        }
        JSONObject translation = new JSONObject().put("properties_file_name", "prep_initiation").put("field", field);
        JSONObject translated = new JSONObject(NativeFormLangUtils.getTranslatedString(translation.toString(), context));
        form.getJSONObject("step1").getJSONArray("fields").put(translated.getJSONObject("field"));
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

    private static JSONObject referralOption(String key) throws JSONException {
        return new JSONObject().put("key", key).put("openmrs_entity", "concept")
                .put("openmrs_entity_id", key).put("text", "{{prep_len_stock_out_" + key + "}}");
    }

    public static void clearOutcomeProof(Set<String> changed) {
        changed.add(REFERRAL_PROOF);
        changed.add(APPOINTMENT_PROOF);
    }

    public static void prepareOtherServicesSave(Event card, Event prior, JSONObject prepared, Set<String> changed,
                                                PrEPSuppliedAppointment decision, LocalDate today)
            throws JSONException {
        boolean confirmed = "yes".equals(single(card, CONFIRM_REFERRAL));
        boolean offered = org.smartregister.util.JsonFormUtils.getFieldJSONObject(
                prepared.getJSONObject("step1").getJSONArray("fields"), CONFIRM_REFERRAL) != null;
        clearOutcomeProof(changed);
        changed.add(APPOINTMENT);
        changed.add(CONFIRM_REFERRAL);
        card.getObs().removeIf(obs -> CONFIRM_REFERRAL.equals(obs.getFormSubmissionField())
                || REFERRAL_PROOF.equals(obs.getFormSubmissionField())
                || APPOINTMENT_PROOF.equals(obs.getFormSubmissionField()));
        if (confirmed && !offered) {
            throw new IllegalStateException("The referral confirmation was not available on this visit");
        }
        String referral = single(card, REFERRAL_SPECIFY);
        boolean sameReferral = provenReferral(prior) && referral != null
                && referral.equals(single(prior, REFERRAL_SPECIFY));
        if (confirmed && hasProviderReferral(card)) {
            add(card, REFERRAL_PROOF, referral);
            if (sameReferral && decision != null && decision.getDecision() == PrEPSuppliedAppointment.Decision.STOCK_OUT) {
                if (!decision.allows(card) || !hasFutureAppointment(card, today)) {
                    throw new IllegalArgumentException("Choose a future appointment for the confirmed referral");
                }
                add(card, APPOINTMENT_PROOF, single(card, APPOINTMENT));
                return;
            }
        }
        // A new or changed referral is committed first. Its appointment starts blank on the rebuilt card.
        card.getObs().removeIf(obs -> APPOINTMENT.equals(obs.getFormSubmissionField()));
    }

    public static PrEPSuppliedAppointment.StockOutEvidence evidence(org.smartregister.chw.kvp.domain.Visit visit,
            Event event, Map<String, List<VisitDetail>> details, boolean accepted, LocalDate today) {
        if (!claimsNoSupply(event)) {
            return null;
        }
        boolean confirmed = provenReferral(event) && matchesDetail(details, REFERRAL_PROOF, single(event, REFERRAL_PROOF))
                && matchesDetail(details, REFERRAL_SPECIFY, single(event, REFERRAL_SPECIFY));
        String followUp = single(event, APPOINTMENT_PROOF);
        boolean dated = followUp != null && followUp.equals(single(event, APPOINTMENT))
                && matchesDetail(details, APPOINTMENT_PROOF, followUp);
        return new PrEPSuppliedAppointment.StockOutEvidence(visit.getBaseEntityId(), visit.getVisitId(),
                visit.getVisitType(), visit.getFormSubmissionId(), today, accepted,
                "yes".equals(single(event, STOCK)) && matchesDetail(details, STOCK, single(event, STOCK)),
                "yes".equals(single(event, NO_SUPPLY)) && matchesDetail(details, NO_SUPPLY, single(event, NO_SUPPLY)),
                confirmed ? "other" : null, dated ? followUp : null);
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
        List<Object> selected = answers(event, REFERRALS);
        String text = single(event, REFERRAL_SPECIFY);
        return selected != null && selected.contains("other") && !selected.contains("none")
                && text != null && !text.trim().isEmpty();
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
