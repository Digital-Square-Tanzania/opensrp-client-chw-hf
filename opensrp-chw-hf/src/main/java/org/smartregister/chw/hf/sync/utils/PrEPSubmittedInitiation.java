package org.smartregister.chw.hf.sync.utils;

import android.database.Cursor;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTime;
import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitiationDate;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.ArrayList;
import java.util.List;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

/** Reads the preserved start day for the initial creatinine check. */
final class PrEPSubmittedInitiation {
    private static final String STATE = "prep_visit_state";
    private static final String RECEIPT = "prep_processing_receipt";
    private static final String RETIRED = "prep_superseded_submission";
    private static final String STATUS = "prep_status";
    private static final String FIELD = PrEPInitiationDate.FIELD;
    private static final String VISITS = VisitRepository.VISIT_TABLE;
    private static final DateTimeFormatter DATE = DateTimeFormat.forPattern("dd-MM-yyyy");
    private static final Gson GSON = new Gson();

    private PrEPSubmittedInitiation() {
    }

    static final class EarlierStart {
        static final EarlierStart UNKNOWN = new EarlierStart(null, false);
        final LocalDate day;
        final boolean verified;

        EarlierStart(LocalDate day, boolean verified) {
            this.day = day;
            this.verified = verified;
        }
    }

    static LocalDate earlierDay(SQLiteDatabase db, String client, String currentVisit, long now) {
        return earlierStart(db, client, currentVisit, now).day;
    }

    static EarlierStart earlierStart(SQLiteDatabase db, String client, String currentVisit, long now) {
        LocalDate today = PrEPScreeningHivHistory.clinicDay(now);
        boolean hasState = hasTable(db, STATE);
        boolean hasReceipt = hasTable(db, RECEIPT);
        boolean hasRetired = hasTable(db, RETIRED);
        String sql = "SELECT v.visit_id, v.form_submission_id, v.visit_date, v.visit_json, "
                + (hasState ? "s.submitted, s.saved_at" : "NULL, NULL")
                + ", NOT EXISTS (SELECT 1 FROM " + VISITS + " duplicate WHERE duplicate.rowid <> v.rowid"
                + " AND (duplicate.visit_id = v.visit_id OR duplicate.form_submission_id = v.form_submission_id)), v.processed"
                + " FROM " + VISITS + " v "
                + (hasState ? "LEFT JOIN " + STATE + " s ON s.visit_id = v.visit_id " : "")
                + "WHERE v.base_entity_id = ? AND v.visit_type = ? AND v.visit_id <> ?"
                + (hasState ? " AND (v.processed = 1 OR s.submitted = 1)" : " AND v.processed = 1");
        String[] args = {client, PrEP_FOLLOWUP_VISIT, StringUtils.defaultString(currentVisit)};
        LocalDate verified = null;
        try (Cursor candidates = db.rawQuery(sql, args)) {
            while (candidates.moveToNext()) {
                boolean hasLocalState = !candidates.isNull(4);
                int submitted = candidates.getInt(4);
                if (hasLocalState && submitted == 0) {
                    continue;
                }
                long serviceAt = Long.parseLong(candidates.getString(2));
                LocalDate serviceDay = PrEPScreeningHivHistory.clinicDay(serviceAt);
                if (serviceAt <= 0 || !serviceDay.isBefore(today)) {
                    continue;
                }
                String visitId = candidates.getString(0);
                String submission = candidates.getString(1);
                require(candidates.getInt(6) == 1 && !StringUtils.isAnyBlank(visitId, submission));
                Visit visit = selection(client, visitId, submission);

                JSONObject local = new JSONObject(candidates.getString(3));
                Event event = readEvent(local, visit, submission, serviceAt);
                if (!PrEPInitiationDate.isInitiated(event)) {
                    // An intervening ordinary visit without Initiation does not supply a new start.
                    require(!claimsInitiation(event));
                    continue;
                }
                require(candidates.getInt(7) == 1 && verified == null
                        && (!hasRetired || archived(db, visit, submission) == null));

                boolean explicitlySubmitted = submitted == 1;
                long savedAt = candidates.getLong(5);
                if (explicitlySubmitted) {
                    require(savedAt >= serviceAt && savedAt < now);
                } else {
                    require((!hasLocalState || submitted == 2) && hasReceipt);
                }
                if (hasReceipt) {
                    require(receiptForVisit(db, visit, explicitlySubmitted));
                }
                List<VisitDetail> details = dateDetails(db, visitId);
                String day = verifiedDay(visit, event, details);
                List<String> chain = PrEPVisitRevisions.ancestors(event.getDetails(), submission);
                require(day.equals(submittedDay(db, visit, serviceAt, details, chain)));
                verifyLineage(db, visit, serviceAt, details, day, chain, hasRetired && hasReceipt);

                verified = DATE.parseLocalDate(day);
                require(!verified.isBefore(serviceDay) && verified.isBefore(today)
                        && (!explicitlySubmitted || !verified.isAfter(PrEPScreeningHivHistory.clinicDay(savedAt))));
            }
            return new EarlierStart(verified, true);
        } catch (IllegalStateException | IllegalArgumentException | JSONException | JsonParseException invalid) {
            return EarlierStart.UNKNOWN;
        }
    }

