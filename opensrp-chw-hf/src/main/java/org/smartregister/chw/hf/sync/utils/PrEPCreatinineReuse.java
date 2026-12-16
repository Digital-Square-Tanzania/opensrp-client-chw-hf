package org.smartregister.chw.hf.sync.utils;

import android.content.Context;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningDiabetes;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineRestrictionEvidence.Measurement;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineSpecimens.State;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.PrEPDiabetesScreening;
import org.smartregister.clientandeventmodel.Event;

import java.util.Date;
import java.util.Set;
import java.util.TimeZone;

import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.KNOWN_KIDNEY_DISEASE;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

/** Applies the follow-up test window to verified results dated by collection or, if undocumented, by save time. */
public final class PrEPCreatinineReuse {
    public static final String ENABLED = "prep_crcl_reuse_enabled";
    public static final String REQUEST = "prep_crcl_clinician_requested";
    static final String REUSED = "prep_crcl_reused_result_revision";
    private static final String RECENT_NOTE = "prep_crcl_last_result";
    private static final String WINDOW = "prep_crcl_prior_window";
    private static final String REVISION = "prep_crcl_prior_revision";
    private static final TimeZone CLINIC_ZONE = TimeZone.getTimeZone("Africa/Dar_es_Salaam");

    private PrEPCreatinineReuse() {
    }

    static Measurement latest(VisitRepository repository, String client, String visit, long cutoff, LocalDate day) {
        SQLiteDatabase db = repository.getReadableDatabase();
        Measurement latest = null;
        long latestRecorded = 0;
        long undatedRecorded = 0;
        boolean ambiguous = false;
        for (State state : PrEPCreatinineSpecimens.results(db, client)) {
            if (!isEarlier(state, visit, cutoff) || state.resultSource.input == null) {
                continue;
            }
            Measurement measurement = PrEPCreatinineRestrictionEvidence.verifiedSpecimenResult(db, state, day);
            if (measurement == null || measurement.resultDay == null) {
                undatedRecorded = Math.max(undatedRecorded, state.resultSource.recordedAt);
                continue;
            }
            if (latest == null || measurement.resultDay.isAfter(latest.resultDay)) {
                latest = measurement;
                latestRecorded = state.resultSource.recordedAt;
                ambiguous = false;
            } else if (measurement.resultDay.equals(latest.resultDay)) {
                ambiguous = true;
            }
        }
        return !ambiguous && latestRecorded > undatedRecorded ? latest : null;
    }

    private static boolean isEarlier(State state, String visit, long cutoff) {
        return state != null && state.resultSource != null && state.resultSource.recordedAt > 0
                && state.resultSource.recordedAt < cutoff && !state.selection.sourceVisitId.equals(visit)
                && !state.resultSource.visitId.equals(visit);
    }

    static Measurement exact(VisitRepository repository, String client, String visit, long cutoff,
                             LocalDate day, String revision) {
        SQLiteDatabase db = repository.getReadableDatabase();
        State state = PrEPCreatinineSpecimens.revision(db, client, revision);
        if (!isEarlier(state, visit, cutoff) || state.resultSource.input == null) {
            return null;
        }
        Measurement result = PrEPCreatinineRestrictionEvidence.verifiedSpecimenResult(db, state, day);
        return result != null && result.resultDay != null ? result : null;
    }

    static boolean earlierDiabetes(VisitRepository repository, String client, String visit, long cutoff) {
        for (VisitRepository.PrEPVisitDay prior :
                repository.getEarlierPrEPVisitDays(client, new Date(cutoff), CLINIC_ZONE)) {
            if (prior.getVisitId().equals(visit)) {
                continue;
            }
            PrEPDiabetesScreening.Assessment assessment = PrEPDiabetesScreening.readPrior(repository,
                    repository.getPrEPVisit(client, prior.getVisitId(), prior.getFormSubmissionId()), cutoff);
            if (assessment != null && Boolean.TRUE.equals(assessment.diabetesContext)) {
                return true;
            }
        }
        return false;
    }

    static String window(Measurement prior, LocalDate day) {
        return window(prior == null ? null : prior.resultDay, day);
    }

