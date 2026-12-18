package org.smartregister.chw.hf.interactor;

import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPExternalHistory;
import org.smartregister.chw.hf.utils.MarpPrepRegistrationReadback;
import android.content.Context;

import org.joda.time.DateTimeUtils;
import org.joda.time.DateTimeZone;
import org.joda.time.Days;
import org.joda.time.LocalDate;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPCarriedAnswers;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningPriorSupply;
import org.smartregister.chw.hf.dao.PrEPSavedFollowUp;
import org.smartregister.chw.hf.utils.MarpVisitStatus;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.clientandeventmodel.Event;

import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

/** MARP allows one visit per client and clinic day. Submission IDs change on correction. */
public final class MarpPrEPLink {
    public static final String DAY = "kituoniMarpServiceDay";
    public enum State { OPEN, LOCKED, NEEDS_TEST, EXPIRED, SAVED }
    public final State state;
    public final LocalDate day;
    private final int remaining;
    private static final DateTimeZone ZONE = DateTimeZone.forID("Africa/Dar_es_Salaam");

    private MarpPrEPLink(State state, LocalDate day, LocalDate today) {
        this.state = state;
        this.day = day;
        remaining = day == null ? 0 : Days.daysBetween(today, day.plusDays(3)).getDays();
    }

    static State decide(LocalDate day, LocalDate today, boolean used, boolean continuing,
                        String result, boolean lastNegative) {
        if (day == null || day.isAfter(today)) return State.LOCKED;
        if (used) return State.SAVED;
        if (today.isAfter(day.plusDays(3))) return State.EXPIRED;
        if ("negative".equals(result)) return State.OPEN;
        if (!result.isEmpty()) return State.LOCKED;
        if (!continuing) return State.NEEDS_TEST;
        return lastNegative ? State.OPEN : State.LOCKED;
    }

    public boolean permits(String requested) {
        return state == State.OPEN && day.toString().equals(requested);
    }

    public static Calendar calendar(LocalDate day) {
        return PrEPOtherServicesCodedReferralPrefill.referralDay(day.toDateTimeAtStartOfDay(ZONE).toDate());
    }

    public String pregnancy(VisitRepository visits, String client) {
        if (day == null || state == State.EXPIRED || state == State.LOCKED) return "";
        Calendar date = calendar(day);
        Visit source = PrEPOtherServicesCodedReferralPrefill.latestCompletedBiomedical(
                type -> visits.getVisits(client, type), client, date);
        try {
            return MarpPrepRegistrationReadback.linkedStatus(visits, client, date, MarpPepVisitInteractor.readEvent(source));
        } catch (org.json.JSONException failure) {
            return "";
        }
    }

    public static PrEPExternalHistory externalHistory(VisitRepository visits, String client, Visit current) {
        for (Visit row : visits.getVisits(client, PrEP_FOLLOWUP_VISIT)) {
            if (current != null && (current.getVisitId().equals(row.getVisitId())
                    || row.getDate().after(current.getDate()))) continue;
            Event event = MarpPepVisitInteractor.readEvent(row);
            if (event == null || visits.isPrEPVisitDraft(row.getVisitId())) continue;
            PrEPExternalHistory prior = PrEPExternalHistory.read(key -> PrEPCarriedAnswers.answer(event, key));
            if (prior != null) return prior;
        }
        return null;
    }

    public static MarpPrEPLink read(VisitRepository visits, String client) {
        LocalDate today = PrEPScreeningHivHistory.clinicDay();
        try {
            Map<String, List<Visit>> cache = new HashMap<>();
            TreeMap<LocalDate, String> results = new TreeMap<>();
            LocalDate latest = null;
            java.util.TreeSet<LocalDate> submitted = new java.util.TreeSet<>();
            for (Visit visit : cache.computeIfAbsent(KVP_BIO_MEDICAL_SERVICE_VISIT, k -> visits.getVisits(client, k))) {
                if (visit.getDate() == null || MarpVisitStatus.isDraft(visit)) continue;
                LocalDate day = PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime());
                if (day.isAfter(today)) continue;
                Event event = MarpPepVisitInteractor.readEvent(visit);
                String result = PrEPCarriedAnswers.answer(event, "hiv_status");
                if (!result.isEmpty() && (!"negative".equals(result)
                        || "yes".equals(PrEPCarriedAnswers.answer(event, "tested_hiv")))) results.put(day, result);
                submitted.add(day);
            }
            for (LocalDate day : submitted.descendingSet()) {
                if (PrEPOtherServicesCodedReferralPrefill.latestCompletedBiomedical(
                        k -> cache.computeIfAbsent(k, type -> visits.getVisits(client, type)), client, calendar(day)) != null) {
                    latest = day;
                    break;
                }
            }
            if (latest == null) return new MarpPrEPLink(State.LOCKED, null, today);
            Visit source = PrEPOtherServicesCodedReferralPrefill.latestCompletedBiomedical(cache::get, client, calendar(latest));
            Event biomedical = MarpPepVisitInteractor.readEvent(source);
            String result = PrEPCarriedAnswers.answer(biomedical, "hiv_status");
            boolean tested = "yes".equals(PrEPCarriedAnswers.answer(biomedical, "tested_hiv"));
            if ((result.isEmpty() && tested) || ("negative".equals(result) && !tested)) {
                result = "unknown";
            }
            for (Visit visit : visits.getVisits(client, PrEP_FOLLOWUP_VISIT)) {
                Event event = MarpPepVisitInteractor.readEvent(visit);
                if (event == null || visits.isPrEPVisitDraft(visit.getVisitId())) continue;
                if (latest.toString().equals(PrEPCarriedAnswers.detail(event, DAY))) {
                    return new MarpPrEPLink(State.SAVED, latest, today);
                }
                if (visit.getDate() != null && "tested_received_results".equals(PrEPCarriedAnswers.answer(event, "prep_hiv_testing"))) {
                    LocalDate date = PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime());
                    if (!date.isAfter(today)) results.putIfAbsent(date, PrEPCarriedAnswers.answer(event, "prep_hiv_result"));
                }
            }
            PrEPSavedFollowUp.Snapshot prior = PrEPSavedFollowUp.read(visits.getReadableDatabase(), client, today);
            if (prior.hivPositive) return new MarpPrEPLink(State.LOCKED, latest, today);
            boolean continuing = prior.previouslyStarted && !"discontinued_quit".equals(prior.status)
                    && !"not_initiated".equals(prior.status)
                    && !PrEPScreeningPriorSupply.lateLen(visits.getReadableDatabase(), client, DateTimeUtils.currentTimeMillis(), ZONE);
            boolean negative = !results.isEmpty() && "negative".equals(results.lastEntry().getValue());
            return new MarpPrEPLink(decide(latest, today, false, continuing, result, negative), latest, today);
        } catch (RuntimeException failure) {
            timber.log.Timber.w("Unable to verify linked MARP visit (%s)", failure.getClass().getSimpleName());
            return new MarpPrEPLink(State.LOCKED, null, today);
        }
    }

    public String message(Context context, boolean marp) {
        switch (state) {
            case OPEN:
                return context.getString(marp ? R.string.marp_available_until : R.string.prep_linked_day,
                        (marp ? day.plusDays(3) : day).toString("dd-MM-yyyy"), remaining);
            case SAVED: return context.getString(R.string.marp_prep_saved, day.toString("dd-MM-yyyy"));
            case NEEDS_TEST: return context.getString(R.string.marp_restart_test);
            case EXPIRED: return context.getString(R.string.marp_window_expired);
            default: return context.getString(R.string.marp_first);
        }
    }
}
