package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.smartregister.chw.hf.utils.MarpHts;
import org.smartregister.chw.hf.utils.MarpVisitStatus;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class PrEPScreeningHtsSource {
    static final String TESTED_NO = "tested_no";
    static final String INCOMPLETE = "incomplete";
    static final String CONFLICT = "conflict";
    private static final String TESTED = "tested_hiv";
    private static final String RESULT = "hiv_status";
    private static final String SERVICE_DAY = "kvp_visit_date";
    private static final String TEST_DATE = MarpHts.TEST_DATE;
    private static final Gson GSON = new Gson();

    private PrEPScreeningHtsSource() {
    }

    static final class Evidence {
        final String outcome;
        final Visit source;

        Evidence(String outcome, Visit source) {
            this.outcome = outcome;
            this.source = source;
        }
    }

    static Evidence read(VisitRepository repository, String clientId, Calendar serviceDay) {
        SimpleDateFormat format = new SimpleDateFormat("dd-MM-yyyy", Locale.ROOT);
        format.setTimeZone(serviceDay.getTimeZone());
        String date = format.format(serviceDay.getTime());
        Set<String> outcomes = new HashSet<>();
        int sources = 0;
        Visit exact = null;
        boolean incomplete = false;
        for (Visit row : repository.getVisits(clientId, KVP_BIO_MEDICAL_SERVICE_VISIT)) {
            if (!clientId.equals(row.getBaseEntityId()) || !KVP_BIO_MEDICAL_SERVICE_VISIT.equals(row.getVisitType())
                    || !MarpVisitStatus.isOnDate(row.getDate(), serviceDay)
                    || StringUtils.isAnyBlank(row.getVisitId(), row.getFormSubmissionId())) {
                continue;
            }
            Visit source = repository.getVisitByVisitId(row.getVisitId());
            if (source == null || !clientId.equals(source.getBaseEntityId())
                    || !KVP_BIO_MEDICAL_SERVICE_VISIT.equals(source.getVisitType())
                    || !row.getFormSubmissionId().equals(source.getFormSubmissionId())
                    || !row.getDate().equals(source.getDate())) {
                continue;
            }
            String outcome = readSource(source, date);
            if (!outcome.isEmpty()) {
                sources++;
                exact = source;
                incomplete |= INCOMPLETE.equals(outcome);
                if (!INCOMPLETE.equals(outcome)) {
                    outcomes.add(outcome);
                }
            }
        }
        if (outcomes.size() > 1) {
            return new Evidence(CONFLICT, null);
        }
        if (incomplete) {
            return new Evidence(INCOMPLETE, null);
        }
        // As with the ordinary prefill, require one authoritative record before suggesting an answer.
        return sources == 1 ? new Evidence(outcomes.iterator().next(), exact) : new Evidence("", null);
    }

    static Evidence readCompleted(Visit source, Calendar serviceDay) {
        String outcome = readSource(source, formattedDay(serviceDay));
        return new Evidence(outcome, outcome.isEmpty() ? null : source);
    }

    private static String formattedDay(Calendar serviceDay) {
        SimpleDateFormat format = new SimpleDateFormat("dd-MM-yyyy", Locale.ROOT);
        format.setTimeZone(serviceDay.getTimeZone());
        return format.format(serviceDay.getTime());
    }

    static String documentedDate(Visit source, Calendar serviceDay) {
        String serviceDate = formattedDay(serviceDay);
        Event saved = exactEvent(source, source.getJson(), serviceDate);
        Event pending = Boolean.TRUE.equals(source.getProcessed())
                ? saved : exactEvent(source, source.getPreProcessedJson(), serviceDate);
        String recorded = answer(saved, TEST_DATE);
        LocalDate date = PrEPScreeningHivHistory.parseFormDate(recorded);
        if (date == null || !serviceDate.equals(recorded) || !recorded.equals(answer(pending, TEST_DATE))) {
            return "";
        }
        List<VisitDetail> details = KvpLibrary.getInstance().visitDetailsRepository()
                .getPrEPVisitDetails(source.getVisitId());
        return matchesDetail(details, source, TEST_DATE, recorded, date.toString()) ? recorded : "";
    }

    private static String readSource(Visit source, String date) {
        Event event = exactEvent(source, source.getJson(), date);
        boolean processed = Boolean.TRUE.equals(source.getProcessed());
        Event pending = processed ? event : exactEvent(source, source.getPreProcessedJson(), date);
        if (event == null || pending == null
                || (processed && StringUtils.isNotBlank(source.getPreProcessedJson()))) {
            return "";
        }
        String tested = answer(event, TESTED);
        String result = answer(event, RESULT);
        String pendingTested = answer(pending, TESTED);
        String pendingResult = answer(pending, RESULT);
        List<VisitDetail> details = KvpLibrary.getInstance().visitDetailsRepository()
                .getPrEPVisitDetails(source.getVisitId());
        if (!hasHtsObservation(event) && !hasHtsObservation(pending)
                && details.stream().noneMatch(detail -> isHtsKey(detail.getVisitKey()))) {
            return ""; // A Biomedical visit can contain other cards without an HTS answer.
        }
        if (tested == null || result == null || !tested.equals(pendingTested) || !result.equals(pendingResult)
                || !matchesDetail(details, source, TESTED, tested) || !matchesDetail(details, source, RESULT, result)) {
            return INCOMPLETE;
        }
        if ("no".equals(tested) && result.isEmpty()) {
            return TESTED_NO;
        }
        if ("yes".equals(tested)) {
            switch (result) {
                case "negative":
                case "positive":
                case "inconclusive":
                case "refused_results":
                case "known_positive":
                    return result;
                default:
                    break;
            }
        }
        return INCOMPLETE;
    }

    private static Event exactEvent(Visit source, String json, String date) {
        Event event = decode(json, Event.class);
        return event != null && source.getBaseEntityId().equals(event.getBaseEntityId())
                && source.getVisitType().equals(event.getEventType())
                && source.getFormSubmissionId().equals(event.getFormSubmissionId())
                && date.equals(answer(event, SERVICE_DAY)) ? event : null;
    }

    private static boolean hasHtsObservation(Event event) {
        return event.getObs().stream().anyMatch(obs -> obs != null
                && (isHtsKey(obs.getFormSubmissionField()) || isHtsKey(obs.getFieldCode())));
    }

    private static boolean isHtsKey(String key) {
        return TESTED.equals(key) || RESULT.equals(key) || TEST_DATE.equals(key)
                || "previous_hiv_testing_method".equals(key)
                || "other_previous_hiv_testing_method".equals(key) || "testing_site".equals(key)
                || "kits_distributed".equals(key) || MarpHts.CTC_SERVICES.equals(key) || MarpHts.CTC_NUMBER.equals(key);
    }

    /** An empty value is absent. A null value denotes conflicting or malformed observations. */
    static String answer(Event event, String key) {
        if (event == null || event.getObs() == null) {
            return null;
        }
        Obs match = null;
        for (Obs obs : event.getObs()) {
            if (matchesKey(obs, key)) {
                if (match != null) {
                    return null;
                }
                match = obs;
            }
        }
        return match == null ? "" : code(match, key);
    }

    private static boolean matchesKey(Obs obs, String key) {
        return obs != null && (key.equals(obs.getFormSubmissionField()) || key.equals(obs.getFieldCode()));
    }

    private static boolean matchesDetail(List<VisitDetail> details, Visit source, String key, String value) {
        return matchesDetail(details, source, key, value, value);
    }

    private static boolean matchesDetail(List<VisitDetail> details, Visit source, String key, String value,
                                         String normalizedValue) {
        VisitDetail match = null;
        for (VisitDetail detail : details) {
            if (key.equals(detail.getVisitKey())) {
                if (match != null) {
                    return false;
                }
                match = detail;
            }
        }
        if (match == null) {
            return value.isEmpty();
        }
        return source.getVisitId().equals(match.getVisitId())
                && (match.getBaseEntityId() == null || source.getBaseEntityId().equals(match.getBaseEntityId()))
                && normalizedValue.equals(StringUtils.defaultString(match.getDetails()))
                && value.equals(code(decode(match.getJsonDetails(), Obs.class), key));
    }

    private static String code(Obs obs, String key) {
        if (obs == null || !key.equals(obs.getFormSubmissionField()) || !key.equals(obs.getFieldCode())) {
            return null;
        }
        List<?> values = obs.getValues();
        if (values == null || values.isEmpty()) {
            return "";
        }
        return values.size() == 1 && values.get(0) instanceof String ? (String) values.get(0) : null;
    }

    private static <T> T decode(String json, Class<T> type) {
        try {
            return GSON.fromJson(json, type);
        } catch (JsonParseException malformed) {
            return null;
        }
    }
}
