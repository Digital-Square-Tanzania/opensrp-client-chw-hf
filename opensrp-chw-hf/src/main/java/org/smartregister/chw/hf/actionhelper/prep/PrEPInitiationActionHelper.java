package org.smartregister.chw.hf.actionhelper.prep;

import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPExternalHistory;
import static com.vijay.jsonwizard.constants.JsonFormConstants.TYPE;
import static com.vijay.jsonwizard.constants.JsonFormConstants.VALUE;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart.ALTERNATE_STATUS;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart.CONTINUING;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart.DISCONTINUED_QUIT;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart.INITIATED;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart.NOT_INITIATED;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart.PRIMARY_STATUS;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart.RETURNING_CLIENT;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart.RE_START;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart.STATUS;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart.VISITED_ANOTHER_FACILITY;

import android.content.Context;

import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTimeZone;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.core.utils.CoreJsonFormUtils;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInjectionSiteSideEffects;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningPriorSupply;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.dao.HfKvpDao;
import org.smartregister.chw.hf.dao.PrEPSavedFollowUp;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.dao.KvpDao;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.family.util.JsonFormUtils;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import timber.log.Timber;

public class PrEPInitiationActionHelper implements BaseKvpVisitAction.KvpVisitActionHelper {

    public static final String SIDE_EFFECTS = "prep_side_effects";
    public static final String LEN_ONLY_OPTION = "requires_prep_len";
    public static final String NOT_INITIATED_REASONS = "reasons_not_initiating_prep";
    public static final String NOT_INITIATED_OTHER_REASON = "other_reason_not_initiating_prep";
    public static final List<String> NOT_INITIATED_REASON_OPTIONS =
            List.of("out_of_stock", "not_ready_to_start", "continue_with_counselling", "other");

    private static final String ORDINARY_SIDE_EFFECTS = "prep_ordinary_side_effects";
    private static final String CURRENT_MEDICINE = "prep_verified_current_medicine";
    private static final String ALLERGY = "prep_medicine_allergy";
    private static final String ALLERGY_MEDICINES = "prep_allergy_medicines";
    private static final String ALLERGY_OTHER = "prep_allergy_other_medicine";
    private static final String OTHER = "other";
    private static final List<String> MEDICINE_OPTIONS = Arrays.asList("tdf_ftc", "len", OTHER);
    private static final Pattern NON_WHITESPACE = Pattern.compile("[^\\p{javaWhitespace}\\p{Z}\\u0085]");

    private final String prepVisitStatus;
    private final String baseEntityId;
    private final String visitId;
    private final String submissionId;
    private final String openedDay;
    private final boolean historyEdit;
    private final Event allergySource;
    private Map<String, List<VisitDetail>> details;
    private String prep_status;
    private String jsonPayload;

    public PrEPInitiationActionHelper(String baseEntityId, String prepVisitStatus, String visitId,
                                     String submissionId, String openedDay, boolean historyEdit) {
        this(baseEntityId, prepVisitStatus, visitId, submissionId, openedDay, historyEdit, null);
    }

    public PrEPInitiationActionHelper(String baseEntityId, String prepVisitStatus, String visitId,
                                     String submissionId, String openedDay, boolean historyEdit, Event allergySource) {
        this.baseEntityId = baseEntityId;
        this.prepVisitStatus = prepVisitStatus;
        this.visitId = visitId;
        this.submissionId = submissionId;
        this.openedDay = openedDay;
        this.historyEdit = historyEdit;
        this.allergySource = allergySource;
    }

    public static void prepareSideEffectEligibility(JSONObject form, VisitRepository repository, Visit selected,
                                                   long asOf) throws JSONException {
        JSONObject global = form.getJSONObject("global");
        global.put(ORDINARY_SIDE_EFFECTS, true);
        global.remove(CURRENT_MEDICINE);
        if (selected != null) {
            try {
                String rawMedicine = PrEPScreeningPriorSupply.currentMedicine(repository.getReadableDatabase(),
                        selected.getBaseEntityId(), selected.getVisitId(), selected.getFormSubmissionId(),
                        asOf, DateTimeZone.forID("Africa/Dar_es_Salaam"));
                global.put(CURRENT_MEDICINE, PrEPDispensing.clinicalMedicine(rawMedicine));
            } catch (RuntimeException e) {
                Timber.d("PrEP current supply unavailable (%s)", e.getClass().getSimpleName());
            }
        }
    }

