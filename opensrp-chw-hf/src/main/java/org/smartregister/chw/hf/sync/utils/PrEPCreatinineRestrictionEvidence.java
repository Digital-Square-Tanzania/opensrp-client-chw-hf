package org.smartregister.chw.hf.sync.utils;

import android.database.Cursor;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.vijay.jsonwizard.utils.Utils;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.DateTime;
import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningDiabetes;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningInjectableRestriction.Reason;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningKidneyTreatment;
import org.smartregister.chw.hf.dao.PrepCreatinineResults.Result;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineSpecimens.Selection;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineSpecimens.State;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.PrEPDiabetesScreening;
import org.smartregister.clientandeventmodel.Event;

import java.util.ArrayList;
import java.util.Date;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.CAPTURE;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.CLEARANCE;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.COLLECTION_DAY;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.DOCUMENTED;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.OUTCOME;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.RESULT_AGE;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.RESULT_DATE;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.RESULT_SEX;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.RESULT_WEIGHT;
import static org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture.TARGET;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.kvp.util.Constants.TABLES.PREP_HEPATITIS_AND_CRCL_TEST_RESULTS;
import static org.smartregister.chw.kvp.util.PrEPVisitsUtil.TEST_RESULTS_EVENT;

/** Reads the two renal reasons for an already selected, accepted Screening visit. */
public final class PrEPCreatinineRestrictionEvidence {
    private static final Gson GSON = new Gson();
    private static final String KIDNEY = "kidney_disease";
    private static final String TESTED = "tested_crcl";
    private static final String GIVEN = "crcl_result_given";
    private static final String MEDICINES = "nephrotoxic_drugs";

    public enum Finding { PRESENT, ABSENT, UNKNOWN }

    public static final class Evidence {
        public final Finding kidneyDiseaseOrLowClearance;
        public final Finding diabetesWithoutQualifyingClearance;
        public final String knownKidneyDiseaseCode;
        public final String diabetesAssessmentCode;
        public final Measurement numericKidneyEvidence;
        public final Measurement qualifyingDiabetesEvidence;

        private Evidence(Finding kidney, Finding diabetes, String kidneyCode, String diabetesCode,
                         Measurement kidneyResult, Measurement diabetesResult) {
            kidneyDiseaseOrLowClearance = kidney;
            diabetesWithoutQualifyingClearance = diabetes;
            knownKidneyDiseaseCode = kidneyCode;
            diabetesAssessmentCode = diabetesCode;
            numericKidneyEvidence = kidneyResult;
            qualifyingDiabetesEvidence = diabetesResult;
        }
    }

    public static final class Measurement {
        public final LocalDate collectionDay;
        public final LocalDate resultDay;
        public final String clearanceMlMin;
        public final Result result;
        public final String resultVisitId;
        public final String resultSubmissionId;
        /** A historical result revision or the exact pending revision referenced by current Screening. */
        public final String specimenRevision;
        private final boolean current;

        private Measurement(LocalDate day, Result result, String visit, String submission, String revision,
                            boolean current, LocalDate resultDay) {
            collectionDay = day;
            this.resultDay = resultDay;
            this.result = result;
            clearanceMlMin = result.clearanceMlMin;
            resultVisitId = visit;
            resultSubmissionId = submission;
            specimenRevision = revision;
            this.current = current;
        }

        public boolean low() {
            return "below_60".equals(result.outcome);
        }
    }

    private PrEPCreatinineRestrictionEvidence() {
    }

    /** The coded known-kidney answer identifies the serum Screening branch. */
    public static boolean isSerumKidneyAnswer(String answer) {
        return "yes".equals(answer) || "no".equals(answer);
    }

    public static Evidence evaluate(VisitRepository repository, Visit selectedDraft, Event acceptedEvent,
                                    Map<String, List<VisitDetail>> details, LocalDate clinicDay) {
        return evaluate(repository, selectedDraft, acceptedEvent, details, clinicDay, clinicDay);
    }

    public static Evidence evaluate(VisitRepository repository, Visit selectedDraft, Event acceptedEvent,
                                    Map<String, List<VisitDetail>> details, LocalDate screeningDay,
                                    LocalDate clinicDay) {
        return evaluate(repository, selectedDraft, acceptedEvent, details, screeningDay, screeningDay, clinicDay);
    }

    /** The verified event retains its service day even when Screening was saved later. */
    public static Evidence evaluate(VisitRepository repository, Visit selectedDraft, Event acceptedEvent,
                                    Map<String, List<VisitDetail>> details, LocalDate serviceDay,
                                    LocalDate screeningDay, LocalDate clinicDay) {
        JsonArray observations;
        try {
            requireScreeningDates(details, serviceDay, screeningDay, clinicDay);
            observations = boundObservations(selectedDraft, acceptedEvent, serviceDay);
            require(serviceDay.equals(screeningDay) || selectedDraft.getDate().equals(acceptedEvent.getEventDate()));
        } catch (RuntimeException invalid) {
            return new Evidence(Finding.UNKNOWN, Finding.UNKNOWN, null, null, null, null);
        }
        Answers answers = key -> currentAnswer(observations, details, selectedDraft, screeningDay, key);
        String kidneyCode = null;
        boolean serum = false;
        try {
            String known = answers.read(PrEPCreatinineCapture.KNOWN_KIDNEY_DISEASE);
            serum = isSerumKidneyAnswer(known) && !"lab".equals(answers.read("prep_crcl_method"));
            if (known == null) {
                kidneyCode = answers.read(KIDNEY);
            }
        } catch (JSONException | RuntimeException invalid) {
            // The numeric result and the diabetes assessment have their own evidence.
        }

        PrEPDiabetesScreening.Assessment diabetes = diabetesAssessment(repository, selectedDraft, answers);
        Measurement current = null;
        boolean currentUnresolved = false;
        try {
            current = currentMeasurement(repository, selectedDraft, answers, screeningDay);
        } catch (JSONException | RuntimeException invalid) {
            currentUnresolved = true;
        }
        if (serum) {
            return serumEvidence(repository, selectedDraft, answers, details, screeningDay, diabetes, current, currentUnresolved);
        }
        return legacyEvidence(repository, selectedDraft, clinicDay, kidneyCode, diabetes, current, currentUnresolved);
    }

