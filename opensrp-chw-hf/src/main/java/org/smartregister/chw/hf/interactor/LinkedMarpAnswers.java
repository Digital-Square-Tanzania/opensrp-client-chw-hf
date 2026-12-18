package org.smartregister.chw.hf.interactor;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.utils.MarpPregnancyStatus;
import org.smartregister.chw.hf.utils.MarpPrepRegistrationReadback;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import org.smartregister.chw.kvp.util.Constants.PrEP_FOLLOWUP_FORMS;
import java.util.Set;

import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPCarriedAnswers.answer;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPCarriedAnswers.detail;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

/** Refresh only the client/day selected through the MARP profile. Do not infer links on legacy edits. */
public final class LinkedMarpAnswers {
    public static final String LOCK = "marp_locked";
    private static final String BASELINE = "linkedMarpOriginal_";
    private static final String NOTICE = "marp_prefill_prompt";
    private final JSONObject form;
    private final JSONArray fields;
    private final Event saved;
    private final Context context;
    private boolean filled;

    LinkedMarpAnswers(JSONObject form, Event saved, Context context) throws JSONException {
        this.form = form;
        this.fields = form.getJSONObject("step1").getJSONArray("fields");
        this.saved = saved;
        this.context = context;
    }

    /** Resolve corrections for linked fields without rewriting signed events or shared form definitions. */
    public static Map<String, List<String>> history(VisitRepository visits, Event saved,
                                                    Map<String, JSONArray> forms, Context context) {
        String day = detail(saved, MarpPrEPLink.DAY);
        if (day.isEmpty()) return Collections.emptyMap();
        Map<String, List<String>> changes = new HashMap<>();
        try {
            for (String name : Arrays.asList(PrEP_FOLLOWUP_FORMS.VISIT_TYPE, PrEP_FOLLOWUP_FORMS.SCREENING,
                    PrEP_FOLLOWUP_FORMS.OTHER_SERVICES)) {
                JSONArray source = forms.get(name);
                if (source == null) continue;
                JSONArray copy = new JSONArray();
                boolean carried = false;
                for (int n = 0; n < source.length(); n++) {
                    JSONObject field = source.getJSONObject(n);
                    String key = field.optString("key");
                    boolean tracked = saved.getDetails().containsKey(BASELINE + key);
                    carried |= tracked;
                    if (tracked || "visit_type".equals(key) || "prep_hiv_testing".equals(key)
                            || "prep_hiv_actual_test_date".equals(key)) {
                        copy.put(new JSONObject(field.toString()));
                    }
                }
                if (!carried) continue;
                JSONObject form = new JSONObject().put("global", new JSONObject())
                        .put("step1", new JSONObject().put("fields", copy));
                new LinkedMarpAnswers(form, saved, context).apply(visits, saved.getBaseEntityId(), day);
                for (int n = 0; n < copy.length(); n++) {
                    JSONObject field = copy.getJSONObject(n);
                    String key = field.optString("key");
                    if (!field.has(BASELINE) || !saved.getDetails().containsKey(BASELINE + key)) continue;
                    String value = field.getString(BASELINE);
                    if (value.equals(detail(saved, BASELINE + key))) continue;
                    changes.put(key, value.isEmpty() ? Collections.emptyList()
                            : "check_box".equals(field.optString("type")) ? Arrays.asList(value.split(","))
                            : Collections.singletonList(value));
                }
            }
            return changes;
        } catch (RuntimeException | JSONException unavailable) {
            timber.log.Timber.w("Unable to verify MARP corrections, using saved PrEP answers");
            return Collections.emptyMap();
        }
    }

