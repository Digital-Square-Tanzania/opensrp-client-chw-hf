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

import java.util.Collections;
import java.util.Objects;
import java.util.Set;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

/** Explicit next-visit actions. A reported loss alone never records a new collection. */
public final class PrEPCreatinineLoss {
    static final String LOST = "prep_crcl_confirmed_lost";
    static final String REPLACE = "prep_crcl_replacement_collected";
    static final String DAY = "prep_crcl_replacement_day";
    static final String ROUTE = "prep_crcl_loss_or_replacement_v1";
    private static final String NONE = "none";

    private PrEPCreatinineLoss() {
    }

    public static void prepare(JSONObject form, SQLiteDatabase db, String client, LocalDate today, Context context)
            throws JSONException {
        JSONArray fields = form.getJSONObject("step1").getJSONArray("fields");
        JSONArray lost = new JSONArray();
        JSONArray replacement = new JSONArray();
        for (PrEPCreatinineSpecimens.State state : PrEPCreatinineSpecimens.pending(db, client)) {
            if (before(db, state, today)) {
                JSONObject option = specimenOption(state, context);
                lost.put(option);
                replacement.put(option);
            }
        }
        for (PrEPCreatinineSpecimens.State state : PrEPCreatinineSpecimens.unreplacedLosses(db, client)) {
            if (before(db, state, today)) {
                replacement.put(specimenOption(state, context));
            }
        }
        form.getJSONObject("global").put("prep_crcl_loss_options", lost.length() > 0)
                .put("prep_crcl_replacement_options", replacement.length() > 0);
        attach(fields, LOST, lost, context);
        attach(fields, REPLACE, replacement, context);
    }

    private static void attach(JSONArray fields, String key, JSONArray options, Context context) throws JSONException {
        JSONObject field = getFieldJSONObject(fields, key);
        if (field != null && options.length() > 0) {
            // These options are added after the Screening form has been translated.
            options.put(option(NONE, PrEPCreatinineCapture.translated(context, "prep_crcl_no_specimen_action")));
            field.put("options", options);
        }
    }

    private static JSONObject option(String key, String text) throws JSONException {
        return new JSONObject().put("key", key).put("text", text)
                .put("openmrs_entity", "concept").put("openmrs_entity_id", key);
    }

    private static JSONObject specimenOption(PrEPCreatinineSpecimens.State state, Context context)
            throws JSONException {
        String text = state.collectionDay == null
                ? PrEPCreatinineCapture.translated(context, "prep_crcl_collection_unknown_short")
                : formatCollectionDay(state.collectionDay);
        return option(state.selection.revision, text);
    }

    private static String caption(PrEPCreatinineSpecimens.State state) {
        String day = state.collectionDay == null ? "{{prep_crcl_collection_unknown_short}}"
                : formatCollectionDay(state.collectionDay);
        return day + " · " + state.selection.specimenId;
    }

    private static String formatCollectionDay(String day) {
        return DateTimeFormat.forPattern("dd-MM-yyyy").print(LocalDate.parse(day));
    }

    public static void prepareSave(Event card, JSONObject prepared, Set<String> changed, SQLiteDatabase db,
                                   LocalDate today) throws JSONException {
        String lost = choice(PrEPCreatinineCapture.answer(card, LOST));
        String replacement = choice(PrEPCreatinineCapture.answer(card, REPLACE));
        String day = PrEPCreatinineCapture.answer(card, DAY);
        changed.add(LOST);
        changed.add(REPLACE);
        changed.add(DAY);
        card.getObs().removeIf(obs -> (LOST.equals(obs.getFormSubmissionField()) && lost == null)
                || (REPLACE.equals(obs.getFormSubmissionField()) && replacement == null)
                || (DAY.equals(obs.getFormSubmissionField()) && replacement == null));
        if (lost == null && replacement == null) {
            return;
        }
        JSONArray fields = prepared.getJSONObject("step1").getJSONArray("fields");
        requireOffered(fields, LOST, lost);
        requireOffered(fields, REPLACE, replacement);
        if ("yes".equals(PrEPCreatinineCapture.answer(card, "tested_crcl"))) {
            throw new IllegalArgumentException("Confirm the specimen action separately from entering a returned result");
        }
        PrEPCreatinineSpecimens.State original = validate(db, card.getBaseEntityId(), lost, replacement, day, today, true);
        validateNewReplacement(db, original, replacement, day, today, null, null);
    }

