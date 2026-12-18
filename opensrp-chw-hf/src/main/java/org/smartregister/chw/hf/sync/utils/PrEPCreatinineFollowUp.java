package org.smartregister.chw.hf.sync.utils;

import org.smartregister.chw.hf.dao.PrEPSavedFollowUp;
import android.content.Context;
import android.database.Cursor;

import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineTiming;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningDiabetes;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningWeightCriterion;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.hf.dao.HfKvpDao;
import org.smartregister.chw.kvp.util.PrEPDiabetesScreening;
import org.smartregister.clientandeventmodel.Event;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

/** Prepares the linked-result schedule and the initial no-result check. */
public final class PrEPCreatinineFollowUp {
    private static final String REQUEST = "prep_crcl_clinician_requested";
    private static final String LINKED = "prep_crcl_linked_normal";
    private static final String DUE = "prep_crcl_linked_due";
    private static final String REVISION = "prep_crcl_follow_up_revision";
    private static final String NO_RESULT_STAGE = "prep_crcl_no_result_stage";
    private static final String NO_RESULT_DUE_DAY = "prep_crcl_no_result_due_day";

    private PrEPCreatinineFollowUp() {
    }

    public static void prepare(JSONObject form, VisitRepository repository, String client, String currentVisit,
                               long now, Context context) throws JSONException {
        JSONObject global = form.getJSONObject("global");
        global.put(NO_RESULT_STAGE, "").put(NO_RESULT_DUE_DAY, "");
        PrEPCreatinineSpecimens.State linked = earlierInitiation(repository, client, currentVisit, now);
        LocalDate clinicDay = PrEPScreeningHivHistory.clinicDay(now);
        if (linked == null) {
            prepareNoResult(global, repository.getReadableDatabase(), client, currentVisit, now, clinicDay);
            return;
        }
        PrEPScreeningCreatinineTiming.Result timing = PrEPCreatinineInitiation.linkedTiming(
                repository.getReadableDatabase(), client, linked.selection.revision, clinicDay, false, false);
        if (!timing.isApplicable()) {
            return;
        }
        form.getJSONObject("global").put(LINKED, true).put(DUE, timing.isRoutineDue())
                .put(REVISION, linked.selection.revision);
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        JSONObject note = getFieldJSONObject(fields, "prep_crcl_follow_up_note");
        JSONObject template = new JSONObject().put("properties_file_name", "prep_screening")
                .put("text", "{{prep_crcl_follow_up_note}}");
        String text = new JSONObject(NativeFormLangUtils.getTranslatedString(template.toString(), context))
                .getString("text");
        org.joda.time.format.DateTimeFormatter format = DateTimeFormat.forPattern("dd-MM-yyyy");
        note.put("text", text.replace("{date}", format.print(LocalDate.parse(linked.collectionDay)))
                .replace("{value}", linked.clearance)
                .replace("{due}", format.print(timing.getRoutineDueDate())));
    }

    private static void prepareNoResult(JSONObject global, SQLiteDatabase db, String client, String currentVisit,
                                        long now, LocalDate clinicDay) throws JSONException {
        String previousResult = HfKvpDao.getCrclResults(client);
        if ("less_than_60".equalsIgnoreCase(previousResult)
                || PrEPCreatinineSpecimens.results(db, client).stream().anyMatch(result ->
                    result.resultSource != null && result.resultSource.recordedAt <= now
                        && "below_60".equals(result.resultSource.outcome))
                || PrEPCreatinineRestrictionEvidence.earlierMeasurements(
                        db, client, currentVisit, now, clinicDay).hasVerifiedResult) {
            return;
        }
        PrEPSubmittedInitiation.EarlierStart initiation =
                PrEPSubmittedInitiation.earlierStart(db, client, currentVisit, now);
        LocalDate start = initiation.day;
        if (start == null) start = PrEPSavedFollowUp.read(db, client, clinicDay).firstStartDay;
        if (start == null) {
            if (initiation.verified && global.optBoolean("prep_crcl_new_visit")
                    && StringUtils.isBlank(HfKvpDao.getPrepInitiationDate(client))) {
                global.put(NO_RESULT_STAGE, "before_start");
            }
            return;
        }
        LocalDate due = start.plusMonths(3);
        global.put(NO_RESULT_STAGE, clinicDay.isBefore(due) ? "due_by" : "overdue");
        global.put(NO_RESULT_DUE_DAY, DateTimeFormat.forPattern("dd-MM-yyyy").print(due));
    }

    public static boolean shouldOfferTest(boolean existing, boolean linked, boolean due, Object clinician,
                                          Object status, Object glucose, Object weight, Object recordedGlucose) {
        if (!linked || !qualified(status, glucose, weight, recordedGlucose)) {
            return existing;
        }
        if ("yes".equals(clinician)) {
            return true;
        }
        return "no".equals(clinician) ? due : existing;
    }

