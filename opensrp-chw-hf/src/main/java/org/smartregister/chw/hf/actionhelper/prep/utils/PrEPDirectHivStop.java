package org.smartregister.chw.hf.actionhelper.prep.utils;

import com.google.gson.Gson;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.LocalDate;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesActionHelper;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class PrEPDirectHivStop {
    private static final Gson GSON = new Gson();
    public static final String CARD = "prep_direct_hiv_stop";
    public static final String STATUS = "prep_status";
    public static final String REASON = "reasons_stopping_prep";
    public static final String HIV_POSITIVE = "hiv_positive";
    private static final String PROOF = "kituoniPrepDirectHivStop";
    private static final String QUIT = "discontinued_quit";

    private PrEPDirectHivStop() {
    }

    public static boolean isRecorded(Event event) {
        return event != null && event.getDetails() != null && event.getDetails().containsKey(PROOF);
    }

    public static boolean isRecorded(Visit visit) {
        return visit != null && hasMarker(visit.getJson())
                && isRecorded(PrEPInitialScreeningReasons.selectedEvent(visit));
    }

    public static boolean hasMarker(String json) {
        return json != null && json.contains(PROOF);
    }

    public static String admission(SQLiteDatabase database, Visit visit, Map<String, List<VisitDetail>> details,
                                   LocalDate clinicDay) {
        String screening = PrEPScreeningInjectableRestriction.positiveReturningScreening(visit, details, clinicDay, true);
        return screening != null && hasEarlierSupply(database, visit) ? screening : null;
    }

    public static void record(Event event, String admission) {
        recordStopAnswers(event);
        event.addDetails(PROOF, admission);
    }

    public static void recordStopAnswers(Event event) {
        event.addObs(observation(STATUS, QUIT));
        event.addObs(observation(REASON, HIV_POSITIVE));
    }

    public static boolean hasEarlierSupply(SQLiteDatabase db, Visit visit) {
        return PrEPScreeningPriorSupply.hasPriorUse(db, visit.getBaseEntityId(), visit.getVisitId(),
                visit.getDate().getTime());
    }

    /** An edit has no intermediate draft. Bind the stop to the new detail IDs once they exist. */
    public static void bindCorrectedStop(SQLiteDatabase db, Visit replacement, LocalDate day) throws JSONException {
        String proof = admission(db, replacement, replacement.getVisitDetails(), day);
        if (proof == null) {
            throw new IllegalStateException("Cannot verify the corrected positive Screening");
        }
        JSONObject saved = new JSONObject(replacement.getJson());
        JSONObject staged = new JSONObject(replacement.getPreProcessedJson());
        saved.getJSONObject("details").put(PROOF, proof);
        staged.getJSONObject("details").put(PROOF, proof);
        replacement.setJson(saved.toString());
        replacement.setPreProcessedJson(staged.toString());
        if (!matchesSaved(replacement, replacement.getVisitDetails(), day)) {
            throw new IllegalStateException("The corrected Screening and PrEP stop disagree");
        }
    }

    public static void recordFirstScreeningOutcome(Event event) {
        event.addObs(observation(STATUS, "not_initiated"));
    }

    public static void clear(Event event) {
        event.getDetails().remove(PROOF);
        event.getObs().removeIf(obs -> matchesField(obs, STATUS) || matchesField(obs, REASON));
    }

    public static boolean matches(Event event, String screening) {
        return isRecorded(event) && screening != null && screening.equals(event.getDetails().get(PROOF))
                && exactAnswer(event, STATUS, QUIT) && exactAnswer(event, REASON, HIV_POSITIVE)
                && event.getObs().stream().noneMatch(obs -> matchesField(obs, PrEPDispensing.DRUG)
                        || matchesField(obs, PrEPDispensing.OTHER_DRUG) || matchesField(obs, PrEPDispensing.PILLS)
                        || matchesField(obs, PrEPDispensing.DATE) || matchesField(obs, PrEPDispensing.DAYS)
                        || matchesField(obs, PrEPOtherServicesActionHelper.APPOINTMENT));
    }

    public static boolean matchesSaved(Visit visit, Map<String, List<VisitDetail>> details, LocalDate clinicDay) {
        try {
            Event event = PrEPInitialScreeningReasons.selectedEvent(visit);
            String screening = PrEPScreeningInjectableRestriction.positiveReturningScreening(visit, details, clinicDay,
                    !Boolean.TRUE.equals(visit.getProcessed()));
            return matches(event, screening) && matchesDetail(visit, details, STATUS, QUIT)
                    && matchesDetail(visit, details, REASON, HIV_POSITIVE);
        } catch (RuntimeException invalidSnapshot) {
            return false;
        }
    }

    private static boolean matchesDetail(Visit visit, Map<String, List<VisitDetail>> details, String field, String value) {
        List<VisitDetail> rows = details.getOrDefault(field, Collections.emptyList());
        if (rows.size() != 1) {
            return false;
        }
        VisitDetail row = rows.get(0);
        return visit.getVisitId().equals(row.getVisitId()) && field.equals(row.getVisitKey())
                && (row.getBaseEntityId() == null || visit.getBaseEntityId().equals(row.getBaseEntityId()))
                && value.equals(row.getDetails())
                && codedAnswer(GSON.fromJson(row.getJsonDetails(), Obs.class), field, value);
    }

    private static boolean exactAnswer(Event event, String field, String value) {
        List<Obs> observations = event.getObs();
        if (observations == null) {
            return false;
        }
        Obs answer = null;
        for (Obs obs : observations) {
            if (matchesField(obs, field)) {
                if (answer != null) {
                    return false;
                }
                answer = obs;
            }
        }
        return codedAnswer(answer, field, value);
    }

    private static boolean matchesField(Obs obs, String field) {
        return obs != null && (field.equals(obs.getFieldCode()) || field.equals(obs.getFormSubmissionField()));
    }

    private static boolean codedAnswer(Obs obs, String field, String value) {
        return obs != null && field.equals(obs.getFieldCode()) && field.equals(obs.getFormSubmissionField())
                && "concept".equals(obs.getFieldType()) && Collections.singletonList(value).equals(obs.getValues());
    }

    private static Obs observation(String field, String value) {
        return new Obs("concept", "text", field, "", Collections.singletonList(value),
                Collections.emptyList(), null, field);
    }
}
