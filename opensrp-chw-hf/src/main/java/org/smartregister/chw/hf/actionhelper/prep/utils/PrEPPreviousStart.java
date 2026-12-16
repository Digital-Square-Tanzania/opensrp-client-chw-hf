package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.kvp.util.Constants.TABLES.PrEP_FOLLOWUP;

import android.database.Cursor;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TimeZone;

public final class PrEPPreviousStart {
    public static final String VISITED_ANOTHER_FACILITY = "visited_another_facility";
    public static final String RETURNING_CLIENT = "returning_client";
    public static final String NEW_CLIENT = "new_client";
    public static final String STATUS = "prep_status";
    public static final String PRIMARY_STATUS = "prep_status_not_discontinued";
    public static final String ALTERNATE_STATUS = "prep_status_was_discontinued";
    public static final String INITIATED = "initiated";
    public static final String CONTINUING = "continuing";
    public static final String RE_START = "re_start";
    public static final String NOT_INITIATED = "not_initiated";
    public static final String DISCONTINUED_QUIT = "discontinued_quit";
    private static final Gson GSON = new Gson();

    public enum ReturningHistory { UNKNOWN, STARTED, STOPPED_AFTER_START, SOLE_NEW_NOT_INITIATED }

    private PrEPPreviousStart() {
    }

    public static boolean hasEarlierStart(VisitRepository repository, String clientId, String visitId,
                                   String submissionId, String openedDay, String savedStatus) {
        Date now = new Date();
        TimeZone timeZone = TimeZone.getDefault();
        DateTimeZone zone = DateTimeZone.forTimeZone(timeZone);
        LocalDate today = new LocalDate(now.getTime(), zone);
        return matchesDraft(repository, clientId, visitId, submissionId, openedDay, savedStatus,
                VISITED_ANOTHER_FACILITY, now, timeZone, today)
                && hasSubmittedStart(repository.getReadableDatabase(), clientId, visitId, submissionId, today, zone);
    }

    public static ReturningHistory returningHistory(VisitRepository repository, String clientId, String visitId,
                                             String submissionId, String openedDay, String savedStatus) {
        Date now = new Date();
        TimeZone timeZone = TimeZone.getDefault();
        DateTimeZone zone = DateTimeZone.forTimeZone(timeZone);
        LocalDate today = new LocalDate(now.getTime(), zone);
        if (!matchesDraft(repository, clientId, visitId, submissionId, openedDay, savedStatus,
                RETURNING_CLIENT, now, timeZone, today)) {
            return ReturningHistory.UNKNOWN;
        }

        try (Cursor cursor = earlierVisits(repository.getReadableDatabase(), clientId, visitId, submissionId,
                today, zone, true)) {
            return readReturningHistory(cursor, clientId, today, zone);
        }
    }

    private static ReturningHistory readReturningHistory(Cursor cursor, String clientId, LocalDate today,
                                                         DateTimeZone zone) {
        LocalDate previousDay = null;
        String latestStatus = null;
        boolean hasScreeningOnlyFollowUp = false;
        while (cursor != null && cursor.moveToNext()) {
            LocalDate day = serviceDay(cursor.getString(3), zone);
            String rowSubmissionId = cursor.getString(1);
            if (isAmbiguousVisit(cursor, rowSubmissionId, day, today, previousDay)) {
                return ReturningHistory.UNKNOWN;
            }
            Event event = readEvent(cursor.getString(2), clientId, rowSubmissionId);
            String type = codedValue(event, "visit_type");
            String status = codedValue(event, STATUS);
            String primary = codedValue(event, PRIMARY_STATUS);
            String alternate = codedValue(event, ALTERNATE_STATUS);

            if (latestStatus != null && RETURNING_CLIENT.equals(type) && isNonClosingScreeningOnly(event)) {
                previousDay = day;
                hasScreeningOnlyFollowUp = true;
                continue;
            }
            if (NOT_INITIATED.equals(status)) {
                return notInitiatedHistory(cursor, previousDay, type, primary, alternate);
            }
            if (!isRecognizedVisitType(type) || (!canConfirmStart(event)
                    && !isQuitAfterStart(latestStatus, status, primary, alternate))) {
                return ReturningHistory.UNKNOWN;
            }
            previousDay = day;
            latestStatus = status;
        }
        return historyAfterLastVisit(latestStatus, hasScreeningOnlyFollowUp);
    }