    static String window(LocalDate resultDay, LocalDate day) {
        if (resultDay == null || resultDay.isAfter(day)) {
            return "";
        }
        if (day.isAfter(resultDay.plusMonths(12))) {
            return "old";
        }
        return day.isAfter(resultDay.plusMonths(6)) ? "six_to_twelve" : "recent";
    }

    public static boolean diabetic(boolean prior, Object status, Object glucose, Object retained) {
        return prior || Boolean.TRUE.equals(PrEPScreeningDiabetes.diabetesContext(
                status == null ? "" : status.toString(), glucose, retained));
    }

    public static boolean recent(String window, boolean priorDiabetes, Object status, Object glucose, Object retained) {
        return recent(window, diabetic(priorDiabetes, status, glucose, retained));
    }

    public static boolean recent(String window, boolean diabetes) {
        return "recent".equals(window) || "six_to_twelve".equals(window) && !diabetes;
    }

    public static boolean stale(String window, boolean diabetes) {
        return "old".equals(window) || "six_to_twelve".equals(window) && diabetes;
    }

    public static void prepare(JSONObject form, VisitRepository repository, String client, String visit, Event saved,
                               long now, Context context) throws JSONException {
        JSONObject global = form.getJSONObject("global");
        if (!global.optBoolean(PrEPCreatinineCapture.SERUM_SCREENING)
                || !PrEPScreeningCreatinineResult.isSerum(global.optString(PrEPCreatinineCapture.ENTRY_METHOD))) {
            return;
        }
        global.put(ENABLED, true);
        LocalDate day = PrEPScreeningHivHistory.clinicDay(now);
        Measurement prior = latest(repository, client, visit, now, day);
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        String reused = PrEPCreatinineCapture.answer(saved, REUSED);
        if (prior == null || "no".equals(PrEPCreatinineCapture.answer(saved, REQUEST))
                && !prior.specimenRevision.equals(reused)) {
            getFieldJSONObject(fields, REQUEST).remove("value");
        }
        if (prior == null) {
            return;
        }
        global.put(WINDOW, window(prior, day))
                .put("prep_crcl_prior_diabetes", earlierDiabetes(repository, client, visit, now))
                .put("prep_crcl_prior_low", prior.low())
                .put(REVISION, prior.specimenRevision);
        getFieldJSONObject(fields, RECENT_NOTE).put("text", PrEPCreatinineCapture.translated(context, RECENT_NOTE)
                .replace("{value}", prior.result.displayedClearance().replace("<", "&lt;"))
                .replace("{date}", prior.resultDay.toString("dd-MM-yyyy")));
    }

    static boolean managesSavedScreening(VisitRepository repository, Visit visit, Event saved, long now) {
        return visit != null && PrEPCreatinineRestrictionEvidence.isSerumKidneyAnswer(
                PrEPCreatinineCapture.answer(saved, KNOWN_KIDNEY_DISEASE))
                && !"lab".equals(PrEPCreatinineCapture.answer(saved, "prep_crcl_method"))
                && (PrEPCreatinineCapture.answer(saved, REQUEST) != null
                        || latest(repository, visit.getBaseEntityId(), visit.getVisitId(), now,
                                PrEPScreeningHivHistory.clinicDay(now)) != null);
    }

    public static boolean reusedLowInHistory(VisitRepository repository, Visit visit, Event saved) {
        String revision = PrEPCreatinineCapture.answer(saved, REUSED);
        if (revision == null || !"no".equals(PrEPCreatinineCapture.answer(saved, REQUEST))) {
            return false;
        }
        long cutoff = visit.getDate().getTime();
        Measurement prior = exact(repository, visit.getBaseEntityId(), visit.getVisitId(), cutoff,
                PrEPScreeningHivHistory.clinicDay(cutoff), revision);
        return prior != null && prior.low();
    }