    private static void requireScreeningDates(Map<String, List<VisitDetail>> details, LocalDate serviceDay,
                                              LocalDate screeningDay, LocalDate clinicDay) {
        require(details != null && serviceDay != null && screeningDay != null && clinicDay != null
                && !serviceDay.isAfter(screeningDay) && !screeningDay.isAfter(clinicDay));
    }

    public static boolean hasRecentClearance(Evidence evidence, VisitRepository repository, Visit visit,
                                             LocalDate day, boolean diabetesTreatment) {
        Measurement result = evidence.numericKidneyEvidence;
        if (result == null || result.low()) {
            return false;
        }
        if (result.current && (result.resultDay == null || day.equals(result.resultDay))) {
            // A result captured on this Screening may not carry a separate result date.
            return true;
        }
        boolean diabetic = diabetesTreatment || evidence.qualifyingDiabetesEvidence != null
                || PrEPCreatinineReuse.earlierDiabetes(repository, visit.getBaseEntityId(), visit.getVisitId(),
                        org.joda.time.DateTimeUtils.currentTimeMillis());
        return PrEPCreatinineReuse.recent(PrEPCreatinineReuse.window(result, day), diabetic);
    }

    private static Evidence serumEvidence(VisitRepository repository, Visit selectedDraft, Answers answers,
            Map<String, List<VisitDetail>> details, LocalDate screeningDay, PrEPDiabetesScreening.Assessment diabetes,
            Measurement current, boolean currentUnresolved) {
        Measurement active = current;
        if (currentUnresolved) {
            active = null;
        } else if (current == null) {
            active = priorSerumMeasurement(repository, selectedDraft, answers, details, screeningDay, diabetes);
        }
        Finding kidney = active == null ? Finding.UNKNOWN : active.low() ? Finding.PRESENT : Finding.ABSENT;
        return new Evidence(kidney, Finding.ABSENT, null, diabetes == null ? null : diabetes.status, active,
                diabetes != null && Boolean.TRUE.equals(diabetes.diabetesContext) && active != null && !active.low()
                        ? active : null);
    }

    private static Evidence legacyEvidence(VisitRepository repository, Visit selectedDraft, LocalDate clinicDay,
            String kidneyCode, PrEPDiabetesScreening.Assessment diabetes, Measurement current, boolean currentUnresolved) {
        return assess(kidneyCode, diabetes == null ? null : diabetes.diabetesContext,
                diabetes == null ? null : diabetes.status, current, verifiedHistory(repository, selectedDraft, clinicDay),
                currentUnresolved, clinicDay);
    }

    private static Measurement priorSerumMeasurement(VisitRepository repository, Visit selectedDraft, Answers answers,
            Map<String, List<VisitDetail>> details, LocalDate screeningDay, PrEPDiabetesScreening.Assessment diabetes) {
        try {
            String reused = answers.read(PrEPCreatinineReuse.REUSED);
            String request = answers.read(PrEPCreatinineReuse.REQUEST);
            if ("no".equals(request) && reused != null) {
                long cutoff = details.get("client_weight").get(0).getUpdatedAt().getTime();
                boolean diabetic = diabetes != null && Boolean.TRUE.equals(diabetes.diabetesContext)
                        || PrEPCreatinineReuse.earlierDiabetes(repository, selectedDraft.getBaseEntityId(),
                                selectedDraft.getVisitId(), cutoff - 1);
                Measurement prior = PrEPCreatinineReuse.exact(repository, selectedDraft.getBaseEntityId(),
                        selectedDraft.getVisitId(), cutoff, screeningDay, reused);
                if (PrEPCreatinineReuse.recent(PrEPCreatinineReuse.window(prior, screeningDay), diabetic)) {
                    return prior;
                }
            }
        } catch (JSONException | RuntimeException invalid) {
            // A changed or incomplete source cannot supply a result for this Screening.
        }
        return null;
    }

    private static final class History {
        final List<Measurement> measurements = new ArrayList<>();
        boolean incomplete;
    }

    private static History verifiedHistory(VisitRepository repository, Visit selectedDraft, LocalDate clinicDay) {
        History history = new History();
        try {
            SQLiteDatabase db = repository.getReadableDatabase();
            for (State state : PrEPCreatinineSpecimens.results(db, selectedDraft.getBaseEntityId())) {
                if (belongsToSelection(state, selectedDraft)) {
                    continue;
                }
                try {
                    history.measurements.add(historicalMeasurement(db, state, clinicDay));
                } catch (JSONException | RuntimeException invalid) {
                    history.incomplete = true;
                }
            }
        } catch (RuntimeException unavailable) {
            history.incomplete = true;
        }
        return history;
    }