    private static void requireOffered(JSONArray fields, String key, String choice) throws JSONException {
        if (choice == null) {
            return;
        }
        JSONObject field = getFieldJSONObject(fields, key);
        JSONArray options = field == null ? null : field.optJSONArray("options");
        for (int i = 0; options != null && i < options.length(); i++) {
            if (choice.equals(options.getJSONObject(i).optString("key"))) {
                return;
            }
        }
        throw new IllegalStateException("The creatinine specimen was not offered on this visit");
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
            String replacement = choice(PrEPCreatinineCapture.answer(event, REPLACE));
            String day = PrEPCreatinineCapture.answer(event, DAY);
            PrEPCreatinineSpecimens.State original = validate(db, event.getBaseEntityId(),
                    choice(PrEPCreatinineCapture.answer(event, LOST)), replacement, day, today, true);
            validateNewReplacement(db, original, replacement, day, today, null, null);
        }
    }

    static PrEPCreatinineSpecimens.State validateEnqueue(SQLiteDatabase db, Visit visit, JSONObject primary) throws JSONException {
        if ("yes".equals(PrEPCreatinineRegistration.answer(primary, "tested_crcl"))) {
            throw new IllegalArgumentException("The creatinine visit contains conflicting specimen actions");
        }
        String replacement = choice(PrEPCreatinineRegistration.answer(primary, REPLACE));
        String day = PrEPCreatinineRegistration.answer(primary, DAY);
        LocalDate today = PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime());
        PrEPCreatinineSpecimens.State original = validate(db, visit.getBaseEntityId(),
                choice(PrEPCreatinineRegistration.answer(primary, LOST)), replacement, day, today, true);
        validateNewReplacement(db, original, replacement, day, today, null, null);
        return original;
    }

    /** The outer processing transaction owns both the ledger and its companion acknowledgement. */
    static boolean apply(SQLiteDatabase db, String client, String visit, String submission, LocalDate today,
                         String lost, String replacement, String rawDate, boolean localCollection) throws JSONException {
        lost = choice(lost);
        replacement = choice(replacement);
        PrEPCreatinineSpecimens.State original = validate(db, client, lost, replacement, rawDate, today, false);
        if (original == null || visit.equals(original.selection.sourceVisitId)) {
            throw new IllegalStateException("The loss or replacement lacks a separate selected visit");
        }
        String day = replacement == null ? null : PrEPCreatinineCapture.documentedDay(rawDate, today);
        if (day != null) {
            if (localCollection) {
                PrEPCreatinineSpecimens.validateLocalReplacement(db, original, visit, submission, day);
            }
            requireDistinctDay(original, day);
        }
        PrEPCreatinineSpecimens.State loss = lost == null ? original
                : PrEPCreatinineSpecimens.markLost(db, original.selection);
        if (replacement != null) {
            PrEPCreatinineSpecimens.collectReplacement(db, loss.selection, visit, submission, visit + "-crcl",
                    day, localCollection);
        }
        return replacement == null;
    }

    private static void validateNewReplacement(SQLiteDatabase db, PrEPCreatinineSpecimens.State original,
            String replacement, String rawDate, LocalDate today, String visit, String submission) {
        if (replacement != null) {
            String day = PrEPCreatinineCapture.documentedDay(rawDate, today);
            PrEPCreatinineSpecimens.validateLocalReplacement(db, original, visit, submission, day);
            requireDistinctDay(original, day);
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
            String replacement, String rawDate, LocalDate today, boolean current) throws JSONException {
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
        if (original == null || original.status != expected || !before(db, original, today)
                || current && !PrEPCreatinineSpecimens.isCurrent(db, original.selection)) {
            throw new IllegalStateException("The original creatinine specimen changed");
        }
        if (replacement != null) {
            String day = PrEPCreatinineCapture.documentedDay(rawDate, today);
            if (day == null) {
                throw new IllegalArgumentException("Enter the documented date for the distinct replacement");
            }
        }
        return original;
    }

    private static boolean before(SQLiteDatabase db, PrEPCreatinineSpecimens.State row, LocalDate today)
            throws JSONException {
        try {
            JSONObject original = PrEPCreatinineRegistration.storedEvent(db, row.selection.sourceSubmissionId,
                    row.selection.clientId, PrEP_FOLLOWUP_VISIT);
            return PrEPScreeningHivHistory.clinicDay(DateTime.parse(original.getString("eventDate")).getMillis())
                    .isBefore(today);
        } catch (IllegalStateException | IllegalArgumentException | JSONException unavailable) {
            return false;
        }
    }

    static String choice(String value) {
        return value == null || value.isEmpty() || NONE.equals(value) ? null : value;
    }
}