    public static void validateReuse(VisitRepository repository, Visit visit, Event saved, long now) {
        String revision = PrEPCreatinineCapture.answer(saved, REUSED);
        if (revision != null && (visit == null || !"no".equals(PrEPCreatinineCapture.answer(saved, REQUEST))
                || exact(repository, visit.getBaseEntityId(), visit.getVisitId(), now,
                        PrEPScreeningHivHistory.clinicDay(now), revision) == null)) {
            throw new IllegalStateException("The previous creatinine result changed. Review PrEP Screening again");
        }
    }

    public static String oralReminder(VisitRepository repository, Visit visit, Event saved, long now) {
        String reminder = PrEPCreatinineCapture.oralReminder(saved);
        if (!reminder.isEmpty() || !PrEPCreatinineRestrictionEvidence.isSerumKidneyAnswer(
                PrEPCreatinineCapture.answer(saved, KNOWN_KIDNEY_DISEASE))) {
            return reminder;
        }
        String tested = PrEPCreatinineCapture.answer(saved, "tested_crcl");
        boolean pending = "yes".equals(tested) && "no".equals(PrEPCreatinineCapture.answer(saved, "crcl_result_given"));
        boolean notScreened = "no".equals(tested) || "lost".equals(
                PrEPCreatinineCapture.answer(saved, PrEPCreatinineCapture.DISPOSITION));
        if (!pending && !notScreened) {
            return "";
        }
        LocalDate day = PrEPScreeningHivHistory.clinicDay(now);
        Measurement prior = latest(repository, visit.getBaseEntityId(), visit.getVisitId(), now, day);
        PrEPDiabetesScreening.Assessment assessment = PrEPDiabetesScreening.readDraft(repository, visit);
        boolean diabetes = assessment != null && Boolean.TRUE.equals(assessment.diabetesContext)
                || earlierDiabetes(repository, visit.getBaseEntityId(), visit.getVisitId(), now);
        if (diabetes && stale(window(prior, day), true)) {
            return pending ? "diabetes_pending" : "diabetes_stale";
        }
        return "";
    }

    public static String captureTested(boolean recent, String request, String tested) {
        return recent && !"yes".equals(request) ? "" : tested;
    }

    /** Returns whether the prepared and reverified recent result was selected and is below 60. */
    public static boolean verifySave(Event card, JSONObject prepared, Set<String> changed, VisitRepository repository,
                                     String visit, long now) throws JSONException {
        JSONObject global = prepared.getJSONObject("global");
        String request = PrEPCreatinineCapture.answer(card, REQUEST);
        String preparedRevision = global.optString(REVISION);
        LocalDate day = PrEPScreeningHivHistory.clinicDay(now);
        Measurement prior = latest(repository, card.getBaseEntityId(), visit, now, day);
        boolean diabetes = prior != null && diabetic(earlierDiabetes(repository, card.getBaseEntityId(), visit, now),
                PrEPCreatinineCapture.answer(card, PrEPDiabetesScreening.STATUS),
                PrEPCreatinineCapture.answer(card, PrEPDiabetesScreening.SCREENED_GLUCOSE),
                global.optString(PrEPScreeningDiabetes.RECORDED_SCREENED_GLUCOSE));

        changed.addAll(Set.of(REQUEST, REUSED));
        card.getObs().removeIf(obs -> REUSED.equals(obs.getFormSubmissionField()));
        if (!recent(window(prior, day), diabetes) || "multiple".equals(global.optString("prep_crcl_pending_mode"))) {
            card.getObs().removeIf(obs -> REQUEST.equals(obs.getFormSubmissionField()));
            return false;
        }
        if (!prior.specimenRevision.equals(preparedRevision) || !("yes".equals(request) || "no".equals(request))) {
            throw new IllegalStateException("Review the latest creatinine result and clinician request before saving");
        }
        changed.add(PrEPCreatinineInitiation.LINK);
        boolean returningPending = "single".equals(global.optString("prep_crcl_pending_mode"))
                && "returned".equals(PrEPCreatinineCapture.answer(card, PrEPCreatinineCapture.DISPOSITION));
        if ("no".equals(request) && !returningPending) {
            PrEPCreatinineCapture.add(card, REUSED, prior.specimenRevision);
            return prior.low();
        }
        return false;
    }
}