    private static Evidence assess(String kidneyCode, Boolean hasDiabetes, String diabetesStatus, Measurement current,
                                   History history, boolean currentUnresolved, LocalDate clinicDay) {
        List<Measurement> measurements = new ArrayList<>(history.measurements);
        if (current != null) {
            measurements.add(current);
        }
        Measurement latest = latest(measurements);
        boolean conflicting = latest != null && !latest.current && measurements.stream().anyMatch(other ->
                other.collectionDay.equals(latest.collectionDay) && other.low() != latest.low());
        Measurement kidneyResult = conflicting || currentUnresolved ? null : latest;
        Finding kidney = PrEPScreeningKidneyTreatment.hasKnownDisease(kidneyCode)
                || kidneyResult != null && kidneyResult.low() ? Finding.PRESENT
                : "no_disease".equals(kidneyCode) && kidneyResult != null && (!history.incomplete || kidneyResult.current)
                        ? Finding.ABSENT : Finding.UNKNOWN;
        Measurement qualifying = null;
        for (Measurement result : measurements) {
            if (result.collectionDay != null && !result.low() && clinicDay.isBefore(result.collectionDay.plusMonths(6))
                    && (qualifying == null || result.collectionDay.isAfter(qualifying.collectionDay))) {
                qualifying = result;
            }
        }
        Finding diabetesReason = Finding.UNKNOWN;
        if (qualifying != null || Boolean.FALSE.equals(hasDiabetes)) {
            diabetesReason = Finding.ABSENT;
        } else if (Boolean.TRUE.equals(hasDiabetes) && !history.incomplete && !currentUnresolved) {
            diabetesReason = Finding.PRESENT;
        }
        return new Evidence(kidney, diabetesReason,
                PrEPScreeningKidneyTreatment.hasKnownDisease(kidneyCode) ? kidneyCode : null,
                diabetesStatus, kidneyResult, qualifying);
    }

    /** Keeps only the conclusions from exact earlier results in the display-only launch context. */
    public static JSONObject screeningHistory(VisitRepository repository, Visit selected, LocalDate clinicDay)
            throws JSONException {
        History history = verifiedHistory(repository, selected, clinicDay);
        Evidence prior = assess(null, null, null, null, history, false, clinicDay);
        return new JSONObject().put("day", clinicDay.toString()).put("incomplete", history.incomplete)
                .put("low", prior.kidneyDiseaseOrLowClearance == Finding.PRESENT)
                .put("qualifying", prior.qualifyingDiabetesEvidence != null);
    }

    /** Derives the Screening-only renal reasons from current answers plus verified, separate history. */
    public static Set<Reason> screeningReasons(JSONObject form, JSONObject history) {
        JSONArray fields = form.optJSONObject("step1").optJSONArray("fields");
        JSONObject global = form.optJSONObject("global");
        boolean serumScreening = global.optBoolean(PrEPCreatinineCapture.SERUM_SCREENING);
        String kidney = answer(fields, serumScreening ? PrEPCreatinineCapture.KNOWN_KIDNEY_DISEASE : KIDNEY);
        String method = global.optString(PrEPCreatinineCapture.ENTRY_METHOD, "lab");
        String weight = PrEPScreeningCreatinineResult.SCREENING_SERUM.equals(method)
                ? answer(fields, "client_weight") : global.optString(PrEPCreatinineCapture.SERUM_WEIGHT);
        String diabetes = answer(fields, "diabetes_screening");
        String glucose = answer(fields, "diabetes_glucose_screened");
        LocalDate day = LocalDate.parse(history.optString("day"));
        String window = global.optString("prep_crcl_prior_window");
        boolean reuseFlow = serumScreening && !window.isEmpty();
        boolean diabetic = PrEPCreatinineReuse.diabetic(global.optBoolean("prep_crcl_prior_diabetes"),
                diabetes, glucose, global.optString(PrEPScreeningDiabetes.RECORDED_SCREENED_GLUCOSE));
        boolean recent = PrEPCreatinineReuse.recent(window, diabetic);
        String request = answer(fields, PrEPCreatinineReuse.REQUEST);
        String outcome = "";
        String collected = null;
        boolean unresolved = false;
        String mode = global.optString("prep_crcl_pending_mode");
        if (global.optBoolean("prep_crcl_numeric") && PrEPCreatinineCapture.hasReturnedResult(mode,
                global.optString("prep_crcl_opened_pending_revision"),
                PrEPCreatinineReuse.captureTested(recent, request, answer(fields, TESTED)), answer(fields, GIVEN), kidney,
                answer(fields, MEDICINES), answer(fields, PrEPCreatinineCapture.DISPOSITION))) {
            outcome = PrEPScreeningCreatinineResult.outcome(method,
                    answer(fields, "prep_crcl_lab_ml_min"), global.optString("prep_crcl_age"),
                    global.optString("prep_crcl_sex"), weight,
                    answer(fields, "prep_crcl_serum_unit"), answer(fields, "prep_crcl_serum_umol_l"),
                    answer(fields, "prep_crcl_serum_mg_dl"));
            collected = global.optString("prep_crcl_opened_collection_day", null);
            if ("yes".equals(answer(fields, DOCUMENTED))) {
                try {
                    collected = PrEPCreatinineCapture.documentedDay(answer(fields, COLLECTION_DAY), day);
                    unresolved = collected == null;
                } catch (IllegalArgumentException invalidDate) {
                    unresolved = true;
                }
            }
        }
        if (recent && !"yes".equals(request) && !"single".equals(mode)) {
            outcome = "";
            collected = null;
            unresolved = false;
        }
        String rawResultDay = answer(fields, RESULT_DATE);
        boolean documentedResult = false;
        if (!outcome.isEmpty() && !rawResultDay.isEmpty()) {
            try {
                PrEPCreatinineCapture.resultDay(rawResultDay, collected, day);
                documentedResult = true;
            } catch (IllegalArgumentException invalidDate) {
                unresolved = true;
            }
        }
        boolean low = "below_60".equals(outcome);
        boolean hasCurrent = !unresolved && ((collected != null || documentedResult) && !outcome.isEmpty()
                || low && ("single".equals(mode) || "no".equals(answer(fields, DOCUMENTED))));
        Set<Reason> reasons = EnumSet.noneOf(Reason.class);
        unresolved |= !outcome.isEmpty() && !hasCurrent;
        String treatment = "already_has_diabetes".equals(diabetes) ? "diabetes_treatment_known"
                : "screened".equals(diabetes) && "positive".equals(PrEPScreeningDiabetes.screenedResult(
                        glucose, global.optString(PrEPScreeningDiabetes.RECORDED_SCREENED_GLUCOSE)))
                        ? "diabetes_treatment_new" : null;
        if (treatment != null && Reason.DIABETES_TREATMENT.matches(answer(fields, treatment))) {
            reasons.add(Reason.DIABETES_TREATMENT);
        }
        boolean reuse = recent && !"yes".equals(request) && !"single".equals(mode);
        if ((hasCurrent && low) || (reuse && global.optBoolean("prep_crcl_prior_low"))) {
            reasons.add(Reason.LOW_CLEARANCE);
        } else if ((hasCurrent && !low) || reuse) {
            reasons.add(Reason.VALID_CLEARANCE);
        }
        if (!serumScreening && (PrEPScreeningKidneyTreatment.hasKnownDisease(kidney)
                || (hasCurrent ? low : !unresolved && history.optBoolean("low")))) {
            reasons.add(Reason.KIDNEY_DISEASE);
        }
        boolean currentQualifies = hasCurrent && !low && collected != null
                && day.isBefore(LocalDate.parse(collected).plusMonths(6));
        // Match the saved serum decision. The older direct CrCl flow still uses this restriction.
        if ((!serumScreening || "lab".equals(method)) && !reuseFlow
                && Boolean.TRUE.equals(PrEPScreeningDiabetes.diabetesContext(diabetes, glucose,
                global.optString(PrEPScreeningDiabetes.RECORDED_SCREENED_GLUCOSE)))
                && !currentQualifies && !history.optBoolean("qualifying")
                && !history.optBoolean("incomplete") && !unresolved) {
            reasons.add(Reason.DIABETES_WITHOUT_QUALIFYING_CLEARANCE);
        }
        if (!(serumScreening && isSerumKidneyAnswer(kidney)) && "yes".equals(answer(fields, MEDICINES))
                && !kidney.isEmpty() && !"not_treated".equals(kidney)) {
            reasons.add(Reason.NEPHROTOXIC_MEDICINE);
        }
        return reasons;
    }

