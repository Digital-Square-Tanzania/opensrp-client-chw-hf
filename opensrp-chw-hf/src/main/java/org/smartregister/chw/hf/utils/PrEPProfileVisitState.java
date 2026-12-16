package org.smartregister.chw.hf.utils;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.smartregister.chw.hf.sync.utils.PrEPProcessingReceipt;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitialScreeningReasons;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.repository.VisitRepository.PrEPVisitDay;
import org.smartregister.chw.kvp.repository.VisitRepository.PrEPVisitStatus;
import org.smartregister.chw.kvp.util.PrEPVisitsUtil;

import java.util.Date;
import java.util.Objects;
import java.util.Set;
import java.util.TimeZone;

/** The ordinary Facility PrEP profile's exact visit selection and available action. */
public final class PrEPProfileVisitState {
    public enum Action { PROVIDE, CONTINUE, OPEN_SUBMIT, PROCESS, PROCESSED_TODAY, NONE }

    public final Action action;
    public final Visit visit;
    public final boolean conductedToday;
    private final String clientId;
    private final LocalDate day;
    private final String zoneId;

    private PrEPProfileVisitState(Action action, Visit visit, boolean conductedToday, String clientId,
                                  LocalDate day, String zoneId) {
        this.action = action;
        this.visit = visit;
        this.conductedToday = conductedToday;
        this.clientId = clientId;
        this.day = day;
        this.zoneId = zoneId;
    }

    public static PrEPProfileVisitState read(VisitRepository repository, String clientId, Date now, TimeZone zone,
                                             boolean eligible) {
        LocalDate day = new LocalDate(now.getTime(), DateTimeZone.forTimeZone(zone));
        if (!eligible) {
            return new PrEPProfileVisitState(Action.NONE, null, false, clientId, day, zone.getID());
        }
        PrEPVisitDay today = repository.getPrEPVisitDay(clientId, now, zone);
        boolean conducted = today.isProcessed() && today.getStatus() != PrEPVisitStatus.DRAFT
                && PrEPProcessingReceipt.isComplete(repository.getReadableDatabase(), clientId, today);
        Set<String> pending = PrEPProcessingReceipt.unfinishedPrEPVisits(repository.getReadableDatabase(), clientId);

        // Earlier exact drafts, submissions and incomplete receipts must be dealt with before a fresh start.
        for (PrEPVisitDay earlier : repository.getEarlierPrEPVisitDays(clientId, now, zone)) {
            if (!earlier.isProcessed() || pending.contains(earlier.getFormSubmissionId())) {
                return resolve(repository, clientId, now, zone, day, earlier, pending, conducted);
            }
        }
        if (conducted) {
            return new PrEPProfileVisitState(Action.PROCESSED_TODAY, null, true, clientId, day, zone.getID());
        }
        if (today.getStatus() == PrEPVisitStatus.NO_VISIT) {
            return new PrEPProfileVisitState(Action.PROVIDE, null, false, clientId, day, zone.getID());
        }
        return resolve(repository, clientId, now, zone, day, today, pending, false);
    }

    private static PrEPProfileVisitState resolve(VisitRepository repository, String clientId, Date now,
                                                TimeZone zone, LocalDate day, PrEPVisitDay selection,
                                                Set<String> pending, boolean conducted) {
        String visitId = selection.getVisitId();
        String submissionId = selection.getFormSubmissionId();
        Visit visit = null;
        Action action = Action.NONE;
        if (StringUtils.isNotBlank(visitId)) {
            PrEPVisitStatus status = selection.getStatus();
            if (status == PrEPVisitStatus.DRAFT || status == PrEPVisitStatus.RETAINED_UNPROCESSED) {
                visit = repository.getPrEPDraft(clientId, visitId, submissionId, now, zone);
                if (visit != null) {
                    action = PrEPInitialScreeningReasons.completedPositiveScreening(visit)
                            || PrEPVisitsUtil.isPrEPDraftComplete(visit, repository) ? Action.OPEN_SUBMIT : Action.CONTINUE;
                }
            } else if (StringUtils.isNotBlank(submissionId)) {
                visit = repository.getPrEPVisit(clientId, visitId, submissionId);
                if (visit != null && (visit.getProcessed() ? pending.contains(submissionId)
                        : repository.canProcessPrEPVisit(visit)
                                && (PrEPInitialScreeningReasons.completedPositiveScreening(visit)
                                || PrEPVisitsUtil.Complete.equals(PrEPVisitsUtil.getPrEPVisitStatus(visit, repository))))) {
                    action = Action.PROCESS;
                }
            }
        }
        return new PrEPProfileVisitState(action, visit, conducted, clientId, day, zone.getID());
    }

    public boolean sameAction(PrEPProfileVisitState current) {
        return action == current.action && clientId.equals(current.clientId) && day.equals(current.day)
                && zoneId.equals(current.zoneId) && (visit == null ? current.visit == null
                : current.visit != null && visit.getVisitId().equals(current.visit.getVisitId())
                        && Objects.equals(visit.getFormSubmissionId(), current.visit.getFormSubmissionId()));
    }
}