    public static void verifySave(Event card, JSONObject prepared, VisitRepository repository,
                                  String currentVisit, long now) throws JSONException {
        JSONObject global = prepared.getJSONObject("global");
        String request = PrEPCreatinineCapture.answer(card, REQUEST);
        if (request == null && !global.optBoolean(LINKED)) {
            return;
        }
        PrEPCreatinineSpecimens.State exact = earlierInitiation(repository, card.getBaseEntityId(), currentVisit, now);
        if (!global.optBoolean(LINKED) || exact == null || !exact.selection.revision.equals(global.optString(REVISION))) {
            throw new IllegalStateException("The exact earlier creatinine result changed");
        }
        String diabetes = PrEPCreatinineCapture.answer(card, PrEPDiabetesScreening.STATUS);
        String glucose = PrEPCreatinineCapture.answer(card, PrEPDiabetesScreening.SCREENED_GLUCOSE);
        String weight = PrEPCreatinineCapture.answer(card, PrEPScreeningWeightCriterion.FIELD);
        if (!qualified(diabetes, glucose, weight,
                global.optString(PrEPScreeningDiabetes.RECORDED_SCREENED_GLUCOSE))) {
            // The existing routine branch stays available when the current measurements are unproved.
            if (request != null && (weight == null || PrEPScreeningWeightCriterion.evaluate(weight)
                    == PrEPScreeningWeightCriterion.Result.UNAVAILABLE_OR_INVALID)) {
                throw new IllegalArgumentException("A valid same-visit measured weight is required");
            }
            return;
        }
        if (!"yes".equals(request) && !"no".equals(request)) {
            throw new IllegalArgumentException("Record whether the clinician requested a creatinine test");
        }
        LocalDate today = PrEPScreeningHivHistory.clinicDay(now);
        PrEPScreeningCreatinineTiming.Result timing = PrEPCreatinineInitiation.linkedTiming(
                repository.getReadableDatabase(), card.getBaseEntityId(), exact.selection.revision, today, false, false);
        if (!timing.isApplicable() || !"yes".equals(request) && !timing.isRoutineDue()
                && "yes".equals(PrEPCreatinineCapture.answer(card, "tested_crcl"))) {
            throw new IllegalStateException("The returned creatinine answers disagree with the verified follow-up");
        }
    }

    private static boolean qualified(Object status, Object glucose, Object weight, Object recordedGlucose) {
        return "screened".equals(status)
                && "absent".equals(PrEPScreeningDiabetes.screenedResult(glucose, recordedGlucose))
                && PrEPScreeningWeightCriterion.evaluate(weight == null ? null : weight.toString())
                    != PrEPScreeningWeightCriterion.Result.UNAVAILABLE_OR_INVALID;
    }

    private static PrEPCreatinineSpecimens.State earlierInitiation(VisitRepository repository, String client,
                                                                 String currentVisit, long now) throws JSONException {
        if ("less_than_60".equalsIgnoreCase(HfKvpDao.getCrclResults(client))) {
            return null;
        }
        SQLiteDatabase db = repository.getReadableDatabase();
        try (Cursor table = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'prep_visit_state'",
                null)) {
            if (!table.moveToFirst()) {
                return null;
            }
        }
        String selected = currentVisit == null ? "" : currentVisit;
        String sql = "SELECT v.visit_id, v.form_submission_id, s.saved_at FROM " + VisitRepository.VISIT_TABLE + " v"
                + " JOIN prep_visit_state s ON s.visit_id = v.visit_id WHERE v.base_entity_id = ?"
                + " AND v.visit_type = ? AND v.visit_id <> ? AND v.processed = 1 AND s.submitted = 1"
                + " AND s.saved_at > 0 AND s.saved_at < CAST(? AS INTEGER) ORDER BY s.saved_at DESC";
        try (Cursor candidates = db.rawQuery(sql, new String[]{client, PrEP_FOLLOWUP_VISIT, selected, Long.toString(now)})) {
            while (candidates.moveToNext()) {
                org.smartregister.chw.kvp.domain.Visit visit = repository.getPrEPVisit(client, candidates.getString(0), candidates.getString(1));
                if (visit == null) {
                    continue;
                }
                String submission = visit.getFormSubmissionId();
                JSONObject event;
                try {
                    event = PrEPCreatinineRegistration.storedEvent(db, submission, client, PrEP_FOLLOWUP_VISIT);
                } catch (IllegalStateException e) {
                    continue;
                }
                JSONObject local = new JSONObject(visit.getJson());
                if (!"initiated".equals(PrEPCreatinineRegistration.answer(event, "prep_status"))) {
                    continue;
                }
                String revision = PrEPCreatinineRegistration.answer(event, PrEPCreatinineInitiation.LINK);
                PrEPDiabetesScreening.Assessment diabetes = PrEPDiabetesScreening.readSubmitted(repository, visit);
                if (revision == null || !revision.equals(PrEPCreatinineRegistration.answer(local, PrEPCreatinineInitiation.LINK))
                        || diabetes == null || !Boolean.FALSE.equals(diabetes.diabetesContext)) {
                    return null;
                }
                PrEPCreatinineSpecimens.State state = PrEPCreatinineSpecimens.revision(db, client, revision);
                long cutoff = candidates.getLong(2);
                if (state == null || state.resultSource == null || state.resultSource.recordedAt >= cutoff
                        || !"at_least_60".equals(state.resultSource.outcome) || state.collectionDay == null
                        || PrEPCreatinineSpecimens.results(db, client).stream().anyMatch(result ->
                            result.resultSource != null && result.resultSource.recordedAt > state.resultSource.recordedAt
                                && "below_60".equals(result.resultSource.outcome))) {
                    return null;
                }
                return state;
            }
        }
        return null;
    }
}
