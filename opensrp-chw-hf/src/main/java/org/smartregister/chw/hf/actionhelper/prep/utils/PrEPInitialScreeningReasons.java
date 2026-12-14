package org.smartregister.chw.hf.actionhelper.prep.utils;

import static com.vijay.jsonwizard.constants.JsonFormConstants.ENCOUNTER_TYPE;
import static com.vijay.jsonwizard.constants.JsonFormConstants.FIELDS;
import static com.vijay.jsonwizard.constants.JsonFormConstants.MLS.PROPERTIES_FILE_NAME;
import static com.vijay.jsonwizard.constants.JsonFormConstants.STEP1;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.database.Cursor;

import androidx.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.vijay.jsonwizard.utils.Utils;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.joda.time.Years;
import org.joda.time.format.ISODateTimeFormat;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.fragment.PrEPEligibilityReasonDisplay.Reason;
import org.smartregister.chw.hf.sync.utils.PrEPScreeningOutcome;
import org.smartregister.chw.hf.sync.utils.PrEPVisitRevisions;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Arrays;
import java.util.Date;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TimeZone;

import timber.log.Timber;

/** Eligibility for the verified first PrEP Screening. */
public final class PrEPInitialScreeningReasons {
    private static final Gson GSON = new Gson();
    private static final String INITIAL = "prep_part17_initial_screening";
    private static final String UNDER_15 = "prep_part17_age_under_15";
    private static final String FIRST_TEST_REQUIRED = "prep_hiv_first_test_required";
    private static final String VISIT_TYPE = "visit_type";
    private static final String ACUTE_HIV = "acute_hiv";
    private static final String SELECTED_VISIT = "prep_part17_visit_id";
    private static final String SELECTED_SUBMISSION = "prep_part17_submission_id";
    private static final String DISPOSITION = "prep_initial_screening_disposition";
    private static final String WEIGHT = PrEPScreeningWeightCriterion.FIELD;
    private static final String DECISION = "should_initiate";
    private static final String TESTING = PrEPScreeningHivHistory.TESTING;
    private static final String RESULT = PrEPScreeningHivHistory.RESULT;
    private static final String INITIATION_STATUS = "prep_status";
    private static final String[] SCREENING_ANSWERS = {TESTING, RESULT, WEIGHT, ACUTE_HIV};
    private static final String[] DOCUMENTED_FIELDS = {VISIT_TYPE, TESTING, RESULT, WEIGHT, ACUTE_HIV};

    public enum Disposition { ELIGIBLE, INELIGIBLE }

    private enum Evidence { CHECKLIST, DRAFT, COMPLETED_HISTORY }

    private PrEPInitialScreeningReasons() {
    }

    public static void prepare(JSONObject form, String clientId, Map<String, List<VisitDetail>> details,
                        boolean canUseInitialPath, String visitId, String submissionId) throws JSONException {
        JSONObject global = form.getJSONObject("global");
        global.put(INITIAL, false);
        global.remove(UNDER_15);
        global.remove(SELECTED_VISIT);
        global.remove(SELECTED_SUBMISSION);
        if (!isNewClientScreening(form, clientId, details, canUseInitialPath, visitId, submissionId)) {
            return;
        }

        try {
            VisitRepository visits = KvpLibrary.getInstance().visitRepository();
            Date now = new Date();
            TimeZone zone = TimeZone.getDefault();
            Visit draft = visits.getPrEPDraft(clientId, visitId, submissionId, now, zone);
            if (draft == null || !visits.isPrEPVisitDraft(visitId)) {
                return;
            }
            if (!hasNewClientObservation(draft)) {
                return;
            }

            boolean reopened = PrEPVisitRevisions.isReopenedScreening(selectedEvent(draft))
                    && savedDisposition(draft, details, Evidence.DRAFT) != null;
            LocalDate birthDate = registeredBirthDate(visits, clientId, !reopened);
            LocalDate screeningDay = reopened ? PrEPScreeningHivHistory.clinicDay(draft.getDate().getTime())
                    : new LocalDate(now.getTime(), DateTimeZone.forTimeZone(zone));
            if (birthDate != null && !birthDate.isAfter(screeningDay)) {
                global.put(UNDER_15, Years.yearsBetween(birthDate, screeningDay).getYears() < 15);
                global.put(SELECTED_VISIT, visitId);
                global.put(SELECTED_SUBMISSION, submissionId);
                global.put(INITIAL, true);
            }
        } catch (RuntimeException e) {
            // An unreadable or malformed prerequisite leaves native Screening relevance in charge.
            Timber.w("Could not verify initial PrEP Screening context (%s)", e.getClass().getSimpleName());
        }
    }

