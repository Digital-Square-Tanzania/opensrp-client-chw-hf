package org.smartregister.chw.hf.interactor;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_REGISTRATION;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import org.apache.commons.lang3.StringUtils;
import org.smartregister.chw.hf.actionhelper.kvp.MarpServiceEligibility;
import org.smartregister.chw.hf.dao.HfKvpDao;
import org.smartregister.chw.hf.utils.MarpEnrollmentDate;
import org.smartregister.chw.hf.utils.MarpHts;
import org.smartregister.chw.hf.utils.MarpPregnancyScreening;
import org.smartregister.chw.hf.utils.MarpPregnancyStatus;
import org.smartregister.chw.hf.utils.MarpVisitStatus;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.clientandeventmodel.Event;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.function.Supplier;

import timber.log.Timber;

final class MarpServiceEligibilityReadback {

    private static final String HIV_RESULT = "hiv_status";

    private MarpServiceEligibilityReadback() {
    }

    static MarpServiceEligibility read(VisitRepository repository, MemberObject member) {
        return read(repository, member, null);
    }

    static MarpServiceEligibility read(VisitRepository repository, MemberObject member, Date historyDate) {
        String clientId = member.getBaseEntityId();
        Calendar cutoff = Calendar.getInstance(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
        if (historyDate != null) {
            // Biomedical may be submitted after Behavioral on the same clinic day.
            cutoff.setTime(historyDate);
            cutoff.set(Calendar.HOUR_OF_DAY, 23);
            cutoff.set(Calendar.MINUTE, 59);
            cutoff.set(Calendar.SECOND, 59);
            cutoff.set(Calendar.MILLISECOND, 999);
        }
        List<Event> biomedical = new ArrayList<>();
        Set<String> localSubmissions = new HashSet<>();
        for (Visit visit : repository.getVisits(clientId, KVP_BIO_MEDICAL_SERVICE_VISIT)) {
            Event event = HfKvpDao.readSubmittedBiomedicalEvent(visit);
            if (event != null && visit.getDate() != null && StringUtils.isNotBlank(visit.getFormSubmissionId())
                    && visit.getFormSubmissionId().equals(event.getFormSubmissionId())) {
                // The visit row preserves the clinical instant when an event is corrected.
                event.setEventDate(visit.getDate());
                biomedical.add(event);
                localSubmissions.add(event.getFormSubmissionId());
            }
        }

        List<Event> screening = new ArrayList<>();
        // Synced events may not have a local visit row.
        List<Map<String, Object>> rows = HfKvpDao.readData(
                "SELECT json FROM event WHERE baseEntityId = ? AND eventType IN (?, ?)",
                new String[]{clientId, KVP_BIO_MEDICAL_SERVICE_VISIT, KVP_REGISTRATION});
        if (rows != null) {
            Gson gson = new Gson();
            for (Map<String, Object> row : rows) {
                try {
                    Event event = gson.fromJson((String) row.get("json"), Event.class);
                    if (event != null && !localSubmissions.contains(event.getFormSubmissionId())) {
                        (KVP_REGISTRATION.equals(event.getEventType()) ? screening : biomedical).add(event);
                    }
                } catch (JsonParseException e) {
                    Timber.w("Skipping unreadable MARP eligibility evidence");
                }
            }
        }
        // The current profile projection may include a result from a later visit.
        return resolve(member.getGender(), clientId, cutoff, biomedical, screening,
                () -> historyDate == null ? HfKvpDao.getHivStatus(clientId) : null);
    }

    static MarpServiceEligibility resolve(String sex, String clientId, Calendar today, List<Event> biomedical,
                                          List<Event> screening, Supplier<String> projectedHivResult) {
        List<Event> visits = orderedEvents(biomedical, clientId, KVP_BIO_MEDICAL_SERVICE_VISIT, today);
        String pregnancy = visits.stream()
                .filter(event -> MarpVisitStatus.isOnDate(event.getEventDate(), today))
                .map(event -> MarpEnrollmentDate.observation(event, MarpPregnancyStatus.FIELD))
                .filter(MarpPregnancyStatus::isAnswer)
                .findFirst().orElse(null);
        if (pregnancy == null) {
            pregnancy = orderedEvents(screening, clientId, KVP_REGISTRATION, today).stream()
                    .filter(event -> MarpVisitStatus.isOnDate(event.getEventDate(), today))
                    .map(event -> MarpEnrollmentDate.observation(event, MarpPregnancyScreening.PREGNANCY_FIELD))
                    .filter(answer -> "yes".equals(answer) || "no".equals(answer))
                    .findFirst().map(answer -> "yes".equals(answer) ? MarpPregnancyStatus.PREGNANT
                            : MarpPregnancyStatus.NEITHER).orElse(null);
        }

        String dominant = orderedEvents(screening, clientId, KVP_REGISTRATION, today).stream()
                .map(event -> MarpEnrollmentDate.observation(event, "client_group"))
                .filter(StringUtils::isNotBlank).findFirst().orElse(null);
        if (MarpPregnancyScreening.GROUP_CODE.equals(dominant)) {
            pregnancy = MarpPregnancyStatus.PREGNANT;
        }

        String hivResult = visits.stream()
                .map(event -> MarpEnrollmentDate.observation(event, HIV_RESULT))
                .filter(MarpServiceEligibilityReadback::isHivResult)
                .findFirst().orElseGet(projectedHivResult);
        return new MarpServiceEligibility(sex, pregnancy, hivResult);
    }

    private static List<Event> orderedEvents(List<Event> events, String clientId, String eventType, Calendar today) {
        Date now = today.getTime();
        List<Event> ordered = new ArrayList<>();
        for (Event event : events) {
            if (clientId.equals(event.getBaseEntityId()) && eventType.equals(event.getEventType())
                    && !Boolean.TRUE.equals(event.getVoided()) && event.getEventDate() != null
                    && !event.getEventDate().after(now)) {
                ordered.add(event);
            }
        }
        // For equally dated events, prefer the more recently created record.
        ordered.sort(Comparator.comparing(Event::getEventDate).reversed()
                .thenComparing(Event::getDateCreated, Comparator.nullsLast(Comparator.reverseOrder())));
        return ordered;
    }

    private static boolean isHivResult(String result) {
        return MarpHts.isPositiveResult(result) || "negative".equalsIgnoreCase(result)
                || "inconclusive".equalsIgnoreCase(result);
    }
}
