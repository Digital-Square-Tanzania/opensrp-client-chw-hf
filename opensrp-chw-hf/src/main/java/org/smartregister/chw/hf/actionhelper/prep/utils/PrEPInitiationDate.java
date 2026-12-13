package org.smartregister.chw.hf.actionhelper.prep.utils;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

public final class PrEPInitiationDate {
    public static final String FIELD = "prep_initiation_date";
    public static final String FORM_DAY = "prep_initiated_day";
    public static final String PROOF = "kituoniPrepInitiatedClinicDay";
    private static final String STATUS = "prep_status";
    private static final DateTimeFormatter DATE = DateTimeFormat.forPattern("dd-MM-yyyy");

    private PrEPInitiationDate() {
    }

    public static boolean isInitiated(Event event) {
        return "initiated".equals(value(coded(event, STATUS)));
    }

    public static void record(Event card, Event visit, LocalDate clinicDay) {
        String day = DATE.print(clinicDay);
        card.getObs().removeIf(obs -> FIELD.equals(obs.getFormSubmissionField()) || FIELD.equals(obs.getFieldCode()));
        card.addObs(new Obs("concept", "text", FIELD, "", Collections.singletonList(day),
                Collections.emptyList(), null, FIELD));
        visit.addDetails(PROOF, day);
    }

    // The caller must establish submission state and select the current exact visit before reading.
    public static String verifiedDay(Visit visit, Event event, List<VisitDetail> rows) {
        if (visit == null || !isInitiated(event) || StringUtils.isBlank(visit.getVisitId())
                || StringUtils.isBlank(visit.getBaseEntityId()) || StringUtils.isBlank(visit.getFormSubmissionId())
                || !visit.getBaseEntityId().equals(event.getBaseEntityId())
                || !Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT.equals(visit.getVisitType())
                || !visit.getVisitType().equals(event.getEventType())
                || !visit.getFormSubmissionId().equals(event.getFormSubmissionId())
                || rows == null || rows.size() != 1 || event.getDetails() == null) {
            return "";
        }
        Obs observation = coded(event, FIELD);
        String day = value(observation);
        if (day == null || !day.equals(event.getDetails().get(PROOF))) {
            return "";
        }
        VisitDetail detail = rows.get(0);
        try {
            LocalDate parsed = DATE.parseLocalDate(day);
            Obs detailObservation = new Gson().fromJson(detail.getJsonDetails(), Obs.class);
            return day.equals(DATE.print(parsed)) && parsed.toString().equals(detail.getDetails())
                    && FIELD.equals(detail.getVisitKey()) && visit.getVisitId().equals(detail.getVisitId())
                    && StringUtils.isNotBlank(detail.getVisitDetailsId())
                    && (detail.getBaseEntityId() == null || visit.getBaseEntityId().equals(detail.getBaseEntityId()))
                    && matches(observation, detailObservation) ? day : "";
        } catch (IllegalArgumentException | JsonParseException e) {
            return "";
        }
    }

    private static boolean matches(Obs exact, Obs detail) {
        return detail != null && FIELD.equals(detail.getFormSubmissionField()) && FIELD.equals(detail.getFieldCode())
                && "concept".equals(detail.getFieldType()) && Objects.equals(exact.getParentCode(), detail.getParentCode())
                && exact.getValues().equals(detail.getValues());
    }

    private static String value(Obs obs) {
        List<Object> values = obs == null ? null : obs.getValues();
        return values != null && values.size() == 1 && values.get(0) instanceof String
                ? (String) values.get(0) : null;
    }

    private static Obs coded(Event event, String field) {
        Obs match = null;
        if (event != null && event.getObs() != null) {
            for (Obs obs : event.getObs()) {
                if (obs != null && (field.equalsIgnoreCase(obs.getFormSubmissionField())
                        || field.equalsIgnoreCase(obs.getFieldCode()))) {
                    if (match != null || !field.equals(obs.getFormSubmissionField())
                            || !field.equals(obs.getFieldCode()) || !"concept".equals(obs.getFieldType())) {
                        return null;
                    }
                    match = obs;
                }
            }
        }
        return match;
    }
}
