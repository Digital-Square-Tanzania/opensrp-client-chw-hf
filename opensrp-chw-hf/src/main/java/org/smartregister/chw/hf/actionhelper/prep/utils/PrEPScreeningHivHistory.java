package org.smartregister.chw.hf.actionhelper.prep.utils;

import android.database.Cursor;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.core.utils.CoreJsonFormUtils;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

public final class PrEPScreeningHivHistory {
    public static final String TESTING = "prep_hiv_testing";
    public static final String RESULT = "prep_hiv_result";
    public static final String TEST_DATE = "prep_hiv_test_date";

    private static final String HISTORICAL_EDIT = "prep_hiv_historical_edit";
    public static final String RESULT_SOURCE = "prep_hiv_result_source";
    public static final String ACTUAL_TEST_DATE = "prep_hiv_actual_test_date";
    private static final String EDITABLE_ACTUAL_DATE = "prep_hiv_editable_actual_date";
    private static final String SAVED_SOURCE = "prep_hiv_saved_source";
    private static final String DONE_TODAY = "prep_hiv_test_done_today";
    private static final String RECEIVED_RESULTS = "tested_received_results";

    private static final String ENCOUNTER = Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
    private static final String STATE_TABLE = "prep_visit_state";
    private static final DateTimeZone CLINIC_ZONE = DateTimeZone.forID("Africa/Dar_es_Salaam");
    private static final DateTimeFormatter FORM_DATE = DateTimeFormat.forPattern("dd-MM-yyyy");

    private PrEPScreeningHivHistory() {
    }

    public static LocalDate clinicDay() {
        return LocalDate.now(CLINIC_ZONE);
    }

    public static LocalDate clinicDay(long instant) {
        return new LocalDate(instant, CLINIC_ZONE);
    }