    private static String answer(JSONArray fields, String key) {
        JSONObject field = org.smartregister.util.JsonFormUtils.getFieldJSONObject(fields, key);
        return field == null ? "" : Utils.getValueAfterTranslation(field);
    }

    private static JsonArray boundObservations(Visit visit, Event event, LocalDate day) {
        require(visit != null && event != null && day != null && visit.getVisitId() != null
                && !visit.getVisitId().isEmpty() && visit.getBaseEntityId() != null && !visit.getBaseEntityId().isEmpty()
                && visit.getFormSubmissionId() != null && !visit.getFormSubmissionId().isEmpty()
                && visit.getBaseEntityId().equals(event.getBaseEntityId())
                && visit.getFormSubmissionId().equals(event.getFormSubmissionId())
                && PrEP_FOLLOWUP_VISIT.equals(visit.getVisitType()) && PrEP_FOLLOWUP_VISIT.equals(event.getEventType())
                && onDay(visit.getDate(), day) && onDay(event.getEventDate(), day));
        JsonObject saved = GSON.fromJson(visit.getJson(), JsonObject.class);
        require(visit.getBaseEntityId().equals(saved.get("baseEntityId").getAsString())
                && visit.getFormSubmissionId().equals(saved.get("formSubmissionId").getAsString())
                && PrEP_FOLLOWUP_VISIT.equals(saved.get("eventType").getAsString())
                && Objects.equals(GSON.toJsonTree(event.getObs()), saved.get("obs")));
        JsonObject routing = saved.getAsJsonObject("details");
        String captureVisit = routing == null ? null : text(routing, PrEPCreatinineRegistration.LINK_VISIT);
        require(captureVisit == null || visit.getVisitId().equals(captureVisit));
        return saved.getAsJsonArray("obs");
    }

    private static PrEPDiabetesScreening.Assessment diabetesAssessment(VisitRepository repository, Visit visit,
                                                                        Answers answers) {
        try {
            String status = answers.read(PrEPDiabetesScreening.STATUS);
            if (status == null) {
                return null;
            }
            answers.read(PrEPDiabetesScreening.SCREENED_GLUCOSE);
            answers.read(PrEPDiabetesScreening.KNOWN_GLUCOSE);
            answers.read(PrEPDiabetesScreening.TREATMENT);
            PrEPDiabetesScreening.Assessment diabetes = PrEPDiabetesScreening.readDraft(repository, visit);
            return diabetes == null ? PrEPDiabetesScreening.readSubmitted(repository, visit) : diabetes;
        } catch (JSONException | RuntimeException invalid) {
            return null;
        }
    }

