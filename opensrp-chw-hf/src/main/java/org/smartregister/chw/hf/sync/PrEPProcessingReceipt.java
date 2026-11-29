package org.smartregister.chw.hf.sync;

import android.content.ContentValues;
import android.database.Cursor;

import org.joda.time.LocalDate;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.hf.actionhelper.prep.PrEPLenStockOut;
import org.smartregister.chw.hf.actionhelper.prep.PrEPMedicineAdmission;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningInjectableRestriction;
import org.smartregister.chw.hf.actionhelper.prep.PrEPSuppliedAppointment;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.repository.VisitRepository.PrEPVisitDay;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.PrEPVisitsUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.smartregister.chw.kvp.domain.VisitDetail;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

public final class PrEPProcessingReceipt implements PrEPVisitsUtil.ProcessingReceipt {
    private static final String TABLE = "prep_processing_receipt";
    private static final String EXACT_VISIT = "v.visit_id = r.visit_id AND v.base_entity_id = r.client_id"
            + " AND v.visit_type = r.encounter AND v.form_submission_id = r.primary_id";
    private static final String CURRENT = "EXISTS (SELECT 1 FROM " + VisitRepository.VISIT_TABLE
            + " v WHERE " + EXACT_VISIT + ")";
    private static final String SCOPE = "r.client_id = ? AND r.encounter = ? AND r.visit_id = ? AND r.primary_id = ?";

