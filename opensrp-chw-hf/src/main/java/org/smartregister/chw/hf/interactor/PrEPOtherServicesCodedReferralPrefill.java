package org.smartregister.chw.hf.interactor;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT;

import android.content.Context;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.chw.hf.utils.MarpVisitStatus;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.LangUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.TimeZone;

final class PrEPOtherServicesCodedReferralPrefill {
    private static final String SOURCE_REFERRALS = "other_services_referrals_provided";
    private static final String DESTINATION_REFERRALS = "services_and_referral";
    private static final String DESTINATION_REFERRAL_OTHER = "services_and_referral_other";
    private static final String DESTINATION_VACCINATION = "vaccination";
    private static final String NONE = "none";
    private static final List<String> CODED_REFERRALS =
            Arrays.asList("psychosocial", "legal_service", "iga1", "sti", "rch");
    private static final Map<String, String> LOCALIZED_CAPTION_KEYS;

    static {
        // MARP form order after VMMC, independent of the order in the saved observation.
        Map<String, String> keys = new LinkedHashMap<>();
        keys.put("fp", "marp_other_services_family_planning");
        keys.put("hvbc", "marp_other_services_hepatitis");
        keys.put("cecap", "marp_other_services_cecap");
        keys.put("mat", "marp_other_services_mat");
        LOCALIZED_CAPTION_KEYS = Collections.unmodifiableMap(keys);
    }

    private PrEPOtherServicesCodedReferralPrefill() {
    }

