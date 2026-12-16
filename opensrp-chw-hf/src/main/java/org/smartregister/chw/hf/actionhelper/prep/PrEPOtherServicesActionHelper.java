package org.smartregister.chw.hf.actionhelper.prep;

import android.content.Context;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.core.utils.CoreJsonFormUtils;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.JsonFormUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class PrEPOtherServicesActionHelper implements BaseKvpVisitAction.KvpVisitActionHelper {

    public static final String APPOINTMENT = "next_visit_date";
    private static final String APPOINTMENT_GUIDANCE = "prep_appointment_guidance";
    private static final List<String> STI_FIELDS = Arrays.asList(
            "health_edu_sti_provided", "sti_rti_screening", "sti_rti_treatment");
    private static final String STI_PREPARATION = "prep_sti_preparation";
    private static final String CARD = "card";
    private static final String INCLUDES_STI = "includes_sti";
    private static final String CONDOM_TYPES = "type_of_issued_condoms";
    private static final List<String> CONDOM_FIELDS = Arrays.asList("condoms_given", CONDOM_TYPES,
            "number_of_male_condoms_issued", "number_of_female_condoms_issued");
    private static final String SERVICES = "services";
    private static final String REFERRALS = "services_and_referral";
    private static final String RCH = "rch";
    private static final String LEGACY_PREP = "prep";
    private static final String INELIGIBLE_REFERRALS = "prep_ineligible_referral_codes";
    private static final String REFERRAL_OTHER = "services_and_referral_other";
    private static final String LEGACY_PEP = "pep";
    private static final String OTHER = "other";
    private static final String PREFILL_NOTICE = "prep_condom_prefill_notice";

    private final boolean usesCondomCompletion;
    private final boolean ineligibleWithoutSupply;
    private final PrEPSuppliedAppointment suppliedAppointment;
    private String completionAnswer;
    private boolean needsAppointment;
    private String appointment;
    private String jsonPayload;

    public PrEPOtherServicesActionHelper(boolean usesCondomCompletion) {
        this(usesCondomCompletion, false);
    }

    public PrEPOtherServicesActionHelper(boolean usesCondomCompletion, boolean ineligibleWithoutSupply) {
        this(usesCondomCompletion, ineligibleWithoutSupply, null);
    }

    public PrEPOtherServicesActionHelper(boolean usesCondomCompletion, boolean ineligibleWithoutSupply,
                                       PrEPSuppliedAppointment suppliedAppointment) {
        this.usesCondomCompletion = usesCondomCompletion;
        this.ineligibleWithoutSupply = ineligibleWithoutSupply;
        this.suppliedAppointment = suppliedAppointment;
    }

    @Override
    public void onJsonFormLoaded(String jsonPayload, Context context, Map<String, List<VisitDetail>> map) {
        this.jsonPayload = jsonPayload;
        List<VisitDetail> status = map == null ? null : map.get(PrEPPreviousStart.STATUS);
        needsAppointment = suppliedAppointment == null && (ineligibleWithoutSupply
                || (status != null && status.size() == 1
                        && PrEPPreviousStart.NOT_INITIATED.equals(KvpJsonFormUtils.getValue(status.get(0)))));
    }

    @Override
    public String getPreProcessed() {
        try {
            JSONObject jsonObject = new JSONObject(jsonPayload);
            if (usesCondomCompletion) {
                removeStiFields(jsonObject);
            }
            prepareAppointment(jsonObject);
            markStiFieldsPrepared(jsonObject, Constants.PrEP_FOLLOWUP_FORMS.OTHER_SERVICES, !usesCondomCompletion);
            return jsonObject.toString();
        } catch (JSONException e) {
            e.printStackTrace();
        }

        return null;
    }

    @Override
    public void onPayloadReceived(String jsonPayload) {
        completionAnswer = null;
        appointment = null;
        try {
            JSONObject jsonObject = new JSONObject(jsonPayload);
            completionAnswer = CoreJsonFormUtils.getValue(jsonObject,
                    usesCondomCompletion ? "condoms_given" : "health_edu_sti_provided");
            appointment = CoreJsonFormUtils.getValue(jsonObject, APPOINTMENT);
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    @Override
    public BaseKvpVisitAction.ScheduleStatus getPreProcessedStatus() {
        return null;
    }

    @Override
    public String getPreProcessedSubTitle() {
        return null;
    }

    @Override
    public String postProcess(String s) {
        return null;
    }

    @Override
    public String evaluateSubTitle() {
        return null;
    }

    @Override
    public BaseKvpVisitAction.Status evaluateStatusOnPayload() {
        boolean complete = usesCondomCompletion
                ? "yes".equals(completionAnswer) || "no".equals(completionAnswer)
                : StringUtils.isNotBlank(completionAnswer);
        if (suppliedAppointment != null) {
            complete = complete && suppliedAppointment.hasSavedDate()
                    && (suppliedAppointment.initiationOwnsDate() || suppliedAppointment.allows(appointment));
        } else if (needsAppointment) {
            complete = complete && StringUtils.isNotBlank(appointment);
        }
        return complete ? BaseKvpVisitAction.Status.COMPLETED : BaseKvpVisitAction.Status.PENDING;
    }

    private void prepareAppointment(JSONObject form) throws JSONException {
        if (suppliedAppointment != null) {
            suppliedAppointment.prepareOtherServices(form);
            return;
        }
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        for (int i = fields.length() - 1; i >= 0; i--) {
            JSONObject field = fields.getJSONObject(i);
            String key = field.getString("key");
            if (!needsAppointment && (APPOINTMENT.equals(key) || APPOINTMENT_GUIDANCE.equals(key))) {
                fields.remove(i);
            } else if (APPOINTMENT.equals(key) && needsAppointment) {
                // Keep Save validation even if a restored value predates the picker minimum.
                String clinicDay = LocalDate.now().toString("dd-MM-yyyy");
                field.getJSONArray("constraints").getJSONObject(0)
                        .put("ex", "greaterThan(., \"" + clinicDay + "\")");
            }
        }
    }

    public static void removeAppointment(JSONObject form) throws JSONException {
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        for (int i = fields.length() - 1; i >= 0; i--) {
            String key = fields.getJSONObject(i).getString("key");
            if (APPOINTMENT.equals(key) || APPOINTMENT_GUIDANCE.equals(key)) {
                fields.remove(i);
            }
        }
    }

    static void removeStiFields(JSONObject form) throws JSONException {
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        for (int i = fields.length() - 1; i >= 0; i--) {
            if (isStiField(fields.getJSONObject(i).getString("key"))) {
                fields.remove(i);
            }
        }
    }

    public static boolean isStiField(String key) {
        return STI_FIELDS.contains(key);
    }

    public static boolean isCondomField(String key) {
        return CONDOM_FIELDS.contains(key);
    }

    public static boolean isReferralField(String key) {
        return REFERRALS.equals(key) || REFERRAL_OTHER.equals(key);
    }

    public static boolean hasSavedCard(JSONObject prepared, List<Obs> observations, Set<String> detailFields)
            throws JSONException {
        Set<String> savedFields = savedFieldKeys(observations, detailFields);
        JSONArray fields = prepared.getJSONObject("step1").getJSONArray("fields");
        for (int i = 0; i < fields.length(); i++) {
            if (savedFields.contains(fields.getJSONObject(i).getString("key"))) {
                return true;
            }
        }
        return false;
    }

    public static JSONObject withMaternalOptions(JSONObject prepared, String registrationSex,
                                                List<Obs> observations, Map<String, List<VisitDetail>> details,
                                                boolean stagedHistoryEdit) throws JSONException {
        return withServiceOptions(prepared, registrationSex, observations, details, true, stagedHistoryEdit);
    }

    public static JSONObject withCurrentServiceOptions(JSONObject prepared, String registrationSex,
                                                      List<Obs> observations, Map<String, List<VisitDetail>> details)
            throws JSONException {
        return withServiceOptions(prepared, registrationSex, observations, details, false, false);
    }

    private static JSONObject withServiceOptions(JSONObject prepared, String registrationSex,
                                                 List<Obs> observations, Map<String, List<VisitDetail>> details,
                                                 boolean history, boolean stagedHistoryEdit) throws JSONException {
        boolean female = Constants.FEMALE.equalsIgnoreCase(StringUtils.trimToEmpty(registrationSex));
        Set<String> observedFields = savedFieldKeys(observations, Collections.emptySet());
        JSONObject copy = new JSONObject(prepared.toString());
        JSONArray fields = copy.getJSONObject("step1").getJSONArray("fields");
        for (String key : Arrays.asList(SERVICES, REFERRALS)) {
            JSONObject field = uniqueByKey(fields, key);
            if (!isEditableField(field, "check_box", key)) {
                continue;
            }
            JSONArray options = field.getJSONArray("options");
            JSONObject maternal = uniqueByKey(options, RCH);
            Set<String> stored = storedChecklistCodes(observations, key);
            restoreDetailCodes(field, stored, details.get(key), observedFields.contains(key));

            applyServiceOptions(field, options, key, stored, maternal, female, history, stagedHistoryEdit);
        }
        return copy;
    }

    private static void applyServiceOptions(JSONObject field, JSONArray options, String key, Set<String> stored,
            JSONObject maternal, boolean female, boolean history, boolean stagedHistoryEdit) throws JSONException {
        boolean recordedMaternal = maternal != null && stored.contains(RCH);
        if (!female && shouldRemoveOption(maternal, history, recordedMaternal, stagedHistoryEdit)) {
            removeChecklistOption(field, options, RCH);
        }

        // A saved History answer retains its code. Current visits retire the choice.
        JSONObject prep = REFERRALS.equals(key) ? uniqueByKey(options, LEGACY_PREP) : null;
        boolean recordedPrep = prep != null && stored.contains(LEGACY_PREP);
        if (shouldRemoveOption(prep, history, recordedPrep, stagedHistoryEdit)) {
            removeChecklistOption(field, options, LEGACY_PREP);
        }

        recordExcludedReferralCodes(field, female, history, key);

        if (!stagedHistoryEdit && (recordedMaternal || recordedPrep)) {
            restoreChecklistValues(field, options, stored, history);
        }
    }

    private static boolean shouldRemoveOption(JSONObject option, boolean history, boolean recorded, boolean stagedEdit) {
        return option != null && (!history || !recorded || stagedEdit && !option.optBoolean("value"));
    }

    private static void restoreDetailCodes(JSONObject field, Set<String> stored, List<VisitDetail> savedDetails,
                                           boolean observed) throws JSONException {
        // On older visits the detail can be the only saved value. An explicit observation,
        // including a blank one, takes precedence over that projection.
        if (!observed && savedDetails != null) {
            JSONArray restored = KvpJsonFormUtils.getValue(new JSONObject(field.toString()), savedDetails);
            for (int i = 0; i < restored.length(); i++) {
                stored.add(restored.getString(i));
            }
        }
    }

    private static void recordExcludedReferralCodes(JSONObject field, boolean female, boolean history, String key)
            throws JSONException {
        if (!history && REFERRALS.equals(key)) {
            JSONArray excluded = new JSONArray().put(LEGACY_PREP);
            if (!female) {
                excluded.put(RCH);
            }
            // Save uses the prepared form to distinguish deliberate filtering from legacy readback.
            field.put(INELIGIBLE_REFERRALS, excluded);
        }
    }

    private static void restoreChecklistValues(JSONObject field, JSONArray options, Set<String> stored, boolean history)
            throws JSONException {
        // A detail projection can omit selections from a multi-answer observation.
        if (!history) {
            stored.retainAll(mappedChecklistCodes(field));
        }
        if (stored.size() > 1) {
            stored.remove("none");
        }
        JSONArray values = new JSONArray();
        for (int i = 0; i < options.length(); i++) {
            JSONObject option = options.getJSONObject(i);
            String code = option.getString("key");
            boolean checked = stored.contains(code);
            option.put("value", checked);
            if (checked) {
                values.put(code);
            }
        }
        field.put("value", values);
    }

    private static void removeChecklistOption(JSONObject field, JSONArray options, String code) throws JSONException {
        for (int i = options.length() - 1; i >= 0; i--) {
            if (code.equals(options.getJSONObject(i).getString("key"))) {
                options.remove(i);
            }
        }
        JSONArray values = field.optJSONArray("value");
        for (int i = values == null ? -1 : values.length() - 1; i >= 0; i--) {
            if (code.equals(values.optString(i))) {
                values.remove(i);
            }
        }
    }

    private static Set<String> ineligibleReferralCodes(JSONObject referrals) {
        Set<String> codes = new HashSet<>();
        JSONArray excluded = referrals == null ? null : referrals.optJSONArray(INELIGIBLE_REFERRALS);
        for (int i = 0; excluded != null && i < excluded.length(); i++) {
            codes.add(excluded.optString(i));
        }
        return codes;
    }

    private static Set<String> storedChecklistCodes(List<Obs> observations, String key) {
        Set<String> codes = new HashSet<>();
        // Native Form can save one observation per checked option. Older visits can store a list in one observation.
        for (Obs obs : observations == null ? Collections.<Obs>emptyList() : observations) {
            if (obs == null || !key.equals(obs.getFormSubmissionField()) || !key.equals(obs.getFieldCode())
                    || obs.getValues() == null) {
                continue;
            }
            for (Object value : obs.getValues()) {
                if (value instanceof String && StringUtils.isNotBlank((String) value)) {
                    codes.add((String) value);
                }
            }
        }
        return codes;
    }

    private static Set<String> savedFieldKeys(List<Obs> observations, Set<String> detailFields) {
        Set<String> savedFields = new HashSet<>(detailFields);
        if (observations != null) {
            for (Obs obs : observations) {
                if (obs != null) {
                    savedFields.add(obs.getFormSubmissionField());
                    savedFields.add(obs.getFieldCode());
                }
            }
        }
        return savedFields;
    }

    public static boolean hasPreparedCondomAnswers(JSONObject prepared) throws JSONException {
        JSONArray fields = prepared.getJSONObject("step1").getJSONArray("fields");
        for (String key : CONDOM_FIELDS) {
            JSONObject field = JsonFormUtils.getFieldJSONObject(fields, key);
            if (field == null || hasPreparedValue(field)) {
                return true;
            }
            if (CONDOM_TYPES.equals(key)) {
                JSONArray options = field.optJSONArray("options");
                if (options == null) {
                    return true;
                }
                for (int i = 0; i < options.length(); i++) {
                    JSONObject option = options.optJSONObject(i);
                    if (option == null || StringUtils.isBlank(option.optString("key")) || option.optBoolean("value")) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean hasPreparedValue(JSONObject field) {
        JSONArray values = field.optJSONArray("value");
        return values == null ? !field.isNull("value") && StringUtils.isNotBlank(field.optString("value"))
                : values.length() > 0;
    }

    public static boolean canSuggestReferral(JSONObject prepared) throws JSONException {
        JSONArray fields = prepared.getJSONObject("step1").getJSONArray("fields");
        JSONObject referrals = uniqueByKey(fields, REFERRALS);
        JSONObject specify = uniqueByKey(fields, REFERRAL_OTHER);
        return hasEditableReferralPair(prepared, referrals, specify)
                && !hasPreparedValue(referrals) && checkedOptions(referrals).isEmpty()
                && !hasPreparedValue(specify);
    }

    private static boolean hasEditableReferralPair(JSONObject prepared, JSONObject referrals, JSONObject specify)
            throws JSONException {
        if (prepared.optInt("count") != 1 || !isEditableField(referrals, "check_box", REFERRALS)
                || !isEditableField(specify, "edit_text", REFERRAL_OTHER)) {
            return false;
        }
        JSONArray options = referrals.optJSONArray("options");
        JSONObject other = uniqueByKey(options, OTHER);
        if (other == null || !OTHER.equals(other.optString("openmrs_entity_id"))) {
            return false;
        }
        for (int i = 0; i < options.length(); i++) {
            JSONObject option = options.getJSONObject(i);
            if (StringUtils.isBlank(option.optString("key"))) {
                return false;
            }
        }
        JSONObject required = specify.optJSONObject("v_required");
        JSONObject relevance = specify.optJSONObject("relevance");
        JSONObject condition = relevance == null || relevance.length() != 1
                ? null : relevance.optJSONObject("step1:" + REFERRALS);
        JSONArray rules = condition == null ? null : condition.optJSONArray("ex-checkbox");
        JSONObject rule = rules == null || rules.length() != 1 ? null : rules.optJSONObject(0);
        JSONArray choices = rule == null ? null : rule.optJSONArray("or");
        return required != null && required.optBoolean("value")
                && choices != null && choices.length() == 1 && OTHER.equals(choices.optString(0));
    }

    public static JSONObject withSavedReferral(JSONObject prepared, List<Obs> observations, Set<String> detailAnswers)
            throws JSONException {
        JSONArray fields = prepared.getJSONObject("step1").getJSONArray("fields");
        JSONObject referrals = uniqueByKey(fields, REFERRALS);
        JSONObject specify = uniqueByKey(fields, REFERRAL_OTHER);
        if (!hasEditableReferralPair(prepared, referrals, specify)) {
            return prepared;
        }
        List<String> savedCodes = exactReferralValues(observations, REFERRALS);
        savedCodes.removeAll(ineligibleReferralCodes(referrals));
        boolean legacyPep = savedCodes.contains(LEGACY_PEP);
        if (legacyPep) {
            savedCodes.remove(LEGACY_PEP);
        }
        List<String> savedText = exactReferralValues(observations, REFERRAL_OTHER);
        boolean restoreText = !detailAnswers.contains(REFERRAL_OTHER) && !hasPreparedValue(specify)
                && savedText.size() == 1 && (savedCodes.isEmpty() || savedCodes.contains(OTHER));
        Set<String> checked = checkedOptions(referrals);
        boolean restoreChoice = !detailAnswers.contains(REFERRALS) && checked.isEmpty() && !hasPreparedValue(referrals)
                && !savedCodes.isEmpty() && mappedChecklistCodes(referrals).containsAll(savedCodes)
                && (!savedCodes.contains("none") || savedCodes.size() == 1)
                && (!savedCodes.contains(OTHER) || hasPreparedValue(specify) || restoreText);
        restoreText = restoreText && (checked.contains(OTHER) || (restoreChoice && savedCodes.contains(OTHER)));
        if (!restoreChoice && !restoreText && !legacyPep) {
            return prepared;
        }

        JSONObject copy = new JSONObject(prepared.toString());
        JSONArray copyFields = copy.getJSONObject("step1").getJSONArray("fields");
        JSONObject choice = uniqueByKey(copyFields, REFERRALS);
        if (legacyPep) {
            String note = "\n" + copy.getJSONObject("global").getString("prep_legacy_pep_referral");
            String label = choice.getString("label");
            if (!label.endsWith(note)) {
                choice.put("label", label + note);
            }
            if (savedCodes.isEmpty()) {
                // The exact saved PEP already answers this list. Stock-out reapplies its actual-referral rule.
                choice.remove("v_required");
            }
        }
        if (restoreChoice) {
            JSONArray options = choice.getJSONArray("options");
            for (int i = 0; i < options.length(); i++) {
                JSONObject option = options.getJSONObject(i);
                option.put("value", savedCodes.contains(option.getString("key")));
            }
            choice.put("value", new JSONArray(savedCodes));
        }
        if (restoreText) {
            uniqueByKey(copyFields, REFERRAL_OTHER).put("value", savedText.get(0));
        }
        return copy;
    }

    public static boolean hasLegacyPepReferral(List<Obs> observations) {
        return exactReferralValues(observations, REFERRALS).contains(LEGACY_PEP);
    }

    public static Set<String> hiddenReferralAnswers(JSONObject prepared, List<Obs> previous, List<Obs> submitted)
            throws JSONException {
        JSONObject referrals = uniqueByKey(prepared.getJSONObject("step1").getJSONArray("fields"), REFERRALS);
        List<String> savedCodes = exactReferralValues(previous, REFERRALS);
        Set<String> mappedCodes = mappedChecklistCodes(referrals);
        Set<String> checked = checkedOptions(referrals);
        if (savedCodes.contains(LEGACY_PEP)) {
            // Compare with the original editable answers, even when History reopened a staged edit.
            checked = new HashSet<>(savedCodes);
            checked.retainAll(mappedCodes);
        }
        if (!checked.equals(new HashSet<>(exactReferralValues(submitted, REFERRALS)))) {
            return Collections.emptySet();
        }

        // The provider left the referral selection alone. Blank output cannot clear a stored answer
        // the form did not show, and recognized choices cannot replace an unrendered legacy code.
        Set<String> retained = new HashSet<>();
        boolean filteredPreviousAnswer = !Collections.disjoint(
                storedChecklistCodes(previous, REFERRALS), ineligibleReferralCodes(referrals));
        if (!filteredPreviousAnswer && (checked.isEmpty() || savedCodes.isEmpty() || !mappedCodes.containsAll(savedCodes))
                && hasStoredAnswer(previous, REFERRALS)) {
            retained.add(REFERRALS);
        }
        if (!checked.contains(OTHER) && exactReferralValues(submitted, REFERRAL_OTHER).isEmpty()
                && hasStoredAnswer(previous, REFERRAL_OTHER)) {
            retained.add(REFERRAL_OTHER);
        }
        return retained;
    }

    private static Set<String> checkedOptions(JSONObject field) throws JSONException {
        Set<String> checked = new HashSet<>();
        JSONArray options = field == null ? null : field.optJSONArray("options");
        for (int i = 0; options != null && i < options.length(); i++) {
            JSONObject option = options.getJSONObject(i);
            if (option.optBoolean("value")) {
                checked.add(option.getString("key"));
            }
        }
        return checked;
    }

    private static Set<String> mappedChecklistCodes(JSONObject referrals) throws JSONException {
        Set<String> mapped = new HashSet<>();
        JSONArray options = referrals == null ? null : referrals.optJSONArray("options");
        for (int i = 0; options != null && i < options.length(); i++) {
            JSONObject option = options.getJSONObject(i);
            String code = option.optString("key");
            if (StringUtils.isNotBlank(code) && code.equals(option.optString("openmrs_entity_id"))) {
                mapped.add(code);
            }
        }
        return mapped;
    }

    private static List<String> exactReferralValues(List<Obs> observations, String key) {
        List<String> values = new ArrayList<>();
        boolean found = false;
        for (Obs obs : observations == null ? Collections.<Obs>emptyList() : observations) {
            if (obs == null || (!key.equals(obs.getFormSubmissionField()) && !key.equals(obs.getFieldCode()))) {
                continue;
            }
            // Native Form can return one observation per checkbox. Specify text has only one observation.
            if ((found && !REFERRALS.equals(key)) || obs.getValues() == null || !key.equals(obs.getFormSubmissionField())
                    || !key.equals(obs.getFieldCode())) {
                return Collections.emptyList();
            }
            found = true;
            for (Object value : obs.getValues()) {
                if (!(value instanceof String) || StringUtils.isBlank((String) value) || values.contains(value)) {
                    return Collections.emptyList();
                }
                values.add((String) value);
            }
        }
        return values;
    }

    private static boolean hasStoredAnswer(List<Obs> observations, String key) {
        return observations != null && observations.stream().anyMatch(obs -> obs != null
                && key.equals(obs.getFormSubmissionField())
                && (hasAnswer(obs.getValues()) || hasAnswer(obs.getHumanReadableValues())));
    }

    private static boolean hasAnswer(List<?> values) {
        return values != null && values.stream().anyMatch(value -> value != null && StringUtils.isNotBlank(value.toString()));
    }

    private static boolean isEditableField(JSONObject field, String type, String key) {
        return field != null && type.equals(field.optString("type")) && key.equals(field.optString("openmrs_entity_id"))
                && !field.optBoolean("read_only") && field.optBoolean("editable", true);
    }

    private static JSONObject uniqueByKey(JSONArray items, String key) {
        JSONObject match = null;
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) {
                return null;
            }
            if (key.equals(item.optString("key"))) {
                if (match != null) {
                    return null;
                }
                match = item;
            }
        }
        return match;
    }

    public static JSONObject withMarpSuggestions(JSONObject prepared, Map<String, List<VisitDetail>> condoms,
                                                 Map<String, List<VisitDetail>> referral) throws JSONException {
        return withMarpSuggestions(prepared, condoms, referral, Collections.emptyMap());
    }

    public static JSONObject withMarpSuggestions(JSONObject prepared, Map<String, List<VisitDetail>> condoms,
                                                 Map<String, List<VisitDetail>> referral,
                                                 Map<String, List<VisitDetail>> services) throws JSONException {
        if (condoms.isEmpty() && referral.isEmpty() && services.isEmpty()) {
            return prepared;
        }
        JSONObject copy = new JSONObject(prepared.toString());
        JSONObject step = copy.getJSONObject("step1");
        JSONArray fields = step.getJSONArray("fields");
        boolean condomsFilled = applySuggestion(fields, condoms, CONDOM_TYPES);
        boolean referralFilled = applySuggestion(fields, referral, REFERRALS);
        boolean servicesFilled = applySuggestion(fields, services, SERVICES);
        if (!condomsFilled && !referralFilled && !servicesFilled) {
            return prepared;
        }
        // The translator resolves the notice template before it becomes a field.
        JSONObject notice = copy.getJSONObject(PREFILL_NOTICE);
        copy.remove(PREFILL_NOTICE);
        JSONArray fieldsWithNotice = new JSONArray().put(notice);
        for (int i = 0; i < fields.length(); i++) {
            JSONObject field = fields.getJSONObject(i);
            if (!PREFILL_NOTICE.equals(field.optString("key"))) {
                fieldsWithNotice.put(field);
            }
        }
        step.put("fields", fieldsWithNotice);
        return copy;
    }

    private static boolean applySuggestion(JSONArray fields, Map<String, List<VisitDetail>> suggestion, String checkbox)
            throws JSONException {
        if (suggestion.isEmpty()) {
            return false;
        }
        List<VisitDetail> checked = suggestion.get(checkbox);
        if (checked != null) {
            JSONObject field = JsonFormUtils.getFieldJSONObject(fields, checkbox);
            JSONObject copy = new JSONObject(field.toString());
            JSONArray selected = KvpJsonFormUtils.getValue(copy, checked);
            // A projection can encode multiple selected options in one comma-delimited detail.
            if (selected.length() != KvpJsonFormUtils.getValue(checked.get(0)).split(",").length) {
                return false;
            }
            field.put("options", copy.getJSONArray("options")).put("value", selected);
        }
        for (Map.Entry<String, List<VisitDetail>> answer : suggestion.entrySet()) {
            if (!checkbox.equals(answer.getKey())) {
                JSONObject field = JsonFormUtils.getFieldJSONObject(fields, answer.getKey());
                field.put("value", KvpJsonFormUtils.getValue(answer.getValue().get(0)));
            }
        }
        return true;
    }

    static void markStiFieldsPrepared(JSONObject form, String formName, boolean includesSti) throws JSONException {
        // The shared builder can retain the initial asset after a preparation failure.
        form.put(STI_PREPARATION, new JSONObject().put(CARD, formName).put(INCLUDES_STI, includesSti));
    }

    public boolean matchesPreparedStiScope(JSONObject form) {
        JSONObject preparation = form.optJSONObject(STI_PREPARATION);
        return preparation != null && Boolean.valueOf(!usesCondomCompletion).equals(preparation.opt(INCLUDES_STI));
    }

    public static boolean hasPreparedStiFields(JSONObject form, String formName) throws JSONException {
        JSONObject preparation = form.optJSONObject(STI_PREPARATION);
        if (preparation == null || !formName.equals(preparation.optString(CARD))) {
            return false;
        }
        Set<String> stiFields = new HashSet<>();
        int steps = form.getInt("count");
        for (int step = 1; step <= steps; step++) {
            JSONArray fields = form.getJSONObject("step" + step).getJSONArray("fields");
            for (int i = 0; i < fields.length(); i++) {
                String key = fields.getJSONObject(i).getString("key");
                if (isStiField(key) && !stiFields.add(key)) {
                    return false;
                }
            }
        }
        Object includesSti = preparation.opt(INCLUDES_STI);
        return (Boolean.TRUE.equals(includesSti) && stiFields.size() == STI_FIELDS.size())
                || (Boolean.FALSE.equals(includesSti) && stiFields.isEmpty());
    }

    @Override
    public void onPayloadReceived(BaseKvpVisitAction baseKvpVisitAction) {
        //overridden
    }
}