    private static void verifyLineage(SQLiteDatabase db, Visit visit, long serviceAt, List<VisitDetail> details,
                                      String day, List<String> chain, boolean canVerify) throws JSONException {
        for (int index = 0; index < chain.size(); index++) {
            String submission = chain.get(index);
            // The retained event and archive have no logical visit ID of their own.
            Visit previous = selection(visit.getBaseEntityId(), visit.getVisitId(), submission);
            require(canVerify && receiptForVisit(db, previous, false));
            try (Cursor current = db.rawQuery("SELECT 1 FROM " + VISITS + " WHERE form_submission_id = ?",
                    new String[]{submission})) {
                require(!current.moveToFirst());
            }
            String archived = archived(db, visit, submission);
            require(archived != null);
            Event predecessor = readEvent(new JSONObject(archived), visit, submission, serviceAt);
            List<String> prefix = chain.subList(0, index);
            require(prefix.equals(PrEPVisitRevisions.ancestors(predecessor.getDetails(), submission)));
            require(day.equals(verifiedDay(previous, predecessor, details))
                    && day.equals(submittedDay(db, previous, serviceAt, details, prefix)));
        }
    }

    private static String submittedDay(SQLiteDatabase db, Visit visit, long serviceAt,
                                       List<VisitDetail> details, List<String> chain) throws JSONException {
        String submission = visit.getFormSubmissionId();
        Event audit = readEvent(PrEPCreatinineRegistration.storedEvent(db, submission,
                visit.getBaseEntityId(), visit.getVisitType()), visit, submission, serviceAt);
        require(chain.equals(PrEPVisitRevisions.ancestors(audit.getDetails(), submission)));
        return verifiedDay(visit, audit, details);
    }

    private static Event readEvent(JSONObject payload, Visit visit, String submission, long serviceAt)
            throws JSONException {
        require(visit.getBaseEntityId().equals(payload.opt("baseEntityId"))
                && visit.getVisitType().equals(payload.opt("eventType"))
                && submission.equals(payload.opt("formSubmissionId"))
                && DateTime.parse(payload.getString("eventDate")).getMillis() == serviceAt);
        JSONObject details = payload.optJSONObject("details");
        require(details == null || !details.has(PrEPCreatinineRegistration.LINK_VISIT)
                || visit.getVisitId().equals(details.opt(PrEPCreatinineRegistration.LINK_VISIT)));
        return GSON.fromJson(payload.toString(), Event.class);
    }

