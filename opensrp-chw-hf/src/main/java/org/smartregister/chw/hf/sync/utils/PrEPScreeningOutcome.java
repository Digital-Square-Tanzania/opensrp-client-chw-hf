package org.smartregister.chw.hf.sync.utils;

import android.content.ContentValues;
import android.database.Cursor;

import androidx.annotation.Nullable;

import com.google.gson.Gson;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.DateTime;
import org.joda.time.LocalDate;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitialScreeningReasons;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitialScreeningReasons.Disposition;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningWeightCriterion;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.repository.BaseRepository;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

/** Carries the documented first Screening outcome across the Facility event queue. */
public final class PrEPScreeningOutcome {
    public static final String WIRE_FIELD = "kituoniPrepInitialScreeningOutcome";
    public static final String PROJECTED_TYPE = "prep_synced_initial_screening_disposition";
    private static final Gson GSON = new Gson();
    private static final String QUEUED_PRIMARY = "baseEntityId = ? AND eventType = ? AND formSubmissionId = ?"
            + " AND syncStatus = ?";

    private PrEPScreeningOutcome() {
    }

    static void attachToQueue(SQLiteDatabase db, Visit visit, Event primary, Map<String, List<VisitDetail>> details) {
        Disposition outcome = PrEPInitialScreeningReasons.submittedDisposition(visit, details);
        if (outcome == null || visit.getDate() == null) {
            return;
        }
        String client = visit.getBaseEntityId();
        String submission = visit.getFormSubmissionId();
        if (!client.equals(primary.getBaseEntityId()) || !submission.equals(primary.getFormSubmissionId())
                || !PrEP_FOLLOWUP_VISIT.equals(primary.getEventType())) {
            throw new IllegalStateException("First PrEP Screening does not match the primary submission");
        }

        // KVP calls the receipt after serialization and before committing the queue and local Process marker.
        String[] key = {client, PrEP_FOLLOWUP_VISIT, submission, BaseRepository.TYPE_Unprocessed};
        LocalDate day = PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime());
        ContentValues values = new ContentValues();
        try (Cursor rows = db.query("event", new String[]{"json"}, QUEUED_PRIMARY, key, null, null, null, "2")) {
            if (rows.getCount() != 1 || !rows.moveToFirst()) {
                throw new IllegalStateException("Could not find the queued first PrEP Screening");
            }
            JSONObject queued = new JSONObject(rows.getString(0));
            Event serialized = GSON.fromJson(queued.toString(), Event.class);
            if (!client.equals(serialized.getBaseEntityId()) || !submission.equals(serialized.getFormSubmissionId())
                    || !PrEP_FOLLOWUP_VISIT.equals(serialized.getEventType()) || Boolean.TRUE.equals(serialized.getVoided())
                    || !day.equals(PrEPScreeningHivHistory.clinicDay(DateTime.parse(queued.getString("eventDate")).getMillis()))
                    || !GSON.toJsonTree(primary.getObs()).equals(GSON.toJsonTree(serialized.getObs()))
                    || PrEPInitialScreeningReasons.verifiedOutcomeWeight(serialized, outcome) == null) {
                throw new IllegalStateException("Queued PrEP Screening does not match the documented outcome");
            }
            JSONObject routing = queued.optJSONObject("details");
            if (routing == null) {
                routing = new JSONObject();
                queued.put("details", routing);
            }
            routing.put(WIRE_FIELD, new JSONObject().put("client", client).put("submission", submission)
                    .put("serviceDay", day.toString()).put("outcome", outcome.name()).toString());
            values.put("json", queued.toString());
        } catch (JSONException invalid) {
            throw new IllegalStateException("Could not encode the queued first PrEP Screening", invalid);
        }
        if (db.update("event", values, QUEUED_PRIMARY, key) != 1) {
            throw new IllegalStateException("Could not attach the documented first PrEP Screening");
        }
    }

    @Nullable
    public static Disposition read(String encoded, String client, String submission, LocalDate day) {
        if (encoded == null) {
            return null;
        }
        try {
            JSONObject marker = new JSONObject(encoded);
            Object outcome = marker.opt("outcome");
            if (client.equals(marker.opt("client")) && submission.equals(marker.opt("submission"))
                    && day.toString().equals(marker.opt("serviceDay")) && outcome instanceof String) {
                return Disposition.valueOf((String) outcome);
            }
        } catch (JSONException | IllegalArgumentException invalid) {
            return null;
        }
        return null;
    }

    static void project(SQLiteDatabase db, org.smartregister.domain.Event event) {
        String client = event.getBaseEntityId();
        String submission = event.getFormSubmissionId();
        String encoded = event.getDetails() == null ? null : event.getDetails().get(WIRE_FIELD);
        String weight = null;
        if (encoded != null && event.getEventDate() != null && !Boolean.TRUE.equals(event.getVoided())) {
            LocalDate day = PrEPScreeningHivHistory.clinicDay(event.getEventDate().getMillis());
            Disposition outcome = read(encoded, client, submission, day);
            if (outcome != null && event.getObs() != null) {
                Event screening = new Event();
                screening.setObs(event.getObs().stream().filter(Objects::nonNull)
                        .map(obs -> new Obs().withFormSubmissionField(obs.getFormSubmissionField())
                                .withFieldCode(obs.getFieldCode()).withFieldType(obs.getFieldType())
                                .withValues(obs.getValues()))
                        .collect(Collectors.toList()));
                weight = PrEPInitialScreeningReasons.verifiedOutcomeWeight(screening, outcome);
            }
        }

        // ANC can leave a previously projected submission in place on replay. Change only sync-owned evidence.
        String detailRow;
        ContentValues values = new ContentValues();
        try (Cursor rows = db.rawQuery("SELECT v.processed, v.pre_processed, v.visit_date, d.rowid,"
                + " d.details, d.preprocessed_type, d.preprocessed_details FROM visits v"
                + " LEFT JOIN visit_details d ON d.visit_id = v.visit_id AND d.visit_key = ?"
                + " WHERE v.base_entity_id = ? AND v.form_submission_id = ? AND v.visit_type = ? LIMIT 2",
                new String[]{PrEPScreeningWeightCriterion.FIELD, client, submission, PrEP_FOLLOWUP_VISIT})) {
            if (rows.getCount() != 1 || !rows.moveToFirst() || rows.getInt(0) != 1
                    || !rows.isNull(1) || rows.isNull(3)) {
                return;
            }
            String priorType = rows.getString(5);
            boolean syncOwned = PROJECTED_TYPE.equals(priorType);
            boolean valid = weight != null && weight.equals(rows.getString(4)) && !rows.isNull(2)
                    && PrEPScreeningHivHistory.clinicDay(rows.getLong(2))
                            .equals(PrEPScreeningHivHistory.clinicDay(event.getEventDate().getMillis()));
            if (priorType != null && !priorType.isEmpty() && !syncOwned
                    || (valid ? syncOwned && Objects.equals(encoded, rows.getString(6)) : !syncOwned)) {
                return;
            }
            detailRow = rows.getString(3);
            values.put("preprocessed_type", valid ? PROJECTED_TYPE : null);
            values.put("preprocessed_details", valid ? encoded : null);
        }
        if (db.update("visit_details", values, "rowid = ?", new String[]{detailRow}) != 1) {
            throw new IllegalStateException("Could not reconstruct the downloaded first PrEP Screening");
        }
    }
}
