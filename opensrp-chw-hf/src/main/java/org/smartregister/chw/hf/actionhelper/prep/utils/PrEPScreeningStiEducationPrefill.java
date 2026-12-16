package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningStiPrefill.addReviewNotice;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningStiPrefill.hasSavedScreening;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningStiPrefill.unansweredRadio;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.PrEP_FOLLOWUP_FORMS.SCREENING;

import android.content.Context;

import com.google.gson.Gson;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesActionHelper;
import org.smartregister.chw.hf.utils.MarpVisitStatus;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public final class PrEPScreeningStiEducationPrefill {
    private static final Gson GSON = new Gson();
    private static final String TOPICS = "health_education_provided";
    private static final String VISIT_DATE = "kvp_visit_date";
    private static final String STI = "sti";
    private static final String NONE = "none";
    private static final String DESTINATION = "health_edu_sti_provided";
    private static final List<String> TOPIC_CODES = Arrays.asList(STI, "hbv_hcv", "tb", "gbv", "prep", "pep",
            "vmmc", "cacx", "drug_disorder", "hiv_aids", "other", NONE);

    private PrEPScreeningStiEducationPrefill() {
    }

    public static JSONObject withSuggestion(JSONObject prepared, Visit selected, Event saved, String clientId,
                                            Calendar serviceDay, VisitRepository repository, Context context)
            throws JSONException {
        if (!"PrEP Screening".equals(prepared.optString("encounter_type"))
                || !PrEPOtherServicesActionHelper.hasPreparedStiFields(prepared, SCREENING)
                || (selected != null && hasSavedScreening(prepared, selected, saved))) {
            return prepared;
        }

        JSONObject copy = new JSONObject(prepared.toString());
        JSONArray fields = copy.getJSONObject("step1").getJSONArray("fields");
        JSONObject education = unansweredRadio(fields, DESTINATION, "yes");
        if (education == null || education.optBoolean("read_only")
                || unansweredRadio(fields, DESTINATION, "no") == null) {
            return prepared;
        }

        Set<Object> topics = submittedTopics(repository, clientId, serviceDay);
        if (topics.isEmpty() || !addReviewNotice(copy, context)) {
            return prepared;
        }
        education.put("value", topics.contains(STI) ? "yes" : "no");
        return copy;
    }

    private static Set<Object> submittedTopics(VisitRepository repository, String clientId, Calendar serviceDay) {
        Visit source = findSubmittedBehavioralVisit(repository, clientId, serviceDay);
        if (source == null) {
            return Collections.emptySet();
        }

        // The service date observation avoids interpreting a serialized local timestamp as UTC.
        SimpleDateFormat format = new SimpleDateFormat("dd-MM-yyyy", Locale.ROOT);
        format.setTimeZone(serviceDay.getTimeZone());
        String date = format.format(source.getDate());
        Set<Object> topics = eventTopics(source, source.getJson(), date);
        if (topics.isEmpty()) {
            return topics;
        }
        String pending = source.getPreProcessedJson();
        boolean submitted = Boolean.TRUE.equals(source.getProcessed())
                ? StringUtils.isBlank(pending)
                : Boolean.FALSE.equals(source.getProcessed()) && topics.equals(eventTopics(source, pending, date));
        return submitted && matchesDetails(source, topics) ? topics : Collections.emptySet();
    }

    private static Visit findSubmittedBehavioralVisit(VisitRepository repository, String clientId, Calendar serviceDay) {
        Visit candidate = null;
        for (Visit row : repository.getVisits(clientId, KVP_BEHAVIORAL_SERVICE_VISIT)) {
            if (row == null) {
                return null;
            }
            if (clientId.equals(row.getBaseEntityId()) && KVP_BEHAVIORAL_SERVICE_VISIT.equals(row.getVisitType())
                    && MarpVisitStatus.isOnDate(row.getDate(), serviceDay) && !MarpVisitStatus.isDraft(row)) {
                if (candidate != null) {
                    return null;
                }
                candidate = row;
            }
        }
        if (candidate == null || StringUtils.isBlank(candidate.getVisitId())
                || StringUtils.isBlank(candidate.getFormSubmissionId())) {
            return null;
        }
        Visit source = repository.getVisitByVisitId(candidate.getVisitId());
        if (source == null || !clientId.equals(source.getBaseEntityId())
                || !KVP_BEHAVIORAL_SERVICE_VISIT.equals(source.getVisitType())
                || !candidate.getVisitId().equals(source.getVisitId())
                || !candidate.getFormSubmissionId().equals(source.getFormSubmissionId())
                || !Objects.equals(candidate.getDate(), source.getDate())) {
            return null;
        }
        return source;
    }

    private static Set<Object> eventTopics(Visit source, String json, String date) {
        Event event = GSON.fromJson(json, Event.class);
        if (event == null || !source.getBaseEntityId().equals(event.getBaseEntityId())
                || !source.getVisitType().equals(event.getEventType())
                || !source.getFormSubmissionId().equals(event.getFormSubmissionId()) || event.getObs() == null
                || !Collections.singletonList(date).equals(codedValues(singleObservation(event.getObs(), VISIT_DATE),
                        VISIT_DATE))) {
            return Collections.emptySet();
        }

        List<Object> values = codedValues(singleObservation(event.getObs(), TOPICS), TOPICS);
        Set<Object> topics = new HashSet<>(values);
        if (topics.size() != values.size() || !TOPIC_CODES.containsAll(topics)
                || (topics.contains(NONE) && topics.size() != 1)) {
            return Collections.emptySet();
        }
        return topics;
    }

    private static boolean matchesDetails(Visit source, Set<Object> topics) {
        VisitDetail match = null;
        for (VisitDetail detail : KvpLibrary.getInstance().visitDetailsRepository().getPrEPVisitDetails(source.getVisitId())) {
            if (TOPICS.equals(detail.getVisitKey())) {
                if (match != null) {
                    return false;
                }
                match = detail;
            }
        }
        if (match == null || !source.getVisitId().equals(match.getVisitId())
                || (match.getBaseEntityId() != null && !source.getBaseEntityId().equals(match.getBaseEntityId()))) {
            return false;
        }
        List<Object> values = codedValues(GSON.fromJson(match.getJsonDetails(), Obs.class), TOPICS);
        return values.size() == topics.size() && topics.equals(new HashSet<>(values))
                && NCUtil.getDetailsValue(match, values.toString()).equals(match.getDetails());
    }

    private static Obs singleObservation(List<Obs> observations, String key) {
        Obs match = null;
        for (Obs observation : observations) {
            if (observation == null) {
                return null;
            }
            if (key.equals(observation.getFormSubmissionField()) || key.equals(observation.getFieldCode())) {
                if (match != null) {
                    return null;
                }
                match = observation;
            }
        }
        return match;
    }

    private static List<Object> codedValues(Obs observation, String key) {
        if (observation == null || !key.equals(observation.getFormSubmissionField())
                || !key.equals(observation.getFieldCode()) || observation.getValues() == null) {
            return Collections.emptyList();
        }
        return observation.getValues();
    }
}
