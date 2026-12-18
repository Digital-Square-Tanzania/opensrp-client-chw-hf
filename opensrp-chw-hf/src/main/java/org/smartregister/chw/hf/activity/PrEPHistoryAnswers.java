package org.smartregister.chw.hf.activity;

import org.smartregister.chw.hf.interactor.MarpPrEPLink;
import org.smartregister.chw.hf.interactor.LinkedMarpAnswers;
import android.content.Context;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.smartregister.chw.hf.utils.VisitHistoryDate;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.anc.domain.Visit;
import org.smartregister.chw.anc.domain.VisitDetail;
import org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesActionHelper;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningWeightCriterion;
import org.smartregister.chw.hf.dao.PrEPSavedFollowUp;
import org.smartregister.chw.kvp.util.Constants.PrEP_FOLLOWUP_FORMS;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;


import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import timber.log.Timber;

/** Reads the selected History snapshot and the display definitions of its four form cards. */
final class PrEPHistoryAnswers {
    static final String VISIT_TYPE = PrEP_FOLLOWUP_FORMS.VISIT_TYPE;
    static final String SCREENING = PrEP_FOLLOWUP_FORMS.SCREENING;
    static final String INITIATION = PrEP_FOLLOWUP_FORMS.INITIATION;
    static final String OTHER_SERVICES = PrEP_FOLLOWUP_FORMS.OTHER_SERVICES;
    static final List<String> FORMS = List.of(VISIT_TYPE, SCREENING, INITIATION, OTHER_SERVICES);
    static final String APPOINTMENT = "next_visit_date";
    private static final String STI_SCREENING = "sti_rti_screening";
    private static final String HIV_TESTING = "prep_hiv_testing";
    private static final String HIV_RESULT = "prep_hiv_result";
    private static final String CTC_ENROLLED = "prep_ctc_enrolled";
    private static final Pattern TOKEN = Pattern.compile("\\{\\{([^{}]+)\\}\\}");
    private static final Pattern NON_WHITESPACE = Pattern.compile("[^\\p{javaWhitespace}\\p{Z}\\u0085]");
    private static final Set<String> INPUTS = Set.of("native_radio", "check_box", "edit_text", "mask_edit_text",
            "date_picker", "spinner", "extended_radio_button", "number_selector");
    private static final Set<String> LIVE_STATUSES = Set.of("initiated", "continuing", "re_start");
    private static final Set<String> FOLLOW_UP_STATUSES = Set.of("continuing", "re_start", "discontinued_quit");

    private Map<String, List<String>> corrections = java.util.Collections.emptyMap();
    private final Visit visit;
    private final boolean legacy;
    private final JSONObject metadata;
    private final Map<String, List<JSONObject>> observations = new HashMap<>();
    private final boolean verifiedLegacyHiv;
    private final String status;
    private final boolean modernSti;

    PrEPHistoryAnswers(Visit visit, String status, boolean verifiedLegacyHiv) throws JSONException {
        this.visit = visit;
        this.status = LIVE_STATUSES.contains(StringUtils.defaultString(status))
                || StringUtils.equalsAny(status, "not_initiated", "discontinued_quit") ? status : "";
        this.verifiedLegacyHiv = verifiedLegacyHiv;
        legacy = StringUtils.isBlank(visit.getJson());
        JSONObject event = legacy ? new JSONObject() : new JSONObject(visit.getJson());
        JSONArray saved = event.optJSONArray("obs");
        boolean exact = saved != null && visit.getBaseEntityId().equals(event.opt("baseEntityId"))
                && visit.getFormSubmissionId().equals(event.opt("formSubmissionId"))
                && visit.getVisitType().equals(event.opt("eventType"));
        metadata = exact && event.optJSONObject("details") != null
                ? event.optJSONObject("details") : new JSONObject();
        modernSti = "condoms".equals(metadata.optString("prep_other_services_rule"));
        if (exact) {
            for (int i = 0; i < saved.length(); i++) {
                JSONObject obs = saved.optJSONObject(i);
                if (obs == null) {
                    continue;
                }
                String field = obs.optString("formSubmissionField");
                observations.computeIfAbsent(field, ignored -> new ArrayList<>()).add(obs);
                String code = obs.optString("fieldCode");
                if (!code.equals(field)) {
                    // Mark a competing alias; a single-answer field must have both names.
                    observations.computeIfAbsent(code, ignored -> new ArrayList<>()).add(obs);
                }
            }
        }
    }

