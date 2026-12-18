package org.smartregister.chw.hf.actionhelper.prep.utils;

import android.database.Cursor;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.DateTimeZone;
import org.joda.time.Days;
import org.joda.time.LocalDate;
import org.joda.time.format.ISODateTimeFormat;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.JsonFormUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Read-only lookup of the preceding PrEP supply from the local visit writer. */
public final class PrEPScreeningPriorSupply {
    private static final String ENCOUNTER = Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
    public static final String VISIT_TYPE = "visit_type";
    public static final String FOLLOW_UP = "returning_client";
    private static final String STATUS = "prep_status";
    private static final String STATUS_NOT_DISCONTINUED = "prep_status_not_discontinued";
    private static final String STATUS_WAS_DISCONTINUED = "prep_status_was_discontinued";
    private static final String DRUG = PrEPDispensing.DRUG;
    private static final String OTHER_DRUG = PrEPDispensing.OTHER_DRUG;
    private static final String PILLS = "prep_pills_number";
    private static final String DAYS = PrEPDispensing.DAYS;
    private static final String DISPENSING_DATE = PrEPDispensing.DATE;
    private static final String[] FIELDS = {VISIT_TYPE, STATUS, STATUS_NOT_DISCONTINUED,
            STATUS_WAS_DISCONTINUED, DRUG, OTHER_DRUG, PILLS, DAYS, DISPENSING_DATE};
    private static final String ROUTE = PrEPOralDispensing.ROUTE;
    private static final String[] ORAL_FIELDS = {VISIT_TYPE, STATUS, STATUS_NOT_DISCONTINUED,
            STATUS_WAS_DISCONTINUED, DRUG, OTHER_DRUG, PILLS, DAYS, DISPENSING_DATE, ROUTE};
    private static final String[] SELECTION_FIELDS = {VISIT_TYPE};
    private static final Gson PENDING_JSON = new Gson();

    public static final class Result {
        static final Result OUTSIDE_FOLLOW_UP = new Result(null);
        static final Result NO_VERIFIED_SUPPLY = new Result(null);
        static final Result UNRESOLVED = new Result(null);
        public static final Result MISSING_DURATION = new Result(null);

        final LocalDate dueDate;

        private final LocalDate injectionDay;

        private Result(LocalDate dueDate) {
            this(dueDate, null);
        }

        private Result(LocalDate dueDate, LocalDate injectionDay) {
            this.dueDate = dueDate;
            this.injectionDay = injectionDay;
        }

        public boolean requiresLenRestart(LocalDate today) {
            return injectionDay != null && today.isAfter(injectionDay.plusWeeks(28));
        }

        public LocalDate requiredFrom() {
            return dueDate == null ? null : dueDate.minusDays(7);
        }
    }

    private PrEPScreeningPriorSupply() {
    }

    public static boolean lateLen(SQLiteDatabase database, String clientId, long now, DateTimeZone zone) {
        return read(database, clientId, "", null, now, zone, false).requiresLenRestart(new LocalDate(now, zone));
    }

    public static Result read(SQLiteDatabase database, String clientId, String visitId, String submissionId,
                       long now, DateTimeZone zone) {
        return read(database, clientId, visitId, submissionId, now, zone, true);
    }

    private static Result read(SQLiteDatabase database, String clientId, String visitId, String submissionId,
                               long now, DateTimeZone zone, boolean requireSelection) {
        if (!hasLocalState(database)) {
            return Result.OUTSIDE_FOLLOW_UP;
        }
        LocalDate today = new LocalDate(now, zone);
        boolean selectedFollowUp = false;
        SupplyHistory history = new SupplyHistory();
        try (Cursor cursor = readEvidence(database, clientId)) {
            boolean hasRow = cursor.moveToFirst();
            while (hasRow) {
                long rowId = cursor.getLong(0);
                VisitEvidence visit = new VisitEvidence(cursor, visitId);
                hasRow = visit.readDetails(cursor, rowId);

                if (visit.selection) {
                    selectedFollowUp = visit.isSelectedFollowUp(clientId, submissionId, now, today, zone);
                    continue;
                }
                history.consider(visit, clientId, now, today, zone);
            }
        }
        if (requireSelection && !selectedFollowUp) {
            return Result.OUTSIDE_FOLLOW_UP;
        }
        return history.result();
    }