    private static boolean isNewClientScreening(JSONObject form, String clientId,
                                                Map<String, List<VisitDetail>> details, boolean canUseInitialPath,
                                                String visitId, String submissionId) {
        if (!canUseInitialPath || !isScreening(form) || clientId == null || clientId.isEmpty()
                || visitId == null || submissionId == null) {
            return false;
        }

        // The PrEP interactor loads these details by the validated selection. Combined visit
        // details can have an unset client ID, so check their ownership against the active draft.
        VisitDetail type = exactDetail(details, VISIT_TYPE, clientId, visitId);
        return type != null && "new_client".equals(type.getDetails());
    }

    private static boolean hasNewClientObservation(@Nullable Visit draft) {
        if (draft == null) {
            return false;
        }
        Event event = selectedEvent(draft);
        Map<String, String> answers = codedAnswers(event, VISIT_TYPE);
        return answers != null && "new_client".equals(answers.get(VISIT_TYPE));
    }

    @Nullable
    private static LocalDate registeredBirthDate(VisitRepository visits, String clientId, boolean requireFirstVisit) {
        // The visit repository covers local and retained visits. The projection also catches a
        // prior processed follow-up that is absent from the local visit list.
        String query = "SELECT m.dob FROM ec_family_member m JOIN ec_prep_register r"
                + " ON r.base_entity_id = m.base_entity_id WHERE m.base_entity_id = ?"
                + (requireFirstVisit ? " AND (SELECT COUNT(*) FROM " + VisitRepository.VISIT_TABLE
                + " v WHERE v.base_entity_id = m.base_entity_id AND v.visit_type = ?) = 1"
                + " AND NOT EXISTS (SELECT 1 FROM ec_prep_followup f WHERE f.entity_id = m.base_entity_id)" : "");
        try (Cursor cursor = visits.getReadableDatabase().rawQuery(query,
                requireFirstVisit ? new String[]{clientId, Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT}
                        : new String[]{clientId})) {
            if (!cursor.moveToFirst()) {
                return null;
            }
            String dob = cursor.getString(0);
            if (cursor.moveToNext() || dob == null || !dob.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}(?:T.*)?")) {
                return null;
            }
            return ISODateTimeFormat.dateOptionalTimeParser().withOffsetParsed().parseDateTime(dob).toLocalDate();
        }
    }

    private static boolean isScreening(@Nullable JSONObject form) {
        return form != null && "PrEP Screening".equals(form.optString(ENCOUNTER_TYPE))
                && Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(form.optString(PROPERTIES_FILE_NAME))
                && form.optInt("count") == 1 && form.optJSONObject(STEP1) != null;
    }

    public static boolean hasContext(@Nullable JSONObject form) {
        JSONObject global = isScreening(form) ? form.optJSONObject("global") : null;
        return global != null && Boolean.TRUE.equals(global.opt(INITIAL))
                && Boolean.TRUE.equals(global.opt(FIRST_TEST_REQUIRED)) && global.opt(UNDER_15) instanceof Boolean;
    }

    /** A null result is unavailable. An empty set means all warning inputs have cleared. */
    @Nullable
    public static Set<Reason> currentReasons(JSONObject form) {
        if (!hasContext(form)) {
            return null;
        }
        JSONArray fields = form.optJSONObject(STEP1).optJSONArray(FIELDS);
        if (fields == null) {
            return null;
        }

        return reasons(form.optJSONObject("global").optBoolean(UNDER_15), answer(fields, TESTING),
                answer(fields, RESULT), PrEPScreeningWeightCriterion.evaluate(answer(fields, WEIGHT)),
                answer(fields, ACUTE_HIV));
    }

    @Nullable
    private static Set<Reason> reasons(boolean under15, String testing, String result,
                                       PrEPScreeningWeightCriterion.Result weight, String symptoms) {
        Set<Reason> reasons = EnumSet.noneOf(Reason.class);
        if (under15) {
            reasons.add(Reason.AGE_BELOW_MINIMUM);
        }

        boolean negative = "tested_received_results".equals(testing) && "negative".equals(result);
        if ("tested_received_results".equals(testing)) {
            if ("positive".equals(result) || "indeterminate".equals(result)) {
                reasons.add(Reason.HIV_RESULT_NOT_NEGATIVE);
            }
        } else if (withoutResult(testing)) {
            reasons.add(Reason.REQUIRED_HIV_TEST_NO_RESULT);
        }

        if (weight == PrEPScreeningWeightCriterion.Result.FAILS_WEIGHT) {
            reasons.add(Reason.WEIGHT_BELOW_MINIMUM);
        }
        if ("yes".equals(symptoms)) {
            reasons.add(Reason.ACUTE_HIV_SYMPTOMS);
        }

        boolean cleared = negative && weight == PrEPScreeningWeightCriterion.Result.PASSES_WEIGHT
                && "no".equals(symptoms);
        return cleared || !reasons.isEmpty() ? reasons : null;
    }

    private static boolean withoutResult(String testing) {
        return "refused_testing".equals(testing) || "refused_results".equals(testing) || "not_tested".equals(testing);
    }

    /** Records the outcome on the new local Screening detail as part of Card Save. */
    public static void recordDisposition(Visit previous, Map<String, List<VisitDetail>> previousDetails,
                                         Visit replacement, JSONObject prepared, JSONObject returned,
                                         Event screening) throws JSONException {
        String clientId = previous.getBaseEntityId();
        String visitId = previous.getVisitId();
        String submissionId = previous.getFormSubmissionId();
        if (!hasContext(prepared) || !isScreening(returned)
                || !visitId.equals(prepared.getJSONObject("global").optString(SELECTED_VISIT))
                || !submissionId.equals(prepared.getJSONObject("global").optString(SELECTED_SUBMISSION))) {
            return;
        }
        // Recheck the first-visit context against the draft being replaced, independent of returned globals.
        prepare(prepared, clientId, previousDetails, true, visitId, submissionId);
        if (!hasContext(prepared)) {
            return;
        }

        Map<String, String> answers = codedAnswers(screening, SCREENING_ANSWERS);
        VisitDetail weight = exactDetail(replacement.getVisitDetails(), WEIGHT, clientId, visitId);
        if (answers == null || weight == null || !Objects.equals(weight.getDetails(), answers.get(WEIGHT))) {
            return;
        }
        Disposition disposition = completedDisposition(prepared.getJSONObject("global").getBoolean(UNDER_15), answers);
        if (disposition != null) {
            writeDisposition(weight, disposition);
        }
    }

    /** Retains completion evidence for a dated correction to an already ineligible first Screening. */
    public static void retainIneligibleHistoryDisposition(Visit previous, Map<String, List<VisitDetail>> previousDetails,
                                                           Visit replacement, Event corrected) throws JSONException {
        Map<String, String> answers = codedAnswers(corrected, true, SCREENING_ANSWERS);
        if (answers == null || !"tested_received_results".equals(answers.get(TESTING))
                || completedDisposition(false, answers) != Disposition.INELIGIBLE) {
            return;
        }
        if (savedDisposition(previous, previousDetails) != Disposition.INELIGIBLE) {
            if (syncedHistoryDisposition(previous, previousDetails) == Disposition.INELIGIBLE) {
                retainSyncedHistoryDisposition(previous, previousDetails, replacement, corrected, false);
            }
            return;
        }
        VisitDetail weight = exactDetail(replacement.getVisitDetails(), WEIGHT,
                replacement.getBaseEntityId(), replacement.getVisitId());
        if (hasLinkedAnswer(weight, WEIGHT, answers.get(WEIGHT), true)) {
            writeDisposition(weight, Disposition.INELIGIBLE);
        }
    }

    private static void writeDisposition(VisitDetail weight, Disposition disposition) throws JSONException {
        // Keep draft evidence local until the transaction that queues the completed visit.
        weight.setPreProcessedType(DISPOSITION);
        weight.setPreProcessedJson(new JSONObject().put("outcome", disposition.name()).toString());
    }

    @Nullable
    private static Disposition completedDisposition(boolean under15, Map<String, String> answers) {
        String testing = answers.get(TESTING);
        String result = answers.get(RESULT);
        String symptoms = answers.get(ACUTE_HIV);
        PrEPScreeningWeightCriterion.Result weight = PrEPScreeningWeightCriterion.evaluate(answers.get(WEIGHT));
        boolean hivAnswered = "tested_received_results".equals(testing)
                ? "negative".equals(result) || "positive".equals(result) || "indeterminate".equals(result)
                : withoutResult(testing) && result == null;
        if (!hivAnswered || weight == PrEPScreeningWeightCriterion.Result.UNAVAILABLE_OR_INVALID
                || !("yes".equals(symptoms) || "no".equals(symptoms))) {
            return null;
        }
        Set<Reason> reasons = reasons(under15, testing, result, weight, symptoms);
        if (reasons == null) {
            return null;
        }
        return reasons.isEmpty() ? Disposition.ELIGIBLE : Disposition.INELIGIBLE;
    }

    @Nullable
    public static Disposition savedDisposition(Visit visit, Map<String, List<VisitDetail>> details) {
        return savedDisposition(visit, details, Evidence.CHECKLIST);
    }

    /** Checks the saved first-Screening evidence after local processing has cleared the staged event. */
    public static boolean hasCompletedFirstScreening(Visit visit, Map<String, List<VisitDetail>> details) {
        return completedHistoryDisposition(visit, details) != null;
    }

    @Nullable
    public static Disposition completedHistoryDisposition(Visit visit, Map<String, List<VisitDetail>> details) {
        return Boolean.TRUE.equals(visit.getProcessed()) && "".equals(visit.getPreProcessedJson())
                ? savedDisposition(visit, details, Evidence.COMPLETED_HISTORY) : null;
    }

    /** Copy a verified downloaded disposition to an amendment with unchanged Screening answers. */
    public static void retainSyncedHistoryDisposition(Visit previous, Map<String, List<VisitDetail>> previousDetails,
                                                      Visit replacement, Event corrected) throws JSONException {
        retainSyncedHistoryDisposition(previous, previousDetails, replacement, corrected, true);
    }

    private static void retainSyncedHistoryDisposition(Visit previous, Map<String, List<VisitDetail>> previousDetails,
                                                       Visit replacement, Event corrected, boolean unchanged)
            throws JSONException {
        Disposition disposition = syncedHistoryDisposition(previous, previousDetails);
        String weight = disposition == null ? null : verifiedOutcomeWeight(corrected, disposition);
        if (weight == null || (unchanged && !Objects.equals(codedAnswers(selectedEvent(previous), true, SCREENING_ANSWERS),
                codedAnswers(corrected, true, SCREENING_ANSWERS)))) {
            return;
        }
        // ANC's downloaded details retain the values without their per-detail observation JSON.
        // Bind the exact answers in the amendment so the normal Process validation can recheck them.
        Map<String, String> answers = codedAnswers(corrected, true, DOCUMENTED_FIELDS);
        Map<String, List<VisitDetail>> details = replacement.getVisitDetails();
        String client = replacement.getBaseEntityId();
        String visitId = replacement.getVisitId();
        for (String field : DOCUMENTED_FIELDS) {
            String answer = answers.get(field);
            if (answer == null ? details.containsKey(field)
                    : !hasLinkedAnswer(exactDetail(details, field, client, visitId), field, answer, false)) {
                return;
            }
        }
        for (Obs observation : corrected.getObs()) {
            if (observation != null && answers.containsKey(observation.getFormSubmissionField())) {
                exactDetail(details, observation.getFormSubmissionField(), client, visitId)
                        .setJsonDetails(GSON.toJson(observation));
            }
        }
        writeDisposition(exactDetail(details, WEIGHT, client, visitId), disposition);
    }

    @Nullable
    private static Disposition syncedHistoryDisposition(Visit visit, Map<String, List<VisitDetail>> details) {
        if (!Boolean.TRUE.equals(visit.getProcessed()) || visit.getPreProcessedJson() != null || visit.getDate() == null) {
            return null;
        }
        VisitDetail weight = exactDetail(details, WEIGHT, visit.getBaseEntityId(), visit.getVisitId());
        if (weight == null || !PrEPScreeningOutcome.PROJECTED_TYPE.equals(weight.getPreProcessedType())) {
            return null;
        }
        try {
            Event event = selectedEvent(visit);
            String encoded = weight.getPreProcessedJson();
            if (event == null || event.getDetails() == null || Boolean.TRUE.equals(event.getVoided())
                    || !Objects.equals(encoded, event.getDetails().get(PrEPScreeningOutcome.WIRE_FIELD))) {
                return null;
            }
            Disposition disposition = PrEPScreeningOutcome.read(encoded, visit.getBaseEntityId(),
                    visit.getFormSubmissionId(), PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime()));
            return disposition != null && hasLinkedAnswer(weight, WEIGHT, verifiedOutcomeWeight(event, disposition), false)
                    ? disposition : null;
        } catch (JsonParseException invalid) {
            return null;
        }
    }

    @Nullable
    public static Disposition submittedDisposition(Visit visit, Map<String, List<VisitDetail>> details) {
        return Boolean.FALSE.equals(visit.getProcessed()) ? savedDisposition(visit, details, Evidence.DRAFT) : null;
    }

    /** Validate the documented value against the coded answers without re-evaluating age at receipt. */
    @Nullable
    public static String verifiedOutcomeWeight(Event event, Disposition disposition) {
        Map<String, String> answers = codedAnswers(event, true, DOCUMENTED_FIELDS);
        if (disposition == null || answers == null || !"new_client".equals(answers.get(VISIT_TYPE))
                || completedDisposition(disposition == Disposition.INELIGIBLE, answers) != disposition) {
            return null;
        }
        return event.getObs().stream().filter(obs -> obs != null && answers.containsKey(obs.getFormSubmissionField()))
                .allMatch(obs -> "concept".equals(obs.getFieldType())) ? answers.get(WEIGHT) : null;
    }

    /** Attests a corrected first Screening using the age at the original encounter. */
    public static void recordCorrectedHistoryDisposition(VisitRepository repository, Visit previous,
                                                         Visit replacement, Event corrected) throws JSONException {
        Map<String, String> answers = codedAnswers(corrected, true, SCREENING_ANSWERS);
        Map<String, String> types = codedAnswers(corrected, true, VISIT_TYPE);
        if (answers == null || types == null || !"new_client".equals(types.get(VISIT_TYPE))) {
            return;
        }
        Disposition disposition = completedDisposition(false, answers);
        if (disposition == Disposition.ELIGIBLE) {
            disposition = correctedEligibleDisposition(repository, previous, replacement, answers);
        }
        VisitDetail weight = exactDetail(replacement.getVisitDetails(), WEIGHT,
                replacement.getBaseEntityId(), replacement.getVisitId());
        if (disposition != null && hasLinkedAnswer(weight, WEIGHT, answers.get(WEIGHT), true)) {
            writeDisposition(weight, disposition);
        }
    }

    private static Disposition correctedEligibleDisposition(VisitRepository repository, Visit previous,
                                                            Visit replacement, Map<String, String> answers) {
        Map<String, String> original = codedAnswers(selectedEvent(previous), true, SCREENING_ANSWERS);
        LocalDate serviceDay = PrEPScreeningHivHistory.clinicDay(replacement.getDate().getTime());
        LocalDate birthDate = registeredBirthDate(repository, replacement.getBaseEntityId(), false);
        if (birthDate == null || birthDate.isAfter(serviceDay)) {
            throw new IllegalStateException("Could not verify age on the original PrEP visit date");
        }
        boolean under15 = Years.yearsBetween(birthDate, serviceDay).getYears() < 15;
        Disposition originalDisposition = original == null ? null : completedDisposition(under15, original);
        // The verified predecessor may have been saved when exactly 35 kg failed Screening.
        boolean historicalWeightFailure = originalDisposition == Disposition.ELIGIBLE
                && PrEPScreeningWeightCriterion.isAtEligibilityMinimum(original.get(WEIGHT));
        if (originalDisposition != Disposition.INELIGIBLE && !historicalWeightFailure) {
            throw new IllegalStateException("The original PrEP Screening outcome is inconsistent");
        }
        return completedDisposition(under15, answers);
    }

    public static boolean draftHasIneligibleScreening(Visit draft, Map<String, List<VisitDetail>> details) {
        return savedDisposition(draft, details, Evidence.DRAFT) == Disposition.INELIGIBLE;
    }

    public static boolean draftHasEligibleScreening(Visit draft, Map<String, List<VisitDetail>> details) {
        return savedDisposition(draft, details, Evidence.DRAFT) == Disposition.ELIGIBLE;
    }

    /** Checks that the draft has persisted Screening answers, irrespective of PrEP eligibility. */
    public static boolean hasSavedDraftScreening(Visit draft, Map<String, List<VisitDetail>> details) {
        try {
            Map<String, String> answers = codedAnswers(selectedEvent(draft), true, WEIGHT, DECISION);
            if (answers == null) {
                return false;
            }
            String weight = answers.get(WEIGHT);
            String decision = answers.get(DECISION);
            String clientId = draft.getBaseEntityId();
            String visitId = draft.getVisitId();
            return PrEPScreeningWeightCriterion.evaluate(weight) != PrEPScreeningWeightCriterion.Result.UNAVAILABLE_OR_INVALID
                    && ("yes".equals(decision) || "no".equals(decision))
                    && hasLinkedAnswer(exactDetail(details, WEIGHT, clientId, visitId), WEIGHT, weight, true)
                    && hasLinkedAnswer(exactDetail(details, DECISION, clientId, visitId), DECISION, decision, true)
                    && matchesStagedEvent(draft);
        } catch (JsonParseException invalidPayload) {
            return false;
        }
    }

    /** Checks saved evidence for the already selected local draft before provider Submit. */
    public static boolean draftNeedsInitiation(Visit draft, Map<String, List<VisitDetail>> details) {
        if (savedDisposition(draft, details, Evidence.DRAFT) != Disposition.ELIGIBLE) {
            return false;
        }
        Map<String, String> initiation = codedAnswers(selectedEvent(draft), true, INITIATION_STATUS);
        return initiation == null || !hasLinkedAnswer(
                exactDetail(details, INITIATION_STATUS, draft.getBaseEntityId(), draft.getVisitId()),
                INITIATION_STATUS, initiation.get(INITIATION_STATUS), true);
    }

    @Nullable
    private static Disposition savedDisposition(Visit visit, Map<String, List<VisitDetail>> details,
                                                Evidence evidence) {
        boolean verifyLinks = evidence != Evidence.CHECKLIST;
        String clientId = visit.getBaseEntityId();
        String visitId = visit.getVisitId();
        VisitDetail weight = exactDetail(details, WEIGHT, clientId, visitId);
        if (weight == null || !DISPOSITION.equals(weight.getPreProcessedType()) || weight.getPreProcessedJson() == null) {
            return null;
        }
        try {
            VisitDetail type = exactDetail(details, VISIT_TYPE, clientId, visitId);
            if (!hasLinkedAnswer(type, VISIT_TYPE, "new_client", verifyLinks)) {
                return null;
            }
            Event event = selectedEvent(visit);
            Map<String, String> types = codedAnswers(event, verifyLinks, VISIT_TYPE);
            Map<String, String> answers = codedAnswers(event, verifyLinks, SCREENING_ANSWERS);
            if (types == null || !"new_client".equals(types.get(VISIT_TYPE)) || answers == null) {
                return null;
            }
            for (String field : SCREENING_ANSWERS) {
                VisitDetail detail = exactDetail(details, field, clientId, visitId);
                String answer = answers.get(field);
                if (answer == null ? details.containsKey(field) : !hasLinkedAnswer(detail, field, answer, verifyLinks)) {
                    return null;
                }
            }
            String marker = weight.getPreProcessedJson();
            if (verifyLinks) {
                // Age at Screening Save is included in the stored outcome. Check that the
                // remaining answers are complete and consistent without recalculating age.
                if ("{\"outcome\":\"ELIGIBLE\"}".equals(marker)
                        && completedDisposition(false, answers) == Disposition.ELIGIBLE
                        && (evidence == Evidence.COMPLETED_HISTORY || matchesStagedEvent(visit))) {
                    return Disposition.ELIGIBLE;
                }
                if ("{\"outcome\":\"INELIGIBLE\"}".equals(marker)
                        && completedDisposition(true, answers) == Disposition.INELIGIBLE
                        && (evidence == Evidence.COMPLETED_HISTORY || matchesStagedEvent(visit))) {
                    return Disposition.INELIGIBLE;
                }
                return null;
            }
            return Disposition.valueOf(new JSONObject(marker).getString("outcome"));
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean hasLinkedAnswer(VisitDetail detail, String key, String answer, boolean verifyDraft) {
        if (detail == null || answer == null || !answer.equals(detail.getDetails())) {
            return false;
        }
        if (!verifyDraft) {
            return true;
        }
        try {
            return StringUtils.isNotBlank(answer)
                    && answer.equals(codedAnswer(GSON.fromJson(detail.getJsonDetails(), Obs.class), key, true));
        } catch (RuntimeException e) {
            return false;
        }
    }

    static boolean matchesStagedEvent(Visit visit) {
        JsonObject saved = GSON.fromJson(visit.getJson(), JsonObject.class);
        JsonObject staged = GSON.fromJson(visit.getPreProcessedJson(), JsonObject.class);
        if (staged == null) {
            return false;
        }
        // The two serializers format event dates differently.
        for (String key : new String[]{"baseEntityId", "eventType", "formSubmissionId", "obs", "details"}) {
            if (!Objects.equals(saved.get(key), staged.get(key))) {
                return false;
            }
        }
        return true;
    }

    @Nullable
    private static VisitDetail exactDetail(Map<String, List<VisitDetail>> details, String field,
                                           String clientId, String visitId) {
        List<VisitDetail> values = details == null ? null : details.get(field);
        VisitDetail detail = values != null && values.size() == 1 ? values.get(0) : null;
        return detail != null && field.equals(detail.getVisitKey()) && visitId.equals(detail.getVisitId())
                && detail.getVisitDetailsId() != null && !detail.getVisitDetailsId().isEmpty()
                && (detail.getBaseEntityId() == null || clientId.equals(detail.getBaseEntityId())) ? detail : null;
    }

    @Nullable
    static Event selectedEvent(Visit visit) {
        Event event = GSON.fromJson(visit.getJson(), Event.class);
        return event != null && visit.getBaseEntityId().equals(event.getBaseEntityId())
                && Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT.equals(event.getEventType())
                && visit.getFormSubmissionId() != null && visit.getFormSubmissionId().equals(event.getFormSubmissionId())
                ? event : null;
    }

    @Nullable
    private static Map<String, String> codedAnswers(Event event, String... fields) {
        return codedAnswers(event, false, fields);
    }

    @Nullable
    private static Map<String, String> codedAnswers(Event event, boolean verifyCodes, String... fields) {
        if (event == null || event.getObs() == null) {
            return null;
        }
        Set<String> keys = new HashSet<>(Arrays.asList(fields));
        Map<String, String> answers = new HashMap<>();
        for (Obs observation : event.getObs()) {
            if (observation == null || !(keys.contains(observation.getFormSubmissionField())
                    || verifyCodes && keys.contains(observation.getFieldCode()))) {
                continue;
            }
            String field = observation.getFormSubmissionField();
            String answer = codedAnswer(observation, field, verifyCodes);
            if (!keys.contains(field) || answer == null || answers.put(field, answer) != null) {
                return null;
            }
        }
        return answers;
    }

    @Nullable
    private static String codedAnswer(Obs observation, String key, boolean verifyCode) {
        if (observation == null || verifyCode && (key == null || !key.equals(observation.getFieldCode())
                || !key.equals(observation.getFormSubmissionField()))) {
            return null;
        }
        List<Object> values = observation.getValues();
        return values != null && values.size() == 1 && values.get(0) instanceof String ? (String) values.get(0) : null;
    }

    @Nullable
    private static String answer(JSONArray fields, String key) {
        JSONObject field = getFieldJSONObject(fields, key);
        return field == null ? null : Utils.getValueAfterTranslation(field);
    }
}