    static Calendar currentReferralDay(Date now, Calendar serviceDay) {
        Calendar today = Calendar.getInstance(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
        today.setTime(now);
        // A carried PrEP draft must not get new referral suggestions from either day.
        return MarpVisitStatus.isOnDate(serviceDay.getTime(), today) ? today : null;
    }

    // Call with the prepared, unanswered referral field on an unsaved card after the completed-day check.
    // Referrals share one checkbox detail in the existing launch composer.
    static Map<String, List<VisitDetail>> withAdditionalReferrals(JSONObject prepared,
            Map<String, List<VisitDetail>> vmmc, List<Visit> visits, String clientId, Calendar serviceDay,
            Context context) {
        Visit source = findSubmittedVisit(visits, clientId, serviceDay);
        if (source == null) {
            return Collections.emptyMap();
        }
        Event event = MarpPepVisitInteractor.readEvent(source);
        if (event == null || !clientId.equals(event.getBaseEntityId())
                || !KVP_OTHER_SERVICE_VISIT.equals(event.getEventType())
                || !source.getFormSubmissionId().equals(event.getFormSubmissionId())) {
            return Collections.emptyMap();
        }

        List<Object> answers = exactReferralValues(event.getObs());
        if (answers.contains(NONE)) {
            return hasEditableOption(prepared, NONE)
                    ? Collections.singletonMap(DESTINATION_REFERRALS, detail(DESTINATION_REFERRALS, NONE))
                    : Collections.emptyMap();
        }
        List<String> codes = new ArrayList<>();
        for (String code : CODED_REFERRALS) {
            if (answers.contains(code) && hasEditableOption(prepared, code)) {
                codes.add(code);
            }
        }

        Map<String, List<VisitDetail>> suggestions = new LinkedHashMap<>();
        if (hasEditableOption(prepared, "other")) {
            List<String> captions = referralCaptions(answers, vmmc, context);
            if (!captions.isEmpty()) {
                suggestions.putAll(PrEPOtherServicesVmmcPrefill.otherReferral(StringUtils.join(captions, "\n")));
                codes.add(0, "other");
            }
        }
        if (Collections.frequency(answers, "covid_vaccination") == 1
                && hasEditableOption(prepared, DESTINATION_VACCINATION)
                && hasEditableVaccinationSpecify(prepared)) {
            codes.add(DESTINATION_VACCINATION);
            suggestions.put(DESTINATION_VACCINATION, detail(DESTINATION_VACCINATION,
                    captionBundle(context).getString("marp_other_services_covid_vaccination")));
        }
        if (!codes.isEmpty()) {
            suggestions.put(DESTINATION_REFERRALS, detail(DESTINATION_REFERRALS, StringUtils.join(codes, ",")));
        }
        return suggestions;
    }

    private static List<VisitDetail> detail(String field, String value) {
        VisitDetail detail = new VisitDetail();
        detail.setVisitKey(field);
        detail.setDetails(value);
        return Collections.singletonList(detail);
    }

    private static List<String> referralCaptions(List<Object> answers, Map<String, List<VisitDetail>> vmmc,
                                                  Context context) {
        List<String> captions = new ArrayList<>();
        List<VisitDetail> vmmcText = vmmc.get(DESTINATION_REFERRAL_OTHER);
        if (answers.contains("vmmc") && vmmcText != null) {
            captions.add(vmmcText.get(0).getDetails());
        }

        ResourceBundle bundle = null;
        for (Map.Entry<String, String> entry : LOCALIZED_CAPTION_KEYS.entrySet()) {
            // Stock Save writes one value per option. Ignore repeated values in malformed observations.
            if (Collections.frequency(answers, entry.getKey()) == 1) {
                if (bundle == null) {
                    bundle = captionBundle(context);
                }
                captions.add(bundle.getString(entry.getValue()));
            }
        }
        return captions;
    }

    private static ResourceBundle captionBundle(Context context) {
        // English lives in the root bundle. Request it directly to avoid the phone's locale fallback.
        Locale locale = "sw".equals(LangUtils.getLanguage(context)) ? new Locale("sw") : Locale.ROOT;
        return ResourceBundle.getBundle("kvp_other_services_and_referrals", locale);
    }

    private static boolean hasEditableVaccinationSpecify(JSONObject prepared) {
        JSONArray fields = prepared.optJSONObject("step1").optJSONArray("fields");
        JSONObject specify = null;
        for (int i = 0; i < fields.length(); i++) {
            JSONObject field = fields.optJSONObject(i);
            if (DESTINATION_VACCINATION.equals(field.optString("key"))) {
                if (specify != null) {
                    return false;
                }
                specify = field;
            }
        }
        if (specify == null || !"edit_text".equals(specify.optString("type"))
                || !DESTINATION_VACCINATION.equals(specify.optString("openmrs_entity_id"))
                || specify.optBoolean("read_only") || !specify.optBoolean("editable", true)
                || StringUtils.isNotBlank(specify.optString("value", ""))) {
            return false;
        }

        JSONObject required = specify.optJSONObject("v_required");
        JSONObject relevance = specify.optJSONObject("relevance");
        JSONObject condition = relevance == null || relevance.length() != 1
                ? null : relevance.optJSONObject("step1:" + DESTINATION_REFERRALS);
        JSONArray rules = condition == null ? null : condition.optJSONArray("ex-checkbox");
        JSONObject rule = rules == null || rules.length() != 1 ? null : rules.optJSONObject(0);
        JSONArray choices = rule == null ? null : rule.optJSONArray("or");
        return required != null && required.optBoolean("value")
                && choices != null && choices.length() == 1 && DESTINATION_VACCINATION.equals(choices.optString(0));
    }

    private static Visit findSubmittedVisit(List<Visit> visits, String clientId, Calendar serviceDay) {
        if (visits == null || StringUtils.isBlank(clientId) || serviceDay == null) {
            return null;
        }
        Visit source = null;
        for (Visit visit : visits) {
            if (visit == null) {
                return null;
            }
            if (clientId.equals(visit.getBaseEntityId()) && KVP_OTHER_SERVICE_VISIT.equals(visit.getVisitType())
                    && MarpVisitStatus.isOnDate(visit.getDate(), serviceDay) && !MarpVisitStatus.isDraft(visit)) {
                if (source != null) {
                    return null;
                }
                source = visit;
            }
        }
        return source != null && StringUtils.isNotBlank(source.getVisitId())
                && StringUtils.isNotBlank(source.getFormSubmissionId()) ? source : null;
    }

    private static List<Object> exactReferralValues(List<Obs> observations) {
        Obs referrals = null;
        for (Obs observation : observations == null ? Collections.<Obs>emptyList() : observations) {
            if (observation == null) {
                return Collections.emptyList();
            }
            boolean submissionFieldMatches = SOURCE_REFERRALS.equals(observation.getFormSubmissionField());
            boolean fieldCodeMatches = SOURCE_REFERRALS.equals(observation.getFieldCode());
            if (submissionFieldMatches || fieldCodeMatches) {
                if (!submissionFieldMatches || !fieldCodeMatches || referrals != null) {
                    return Collections.emptyList();
                }
                referrals = observation;
            }
        }
        return referrals == null || referrals.getValues() == null ? Collections.emptyList() : referrals.getValues();
    }

    private static boolean hasEditableOption(JSONObject prepared, String code) {
        JSONArray fields = prepared.optJSONObject("step1").optJSONArray("fields");
        for (int i = 0; i < fields.length(); i++) {
            JSONObject field = fields.optJSONObject(i);
            if (!DESTINATION_REFERRALS.equals(field.optString("key"))) {
                continue;
            }
            JSONArray options = field.optJSONArray("options");
            boolean matched = false;
            for (int j = 0; j < options.length(); j++) {
                JSONObject option = options.optJSONObject(j);
                if (!code.equals(option.optString("key"))) {
                    continue;
                }
                if (matched || !code.equals(option.optString("openmrs_entity_id"))
                        || option.optBoolean("read_only") || !option.optBoolean("editable", true)) {
                    return false;
                }
                matched = true;
            }
            return matched;
        }
        return false;
    }
}