    public static boolean isOrdinaryInitiationForm(JSONObject form) {
        if (form == null || !"PrEP Initiation".equals(form.optString("encounter_type"))) {
            return false;
        }
        JSONObject global = form.optJSONObject("global");
        return global != null && global.optBoolean(ORDINARY_SIDE_EFFECTS);
    }

    public static boolean allowsInjectionSiteOptions(JSONObject form) throws JSONException {
        return PrEPInjectionSiteSideEffects.allowsInjectionSiteOptions(
                CoreJsonFormUtils.getValue(form, STATUS),
                form.getJSONObject("global").optString(CURRENT_MEDICINE, null),
                CoreJsonFormUtils.getValue(form, PrEPDispensing.DRUG));
    }

    @Override
    public void onJsonFormLoaded(String jsonPayload, Context context, Map<String, List<VisitDetail>> map) {
        // The explicit payload skips translation in the KVP action builder.
        this.jsonPayload = NativeFormLangUtils.getTranslatedString(jsonPayload, context);
        this.details = map;
    }

    @Override
    public String getPreProcessed() {
        try {
            JSONObject jsonObject = new JSONObject(jsonPayload);
            JSONObject global = jsonObject.getJSONObject("global");
            global.put("prep_visit_type", StringUtils.defaultString(prepVisitStatus));
            restoreAllergyAnswers(jsonObject, allergySource);

            prepareSavedStatus(global);

            JSONArray fields = jsonObject.getJSONObject(org.smartregister.chw.hf.utils.Constants.JsonFormConstants.STEP1).getJSONArray(org.smartregister.chw.referral.util.JsonFormConstants.FIELDS);

            global.put("sex", KvpDao.getPrEPMember(baseEntityId).getGender());

            PrEPExternalHistory prior = PrEPExternalHistory.fromDetails(details);
            try {
                JSONObject prepStatusNotDiscontinuedObject = JsonFormUtils.getFieldJSONObject(fields, PRIMARY_STATUS);
                if (prior != null && !PrEPPreviousStart.NEW_CLIENT.equals(prepVisitStatus)) {
                    PrEPExternalHistory.statusChoices(prepStatusNotDiscontinuedObject, global, prepVisitStatus);
                } else if (VISITED_ANOTHER_FACILITY.equals(prepVisitStatus)) {
                    prepareAnotherFacilityStatus(prepStatusNotDiscontinuedObject, global);
                } else if (PrEPPreviousStart.NEW_CLIENT.equalsIgnoreCase(prepVisitStatus)) {
                    global.put(STATUS, "");
                    prepStatusNotDiscontinuedObject.getJSONArray("options").remove(4);
                    prepStatusNotDiscontinuedObject.getJSONArray("options").remove(2);
                    prepStatusNotDiscontinuedObject.getJSONArray("options").remove(1);
                } else if (RETURNING_CLIENT.equalsIgnoreCase(prepVisitStatus)) {
                    prepareReturningStatus(prepStatusNotDiscontinuedObject, global);
                } else if (prepVisitStatus != null && prepVisitStatus.equalsIgnoreCase("transfer_in")) {
                    prepStatusNotDiscontinuedObject.getJSONArray("options").remove(4);
                    prepStatusNotDiscontinuedObject.getJSONArray("options").remove(3);
                    prepStatusNotDiscontinuedObject.getJSONArray("options").remove(0);
                }
            } catch (Exception e) {
                Timber.e(e);
            }

            String prepInitiationDate = prior == null ? HfKvpDao.getPrepInitiationDate(baseEntityId)
                    : prior.start.toString("dd-MM-yyyy");

            if (StringUtils.isNotBlank(prepInitiationDate) && !prepInitiationDate.equalsIgnoreCase("-")) {
                JSONObject original_prep_initiation_date_for_continuing_clients = JsonFormUtils.getFieldJSONObject(fields, "original_prep_initiation_date_for_continuing_clients");
                original_prep_initiation_date_for_continuing_clients.put(TYPE, "hidden");
                original_prep_initiation_date_for_continuing_clients.put(VALUE, prepInitiationDate);
            }

            return jsonObject.toString();
        } catch (Exception e) {
            Timber.e(e);
        }

        return null;
    }

