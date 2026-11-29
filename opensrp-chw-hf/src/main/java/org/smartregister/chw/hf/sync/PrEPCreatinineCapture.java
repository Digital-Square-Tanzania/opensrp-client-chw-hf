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
    private static final DateTimeFormatter PICKER_DATE = DateTimeFormat.forPattern("dd-MM-yyyy");

    private PrEPCreatinineCapture() {
    }

    public static void prepareLaunch(JSONObject form, SQLiteDatabase db, String clientId, Context context)
            throws JSONException {
        JSONObject global = form.getJSONObject("global");
        if (!global.optBoolean("prep_crcl_numeric")) {
            return;
        }
        List<PrEPCreatinineSpecimens.State> pending = PrEPCreatinineSpecimens.pending(db, clientId);
        if (pending.size() > 1) {
            global.put(PENDING_MODE, "multiple");
            return;
        }
        if (pending.size() == 1) {
            PrEPCreatinineSpecimens.State state = pending.get(0);
            global.put(PENDING_MODE, "single").put(OPENED_REVISION, state.selection.revision);
            global.put("should_record_crcl_tests", true);
            JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
            JSONObject notice = org.smartregister.util.JsonFormUtils.getFieldJSONObject(fields, "prep_crcl_single_pending");
            String key = state.collectionDay == null ? "prep_crcl_pending_collection_unknown"
                    : "prep_crcl_pending_collection_day";
            JSONObject template = new JSONObject().put("properties_file_name", "prep_screening")
                    .put("text", "{{" + key + "}}");
            String text = new JSONObject(NativeFormLangUtils.getTranslatedString(template.toString(), context))
                    .getString("text");
            if (state.collectionDay != null) {
                text = text.replace("{date}", PICKER_DATE.print(LocalDate.parse(state.collectionDay)));
            }
            notice.put("text", notice.getString("text") + " " + text);
            global.put("prep_crcl_known_collection", state.collectionDay != null);
        }
    }

    public static void prepareSave(Event card, JSONObject prepared, Set<String> changed, LocalDate clinicDay,
                                   SQLiteDatabase db) throws JSONException {
        JSONObject global = prepared.getJSONObject("global");
        boolean screened = "yes".equals(answer(card, "tested_crcl"));
        if (!global.optBoolean("prep_crcl_numeric")) {
            // A legacy prepared card cannot supply new documentary provenance.
            return;
        }
        List<PrEPCreatinineSpecimens.State> pending = PrEPCreatinineSpecimens.pending(db, card.getBaseEntityId());
        PrEPCreatinineSpecimens.State target = null;
        if (screened) {
            String opened = global.optString(OPENED_REVISION);
            if (pending.size() > 1 || pending.isEmpty() != opened.isEmpty()
                    || (!pending.isEmpty() && !pending.get(0).selection.revision.equals(opened))) {
                throw new IllegalStateException("Pending creatinine specimens changed while the form was open");
            }
            target = pending.isEmpty() ? null : pending.get(0);
        }
        String given = answer(card, "crcl_result_given");
        String supplied = answer(card, COLLECTION_DAY);
        boolean explicitlyDocumented = "yes".equals(answer(card, DOCUMENTED));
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
