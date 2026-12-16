package org.smartregister.chw.hf.sync.utils;

import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.DateTime;
import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.List;
import java.util.Objects;
import java.util.Objects;
import java.util.Set;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

/** Explicit next-visit actions. A reported loss alone never records a new collection. */
public final class PrEPCreatinineLoss {
    static final String LOST = "prep_crcl_confirmed_lost";
    static final String REPLACE = "prep_crcl_replacement_collected";
    static final String DAY = "prep_crcl_replacement_day";
    public static final String ROUTE = "prep_crcl_loss_or_replacement_v1";
    private static final String OPERATIONS = "prep_creatinine_loss_operation";
    private static final String NONE = "none";

    private PrEPCreatinineLoss() {
    }

    static void clearDerivedActions(Event card, Set<String> changed) {
        changed.addAll(List.of(LOST, REPLACE, DAY));
        card.getObs().removeIf(obs -> LOST.equals(obs.getFormSubmissionField())
                || REPLACE.equals(obs.getFormSubmissionField()) || DAY.equals(obs.getFormSubmissionField()));
    }

    static void recordDisposition(SQLiteDatabase db, Event card, PrEPCreatinineSpecimens.State original,
                                  LocalDate today) {
        String replacement = PrEPCreatinineCapture.answer(card, PrEPCreatinineCapture.NEW_SAMPLE);
        if (!"yes".equals(replacement) && !"no".equals(replacement)) {
            throw new IllegalArgumentException("Record whether a new creatinine specimen was collected today");
        }
        String revision = original.selection.revision;
        PrEPCreatinineCapture.addCoded(card, LOST, revision);
        if ("yes".equals(replacement)) {
            PrEPCreatinineSpecimens.validateLocalReplacement(db, original, null, null, today.toString(), true);
            PrEPCreatinineCapture.addCoded(card, REPLACE, revision);
            PrEPCreatinineCapture.addCoded(card, DAY, formatCollectionDay(today.toString()));
        }
    }

    private static String caption(PrEPCreatinineSpecimens.State state) {
        String day = state.collectionDay == null ? "{{prep_crcl_collection_unknown_short}}"
                : formatCollectionDay(state.collectionDay);
        return day + " · " + state.selection.specimenId;
    }

    private static String formatCollectionDay(String day) {
        return DateTimeFormat.forPattern("dd-MM-yyyy").print(LocalDate.parse(day));
    }

    public static boolean hasAction(Event event) {
        return choice(PrEPCreatinineCapture.answer(event, LOST)) != null
                || choice(PrEPCreatinineCapture.answer(event, REPLACE)) != null;
    }

    static boolean hasAction(JSONObject event) throws JSONException {
        return choice(PrEPCreatinineRegistration.answer(event, LOST)) != null
                || choice(PrEPCreatinineRegistration.answer(event, REPLACE)) != null;
    }

    public static void validateSubmitted(SQLiteDatabase db, Event event, LocalDate today) throws JSONException {
        if (hasAction(event)) {
            if ("yes".equals(PrEPCreatinineCapture.answer(event, "tested_crcl"))) {
                throw new IllegalArgumentException("The creatinine visit contains conflicting specimen actions");
            }
            String lost = choice(PrEPCreatinineCapture.answer(event, LOST));
            String replacement = choice(PrEPCreatinineCapture.answer(event, REPLACE));
            String day = PrEPCreatinineCapture.answer(event, DAY);
            boolean explicit = verifyDisposition(PrEPCreatinineCapture.answer(event, PrEPCreatinineCapture.DISPOSITION),
                    PrEPCreatinineCapture.answer(event, PrEPCreatinineCapture.NEW_SAMPLE), lost, replacement, day, today);
            PrEPCreatinineSpecimens.State original = validate(db, event.getBaseEntityId(), lost, replacement, day,
                    today, true, explicit);
            validateNewReplacement(db, original, replacement, day, today, explicit);
        }
    }