    void loadLinkedAnswers(Context context, Map<String, JSONArray> forms) {
        if (metadata.optString(MarpPrEPLink.DAY).isEmpty()) return;
        try {
            org.smartregister.clientandeventmodel.Event saved = new com.google.gson.Gson()
                    .fromJson(visit.getJson(), org.smartregister.clientandeventmodel.Event.class);
            corrections = LinkedMarpAnswers.history(org.smartregister.chw.kvp.KvpLibrary.getInstance()
                    .visitRepository(), saved, forms, context);
        } catch (RuntimeException unavailable) {
            Timber.w("Unable to read MARP link, using saved PrEP answers");
        }
    }

    static Map<String, JSONArray> forms(Context context) {
        Map<String, JSONArray> forms = new LinkedHashMap<>();
        for (String name : FORMS) {
            JSONObject form = readForm(context, name);
            JSONArray fields = form == null ? null : KvpJsonFormUtils.kvpFormFields(form);
            if (fields != null) {
                forms.put(name, fields);
            }
        }
        return forms;
    }

    static JSONObject readForm(Context context, String name) {
        try (InputStream input = context.getAssets().open("json.form/" + name + ".json")) {
            return new JSONObject(IOUtils.toString(input, StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            Timber.w(e);
            return null;
        }
    }

    static boolean isQuestion(JSONObject field) {
        return INPUTS.contains(field.optString("type")) && !field.optBoolean("hidden")
                && field.optBoolean("is_visible", true);
    }

    static String caption(JSONObject field, ResourceBundle bundle) {
        return translate(field.optString("label", field.optString("hint", field.optString("text"))), bundle);
    }

    private static String translate(String text, ResourceBundle bundle) {
        Matcher token = TOKEN.matcher(text);
        StringBuffer translated = new StringBuffer();
        while (token.find()) {
            String key = token.group(1);
            if (!bundle.containsKey(key)) {
                return "";
            }
            token.appendReplacement(translated, Matcher.quoteReplacement(bundle.getString(key)));
        }
        return token.appendTail(translated).toString();
    }

    static ResourceBundle bundle(String form, Locale locale) {
        return ResourceBundle.getBundle(form, Locale.ENGLISH.equals(locale) ? Locale.ROOT : locale);
    }

    String appointmentForm() {
        String owner = metadata.optString(PrEPSavedFollowUp.APPOINTMENT_OWNER);
        switch (owner) {
            case PrEPSavedFollowUp.INITIATION:
                return INITIATION;
            case PrEPSavedFollowUp.OTHER_SERVICES:
            case PrEPSavedFollowUp.LEGACY_SUPPLY:
                return OTHER_SERVICES;
            case "":
                // Before ownership was recorded, the last card held the appointment.
                return modernSti ? "" : OTHER_SERVICES;
            default:
                return "";
        }
    }

    private boolean confirmedPositive() {
        return (!legacy || verifiedLegacyHiv) && "tested_received_results".equals(answer(HIV_TESTING))
                && "positive".equals(answer(HIV_RESULT));
    }

    boolean hivEndsVisit() {
        return confirmedPositive() || (!legacy || verifiedLegacyHiv)
                && "yes".equals(metadata.optString(PrEPSavedFollowUp.REQUIRED_TEST_DECLINED));
    }

    boolean hiddenByPositiveResult(String form, String field) {
        return SCREENING.equals(form) && !isHivField(field) && confirmedPositive();
    }

    boolean includesOtherServices() {
        return !hivEndsVisit() && !PrEPPreviousStart.NOT_INITIATED.equals(status);
    }

    String status() {
        return status;
    }

    boolean usesLegacyCardLayout() {
        return !modernSti;
    }

    String answer(String field) {
        List<String> saved = values(field, false);
        return saved.size() == 1 ? saved.get(0) : "";
    }

    String displayedDate(String key) {
        String value = answer(key);
        if ("prep_hiv_actual_test_date".equals(key) && value.isEmpty()) {
            value = answer(PrEPScreeningHivHistory.TEST_DATE);
        }
        return VisitHistoryDate.formatDate(value);
    }

    List<String> labels(JSONObject field, ResourceBundle bundle) {
        String key = field.optString("key");
        String type = field.optString("type");
        if ("date_picker".equals(type)) {
            String date = displayedDate(key);
            return date.isEmpty() ? List.of() : List.of(date);
        }
        List<String> values = values(savedKey(key), "check_box".equals(type));
        if (values.isEmpty() && !key.equals(savedKey(key))) {
            values = values(key, false);
        }
        JSONArray options = field.optJSONArray("options");
        if (options == null) {
            return values;
        }
        List<String> labels = new ArrayList<>();
        Map<String, String> choices = choiceCaptions(options, bundle);
        for (String value : values) {
            String label = choiceLabel(key, value, choices, bundle);
            if (StringUtils.isNotBlank(label) && !labels.contains(label)) {
                labels.add(label);
            }
        }
        return labels;
    }

    private String choiceLabel(String key, String value, Map<String, String> choices, ResourceBundle bundle) {
        String label = choices.get(value);
        if (label == null && choices.containsValue(value)) {
            label = value;
        } else if (label == null && "services_and_referral".equals(key) && "pep".equals(value)
                && bundle.containsKey("referrals_legacy_pep")) {
            label = bundle.getString("referrals_legacy_pep");
        }
        if (label == null) {
            label = savedDisplayText(key, value);
        }
        return label;
    }

    private static String savedKey(String key) {
        // The visible BP inputs share the two canonical observations across both branches.
        String savedKey = key;
        switch (key) {
            case "diabetes_treatment_new":
            case "diabetes_treatment_known":
                return "diabetes_treatment";
            case "hypertension_treatment_new":
            case "hypertension_treatment_known":
                return "hypertension_treatment";
            case "hypertension_systolic_screened":
            case "hypertension_systolic_known":
                savedKey = "hypertension_systolic";
                break;
            case "hypertension_diastolic_screened":
            case "hypertension_diastolic_known":
                savedKey = "hypertension_diastolic";
                break;
            default:
                break;
        }
        return savedKey;
    }

    static Map<String, String> choiceCaptions(JSONArray options, ResourceBundle bundle) {
        Map<String, String> choices = new LinkedHashMap<>();
        for (int i = 0; i < options.length(); i++) {
            JSONObject option = options.optJSONObject(i);
            if (option != null) {
                String label = translate(option.optString("text"), bundle);
                choices.put(option.optString("key"), label);
                if (StringUtils.isNotBlank(option.optString("openmrs_entity_id"))) {
                    choices.put(option.optString("openmrs_entity_id"), label);
                }
            }
        }
        return choices;
    }

    private String savedDisplayText(String field, String code) {
        // Choice lists can change. Only use readable text paired with this value in the same observation.
        for (JSONObject row : observations.getOrDefault(field, List.of())) {
            JSONArray raw = row.optJSONArray("values");
            JSONArray readable = row.optJSONArray("humanReadableValues");
            if (!matches(field, row) || raw == null || readable == null || raw.length() != readable.length()) {
                continue;
            }
            for (int i = 0; i < raw.length(); i++) {
                String text = readable.optString(i);
                if (code.equals(raw.opt(i)) && !text.equals(code) && !text.contains("{{")) {
                    return text;
                }
            }
        }
        return null;
    }

    // These relationships come from the saved answers themselves. Live profile, eligibility,
    // clock, and prefill rules are unavailable for historical visits and are not evaluated.
    boolean asked(String form, String field) {
        return isHistoryField(form, field) && askedBySavedAnswers(form, field);
    }

    private boolean isHistoryField(String form, String field) {
        if (PrEPOtherServicesActionHelper.isStiField(field)
                && modernSti != SCREENING.equals(form)) {
            return false;
        }
        if (INITIATION.equals(form) && (hivEndsVisit() || "not_initiated".equals(status))
                && !Set.of("reasons_not_initiating_prep", "other_reason_not_initiating_prep").contains(field)) {
            return false;
        }
        if (legacy && !verifiedLegacyHiv && isHivField(field)) {
            return false;
        }
        return true;
    }

    private boolean askedBySavedAnswers(String form, String field) {
        switch (field) {
            case "prep_hiv_new_test":
                // The writer discards this staging choice. Older values may be the implicit No.
                return false;
            case HIV_TESTING:
                return StringUtils.equalsAny(answer(field), "tested_received_results", "not_tested",
                        "refused_results", "refused_testing");
            case HIV_RESULT:
                return "tested_received_results".equals(answer(HIV_TESTING))
                        && StringUtils.equalsAny(answer(field), "positive", "negative", "indeterminate");
            case "prep_hiv_actual_test_date":
                return asked(form, HIV_RESULT);
            case CTC_ENROLLED:
                return asked(form, HIV_RESULT) && "positive".equals(answer(HIV_RESULT))
                        && StringUtils.equalsAny(answer(field), "yes", "no");
            case "prep_ctc_id":
                return asked(form, CTC_ENROLLED) && "yes".equals(answer(CTC_ENROLLED));
            case "diabetes":
                return answer("diabetes_screening").isEmpty();
            case "blood_pressure":
                return answer("hypertension_screening").isEmpty();
            case "diabetes_glucose_screened":
            case "diabetes_treatment_new":
                return "screened".equals(answer("diabetes_screening"));
            case "diabetes_glucose_known":
            case "diabetes_treatment_known":
                return "already_has_diabetes".equals(answer("diabetes_screening"));
            case "hypertension_systolic_screened":
            case "hypertension_diastolic_screened":
            case "hypertension_treatment_new":
                return "screened".equals(answer("hypertension_screening"));
            case "hypertension_systolic_known":
            case "hypertension_diastolic_known":
            case "hypertension_treatment_known":
                return "already_has_hypertension".equals(answer("hypertension_screening"));
            case "hbv_result_given":
                return "yes".equals(answer("tested_hbv"));
            case "hcv_result_given":
                return "yes".equals(answer("tested_hcv"));
            case "hbv_results":
                return "yes".equals(answer("hbv_follow_up")) || recordedHepatitisResult("hbv");
            case "hcv_results":
                return "yes".equals(answer("hcv_follow_up")) || recordedHepatitisResult("hcv");
            case "crcl_results":
                return "yes".equals(answer("crcl_result_given"))
                        || (!modernSti && answer("crcl_result_given").isEmpty()
                            && !"no".equals(answer("tested_crcl")));
            case STI_SCREENING:
            case "health_edu_sti_provided":
                return true;
            case "sti_rti_treatment":
                return "positive".equals(answer(STI_SCREENING));
            case "reasons_not_initiating_prep":
                return "not_initiated".equals(status);
            case "other_reason_not_initiating_prep":
                return "not_initiated".equals(status) && selected("reasons_not_initiating_prep", "other");
            case "original_prep_initiation_date_for_continuing_clients":
                // An identical observation can be written by the hidden profile-derived field.
                return ("continuing".equals(status) || "re_start".equals(status))
                        && observations.getOrDefault(field, List.of()).stream()
                        .anyMatch(row -> row.optBoolean("is_visible", false));
            default:
                return askedByFollowUpAnswers(form, field);
        }
    }

    private boolean askedByFollowUpAnswers(String form, String field) {
        switch (field) {
            case "prep_preferred_type":
                return status.isEmpty() || LIVE_STATUSES.contains(status);
            case "prep_preferred_type_other_specification":
                return asked(form, "prep_preferred_type") && "other".equals(answer("prep_preferred_type"));
            case "prep_crcl_select_earlier_result":
                return "initiated".equals(status) && "yes".equals(answer("prep_crcl_use_earlier_result"));
            case "prep_crcl_use_earlier_result":
                return "initiated".equals(status);
            case "prep_len_stock_out":
                return "continuing".equals(status);
            case "prep_len_no_medicine_supplied":
                return "continuing".equals(status) && "yes".equals(answer("prep_len_stock_out"));
            case "prep_drug_offered":
            case "prep_dispensing_date":
            case "prep_days_supplied":
                return (status.isEmpty() || LIVE_STATUSES.contains(status))
                        && !"yes".equals(answer("prep_len_stock_out"));
            case "prep_pills_number":
                return asked(form, "prep_drug_offered")
                        && !List.of("", "len", "injectable").contains(answer("prep_drug_offered"));
            case "other_prep_drug_offered":
                return asked(form, "prep_drug_offered") && "other_drugs".equals(answer("prep_drug_offered"));
            case "prep_medicine_allergy":
                return FOLLOW_UP_STATUSES.contains(status) && !"new_client".equals(answer("visit_type"));
            case "prep_allergy_medicines":
                return asked(form, "prep_medicine_allergy") && "yes".equals(answer("prep_medicine_allergy"));
            case "prep_allergy_other_medicine":
                return asked(form, "prep_allergy_medicines") && selected("prep_allergy_medicines", "other");
            case "prep_adherence":
            case "prep_side_effects":
                return status.isEmpty() || FOLLOW_UP_STATUSES.contains(status);
            case "poor_prep_adherence_reason":
                return asked(form, "prep_adherence") && "poor".equals(answer("prep_adherence"));
            case "other_poor_prep_adherence_reason":
                return asked(form, "poor_prep_adherence_reason") && selected("poor_prep_adherence_reason", "others");
            case "other_prep_side_effects":
                return asked(form, "prep_side_effects") && selected("prep_side_effects", "others");
            case "reasons_stopping_prep":
                return "discontinued_quit".equals(status) || !modernSti && status.isEmpty();
            case "other_reason_stopping_prep":
                return asked(form, "reasons_stopping_prep") && selected("reasons_stopping_prep", "others");
            case "type_of_issued_condoms":
                return "yes".equals(answer("condoms_given"));
            case "number_of_male_condoms_issued":
                return asked(form, "type_of_issued_condoms") && selected("type_of_issued_condoms", "male_condoms");
            case "number_of_female_condoms_issued":
                return asked(form, "type_of_issued_condoms") && selected("type_of_issued_condoms", "female_condoms");
            case "prep_iec_communication_channel_other":
                return selected("prep_iec_communication_channels", "other");
            case "services_and_referrals":
                return selected("services", "other");
            case "services_and_referrals_vaccine":
                return selected("services", "vaccine");
            case "services_and_referral_other":
                return selected("services_and_referral", "other");
            case "vaccination":
                return selected("services_and_referral", "vaccination");
            case APPOINTMENT:
                return form.equals(appointmentForm()) && !"discontinued_quit".equals(status);
            case "client_weight":
                return PrEPScreeningWeightCriterion.evaluate(answer(field))
                        != PrEPScreeningWeightCriterion.Result.UNAVAILABLE_OR_INVALID;
            default:
                return true;
        }
    }

    private boolean recordedHepatitisResult(String virus) {
        String tested = answer("tested_" + virus);
        String received = answer(virus + "_result_given");
        return ("yes".equals(tested) && "yes".equals(received))
                || (!modernSti && received.isEmpty() && !"no".equals(tested));
    }

    private boolean selected(String field, String code) {
        return values(field, true).contains(code);
    }

    List<String> values(String field, boolean checklist) {
        List<String> saved = corrections.get(field);
        if (saved == null) saved = legacy ? legacyValues(field, checklist) : eventValues(field, checklist);
        return checklist || saved.size() == 1 ? saved : List.of();
    }

    private List<String> eventValues(String field, boolean checklist) {
        List<JSONObject> rows = observations.getOrDefault(field, List.of());
        if (rows.size() == 1 && matches(field, rows.get(0))) {
            List<String> saved = observationValues(rows.get(0));
            if (!checklist || !field.equals(rows.get(0).optString("parentCode"))) {
                return saved;
            }
        }
        if (!checklist || rows.isEmpty()) {
            return List.of();
        }
        // The legacy checkbox encoder writes one concept per selected option with a
        // self-parented field code. A duplicate scalar/combined observation is ambiguous.
        List<String> saved = new ArrayList<>();
        for (JSONObject row : rows) {
            List<String> option = observationValues(row);
            if (!matches(field, row) || !field.equals(row.optString("parentCode")) || option.size() != 1
                    || saved.contains(option.get(0))) {
                return List.of();
            }
            saved.add(option.get(0));
        }
        return saved;
    }

    private List<String> legacyValues(String field, boolean checklist) {
        if (visit.getVisitDetails() == null) {
            return List.of();
        }
        List<VisitDetail> rows = visit.getVisitDetails().getOrDefault(field, List.of());
        if (rows.size() == 1 && linked(field, rows.get(0))) {
            VisitDetail detail = rows.get(0);
            if (StringUtils.isBlank(detail.getJsonDetails())) {
                String raw = detail.getDetails();
                if (!hasAnswer(raw) || isHivField(field) || field.startsWith("prep_preferred_type")) {
                    return List.of();
                }
                return checklist ? List.of(raw.split("\\s*,\\s*")) : List.of(raw);
            }
        }
        return legacyObservationValues(field, checklist, rows);
    }

    private List<String> legacyObservationValues(String field, boolean checklist, List<VisitDetail> rows) {
        List<String> saved = new ArrayList<>();
        for (VisitDetail detail : rows) {
            if (!linked(field, detail) || StringUtils.isBlank(detail.getJsonDetails())) {
                return List.of();
            }
            try {
                JSONObject obs = new JSONObject(detail.getJsonDetails());
                if (!matches(field, obs) || rows.size() > 1
                        && (!checklist || !field.equals(obs.optString("parentCode")))) {
                    return List.of();
                }
                saved.addAll(observationValues(obs));
            } catch (JSONException e) {
                Timber.w(e);
                return List.of();
            }
        }
        return saved;
    }

    private boolean linked(String field, VisitDetail detail) {
        return detail != null && field.equals(detail.getVisitKey()) && visit.getVisitId().equals(detail.getVisitId())
                && (StringUtils.isBlank(detail.getBaseEntityId()) || visit.getBaseEntityId().equals(detail.getBaseEntityId()));
    }

    private static boolean matches(String field, JSONObject obs) {
        if (!field.equals(obs.opt("formSubmissionField"))) {
            return false;
        }
        Object code = obs.opt("fieldCode");
        return field.equals(code) || ("diabetes_glucose_screened".equals(field)
                || "diabetes_glucose_known".equals(field)) && "diabetes_glucose".equals(code);
    }

    private static boolean isHivField(String field) {
        return field.startsWith("prep_hiv_") || field.startsWith("prep_ctc_");
    }

    private static boolean hasAnswer(String value) {
        return value != null && NON_WHITESPACE.matcher(value).find();
    }

    private static List<String> observationValues(JSONObject observation) {
        JSONArray values = observation.optJSONArray("values");
        if (values == null || !observation.optBoolean("is_visible", true)) {
            return List.of();
        }
        List<String> saved = new ArrayList<>();
        for (int i = 0; i < values.length(); i++) {
            Object value = values.opt(i);
            if (!(value instanceof String) || !hasAnswer((String) value) || saved.contains(value)) {
                return List.of();
            }
            saved.add((String) value);
        }
        return saved;
    }
}
