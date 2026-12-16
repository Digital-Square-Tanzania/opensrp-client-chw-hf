package org.smartregister.chw.hf.sync.utils;

import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult.RECORDED_RAW;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult.RECORDED_UNIT;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult.SERUM_UNIT;

import android.content.Context;
import android.database.Cursor;

import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.LocalDate;
import org.joda.time.Years;
import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;
import org.joda.time.format.ISODateTimeFormat;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningInjectableRestriction;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.JsonFormUtils;

import java.util.Collections;
import java.util.List;
import java.util.Set;

/** Validates ordinary Screening capture before it can become a persisted specimen input. */
public final class PrEPCreatinineCapture {
    public static final String COLLECTION_DAY = "prep_crcl_collection_day";
    public static final String COLLECTION_DAY_FUTURE_ERROR = "prep_crcl_collection_day_future";
    static final String DOCUMENTED = "prep_crcl_collection_documented";
    public static final String CLEARANCE = "prep_crcl_canonical_ml_min";
    static final String RESULT_AGE = "prep_crcl_result_age";
    static final String RESULT_SEX = "prep_crcl_result_sex";
    static final String RESULT_WEIGHT = "prep_crcl_result_weight";
    static final String OUTCOME = "prep_crcl_exact_outcome";
    public static final String CAPTURE = "prep_crcl_documented_specimen";
    static final String TARGET = "prep_crcl_exact_pending_revision";
    private static final String PENDING_MODE = "prep_crcl_pending_mode";
    private static final String OPENED_REVISION = "prep_crcl_opened_pending_revision";
    private static final String METHOD = "prep_crcl_method";
    static final String ENTRY_METHOD = "prep_crcl_entry_method";
    static final String SERUM_WEIGHT = "prep_crcl_serum_weight";
    static final String DISPOSITION = "prep_crcl_pending_disposition";
    static final String NEW_SAMPLE = "prep_crcl_new_sample_today";
    static final String RESULT_DATE = "prep_crcl_result_day";
    public static final String KNOWN_KIDNEY_DISEASE = "prep_known_kidney_disease";
    public static final String SERUM_SCREENING = "prep_crcl_serum_screening";
    private static final String TESTED = "tested_crcl";
    private static final String GIVEN = "crcl_result_given";
    private static final List<String> RESULT_INPUTS = List.of(METHOD, "prep_crcl_lab_ml_min",
            SERUM_UNIT, "prep_crcl_serum_umol_l", "prep_crcl_serum_mg_dl");
    private static final DateTimeFormatter PICKER_DATE = DateTimeFormat.forPattern("dd-MM-yyyy");

    private PrEPCreatinineCapture() {
    }

    public static void prepareLaunch(JSONObject form, SQLiteDatabase db, String clientId, Event saved,
                                     LocalDate visitDay, Context context) throws JSONException {
        JSONObject global = form.getJSONObject("global");
        if (!global.optBoolean("prep_crcl_numeric")) {
            return;
        }
        List<PrEPCreatinineSpecimens.State> pending = PrEPCreatinineSpecimens.pending(db, clientId);
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        JsonFormUtils.getFieldJSONObject(fields, COLLECTION_DAY)
                .put("max_date", PICKER_DATE.print(visitDay))
                .put(COLLECTION_DAY_FUTURE_ERROR, translated(context, COLLECTION_DAY_FUTURE_ERROR));
        String savedDisposition = answer(saved, DISPOSITION);
        String savedTarget = "lost".equals(savedDisposition) ? answer(saved, PrEPCreatinineLoss.LOST)
                : answer(saved, TARGET);
        boolean untracked = PrEPCreatinineSpecimens.hasUntrackedPending(db, clientId, null);
        PrEPCreatinineSpecimens.State single = singlePending(pending, untracked);
        boolean changedSpecimen = pendingSpecimenChanged(pending, untracked, single, savedTarget);
        clearLaunchInputs(fields, changedSpecimen);
        global.put(SERUM_SCREENING, true);
        prepareKidneyQuestions(fields, context);
        prepareInputs(global, fields, changedSpecimen ? null : saved, db, clientId, visitDay);
        if (showMultiplePending(global, fields, pending, untracked, context)) {
            return;
        }
        if (single != null) {
            prepareSinglePending(global, fields, single, saved, changedSpecimen, savedDisposition, context);
        }
    }