    private static String currentAnswer(JsonArray observations, Map<String, List<VisitDetail>> details, Visit visit,
                                        LocalDate day, String key) {
        JsonObject match = null;
        for (int i = 0; i < observations.size(); i++) {
            JsonObject obs = observations.get(i).getAsJsonObject();
            if (key.equalsIgnoreCase(text(obs, "formSubmissionField"))
                    || key.equalsIgnoreCase(text(obs, "fieldCode"))) {
                require(match == null && key.equals(text(obs, "formSubmissionField")));
                match = obs;
            }
        }
        List<VisitDetail> rows = details.get(key);
        if (match == null) {
            require(rows == null || rows.isEmpty());
            return null;
        }
        JsonArray values = match.getAsJsonArray("values");
        require(values != null && values.size() == 1 && values.get(0).isJsonPrimitive()
                && values.get(0).getAsJsonPrimitive().isString() && rows != null && rows.size() == 1);
        String value = values.get(0).getAsString();
        VisitDetail row = rows.get(0);
        require(row != null && row.getVisitDetailsId() != null && !row.getVisitDetailsId().isEmpty()
                && key.equals(row.getVisitKey()) && visit.getVisitId().equals(row.getVisitId())
                && (row.getBaseEntityId() == null || visit.getBaseEntityId().equals(row.getBaseEntityId()))
                && onDay(row.getCreatedAt(), day) && onDay(row.getUpdatedAt(), day)
                && !row.getUpdatedAt().before(row.getCreatedAt()) && value.equals(row.getDetails())
                && match.equals(GSON.fromJson(row.getJsonDetails(), JsonObject.class)));
        if (KIDNEY.equals(key) || PrEPCreatinineCapture.KNOWN_KIDNEY_DISEASE.equals(key)
                || TESTED.equals(key) || GIVEN.equals(key)
                || DOCUMENTED.equals(key) || "client_weight".equals(key) || RESULT_DATE.equals(key)
                || PrEPCreatinineReuse.REQUEST.equals(key)) {
            require(key.equals(text(match, "fieldCode")) && "concept".equals(text(match, "fieldType")));
        } else if (CLEARANCE.equals(key) || OUTCOME.equals(key) || CAPTURE.equals(key) || TARGET.equals(key)
                || COLLECTION_DAY.equals(key) || PrEPCreatinineReuse.REUSED.equals(key)
                || RESULT_AGE.equals(key) || RESULT_SEX.equals(key)
                || RESULT_WEIGHT.equals(key)) {
            require(key.equals(text(match, "fieldCode")) && "formsubmissionField".equals(text(match, "fieldType")));
        }
        return value;
    }

    private static Measurement currentMeasurement(VisitRepository repository, Visit visit, Answers answers,
                                                   LocalDate clinicDay) throws JSONException {
        String tested = answers.read(TESTED);
        if (tested == null || "no".equals(tested)) {
            return null;
        }
        if (hasWithdrawnTest(answers)) {
            return null;
        }
        String given = answers.read(GIVEN);
        if ("no".equals(given)) {
            // A waiting specimen does not supply a result, even if an old draft retained result fields.
            return null;
        }
        String capture = answers.read(CAPTURE);
        String clearance = answers.read(CLEARANCE);
        String outcome = answers.read(OUTCOME);
        require("yes".equals(tested) && "yes".equals(capture));
        JsonObject routing = GSON.fromJson(visit.getJson(), JsonObject.class).getAsJsonObject("details");
        require(routing != null && visit.getVisitId().equals(text(routing, PrEPCreatinineRegistration.LINK_VISIT)));
        require("yes".equals(given));
        Result result = verifiedResult(answers, clearance, outcome);
        String collected = PrEPCreatinineCapture.documentedDay(answers.read(COLLECTION_DAY), clinicDay);
        String documentation = answers.read(DOCUMENTED);
        String target = answers.read(TARGET);
        String savedResultDay = answers.read(RESULT_DATE);
        LocalDate resultDay = savedResultDay == null ? null
                : LocalDate.parse(PrEPCreatinineCapture.resultDay(savedResultDay, collected, clinicDay));
        if (target == null) {
            require(collected != null ? "yes".equals(documentation)
                    : "no".equals(documentation) && ("below_60".equals(result.outcome) || resultDay != null));
        } else {
            verifyPendingMeasurement(repository, visit, target, collected, documentation, result, resultDay);
        }
        return new Measurement(collected == null ? null : LocalDate.parse(collected), result, visit.getVisitId(),
                visit.getFormSubmissionId(), target, true, resultDay);
    }

    private static boolean hasWithdrawnTest(Answers answers) throws JSONException {
        // Old drafts can retain children of a withdrawn test. Earlier verified results still apply.
        String knownKidney = answers.read(PrEPCreatinineCapture.KNOWN_KIDNEY_DISEASE);
        return (knownKidney == null && "not_treated".equals(answers.read(KIDNEY)))
                || ("yes".equals(answers.read(MEDICINES)) && !isSerumKidneyAnswer(knownKidney));
    }

    private static void verifyPendingMeasurement(VisitRepository repository, Visit visit, String target, String collected,
            String documentation, Result result, LocalDate resultDay) throws JSONException {
        SQLiteDatabase db = repository.getReadableDatabase();
        State specimen = PrEPCreatinineSpecimens.revision(db, visit.getBaseEntityId(), target);
        require(specimen != null && specimen.status == PrEPCreatinineSpecimens.Status.PENDING
                && !specimen.selection.sourceVisitId.equals(visit.getVisitId())
                && PrEPCreatinineSpecimens.isCurrent(db, specimen.selection)
                && (specimen.collectionDay == null
                        ? collected == null ? ("below_60".equals(result.outcome) || resultDay != null) && !"yes".equals(documentation)
                                : "yes".equals(documentation)
                        : specimen.collectionProof != null && collected.equals(specimen.collectionDay)));
        verifyOrigin(db, specimen);
    }

    private static boolean belongsToSelection(State state, Visit visit) {
        // An older submission carrying the same visit ID is outside the current and historical scopes.
        return visit.getVisitId().equals(state.selection.sourceVisitId)
                || state.resultSource != null && visit.getVisitId().equals(state.resultSource.visitId);
    }

    static final class EarlierMeasurements {
        final boolean hasVerifiedResult;
        final Measurement latest;

        EarlierMeasurements(boolean hasVerifiedResult, Measurement latest) {
            this.hasVerifiedResult = hasVerifiedResult;
            this.latest = latest;
        }
    }