    private static ReturningHistory historyAfterLastVisit(String latestStatus, boolean hasScreeningOnlyFollowUp) {
        // Reuse the established follow-up picker when the register still projects Quit.
        // A Screening-only Submit carries neither a new PrEP status nor a stop.
        if (hasScreeningOnlyFollowUp || DISCONTINUED_QUIT.equals(latestStatus)) {
            return ReturningHistory.STOPPED_AFTER_START;
        }
        return latestStatus == null ? ReturningHistory.UNKNOWN : ReturningHistory.STARTED;
    }

    private static boolean isAmbiguousVisit(Cursor cursor, String rowSubmissionId, LocalDate day,
                                            LocalDate today, LocalDate previousDay) {
        return day == null || !day.isBefore(today) || day.equals(previousDay)
                || cursor.getInt(4) != 1 || cursor.getInt(5) != 1
                || StringUtils.isAnyBlank(cursor.getString(0), rowSubmissionId);
    }

    private static ReturningHistory notInitiatedHistory(Cursor cursor, LocalDate previousDay, String type,
                                                        String primary, String alternate) {
        return previousDay == null && cursor.isLast() && NEW_CLIENT.equals(type)
                && NOT_INITIATED.equals(primary) && alternate == null
                ? ReturningHistory.SOLE_NEW_NOT_INITIATED : ReturningHistory.UNKNOWN;
    }

    private static boolean isRecognizedVisitType(String type) {
        return NEW_CLIENT.equals(type) || RETURNING_CLIENT.equals(type) || VISITED_ANOTHER_FACILITY.equals(type);
    }

    private static boolean isQuitAfterStart(String latestStatus, String status, String primary, String alternate) {
        return latestStatus != null && DISCONTINUED_QUIT.equals(status)
                && DISCONTINUED_QUIT.equals(primary) && alternate == null;
    }