    public static final String LEN_RESTART = "kituoniPrepLateLenRestart";

    public static void requireLenRestart(JSONObject form) throws JSONException {
        JSONObject step = form.getJSONObject("step1");
        JSONArray fields = step.getJSONArray("fields");
        JSONObject restart = JsonFormUtils.getFieldJSONObject(fields, ALTERNATE_STATUS);
        JSONArray options = restart.getJSONArray("options");
        for (int i = options.length() - 1; i >= 0; i--) {
            if (!"re_start".equals(options.getJSONObject(i).getString("key"))) {
                options.remove(i);
            }
        }
        JsonFormUtils.getFieldJSONObject(fields, PRIMARY_STATUS).remove(VALUE);
        if (!"re_start".equals(restart.optString(VALUE))) {
            restart.remove(VALUE);
            JsonFormUtils.getFieldJSONObject(fields, STATUS).remove(VALUE);
        }
        JSONObject global = form.getJSONObject("global");
        global.put(STATUS, DISCONTINUED_QUIT);
        options.getJSONObject(0).put("text", global.getString("prep_len_restart_label"));
        form.put(LEN_RESTART, true);
        JSONArray updated = new JSONArray().put(new JSONObject().put("key", "prep_len_restart_notice")
                .put("type", "toaster_notes").put("toaster_type", "warning")
                .put("text", global.getString("prep_len_restart_message")));
        for (int i = 0; i < fields.length(); i++) {
            updated.put(fields.get(i));
        }
        step.put("fields", updated);
    }

    private void prepareSavedStatus(JSONObject global) throws JSONException {
        try {
            String prepStatus = HfKvpDao.getPrepStatus(baseEntityId);
            if (!historyEdit && RETURNING_CLIENT.equalsIgnoreCase(prepVisitStatus)) {
                PrEPSavedFollowUp.Snapshot previous = PrEPSavedFollowUp.read(
                        KvpLibrary.getInstance().visitRepository().getReadableDatabase(), baseEntityId,
                        PrEPScreeningHivHistory.clinicDay());
                if (previous.status != null) {
                    prepStatus = NOT_INITIATED.equals(previous.status) && previous.previouslyStarted
                            ? DISCONTINUED_QUIT : previous.status;
                }
            }
            if (prepStatus != null) {
                global.put(STATUS, prepStatus);
            } else {
                global.put(STATUS, "");
            }
        } catch (Exception e) {
            global.put(STATUS, "");
        }
    }

    static void restoreAllergyAnswers(JSONObject form, Event source) throws JSONException {
        String answer = allergyAnswer(source);
        if (!"yes".equals(answer) && !"no".equals(answer)) {
            return;
        }
        JSONArray fields = form.getJSONObject("step2").getJSONArray("fields");
        JsonFormUtils.getFieldJSONObject(fields, ALLERGY).put(VALUE, answer);
        if ("no".equals(answer)) {
            return;
        }

        List<Object> savedMedicines = conceptValues(source, ALLERGY_MEDICINES);
        JSONObject checklist = JsonFormUtils.getFieldJSONObject(fields, ALLERGY_MEDICINES);
        JSONArray options = checklist.getJSONArray("options");
        JSONArray selected = new JSONArray();
        for (int i = 0; i < options.length(); i++) {
            JSONObject option = options.getJSONObject(i);
            String code = option.getString("key");
            if (savedMedicines.contains(code)) {
                option.put(VALUE, true);
                selected.put(code);
            }
        }
        checklist.put(VALUE, selected);
        String name = conceptText(source, ALLERGY_OTHER);
        // A legacy Other can be selected without a saved medicine name.
        if (savedMedicines.contains(OTHER) && hasMedicineName(name)) {
            JsonFormUtils.getFieldJSONObject(fields, ALLERGY_OTHER).put(VALUE, name);
        }
    }