    public static LocalDate latestTest(SQLiteDatabase db, String clientId, String selectedVisitId, LocalDate asOf) {
        // The Part 3 writer creates this table on its first save. Earlier visits have no Screening HIV fields.
        try (Cursor cursor = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
                new String[]{STATE_TABLE})) {
            if (!cursor.moveToFirst()) {
                return null;
            }
        }
        // State 1 is explicit Submit. State 2 preserves an accepted retained History lock.
        // Read the state and event together, without using the generic processed flag.
        String query = "SELECT v.visit_id, v.form_submission_id, v.visit_json FROM "
                + VisitRepository.VISIT_TABLE + " v JOIN " + STATE_TABLE + " s ON s.visit_id = v.visit_id"
                + " WHERE v.base_entity_id = ? AND v.visit_type = ? AND s.submitted IN (1, 2)";
        LocalDate latest = null;
        Gson gson = new Gson();
        try (Cursor cursor = db.rawQuery(query, new String[]{clientId, ENCOUNTER})) {
            while (cursor.moveToNext()) {
                if (selectedVisitId != null && selectedVisitId.equals(cursor.getString(0))) {
                    continue;
                }
                Event event;
                try {
                    event = gson.fromJson(cursor.getString(2), Event.class);
                } catch (JsonParseException e) {
                    continue;
                }
                LocalDate date = qualifyingDate(event, clientId, cursor.getString(1), asOf);
                if (date != null && (latest == null || date.isAfter(latest))) {
                    latest = date;
                }
            }
        }
        return latest;
    }

    public static JSONObject prepareHistoricalEdit(JSONObject prepared, Event selected, LocalDate visitDay,
                                                   LocalDate clinicDay) throws JSONException {
        // The recorded visit day determines whether this is historical. The HIV date comes from its own observation.
        LocalDate recordedDay = parseFormDate(value(selected, "kvp_visit_date"));
        if (!(recordedDay == null ? visitDay : recordedDay).isBefore(clinicDay)) {
            return prepared;
        }
        String testing = value(selected, TESTING);
        if (!"refused_results".equals(testing) && !RECEIVED_RESULTS.equals(testing)) {
            return prepared;
        }
        JSONObject launch = new JSONObject(prepared.toString());
        launch.getJSONObject("global").put(HISTORICAL_EDIT, true);
        prepareActualDate(launch, selected, clinicDay);
        return launch;
    }

    public static boolean testDone(String testing) {
        return RECEIVED_RESULTS.equals(testing) || "refused_results".equals(testing);
    }

    public static void limitToCompletedTests(JSONObject form) throws JSONException {
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        JSONArray options = CoreJsonFormUtils.getFieldJSONObject(fields, TESTING).getJSONArray("options");
        for (int i = options.length() - 1; i >= 0; i--) {
            if (!testDone(options.getJSONObject(i).getString("key"))) {
                options.remove(i);
            }
        }
    }

    public static void restoreOptionalHistory(JSONObject form, Event selected) throws JSONException {
        // A later test or a different clinic day must not reclassify this visit.
        String done = value(selected, DONE_TODAY);
        if (("returning_client".equals(value(selected, "visit_type"))
                || !PrEPCarriedAnswers.answer(selected, PrEPExternalHistory.START).isEmpty())
                && ("yes".equals(done) || "no".equals(done))) {
            form.getJSONObject("global").put("prep_hiv_first_test_required", false)
                    .put("prep_hiv_follow_up_timing", "optional");
            limitToCompletedTests(form);
            prepareOptionalTest(form, selected);
        }
    }

    public static void prepareOptionalTest(JSONObject form, Event selected) throws JSONException {
        // Only an answer from this exact visit may reopen the optional testing questions.
        String done = selected == null ? null : value(selected, DONE_TODAY);
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        CoreJsonFormUtils.getFieldJSONObject(fields, DONE_TODAY).put("value", done);
        if (!"yes".equals(done)) {
            for (String key : new String[]{TESTING, RESULT, RESULT_SOURCE, TEST_DATE, ACTUAL_TEST_DATE,
                    "prep_ctc_enrolled", "prep_ctc_id"}) {
                JSONObject field = CoreJsonFormUtils.getFieldJSONObject(fields, key);
                if (field != null) {
                    field.remove("value");
                }
            }
        }
    }

    public static void prepareActualDate(JSONObject form, Event saved, LocalDate clinicDay) throws JSONException {
        JSONObject global = form.getJSONObject("global").put(EDITABLE_ACTUAL_DATE, true);
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        JSONObject actualDate = CoreJsonFormUtils.getFieldJSONObject(fields, ACTUAL_TEST_DATE);
        actualDate.put("max_date", FORM_DATE.print(clinicDay));
        if (saved == null || !RECEIVED_RESULTS.equals(value(saved, TESTING)) || !isResult(value(saved, RESULT))) {
            return;
        }
        String date = value(saved, TEST_DATE);
        if (parseFormDate(date) != null && !isFutureDate(date, clinicDay)) {
            actualDate.put("value", date);
        }
        String source = value(saved, RESULT_SOURCE);
        if (isSource(source)) {
            CoreJsonFormUtils.getFieldJSONObject(fields, RESULT_SOURCE).put("value", source);
            global.put(SAVED_SOURCE, true);
            // Keep the MARP answer separate from the editable result across local History saves.
            global.put(PrEPScreeningHtsPrefill.SUGGESTED_RESULT, "marp".equals(source) ? value(saved, RESULT) : "");
        }
    }

    public static void restoreStagedTest(JSONObject form, String stagedForm) throws JSONException {
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        JSONArray staged = new JSONObject(stagedForm).getJSONObject("step1").getJSONArray("fields");
        for (String key : new String[]{DONE_TODAY, TESTING, RESULT, RESULT_SOURCE, ACTUAL_TEST_DATE, TEST_DATE,
                "prep_ctc_enrolled", "prep_ctc_id"}) {
            JSONObject field = CoreJsonFormUtils.getFieldJSONObject(fields, key);
            JSONObject answer = CoreJsonFormUtils.getFieldJSONObject(staged, key);
            if (field != null) {
                field.put("value", answer == null ? null : answer.opt("value"));
            }
        }
    }

    public static boolean conflictsWithMarp(String testing, String source, String result, String suggested) {
        return RECEIVED_RESULTS.equals(testing) && "marp".equals(source) && isResult(result)
                && !result.equals(suggested);
    }

    public static final class FutureTestDate extends JSONException {
        public FutureTestDate() {
            super("The HIV test date cannot be in the future");
        }
    }

    public static boolean isFutureDate(String value, LocalDate clinicDay) {
        LocalDate date = parseFormDate(value);
        return date != null && date.isAfter(clinicDay);
    }

    public static String prepareSave(String preparedForm, String savedForm, LocalDate clinicDay)
            throws JSONException {
        JSONObject prepared = new JSONObject(preparedForm);
        JSONObject global = prepared.getJSONObject("global");
        JSONObject saved = new JSONObject(savedForm);
        boolean optional = "optional".equals(global.optString("prep_hiv_follow_up_timing"));
        boolean skipped = optional && "no".equals(CoreJsonFormUtils.getValue(saved, DONE_TODAY));
        if (optional && !skipped && (!"yes".equals(CoreJsonFormUtils.getValue(saved, DONE_TODAY))
                || !testDone(CoreJsonFormUtils.getValue(saved, TESTING)))) {
            throw new JSONException("Missing or inconsistent optional HIV testing answer");
        }
        String date = CoreJsonFormUtils.getValue(saved, TEST_DATE);
        String result = CoreJsonFormUtils.getValue(saved, RESULT);
        boolean hasResult = !skipped && RECEIVED_RESULTS.equals(CoreJsonFormUtils.getValue(saved, TESTING)) && isResult(result);
        if (optional && !skipped && RECEIVED_RESULTS.equals(CoreJsonFormUtils.getValue(saved, TESTING)) && !hasResult) {
            throw new JSONException("An HIV result is required for a completed test");
        }
        boolean marpSuggestion = PrEPScreeningHtsPrefill.hasMarpSuggestion(prepared);
        boolean asksSource = marpSuggestion || global.optBoolean(SAVED_SOURCE);
        String source = CoreJsonFormUtils.getValue(saved, RESULT_SOURCE);
        if (hasResult) {
            validateSavedDate(saved, global, marpSuggestion, source, date, clinicDay);
            if (asksSource && (!isSource(source) || conflictsWithMarp(RECEIVED_RESULTS, source, result,
                    global.optString(PrEPScreeningHtsPrefill.SUGGESTED_RESULT)))) {
                throw new JSONException("Invalid PrEP HIV result source");
            }
        }
        // Leave the picker in the wizard payload for validation and staged History Continue.
        // Its empty concept mapping keeps the saved date on TEST_DATE alone.
        JSONArray fields = saved.getJSONObject("step1").getJSONArray("fields");
        for (int i = fields.length() - 1; i >= 0; i--) {
            String key = fields.getJSONObject(i).optString("key");
            if (hasResult && "positive".equals(result) && global.optBoolean("prep_part18_ordinary_screening")
                    && !key.startsWith("prep_hiv_") && !key.startsWith("prep_ctc_") && !"should_initiate".equals(key)) {
                fields.remove(i);
            } else if (optional && (skipped && TESTING.equals(key)
                    || !hasResult && (RESULT.equals(key) || ACTUAL_TEST_DATE.equals(key))
                    || (!hasResult || !"positive".equals(result)) && key.startsWith("prep_ctc_"))) {
                fields.remove(i);
            } else if (shouldRemoveSavedField(key, hasResult, asksSource)) {
                fields.remove(i);
            }
        }
        return saved.toString();
    }

    private static void validateSavedDate(JSONObject saved, JSONObject global, boolean marpSuggestion,
                                          String source, String date, LocalDate clinicDay) throws JSONException {
        boolean newTestToday = "new_test".equals(source)
                && (marpSuggestion || !global.optString(PrEPScreeningHtsPrefill.SUGGESTED_RESULT).isEmpty());
        boolean editable = !newTestToday && (global.optBoolean(EDITABLE_ACTUAL_DATE) || marpSuggestion);
        String actualDate = CoreJsonFormUtils.getValue(saved, ACTUAL_TEST_DATE);
        if (isFutureDate(date, clinicDay) || (editable && isFutureDate(actualDate, clinicDay))) {
            throw new FutureTestDate();
        }
        if (newTestToday && !FORM_DATE.print(clinicDay).equals(date)) {
            throw new JSONException("The declared new HIV test must use the current clinic day");
        }
        if (editable && (parseFormDate(actualDate) == null || !actualDate.equals(date))) {
            throw new JSONException("Invalid actual PrEP HIV test date");
        }
    }

    private static boolean shouldRemoveSavedField(String key, boolean hasResult, boolean asksSource) {
        return "prep_hiv_new_test".equals(key) || TEST_DATE.equals(key) && !hasResult
                || RESULT_SOURCE.equals(key) && (!hasResult || !asksSource);
    }

    private static boolean isSource(String source) {
        return "marp".equals(source) || "new_test".equals(source);
    }

    static LocalDate qualifyingDate(Event event, String clientId, String submissionId, LocalDate asOf) {
        if (event == null || !clientId.equals(event.getBaseEntityId()) || !ENCOUNTER.equals(event.getEventType())
                || submissionId == null || !submissionId.equals(event.getFormSubmissionId())
                || !RECEIVED_RESULTS.equals(value(event, TESTING))) {
            return null;
        }
        String result = value(event, RESULT);
        if (!isResult(result)) {
            return null;
        }
        LocalDate date = parseFormDate(value(event, TEST_DATE));
        return date != null && !date.isAfter(asOf) ? date : null;
    }

    private static boolean isResult(String result) {
        return "positive".equals(result) || "negative".equals(result) || "indeterminate".equals(result);
    }

    public static LocalDate parseFormDate(String value) {
        if (value == null || !value.matches("[0-9]{2}-[0-9]{2}-[0-9]{4}")) {
            return null;
        }
        try {
            return FORM_DATE.parseLocalDate(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String value(Event event, String key) {
        String value = null;
        if (event.getObs() != null) {
            for (Obs observation : event.getObs()) {
                if (observation != null && key.equals(observation.getFormSubmissionField())) {
                    if (value != null || observation.getValues() == null || observation.getValues().size() != 1
                            || !(observation.getValues().get(0) instanceof String)) {
                        return null;
                    }
                    value = (String) observation.getValues().get(0);
                }
            }
        }
        return value;
    }
}