    static EarlierMeasurements earlierMeasurements(SQLiteDatabase db, String client, String currentVisit,
                                                   long now, LocalDate clinicDay) {
        List<Measurement> verified = new ArrayList<>();
        boolean incomplete = false;
        for (State state : PrEPCreatinineSpecimens.results(db, client)) {
            if (Objects.equals(currentVisit, state.selection.sourceVisitId)
                    || state.resultSource != null && (Objects.equals(currentVisit, state.resultSource.visitId)
                        || state.resultSource.recordedAt >= now)) {
                continue;
            }
            try {
                verified.add(historicalMeasurement(db, state, clinicDay));
            } catch (JSONException | RuntimeException unverified) {
                incomplete = true;
            }
        }
        Measurement latest = latest(verified);
        boolean unambiguous = !incomplete && latest != null && verified.stream().noneMatch(other ->
                other.collectionDay.equals(latest.collectionDay) && other.low() != latest.low());
        return new EarlierMeasurements(!verified.isEmpty(), unambiguous ? latest : null);
    }

    /** Read the result recorded by this processed Screening submission for selected visit History. */
    public static Measurement selectedHistory(VisitRepository repository, String clientId, String visitId,
                                              String submissionId, long serviceTime) {
        try {
            SQLiteDatabase db = repository.getReadableDatabase();
            State state = PrEPCreatinineSpecimens.recordedBy(db, clientId, visitId, submissionId);
            if (state == null) {
                Visit current = repository.getPrEPVisit(clientId, visitId, submissionId);
                if (current == null || current.getDate().getTime() != serviceTime) {
                    return null;
                }
                JSONObject local = new JSONObject(current.getJson());
                String retainedDisposition = PrEPCreatinineRegistration.retainedPendingDisposition(db, current, local);
                if (retainedDisposition != null) {
                    State retainedResult = PrEPCreatinineSpecimens.recordedBy(db, clientId, visitId, retainedDisposition);
                    return retainedResult == null ? null
                            : verifyRecordedMeasurement(db, retainedResult, PrEPScreeningHivHistory.clinicDay(serviceTime));
                }
                State retained = PrEPCreatinineRegistration.retainedHistoryResult(db, current, local);
                return retained == null ? null : new Measurement(LocalDate.parse(retained.collectionDay),
                        retained.resultSource.input, visitId, retained.resultSource.submissionId,
                        retained.selection.revision, false, PrEPCreatinineRegistration.recordedResultDay(db, retained));
            }
            if (state.resultSource == null || state.selection.revision.equals(submissionId)
                    || state.resultSource.recordedAt != serviceTime) {
                return null;
            }
            return verifyRecordedMeasurement(db, state, PrEPScreeningHivHistory.clinicDay(serviceTime));
        } catch (JSONException | RuntimeException unverified) {
            return null;
        }
    }

    static Measurement verifiedSpecimenResult(SQLiteDatabase db, State state, LocalDate clinicDay) {
        try {
            return PrEPCreatinineSpecimens.isCurrent(db, state.selection)
                    ? verifyRecordedMeasurement(db, state, clinicDay) : null;
        } catch (JSONException | RuntimeException invalid) {
            return null;
        }
    }

    private static Measurement historicalMeasurement(SQLiteDatabase db, State state, LocalDate clinicDay)
            throws JSONException {
        require(state.collectionDay != null && state.collectionProof != null
                && PrEPCreatinineSpecimens.isCurrent(db, state.selection));
        return verifyRecordedMeasurement(db, state, clinicDay);
    }

    private static Measurement verifyRecordedMeasurement(SQLiteDatabase db, State state, LocalDate clinicDay)
            throws JSONException {
        Selection selected = state.selection;
        PrEPCreatinineSpecimens.ResultSource source = state.resultSource;
        require(source != null && source.input != null && state.previousRevision != null
                && ((state.collectionDay == null) == (state.collectionProof == null)));
        State previous = PrEPCreatinineSpecimens.revision(db, new Selection(selected.clientId, selected.sourceVisitId,
                selected.sourceSubmissionId, selected.specimenId, state.previousRevision));
        LocalDate day = state.collectionDay == null ? null : LocalDate.parse(state.collectionDay);
        LocalDate recorded = PrEPScreeningHivHistory.clinicDay(source.recordedAt);
        require(previous != null && (day == null || !day.isAfter(recorded)) && !recorded.isAfter(clinicDay)
                && Objects.equals(state.method, source.input.method) && Objects.equals(state.clearance, source.input.clearanceMlMin)
                && Objects.equals(source.outcome, source.input.outcome)
                && previous.selection.next("result").revision.equals(selected.revision)
                && (previous.collectionDay == null || previous.collectionDay.equals(state.collectionDay)));
        PrEPCreatinineResultPayload.verify(source.input);
        verifyOrigin(db, state);
        if (selected.revision.equals(source.submissionId)) {
            verifyProfileResult(db, state, previous);
        } else {
            verifyScreeningResult(db, state, previous, recorded);
        }
        return new Measurement(day, source.input, source.visitId, source.submissionId, selected.revision, false,
                day == null ? recorded : day);
    }