    public static boolean isAllergyField(String field) {
        return ALLERGY.equals(field) || ALLERGY_MEDICINES.equals(field) || ALLERGY_OTHER.equals(field);
    }

    public static String allergyAnswer(Event event) {
        return conceptText(event, ALLERGY);
    }

    public static void validateAllergyAnswers(Event card, String status, String visitType) {
        if (PrEPPreviousStart.NEW_CLIENT.equals(visitType)
                || !(CONTINUING.equals(status) || RE_START.equals(status) || DISCONTINUED_QUIT.equals(status))) {
            card.getObs().removeIf(obs -> isAllergyField(obs.getFormSubmissionField()));
            return;
        }
        String answer = allergyAnswer(card);
        if ("no".equals(answer)) {
            card.getObs().removeIf(obs -> ALLERGY_MEDICINES.equals(obs.getFormSubmissionField())
                    || ALLERGY_OTHER.equals(obs.getFormSubmissionField()));
            return;
        }
        List<Object> medicines = conceptValues(card, ALLERGY_MEDICINES);
        if (!"yes".equals(answer) || medicines.isEmpty() || !MEDICINE_OPTIONS.containsAll(medicines)) {
            throw new IllegalArgumentException("Select a PrEP allergy answer and the applicable medicines");
        }
        if (medicines.contains(OTHER)) {
            if (!hasMedicineName(conceptText(card, ALLERGY_OTHER))) {
                throw new IllegalArgumentException("A PrEP allergy medicine name is required for Other");
            }
        } else {
            card.getObs().removeIf(obs -> ALLERGY_OTHER.equals(obs.getFormSubmissionField()));
        }
    }

    public static void validateNotInitiatedReasons(Event card, String status) {
        if (!NOT_INITIATED.equals(status)) {
            if (card.getObs() != null) {
                card.getObs().removeIf(obs -> NOT_INITIATED_REASONS.equals(obs.getFormSubmissionField())
                        || NOT_INITIATED_OTHER_REASON.equals(obs.getFormSubmissionField()));
            }
            return;
        }
        List<Object> reasons = conceptValues(card, NOT_INITIATED_REASONS);
        if (reasons.isEmpty() || reasons.stream()
                .anyMatch(reason -> !(reason instanceof String) || !NOT_INITIATED_REASON_OPTIONS.contains(reason))) {
            throw new IllegalArgumentException("Select at least one valid reason for not initiating PrEP");
        }
        if (reasons.contains(OTHER)) {
            String other = conceptText(card, NOT_INITIATED_OTHER_REASON);
            if (other == null || !NON_WHITESPACE.matcher(other).find()) {
                throw new IllegalArgumentException("Specify the other reason for not initiating PrEP");
            }
        } else {
            card.getObs().removeIf(obs -> NOT_INITIATED_OTHER_REASON.equals(obs.getFormSubmissionField()));
        }
    }

    private static boolean hasMedicineName(String name) {
        return name != null && NON_WHITESPACE.matcher(name).find();
    }

    private static String conceptText(Event event, String field) {
        List<Object> values = conceptValues(event, field);
        return values.size() == 1 && values.get(0) instanceof String ? (String) values.get(0) : null;
    }

    private static List<Object> conceptValues(Event event, String field) {
        List<Object> values = null;
        if (event != null && event.getObs() != null) {
            for (Obs obs : event.getObs()) {
                if (obs != null && field.equals(obs.getFormSubmissionField())) {
                    if (values != null || !field.equals(obs.getFieldCode()) || !"concept".equals(obs.getFieldType())
                            || obs.getValues() == null) {
                        return Collections.emptyList();
                    }
                    values = obs.getValues();
                }
            }
        }
        return values == null ? Collections.emptyList() : values;
    }