    private static final class SupplyHistory {
        private LocalDate latestDay;
        private Result latest = Result.NO_VERIFIED_SUPPLY;
        private boolean unknownOrder;

        void consider(VisitEvidence visit, String clientId, long now, LocalDate today, DateTimeZone zone) {
            if ("0".equals(visit.state)) {
                return;
            }
            long orderedAt = visit.orderedAt();
            if (orderedAt > now) {
                return;
            }
            LocalDate day = orderedAt > 0 ? new LocalDate(orderedAt, zone) : null;
            Result candidate = visit.supplyResult(clientId, day);
            if (candidate == Result.NO_VERIFIED_SUPPLY) {
                return;
            }
            if (day == null || day.equals(today)) {
                unknownOrder = true;
            } else if (latestDay == null || day.isAfter(latestDay)) {
                latestDay = day;
                latest = candidate;
            } else if (day.equals(latestDay)) {
                latest = Result.UNRESOLVED;
            }
        }

        Result result() {
            return unknownOrder ? Result.UNRESOLVED : latest;
        }
    }

    /** The last completed PrEP decision before this visit must establish actual dispensing. */
    static boolean hasPriorUse(SQLiteDatabase database, String clientId, String visitId, long visitStart) {
        if (!hasLocalState(database)) {
            return false;
        }
        long latest = Long.MIN_VALUE;
        boolean supplied = false;
        try (Cursor cursor = readEvidence(database, clientId)) {
            boolean hasRow = cursor.moveToFirst();
            while (hasRow) {
                long rowId = cursor.getLong(0);
                VisitEvidence visit = new VisitEvidence(cursor, visitId);
                hasRow = visit.readDetails(cursor, rowId);

                long submitted = visit.orderedAt();
                if (visit.selection || "0".equals(visit.state) || submitted >= visitStart || submitted < latest) {
                    continue;
                }
                Result result = visit.supplyResult(clientId, submitted <= 0 ? null
                        : PrEPScreeningHivHistory.clinicDay(submitted));
                if (result == Result.NO_VERIFIED_SUPPLY) {
                    continue;
                }
                supplied = submitted > latest && submitted > 0 && visit.processed
                        && (result.dueDate != null || result == Result.MISSING_DURATION) && visit.hasCodedSupply();
                latest = submitted;
            }
        }
        return supplied;
    }

