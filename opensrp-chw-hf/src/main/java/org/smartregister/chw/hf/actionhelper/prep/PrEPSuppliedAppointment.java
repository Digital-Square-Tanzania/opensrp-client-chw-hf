package org.smartregister.chw.hf.actionhelper.prep;

import static org.smartregister.chw.hf.actionhelper.prep.PrEPDispensing.DATE;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPDispensing.DAYS;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPDispensing.DRUG;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Part 27 uses the ordinary selected draft's exact same-clinic-day dispensing. */
public final class PrEPSuppliedAppointment {
    public static final String DATE_FIELD = "next_visit_date";
    public static final String GUIDANCE_FIELD = "prep_appointment_guidance";
    public static final String CLINIC_DAY = "prep_supplied_appointment_day";
    private static final String GUIDANCE_TEMPLATE = "prep_supplied_appointment_guidance";
    private static final String RANGE_ERROR = "prep_supplied_appointment_range_error";
    private static final String STATUS = "prep_status";
    private static final DateTimeFormatter FORM_DATE = DateTimeFormat.forPattern("dd-MM-yyyy");
    private static final Gson GSON = new Gson();

    private final PrEPAppointmentWindow window;
    private final String days;
    private final String savedDate;

    private PrEPSuppliedAppointment(PrEPAppointmentWindow window, String days, String savedDate) {
        this.window = window;
        this.days = days;
        this.savedDate = savedDate;
    }