    private void prepareReturningStatus(JSONObject primary, JSONObject global) throws JSONException {
        String saved = savedAnswer(STATUS);
        String savedPrimary = savedAnswer(PRIMARY_STATUS);
        String savedAlternate = savedAnswer(ALTERNATE_STATUS);
        boolean primaryAnswer = saved != null && saved.equals(savedPrimary) && savedAlternate == null;
        boolean savedFirstDecision = primaryAnswer && (INITIATED.equals(saved) || NOT_INITIATED.equals(saved));
        boolean firstDecision = savedFirstDecision;
        boolean restart = (RE_START.equals(savedAlternate) || NOT_INITIATED.equals(savedAlternate))
                && savedAlternate.equals(saved) && savedPrimary == null;
        String previous = global.optString(STATUS);
        if (saved == null && !historyEdit) {
            firstDecision = NOT_INITIATED.equals(previous);
            restart = DISCONTINUED_QUIT.equals(previous);
        }
        // Keep the original selector when reopening a saved card, including legacy primary Re-start.
        global.put(STATUS, restart ? DISCONTINUED_QUIT : "");
        JSONArray options = primary.getJSONArray("options");
        for (int i = options.length() - 1; i >= 0; i--) {
            String key = options.getJSONObject(i).getString("key");
            boolean visible = firstDecision ? INITIATED.equals(key) || NOT_INITIATED.equals(key)
                    : CONTINUING.equals(key) || DISCONTINUED_QUIT.equals(key);
            if (!visible && !(primaryAnswer && key.equals(saved))) {
                options.remove(i);
            }
        }
    }

    private void prepareAnotherFacilityStatus(JSONObject primary, JSONObject global) throws JSONException {
        String saved = savedAnswer(STATUS);
        String savedPrimary = savedAnswer(PRIMARY_STATUS);
        String savedAlternate = savedAnswer(ALTERNATE_STATUS);
        boolean savedContinuing = CONTINUING.equals(saved) && CONTINUING.equals(savedPrimary)
                && savedAlternate == null;
        boolean unanswered = saved == null && savedPrimary == null && savedAlternate == null;

        if (historyEdit) {
            if (savedContinuing) {
                // Restore the selected visit's answer even if the register now projects a stop.
                global.put(STATUS, "");
            }
            return;
        }
        if ((!unanswered && !savedContinuing) || !PrEPPreviousStart.hasEarlierStart(
                KvpLibrary.getInstance().visitRepository(), baseEntityId, visitId, submissionId,
                openedDay, saved)) {
            return;
        }

        JSONArray options = primary.getJSONArray("options");
        for (int i = 0; i < options.length(); i++) {
            JSONObject option = options.getJSONObject(i);
            if (CONTINUING.equals(option.getString("key"))) {
                primary.put("options", new JSONArray().put(option));
                // Only the two selector relevance rules use this global. The primary field
                // already owns Continuing and its existing observation mapping.
                global.put(STATUS, "");
                return;
            }
        }
    }

    private String savedAnswer(String field) {
        List<VisitDetail> values = details == null ? null : details.get(field);
        if (values == null) {
            return null;
        }
        // An unexpected or conflicting detail protects the existing payload from filtering.
        return values.size() == 1 ? StringUtils.defaultString(KvpJsonFormUtils.getValue(values.get(0))) : "";
    }

    @Override
    public void onPayloadReceived(String jsonPayload) {
        try {
            JSONObject jsonObject = new JSONObject(jsonPayload);
            prep_status = CoreJsonFormUtils.getValue(jsonObject, STATUS);
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    @Override
    public BaseKvpVisitAction.ScheduleStatus getPreProcessedStatus() {
        return null;
    }

    @Override
    public String getPreProcessedSubTitle() {
        return null;
    }

    @Override
    public String postProcess(String s) {
        return null;
    }

    @Override
    public String evaluateSubTitle() {
        return null;
    }

    @Override
    public BaseKvpVisitAction.Status evaluateStatusOnPayload() {
        if (StringUtils.isBlank(prep_status))
            return BaseKvpVisitAction.Status.PENDING;
        else {
            return BaseKvpVisitAction.Status.COMPLETED;
        }
    }

    @Override
    public void onPayloadReceived(BaseKvpVisitAction baseKvpVisitAction) {
        //overridden
    }
}