    /** Reconstruct the selected Screening without substituting today's pending specimen. */
    public static void prepareHistory(JSONObject form, SQLiteDatabase db, Visit selected, Event saved,
                                      LocalDate day, Context context) throws JSONException {
        JSONObject global = form.getJSONObject("global");
        if (!global.optBoolean("prep_crcl_numeric") || !global.optBoolean(SERUM_SCREENING)) {
            return;
        }
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        prepareKidneyQuestions(fields, context);
        String clientId = selected.getBaseEntityId();
        prepareInputs(global, fields, saved, db, clientId, day);
        for (String key : List.of(KNOWN_KIDNEY_DISEASE, "nephrotoxic_drugs", PrEPCreatinineReuse.REQUEST,
                TESTED, GIVEN, DOCUMENTED, COLLECTION_DAY)) {
            JsonFormUtils.getFieldJSONObject(fields, key).put("value", answer(saved, key));
        }
        if (isProfileOnlyWait(saved, db, selected)) {
            showProfileWait(global, fields, context);
        }
        restoreLinkedCollectionDate(fields, db, clientId, saved, day);
        JsonFormUtils.getFieldJSONObject(fields, COLLECTION_DAY)
                .put("max_date", PICKER_DATE.print(day))
                .put(COLLECTION_DAY_FUTURE_ERROR, translated(context, COLLECTION_DAY_FUTURE_ERROR));
    }

    // The Profile-only path asked no collection questions and wrote no specimen target.
    private static boolean isProfileOnlyWait(Event saved, SQLiteDatabase db, Visit selected) {
        return PrEPScreeningInjectableRestriction.isFollowUpType(answer(saved, "visit_type"))
                && answer(saved, KNOWN_KIDNEY_DISEASE) != null && answer(saved, TESTED) == null
                && answer(saved, GIVEN) == null && answer(saved, DISPOSITION) == null
                && answer(saved, CAPTURE) == null && answer(saved, TARGET) == null
                && answer(saved, PrEPCreatinineReuse.REQUEST) == null
                && PrEPCreatinineSpecimens.hasEarlierProfileWait(db, selected);
    }

    private static void restoreLinkedCollectionDate(JSONArray fields, SQLiteDatabase db, String clientId,
                                                    Event saved, LocalDate day) throws JSONException {
        // A follow-up links the existing specimen without recording a second date attestation.
        String target = answer(saved, TARGET);
        if (target != null && "waiting".equals(answer(saved, DISPOSITION)) && answer(saved, DOCUMENTED) == null) {
            PrEPCreatinineSpecimens.State specimen = PrEPCreatinineSpecimens.revision(db, clientId, target);
            if (specimen != null && specimen.status == PrEPCreatinineSpecimens.Status.PENDING
                    && specimen.collectionDay != null && specimen.collectionDay.compareTo(day.toString()) <= 0
                    && PICKER_DATE.print(LocalDate.parse(specimen.collectionDay)).equals(answer(saved, COLLECTION_DAY))) {
                JsonFormUtils.getFieldJSONObject(fields, DOCUMENTED).put("value", "yes");
            }
        }
    }

    private static void clearLaunchInputs(JSONArray fields, boolean changedSpecimen) throws JSONException {
        if (changedSpecimen) {
            for (String key : List.of(TESTED, GIVEN, DOCUMENTED, COLLECTION_DAY, "crcl_test_date")) {
                clearValue(fields, key);
            }
        }
        for (String key : List.of(DISPOSITION, NEW_SAMPLE)) {
            clearValue(fields, key);
        }
    }

    private static PrEPCreatinineSpecimens.State singlePending(List<PrEPCreatinineSpecimens.State> pending, boolean untracked) {
        return pending.size() == 1 && !untracked ? pending.get(0) : null;
    }

    private static boolean pendingSpecimenChanged(List<PrEPCreatinineSpecimens.State> pending, boolean untracked,
                                                  PrEPCreatinineSpecimens.State single, String savedTarget) {
        return (!pending.isEmpty() || untracked || savedTarget != null)
                && (single == null || !single.selection.revision.equals(savedTarget));
    }

