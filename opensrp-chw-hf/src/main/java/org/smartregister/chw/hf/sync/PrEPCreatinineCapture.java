package org.smartregister.chw.hf.sync;

import android.content.Context;

import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningCreatinineResult;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.JsonFormUtils;

import java.util.Collections;
import java.util.List;
import java.util.Set;

/** Validates ordinary Screening capture before it can become a persisted specimen input. */
public final class PrEPCreatinineCapture {
    public static final String COLLECTION_DAY = "prep_crcl_collection_day";
    static final String DOCUMENTED = "prep_crcl_collection_documented";
    public static final String CLEARANCE = "prep_crcl_canonical_ml_min";
    static final String RESULT_AGE = "prep_crcl_result_age";
    static final String RESULT_SEX = "prep_crcl_result_sex";
    static final String OUTCOME = "prep_crcl_exact_outcome";
    public static final String CAPTURE = "prep_crcl_documented_specimen";
    static final String TARGET = "prep_crcl_exact_pending_revision";
    private static final String PENDING_MODE = "prep_crcl_pending_mode";
    private static final String OPENED_REVISION = "prep_crcl_opened_pending_revision";
    private static final String METHOD = "prep_crcl_method";
    private static final String TESTED = "tested_crcl";
    private static final String GIVEN = "crcl_result_given";
    private static final List<String> RESULT_INPUTS = List.of(METHOD, "prep_crcl_lab_ml_min",
            "prep_crcl_serum_unit", "prep_crcl_serum_umol_l", "prep_crcl_serum_mg_dl");
    private static final DateTimeFormatter PICKER_DATE = DateTimeFormat.forPattern("dd-MM-yyyy");

    private PrEPCreatinineCapture() {
    }

