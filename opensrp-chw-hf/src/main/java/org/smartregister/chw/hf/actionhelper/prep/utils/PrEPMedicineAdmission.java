package org.smartregister.chw.hf.actionhelper.prep.utils;

import org.joda.time.LocalDate;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

/** The local decision committed with the exact submitted medicine outcome. */
public final class PrEPMedicineAdmission {
    private static final String STATUS = "prep_status";
    private static final String TYPE = "prep_medicine_submit_admission_v1";

    public final LocalDate clinicDay;
    public final boolean injectableOnly;

    private PrEPMedicineAdmission(LocalDate clinicDay, boolean injectableOnly) {
        this.clinicDay = clinicDay;
        this.injectableOnly = injectableOnly;
    }

    public static void record(Visit visit, Event event, LocalDate clinicDay, boolean injectableOnly)
            throws JSONException {
        Map<String, List<VisitDetail>> details = visit.getVisitDetails();
        List<VisitDetail> status = details.getOrDefault(STATUS, Collections.emptyList());
        if (!PrEPSuppliedAppointment.matchesDetail(visit, details,
                PrEPSuppliedAppointment.codedAnswer(event, STATUS), STATUS)) {
            throw invalid(null);
        }

        VisitDetail detail = status.get(0);
        if (detail.getPreProcessedType() != null && !detail.getPreProcessedType().isEmpty()) {
            throw new IllegalStateException("Unexpected existing PrEP status proof");
        }
        // VisitRepository stores this metadata, the replacement and its Submit lock in one transaction.
        detail.setPreProcessedType(TYPE);
        detail.setPreProcessedJson(new JSONObject().put("client", visit.getBaseEntityId())
                .put("encounter", visit.getVisitType()).put("visit", visit.getVisitId())
                .put("submission", visit.getFormSubmissionId()).put("clinicDay", clinicDay.toString())
                .put("injectableOnly", injectableOnly).put("stockOut", PrEPLenStockOut.claimsNoSupply(event))
                .put("serviceInstant", visit.getDate().getTime()).put("snapshot", snapshot(visit)).toString());
        // This local staging flag distinguishes a missing new decision from an unmarked old submission.
        visit.setPreProcessedJson(new JSONObject(visit.getPreProcessedJson()).put(TYPE, true).toString());
    }

    public static PrEPMedicineAdmission read(Visit visit, Event primary, Map<String, List<VisitDetail>> details) {
        List<VisitDetail> status = details.getOrDefault(STATUS, Collections.emptyList());
        boolean recorded = status.stream().anyMatch(detail -> TYPE.equals(detail.getPreProcessedType()));
        try {
            JSONObject staged = new JSONObject(visit.getPreProcessedJson());
            if (!recorded && !staged.has(TYPE)) {
                return null;
            }
            if (!recorded || !Boolean.TRUE.equals(staged.opt(TYPE)) || status.size() != 1
                    || !PrEP_FOLLOWUP_VISIT.equals(visit.getVisitType())
                    || !visit.getVisitType().equals(primary.getEventType())
                    || !visit.getBaseEntityId().equals(primary.getBaseEntityId())
                    || !visit.getFormSubmissionId().equals(primary.getFormSubmissionId())
                    || !PrEPInitialScreeningReasons.matchesStagedEvent(visit)
                    || !PrEPSuppliedAppointment.matchesDetail(visit, details,
                            PrEPSuppliedAppointment.codedAnswer(primary, STATUS), STATUS)) {
                throw invalid(null);
            }
            JSONObject proof = new JSONObject(status.get(0).getPreProcessedJson());
            String storedDay = proof.getString("clinicDay");
            LocalDate day = LocalDate.parse(storedDay);
            Object injectableValue = proof.opt("injectableOnly");
            if (!visit.getBaseEntityId().equals(proof.opt("client"))
                    || !visit.getVisitType().equals(proof.opt("encounter"))
                    || !visit.getVisitId().equals(proof.opt("visit"))
                    || !visit.getFormSubmissionId().equals(proof.opt("submission"))
                    || visit.getDate().getTime() != proof.getLong("serviceInstant")
                    || !snapshot(visit).equals(proof.opt("snapshot"))
                    || !day.toString().equals(storedDay)
                    || day.isBefore(PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime()))
                    || !(injectableValue instanceof Boolean)
                    || !Boolean.valueOf(PrEPLenStockOut.claimsNoSupply(primary)).equals(proof.opt("stockOut"))) {
                throw invalid(null);
            }
            boolean injectableOnly = (Boolean) injectableValue;
            if (injectableOnly && PrEPScreeningInjectableRestriction.hasOralInitiationChoice(primary)) {
                throw invalid(null);
            }
            return new PrEPMedicineAdmission(day, injectableOnly);
        } catch (JSONException | IllegalArgumentException error) {
            throw invalid(error);
        }
    }

    public static void clearInheritedDecision(Visit replacement) {
        // History writes a different revision. Its existing correction and receipt rules apply.
        for (VisitDetail detail : replacement.getVisitDetails().getOrDefault(STATUS, Collections.emptyList())) {
            if (TYPE.equals(detail.getPreProcessedType())) {
                detail.setPreProcessedType(null);
                detail.setPreProcessedJson(null);
            }
        }
    }

    private static String snapshot(Visit visit) {
        try {
            return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256")
                    .digest(visit.getJson().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private static IllegalStateException invalid(Exception cause) {
        return new IllegalStateException("The submitted PrEP medicine decision does not match the selected visit", cause);
    }
}