    @Override
    public void record(SQLiteDatabase db, Visit visit, List<org.smartregister.clientandeventmodel.Event> events) {
        // Called within the transaction that persists the queued events and consumes the stage.
        org.smartregister.clientandeventmodel.Event primary = events.get(0);
        boolean stockOut = PrEPLenStockOut.claimsNoSupply(primary);
        boolean elapsed = PrEPSuppliedAppointment.hasElapsedAdmissionMarker(primary)
                || PrEPSuppliedAppointment.hasElapsedAdmissionMarker(
                        new com.google.gson.Gson().fromJson(visit.getJson(), org.smartregister.clientandeventmodel.Event.class));
        Map<String, List<VisitDetail>> details = KvpLibrary.getInstance().visitDetailsRepository()
                .getPrEPVisitDetails(visit.getVisitId()).stream().collect(java.util.stream.Collectors.groupingBy(
                        VisitDetail::getVisitKey));
        PrEPMedicineAdmission admission = PrEPMedicineAdmission.read(visit, primary, details);
        if (elapsed) {
            PrEPSuppliedAppointment.verifyElapsedProcessing(visit, details, primary);
        }
        if (stockOut) {
            LocalDate day = admission == null
                    ? PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime()) : admission.clinicDay;
            boolean accepted = admission == null ? !PrEPScreeningInjectableRestriction.verifiedReasons(
                    KvpLibrary.getInstance().visitRepository(), visit, details, visit.getBaseEntityId(),
                    visit.getVisitId(), visit.getFormSubmissionId(), day).isEmpty() : admission.injectableOnly;
            PrEPLenStockOut.requireVerified(primary, accepted, day, details);
            PrEPSuppliedAppointment appointment = PrEPSuppliedAppointment.evaluateSavedDraft(visit, details,
                    visit.getBaseEntityId(), visit.getVisitId(), visit.getFormSubmissionId(), day,
                    PrEPLenStockOut.evidence(visit, primary, details, accepted, day));
            if (appointment == null || !appointment.hasSavedDate()) {
                throw new IllegalStateException("The submitted stock-out referral or appointment changed");
            }
        }
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE + " (item_id TEXT PRIMARY KEY NOT NULL,"
                + " client_id TEXT NOT NULL, encounter TEXT NOT NULL, visit_id TEXT NOT NULL,"
                + " primary_id TEXT NOT NULL, event_type TEXT NOT NULL, position INTEGER NOT NULL,"
                + " succeeded INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE INDEX IF NOT EXISTS prep_processing_receipt_visit ON " + TABLE
                + " (client_id, encounter, visit_id, primary_id, position)");
        int position = 0;
        for (org.smartregister.clientandeventmodel.Event event : events) {
            ContentValues values = new ContentValues();
            values.put("item_id", event.getFormSubmissionId());
            values.put("client_id", visit.getBaseEntityId());
            values.put("encounter", visit.getVisitType());
            values.put("visit_id", visit.getVisitId());
            values.put("primary_id", visit.getFormSubmissionId());
            values.put("event_type", event.getEventType());
            values.put("position", position++);
            db.insertOrThrow(TABLE, null, values);
        }
    }

    @Override
    public boolean hasCreatinineTransition(Visit visit) {
        try {
            return PrEPCreatinineLoss.hasAction(new org.json.JSONObject(visit.getJson()));
        } catch (org.json.JSONException e) {
            throw new IllegalStateException("Cannot read the selected creatinine actions", e);
        }
    }

    @Override
    public org.smartregister.clientandeventmodel.Event prepareCreatinineCompanion(SQLiteDatabase db, Visit visit,
            org.smartregister.clientandeventmodel.Event companion) {
        return PrEPCreatinineRegistration.prepareCompanion(db, visit, companion);
    }

    @Override
    public List<String> unfinished(SQLiteDatabase db) {
        List<String> ids = new ArrayList<>();
        if (hasTable(db)) {
            try (Cursor rows = db.rawQuery("SELECT item_id FROM " + TABLE
                    + " r WHERE r.succeeded = 0 AND " + CURRENT + " ORDER BY r.rowid", null)) {
                while (rows.moveToNext()) {
                    ids.add(rows.getString(0));
                }
            }
        }
        return ids;
    }

    public static Set<String> unfinishedPrEPVisits(SQLiteDatabase db, String clientId) {
        Set<String> submissions = new HashSet<>();
        if (hasTable(db)) {
            try (Cursor rows = db.rawQuery("SELECT DISTINCT primary_id FROM " + TABLE
                    + " r WHERE r.client_id = ? AND r.encounter = ? AND r.succeeded = 0 AND " + CURRENT,
                    new String[]{clientId, PrEP_FOLLOWUP_VISIT})) {
                while (rows.moveToNext()) {
                    submissions.add(rows.getString(0));
                }
            }
        }
        return submissions;
    }

    public static boolean isComplete(SQLiteDatabase db, String clientId, PrEPVisitDay selected) {
        if (selected.getVisitId() == null || selected.getFormSubmissionId() == null || !hasTable(db)) {
            return false;
        }
        try (Cursor row = db.rawQuery("SELECT MIN(succeeded) FROM " + TABLE + " r WHERE "
                + SCOPE + " AND " + CURRENT,
                new String[]{clientId, PrEP_FOLLOWUP_VISIT, selected.getVisitId(), selected.getFormSubmissionId()})) {
            return row.moveToFirst() && row.getInt(0) == 1;
        }
    }

    static boolean process(SQLiteDatabase db, org.smartregister.domain.Event event, Projection project,
                           Runnable acknowledge) throws Exception {
        if (event.getFormSubmissionId() == null || !hasTable(db)) {
            return false;
        }
        db.beginTransactionNonExclusive();
        try {
            boolean alreadyAppliedOrReplaced;
            boolean waitsForEarlierItem;
            try (Cursor row = db.rawQuery("SELECT r.client_id, r.event_type, r.succeeded, " + CURRENT
                    + ", EXISTS (SELECT 1 FROM " + TABLE + " earlier WHERE earlier.client_id = r.client_id"
                    + " AND earlier.encounter = r.encounter AND earlier.visit_id = r.visit_id"
                    + " AND earlier.primary_id = r.primary_id AND earlier.position < r.position"
                    + " AND earlier.succeeded = 0) FROM " + TABLE + " r WHERE r.item_id = ?",
                    new String[]{event.getFormSubmissionId()})) {
                if (!row.moveToFirst()) {
                    db.setTransactionSuccessful();
                    return false;
                }
                if (!row.getString(0).equals(event.getBaseEntityId()) || !row.getString(1).equals(event.getEventType())) {
                    throw new IllegalStateException("The event does not match its PrEP processing receipt");
                }
                alreadyAppliedOrReplaced = row.getInt(2) == 1 || row.getInt(3) == 0;
                waitsForEarlierItem = row.getInt(4) != 0;
            }
            if (alreadyAppliedOrReplaced) {
                acknowledge.run();
            } else if (!waitsForEarlierItem) {
                project.run();
                ContentValues success = new ContentValues();
                success.put("succeeded", 1);
                if (db.update(TABLE, success, "item_id = ?", new String[]{event.getFormSubmissionId()}) != 1) {
                    throw new IllegalStateException("Could not record successful PrEP processing");
                }
            }
            db.setTransactionSuccessful();
            return true;
        } finally {
            db.endTransaction();
        }
    }

    static boolean hasProjection(SQLiteDatabase db, org.smartregister.domain.Event event, String table) {
        String client = event.getBaseEntityId();
        if (Constants.TABLES.PrEP_REGISTER.equals(table)) {
            try (Cursor row = db.rawQuery("SELECT 1 FROM " + table + " WHERE base_entity_id = ? AND is_closed = 1",
                    new String[]{client})) {
                return row.moveToFirst();
            }
        }
        String submissionColumn = "ec_prep_followup".equals(table) ? "base_entity_id" : "form_submission_id";
        try (Cursor row = db.rawQuery("SELECT 1 FROM " + table + " WHERE entity_id = ? AND " + submissionColumn + " = ?",
                new String[]{client, event.getFormSubmissionId()})) {
            return row.moveToFirst();
        }
    }

    @FunctionalInterface
    interface Projection {
        void run() throws Exception;
    }

    private static boolean hasTable(SQLiteDatabase db) {
        try (Cursor row = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
                new String[]{TABLE})) {
            return row.moveToFirst();
        }
    }
}