    private static boolean hasLocalState(SQLiteDatabase database) {
        try (Cursor cursor = database.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
                new String[]{"prep_visit_state"})) {
            return cursor.moveToFirst();
        }
    }

    private static Cursor readEvidence(SQLiteDatabase database, String clientId) {
        return readEvidence(database, clientId, FIELDS);
    }

    private static Cursor readEvidence(SQLiteDatabase database, String clientId, String[] fields) {
        // Read the state, row and relevant details in one snapshot. A markerless row must
        // be visible here so it can prevent a fallback to a possibly stale earlier supply.
        String query = "SELECT v.rowid, v.visit_id, v.form_submission_id, v.visit_date, v.visit_json, "
                + "v.pre_processed, s.submitted, s.saved_at, d.visit_key, d.details, d.json_details, "
                + "d.created_at, (SELECT COUNT(*) FROM " + VisitRepository.VISIT_TABLE + " matching "
                + "WHERE matching.visit_id = v.visit_id OR matching.form_submission_id = v.form_submission_id), v.processed "
                + "FROM " + VisitRepository.VISIT_TABLE + " v LEFT JOIN prep_visit_state s ON s.visit_id = v.visit_id "
                + "LEFT JOIN " + VisitDetailsRepository.VISIT_DETAILS_TABLE + " d ON d.visit_id = v.visit_id "
                + "AND d.visit_key IN ('" + String.join("','", fields) + "') "
                + "WHERE v.base_entity_id = ? AND v.visit_type = ? ORDER BY v.rowid";

        return database.rawQuery(query, new String[]{clientId, ENCOUNTER});
    }

    /** Zero is the editable default when no exact preceding oral supply can be proved. */
    public static int oralPillsLeft(SQLiteDatabase database, String clientId, String visitId, String submissionId,
                                   long now) {
        if (!hasLocalState(database)) {
            return 0;
        }
        DateTimeZone zone = DateTimeZone.forID("Africa/Dar_es_Salaam");
        LocalDate today = new LocalDate(now, zone);
        VisitEvidence selected = null;
        List<VisitEvidence> history = new ArrayList<>();
        try (Cursor cursor = readEvidence(database, clientId, ORAL_FIELDS)) {
            boolean hasRow = cursor.moveToFirst();
            while (hasRow) {
                VisitEvidence visit = new VisitEvidence(cursor, visitId, ORAL_FIELDS);
                hasRow = visit.readDetails(cursor, cursor.getLong(0));
                if (visit.selection) {
                    selected = visit;
                } else if (!"0".equals(visit.state)) {
                    history.add(visit);
                }
            }
        }
        if (selected == null || !selected.isSelectedDraft(clientId, submissionId, now, today, zone) || !selected.unique) {
            return 0;
        }

        return estimateOralPills(history, clientId, selected.visitDate, now, today, zone);
    }

    private static int estimateOralPills(List<VisitEvidence> history, String clientId, long visitDate,
                                        long now, LocalDate today, DateTimeZone zone) {
        long latest = 0;
        int estimate = 0;
        for (VisitEvidence visit : history) {
            long orderedAt = visit.orderedAt();
            if (orderedAt <= 0) {
                return 0;
            }
            if (orderedAt > visitDate || orderedAt > now || orderedAt < latest) {
                continue;
            }
            Result result = visit.supplyResult(clientId, new LocalDate(orderedAt, zone));
            if (result == Result.NO_VERIFIED_SUPPLY) {
                continue;
            }
            estimate = orderedAt > latest && orderedAt < visitDate
                    ? visit.oralEstimate(result, today) : 0;
            latest = orderedAt;
        }
        return estimate;
    }

    /** Exact submitted supply that still covers the clinic day of the selected ordinary draft. */
    public static String currentMedicine(SQLiteDatabase database, String clientId, String visitId, String submissionId,
                                  long asOf, DateTimeZone zone) {
        if (visitId == null || submissionId == null || !hasLocalState(database)) {
            return null;
        }
        LocalDate today = new LocalDate(asOf, zone);
        try (Cursor cursor = readEvidence(database, clientId)) {
            return findCurrentMedicine(cursor, clientId, visitId, submissionId, asOf, zone, today);
        }
    }

    private static String findCurrentMedicine(Cursor cursor, String clientId, String visitId, String submissionId,
                                              long asOf, DateTimeZone zone, LocalDate today) {
        boolean selectedDraft = false;
        LocalDate latestDay = null;
        String medicine = null;
        boolean hasRow = cursor.moveToFirst();
        while (hasRow) {
            long rowId = cursor.getLong(0);
            VisitEvidence visit = new VisitEvidence(cursor, visitId);
            hasRow = visit.readDetails(cursor, rowId);

            if (visit.selection) {
                selectedDraft = visit.isSelectedDraft(clientId, submissionId, asOf, today, zone);
                continue;
            }
            if ("0".equals(visit.state)) {
                continue;
            }
            long orderedAt = visit.orderedAt();
            if (orderedAt <= 0) {
                return null;
            }
            if (orderedAt > asOf) {
                continue;
            }
            LocalDate submittedOn = new LocalDate(orderedAt, zone);
            if (latestDay != null && submittedOn.isBefore(latestDay)) {
                continue;
            }
            Result supply = visit.supplyResult(clientId, submittedOn);
            if (supply == Result.NO_VERIFIED_SUPPLY) {
                continue;
            }
            // An unresolved or expired latest supply, including a later stop, must not
            // cause a fallback to an older LEN supply. Two supplies on the same clinic day are ambiguous.
            medicine = visit.medicineCovering(supply, today, submittedOn, latestDay);
            latestDay = submittedOn;
        }
        return selectedDraft ? medicine : null;
    }

    private static final class VisitEvidence {
        final String id;
        final String submission;
        final long visitDate;
        final String eventJson;
        final String pendingJson;
        final String state;
        final long savedAt;
        final boolean unique;
        final boolean processed;
        final boolean selection;
        final String[] fields;
        final Map<String, String> details = new HashMap<>();
        boolean inconsistentDetails;
        boolean detailsWrittenAfterSubmit;
        boolean invalidSupplyConcept;

        VisitEvidence(Cursor cursor, String selectedVisitId) {
            this(cursor, selectedVisitId, FIELDS);
        }

        VisitEvidence(Cursor cursor, String selectedVisitId, String[] fields) {
            this.fields = fields;
            id = cursor.getString(1);
            submission = cursor.getString(2);
            visitDate = timestamp(cursor.getString(3));
            eventJson = cursor.getString(4);
            pendingJson = cursor.getString(5);
            state = cursor.getString(6);
            savedAt = timestamp(cursor.getString(7));
            unique = cursor.getInt(12) == 1;
            processed = cursor.getInt(13) == 1;
            selection = selectedVisitId.equals(id);
        }

        boolean readDetails(Cursor cursor, long rowId) {
            boolean hasRow;
            do {
                addDetail(cursor);
                hasRow = cursor.moveToNext();
            } while (hasRow && rowId == cursor.getLong(0));
            return hasRow;
        }

        boolean isSelectedFollowUp(String clientId, String submissionId, long now, LocalDate today, DateTimeZone zone) {
            return unique && !processed && submissionId.equals(submission)
                    && "0".equals(state) && savedAt > 0 && savedAt <= now
                    && today.equals(new LocalDate(savedAt, zone))
                    && FOLLOW_UP.equals(agreedValues(clientId).get(VISIT_TYPE));
        }

        boolean isSelectedDraft(String clientId, String submissionId, long asOf, LocalDate today, DateTimeZone zone) {
            return submissionId.equals(submission) && "0".equals(state)
                    && !processed && savedAt > 0 && savedAt <= asOf
                    && today.equals(new LocalDate(savedAt, zone))
                    && agreedValues(clientId).containsKey(VISIT_TYPE);
        }

        long orderedAt() {
            // saved_at is the local Submit clock. The generic encounter timestamp may
            // move on replacement and is only a cutoff hint for unverified rows.
            return state == null ? visitDate : savedAt;
        }

        String medicineCovering(Result supply, LocalDate today, LocalDate submittedOn, LocalDate latestDay) {
            return !submittedOn.equals(latestDay) && supply.dueDate != null && today.isBefore(supply.dueDate)
                    && hasCodedSupply() ? details.get(DRUG) : null;
        }

        void addDetail(Cursor cursor) {
            String key = cursor.getString(8);
            if (key == null || (selection && !VISIT_TYPE.equals(key))) {
                return;
            }
            String value = cursor.getString(9);
            try {
                Obs observation = JsonFormUtils.gson.fromJson(cursor.getString(10), Obs.class);
                String recorded = observation == null ? null : singleValue(observation);
                if ((supplyField(key) || ROUTE.equals(key)) && !codedField(observation, key)) {
                    invalidSupplyConcept = true;
                }
                String projected = recorded;
                if (DISPENSING_DATE.equals(key)) {
                    LocalDate date = PrEPScreeningHivHistory.parseFormDate(recorded);
                    projected = date == null ? null : date.toString("yyyy-MM-dd");
                }
                if (projected == null || !key.equals(observation.getFormSubmissionField())
                        || !projected.equals(value) || details.put(key, recorded) != null) {
                    inconsistentDetails = true;
                }
            } catch (JsonParseException e) {
                inconsistentDetails = true;
            }
            // History replacements retain the original Submit marker. Details first written
            // after that marker cannot prove what the provider recorded before Submit.
            long writtenAt = timestamp(cursor.getString(11));
            if (writtenAt <= 0 || writtenAt > savedAt) {
                detailsWrittenAfterSubmit = true;
            }
        }

        Map<String, String> agreedValues(String clientId) {
            if (!unique || id == null || id.isEmpty() || submission == null || submission.isEmpty()
                    || visitDate <= 0 || inconsistentDetails) {
                return Collections.emptyMap();
            }
            try {
                Event event = JsonFormUtils.gson.fromJson(eventJson, Event.class);
                String[] fields = selection ? SELECTION_FIELDS : this.fields;
                if (matches(event, clientId) && canonicalInstant(event, eventJson) == visitDate
                        && details.equals(observations(event, fields)) && matchesPending(clientId, fields)) {
                    return details;
                }
            } catch (JsonParseException | IllegalArgumentException e) {
                // Malformed evidence cannot establish whether this was a supply.
            }
            return Collections.emptyMap();
        }

        private boolean matchesPending(String clientId, String[] fields) {
            // The normal processing transaction clears the queued payload and keeps the local Submit marker.
            if (processed && "".equals(pendingJson)) {
                return true;
            }
            Event pending = PENDING_JSON.fromJson(pendingJson, Event.class);
            return matches(pending, clientId) && pending.getEventDate().getTime() / 1000 == visitDate / 1000
                    && details.equals(observations(pending, fields));
        }

        private boolean matches(Event event, String clientId) {
            return event != null && clientId.equals(event.getBaseEntityId()) && ENCOUNTER.equals(event.getEventType())
                    && submission.equals(event.getFormSubmissionId()) && event.getEventDate() != null
                    && event.getObs() != null;
        }

        int oralEstimate(Result result, LocalDate today) {
            return result.dueDate != null && hasCodedSupply()
                    && "oral_prep".equals(details.get(ROUTE)) && "tdf_ftc".equals(details.get(DRUG))
                    && provesCodedRoute(eventJson) && (processed || provesCodedRoute(pendingJson))
                    ? Math.max(0, Days.daysBetween(today, result.dueDate).getDays()) : 0;
        }

        private boolean provesCodedRoute(String json) {
            Event event = PENDING_JSON.fromJson(json, Event.class);
            return "oral_prep".equals(PrEPSuppliedAppointment.value(PrEPSuppliedAppointment.codedAnswer(event, ROUTE)));
        }

        boolean hasCodedSupply() {
            try {
                return !invalidSupplyConcept && codedSupply(JsonFormUtils.gson.fromJson(eventJson, Event.class))
                        && (processed ? "".equals(pendingJson) : codedSupply(PENDING_JSON.fromJson(pendingJson, Event.class)));
            } catch (JsonParseException e) {
                return false;
            }
        }

        Result supplyResult(String clientId, LocalDate submittedOn) {
            if (!"1".equals(state) || detailsWrittenAfterSubmit) {
                return Result.UNRESOLVED;
            }
            Map<String, String> values = agreedValues(clientId);
            if (!values.containsKey(VISIT_TYPE)) {
                return Result.UNRESOLVED;
            }
            if (values.size() == 1) {
                return Result.NO_VERIFIED_SUPPLY; // Explicitly submitted with no Initiation observations.
            }
            String status = values.get(STATUS);
            if (!"initiated".equals(status) && !"continuing".equals(status) && !"re_start".equals(status)) {
                return Result.UNRESOLVED;
            }
            String usualStatus = values.get(STATUS_NOT_DISCONTINUED);
            String restartStatus = values.get(STATUS_WAS_DISCONTINUED);
            if ((usualStatus != null && !status.equals(usualStatus))
                    || (restartStatus != null && (!"re_start".equals(status) || usualStatus != null))) {
                return Result.UNRESOLVED;
            }
            String drug = PrEPDispensing.clinicalMedicine(values.get(DRUG));
            boolean hasOtherDrug = values.containsKey(OTHER_DRUG);
            if (!values.containsKey(DAYS)) {
                // Keep the original, narrow proof for dispensing before the date/duration pair.
                return "tdf_ftc".equals(drug) && !hasOtherDrug && positiveInteger(values.get(PILLS))
                        ? Result.MISSING_DURATION : Result.UNRESOLVED;
            }
            boolean consistentMedicine = "other_drugs".equals(drug) ? hasOtherDrug
                    : ("tdf_ftc".equals(drug) || PrEPDispensing.LEN.equals(drug)) && !hasOtherDrug;
            if (!consistentMedicine || (restartStatus != null && !status.equals(restartStatus))) {
                return Result.UNRESOLVED;
            }
            return verifiedSupply(drug, values.get(DISPENSING_DATE), values.get(DAYS), submittedOn);
        }
    }

    private static boolean codedSupply(Event event) {
        if (event == null || event.getObs() == null) {
            return false;
        }
        // Check aliases too, so a second observation with the same concept under
        // a different form key cannot corroborate the saved clinical medicine.
        for (Obs obs : event.getObs()) {
            if (obs == null || (supplyField(obs.getFieldCode()) && !codedField(obs, obs.getFieldCode()))
                    || (supplyField(obs.getFormSubmissionField()) && !codedField(obs, obs.getFormSubmissionField()))) {
                return false;
            }
        }
        return true;
    }

    private static boolean supplyField(String key) {
        return DRUG.equalsIgnoreCase(key) || DISPENSING_DATE.equalsIgnoreCase(key) || DAYS.equalsIgnoreCase(key);
    }

    private static boolean codedField(Obs obs, String key) {
        return (DRUG.equals(key) || DISPENSING_DATE.equals(key) || DAYS.equals(key) || ROUTE.equals(key)) && obs != null
                && key.equals(obs.getFormSubmissionField()) && key.equals(obs.getFieldCode())
                && "concept".equals(obs.getFieldType());
    }

    // Only the latest confirmed dispensing can trigger a restart. Later bridging replaces this evidence.
    static Result verifiedSupply(String drug, String date, String days, LocalDate submittedOn) {
        Result timing = verifiedTiming(date, days, submittedOn);
        if (timing.dueDate != null && PrEPDispensing.LEN.equals(drug)
                && timestamp(days) == PrEPDispensing.LEN_INJECTION_DAYS) {
            return new Result(timing.dueDate, PrEPScreeningHivHistory.parseFormDate(date));
        }
        return timing;
    }

    static Result verifiedTiming(String actualDate, String daysSupplied, LocalDate submittedOn) {
        LocalDate date = PrEPScreeningHivHistory.parseFormDate(actualDate);
        long days = timestamp(daysSupplied);
        if (date == null || submittedOn == null || date.isAfter(submittedOn)
                || daysSupplied == null || !daysSupplied.matches("[0-9]+") || days < 1 || days > 365) {
            return Result.UNRESOLVED;
        }
        return new Result(date.plusDays((int) days));
    }

    private static long canonicalInstant(Event event, String json) {
        JsonElement stored = JsonParser.parseString(json).getAsJsonObject().get("eventDate");
        if (stored != null && stored.isJsonPrimitive() && stored.getAsJsonPrimitive().isString()) {
            String encoded = stored.getAsString();
            // The earlier Facility writer stored the exact UTC instant with a trailing Z.
            // Its primary-event decoder can interpret that spelling in the device time zone.
            if (encoded.endsWith("Z")) {
                return ISODateTimeFormat.dateTime().parseMillis(encoded);
            }
        }
        return event.getEventDate().getTime();
    }

    private static Map<String, String> observations(Event event, String[] fields) {
        Map<String, String> values = new HashMap<>();
        for (Obs observation : event.getObs()) {
            if (observation == null) {
                return null;
            }
            String key = observation.getFormSubmissionField();
            for (String field : fields) {
                if (field.equals(key)) {
                    String value = singleValue(observation);
                    if (value == null || values.put(field, value) != null) {
                        return null;
                    }
                    break;
                }
            }
        }
        return values;
    }

    private static String singleValue(Obs observation) {
        if (observation.getValues() == null || observation.getValues().size() != 1) {
            return null;
        }
        Object value = observation.getValues().get(0);
        return value instanceof String && !((String) value).trim().isEmpty() ? (String) value : null;
    }

    private static long timestamp(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static boolean positiveInteger(String value) {
        return value != null && value.matches("[0-9]+") && timestamp(value) > 0;
    }
}