    private static boolean showMultiplePending(JSONObject global, JSONArray fields, List<PrEPCreatinineSpecimens.State> pending,
                                               boolean untracked, Context context) throws JSONException {
        if (pending.size() <= 1 && !untracked) {
            return false;
        }
        if (pending.isEmpty()) {
            showProfileWait(global, fields, context);
        } else {
            global.put(PENDING_MODE, "multiple");
        }
        return true;
    }

    private static void showProfileWait(JSONObject global, JSONArray fields, Context context) throws JSONException {
        global.put(PENDING_MODE, "multiple");
        JsonFormUtils.getFieldJSONObject(fields, "prep_crcl_use_profile")
                .put("text", translated(context, "prep_crcl_use_profile_unverified"));
    }

    private static void prepareSinglePending(JSONObject global, JSONArray fields, PrEPCreatinineSpecimens.State single,
                                             Event saved, boolean changedSpecimen, String savedDisposition, Context context)
            throws JSONException {
        global.put(PENDING_MODE, "single").put(OPENED_REVISION, single.selection.revision)
                .put("prep_crcl_opened_collection_day", single.collectionDay);
        global.put("should_record_crcl_tests", true);
        clearValue(fields, TESTED);
        clearValue(fields, GIVEN);
        if (!changedSpecimen) {
            JsonFormUtils.getFieldJSONObject(fields, DISPOSITION).put("value", savedDisposition);
            if ("lost".equals(savedDisposition)) {
                JsonFormUtils.getFieldJSONObject(fields, NEW_SAMPLE).put("value", answer(saved, NEW_SAMPLE));
            }
        }

        JSONObject notice = JsonFormUtils.getFieldJSONObject(fields, "prep_crcl_single_pending");
        boolean dated = single.collectionDay != null;
        String noticeText = translated(context, dated ? "prep_crcl_pending_collection_day"
                : "prep_crcl_pending_collection_unknown");
        if (dated) {
            noticeText = noticeText.replace("{date}", PICKER_DATE.print(LocalDate.parse(single.collectionDay)));
        }
        notice.put("text", notice.getString("text") + " " + noticeText);
        global.put("prep_crcl_known_collection", dated);
    }

    private static void prepareKidneyQuestions(JSONArray fields, Context context) throws JSONException {
        JSONObject tested = JsonFormUtils.getFieldJSONObject(fields, TESTED);
        tested.put("label", translated(context, "prep_kidney_screening"));
        tested.getJSONArray("options").getJSONObject(0).put("text", translated(context, "prep_kidney_screened"));
        tested.getJSONArray("options").getJSONObject(1).put("text", translated(context, "prep_kidney_not_screened"));
    }

    private static void prepareInputs(JSONObject global, JSONArray fields, Event saved, SQLiteDatabase db,
                                      String clientId, LocalDate visitDay) throws JSONException {
        boolean hasResult = "yes".equals(answer(saved, TESTED)) && "yes".equals(answer(saved, GIVEN));
        String savedMethod = hasResult ? answer(saved, METHOD) : null;
        String method = "lab".equals(savedMethod) || PrEPScreeningCreatinineResult.isSerum(savedMethod)
                ? savedMethod : PrEPScreeningCreatinineResult.SCREENING_SERUM;
        global.put(ENTRY_METHOD, method);
        boolean serum = PrEPScreeningCreatinineResult.isSerum(savedMethod);
        if (serum) {
            String unit = answer(saved, SERUM_UNIT);
            String rawField = PrEPScreeningCreatinineResult.rawField(unit);
            if (rawField != null) {
                global.put(RECORDED_UNIT, unit);
                global.put(RECORDED_RAW, answer(saved, rawField));
            }
            global.put("prep_crcl_age", answer(saved, RESULT_AGE));
            global.put("prep_crcl_sex", answer(saved, RESULT_SEX));
            global.put(SERUM_WEIGHT, serumWeight(answer(saved, RESULT_WEIGHT), answer(saved, "client_weight")));
        } else if (PrEPScreeningCreatinineResult.SCREENING_SERUM.equals(method)) {
            prepareRegisteredInputs(global, db, clientId, visitDay);
        }
        for (int index = fields.length() - 1; index >= 0; index--) {
            JSONObject field = fields.getJSONObject(index);
            String key = field.getString("key");
            if (METHOD.equals(key)) {
                fields.remove(index);
            } else if (RESULT_INPUTS.contains(key)) {
                // Relevance keeps the other inputs hidden. The rules engine still needs their facts.
                boolean matchingMethod = "prep_crcl_lab_ml_min".equals(key) ? "lab".equals(savedMethod) : serum;
                field.put("value", matchingMethod ? answer(saved, key) : null);
            }
        }
    }