    private static boolean isNonClosingScreeningOnly(Event event) {
        String eligibility = "should_initiate";
        if (!"no".equals(codedValue(event, eligibility))) {
            return false;
        }
        for (Obs obs : event.getObs()) {
            if (obs == null || isInitiationEvidence(obs.getFormSubmissionField())
                    || isInitiationEvidence(obs.getFieldCode())
                    || (eligibility.equals(obs.getFieldCode()) && !eligibility.equals(obs.getFormSubmissionField()))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isInitiationEvidence(String field) {
        return STATUS.equals(field) || PRIMARY_STATUS.equals(field) || ALTERNATE_STATUS.equals(field)
                || "reasons_stopping_prep".equals(field) || "prep_initiation_date".equals(field)
                || "prep_preferred_type".equals(field) || PrEPDispensing.DRUG.equals(field)
                || PrEPDispensing.PILLS.equals(field) || PrEPDispensing.isSupplyField(field)
                || PrEPLenStockOut.STOCK.equals(field) || PrEPLenStockOut.NO_SUPPLY.equals(field);
    }

    private static boolean matchesDraft(VisitRepository repository, String clientId, String visitId,
                                        String submissionId, String openedDay, String savedStatus,
                                        String visitType, Date now, TimeZone timeZone, LocalDate today) {
        if (StringUtils.isAnyBlank(clientId, visitId, submissionId) || !today.toString().equals(openedDay)) {
            return false;
        }
        Visit selected = repository.getPrEPDraft(clientId, visitId, submissionId, now, timeZone);
        Event current = selected == null ? null : readEvent(selected.getJson(), clientId, submissionId);
        return current != null && visitType.equals(codedValue(current, "visit_type"))
                && Objects.equals(savedStatus, codedValue(current, STATUS))
                && Objects.equals(savedStatus, codedValue(current, PRIMARY_STATUS))
                && codedValue(current, ALTERNATE_STATUS) == null;
    }

    private static boolean hasSubmittedStart(SQLiteDatabase database, String clientId, String visitId,
                                             String submissionId, LocalDate today, DateTimeZone zone) {
        Map<LocalDate, Boolean> priorDays = new HashMap<>();
        try (Cursor cursor = earlierVisits(database, clientId, visitId, submissionId, today, zone, false)) {
            while (cursor != null && cursor.moveToNext()) {
                String rowVisitId = cursor.getString(0);
                String rowSubmissionId = cursor.getString(1);
                LocalDate day = serviceDay(cursor.getString(3), zone);
                if (day == null || !day.isBefore(today)) {
                    continue;
                }
                boolean localSubmit = cursor.getInt(5) == 1;
                boolean start = localSubmit && cursor.getInt(4) == 1 && !StringUtils.isAnyBlank(rowVisitId, rowSubmissionId)
                        && canConfirmStart(readEvent(cursor.getString(2), clientId, rowSubmissionId));
                // Multiple retained rows on one service day leave that day's record ambiguous.
                priorDays.merge(day, start, (first, duplicate) -> false);
            }
        }
        return priorDays.containsValue(true);
    }

    private static Cursor earlierVisits(SQLiteDatabase database, String clientId, String visitId,
                                       String submissionId, LocalDate today, DateTimeZone zone,
                                       boolean includeUnsubmitted) {
        try (Cursor cursor = database.rawQuery(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'prep_visit_state'", null)) {
            if (!cursor.moveToFirst()) {
                return null;
            }
        }
        // Keep retained processed rows and History day locks in the ambiguity check. Only
        // the local Submit marker (state 1) and its saved_at can establish a local start.
        String serviceTime = "COALESCE(s.saved_at, v.visit_date)";
        // The Returning decisions require a coherent history, including evidence that may
        // make an otherwise qualifying sequence inconclusive.
        String earlier = includeUnsubmitted
                ? "v.visit_id IS NOT ? AND v.form_submission_id IS NOT ?"
                + " AND COALESCE(CAST(" + serviceTime + " AS INTEGER), 0) < CAST(? AS INTEGER)"
                : "v.visit_id <> ? AND v.form_submission_id <> ?"
                + " AND (s.submitted IN (1, 2) OR (s.submitted IS NULL AND v.processed = 1))"
                + " AND CAST(" + serviceTime + " AS INTEGER) < CAST(? AS INTEGER)";
        String table = VisitRepository.VISIT_TABLE;
        // Recheck the selected identity in the same snapshot as the earlier-event read.
        String exactSelection = "(SELECT COUNT(*) = 1 AND MAX(a.visit_id) = ? AND MAX(a.form_submission_id) = ?"
                + " FROM " + table + " a WHERE a.visit_id = ? OR a.form_submission_id = ?)";
        String sql = "SELECT v.visit_id, v.form_submission_id, v.visit_json, " + serviceTime
                + ", NOT EXISTS (SELECT 1 FROM " + table + " duplicate WHERE duplicate.rowid <> v.rowid"
                + " AND (duplicate.visit_id = v.visit_id OR duplicate.form_submission_id = v.form_submission_id))"
                + ", CASE WHEN s.submitted = 1 AND s.saved_at IS NOT NULL THEN 1 ELSE 0 END"
                + " FROM " + table + " v LEFT JOIN prep_visit_state s ON s.visit_id = v.visit_id"
                + " WHERE v.base_entity_id = ? AND v.visit_type = ? AND " + earlier + " AND " + exactSelection
                + (includeUnsubmitted ? " ORDER BY CAST(" + serviceTime + " AS INTEGER)" : "");
        String cutoff = Long.toString(today.toDateTimeAtStartOfDay(zone).getMillis());
        String[] args = {clientId, PrEP_FOLLOWUP_VISIT, visitId, submissionId, cutoff,
                visitId, submissionId, visitId, submissionId};
        return database.rawQuery(sql, args);
    }

    private static LocalDate serviceDay(String timestamp, DateTimeZone zone) {
        try {
            long millis = Long.parseLong(timestamp);
            return millis > 0 ? new LocalDate(millis, zone) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Event readEvent(String json, String clientId, String submissionId) {
        try {
            Event event = GSON.fromJson(json, Event.class);
            return event != null && clientId.equals(event.getBaseEntityId())
                    && PrEP_FOLLOWUP_VISIT.equals(event.getEventType())
                    && PrEP_FOLLOWUP.equals(event.getEntityType())
                    && submissionId.equals(event.getFormSubmissionId()) ? event : null;
        } catch (JsonParseException e) {
            return null;
        }
    }

    private static boolean canConfirmStart(Event event) {
        String status = codedValue(event, STATUS);
        if (!INITIATED.equals(status) && !CONTINUING.equals(status) && !RE_START.equals(status)) {
            return false;
        }
        String primary = codedValue(event, PRIMARY_STATUS);
        String alternate = codedValue(event, ALTERNATE_STATUS);
        return primary == null ? alternate == null || status.equals(alternate)
                : alternate == null && status.equals(primary);
    }

    // Null means absent. An empty code indicates invalid or conflicting evidence.
    private static String codedValue(Event event, String field) {
        String result = null;
        if (event == null || event.getObs() == null) {
            return result;
        }
        for (Obs obs : event.getObs()) {
            if (obs == null || !field.equals(obs.getFormSubmissionField())) {
                continue;
            }
            if (result != null || !"concept".equals(obs.getFieldType()) || !field.equals(obs.getFieldCode())
                    || obs.getValues() == null || obs.getValues().size() != 1
                    || !(obs.getValues().get(0) instanceof String)) {
                return "";
            }
            result = (String) obs.getValues().get(0);
        }
        return result;
    }
}