    public static void prepareLaunch(JSONObject form, SQLiteDatabase db, String clientId, Event saved, Context context)
            throws JSONException {
        JSONObject global = form.getJSONObject("global");
        if (!global.optBoolean("prep_crcl_numeric")) {
            return;
        }
        List<PrEPCreatinineSpecimens.State> pending = PrEPCreatinineSpecimens.pending(db, clientId);
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        String savedTarget = answer(saved, TARGET);
        PrEPCreatinineSpecimens.State single = pending.size() == 1 ? pending.get(0) : null;
        if ((!pending.isEmpty() || savedTarget != null)
                && (single == null || !single.selection.revision.equals(savedTarget))) {
            for (String key : RESULT_INPUTS) {
                clearValue(fields, key);
            }
            for (String key : List.of(TESTED, GIVEN, DOCUMENTED, COLLECTION_DAY, "crcl_test_date")) {
                clearValue(fields, key);
            }
        }
        if (pending.size() > 1) {
            global.put(PENDING_MODE, "multiple");
            return;
        }
        if (single != null) {
            global.put(PENDING_MODE, "single").put(OPENED_REVISION, single.selection.revision)
                    .put("prep_crcl_opened_collection_day", single.collectionDay);
            global.put("should_record_crcl_tests", true);
            clearValue(fields, TESTED);
            JSONObject question = JsonFormUtils.getFieldJSONObject(fields, GIVEN);
            question.put("label", translated(context, "prep_crcl_result_returned"));
            JsonFormUtils.getFieldJSONObject(question.getJSONArray("options"), "no")
                    .put("text", translated(context, "prep_crcl_still_waiting"));

            JSONObject notice = JsonFormUtils.getFieldJSONObject(fields, "prep_crcl_single_pending");
            JSONObject reminder = JsonFormUtils.getFieldJSONObject(fields, "prep_crcl_pending_lab_reminder");
            boolean dated = single.collectionDay != null;
            String noticeText = translated(context, dated ? "prep_crcl_pending_collection_day"
                    : "prep_crcl_pending_collection_unknown");
            String reminderText = translated(context, dated ? "prep_crcl_pending_lab_reminder_dated"
                    : "prep_crcl_pending_lab_reminder");
            if (dated) {
                String date = PICKER_DATE.print(LocalDate.parse(single.collectionDay));
                noticeText = noticeText.replace("{date}", date);
                reminderText = reminderText.replace("{date}", date);
            }
            notice.put("text", notice.getString("text") + " " + noticeText);
            reminder.put("text", reminderText);
            global.put("prep_crcl_known_collection", dated);
        }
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

    public static boolean canAskPendingResult(String nephrotoxicDrugs, String lost, String replacement) {
        return "no".equals(nephrotoxicDrugs) && PrEPCreatinineLoss.choice(lost) == null
                && PrEPCreatinineLoss.choice(replacement) == null;
    }

    public static boolean hasReturnedResult(String mode, String revision, String tested, String given, String kidney,
                                            String nephrotoxicDrugs, String lost, String replacement) {
        return ("no_disease".equals(kidney) || "treated".equals(kidney)) && "yes".equals(given)
                && canAskPendingResult(nephrotoxicDrugs, lost, replacement)
                && ("single".equals(mode) && revision != null && !revision.isEmpty()
                || (mode == null || mode.isEmpty()) && "yes".equals(tested));
    }

    public static void prepareSave(Event card, JSONObject prepared, Set<String> changed, LocalDate clinicDay,
                                   SQLiteDatabase db) throws JSONException {
        JSONObject global = prepared.getJSONObject("global");
        if (!global.optBoolean("prep_crcl_numeric")) {
            // A legacy prepared card cannot supply new documentary provenance.
            return;
        }
        boolean single = "single".equals(global.optString(PENDING_MODE));
        String tested = answer(card, TESTED);
        String nephrotoxic = answer(card, "nephrotoxic_drugs");
        boolean captureAllowed = !"not_treated".equals(answer(card, "kidney_disease")) && !"yes".equals(nephrotoxic);
        boolean screened = captureAllowed && (single ? canAskPendingResult(nephrotoxic,
                answer(card, PrEPCreatinineLoss.LOST), answer(card, PrEPCreatinineLoss.REPLACE))
                : "yes".equals(tested));
        if (!captureAllowed && "yes".equals(tested)) {
            changed.add(TESTED);
            card.getObs().removeIf(obs -> TESTED.equals(obs.getFormSubmissionField()));
        }
        List<PrEPCreatinineSpecimens.State> pending = PrEPCreatinineSpecimens.pending(db, card.getBaseEntityId());
        PrEPCreatinineSpecimens.State target = null;
        if (screened) {
            String opened = global.optString(OPENED_REVISION);
            if (!single && opened.isEmpty() && "yes".equals(answer(card, DOCUMENTED))) {
                PrEPCreatinineSpecimens.requireFreeCollectionDay(db, card.getBaseEntityId(),
                        documentedDay(answer(card, COLLECTION_DAY), clinicDay));
            }
            if ((single && opened.isEmpty()) || pending.size() > 1 || pending.isEmpty() != opened.isEmpty()
                    || (!pending.isEmpty() && !pending.get(0).selection.revision.equals(opened))) {
                throw new IllegalStateException("Pending creatinine specimens changed while the form was open");
            }
            target = pending.isEmpty() ? null : pending.get(0);
        }
        String given = answer(card, GIVEN);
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
                    || "crcl_test_date".equals(obs.getFormSubmissionField())
                    || (!screened || !"yes".equals(given)) && DOCUMENTED.equals(obs.getFormSubmissionField()));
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
        changed.add(CAPTURE);
        changed.add(TARGET);
        card.getObs().removeIf(obs -> isDerivedCapture(obs)
                || (!screened && DOCUMENTED.equals(obs.getFormSubmissionField()))
                || COLLECTION_DAY.equals(obs.getFormSubmissionField()));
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
            card.addObs(new Obs().withFormSubmissionField(TESTED).withFieldCode(TESTED).withFieldType("concept")
                    .withFieldDataType("text").withParentCode("").withValue("yes")
                    .withHumanReadableValues(Collections.emptyList()));
        }
        add(card, CAPTURE, "yes");
        if (target != null) {
            add(card, TARGET, target.selection.revision);
        }
        if (day != null) {
            add(card, COLLECTION_DAY, PICKER_DATE.print(LocalDate.parse(day)));
        }
        if ("yes".equals(given)) {
            String method = answer(card, METHOD);
            String lab = answer(card, "prep_crcl_lab_ml_min");
            String age = global.optString("prep_crcl_age");
            String sex = global.optString("prep_crcl_sex");
            String weight = answer(card, "client_weight");
            String unit = answer(card, "prep_crcl_serum_unit");
            String umol = answer(card, "prep_crcl_serum_umol_l");
            String mg = answer(card, "prep_crcl_serum_mg_dl");
            String clearance = PrEPScreeningCreatinineResult.canonicalClearance(method, lab, age, sex, weight,
                    unit, umol, mg);
            String outcome = PrEPScreeningCreatinineResult.outcome(method, lab, age, sex, weight, unit, umol, mg);
            if (clearance == null || outcome.isEmpty()) {
                throw new IllegalArgumentException("A verified creatinine clearance result is required");
            }
            add(card, CLEARANCE, clearance);
            add(card, OUTCOME, outcome);
            if ("serum".equals(method)) {
                add(card, RESULT_AGE, age);
                add(card, RESULT_SEX, sex);
            }
        }
    }

    public static void validateSubmitted(SQLiteDatabase db, Event event, LocalDate clinicDay) {
        if (isNewCapture(answer(event, CAPTURE), answer(event, TARGET))) {
            PrEPCreatinineSpecimens.requireFreeCollectionDay(db, event.getBaseEntityId(),
                    newCollectionDay(answer(event, DOCUMENTED), answer(event, COLLECTION_DAY), clinicDay));
        }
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
                || RESULT_AGE.equals(obs.getFormSubmissionField()) || RESULT_SEX.equals(obs.getFormSubmissionField());
    }

    private static void add(Event card, String field, String value) {
        card.addObs(new Obs().withFormSubmissionField(field).withFieldCode(field).withFieldType("formsubmissionField")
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