    void apply(VisitRepository visits, String client, String sourceDay) throws JSONException {
        Calendar day = MarpPrEPLink.calendar(LocalDate.parse(sourceDay));
        Visit source = PrEPOtherServicesCodedReferralPrefill.latestCompletedBiomedical(
                type -> visits.getVisits(client, type), client, day);
        Event bio = MarpPepVisitInteractor.readEvent(source);
        if (bio == null) throw new JSONException("Linked MARP visit unavailable");
        String status = MarpPrepRegistrationReadback.linkedStatus(visits, client, day, bio);
        if (field("visit_type") != null) {
            visitType(bio, status);
        } else {
            List<Visit> visitsForEducation = visits.getVisits(client, KVP_BEHAVIORAL_SERVICE_VISIT);
            Event education = MarpPepVisitInteractor.readEvent(PrEPOtherServicesCodedReferralPrefill
                    .latestSubmittedCard(visitsForEducation, client, KVP_BEHAVIORAL_SERVICE_VISIT, day));
            if (field("prep_hiv_testing") != null) {
                screening(bio, education, status);
            } else {
                Event services = MarpPepVisitInteractor.readEvent(PrEPOtherServicesCodedReferralPrefill
                        .latestCompletedSource(type -> visits.getVisits(client, type), client, day));
                otherServices(bio, services, PrEPOtherServicesIecPrefill.project(visitsForEducation, client, day));
            }
        }
        if (filled) notice(form, context);
    }

    void visitType(Event bio, String status) throws JSONException {
        put("visit_type", "new_client".equals(answer(bio, "client_status")) ? "new_client" : "", true);
        put(MarpPregnancyStatus.FIELD, status, true);
        String site = answer(bio, "testing_site");
        put("place", "community".equals(site) ? "community_outreach" : site, false);
    }

    void screening(Event bio, Event education, String status) throws JSONException {
        if (MarpPregnancyStatus.isAnswer(status)) {
            int label = MarpPregnancyStatus.PREGNANT.equals(status) ? R.string.marp_pregnant_answer
                    : MarpPregnancyStatus.BREASTFEEDING.equals(status) ? R.string.marp_nursing_answer
                    : R.string.marp_neither_answer;
            prepend(form, new JSONObject().put("key", "linked_maternity").put("type", "label")
                    .put("text_color", "#666666").put("text", context.getString(R.string.marp_maternity)
                            + ": " + context.getString(label)));
            filled = true;
        }
        String result = answer(bio, "hiv_status");
        boolean tested = "yes".equals(answer(bio, "tested_hiv"));
        boolean refused = "refused_results".equals(result);
        boolean received = tested && Arrays.asList("positive", "negative", "inconclusive").contains(result);
        if (received || refused) {
            if ("optional".equals(form.getJSONObject("global").optString("prep_hiv_follow_up_timing"))) {
                put("prep_hiv_test_done_today", "yes", true);
            }
            put("prep_hiv_testing", refused ? "refused_results" : "tested_received_results", true);
            put("prep_hiv_result", refused ? "" : "inconclusive".equals(result) ? "indeterminate" : result, true);
            if (received) {
                JSONObject global = form.getJSONObject("global");
                if (global.optBoolean("prep_hiv_marp_suggestion") || global.optBoolean("prep_hiv_saved_source")) {
                    global.put("prep_hiv_marp_suggested_result",
                            "inconclusive".equals(result) ? "indeterminate" : result);
                    put("prep_hiv_result_source", "marp", true);
                }
                // A MARP service day is not evidence of the actual HIV test date.
                String date = answer(bio, "hiv_test_date");
                if (!date.isEmpty() && (!global.optBoolean("prep_hiv_marp_suggestion")
                        || date.equals(field("prep_hiv_actual_test_date").optString("value")))) {
                    put("prep_hiv_actual_test_date", date, true);
                    put("prep_hiv_test_date", date, true);
                }
            }
        }
        if ("no".equals(answer(bio, "tested_hiv")) && result.isEmpty()) {
            if ("optional".equals(form.getJSONObject("global").optString("prep_hiv_follow_up_timing"))) {
                put("prep_hiv_test_done_today", "no", true);
            } else {
                put("prep_hiv_testing", "not_tested", true);
            }
        }
        for (String virus : Arrays.asList("b", "c")) {
            String src = "hep_" + virus;
            String dst = "h" + virus + "v";
            // Pending specimen resolution and an already verified laboratory result take precedence.
            if (form.getJSONObject("global").optBoolean("pending_" + dst)) continue;
            String test = answer(bio, src + "_testing");
            String returned = "yes".equals(test) ? answer(bio, src + "_result_given") : "";
            String hepatitisResult = "yes".equals(returned) ? answer(bio, src + "_result") : "";
            if ("yes".equals(test) && field(dst + "_result_given") != null && field(dst + "_results") != null
                    && "yes".equals(field(dst + "_result_given").optString("value"))
                    && !"yes".equals(returned) && !field(dst + "_results").optString("value").isEmpty()) {
                returned = "yes";
                hepatitisResult = field(dst + "_results").optString("value");
            }
            if (!test.isEmpty()) form.getJSONObject("global").put("should_record_" + dst + "_tests", true);
            put("tested_" + dst, test, true);
            put(dst + "_result_given", returned, true);
            put(dst + "_results", hepatitisResult, true);
        }
        Set<String> topics = codes(education, "health_education_provided");
        put("health_edu_sti_provided", topics.isEmpty() ? "" : topics.contains("sti") ? "yes" : "no", false);
        String sti = answer(bio, "sti_screening");
        put("sti_rti_screening", "screening_not_conducted".equals(sti) ? "not_screened" : sti, false);
        put("sti_rti_treatment", "positive".equals(sti) ? answer(bio, "treatment_provided") : "", true);
    }