    private static void prepareRegisteredInputs(JSONObject global, SQLiteDatabase db, String clientId,
                                                LocalDate visitDay) throws JSONException {
        try (Cursor cursor = db.rawQuery("SELECT dob, gender FROM ec_family_member WHERE base_entity_id = ?",
                new String[]{clientId})) {
            if (!cursor.moveToFirst()) {
                return;
            }
            String dob = cursor.getString(0);
            String sex = cursor.getString(1);
            if (cursor.moveToNext() || dob == null || !dob.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}(?:T.*)?")) {
                return;
            }
            LocalDate birthDay = ISODateTimeFormat.dateOptionalTimeParser().withOffsetParsed()
                    .parseDateTime(dob).toLocalDate();
            if (!birthDay.isAfter(visitDay)) {
                global.put("prep_crcl_age", Integer.toString(Years.yearsBetween(birthDay, visitDay).getYears()));
                global.put("prep_crcl_sex", sex);
            }
        } catch (IllegalArgumentException invalidRegistrationDate) {
            // A malformed registration date cannot be used as a calculation input.
        }
    }

    public static String oralReminder(Event screening) {
        String kidney = answer(screening, KNOWN_KIDNEY_DISEASE);
        boolean knownDisease = "yes".equals(kidney);
        boolean medicines = "no".equals(kidney) && "yes".equals(answer(screening, "nephrotoxic_drugs"));
        if (!knownDisease && !medicines) {
            return "";
        }
        String tested = answer(screening, TESTED);
        if ("no".equals(tested)) {
            return knownDisease ? "not_screened" : "medicines_not_screened";
        }
        if ("yes".equals(tested) && "no".equals(answer(screening, GIVEN))) {
            return knownDisease ? "pending" : "medicines_pending";
        }
        return "";
    }

    static String serumWeight(String savedWeight, String visitWeight) {
        return savedWeight == null ? visitWeight : savedWeight;
    }

    private static void clearValue(JSONArray fields, String key) {
        JSONObject field = JsonFormUtils.getFieldJSONObject(fields, key);
        if (field != null) {
            field.remove("value");
        }
    }

    static String translated(Context context, String key) throws JSONException {
        JSONObject template = new JSONObject().put("properties_file_name", "prep_screening")
                .put("text", "{{" + key + "}}");
        return new JSONObject(NativeFormLangUtils.getTranslatedString(template.toString(), context)).getString("text");
    }

    public static boolean hasReturnedResult(String mode, String revision, String tested, String given, String kidney,
                                            String nephrotoxicDrugs, String disposition) {
        if ("single".equals(mode)) {
            return revision != null && !revision.isEmpty() && "returned".equals(disposition);
        }
        return (mode == null || mode.isEmpty()) && "yes".equals(tested) && "yes".equals(given)
                && ("yes".equals(kidney) || "no".equals(kidney)
                    || ("no_disease".equals(kidney) || "treated".equals(kidney)) && "no".equals(nephrotoxicDrugs));
    }

    public static void clearScreeningFields(Set<String> changed) {
        changed.addAll(RESULT_INPUTS);
        changed.addAll(List.of(CAPTURE, TARGET, OUTCOME, CLEARANCE, RESULT_AGE, RESULT_SEX, RESULT_WEIGHT,
                RESULT_DATE, PrEPCreatinineReuse.REUSED, PrEPCreatinineLoss.LOST, PrEPCreatinineLoss.REPLACE,
                PrEPCreatinineLoss.DAY, "crcl_results"));
    }

    public static void prepareSave(Event card, JSONObject prepared, Set<String> changed, LocalDate clinicDay,
                                   SQLiteDatabase db) throws JSONException {
        JSONObject global = prepared.getJSONObject("global");
        if (!global.optBoolean("prep_crcl_numeric")) {
            // A legacy prepared card cannot supply new documentary provenance.
            if ("yes".equals(answer(card, TESTED))) {
                PrEPCreatinineSpecimens.requireNoPending(db, card.getBaseEntityId());
            }
            return;
        }
        String mode = global.optString(PENDING_MODE);
        String request = answer(card, PrEPCreatinineReuse.REQUEST);
        boolean reuse = "no".equals(request) && answer(card, PrEPCreatinineReuse.REUSED) != null;
        boolean single = "single".equals(mode);
        String tested = answer(card, TESTED);
        if (reuse) {
            changed.addAll(List.of(TESTED, "crcl_test_date", "crcl_results"));
            card.getObs().removeIf(obs -> List.of(TESTED, "crcl_test_date", "crcl_results")
                    .contains(obs.getFormSubmissionField()));
            tested = null;
        }
        boolean serumScreening = global.optBoolean(SERUM_SCREENING);
        boolean captureAllowed = serumScreening || (!"yes".equals(answer(card, "nephrotoxic_drugs"))
                && !"not_treated".equals(answer(card, "kidney_disease")));
        if (serumScreening) {
            // A retained treatment code belongs to the earlier observation.
            changed.remove("kidney_disease");
            card.getObs().removeIf(obs -> "kidney_disease".equals(obs.getFormSubmissionField()));
        }
        String disposition = single ? answer(card, DISPOSITION) : null;
        boolean returned = "returned".equals(disposition);
        boolean lost = "lost".equals(disposition);
        if (single && !returned && !lost && !"waiting".equals(disposition)) {
            throw new IllegalArgumentException("Record what happened to the pending creatinine specimen");
        }
        PrEPCreatinineLoss.clearDerivedActions(card, changed);
        changed.addAll(List.of(DISPOSITION, NEW_SAMPLE, RESULT_DATE));
        card.getObs().removeIf(obs -> (!single && DISPOSITION.equals(obs.getFormSubmissionField()))
                || (!lost && NEW_SAMPLE.equals(obs.getFormSubmissionField()))
                || RESULT_DATE.equals(obs.getFormSubmissionField()));
        boolean ordinaryCapture = mode.isEmpty() && captureAllowed && "yes".equals(tested);
        boolean screened = single && !lost || ordinaryCapture;
        if (!ordinaryCapture && "yes".equals(tested)) {
            changed.add(TESTED);
            card.getObs().removeIf(obs -> TESTED.equals(obs.getFormSubmissionField()));
        }
        PrEPCreatinineSpecimens.State target = null;
        if (single || ordinaryCapture) {
            String client = card.getBaseEntityId();
            if (single) {
                target = PrEPCreatinineSpecimens.requireSinglePending(db, client, global.optString(OPENED_REVISION));
            } else {
                if ("yes".equals(answer(card, DOCUMENTED))) {
                    PrEPCreatinineSpecimens.requireFreeCollectionDay(db, card.getBaseEntityId(),
                            documentedDay(answer(card, COLLECTION_DAY), clinicDay));
                }
                PrEPCreatinineSpecimens.requireNoPending(db, client);
            }
        }
        String given = single ? (returned ? "yes" : "no") : answer(card, GIVEN);
        String supplied = answer(card, COLLECTION_DAY);
        boolean explicitlyDocumented = "yes".equals(answer(card, DOCUMENTED));
        if (!screened || !"yes".equals(given)) {
            changed.addAll(RESULT_INPUTS);
            card.getObs().removeIf(obs -> RESULT_INPUTS.contains(obs.getFormSubmissionField()));
        }
        if (!screened) {
            changed.add(GIVEN);
            card.getObs().removeIf(obs -> GIVEN.equals(obs.getFormSubmissionField()));
        }
        if (single) {
            changed.add(TESTED);
            changed.add(GIVEN);
            changed.add("crcl_test_date");
            changed.addAll(RESULT_INPUTS);
            card.getObs().removeIf(obs -> TESTED.equals(obs.getFormSubmissionField())
                    || GIVEN.equals(obs.getFormSubmissionField())
                    || "crcl_test_date".equals(obs.getFormSubmissionField())
                    || (!returned || global.optBoolean("prep_crcl_known_collection"))
                    && DOCUMENTED.equals(obs.getFormSubmissionField()));
            if (global.optBoolean("prep_crcl_known_collection")) {
                explicitlyDocumented = false;
            }
            if (!"yes".equals(given)) {
                explicitlyDocumented = false;
            }
        }
        changed.add(DOCUMENTED);
        changed.add(COLLECTION_DAY);
        changed.add(CLEARANCE);
        changed.add(OUTCOME);
        changed.add(RESULT_AGE);
        changed.add(RESULT_SEX);
        changed.add(RESULT_WEIGHT);
        changed.add(CAPTURE);
        changed.add(TARGET);
        card.getObs().removeIf(obs -> isDerivedCapture(obs)
                || (!screened && DOCUMENTED.equals(obs.getFormSubmissionField()))
                || COLLECTION_DAY.equals(obs.getFormSubmissionField()));
        if (lost) {
            PrEPCreatinineLoss.recordDisposition(db, card, target, clinicDay);
        }
        if (!screened) {
            return;
        }
        String day = target == null ? null : target.collectionDay;
        if (explicitlyDocumented) {
            String entered = documentedDay(supplied, clinicDay);
            if (entered == null || day != null && !day.equals(entered)) {
                throw new IllegalArgumentException("The documented collection day is missing or conflicts with the specimen");
            }
            day = entered;
        }
        if (!"yes".equals(given) && !"no".equals(given)) {
            throw new IllegalArgumentException("The creatinine result availability is missing");
        }
        if (single) {
            // This is the original collected specimen. Keep the established coded capture contract.
            addCoded(card, TESTED, "yes");
            addCoded(card, GIVEN, given);
        }
        add(card, CAPTURE, "yes");
        if (target != null) {
            add(card, TARGET, target.selection.revision);
        }
        if (day != null) {
            add(card, COLLECTION_DAY, PICKER_DATE.print(LocalDate.parse(day)));
        }
        if ("yes".equals(given)) {
            // Preserve the stored date contract without asking the provider for a second date.
            if (returned || day == null) {
                addCoded(card, RESULT_DATE, PICKER_DATE.print(day == null ? clinicDay : LocalDate.parse(day)));
            }
            calculateResult(card, global, changed);
        }
    }

    private static void calculateResult(Event card, JSONObject global, Set<String> changed) {
        String method = global.optString(ENTRY_METHOD, "lab");
        boolean serum = PrEPScreeningCreatinineResult.isSerum(method);
        retainMethodInputs(card, method, serum, changed);
        String lab = answer(card, "prep_crcl_lab_ml_min");
        String age = global.optString("prep_crcl_age");
        String sex = global.optString("prep_crcl_sex");
        String visitWeight = answer(card, "client_weight");
        String weight = PrEPScreeningCreatinineResult.SCREENING_SERUM.equals(method)
                ? visitWeight : global.optString(SERUM_WEIGHT, visitWeight);
        String unit = answer(card, SERUM_UNIT);
        if (serum) {
            retainSelectedSerumReading(card, global, unit);
        }
        String umol = answer(card, "prep_crcl_serum_umol_l");
        String mg = answer(card, "prep_crcl_serum_mg_dl");
        String clearance = PrEPScreeningCreatinineResult.canonicalClearance(method, lab, age, sex, weight,
                unit, umol, mg);
        String outcome = PrEPScreeningCreatinineResult.outcome(method, lab, age, sex, weight, unit, umol, mg);
        if (clearance == null || outcome.isEmpty()) {
            throw new IllegalArgumentException("A verified creatinine clearance result is required");
        }
        add(card, METHOD, method);
        add(card, CLEARANCE, clearance);
        add(card, OUTCOME, outcome);
        if (serum) {
            add(card, RESULT_AGE, age);
            add(card, RESULT_SEX, sex);
            if (!weight.equals(visitWeight)) {
                add(card, RESULT_WEIGHT, weight);
            }
        }
    }

    private static void retainMethodInputs(Event card, String method, boolean serum, Set<String> changed) {
        String returnedMethod = answer(card, METHOD);
        if (returnedMethod != null && !method.equals(returnedMethod)) {
            throw new IllegalArgumentException("The returned creatinine method differs from the prepared card");
        }
        changed.addAll(RESULT_INPUTS);
        card.getObs().removeIf(obs -> {
            String field = obs.getFormSubmissionField();
            return METHOD.equals(field) || serum && "prep_crcl_lab_ml_min".equals(field)
                    || !serum && field != null && field.startsWith("prep_crcl_serum_");
        });
    }

    private static void retainSelectedSerumReading(Event card, JSONObject global, String unit) {
        String activeRaw = PrEPScreeningCreatinineResult.rawField(unit);
        if (activeRaw == null || !PrEPScreeningCreatinineResult.acceptsScreeningReading(unit,
                answer(card, activeRaw), global.optString(RECORDED_UNIT), global.optString(RECORDED_RAW))) {
            throw new IllegalArgumentException("A serum creatinine reading in the selected unit's range is required");
        }
        String inactiveRaw = "umol_l".equals(unit) ? "prep_crcl_serum_mg_dl" : "prep_crcl_serum_umol_l";
        card.getObs().removeIf(obs -> inactiveRaw.equals(obs.getFormSubmissionField()));
    }

    /** Returns true when this edit introduces the visit's first specimen. */
    public static boolean prepareHistorySave(Event card, JSONObject prepared, Set<String> changed, Event previous,
                                             LocalDate visitDay, SQLiteDatabase db) throws JSONException {
        preserveHistory(card, changed, previous);
        JSONObject global = prepared.getJSONObject("global");
        if (!global.optBoolean("prep_crcl_numeric") || !global.optBoolean(SERUM_SCREENING)
                || answer(previous, DISPOSITION) != null || "no".equals(answer(previous, GIVEN))) {
            return false;
        }
        if ("yes".equals(answer(card, TESTED)) && !"yes".equals(answer(previous, TESTED))
                && answer(previous, CAPTURE) == null && answer(previous, TARGET) == null
                && answer(previous, GIVEN) == null) {
            // A newly collected specimen replaces reuse of a prior visit's measurement.
            changed.add(PrEPCreatinineReuse.REUSED);
            changed.add(PrEPCreatinineInitiation.LINK);
            card.getObs().removeIf(obs -> PrEPCreatinineReuse.REUSED.equals(obs.getFormSubmissionField())
                    || PrEPCreatinineInitiation.LINK.equals(obs.getFormSubmissionField()));
            prepareSave(card, prepared, changed, visitDay, db);
            return "yes".equals(answer(card, CAPTURE));
        }
        if ("yes".equals(answer(card, TESTED)) && "yes".equals(answer(card, GIVEN))) {
            changed.addAll(List.of(CLEARANCE, OUTCOME, RESULT_AGE, RESULT_SEX, RESULT_WEIGHT));
            card.getObs().removeIf(PrEPCreatinineCapture::isDerivedCapture);
            calculateResult(card, global, changed);
        } else if ("yes".equals(answer(previous, CAPTURE))) {
            throw new IllegalArgumentException("A saved result cannot be removed by hiding its questions");
        }
        return false;
    }

    public static boolean lowInHistory(Event screening) {
        return "yes".equals(answer(screening, GIVEN)) && "below_60".equals(answer(screening, OUTCOME));
    }

    public static boolean hasCapturedLowSerumClearance(Event screening) {
        return "yes".equals(answer(screening, CAPTURE)) && "yes".equals(answer(screening, GIVEN))
                && PrEPScreeningCreatinineResult.isSerum(answer(screening, METHOD))
                && "below_60".equals(answer(screening, OUTCOME));
    }

    public static void preserveHistory(Event card, Set<String> changed, Event previous) {
        Set<String> fields = Set.of(DISPOSITION, NEW_SAMPLE, RESULT_DATE, PrEPCreatinineLoss.LOST,
                PrEPCreatinineLoss.REPLACE, PrEPCreatinineLoss.DAY);
        changed.removeAll(fields);
        card.getObs().removeIf(obs -> obs.getFormSubmissionField() != null && fields.contains(obs.getFormSubmissionField()));
        boolean ownsPendingCapture = isNewCapture(answer(previous, CAPTURE), answer(previous, TARGET))
                && "no".equals(answer(previous, GIVEN));
        if (ownsPendingCapture || answer(previous, DISPOSITION) != null) {
            // History retains the exact collected specimen even when the result fields are hidden.
            Set<String> capture = new java.util.HashSet<>(RESULT_INPUTS);
            capture.addAll(List.of(TESTED, GIVEN, DOCUMENTED, COLLECTION_DAY, CAPTURE, TARGET, CLEARANCE,
                    OUTCOME, RESULT_AGE, RESULT_SEX, RESULT_WEIGHT, "crcl_test_date", "crcl_results"));
            changed.removeAll(capture);
            card.getObs().removeIf(obs -> capture.contains(obs.getFormSubmissionField()));
        }
    }

    public static void requireReviewedLegacyDisposition(Event event) {
        if (answer(event, DISPOSITION) == null
                && (answer(event, TARGET) != null || PrEPCreatinineLoss.hasAction(event))) {
            throw new IllegalStateException("Reopen PrEP Screening to confirm the creatinine specimen disposition");
        }
    }

    public static void validateSubmitted(SQLiteDatabase db, Event event, LocalDate clinicDay) {
        String disposition = answer(event, DISPOSITION);
        if ("returned".equals(disposition) || "waiting".equals(disposition)) {
            PrEPCreatinineSpecimens.requireSinglePending(db, event.getBaseEntityId(), answer(event, TARGET));
        } else if (isNewCapture(answer(event, CAPTURE), answer(event, TARGET))) {
            PrEPCreatinineSpecimens.requireFreeCollectionDay(db, event.getBaseEntityId(),
                    newCollectionDay(answer(event, DOCUMENTED), answer(event, COLLECTION_DAY), clinicDay));
            PrEPCreatinineSpecimens.requireNoPending(db, event.getBaseEntityId());
        } else if (answer(event, CAPTURE) == null && "yes".equals(answer(event, TESTED))) {
            PrEPCreatinineSpecimens.requireNoPending(db, event.getBaseEntityId());
        }
    }

    static String resultDay(String value, String collectionDay, LocalDate today) {
        String day = documentedDay(value, today);
        if (day == null || collectionDay != null && day.compareTo(collectionDay) < 0) {
            throw new IllegalArgumentException("Enter a creatinine result date on or after the collection date");
        }
        return day;
    }

    static boolean isNewCapture(String capture, String target) {
        return "yes".equals(capture) && target == null;
    }

    static String newCollectionDay(String documented, String value, LocalDate clinicDay) {
        String day = documentedDay(value, clinicDay);
        if (day != null && !"yes".equals(documented)) {
            throw new IllegalStateException("Missing documentary evidence for a creatinine collection day");
        }
        return day;
    }

    public static String documentedDay(String pickerValue, LocalDate clinicDay) {
        if (pickerValue == null || pickerValue.isEmpty()) {
            return null;
        }
        LocalDate picked = PICKER_DATE.parseLocalDate(pickerValue);
        if (!PICKER_DATE.print(picked).equals(pickerValue) || picked.isAfter(clinicDay)) {
            throw new IllegalArgumentException("The documented creatinine collection day is invalid");
        }
        return picked.toString();
    }

    private static boolean isDerivedCapture(Obs obs) {
        return CLEARANCE.equals(obs.getFormSubmissionField()) || CAPTURE.equals(obs.getFormSubmissionField())
                || TARGET.equals(obs.getFormSubmissionField()) || OUTCOME.equals(obs.getFormSubmissionField())
                || RESULT_AGE.equals(obs.getFormSubmissionField()) || RESULT_SEX.equals(obs.getFormSubmissionField())
                || RESULT_WEIGHT.equals(obs.getFormSubmissionField());
    }

    static void add(Event card, String field, String value) {
        card.addObs(new Obs().withFormSubmissionField(field).withFieldCode(field).withFieldType("formsubmissionField")
                .withFieldDataType("text").withParentCode("").withValue(value)
                .withHumanReadableValues(Collections.emptyList()));
    }

    static void addCoded(Event card, String field, String value) {
        card.addObs(new Obs().withFormSubmissionField(field).withFieldCode(field).withFieldType("concept")
                .withFieldDataType("text").withParentCode("").withValue(value)
                .withHumanReadableValues(Collections.emptyList()));
    }

    static String answer(Event event, String key) {
        if (event == null || event.getObs() == null) {
            return null;
        }
        String answer = null;
        for (Obs obs : event.getObs()) {
            if (obs != null && key.equals(obs.getFormSubmissionField())) {
                List<Object> values = obs.getValues();
                if (answer != null || values == null || values.size() != 1 || !(values.get(0) instanceof String)) {
                    throw new IllegalArgumentException("Ambiguous creatinine Screening input");
                }
                answer = (String) values.get(0);
            }
        }
        return answer;
    }
}