    /**
     * The caller first resolves the unique, active ordinary draft and reads its exact details.
     * Pending and canonical payloads must describe the same observation snapshot.
     */
    public static PrEPSuppliedAppointment fromSavedDraft(Visit draft, Map<String, List<VisitDetail>> details,
                                                        String client, String visit, String submission,
                                                        LocalDate clinicDay) {
        if (draft == null || details == null || clinicDay == null || StringUtils.isAnyBlank(client, visit, submission)
                || !client.equals(draft.getBaseEntityId()) || !visit.equals(draft.getVisitId())
                || !submission.equals(draft.getFormSubmissionId()) || !PrEP_FOLLOWUP_VISIT.equals(draft.getVisitType())
                || !Boolean.FALSE.equals(draft.getProcessed())) {
            return null;
        }

        try {
            JsonObject canonical = GSON.fromJson(draft.getJson(), JsonObject.class);
            JsonObject pending = GSON.fromJson(draft.getPreProcessedJson(), JsonObject.class);
            Event event = GSON.fromJson(canonical, Event.class);
            if (event == null || pending == null || !client.equals(event.getBaseEntityId())
                    || !submission.equals(event.getFormSubmissionId()) || !PrEP_FOLLOWUP_VISIT.equals(event.getEventType())) {
                return null;
            }
            for (String field : Arrays.asList("baseEntityId", "eventType", "formSubmissionId", "obs", "details")) {
                if (!Objects.equals(canonical.get(field), pending.get(field))) {
                    return null;
                }
            }
            PrEPAppointmentWindow window = sameDayWindow(event, clinicDay);
            if (window == null) {
                return null;
            }
            for (String field : Arrays.asList(STATUS, DRUG, DATE, DAYS)) {
                if (!matchesDetail(draft, details, codedAnswer(event, field), field)) {
                    return null;
                }
            }
            if ("other_drugs".equals(value(codedAnswer(event, DRUG)))
                    && !matchesDetail(draft, details, codedAnswer(event, PrEPDispensing.OTHER_DRUG),
                            PrEPDispensing.OTHER_DRUG)) {
                return null;
            }
            Obs appointment = codedAnswer(event, DATE_FIELD);
            String savedDate = matchesDetail(draft, details, appointment, DATE_FIELD) ? value(appointment) : null;
            return new PrEPSuppliedAppointment(window, value(codedAnswer(event, DAYS)), savedDate);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Validates the same-day fields of an ordinary Initiation result before it is saved. */
    public static boolean hasSameDaySupply(Event event, LocalDate clinicDay) {
        return clinicDay != null && sameDayWindow(event, clinicDay) != null;
    }

    private static PrEPAppointmentWindow sameDayWindow(Event event, LocalDate clinicDay) {
        String status = value(codedAnswer(event, STATUS));
        if (!"initiated".equals(status) && !"continuing".equals(status) && !"re_start".equals(status)) {
            return null;
        }
        String rawDrug = value(codedAnswer(event, DRUG));
        String medicine = PrEPDispensing.clinicalMedicine(rawDrug);
        String other = value(codedAnswer(event, PrEPDispensing.OTHER_DRUG));
        if ("other_drugs".equals(medicine) ? other == null
                : other != null || !("tdf_ftc".equals(medicine) || PrEPDispensing.LEN.equals(medicine))) {
            return null;
        }
        LocalDate actual = PrEPScreeningHivHistory.parseFormDate(value(codedAnswer(event, DATE)));
        return clinicDay.equals(actual)
                ? PrEPAppointmentWindow.fromSavedSupply(clinicDay, value(codedAnswer(event, DAYS))) : null;
    }

    public boolean allows(Event card) {
        return allows(value(codedAnswer(card, DATE_FIELD)));
    }

    public boolean allows(String date) {
        return window.allows(PrEPScreeningHivHistory.parseFormDate(date));
    }

    public boolean hasSavedDate() {
        return allows(savedDate);
    }

    public void prepareOtherServices(JSONObject form) throws JSONException {
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        JSONObject appointment = getFieldJSONObject(fields, DATE_FIELD);
        JSONObject guidance = getFieldJSONObject(fields, GUIDANCE_FIELD);
        JSONObject global = form.getJSONObject("global");
        String earliest = FORM_DATE.print(window.getEarliestDate());
        String latest = FORM_DATE.print(window.getLatestDate());
        String suggested = FORM_DATE.print(window.getSuggestedDate());
        String error = global.getString(RANGE_ERROR);
        appointment.put("min_date", earliest).put("max_date", latest)
                .put("value", hasSavedDate() ? savedDate : suggested)
                .put("constraints", new JSONArray()
                        .put(dateConstraint("greaterThanEqualTo", earliest, error))
                        .put(dateConstraint("lessThanEqualTo", latest, error)));
        guidance.put("text", global.getString(GUIDANCE_TEMPLATE).replace("{date}", suggested)
                .replace("{days}", Integer.toString(Integer.parseInt(days)))
                .replace("{min}", earliest).replace("{max}", latest));
        for (int i = 0; i < fields.length() - 1; i++) {
            if (fields.optJSONObject(i) == guidance) {
                fields.remove(i);
                fields.put(guidance);
                break;
            }
        }
    }

    public static String format(LocalDate date) {
        return FORM_DATE.print(date);
    }

    private static JSONObject dateConstraint(String comparison, String date, String error) throws JSONException {
        return new JSONObject().put("type", "date").put("ex", comparison + "(., \"" + date + "\")").put("err", error);
    }

    private static boolean matchesDetail(Visit draft, Map<String, List<VisitDetail>> details, Obs observation,
                                         String field) {
        List<VisitDetail> rows = details.getOrDefault(field, Collections.emptyList());
        if (observation == null || rows.size() != 1 || rows.get(0) == null) {
            return false;
        }
        VisitDetail row = rows.get(0);
        String raw = value(observation);
        if (DATE.equals(field) || DATE_FIELD.equals(field)) {
            LocalDate date = PrEPScreeningHivHistory.parseFormDate(raw);
            raw = date == null ? null : date.toString();
        }
        return raw != null && raw.equals(row.getDetails()) && field.equals(row.getVisitKey())
                && draft.getVisitId().equals(row.getVisitId()) && StringUtils.isNotBlank(row.getVisitDetailsId())
                && (row.getBaseEntityId() == null || draft.getBaseEntityId().equals(row.getBaseEntityId()))
                && GSON.toJsonTree(observation).equals(GSON.fromJson(row.getJsonDetails(), JsonObject.class));
    }

    private static Obs codedAnswer(Event event, String field) {
        Obs selected = null;
        if (event == null || event.getObs() == null) {
            return null;
        }
        for (Obs obs : event.getObs()) {
            if (obs != null && (field.equalsIgnoreCase(obs.getFormSubmissionField())
                    || field.equalsIgnoreCase(obs.getFieldCode()))) {
                if (selected != null || !field.equals(obs.getFormSubmissionField()) || !field.equals(obs.getFieldCode())
                        || !"concept".equals(obs.getFieldType()) || value(obs) == null) {
                    return null;
                }
                selected = obs;
            }
        }
        return selected;
    }

    private static String value(Obs obs) {
        if (obs == null || obs.getValues() == null || obs.getValues().size() != 1
                || !(obs.getValues().get(0) instanceof String)) {
            return null;
        }
        String raw = (String) obs.getValues().get(0);
        return StringUtils.isNotBlank(raw) ? raw : null;
    }
}