    void otherServices(Event bio, Event services, PrEPOtherServicesIecPrefill.Result iec) throws JSONException {
        String given = answer(bio, "condoms_given");
        put("condoms_given", given, true);
        Set<String> types = "yes".equals(given) ? codes(bio, "type_of_issued_condoms") : Collections.emptySet();
        put("type_of_issued_condoms", String.join(",", types), true);
        for (String type : Arrays.asList("male_condoms", "female_condoms")) {
            String key = "number_of_" + type + "_issued";
            put(key, types.contains(type) ? answer(bio, key) : "", true);
        }
        put("prep_iec_communication_channels", String.join(",", iec.getChannelCodes()), false);
        put("prep_iec_communication_channel_other", String.join("\n", iec.getOtherTextByTopic().values()), false);
        project(services, false, false);
        project(services, true, !"positive".equals(answer(bio, "hiv_status"))
                && !"known_positive".equals(answer(bio, "hiv_status")));
    }

    private void project(Event source, boolean referrals, boolean allowPep) throws JSONException {
        String key = referrals ? "services_and_referral" : "services";
        JSONObject field = field(key);
        if (field == null) return;
        Set<String> values = codes(source, referrals ? "other_services_referrals_provided" : "other_services_provided");
        Set<String> mapped = new LinkedHashSet<>();
        List<String> names = new ArrayList<>();
        String vaccine = "";
        for (String value : values) {
            switch (value) {
                case "vmmc": names.add(context.getString(R.string.marp_vmmc)); break;
                case "fp": names.add(context.getString(R.string.marp_fp)); break;
                case "hvbc": names.add(context.getString(R.string.marp_hep)); break;
                case "cecap": names.add(context.getString(R.string.marp_cecap)); break;
                case "mat": names.add(context.getString(R.string.marp_mat)); break;
                case "legal_services": names.add(context.getString(R.string.marp_legal)); break;
                case "iga": names.add(context.getString(R.string.marp_iga)); break;
                case "other": names.add(answer(source, "others_services_provided")); break;
                case "covid_vaccine":
                case "covid_vaccination":
                    mapped.add(referrals ? "vaccination" : "vaccine");
                    vaccine = context.getString(R.string.marp_vaccine);
                    break;
                case "pep":
                    if (allowPep) {
                        JSONArray options = field.getJSONArray("options");
                        if (getFieldJSONObject(options, "pep") == null) {
                            options.put(new JSONObject().put("key", "pep").put("openmrs_entity", "concept")
                                    .put("openmrs_entity_id", "pep").put("openmrs_entity_parent", "")
                                    .put("text", context.getString(R.string.marp_pep_services)));
                        }
                        mapped.add(value);
                    }
                    break;
                default: mapped.add(value);
            }
        }
        if (!names.isEmpty()) mapped.add("other");
        if (mapped.size() > 1) mapped.remove("none");
        put(key, String.join(",", mapped), false);
        put(referrals ? "services_and_referral_other" : "services_and_referrals", String.join(", ", names), false);
        put(referrals ? "vaccination" : "services_and_referrals_vaccine", vaccine, false);
    }