    private static boolean claimsInitiation(Event event) {
        if (event.getDetails() != null && event.getDetails().containsKey(PrEPInitiationDate.PROOF)) {
            return true;
        }
        return event.getObs() != null && event.getObs().stream().anyMatch(obs -> obs != null
                && obs.getValues() != null && (matchesField(obs, STATUS) && obs.getValues().contains("initiated")
                    || matchesField(obs, FIELD) && obs.getValues().stream().anyMatch(value ->
                        value != null && StringUtils.isNotBlank(value.toString()))));
    }

    private static String verifiedDay(Visit visit, Event event, List<VisitDetail> details) {
        String day = PrEPInitiationDate.verifiedDay(visit, event, details);
        require(!day.isEmpty());
        Obs observation = event.getObs().stream().filter(obs -> obs != null && matchesField(obs, FIELD)).findFirst().get();
        Obs detail = GSON.fromJson(details.get(0).getJsonDetails(), Obs.class);
        require(canonicalDate(observation) && canonicalDate(detail));
        return day;
    }

    private static boolean canonicalDate(Obs obs) {
        return "text".equals(obs.getFieldDataType()) && "".equals(obs.getParentCode());
    }

    private static boolean matchesField(Obs obs, String key) {
        return key.equalsIgnoreCase(obs.getFormSubmissionField()) || key.equalsIgnoreCase(obs.getFieldCode());
    }

    private static List<VisitDetail> dateDetails(SQLiteDatabase db, String visit) {
        List<VisitDetail> details = new ArrayList<>();
        try (Cursor rows = db.rawQuery("SELECT visit_details_id, visit_key, details, json_details FROM "
                + VisitDetailsRepository.VISIT_DETAILS_TABLE + " WHERE visit_id = ? AND visit_key = ? COLLATE NOCASE LIMIT 2",
                new String[]{visit, FIELD})) {
            while (rows.moveToNext()) {
                VisitDetail detail = new VisitDetail();
                detail.setVisitId(visit);
                detail.setVisitDetailsId(rows.getString(0));
                detail.setVisitKey(rows.getString(1));
                detail.setDetails(rows.getString(2));
                detail.setJsonDetails(rows.getString(3));
                details.add(detail);
            }
        }
        return details;
    }

    private static boolean receiptForVisit(SQLiteDatabase db, Visit visit, boolean allowMissing) {
        String submission = visit.getFormSubmissionId();
        try (Cursor row = db.rawQuery("SELECT visit_id, client_id, encounter, primary_id, event_type, position FROM "
                + RECEIPT + " WHERE item_id = ?", new String[]{submission})) {
            if (!row.moveToFirst()) {
                return allowMissing;
            }
            return visit.getVisitId().equals(row.getString(0))
                    && visit.getBaseEntityId().equals(row.getString(1)) && visit.getVisitType().equals(row.getString(2))
                    && submission.equals(row.getString(3)) && visit.getVisitType().equals(row.getString(4))
                    && row.getInt(5) == 0 && !row.moveToNext();
        }
    }

    private static Visit selection(String client, String visitId, String submission) {
        Visit visit = new Visit();
        visit.setVisitId(visitId);
        visit.setFormSubmissionId(submission);
        visit.setBaseEntityId(client);
        visit.setVisitType(PrEP_FOLLOWUP_VISIT);
        return visit;
    }

    private static String archived(SQLiteDatabase db, Visit visit, String submission) {
        try (Cursor row = db.rawQuery("SELECT visit_json FROM " + RETIRED + " WHERE client_id = ? AND submission_id = ?",
                new String[]{visit.getBaseEntityId(), submission})) {
            return row.moveToFirst() ? StringUtils.defaultString(row.getString(0)) : null;
        }
    }

    private static boolean hasTable(SQLiteDatabase db, String table) {
        try (Cursor row = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
                new String[]{table})) {
            return row.moveToFirst();
        }
    }

    private static void require(boolean condition) {
        if (!condition) {
            throw new IllegalStateException("Unverified submitted PrEP Initiation");
        }
    }
}