    private static void verifyOrigin(SQLiteDatabase db, State state) throws JSONException {
        Selection selected = state.selection;
        JSONObject primary = earlierPrimary(db, state, selected.sourceVisitId, selected.sourceSubmissionId);
        State original = PrEPCreatinineSpecimens.revision(db, PrEPCreatinineSpecimens.original(
                selected.clientId, selected.sourceVisitId, selected.sourceSubmissionId, selected.specimenId));
        require(original != null && original.status == PrEPCreatinineSpecimens.Status.PENDING
                && (original.collectionDay == null || original.collectionDay.equals(state.collectionDay)));
        if ("yes".equals(PrEPCreatinineRegistration.answer(primary, CAPTURE)) || state.replacesSpecimen != null) {
            boolean replacement = state.replacesSpecimen != null;
            JSONObject companion = PrEPCreatinineRegistration.storedEvent(db,
                    PrEPCreatinineRegistration.derivedCompanion(selected.sourceSubmissionId), selected.clientId,
                    replacement ? PrEPCreatinineMutation.EVENT_TYPE : TEST_RESULTS_EVENT);
            verifyCompanion(companion, selected.sourceVisitId, selected.sourceSubmissionId, selected.specimenId);
            String day = PrEPCreatinineCapture.documentedDay(PrEPCreatinineRegistration.answer(
                    primary, replacement ? PrEPCreatinineLoss.DAY : COLLECTION_DAY),
                    PrEPScreeningHivHistory.clinicDay(DateTime.parse(primary.getString("eventDate")).getMillis()));
            require(Objects.equals(day, original.collectionDay));
            if (replacement) {
                JSONObject target = new JSONObject(companion.getJSONObject("details")
                        .getString(PrEPCreatinineMutation.TARGET));
                require(original.selection.revision.equals(target.opt("replacementRevision"))
                        && selected.specimenId.equals(target.opt("replacementRow"))
                        && original.collectionDay != null && original.collectionDay.equals(target.opt("replacementDay")));
            } else {
                require(day == null || "yes".equals(PrEPCreatinineRegistration.answer(primary, DOCUMENTED)));
            }
        } else {
            // Profile can record a typed result against a verified pre-numeric pending projection.
            PrEPCreatinineMutation.requireProjection(db, selected);
            require("yes".equals(PrEPCreatinineRegistration.answer(primary, TESTED))
                    && "no".equals(PrEPCreatinineRegistration.answer(primary, GIVEN)));
        }
    }

    private static JSONObject earlierPrimary(SQLiteDatabase db, State state, String visit, String submission)
            throws JSONException {
        String client = state.selection.clientId;
        JSONObject primary = PrEPCreatinineRegistration.storedEvent(db, submission, client, PrEP_FOLLOWUP_VISIT);
        JSONObject routing = primary.optJSONObject("details");
        boolean linked = routing != null && visit.equals(routing.opt(PrEPCreatinineRegistration.LINK_VISIT));
        require(routing == null || !routing.has(PrEPCreatinineRegistration.LINK_VISIT) || linked);
        String sql = "SELECT v.base_entity_id, v.visit_id, v.form_submission_id, v.visit_type, v.processed,"
                + " s.submitted, v.visit_json, v.visit_date FROM " + VisitRepository.VISIT_TABLE + " v"
                + " LEFT JOIN prep_visit_state s ON s.visit_id = v.visit_id"
                + " WHERE v.visit_id = ? OR v.form_submission_id = ? LIMIT 2";
        try (Cursor rows = db.rawQuery(sql, new String[]{visit, submission})) {
            if (!rows.moveToFirst()) {
                // The download writer binds the companion to the visit attested by its queued primary.
                require(linked);
                return primary;
            }
            require(client.equals(rows.getString(0)) && visit.equals(rows.getString(1))
                    && PrEP_FOLLOWUP_VISIT.equals(rows.getString(3)) && rows.getInt(4) == 1 && rows.getInt(5) == 1);
            String currentSubmission = rows.getString(2);
            JSONObject local = new JSONObject(rows.getString(6));
            long serviceTime = rows.getLong(7);
            require(!rows.moveToNext() && client.equals(local.opt("baseEntityId"))
                    && currentSubmission.equals(local.opt("formSubmissionId"))
                    && PrEP_FOLLOWUP_VISIT.equals(local.opt("eventType")));
            boolean correctedResult = false;
            if (!submission.equals(currentSubmission)) {
                require(linked);
                // A processed History replacement may retain the original specimen evidence.
                Visit current = new Visit();
                current.setBaseEntityId(client);
                current.setVisitId(visit);
                current.setFormSubmissionId(currentSubmission);
                current.setDate(new java.util.Date(serviceTime));
                current.setProcessed(true);
                String retainedSubmission = PrEPCreatinineRegistration.retainedPendingDisposition(db, current, local);
                if (retainedSubmission == null) {
                    retainedSubmission = PrEPCreatinineRegistration.retainedHistoryCaptureSubmission(db, current, local);
                    // A verified serum edit retains the original collection but records the new
                    // measurement under the Profile revision, checked separately in verifyProfileResult.
                    correctedResult = submission.equals(state.selection.sourceSubmissionId)
                            && visit.equals(state.selection.sourceVisitId)
                            && state.selection.revision.equals(retainedSubmission)
                            && state.resultSource != null && retainedSubmission.equals(state.resultSource.submissionId);
                }
                require(correctedResult || submission.equals(retainedSubmission));
            }
            for (String key : new String[]{CAPTURE, TESTED, GIVEN, TARGET, DOCUMENTED, COLLECTION_DAY, CLEARANCE, OUTCOME, RESULT_DATE,
                    PrEPCreatinineLoss.DAY}) {
                if (correctedResult && (CLEARANCE.equals(key) || OUTCOME.equals(key))) {
                    continue;
                }
                require(Objects.equals(PrEPCreatinineRegistration.answer(primary, key),
                        PrEPCreatinineRegistration.answer(local, key)));
            }
            return primary;
        }
    }

    private static void verifyCompanion(JSONObject companion, String visit, String submission, String specimen)
            throws JSONException {
        JSONObject link = companion.getJSONObject("details");
        require(PREP_HEPATITIS_AND_CRCL_TEST_RESULTS.equals(companion.opt("entityType"))
                && visit.equals(link.opt(PrEPCreatinineRegistration.LINK_VISIT))
                && submission.equals(link.opt("prep_crcl_capture_submission_v1"))
                && specimen.equals(PrEPCreatinineRegistration.answer(companion, "visit_id"))
                && "crcl".equals(PrEPCreatinineRegistration.answer(companion, "test_type")));
    }