    private JSONObject field(String key) {
        return getFieldJSONObject(fields, key);
    }

    static Set<String> codes(Event event, String key) {
        Set<String> result = new LinkedHashSet<>();
        if (event == null || event.getObs() == null) return result;
        for (Obs obs : event.getObs()) {
            if (key.equals(obs.getFormSubmissionField()) && obs.getValues() != null) {
                for (Object value : obs.getValues()) {
                    if (value instanceof String) Collections.addAll(result, ((String) value).split(","));
                }
            }
        }
        result.remove("");
        return result;
    }

    private void put(String key, String value, boolean locked) throws JSONException {
        JSONObject field = field(key);
        if (field == null) return;
        String previous = detail(saved, BASELINE + key);
        boolean multiple = "check_box".equals(field.optString("type"));
        String recorded = multiple ? String.join(",", codes(saved, key)) : answer(saved, key);
        if (!locked && !recorded.equals(previous)) return;
        if (value.isEmpty() && previous.isEmpty()) return;
        if (multiple) {
            List<String> requested = Arrays.asList(value.split(","));
            JSONArray options = field.getJSONArray("options");
            List<String> selected = new ArrayList<>();
            for (int index = 0; index < options.length(); index++) {
                JSONObject option = options.getJSONObject(index);
                boolean include = requested.contains(option.getString("key")) && !option.optBoolean("is_hidden");
                option.put("value", include);
                if (include) selected.add(option.getString("key"));
            }
            field.put("value", new JSONArray(selected));
            value = String.join(",", selected);
        } else {
            field.put("value", value);
        }
        field.put(LOCK, locked && !value.isEmpty());
        field.put(BASELINE, value);
        filled |= !value.isEmpty();
    }

    static void retain(Event target, JSONObject prepared) throws JSONException {
        JSONArray fields = prepared.getJSONObject("step1").getJSONArray("fields");
        for (int index = 0; index < fields.length(); index++) {
            JSONObject field = fields.getJSONObject(index);
            if (field.has(BASELINE)) target.addDetails(BASELINE + field.getString("key"), field.getString(BASELINE));
        }
    }

    public static void lock(View view) {
        if (view == null) return;
        if (view.isEnabled()) view.setEnabled(false);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) lock(group.getChildAt(i));
        } else if (view.getAlpha() != 0.65f) view.setAlpha(0.65f);
    }

    public static void notice(JSONObject form, Context context) throws JSONException {
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        for (int i = fields.length() - 1; i >= 0; i--) {
            String key = fields.getJSONObject(i).optString("key");
            if (NOTICE.equals(key) || "prep_condom_prefill_notice".equals(key)) fields.remove(i);
        }
        prepend(form, new JSONObject().put("key", NOTICE).put("type", "toaster_notes")
                .put("toaster_type", "info").put("text", context.getString(R.string.marp_link_notice)));
    }

    private static void prepend(JSONObject form, JSONObject field) throws JSONException {
        JSONObject step = form.getJSONObject("step1");
        JSONArray fields = step.getJSONArray("fields");
        JSONArray updated = new JSONArray().put(field);
        for (int index = 0; index < fields.length(); index++) updated.put(fields.getJSONObject(index));
        step.put("fields", updated);
    }
}
