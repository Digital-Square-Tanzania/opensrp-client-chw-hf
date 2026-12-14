package org.smartregister.chw.hf.sync.utils;

import android.content.Context;

import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineTiming;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.PrEPDiabetesScreening;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Collections;
import java.util.Set;

import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

/** The saved Initiation observation refers to an immutable result revision on its original specimen. */
public final class PrEPCreatinineInitiation {
    public static final String LINK = "prep_crcl_confirmed_result_revision";
    private static final String INTENT = "prep_crcl_use_earlier_result";
    private static final String CHOICE = "prep_crcl_select_earlier_result";
    private static final String GLOBAL = "prep_crcl_earlier_results_available";

    private PrEPCreatinineInitiation() {
    }

    public static void prepare(JSONObject form, VisitRepository visits, Visit draft, Event exactDraft, long cutoff)
            throws JSONException {
        PrEPCreatinineReuse.validateReuse(visits, draft, exactDraft, cutoff);
        if (PrEPCreatinineReuse.managesSavedScreening(visits, draft, exactDraft, cutoff)
                || !hasVerifiedAbsence(visits, draft)) {
            return;
        }
        SQLiteDatabase db = visits.getReadableDatabase();
        JSONArray choices = new JSONArray();
        String saved = PrEPCreatinineCapture.answer(exactDraft, LINK);
        boolean savedStillSelectable = false;
        for (PrEPCreatinineSpecimens.State state : PrEPCreatinineSpecimens.results(db, draft.getBaseEntityId())) {
            if (eligible(state, draft.getVisitId(), cutoff)) {
                String revision = state.selection.revision;
                choices.put(new JSONObject().put("key", revision).put("text", display(state))
                        .put("openmrs_entity", "concept").put("openmrs_entity_id", revision));
                savedStillSelectable |= revision.equals(saved);
            }
        }
        if (choices.length() == 0) {
            return;
        }
        form.getJSONObject("global").put(GLOBAL, true);
        JSONArray fields = form.getJSONObject("step2").getJSONArray("fields");
        JSONObject selection = getFieldJSONObject(fields, CHOICE);
        selection.put("options", choices);
        if (savedStillSelectable) {
            getFieldJSONObject(fields, INTENT).put("value", "yes");
            selection.put("value", saved);
        }
    }

    public static void apply(Event card, JSONObject prepared, VisitRepository visits, Visit exactDraft, long cutoff,
                             Set<String> changed) throws JSONException {
        String intent = PrEPCreatinineCapture.answer(card, INTENT);
        String revision = PrEPCreatinineCapture.answer(card, CHOICE);
        // Presentation fields do not belong in the visit event.
        card.getObs().removeIf(obs -> INTENT.equals(obs.getFormSubmissionField())
                || CHOICE.equals(obs.getFormSubmissionField()) || LINK.equals(obs.getFormSubmissionField()));
        if (!"initiated".equals(PrEPCreatinineCapture.answer(card, "prep_status"))) {
            changed.add(LINK);
            return;
        }
        if (!prepared.getJSONObject("global").optBoolean(GLOBAL)) {
            if (intent != null || revision != null) {
                throw new IllegalStateException("The earlier creatinine result selection is unavailable");
            }
            return;
        }
        if (!"yes".equals(intent)) {
            if (revision != null || intent != null && !"no".equals(intent)) {
                throw new IllegalArgumentException("The earlier creatinine result was not confirmed");
            }
            if ("no".equals(intent)) {
                changed.add(LINK);
            }
            return;
        }
        if (revision == null || !hasVerifiedAbsence(visits, exactDraft)) {
            throw new IllegalArgumentException("Select and confirm the exact earlier creatinine result");
        }
        JSONObject options = getFieldJSONObject(prepared.getJSONObject("step2").getJSONArray("fields"), CHOICE);
        if (!offered(options.getJSONArray("options"), revision)
                || verifiedCurrentResult(visits.getReadableDatabase(), exactDraft.getBaseEntityId(),
                        exactDraft.getVisitId(), cutoff, revision) == null) {
            throw new IllegalStateException("The selected earlier creatinine result changed");
        }
        changed.add(LINK);
        card.addObs(new Obs().withFormSubmissionField(LINK).withFieldCode(LINK).withFieldType("formsubmissionField")
                .withFieldDataType("text").withParentCode("").withValue(revision)
                .withHumanReadableValues(Collections.emptyList()));
    }