    static PrEPCreatinineSpecimens.State validateEnqueue(SQLiteDatabase db, Visit visit, JSONObject primary) throws JSONException {
        if ("yes".equals(PrEPCreatinineRegistration.answer(primary, "tested_crcl"))) {
            throw new IllegalArgumentException("The creatinine visit contains conflicting specimen actions");
        }
        String lost = choice(PrEPCreatinineRegistration.answer(primary, LOST));
        String replacement = choice(PrEPCreatinineRegistration.answer(primary, REPLACE));
        String day = PrEPCreatinineRegistration.answer(primary, DAY);
        LocalDate today = PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime());
        boolean explicit = verifyDisposition(PrEPCreatinineRegistration.answer(primary, PrEPCreatinineCapture.DISPOSITION),
                PrEPCreatinineRegistration.answer(primary, PrEPCreatinineCapture.NEW_SAMPLE), lost, replacement, day, today);
        PrEPCreatinineSpecimens.State original = validate(db, visit.getBaseEntityId(), lost, replacement, day,
                today, true, explicit);
        validateNewReplacement(db, original, replacement, day, today, explicit);
        return original;
    }

    static boolean verifyDisposition(String disposition, String newSample, String lost, String replacement,
                                     String rawDate, LocalDate today) {
        if (disposition == null && newSample == null) {
            return false;
        }
        if (!"lost".equals(disposition) || lost == null
                || !("yes".equals(newSample) && lost.equals(replacement)
                        && formatCollectionDay(today.toString()).equals(rawDate)
                    || "no".equals(newSample) && replacement == null && rawDate == null)) {
            throw new IllegalArgumentException("Inconsistent creatinine loss or replacement disposition");
        }
        return true;
    }

    /** Keep the exact loss and optional replacement in the same write transaction. */
    static boolean apply(SQLiteDatabase db, String client, String visit, String submission, LocalDate today,
                         String lost, String replacement, String rawDate) throws JSONException {
        return apply(db, client, visit, submission, today, lost, replacement, rawDate, false);
    }

    static boolean apply(SQLiteDatabase db, String client, String visit, String submission, LocalDate today,
                         String lost, String replacement, String rawDate, boolean explicit)
            throws JSONException {
        lost = choice(lost);
        replacement = choice(replacement);
        db.beginTransactionNonExclusive();
        try {
            PrEPCreatinineSpecimens.State original = validate(db, client, lost, replacement, rawDate, today, false, explicit);
            if (original == null || visit.equals(original.selection.sourceVisitId)) {
                throw new IllegalStateException("The loss or replacement lacks a separate selected visit");
            }
            String day = replacement == null ? null : PrEPCreatinineCapture.documentedDay(rawDate, today);
            if (day != null && !explicit) {
                requireDistinctDay(original, day);
            }
            if (lost != null) {
                boolean firstLoss = PrEPCreatinineSpecimens.isCurrent(db, original.selection);
                if (firstLoss) {
                    PrEPCreatinineSpecimens.requireSinglePending(db, client, original.selection.revision);
                }
                bindLossOperation(db, original.selection, visit, submission, day, firstLoss, explicit);
            }
            PrEPCreatinineSpecimens.State loss = lost == null ? original
                    : PrEPCreatinineSpecimens.markLost(db, original.selection);
            if (replacement != null) {
                PrEPCreatinineSpecimens.collectReplacement(db, loss.selection, visit, submission, visit + "-crcl",
                        day, explicit);
            }
            db.setTransactionSuccessful();
            return replacement == null;
        } finally {
            db.endTransaction();
        }
    }

    private static void bindLossOperation(SQLiteDatabase db, PrEPCreatinineSpecimens.Selection original,
                                          String visit, String submission, String day, boolean firstLoss, boolean explicit) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + OPERATIONS + " (revision TEXT PRIMARY KEY NOT NULL,"
                + " visit_id TEXT NOT NULL, submission_id TEXT NOT NULL, replacement_day TEXT, explicit INTEGER NOT NULL)");
        try (Cursor operation = db.rawQuery("SELECT visit_id, submission_id, replacement_day FROM "
                + OPERATIONS + " WHERE revision = ?", new String[]{original.revision})) {
            if (operation.moveToFirst()) {
                if (!visit.equals(operation.getString(0)) || !submission.equals(operation.getString(1))
                        || !Objects.equals(day, operation.getString(2))) {
                    throw new IllegalStateException("A different submission already resolved the original creatinine specimen");
                }
                return;
            }
        }
        if (!firstLoss) {
            // Older ledger rows lack a loss operation ID. Only an already committed replacement can replay.
            if (day != null) {
                PrEPCreatinineSpecimens.State existing = PrEPCreatinineSpecimens.revision(db,
                        PrEPCreatinineSpecimens.original(original.clientId, visit, submission, visit + "-crcl"));
                if (existing == null || !original.specimenId.equals(existing.replacesSpecimen)
                        || !day.equals(existing.collectionDay)) {
                    throw new IllegalStateException("The earlier loss has no matching replacement to replay");
                }
            }
            return;
        }
        ContentValues operation = new ContentValues();
        operation.put("revision", original.revision);
        operation.put("visit_id", visit);
        operation.put("submission_id", submission);
        operation.put("replacement_day", day);
        operation.put("explicit", explicit ? 1 : 0);
        db.insertOrThrow(OPERATIONS, null, operation);
    }

    private static void requireLegacyReplacementAllowed(SQLiteDatabase db, PrEPCreatinineSpecimens.State loss) {
        if (loss.previousRevision == null) {
            return;
        }
        try (Cursor table = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
                new String[]{OPERATIONS})) {
            if (!table.moveToFirst()) {
                return;
            }
        }
        try (Cursor operation = db.rawQuery("SELECT 1 FROM " + OPERATIONS + " WHERE revision = ? AND explicit = 1",
                new String[]{loss.previousRevision})) {
            if (operation.moveToFirst()) {
                throw new IllegalStateException("The explicit loss already determined the replacement disposition");
            }
        }
    }

    private static void validateNewReplacement(SQLiteDatabase db, PrEPCreatinineSpecimens.State original,
            String replacement, String rawDate, LocalDate today, boolean explicit) {
        if (replacement != null) {
            String day = PrEPCreatinineCapture.documentedDay(rawDate, today);
            PrEPCreatinineSpecimens.validateLocalReplacement(db, original, null, null, day, explicit);
            if (!explicit) {
                requireDistinctDay(original, day);
            }
        }
    }

    private static void requireDistinctDay(PrEPCreatinineSpecimens.State original, String day) {
        if (Objects.equals(day, original.collectionDay)) {
            throw new IllegalArgumentException("Enter the documented date for the distinct replacement");
        }
    }

    public static void showHistory(JSONObject form, SQLiteDatabase db, Visit visit, Event saved, Context context)
            throws JSONException {
        String lost = choice(PrEPCreatinineCapture.answer(saved, LOST));
        String replacement = choice(PrEPCreatinineCapture.answer(saved, REPLACE));
        if (lost == null && replacement == null) {
            PrEPCreatinineSpecimens.State existing = PrEPCreatinineSpecimens.find(db, visit.getBaseEntityId(),
                    visit.getVisitId(), visit.getFormSubmissionId(), visit.getVisitId() + "-crcl");
            if (existing != null && existing.status == PrEPCreatinineSpecimens.Status.LOST) {
                addNote(form, LOST, caption(existing), context);
            }
            return;
        }
        PrEPCreatinineSpecimens.State original = PrEPCreatinineSpecimens.revision(db, visit.getBaseEntityId(),
                lost == null ? replacement : lost);
        if (original != null && lost != null) {
            addNote(form, LOST, caption(original), context);
        }
        if (replacement != null) {
            PrEPCreatinineSpecimens.State collected = PrEPCreatinineSpecimens.find(db, visit.getBaseEntityId(),
                    visit.getVisitId(), visit.getFormSubmissionId(), visit.getVisitId() + "-crcl");
            if (collected != null && original != null && original.selection.specimenId.equals(collected.replacesSpecimen)) {
                addNote(form, REPLACE, caption(collected), context);
            }
        }
    }

    private static void addNote(JSONObject form, String key, String value, Context context) throws JSONException {
        JSONObject template = new JSONObject().put("properties_file_name", "prep_screening")
                .put("text", "{{" + key + "_history}} · " + value);
        String label = new JSONObject(NativeFormLangUtils.getTranslatedString(template.toString(), context))
                .getString("text");
        form.getJSONObject("step1").getJSONArray("fields").put(new JSONObject().put("key", key + "_history")
                .put("type", "toaster_notes").put("toaster_type", "info").put("text", label));
    }

    private static PrEPCreatinineSpecimens.State validate(SQLiteDatabase db, String client, String lost,
            String replacement, String rawDate, LocalDate today, boolean current, boolean explicit) throws JSONException {
        if (lost == null && replacement == null) {
            return null;
        }
        if (lost != null && replacement != null && !lost.equals(replacement)) {
            throw new IllegalArgumentException("Select the same original specimen for loss and replacement");
        }
        String revision = lost == null ? replacement : lost;
        PrEPCreatinineSpecimens.State original = PrEPCreatinineSpecimens.revision(db, client, revision);
        PrEPCreatinineSpecimens.Status expected = lost == null ? PrEPCreatinineSpecimens.Status.LOST
                : PrEPCreatinineSpecimens.Status.PENDING;
        if (original == null || original.status != expected || !eligibleSource(db, original, today, explicit)
                || current && !PrEPCreatinineSpecimens.isCurrent(db, original.selection)) {
            throw new IllegalStateException("The original creatinine specimen changed");
        }
        if (current && lost != null) {
            PrEPCreatinineSpecimens.requireSinglePending(db, client, revision);
        }
        if (lost == null) {
            requireLegacyReplacementAllowed(db, original);
        }
        if (replacement != null) {
            String day = PrEPCreatinineCapture.documentedDay(rawDate, today);
            if (day == null) {
                throw new IllegalArgumentException("Enter the documented date for the distinct replacement");
            }
        }
        return original;
    }

    private static boolean eligibleSource(SQLiteDatabase db, PrEPCreatinineSpecimens.State row, LocalDate today,
                                          boolean explicit) {
        try {
            JSONObject original = PrEPCreatinineRegistration.storedEvent(db, row.selection.sourceSubmissionId,
                    row.selection.clientId, PrEP_FOLLOWUP_VISIT);
            LocalDate sourceDay = PrEPScreeningHivHistory.clinicDay(DateTime.parse(original.getString("eventDate")).getMillis());
            return sourceDay.isBefore(today) || explicit && sourceDay.equals(today);
        } catch (IllegalStateException | IllegalArgumentException | JSONException unavailable) {
            return false;
        }
    }

    static String choice(String value) {
        return value == null || value.isEmpty() || NONE.equals(value) ? null : value;
    }
}