    private static void verifyScreeningResult(SQLiteDatabase db, State state, State previous, LocalDate recorded)
            throws JSONException {
        PrEPCreatinineSpecimens.ResultSource source = state.resultSource;
        JSONObject primary = earlierPrimary(db, state, source.visitId, source.submissionId);
        Answers answers = key -> PrEPCreatinineRegistration.answer(primary, key);
        String target = answers.read(TARGET);
        boolean newSpecimen = target == null;
        require("yes".equals(answers.read(CAPTURE)) && "yes".equals(answers.read(TESTED)) && "yes".equals(answers.read(GIVEN))
                && DateTime.parse(primary.getString("eventDate")).getMillis() == source.recordedAt
                && source.input.equals(verifiedResult(answers, answers.read(CLEARANCE), answers.read(OUTCOME)))
                && (newSpecimen ? source.visitId.equals(state.selection.sourceVisitId)
                        && source.submissionId.equals(state.selection.sourceSubmissionId)
                        : !source.visitId.equals(state.selection.sourceVisitId) && target.equals(previous.selection.revision)
                                && previous.status == PrEPCreatinineSpecimens.Status.PENDING));
        String day = PrEPCreatinineCapture.documentedDay(answers.read(COLLECTION_DAY), recorded);
        boolean documented = "yes".equals(answers.read(DOCUMENTED));
        require(Objects.equals(state.collectionDay, day) && (day == null ? !documented : documented
                || !newSpecimen && day.equals(previous.collectionDay) && previous.collectionProof != null));
        String resultDay = answers.read(RESULT_DATE);
        if (resultDay != null) {
            PrEPCreatinineCapture.resultDay(resultDay, state.collectionDay, recorded);
        }
        if (!newSpecimen) {
            JSONObject companion = PrEPCreatinineRegistration.storedEvent(db,
                    PrEPCreatinineRegistration.derivedCompanion(source.submissionId), state.selection.clientId,
                    PrEPCreatinineMutation.EVENT_TYPE);
            verifyCompanion(companion, source.visitId, source.submissionId, source.visitId + "-crcl");
            JSONObject details = companion.getJSONObject("details");
            require(target.equals(details.opt(TARGET)));
            JSONObject proof = new JSONObject(details.getString(PrEPCreatinineMutation.TARGET));
            verifyMutationIdentity(proof, previous, state);
            require(proof.has("collection") && Objects.equals(day, proof.isNull("collection")
                    ? null : proof.getString("collection"))
                    && Boolean.valueOf(documented).equals(proof.opt("documented"))
                    && source.input.equals(PrEPCreatinineResultPayload.decode(proof.getString("result"))));
        }
    }

    private static void verifyProfileResult(SQLiteDatabase db, State state, State previous) throws JSONException {
        PrEPCreatinineSpecimens.ResultSource source = state.resultSource;
        JSONObject mutation = PrEPCreatinineRegistration.storedEvent(db, source.submissionId,
                state.selection.clientId, PrEPCreatinineMutation.EVENT_TYPE);
        JSONObject payload = new JSONObject(mutation.getJSONObject("details").getString(PrEPCreatinineProfileStore.TRACK));
        verifyMutationIdentity(payload, previous, state);
        require(PREP_HEPATITIS_AND_CRCL_TEST_RESULTS.equals(mutation.opt("entityType"))
                && state.selection.sourceVisitId.equals(source.visitId)
                && DateTime.parse(mutation.getString("eventDate")).getMillis() == source.recordedAt
                && state.collectionDay.equals(payload.opt("collection"))
                && state.collectionProof.name().equals(payload.opt("proof"))
                && payload.getLong("recorded") == source.recordedAt
                && source.input.equals(PrEPCreatinineResultPayload.decode(payload.getString("result")))
                && state.selection.specimenId.equals(PrEPCreatinineRegistration.answer(mutation, "visit_id"))
                && "crcl".equals(PrEPCreatinineRegistration.answer(mutation, "test_type")));
    }

    private static void verifyMutationIdentity(JSONObject payload, State previous, State state) throws JSONException {
        JSONObject identity = PrEPCreatinineMutation.identity(previous.selection, state.selection.revision);
        for (java.util.Iterator<String> keys = identity.keys(); keys.hasNext();) {
            String key = keys.next();
            require(Objects.equals(identity.get(key), payload.opt(key)));
        }
    }

    private static Result verifiedResult(Answers answers, String clearance, String outcome) throws JSONException {
        String method = answers.read("prep_crcl_method");
        boolean lab = "lab".equals(method);
        String unit = lab ? "ml_min" : answers.read("prep_crcl_serum_unit");
        String raw = answers.read(lab ? "prep_crcl_lab_ml_min"
                : "umol_l".equals(unit) ? "prep_crcl_serum_umol_l" : "prep_crcl_serum_mg_dl");
        return PrEPCreatinineResultPayload.verify(new Result(method, unit, raw,
                lab ? null : PrEPCreatinineCapture.serumWeight(answers.read(RESULT_WEIGHT), answers.read("client_weight")),
                lab ? null : answers.read(RESULT_AGE),
                lab ? null : answers.read(RESULT_SEX), clearance, outcome));
    }

    private static Measurement latest(List<Measurement> measurements) {
        Measurement latest = null;
        for (Measurement candidate : measurements) {
            if (candidate.current) {
                return candidate;
            }
            if (latest == null || candidate.collectionDay.isAfter(latest.collectionDay)) {
                latest = candidate;
            }
        }
        return latest;
    }

    private static String text(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : null;
    }

    private static boolean onDay(Date value, LocalDate day) {
        return value != null && day.equals(PrEPScreeningHivHistory.clinicDay(value.getTime()));
    }

    private static void require(boolean consistent) {
        if (!consistent) {
            throw new IllegalArgumentException("Inconsistent exact creatinine evidence");
        }
    }

    @FunctionalInterface
    private interface Answers {
        String read(String key) throws JSONException;
    }
}