    public static void validateSubmit(Event event, VisitRepository visits, Visit exactDraft, long cutoff) {
        PrEPCreatinineReuse.validateReuse(visits, exactDraft, event, cutoff);
        String revision = PrEPCreatinineCapture.answer(event, LINK);
        if (revision != null && (!"initiated".equals(PrEPCreatinineCapture.answer(event, "prep_status"))
                || !hasVerifiedAbsence(visits, exactDraft)
                || verifiedCurrentResult(visits.getReadableDatabase(), exactDraft.getBaseEntityId(),
                        exactDraft.getVisitId(), cutoff, revision) == null)) {
            throw new IllegalStateException("Confirm the exact earlier creatinine result again before Submit");
        }
    }

    public static void showHistory(JSONObject form, SQLiteDatabase db, Event exactEvent, Context context)
            throws JSONException {
        if (exactEvent == null) {
            return;
        }
        String link = PrEPCreatinineCapture.answer(exactEvent, LINK);
        PrEPCreatinineSpecimens.State saved = link == null ? null
                : PrEPCreatinineSpecimens.revision(db, exactEvent.getBaseEntityId(), link);
        if (saved == null || saved.status != PrEPCreatinineSpecimens.Status.RESULT || saved.collectionDay == null) {
            return;
        }
        JSONObject template = new JSONObject().put("properties_file_name", "prep_initiation")
                .put("text", "{{prep_crcl_confirmed_earlier_result}}");
        String label = new JSONObject(NativeFormLangUtils.getTranslatedString(template.toString(), context))
                .getString("text");
        form.getJSONObject("step2").getJSONArray("fields").put(new JSONObject()
                .put("key", "prep_crcl_confirmed_earlier_result_note").put("type", "toaster_notes")
                .put("toaster_type", "info").put("text", label + " · " + display(saved)));
    }

    static PrEPCreatinineSpecimens.State verifiedCurrentResult(SQLiteDatabase db, String client, String initiationVisit,
                                                                long cutoff, String revision) {
        if (revision == null) {
            return null;
        }
        PrEPCreatinineSpecimens.State state = PrEPCreatinineSpecimens.revision(db, client, revision);
        if (!eligible(state, initiationVisit, cutoff)) {
            return null;
        }
        PrEPCreatinineSpecimens.Selection origin = state.selection;
        PrEPCreatinineSpecimens.State current = PrEPCreatinineSpecimens.find(
                db, client, origin.sourceVisitId, origin.sourceSubmissionId, origin.specimenId);
        return current != null && revision.equals(current.selection.revision) ? state : null;
    }

    static PrEPScreeningCreatinineTiming.Result linkedTiming(SQLiteDatabase db, String client, String confirmation,
            LocalDate clinicDay, Boolean diabetes, boolean clinicianDirected) {
        PrEPCreatinineSpecimens.State linked = confirmation == null ? null
                : PrEPCreatinineSpecimens.revision(db, client, confirmation);
        boolean normal = linked != null && linked.status == PrEPCreatinineSpecimens.Status.RESULT
                && linked.resultSource != null && linked.collectionDay != null
                && "at_least_60".equals(linked.resultSource.outcome);
        LocalDate recorded = normal ? LocalDate.parse(linked.collectionDay) : null;
        return PrEPScreeningCreatinineTiming.evaluate(recorded, clinicDay, diabetes, normal && !clinicianDirected);
    }

    private static boolean eligible(PrEPCreatinineSpecimens.State state, String initiationVisit, long cutoff) {
        return state != null && state.status == PrEPCreatinineSpecimens.Status.RESULT && state.resultSource != null
                && state.collectionDay != null && state.resultSource.recordedAt < cutoff
                && !state.resultSource.visitId.equals(initiationVisit) && !state.selection.sourceVisitId.equals(initiationVisit)
                && !LocalDate.parse(state.collectionDay).isAfter(PrEPScreeningHivHistory.clinicDay(cutoff))
                && "at_least_60".equals(state.resultSource.outcome);
    }

    private static String display(PrEPCreatinineSpecimens.State state) {
        return state.clearance + " mL/min · " + DateTimeFormat.forPattern("dd-MM-yyyy")
                .print(LocalDate.parse(state.collectionDay)) + " · " + state.selection.specimenId;
    }

    private static boolean offered(JSONArray options, String revision) throws JSONException {
        for (int i = 0; i < options.length(); i++) {
            if (revision.equals(options.getJSONObject(i).optString("key"))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasVerifiedAbsence(VisitRepository visits, Visit selected) {
        PrEPDiabetesScreening.Assessment reading = PrEPDiabetesScreening.readDraft(visits, selected);
        return reading != null && Boolean.FALSE.equals(reading.diabetesContext);
    }
}
