package org.smartregister.chw.hf.sync;

import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import android.content.Context;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.DateTime;
import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningHivHistory;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.List;
import java.util.Objects;
import java.util.Set;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

/** Explicit next-visit actions. A reported loss alone never records a new collection. */
public final class PrEPCreatinineLoss {
    static final String LOST = "prep_crcl_confirmed_lost";
    static final String REPLACE = "prep_crcl_replacement_collected";
    static final String DAY = "prep_crcl_replacement_day";
    static final String ROUTE = "prep_crcl_loss_or_replacement_v1";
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

    /** The outer processing transaction owns both the ledger and its companion acknowledgement. */
    static boolean apply(SQLiteDatabase db, String client, String visit, String submission, LocalDate today,
                         String lost, String replacement, String rawDate, boolean localCollection) throws JSONException {
        return apply(db, client, visit, submission, today, lost, replacement, rawDate, localCollection, false);
    }

    static boolean apply(SQLiteDatabase db, String client, String visit, String submission, LocalDate today,
                         String lost, String replacement, String rawDate, boolean localCollection, boolean explicit)
            throws JSONException {
        lost = choice(lost);
        replacement = choice(replacement);
        PrEPCreatinineSpecimens.State original = validate(db, client, lost, replacement, rawDate, today, false, explicit);
        if (original == null || visit.equals(original.selection.sourceVisitId)) {
            throw new IllegalStateException("The loss or replacement lacks a separate selected visit");
        }
        if (localCollection && explicit && PrEPCreatinineSpecimens.isCurrent(db, original.selection)) {
            requireSinglePending(db, client, original.selection.revision);
        }
        String day = replacement == null ? null : PrEPCreatinineCapture.documentedDay(rawDate, today);
        if (day != null) {
            if (localCollection) {
                PrEPCreatinineSpecimens.validateLocalReplacement(db, original, visit, submission, day, explicit);
            }
            if (!explicit) {
                requireDistinctDay(original, day);
            }
        }
        PrEPCreatinineSpecimens.State loss = lost == null ? original
                : PrEPCreatinineSpecimens.markLost(db, original.selection);
        if (replacement != null) {
            PrEPCreatinineSpecimens.collectReplacement(db, loss.selection, visit, submission, visit + "-crcl",
                    day, localCollection, explicit);
        }
        return replacement == null;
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
        if (current && explicit) {
            requireSinglePending(db, client, revision);
        }
        if (replacement != null) {
            String day = PrEPCreatinineCapture.documentedDay(rawDate, today);
            if (day == null) {
                throw new IllegalArgumentException("Enter the documented date for the distinct replacement");
            }
        }
        return original;
    }

    private static void requireSinglePending(SQLiteDatabase db, String client, String revision) {
        List<PrEPCreatinineSpecimens.State> pending = PrEPCreatinineSpecimens.pending(db, client);
        if (pending.size() != 1 || !revision.equals(pending.get(0).selection.revision)) {
            throw new IllegalStateException("Pending creatinine specimens changed");
        }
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
