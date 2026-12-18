package org.smartregister.chw.hf.interactor;

import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPExternalHistory;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesActionHelper.APPOINTMENT;
import static org.smartregister.client.utils.constants.JsonFormConstants.FIELDS;
import static org.smartregister.client.utils.constants.JsonFormConstants.KEY;
import static org.smartregister.client.utils.constants.JsonFormConstants.STEP1;

import android.database.Cursor;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTime;
import org.joda.time.DateTimeUtils;
import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import org.smartregister.chw.core.utils.FormUtils;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.PrEPInitiationActionHelper;
import org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesActionHelper;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPCarriedAnswers;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDirectHivStop;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitialScreeningReasons.Disposition;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitialScreeningReasons;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitiationDate;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralDispensing;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPOralSupply;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningPriorSupply;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitiationRestrictionNotice;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPLenStockOut;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPMedicineAdmission;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningDiabetes;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHepatitis;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHistory;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHtsPrefill;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHypertension;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningInjectableRestriction;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningKidneyTreatment;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningStiEducationPrefill;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningStiPrefill;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningWeightCriterion;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment;
import org.smartregister.chw.hf.dao.HfKvpDao;
import org.smartregister.chw.hf.dao.PrEPSavedFollowUp;
import org.smartregister.chw.hf.sync.utils.PrEPPendingHepatitis;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineCollectionDay;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineInitiation;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineLoss;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineFollowUp;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineScreeningAlerts;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineRegistration;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineRestrictionEvidence;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineReuse;
import org.smartregister.chw.hf.sync.utils.PrEPVisitRevisions;
import org.smartregister.chw.hf.utils.MarpPregnancyStatus;
import org.smartregister.chw.hf.utils.MarpVisitStatus;
import org.smartregister.chw.hf.utils.PrEPProfileVisitState;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.contract.BaseKvpVisitContract;
import org.smartregister.chw.kvp.dao.KvpDao;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.interactor.BaseKvpVisitInteractor;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.repository.VisitRepository.PrEPVisitDay;
import org.smartregister.chw.kvp.repository.VisitRepository.PrEPVisitStatus;
import org.smartregister.chw.kvp.repository.VisitRepository.PrEPVisitWrite;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.chw.kvp.util.PrEPDiabetesScreening;
import org.smartregister.chw.kvp.util.PrEPVisitsUtil;
import org.smartregister.chw.kvp.util.VisitUtils;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TimeZone;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import timber.log.Timber;

public class PrEPVisitInteractor extends BaseKvpVisitInteractor {

    private static final String VISIT_TYPE_FIELD = "visit_type";
    private static final String STOPPING_REASONS_FIELD = PrEPDirectHivStop.REASON;
    private static final String HIV_POSITIVE_REASON = PrEPDirectHivStop.HIV_POSITIVE;
    private static final List<String> INITIATION_FORM_METADATA = Arrays.asList("start", "end",
            "deviceid", "subscriberid", "simserial", "phonenumber",
            "minimum_date_for_next_visit", "maximum_date_for_next_visit",
            "original_prep_initiation_date_for_continuing_clients");
    private static final String[] RETURNING_SUBMIT_FIELDS = {VISIT_TYPE_FIELD, "place", "diabetes",
            "should_initiate", "prep_hiv_testing", "prep_hiv_result", "prep_status", "condoms_given", APPOINTMENT};
    private static final DateTimeFormatter APPOINTMENT_DATE = DateTimeFormat.forPattern("dd-MM-yyyy");
    private final String openedDay;
    private String linkedDay;

    public void bindServiceDay(String day) {
        linkedDay = StringUtils.defaultString(day);
    }

    private String sourceDay(Visit visit) {
        return historyEdit ? PrEPCarriedAnswers.detail(MarpPepVisitInteractor.readEvent(visit), MarpPrEPLink.DAY)
                : StringUtils.defaultString(linkedDay);
    }

    private final boolean historyEdit;
    private final Map<String, CardSave> historyChanges = new LinkedHashMap<>();
    private String visitId;
    private String expectedSubmissionId;
    private String clientVisitType;
    private BaseKvpVisitContract.InteractorCallBack callBack;
    private boolean rebuilding;
    private boolean usesCondomCompletion;
    private boolean legacyDispensingHistory;
    private boolean legacyInjectable;
    private Event selectedInitiationEvent;
    private Disposition savedInitialDisposition;
    private boolean ineligibleWithoutSupply;
    private boolean acceptedFollowUpScreening;
    private boolean initialScreeningRequired;

    private boolean savedRequiredDecline;
    private boolean savedHivPositive;
    private PrEPSuppliedAppointment suppliedAppointment;

    public PrEPVisitInteractor(String openedDay, boolean historyEdit, String visitId, String expectedSubmissionId) {
        this.openedDay = openedDay;
        this.historyEdit = historyEdit;
        this.visitId = visitId;
        this.expectedSubmissionId = expectedSubmissionId;
    }

    public static String deviceDay(Date date, TimeZone zone) {
        return new LocalDate(date.getTime(), DateTimeZone.forTimeZone(zone)).toString();
    }

    @Override
    public void calculateActions(BaseKvpVisitContract.View view, MemberObject member,
                                 BaseKvpVisitContract.InteractorCallBack callBack) {
        this.context = view.getContext();
        this.memberObject = member;
        this.callBack = callBack;
        appExecutors.diskIO().execute(() -> {
            try {
                Date now = new Date(DateTimeUtils.currentTimeMillis());
                TimeZone zone = TimeZone.getDefault();
                rebuildActions(resolveSelection(now, zone), now, zone);
            } catch (Exception e) {
                Timber.e(e);
                actionList.clear();
                publishActions();
                appExecutors.mainThread().execute(() ->
                        view.displayToast(context.getString(org.smartregister.chw.kvp.R.string.error_unable_save_visit)));
            }
        });
    }

    public void saveCard(String formName, String preparedForm, String savedForm, SaveResult callback) {
        saveCard(formName, preparedForm, savedForm, null, callback);
    }

    public void saveCard(String formName, String preparedForm, String savedForm, Boolean stoppingReasonsEdited,
                         SaveResult callback) {
        boolean retainStoppingReasons = false;
        boolean legacyStoppingReasons = false;
        if (Constants.PrEP_FOLLOWUP_FORMS.INITIATION.equals(formName)) {
            try {
                Set<String> selected = stoppingReasons(savedForm);
                if (historyEdit) {
                    CardSave staged = historyChanges.get(formName);
                    if (staged != null) {
                        // Keep the stored field list when replacing a staged card before Submit.
                        preparedForm = staged.preparedForm;
                    }
                    Set<String> original = stoppingReasons(preparedForm);
                    legacyStoppingReasons = original.contains(HIV_POSITIVE_REASON) && original.size() > 1;
                    // A later save of a staged correction must not bring back the stored mixture.
                    boolean correctedMixture = legacyStoppingReasons && staged != null && !staged.retainStoppingReasons;
                    retainStoppingReasons = !Boolean.TRUE.equals(stoppingReasonsEdited)
                            && !correctedMixture && unchangedHistoryReasons(original, selected);
                }
                if (!retainStoppingReasons && selected.contains(HIV_POSITIVE_REASON) && selected.size() > 1) {
                    callback.complete(SaveOutcome.FAILED, visitId, expectedSubmissionId);
                    return;
                }
            } catch (JSONException e) {
                callback.complete(SaveOutcome.FAILED, visitId, expectedSubmissionId);
                return;
            }
        }
        if (historyEdit) {
            String historyForm = savedForm;
            if (Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(formName)) {
                try {
                    historyForm = PrEPScreeningHivHistory.prepareSave(
                            preparedForm, savedForm, PrEPScreeningHivHistory.clinicDay());
                } catch (PrEPScreeningHivHistory.FutureTestDate e) {
                    callback.complete(SaveOutcome.HIV_TEST_DATE_FUTURE, visitId, expectedSubmissionId);
                    return;
                } catch (JSONException e) {
                    callback.complete(SaveOutcome.FAILED, visitId, expectedSubmissionId);
                    return;
                }
            }
            historyChanges.put(formName, new CardSave(preparedForm, historyForm, retainStoppingReasons, legacyStoppingReasons));
            callback.complete(SaveOutcome.SAVED, visitId, expectedSubmissionId);
            return;
        }
        write(Collections.singletonMap(formName, new CardSave(preparedForm, savedForm, false, false)),
                PrEPVisitWrite.SAVE_DRAFT, callback);
    }

    public boolean hasStagedLegacyStoppingReasons() {
        CardSave staged = historyChanges.get(Constants.PrEP_FOLLOWUP_FORMS.INITIATION);
        return staged != null && staged.legacyStoppingReasons;
    }

    private static Set<String> stoppingReasons(String form) throws JSONException {
        JSONArray fields = new JSONObject(form).getJSONObject(Constants.STEP_TWO).getJSONArray(FIELDS);
        JSONObject reasons = org.smartregister.util.JsonFormUtils.getFieldJSONObject(fields, STOPPING_REASONS_FIELD);
        Set<String> selected = new HashSet<>();
        if (reasons != null) {
            JSONArray options = reasons.getJSONArray("options");
            for (int i = 0; i < options.length(); i++) {
                JSONObject option = options.getJSONObject(i);
                if (option.optBoolean("value")) {
                    // The combined observation stores the concept IDs of checked options.
                    selected.add(option.getString("openmrs_entity_id"));
                }
            }
        }
        return selected;
    }

    private static boolean unchangedHistoryReasons(Set<String> original, Set<String> selected) {
        if (selected.equals(original)) {
            return true;
        }
        // Native Form clears HIV positive during hydration when later options were also saved.
        return original.remove(HIV_POSITIVE_REASON) && !original.isEmpty() && selected.equals(original);
    }

    public void submitSelectedVisit(SaveResult callback) {
        write(new LinkedHashMap<>(historyChanges), PrEPVisitWrite.SUBMIT, callback);
    }

    public void saveDirectHivStop(BaseKvpVisitAction selected, String selectedVisit, String selectedSubmission,
                                 SaveResult callback) {
        write(Collections.emptyMap(), PrEPVisitWrite.SAVE_DRAFT, () -> !historyEdit
                && selected == actionList.get(context.getString(R.string.prep_direct_hiv_stop))
                && Objects.equals(visitId, selectedVisit) && Objects.equals(expectedSubmissionId, selectedSubmission),
                callback);
    }

    private void write(Map<String, CardSave> cards, PrEPVisitWrite action, SaveResult callback) {
        write(cards, action, null, callback);
    }

    private void write(Map<String, CardSave> cards, PrEPVisitWrite action, BooleanSupplier confirmStop,
                       SaveResult callback) {
        appExecutors.diskIO().execute(() -> {
            Date now = new Date(DateTimeUtils.currentTimeMillis());
            TimeZone zone = TimeZone.getDefault();
            boolean success = false;
            boolean reopened = false;
            try {
                Visit selected = resolveSelection(now, zone);
                Visit previous = historyEdit ? selected
                        : PrEPVisitRevisions.recoverRefusedCollectionDraft(visitRepository(), selected);
                if (action == PrEPVisitWrite.SUBMIT && !historyEdit) {
                    SaveOutcome requiredCards = requiredCardsBeforeSubmit(previous, now, zone);
                    if (requiredCards != null) {
                        appExecutors.mainThread().execute(() -> callback.complete(requiredCards,
                                previous.getVisitId(), previous.getFormSubmissionId()));
                        return;
                    }
                }
                if (confirmStop != null && !confirmStop.getAsBoolean()) {
                    throw new IllegalStateException("The selected PrEP stop card changed");
                }
                Map<String, List<VisitDetail>> retained = previous == null
                        ? Collections.emptyMap() : loadDetails(previous);
                boolean screeningCorrection = historyEdit && cards.containsKey(Constants.PrEP_FOLLOWUP_FORMS.SCREENING)
                        && PrEPVisitsUtil.usesCondomCompletion(previous) && hasUniquePrEPSubmission(previous)
                        && PrEPInitialScreeningReasons.completedHistoryDisposition(previous, retained)
                                == Disposition.INELIGIBLE;
                Visit replacement = prepareReplacement(previous, retained, cards, action, now, zone,
                        confirmStop != null, screeningCorrection);
                if (screeningCorrection && replacement != null
                        && PrEPInitialScreeningReasons.draftHasEligibleScreening(replacement, replacement.getVisitDetails())) {
                    Event corrected = MarpPepVisitInteractor.readEvent(replacement);
                    if (!isEligible() || corrected.getObs().stream()
                            .anyMatch(obs -> isInitiationOrSupplyField(obs.getFormSubmissionField())
                                    || isInitiationOrSupplyField(obs.getFieldCode()))) {
                        throw new IllegalStateException("This PrEP correction cannot reopen a visit with existing Initiation or supply");
                    }
                    PrEPVisitRevisions.reopenForInitiation(visitRepository(), previous, replacement, now, zone);
                    reopened = true;
                } else if (historyEdit && cards.containsKey(Constants.PrEP_FOLLOWUP_FORMS.INITIATION)) {
                    replaceInitiationHistory(previous, replacement, now, zone);
                } else if (replacement == null) {
                    // A History Submit with unchanged clinical answers keeps the selected revision.
                    resolveSelection(now, zone);
                } else if (historyEdit) {
                    PrEPVisitRevisions.replace(visitRepository(), previous, replacement);
                } else {
                    boolean screeningCardSave = action == PrEPVisitWrite.SAVE_DRAFT
                            && cards.containsKey(Constants.PrEP_FOLLOWUP_FORMS.SCREENING);
                    VisitRepository repository = visitRepository();
                    visitRepository().savePrEPVisit(replacement, previous != null, expectedSubmissionId,
                            action, now, zone, () -> canProvideServices(now)
                                    && (linkedDay == null || MarpPrEPLink.read(repository,
                                            memberObject.getBaseEntityId()).permits(linkedDay))
                                    && zone.getID().equals(TimeZone.getDefault().getID())
                                    && openedDay.equals(deviceDay(new Date(DateTimeUtils.currentTimeMillis()), zone))
                                    && (action != PrEPVisitWrite.SUBMIT
                                        || PrEPScreeningHivHistory.clinicDay(now.getTime()).equals(
                                                PrEPScreeningHivHistory.clinicDay(DateTimeUtils.currentTimeMillis())))
                                    && (previous != null || canStartOrdinaryVisit(now, zone))
                                && (confirmStop == null || confirmStop.getAsBoolean())
                                && verifyCollectionDayOnWrite(repository, previous, replacement, now,
                                        screeningCardSave || action == PrEPVisitWrite.SUBMIT, action == PrEPVisitWrite.SUBMIT),
                            screeningCardSave, action == PrEPVisitWrite.SUBMIT
                                    ? DateTimeUtils::currentTimeMillis : null);
                }
                if (replacement != null) {
                    visitId = replacement.getVisitId();
                    expectedSubmissionId = replacement.getFormSubmissionId();
                }
                success = true;
                if (action == PrEPVisitWrite.SAVE_DRAFT) {
                    rebuildActions(replacement, now, zone);
                }
            } catch (PrEPCreatinineCollectionDay e) {
                SaveOutcome outcome;
                switch (e.reason) {
                    case PENDING_EXISTS:
                        outcome = SaveOutcome.CREATININE_PENDING_EXISTS;
                        break;
                    case OCCUPIED:
                        outcome = SaveOutcome.CREATININE_DAY_OCCUPIED;
                        break;
                    default:
                        outcome = SaveOutcome.CREATININE_REPLACEMENT_BEFORE_ORIGINAL;
                }
                appExecutors.mainThread().execute(() -> callback.complete(outcome, visitId, expectedSubmissionId));
                return;
            } catch (InjectableOnly e) {
                appExecutors.mainThread().execute(() ->
                        callback.complete(SaveOutcome.INJECTABLE_ONLY, visitId, expectedSubmissionId));
                return;
            } catch (SuppliedAppointmentRequired e) {
                appExecutors.mainThread().execute(() ->
                        callback.complete(e.outcome, visitId, expectedSubmissionId));
                return;
            } catch (PrEPLenStockOut.OtherServicesValidation e) {
                SaveOutcome outcome = e.error == PrEPLenStockOut.OtherServicesError.DATE
                        ? SaveOutcome.STOCK_OUT_DATE_REQUIRED : SaveOutcome.STOCK_OUT_ACTUAL_REFERRAL_REQUIRED;
                appExecutors.mainThread().execute(() -> callback.complete(outcome, visitId, expectedSubmissionId));
                return;
            } catch (DispensingDetailsRequired e) {
                appExecutors.mainThread().execute(() ->
                        callback.complete(SaveOutcome.DISPENSING_DETAILS_REQUIRED, visitId, expectedSubmissionId));
                return;
            } catch (PrEPScreeningHivHistory.FutureTestDate e) {
                appExecutors.mainThread().execute(() ->
                        callback.complete(SaveOutcome.HIV_TEST_DATE_FUTURE, visitId, expectedSubmissionId));
                return;
            } catch (Exception e) {
                Timber.e(e);
                if (success) {
                    actionList.clear();
                    publishActions();
                }
            }
            SaveOutcome outcome = reopened ? SaveOutcome.REOPENED_FOR_INITIATION
                    : success ? SaveOutcome.SAVED : SaveOutcome.FAILED;
            String savedVisitId = visitId;
            String savedSubmissionId = expectedSubmissionId;
            appExecutors.mainThread().execute(() -> callback.complete(outcome, savedVisitId, savedSubmissionId));
        });
    }

    private boolean verifyCollectionDayOnWrite(VisitRepository repository, Visit previous, Visit visit,
                                               Date now, boolean screeningWrite, boolean submitting) {
        boolean refusedCollection = PrEPVisitRevisions.isRefusedCollectionDraft(previous);
        if (!screeningWrite && !refusedCollection) {
            return true;
        }
        Event event = new Gson().fromJson(visit.getJson(), Event.class);
        LocalDate day = PrEPScreeningHivHistory.clinicDay(now.getTime());
        SQLiteDatabase db = repository.getWritableDatabase();
        try {
            if (refusedCollection) {
                PrEPVisitRevisions.verifyRefusedCollectionWrite(db, previous, visit);
            } else {
                PrEPCreatinineCapture.validateSubmitted(db, event, day);
            }
            PrEPCreatinineLoss.validateSubmitted(db, event, day);
            if (submitting) {
                PrEPPendingHepatitis.submit(db, visit, event, now);
            }
        } catch (JSONException e) {
            throw new IllegalStateException("Cannot read the saved laboratory Screening", e);
        }
        return true;
    }

    private void replaceInitiationHistory(Visit previous, Visit replacement, Date now, TimeZone zone) {
        VisitRepository repository = visitRepository();
        SQLiteDatabase db = repository.getWritableDatabase();
        db.beginTransactionNonExclusive();
        try {
            Visit current = resolveSelection(now, zone);
            if (current.getDate() == null || StringUtils.isNotBlank(current.getParentVisitID())
                    || !Objects.equals(current.getDate(), previous.getDate())
                    || !Objects.equals(current.getJson(), previous.getJson())
                    || !Objects.equals(current.getPreProcessedJson(), previous.getPreProcessedJson())) {
                throw new IllegalStateException("The selected PrEP Initiation History visit changed");
            }
            for (Visit visit : repository.getVisits(current.getBaseEntityId(), getEncounterType())) {
                if (!current.getVisitId().equals(visit.getVisitId())
                        && (current.getFormSubmissionId().equals(visit.getFormSubmissionId())
                                || visit.getDate() != null && !visit.getDate().before(current.getDate())
                                        && StringUtils.isBlank(visit.getParentVisitID())
                                        && !repository.isPrEPVisitDraft(visit.getVisitId()))) {
                    throw new IllegalStateException("The selected PrEP Initiation History visit is no longer current");
                }
            }
            if (replacement != null) {
                PrEPVisitRevisions.replace(repository, previous, replacement);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public void readAcceptedScreeningWarning(String savedVisitId, String savedSubmissionId, Consumer<String> onReady) {
        if (historyEdit || StringUtils.isAnyBlank(savedVisitId, savedSubmissionId)) {
            return;
        }
        appExecutors.diskIO().execute(() -> {
            Date now = new Date(DateTimeUtils.currentTimeMillis());
            TimeZone zone = TimeZone.getDefault();
            String clientId = memberObject.getBaseEntityId();
            try {
                Visit saved = resolveScreeningSelection(clientId, savedVisitId, savedSubmissionId, now, zone);
                Map<String, List<VisitDetail>> savedDetails = loadDetails(saved);
                Set<PrEPScreeningInjectableRestriction.Reason> reasons = initiationRestrictions(saved, savedDetails, now, zone);
                if (!reasons.isEmpty()) {
                    String warning = PrEPInitiationRestrictionNotice.rejectionMessage(reasons, context);
                    appExecutors.mainThread().execute(() -> {
                        if (isScreeningSelectionCurrent(clientId, savedVisitId, savedSubmissionId, zone)
                                && PrEPScreeningHivHistory.clinicDay(now.getTime()).equals(PrEPScreeningHivHistory.clinicDay())) {
                            onReady.accept(warning);
                        }
                    });
                }
            } catch (RuntimeException e) {
                Timber.d("Accepted PrEP Screening is unavailable (%s)", e.getClass().getSimpleName());
            }
        });
    }

    private Set<PrEPScreeningInjectableRestriction.Reason> initiationRestrictions(
            Visit draft, Map<String, List<VisitDetail>> savedDetails, Date now, TimeZone zone) {
        if (!isActiveOrdinaryDraft(draft, now, zone)) {
            return Collections.emptySet();
        }
        Set<PrEPScreeningInjectableRestriction.Reason> findings = screeningFindings(draft, savedDetails, now, zone);
        return findings.contains(PrEPScreeningInjectableRestriction.Reason.LOW_CLEARANCE)
                ? Collections.singleton(PrEPScreeningInjectableRestriction.Reason.LOW_CLEARANCE) : Collections.emptySet();
    }

    private Set<PrEPScreeningInjectableRestriction.Reason> screeningFindings(
            Visit draft, Map<String, List<VisitDetail>> savedDetails, Date now, TimeZone zone) {
        LocalDate clinicDay = PrEPScreeningHivHistory.clinicDay(now.getTime());
        return PrEPScreeningInjectableRestriction.verifiedReasons(visitRepository(), draft, savedDetails,
                memberObject.getBaseEntityId(), visitId, expectedSubmissionId,
                verifiedDraftServiceDay(draft, now, zone, clinicDay), clinicDay);
    }

    private LocalDate verifiedDraftServiceDay(Visit draft, Date now, TimeZone zone, LocalDate clinicDay) {
        LocalDate earlier = earlierSelectedClinicDay(draft, now, zone, clinicDay);
        return earlier == null ? clinicDay : earlier;
    }

    private LocalDate earlierSelectedClinicDay(Visit draft, Date now, TimeZone zone, LocalDate clinicDay) {
        if (draft == null || draft.getDate() == null) {
            return null;
        }
        LocalDate visitDay = PrEPScreeningHivHistory.clinicDay(draft.getDate().getTime());
        if (!visitDay.isBefore(clinicDay) || !isActiveOrdinaryDraft(draft, now, zone)) {
            return null;
        }

        // Recover the original day only for the exact logical draft still anchored there.
        PrEPVisitDay origin = visitRepository().getPrEPVisitDay(memberObject.getBaseEntityId(), draft.getDate(), zone);
        return origin.getStatus() == PrEPVisitStatus.DRAFT && Objects.equals(visitId, origin.getVisitId())
                && Objects.equals(expectedSubmissionId, origin.getFormSubmissionId()) ? visitDay : null;
    }

    private Calendar marpPrefillDay(Visit draft, Date now, TimeZone zone) {
        String dayKey = sourceDay(draft);
        if (!dayKey.isEmpty()) return MarpPrEPLink.calendar(LocalDate.parse(dayKey));
        Calendar day = Calendar.getInstance(zone);
        day.setTime(now);
        if (draft == null) {
            return day;
        }
        if (draft.getDate() == null) {
            return null;
        }
        LocalDate today = PrEPScreeningHivHistory.clinicDay(now.getTime());
        if (today.equals(PrEPScreeningHivHistory.clinicDay(draft.getDate().getTime()))) {
            return day;
        }

        // An unverified carried visit must not borrow suggestions from the reopening day.
        if (earlierSelectedClinicDay(draft, now, zone, today) == null) {
            return null;
        }
        day.setTimeZone(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
        day.setTime(draft.getDate());
        return day;
    }

    private boolean hasAcceptedSavedFollowUpScreening(Visit draft, Map<String, List<VisitDetail>> details,
                                                       Date now, TimeZone zone) {
        if (!isActiveOrdinaryDraft(draft, now, zone)) {
            return false;
        }
        LocalDate clinicDay = PrEPScreeningHivHistory.clinicDay(now.getTime());
        return PrEPScreeningInjectableRestriction.hasAcceptedFollowUpScreening(draft, details,
                verifiedDraftServiceDay(draft, now, zone, clinicDay), clinicDay);
    }

    private void validateInitiationRoute(Event event, Visit draft, Map<String, List<VisitDetail>> savedDetails,
                                         Date now, TimeZone zone) throws InjectableOnly {
        if (!historyEdit && (PrEPScreeningInjectableRestriction.hasInvalidLowClearanceRoute(event)
                || PrEPScreeningInjectableRestriction.hasOralDispensingChoice(event))) {
            requireAllowedInitiationRoute(event, initiationRestrictions(draft, savedDetails, now, zone));
        }
    }

    private static void requireAllowedInitiationRoute(Event event,
            Set<PrEPScreeningInjectableRestriction.Reason> reasons) throws InjectableOnly {
        if ((!reasons.isEmpty() && PrEPScreeningInjectableRestriction.hasOralInitiationChoice(event))
                || (reasons.contains(PrEPScreeningInjectableRestriction.Reason.LOW_CLEARANCE)
                    && PrEPScreeningInjectableRestriction.hasInvalidLowClearanceRoute(event))) {
            throw new InjectableOnly();
        }
    }

    private SaveOutcome requiredCardsBeforeSubmit(Visit draft, Date now, TimeZone zone) throws JSONException {
        if (draft == null || StringUtils.isAnyBlank(draft.getVisitId(), draft.getFormSubmissionId())
                || !PrEPVisitsUtil.usesCondomCompletion(draft)) {
            return null;
        }
        Map<String, List<VisitDetail>> savedDetails = loadDetails(draft);
        Event selected = MarpPepVisitInteractor.readEvent(draft);
        if (isInitialFacilityVisit(selected)) {
            if (!isExactSavedEvent(draft, selected) || !isExactDraft(draft, now, zone)) {
                return SaveOutcome.FAILED;
            }
            if (!PrEPInitialScreeningReasons.hasSavedDraftScreening(draft, savedDetails)) {
                return SaveOutcome.SCREENING_REQUIRED;
            }
            // Submitting removes Continue. An initiated visit still needs the Other Services
            // completion answer before the profile can offer Process Visit.
            if (PrEPInitiationDate.isInitiated(selected)
                    && !hasCondomAnswer(singleAnswer(selected, "condoms_given"))) {
                return SaveOutcome.OTHER_SERVICES_REQUIRED;
            }
        }
        boolean dedicated = PrEPDiabetesScreening.hasDedicatedEvidence(draft)
                || savedDetails.keySet().stream().anyMatch(PrEPDiabetesScreening::isDedicatedKey);
        if (dedicated) {
            if (PrEPDiabetesScreening.readDraft(visitRepository(), draft) == null || !isExactDraft(draft, now, zone)) {
                return SaveOutcome.FAILED;
            }
        } else if (!visitRepository().isPrEPVisitDraft(draft.getVisitId())) {
            return null;
        }
        SaveOutcome requiredCards = PrEPInitialScreeningReasons.draftNeedsInitiation(draft, savedDetails)
                ? SaveOutcome.INITIATION_REQUIRED
                : returningCardsBeforeSubmit(draft, savedDetails, dedicated,
                        suppliedAppointment(draft, savedDetails, now, zone) != null);
        return requiredCards != null && (dedicated || isExactDraft(draft, now, zone)) ? requiredCards : null;
    }

    private boolean isExactDraft(Visit draft, Date now, TimeZone zone) {
        // Details are keyed by visit ID. Recheck the exact draft after reading them.
        Visit current = resolveSelection(now, zone);
        if (!Objects.equals(draft.getJson(), current.getJson())
                || !Objects.equals(draft.getPreProcessedJson(), current.getPreProcessedJson())) {
            return false;
        }
        return hasUniquePrEPSubmission(draft);
    }

    private boolean hasUniquePrEPSubmission(Visit visit) {
        // The visit lookup enforces a unique visit ID. A reused submission is also ambiguous.
        try (Cursor cursor = visitRepository().getReadableDatabase().rawQuery(
                "SELECT 1 FROM " + VisitRepository.VISIT_TABLE + " WHERE form_submission_id = ? LIMIT 2",
                new String[]{visit.getFormSubmissionId()})) {
            return cursor.getCount() == 1;
        }
    }

    private static boolean hasCondomAnswer(String answer) {
        return "yes".equals(answer) || "no".equals(answer);
    }

    private SaveOutcome returningCardsBeforeSubmit(Visit draft, Map<String, List<VisitDetail>> savedDetails,
                                                   boolean dedicated, boolean usesSuppliedAppointment) {
        // Use the same checklist as Continue, including its saved HIV visibility rule.
        if (!"returning_client".equals(clientVisitType)
                || !actionList.containsKey(context.getString(R.string.prep_initiation))
                || !actionList.containsKey(context.getString(R.string.other_services))) {
            return null;
        }
        List<VisitDetail> weights = savedDetails.getOrDefault(PrEPScreeningWeightCriterion.FIELD, Collections.emptyList());
        if (!dedicated && weights.stream().anyMatch(detail -> StringUtils.isNotBlank(detail.getPreProcessedType()))) {
            return null;
        }

        Map<String, String> answers = returningDraftAnswers(draft, savedDetails, dedicated && !usesSuppliedAppointment);
        if (answers == null) {
            return dedicated ? SaveOutcome.FAILED : null;
        }
        if (!"returning_client".equals(answers.get(VISIT_TYPE_FIELD))
                || !answers.containsKey("place") || (!dedicated && !answers.containsKey("diabetes"))
                || !"yes".equalsIgnoreCase(answers.get("should_initiate"))) {
            return null;
        }
        if ("not_initiated".equals(answers.get("prep_status"))) {
            return null;
        }
        String condoms = answers.get("condoms_given");
        if (condoms != null && !hasCondomAnswer(condoms)) {
            if (!dedicated) {
                return null;
            }
            condoms = null;
        }
        Event saved = dedicated ? MarpPepVisitInteractor.readEvent(draft) : null;
        LocalDate appointment = recordedAppointment(saved);
        if (!answers.containsKey("prep_status") || (!usesSuppliedAppointment && PrEPDispensing.isDispensing(saved)
                && !PrEPLenStockOut.isRecorded(saved) && (appointment == null || appointment.isBefore(LocalDate.now())))) {
            return condoms == null ? SaveOutcome.INITIATION_AND_OTHER_SERVICES_REQUIRED
                    : SaveOutcome.INITIATION_REQUIRED;
        }
        return condoms == null ? SaveOutcome.OTHER_SERVICES_REQUIRED : null;
    }

    private static Map<String, String> returningDraftAnswers(Visit draft,
                                                            Map<String, List<VisitDetail>> savedDetails,
                                                            boolean verifyAppointment) {
        Gson gson = new Gson();
        try {
            JsonObject saved = gson.fromJson(draft.getJson(), JsonObject.class);
            JsonObject staged = gson.fromJson(draft.getPreProcessedJson(), JsonObject.class);
            Event event = gson.fromJson(saved, Event.class);
            if (staged == null || event == null || !draft.getBaseEntityId().equals(event.getBaseEntityId())
                    || !draft.getFormSubmissionId().equals(event.getFormSubmissionId())
                    || !Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT.equals(event.getEventType())
                    || event.getObs() == null) {
                return null;
            }
            for (String key : new String[]{"baseEntityId", "eventType", "formSubmissionId", "obs", "details"}) {
                if (!Objects.equals(saved.get(key), staged.get(key))) {
                    return null;
                }
            }
            Map<String, String> answers = new LinkedHashMap<>();
            for (String field : RETURNING_SUBMIT_FIELDS) {
                if (!verifyAppointment && APPOINTMENT.equals(field)) {
                    continue;
                }
                List<VisitDetail> rows = savedDetails.getOrDefault(field, Collections.emptyList());
                Obs observation = null;
                for (Obs obs : event.getObs()) {
                    if (field.equalsIgnoreCase(obs.getFormSubmissionField())
                            || field.equalsIgnoreCase(obs.getFieldCode())) {
                        if (observation != null) {
                            return null;
                        }
                        observation = obs;
                    }
                }
                if (observation == null && rows.isEmpty()) {
                    continue;
                }
                if (observation == null || rows.size() != 1) {
                    return null;
                }
                VisitDetail detail = rows.get(0);
                List<Object> values = observation.getValues();
                if (!field.equals(observation.getFormSubmissionField()) || !field.equals(observation.getFieldCode())
                        || values == null || values.size() != 1 || !(values.get(0) instanceof String)
                        || StringUtils.isBlank((String) values.get(0))
                        || !field.equals(detail.getVisitKey()) || !draft.getVisitId().equals(detail.getVisitId())
                        || StringUtils.isBlank(detail.getVisitDetailsId())
                        || (detail.getBaseEntityId() != null && !draft.getBaseEntityId().equals(detail.getBaseEntityId()))
                        || !normalizedReturningAnswer(field, (String) values.get(0)).equals(detail.getDetails())
                        || !gson.toJsonTree(observation).equals(gson.fromJson(detail.getJsonDetails(), JsonObject.class))) {
                    return null;
                }
                answers.put(field, (String) values.get(0));
            }
            return answers;
        } catch (JsonParseException | IllegalArgumentException e) {
            return null;
        }
    }

    private static String normalizedReturningAnswer(String field, String value) {
        return APPOINTMENT.equals(field) ? APPOINTMENT_DATE.parseLocalDate(value).toString() : value;
    }

    private boolean isActiveOrdinaryDraft(Visit draft, Date now, TimeZone zone) {
        return !historyEdit && draft != null && visitRepository().isPrEPVisitDraft(draft.getVisitId())
                && isExactDraft(draft, now, zone);
    }

    private PrEPSuppliedAppointment suppliedAppointment(Visit draft, Map<String, List<VisitDetail>> savedDetails,
                                                       Date now, TimeZone zone) {
        return suppliedAppointment(draft, savedDetails, now, zone,
                () -> !initiationRestrictions(draft, savedDetails, now, zone).isEmpty());
    }

    private PrEPSuppliedAppointment suppliedAppointment(Visit draft, Map<String, List<VisitDetail>> savedDetails,
                                                       Date now, TimeZone zone, BooleanSupplier injectableOnly) {
        if (historyEdit || !isActiveOrdinaryDraft(draft, now, zone) || !isExactDraft(draft, now, zone)) {
            return null;
        }
        LocalDate day = PrEPScreeningHivHistory.clinicDay(now.getTime());
        Event saved = MarpPepVisitInteractor.readEvent(draft);
        PrEPSuppliedAppointment exact = PrEPSuppliedAppointment.evaluateSavedDraft(draft, savedDetails,
                memberObject.getBaseEntityId(), visitId, expectedSubmissionId, day,
                PrEPLenStockOut.evidence(draft, saved, savedDetails,
                        PrEPLenStockOut.claimsNoSupply(saved) && injectableOnly.getAsBoolean(),
                        day));
        return exact == null ? null : exact.requireElapsedAdmission(draft);
    }

    private boolean isIneligibleWithoutSupply(Visit visit, Map<String, List<VisitDetail>> retained,
                                              Event event, boolean condomRule, Date now, TimeZone zone) {
        if (historyEdit || visit == null || !condomRule || event == null || event.getObs() == null
                || hivEndsAtScreening(event)
                || !visitRepository().isPrEPVisitDraft(visit.getVisitId())
                || !PrEPInitialScreeningReasons.draftHasIneligibleScreening(visit, retained)) {
            return false;
        }
        // An Initiation decision or retained dispensing evidence keeps its existing appointment path.
        return retained.keySet().stream().noneMatch(PrEPVisitInteractor::isInitiationOrSupplyField)
                && event.getObs().stream().noneMatch(obs -> isInitiationOrSupplyField(obs.getFormSubmissionField())
                        || isInitiationOrSupplyField(obs.getFieldCode()))
                && isExactDraft(visit, now, zone);
    }

    private static boolean isInitiationOrSupplyField(String field) {
        return "prep_status".equals(field) || PrEPDispensing.DRUG.equals(field)
                || PrEPDispensing.PILLS.equals(field) || PrEPDispensing.isSupplyField(field);
    }

    private Visit resolveSelection(Date now, TimeZone zone) {
        VisitRepository repository = visitRepository();
        String clientId = memberObject.getBaseEntityId();
        if (historyEdit) {
            Visit previous = repository.getPrEPVisit(clientId, visitId, expectedSubmissionId);
            if (previous != null && !repository.isPrEPVisitDraft(visitId) && !PrEPDirectHivStop.isRecorded(previous)) {
                return previous;
            }
        } else if (deviceDay(now, zone).equals(openedDay) && canProvideServices(now)) {
            if (visitId == null) {
                if (canStartOrdinaryVisit(now, zone)) {
                    return null;
                }
            } else {
                Visit draft = repository.getPrEPDraft(clientId, visitId, expectedSubmissionId, now, zone);
                if (draft != null) {
                    return draft;
                }
            }
        }
        throw new IllegalStateException("The PrEP visit selection is no longer available");
    }

    private boolean canStartOrdinaryVisit(Date now, TimeZone zone) {
        return PrEPProfileVisitState.read(visitRepository(), memberObject.getBaseEntityId(), now, zone, true)
                .action == PrEPProfileVisitState.Action.PROVIDE;
    }

    private boolean canProvideServices(Date now) {
        return isEligible() && !PrEPSavedFollowUp.read(visitRepository().getReadableDatabase(),
                memberObject.getBaseEntityId(), PrEPScreeningHivHistory.clinicDay(now.getTime())).hivPositive;
    }

    private boolean isEligible() {
        return !KvpDao.isClientClosed(memberObject.getBaseEntityId(), Constants.PROFILE_TYPES.PrEP_PROFILE);
    }

    private void refreshLinked(JSONObject form, Visit selected) throws JSONException {
        String day = sourceDay(selected);
        if (form != null && !day.isEmpty()) {
            new LinkedMarpAnswers(form, MarpPepVisitInteractor.readEvent(selected), context)
                    .apply(visitRepository(), memberObject.getBaseEntityId(), day);
        }
    }

    public void prepareVisitTypeLaunch(BaseKvpVisitAction action, JSONObject prepared, Consumer<JSONObject> onReady) {
        appExecutors.diskIO().execute(() -> {
            JSONObject launch = null;
            try {
                if (action == actionList.get(context.getString(R.string.prep_visit_type))) {
                    Date now = new Date(DateTimeUtils.currentTimeMillis());
                    TimeZone zone = TimeZone.getDefault();
                    Visit selected = resolveSelection(now, zone);
                    Event saved = MarpPepVisitInteractor.readEvent(selected);
                    if (selected == null || isExactSavedEvent(selected, saved)) {
                        launch = new JSONObject(prepared.toString());
                        Calendar day = marpPrefillDay(selected, now, zone);
                        if (!sourceDay(selected).isEmpty()) {
                            VisitRepository visits = visitRepository();
                            String client = memberObject.getBaseEntityId();
                            boolean alreadyRecorded = MarpPrEPLink.externalHistory(visits, client, selected) != null;
                            boolean previous = visits.getVisits(client, Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT)
                                    .stream().anyMatch(row -> (selected == null || row.getDate().before(selected.getDate()))
                                            && !visits.isPrEPVisitDraft(row.getVisitId()));
                            launch.getJSONObject("global").put("ask_transfer_history", !alreadyRecorded)
                                    .put("ask_return_history", !previous && !alreadyRecorded);
                            refreshLinked(launch, selected);
                        } else if (!historyEdit) {
                            PrEPVisitTypePrefill.apply(launch, selected == null ? null : loadDetails(selected), saved,
                                    memberObject.getBaseEntityId(), day, visitRepository());
                        }
                    }
                }
            } catch (JSONException | RuntimeException e) {
                launch = null;
                Timber.d("PrEP Visit Type suggestion unavailable (%s)", e.getClass().getSimpleName());
            }
            JSONObject result = launch;
            appExecutors.mainThread().execute(() -> onReady.accept(result));
        });
    }

    public void prepareScreeningLaunch(BaseKvpVisitAction action, JSONObject prepared, String clientId,
                                       String selectedVisitId, String selectedSubmissionId, TimeZone zone,
                                       Consumer<JSONObject> onReady) {
        if (!isScreeningDayCurrent(zone)) {
            onReady.accept(null);
            return;
        }
        appExecutors.diskIO().execute(() -> {
            JSONObject launch = null;
            try {
                if (action != actionList.get(context.getString(R.string.prep_screening)) || !isScreeningDayCurrent(zone)) {
                    throw new IllegalStateException("PrEP Screening card changed");
                }
                Date now = new Date(DateTimeUtils.currentTimeMillis());
                Visit selected = resolveScreeningSelection(clientId, selectedVisitId, selectedSubmissionId, now, zone);
                if (isScreeningDayCurrent(zone)) {
                    launch = historyEdit ? historicalScreeningCopy(prepared, selected, now)
                            : screeningLaunchCopy(prepared, selected, clientId, now, zone);
                    refreshLinked(launch, selected);
                }
            } catch (JSONException | RuntimeException e) {
                launch = null;
                Timber.d("PrEP Screening selection unavailable (%s)", e.getClass().getSimpleName());
            }
            JSONObject result = launch;
            appExecutors.mainThread().execute(() -> onReady.accept(result));
        });
    }

    private JSONObject historicalScreeningCopy(JSONObject prepared, Visit selected, Date now)
            throws JSONException {
        LocalDate clinicDay = PrEPScreeningHivHistory.clinicDay(now.getTime());
        Event saved = MarpPepVisitInteractor.readEvent(selected);
        if (!isExactSavedEvent(selected, saved)) {
            throw new IllegalStateException("PrEP History event does not match selected visit");
        }
        LocalDate visitDay = PrEPScreeningHivHistory.clinicDay(selected.getDate().getTime());
        JSONObject history = PrEPScreeningHivHistory.prepareHistoricalEdit(prepared, saved, visitDay, clinicDay);
        boolean datedCorrection = history.getJSONObject("global").optBoolean("prep_hiv_historical_edit");
        if (!datedCorrection) {
            history = new JSONObject(history.toString());
            PrEPScreeningHivHistory.prepareActualDate(history, saved, clinicDay);
        }
        PrEPScreeningHivHistory.restoreOptionalHistory(history, saved);
        CardSave staged = historyChanges.get(Constants.PrEP_FOLLOWUP_FORMS.SCREENING);
        if (staged != null) {
            PrEPScreeningHivHistory.restoreStagedTest(history, staged.savedForm);
        }
        String symptoms = singleAnswer(saved, "acute_hiv");
        if (("yes".equals(symptoms) || "no".equals(symptoms)) && (datedCorrection
                ? PrEPInitialScreeningReasons.savedDisposition(selected, loadDetails(selected)) == Disposition.INELIGIBLE
                : visitDay.equals(clinicDay) && Boolean.TRUE.equals(selected.getProcessed())
                        && hasUniquePrEPSubmission(selected)
                        && PrEPInitialScreeningReasons.hasCompletedFirstScreening(selected, loadDetails(selected)))) {
            JSONObject field = org.smartregister.util.JsonFormUtils.getFieldJSONObject(
                    history.getJSONObject(STEP1).getJSONArray(FIELDS), "acute_hiv");
            if (field != null) {
                // This first Screening recorded symptoms independently of weight.
                // Keep the saved answer editable so Native Form does not clear it as irrelevant.
                field.remove("relevance");
            }
        }
        PrEPCreatinineCapture.prepareHistory(history, visitRepository().getReadableDatabase(),
                selected, saved, visitDay, context);
        PrEPCreatinineReuse.prepare(history, visitRepository(), selected.getBaseEntityId(), selected.getVisitId(),
                saved, selected.getDate().getTime(), context);
        PrEPCreatinineLoss.showHistory(history, visitRepository().getReadableDatabase(), selected, saved, context);
        return history;
    }

    public boolean isScreeningSelectionCurrent(String clientId, String selectedVisitId, String selectedSubmissionId,
                                               TimeZone zone) {
        if (!isScreeningDayCurrent(zone)) {
            return false;
        }
        try {
            // Recheck storage at delivery. A save elsewhere can supersede a queued foreground result.
            resolveScreeningSelection(clientId, selectedVisitId, selectedSubmissionId, new Date(DateTimeUtils.currentTimeMillis()), zone);
            return isScreeningDayCurrent(zone);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean isScreeningDayCurrent(TimeZone zone) {
        return zone.equals(TimeZone.getDefault()) && openedDay.equals(deviceDay(new Date(DateTimeUtils.currentTimeMillis()), zone));
    }

    private Visit resolveScreeningSelection(String clientId, String selectedVisitId, String selectedSubmissionId,
                                            Date now, TimeZone zone) {
        if (StringUtils.isBlank(clientId) || !clientId.equals(memberObject.getBaseEntityId())
                || !Objects.equals(selectedVisitId, visitId) || !Objects.equals(selectedSubmissionId, expectedSubmissionId)
                || !openedDay.equals(deviceDay(now, zone))) {
            throw new IllegalStateException("PrEP Screening selection changed");
        }
        return resolveSelection(now, zone);
    }

    private JSONObject screeningLaunchCopy(JSONObject prepared, Visit selected, String clientId, Date now, TimeZone zone) {
        JSONObject launch = prepared;
        try {
            VisitRepository repository = visitRepository();
            Event saved = MarpPepVisitInteractor.readEvent(selected);
            boolean exactEvent = selected != null && isExactSavedEvent(selected, saved);
            String disposition = "insufficient_records";
            if (selected != null) {
                String priorSubmission = PrEPScreeningHistory.priorSubmission(repository, clientId,
                        selected.getVisitId(), selected.getFormSubmissionId(), now.getTime());
                if (priorSubmission != null) {
                    disposition = "verified_prior";
                } else if (exactEvent && "new_client".equals(clientVisitType) && isSavedNewVisitType(saved)) {
                    disposition = "first_screening";
                }
            }
            // The dated-test flag still drives eligibility. The saved Visit Type only affects presentation.
            launch = new JSONObject(prepared.toString());
            launch.getJSONObject("global").put("prep_screening_history_disposition", disposition);
            if (selected != null && !exactEvent) {
                return launch;
            }
            Map<String, List<VisitDetail>> screeningDetails = selected == null ? Collections.emptyMap() : loadDetails(selected);
            try {
                PrEPPendingHepatitis.prepare(launch, repository.getReadableDatabase(), clientId, visitId, context);
            } catch (JSONException | RuntimeException e) {
                Timber.w("PrEP pending hepatitis lookup unavailable (%s)", e.getClass().getSimpleName());
            }
            Visit completedBiomedical = null;
            try {
                Calendar facilityDay = marpPrefillDay(selected, now, zone);
                completedBiomedical = PrEPOtherServicesCodedReferralPrefill.latestCompletedBiomedical(
                        type -> repository.getVisits(clientId, type), clientId, facilityDay);
                PrEPScreeningHepatitis.prefill(launch, repository.getReadableDatabase(), completedBiomedical,
                        MarpPepVisitInteractor.readEvent(completedBiomedical), saved, screeningDetails, facilityDay, clientId);
            } catch (JSONException | RuntimeException e) {
                Timber.d("PrEP hepatitis suggestion unavailable (%s)", e.getClass().getSimpleName());
            }
            LocalDate clinicDay = PrEPScreeningHivHistory.clinicDay(now.getTime());
            if (selected != null && PrEPVisitsUtil.usesCondomCompletion(selected)) {
                PrEPScreeningHivHistory.prepareActualDate(launch, saved, clinicDay);
            }
            PrEPCreatinineCapture.prepareLaunch(launch, repository.getReadableDatabase(), clientId, saved,
                    verifiedDraftServiceDay(selected, now, zone, clinicDay), context);
            JSONObject global = launch.getJSONObject("global");
            global.put("prep_part18_ordinary_screening",
                    selected != null && PrEPVisitsUtil.usesCondomCompletion(selected)
                            && isActiveOrdinaryDraft(selected, now, zone)
                            && ("new_client".equals(clientVisitType)
                                || PrEPScreeningInjectableRestriction.isFollowUpType(clientVisitType)));
            if (global.optBoolean(PrEPCreatinineCapture.SERUM_SCREENING)
                    && PrEPScreeningCreatinineResult.isSerum(global.optString("prep_crcl_entry_method"))) {
                PrEPCreatinineReuse.prepare(launch, repository, clientId, visitId, saved, now.getTime(), context);
                if (global.optString("prep_crcl_prior_window").isEmpty()
                        && global.optString("prep_crcl_pending_mode").isEmpty()) {
                    PrEPExternalHistory prior = PrEPExternalHistory.read(key -> PrEPCarriedAnswers.answer(saved, key));
                    if (prior == null) prior = MarpPrEPLink.externalHistory(repository, clientId, selected);
                    if (prior != null) {
                        PrEPCreatinineScreeningAlerts.prepareTransferReminder(launch, prior.start,
                                PrEPScreeningHivHistory.clinicDay(now.getTime()), context);
                    }
                }
            } else if (global.optBoolean("prep_crcl_numeric") && global.optString("prep_crcl_pending_mode").isEmpty()) {
                global.put("prep_crcl_new_visit", exactEvent && "new_client".equals(clientVisitType)
                        && isSavedNewVisitType(saved));
                PrEPCreatinineFollowUp.prepare(launch, repository, clientId, visitId, now.getTime(), context);
                PrEPExternalHistory prior = PrEPExternalHistory.read(key -> PrEPCarriedAnswers.answer(saved, key));
                if (prior != null && global.optString("prep_crcl_no_result_stage").isEmpty()
                        && !global.optBoolean("prep_crcl_linked_normal")) {
                    LocalDate due = prior.start.plusMonths(3);
                    global.put("prep_crcl_no_result_stage", PrEPScreeningHivHistory.clinicDay(now.getTime())
                            .isBefore(due) ? "due_by" : "overdue");
                    global.put("prep_crcl_no_result_due_day", due.toString("dd-MM-yyyy"));
                }
                if (selected != null) {
                    PrEPCreatinineScreeningAlerts.prepare(launch, repository.getReadableDatabase(),
                            clientId, selected.getVisitId(), now.getTime(), context);
                }
            }
            if ("optional".equals(global.optString("prep_hiv_follow_up_timing"))) {
                PrEPScreeningHivHistory.prepareOptionalTest(launch, saved);
            }
            PrEPScreeningKidneyTreatment.prepare(launch, true, repository, clientId,
                    selected == null ? null : selected.getVisitId(), selected == null ? null : selected.getFormSubmissionId(),
                    now.getTime(), screeningDetails.get(PrEPScreeningKidneyTreatment.FIELD),
                    PrEPScreeningKidneyTreatment.savedContext(selected, saved, screeningDetails));
            Calendar serviceDay = marpPrefillDay(selected, now, zone);
            if (serviceDay != null) {
                boolean allowOrdinarySuggestions = selected == null || PrEPVisitsUtil.usesCondomCompletion(selected);
                if (allowOrdinarySuggestions) {
                    launch = PrEPScreeningStiPrefill.withSuggestion(launch, selected, saved, clientId, serviceDay,
                            repository, context);
                }
                // The first-Screening HTS rule also applies to a verified New Visit Type on an older draft.
                Calendar facilityDay = PrEPOtherServicesCodedReferralPrefill.referralDay(serviceDay.getTime());
                if (!"optional".equals(global.optString("prep_hiv_follow_up_timing"))) {
                    launch = PrEPScreeningHtsPrefill.withSuggestion(launch, selected, saved, clientId, facilityDay,
                            repository, context, allowOrdinarySuggestions, completedBiomedical);
                }
                if (allowOrdinarySuggestions) {
                    launch = PrEPScreeningStiEducationPrefill.withSuggestion(launch, selected, saved, clientId,
                            serviceDay, repository, context);
                }
            }
            if (selected != null) {
                Set<PrEPScreeningInjectableRestriction.Reason> savedReasons =
                        screeningFindings(selected, screeningDetails, now, zone);
                if (global.optBoolean("prep_part18_ordinary_screening")) {
                    PrEPInitiationRestrictionNotice.prepareScreening(launch, savedReasons,
                            PrEPCreatinineRestrictionEvidence.screeningHistory(repository, selected,
                                    PrEPScreeningHivHistory.clinicDay(now.getTime())));
                } else {
                    PrEPInitiationRestrictionNotice.appendAcceptedScreening(launch, savedReasons, context);
                }
            }
            return launch;
        } catch (JSONException | RuntimeException e) {
            Timber.d("PrEP Screening suggestion unavailable (%s)", e.getClass().getSimpleName());
            return launch;
        }
    }

    private static boolean isSavedNewVisitType(Event event) {
        Obs visitType = null;
        if (event.getObs() != null) {
            for (Obs obs : event.getObs()) {
                if (obs != null && VISIT_TYPE_FIELD.equals(obs.getFormSubmissionField())) {
                    if (visitType != null) {
                        return false;
                    }
                    visitType = obs;
                }
            }
        }
        return visitType != null && VISIT_TYPE_FIELD.equals(visitType.getFieldCode())
                && "concept".equals(visitType.getFieldType())
                && Collections.singletonList("new_client").equals(visitType.getValues());
    }

    private void prepareOralDispensing(JSONObject copy, Visit selected, Event exactDraft, LocalDate clinicDay,
                                        Date now) throws JSONException {
        String formattedDay = PrEPSuppliedAppointment.format(clinicDay);
        JSONObject global = copy.getJSONObject("global");
        global.put(PrEPSuppliedAppointment.CLINIC_DAY, formattedDay);
        global.put(PrEPOralSupply.ENABLED, true);
        int estimate = PrEPScreeningPriorSupply.oralPillsLeft(visitRepository().getReadableDatabase(),
                selected.getBaseEntityId(), selected.getVisitId(), selected.getFormSubmissionId(),
                now.getTime());
        global.put(PrEPOralSupply.ESTIMATE, estimate);
        JSONArray fields = copy.getJSONObject("step2").getJSONArray(FIELDS);
        JSONObject actual = org.smartregister.util.JsonFormUtils.getFieldJSONObject(fields, PrEPDispensing.DATE);
        actual.put("max_date", formattedDay);
        if (singleAnswer(exactDraft, PrEPDispensing.DATE) == null) {
            actual.put("value", formattedDay);
        }
        String savedLeft = PrEPOralSupply.usesWindow(exactDraft)
                ? singleAnswer(exactDraft, PrEPOralSupply.LEFT) : null;
        global.put(PrEPOralSupply.OPENED_LEFT, savedLeft == null ? Integer.toString(estimate) : savedLeft);
        if (!PrEPOralSupply.usesWindow(exactDraft) && PrEPOralSupply.schedulesInInitiation(exactDraft)) {
            org.smartregister.util.JsonFormUtils.getFieldJSONObject(fields, APPOINTMENT).remove("value");
        }
    }

    private boolean historyLow(Visit visit, Event event) {
        return PrEPCreatinineCapture.lowInHistory(event)
                || PrEPCreatinineReuse.reusedLowInHistory(visitRepository(), visit, event);
    }

    private JSONObject historyInitiation(JSONObject prepared, Visit visit, CardSave staged) throws Exception {
        Event stored = MarpPepVisitInteractor.readEvent(visit);
        if (!isExactSavedEvent(visit, stored)) {
            throw new IllegalStateException("History selection changed");
        }
        boolean low = historyLow(visit, stored);
        if (staged != null) {
            JSONObject screening = new JSONObject(staged.preparedForm);
            if (screening.getJSONObject("global").optBoolean("prep_crcl_numeric")) {
                Event card = prepareVisitEvent(visit.getBaseEntityId(), getEncounterType(),
                        Collections.singletonMap(Constants.PrEP_FOLLOWUP_FORMS.SCREENING, staged.savedForm), "");
                PrEPCreatinineCapture.prepareHistorySave(card, screening, new HashSet<>(), stored,
                        PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime()),
                        visitRepository().getReadableDatabase());
                low = PrEPCreatinineCapture.lowInHistory(card)
                        || "no".equals(singleAnswer(card, PrEPCreatinineReuse.REQUEST))
                        && screening.getJSONObject("global").optBoolean("prep_crcl_prior_low");
            }
        }
        JSONObject copy = new JSONObject(prepared.toString());
        PrEPSuppliedAppointment.prepareHistoryDate(copy, stored, PrEPScreeningHivHistory.clinicDay(visit.getDate().getTime()));
        if (low) {
            PrEPInitiationRestrictionNotice.apply(copy,
                    Collections.singleton(PrEPScreeningInjectableRestriction.Reason.LOW_CLEARANCE), context);
        }
        return copy;
    }

    public void prepareInitiationLaunch(BaseKvpVisitAction action, JSONObject prepared, Consumer<JSONObject> onReady) {
        CardSave staged = historyChanges.get(Constants.PrEP_FOLLOWUP_FORMS.SCREENING);
        appExecutors.diskIO().execute(() -> {
            JSONObject launch = null;
            Visit selected = null;
            Date now = new Date(DateTimeUtils.currentTimeMillis());
            TimeZone zone = TimeZone.getDefault();
            LocalDate clinicDay = PrEPScreeningHivHistory.clinicDay(now.getTime());
            try {
                if (historyEdit && action != null && action == actionList.get(context.getString(R.string.prep_initiation))) {
                    selected = resolveSelection(now, zone);
                    launch = historyInitiation(prepared, selected, staged);
                } else if (!historyEdit && action != null && action == actionList.get(context.getString(R.string.prep_initiation))) {
                    selected = resolveSelection(now, zone);
                    JSONObject copy = new JSONObject(prepared.toString());
                    PrEPInitiationActionHelper.prepareSideEffectEligibility(copy, visitRepository(), selected, now.getTime());
                    Event exactDraft = MarpPepVisitInteractor.readEvent(selected);
                    String initiatedDay = PrEPSuppliedAppointment.format(clinicDay);
                    if (selected != null && visitRepository().isPrEPVisitDraft(selected.getVisitId())) {
                        Map<String, List<VisitDetail>> savedDetails = loadDetails(selected);
                        if (!isExactDraft(selected, now, zone)) {
                            throw new IllegalStateException("PrEP Initiation draft changed while reading Screening");
                        }
                        Set<PrEPScreeningInjectableRestriction.Reason> restrictions = screeningFindings(
                                selected, savedDetails, now, zone);
                        PrEPInitiationRestrictionNotice.apply(copy, restrictions, context);
                        PrEPLenStockOut.prepare(copy, restrictions.contains(
                                PrEPScreeningInjectableRestriction.Reason.LOW_CLEARANCE), exactDraft);
                        if (PrEPInitiationDate.isInitiated(exactDraft)) {
                            initiatedDay = PrEPInitiationDate.verifiedDay(selected, exactDraft,
                                    savedDetails.get(PrEPInitiationDate.FIELD));
                        }
                    }
                    copy.getJSONObject("global").put(PrEPInitiationDate.FORM_DAY, initiatedDay);
                    if (isActiveOrdinaryDraft(selected, now, zone)) {
                        prepareOralDispensing(copy, selected, exactDraft, clinicDay, now);
                        PrEPExternalHistory external = PrEPExternalHistory.read(key -> PrEPCarriedAnswers.answer(exactDraft, key));
                        if ((external != null && external.restartOnly(clinicDay))
                                || PrEPScreeningPriorSupply.read(visitRepository().getReadableDatabase(),
                                selected.getBaseEntityId(), selected.getVisitId(), selected.getFormSubmissionId(),
                                now.getTime(), DateTimeZone.forID("Africa/Dar_es_Salaam")).requiresLenRestart(clinicDay)) {
                            PrEPInitiationActionHelper.requireLenRestart(copy);
                        }
                    }
                    if (isExactSavedEvent(selected, exactDraft)) {
                        if (isActiveOrdinaryDraft(selected, now, zone)
                                && clinicDay.equals(verifiedDraftServiceDay(selected, now, zone, clinicDay))) {
                            copy.getJSONObject("global").put("prep_crcl_oral_reminder",
                                    PrEPCreatinineReuse.oralReminder(visitRepository(), selected, exactDraft, now.getTime()));
                        }
                        PrEPOralDispensing.restoreOverride(copy, exactDraft);
                        PrEPVisitTypePrefill.prepareInitiation(copy, exactDraft);
                        PrEPCreatinineInitiation.prepare(copy, visitRepository(), selected, exactDraft,
                                now.getTime());
                    }
                    launch = copy;
                }
            } catch (Exception e) {
                Timber.d("PrEP Initiation selection unavailable (%s)", e.getClass().getSimpleName());
            }
            JSONObject launchForm = launch;
            Visit openedSelection = selected;
            appExecutors.mainThread().execute(() -> onReady.accept(launchForm != null
                    && (historyEdit ? staged == historyChanges.get(Constants.PrEP_FOLLOWUP_FORMS.SCREENING)
                            : isInitiationSelectionCurrent(action, openedSelection, zone, clinicDay)) ? launchForm : null));
        });
    }

    private boolean isInitiationSelectionCurrent(BaseKvpVisitAction action, Visit opened, TimeZone zone,
                                                 LocalDate clinicDay) {
        Date now = new Date(DateTimeUtils.currentTimeMillis());
        if (historyEdit || action != actionList.get(context.getString(R.string.prep_initiation))
                || !zone.equals(TimeZone.getDefault())
                || !clinicDay.equals(PrEPScreeningHivHistory.clinicDay(now.getTime()))) {
            return false;
        }
        try {
            Visit current = resolveSelection(now, zone);
            return opened == null ? current == null
                    : current != null && opened.getBaseEntityId().equals(current.getBaseEntityId())
                    && opened.getVisitId().equals(current.getVisitId())
                    && opened.getFormSubmissionId().equals(current.getFormSubmissionId())
                    && Objects.equals(opened.getJson(), current.getJson())
                    && Objects.equals(opened.getPreProcessedJson(), current.getPreProcessedJson());
        } catch (RuntimeException e) {
            return false;
        }
    }

    public void prepareOtherServicesLaunch(JSONObject prepared, Consumer<JSONObject> onReady) {
        boolean staged = historyChanges.containsKey(Constants.PrEP_FOLLOWUP_FORMS.OTHER_SERVICES);
        appExecutors.diskIO().execute(() -> {
            Date now = new Date(DateTimeUtils.currentTimeMillis());
            TimeZone zone = TimeZone.getDefault();
            JSONObject launch = historyEdit ? historicalOtherServicesCopy(prepared, now, zone, staged)
                    : otherServicesLaunchCopy(prepared, now, zone);
            try {
                if (linkedDay != null && !staged) refreshLinked(launch, resolveSelection(now, zone));
                appExecutors.mainThread().execute(() -> onReady.accept(launch));
            } catch (JSONException | RuntimeException invalidLink) {
                appExecutors.mainThread().execute(() -> onReady.accept(null));
            }
        });
    }

    private JSONObject historicalOtherServicesCopy(JSONObject prepared, Date now, TimeZone zone, boolean staged) {
        try {
            Visit selected = resolveSelection(now, zone);
            Event saved = MarpPepVisitInteractor.readEvent(selected);
            if (!isExactSavedEvent(selected, saved)) {
                return null;
            }
            Map<String, List<VisitDetail>> details = loadDetails(selected);
            JSONObject launch = PrEPOtherServicesActionHelper.withMaternalOptions(
                    prepared, memberObject.getGender(), saved.getObs(), details, staged);
            return PrEPOtherServicesActionHelper.hasLegacyPepReferral(saved.getObs())
                    ? PrEPOtherServicesActionHelper.withSavedReferral(launch, saved.getObs(), savedDetailFields(details))
                    : launch;
        } catch (JSONException | RuntimeException e) {
            Timber.d("PrEP Other Services History selection unavailable (%s)", e.getClass().getSimpleName());
            return null;
        }
    }

    private JSONObject otherServicesLaunchCopy(JSONObject prepared, Date now, TimeZone zone) {
        JSONObject launch;
        Visit destination;
        Event event;
        Map<String, List<VisitDetail>> savedDetails;
        try {
            destination = resolveSelection(now, zone);
            event = MarpPepVisitInteractor.readEvent(destination);
            if (destination != null && !isExactSavedEvent(destination, event)) {
                return null;
            }
            savedDetails = destination == null ? Collections.emptyMap() : loadDetails(destination);
            launch = PrEPOtherServicesActionHelper.withCurrentServiceOptions(prepared, memberObject.getGender(),
                    event == null ? Collections.emptyList() : event.getObs(), savedDetails);
        } catch (JSONException | RuntimeException e) {
            Timber.d("PrEP Other Services selection unavailable (%s)", e.getClass().getSimpleName());
            return null;
        }

        try {
            String clientId = memberObject.getBaseEntityId();
            Set<String> savedFields = Collections.emptySet();
            List<Obs> savedObservations = Collections.emptyList();
            Set<String> savedDetailKeys = savedDetails.keySet();
            boolean stockOut = false;
            if (event != null) {
                stockOut = PrEPLenStockOut.isRecorded(event);
                PrEPSuppliedAppointment supplied = suppliedAppointment(destination, savedDetails, now, zone);
                if (supplied != null) {
                    launch = new JSONObject(launch.toString());
                    supplied.prepareOtherServices(launch);
                    launch.getJSONObject("global").put(PrEPSuppliedAppointment.CLINIC_DAY, PrEPSuppliedAppointment.format(
                            PrEPScreeningHivHistory.clinicDay(now.getTime())));
                } else if (suppliedAppointment != null && !isNotInitiated(event)
                        && !isIneligibleWithoutSupply(destination, savedDetails, event, usesCondomCompletion, now, zone)) {
                    launch = new JSONObject(launch.toString());
                    PrEPOtherServicesActionHelper.removeAppointment(launch);
                }
                Set<String> detailAnswers = savedDetailFields(savedDetails);
                savedFields = savedAnswerFields(event, savedDetails.keySet());
                savedObservations = event.getObs();
                if (savedFields.stream().anyMatch(PrEPOtherServicesActionHelper::isReferralField)) {
                    launch = PrEPOtherServicesActionHelper.withSavedReferral(launch, event.getObs(), detailAnswers);
                }
                if (supplied != null && supplied.isStockOut()) {
                    PrEPLenStockOut.prepareReferral(launch);
                }
            }
            Calendar serviceDay = marpPrefillDay(destination, now, zone);
            VisitRepository repository = visitRepository();
            boolean cardAlreadySaved = PrEPOtherServicesActionHelper.hasSavedCard(
                    launch, savedObservations, savedDetailKeys);
            Map<String, List<VisitDetail>> referral = Collections.emptyMap();
            Calendar referralDay = marpPrefillDay(destination, now, zone);
            if (referralDay != null && !stockOut && PrEPOtherServicesActionHelper.canSuggestReferral(launch)
                    && savedFields.stream().noneMatch(PrEPOtherServicesActionHelper::isReferralField)) {
                referral = referralSuggestion(repository, clientId, referralDay, launch, cardAlreadySaved);
            }
            if (serviceDay == null) {
                return PrEPOtherServicesActionHelper.withMarpSuggestions(launch, Collections.emptyMap(), referral);
            }
            Map<String, List<VisitDetail>> condoms = Collections.emptyMap();
            if (!PrEPOtherServicesActionHelper.hasPreparedCondomAnswers(launch)
                    && savedFields.stream().noneMatch(PrEPOtherServicesActionHelper::isCondomField)) {
                condoms = PrEPOtherServicesCondomPrefill.project(
                        repository.getVisits(clientId, Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT),
                        clientId, serviceDay);
            }
            Map<String, List<VisitDetail>> services = Collections.emptyMap();
            if (!cardAlreadySaved) {
                services = servicesSuggestion(repository, clientId, serviceDay, launch);
            }
            launch = PrEPOtherServicesActionHelper.withMarpSuggestions(launch, condoms, referral, services);
            if (!cardAlreadySaved) {
                return PrEPOtherServicesIecPrefill.withSuggestion(launch, PrEPOtherServicesIecPrefill.project(
                        repository.getVisits(clientId, Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT),
                        clientId, serviceDay));
            }
            return launch;
        } catch (JSONException | RuntimeException e) {
            Timber.d("PrEP Other Services suggestion unavailable (%s)", e.getClass().getSimpleName());
            return launch;
        }
    }

    private Map<String, List<VisitDetail>> referralSuggestion(VisitRepository repository, String clientId,
            Calendar serviceDay, JSONObject prepared, boolean cardAlreadySaved) {
        try {
            Visit source = PrEPOtherServicesCodedReferralPrefill.latestCompletedSource(
                    type -> repository.getVisits(clientId, type), clientId, serviceDay);
            if (source == null) {
                return Collections.emptyMap();
            }
            List<Visit> visits = Collections.singletonList(source);
            Map<String, List<VisitDetail>> vmmc = PrEPOtherServicesVmmcPrefill.project(
                    visits, clientId, serviceDay, cardAlreadySaved);
            // A saved card with no referral answer only receives the existing single-VMMC suggestion.
            if (cardAlreadySaved && vmmc.isEmpty()) {
                return Collections.emptyMap();
            }
            return PrEPOtherServicesCodedReferralPrefill.withAdditionalReferrals(
                    prepared, vmmc, visits, clientId, serviceDay, context);
        } catch (RuntimeException e) {
            Timber.d("PrEP Other Services referral suggestion unavailable (%s)", e.getClass().getSimpleName());
        }
        return Collections.emptyMap();
    }

    private Map<String, List<VisitDetail>> servicesSuggestion(VisitRepository repository, String clientId,
            Calendar serviceDay, JSONObject prepared) {
        try {
            if (MarpVisitStatus.read(repository, clientId, serviceDay).isCompleteToday()) {
                List<Visit> visits = repository.getVisits(clientId, Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT);
                Map<String, List<VisitDetail>> typedOther = PrEPOtherServicesTypedOtherPrefill.project(
                        prepared, visits, clientId, serviceDay);
                return typedOther.isEmpty()
                        ? PrEPOtherServicesMentalHealthPrefill.project(prepared, visits, clientId, serviceDay)
                        : typedOther;
            }
        } catch (RuntimeException e) {
            Timber.d("PrEP Other Services service suggestion unavailable (%s)", e.getClass().getSimpleName());
        }
        return Collections.emptyMap();
    }

    private boolean isExactSavedEvent(Visit destination, Event event) {
        return destination != null && event != null && StringUtils.isNotBlank(destination.getFormSubmissionId())
                && memberObject.getBaseEntityId().equals(event.getBaseEntityId()) && getEncounterType().equals(event.getEventType())
                && destination.getFormSubmissionId().equals(event.getFormSubmissionId());
    }

    private Set<String> savedAnswerFields(Event event, Set<String> detailFields) {
        // Retained blank observations and details are provider answers for prefill purposes.
        Set<String> fields = new HashSet<>(detailFields);
        if (event.getObs() != null) {
            for (Obs obs : event.getObs()) {
                if (obs != null) {
                    fields.add(obs.getFormSubmissionField());
                    fields.add(obs.getFieldCode());
                }
            }
        }
        return fields;
    }

    private Set<String> savedDetailFields(Map<String, List<VisitDetail>> details) {
        Set<String> fields = new HashSet<>();
        details.forEach((key, values) -> {
            if (values.stream().anyMatch(detail -> StringUtils.isNotBlank(detail.getDetails())
                    || StringUtils.isNotBlank(detail.getHumanReadable()))) {
                fields.add(key);
            }
        });
        return fields;
    }

    private static boolean hasAnswer(List<?> values) {
        return values != null && values.stream().anyMatch(
                value -> value != null && StringUtils.isNotBlank(value.toString()));
    }

    private Visit prepareReplacement(Visit previous, Map<String, List<VisitDetail>> retained,
                                     Map<String, CardSave> cards, PrEPVisitWrite action,
                                     Date now, TimeZone zone, boolean confirmStop,
                                     boolean screeningCorrection) throws Exception {
        Event event = previous == null ? null : new Gson().fromJson(previous.getJson(), Event.class);
        if (historyEdit && !isExactSavedEvent(previous, event)) {
            throw new IllegalStateException("The saved PrEP event does not match the selected History visit");
        }
        List<String> originalAnswers = historyEdit ? clinicalAnswers(event) : Collections.emptyList();
        if (event != null && previous.getDate() != null) {
            // Legacy PrEP JSON can label local time as UTC. The selected row holds the stored instant.
            event.setEventDate(previous.getDate());
        }
        boolean legacyDispensing = historyEdit && PrEPDispensing.needsHistoryCapture(event);
        boolean condomRule = previous == null || PrEPVisitsUtil.usesCondomCompletion(previous);
        boolean submitting = !historyEdit && action == PrEPVisitWrite.SUBMIT;
        boolean recoveringCollection = !historyEdit && PrEPVisitRevisions.isRefusedCollectionDraft(previous);
        Set<PrEPScreeningInjectableRestriction.Reason> submitRestrictions = submitting
                ? initiationRestrictions(previous, retained, now, zone) : Collections.emptySet();
        boolean submitInjectableOnly = !submitRestrictions.isEmpty();
        PrEPSuppliedAppointment savedSupply = submitting
                ? suppliedAppointment(previous, retained, now, zone, () -> submitInjectableOnly)
                : suppliedAppointment(previous, retained, now, zone);
        LocalDate clinicDay = PrEPScreeningHivHistory.clinicDay(now.getTime());
        boolean movedAppointment = false;
        boolean requiresIneligibleAppointment = (action == PrEPVisitWrite.SUBMIT
                || cards.containsKey(Constants.PrEP_FOLLOWUP_FORMS.OTHER_SERVICES))
                && isIneligibleWithoutSupply(previous, retained, event, condomRule, now, zone);
        Event savedScreening = null;
        JSONObject preparedScreening = null;
        JSONObject returnedScreening = null;
        boolean historicalHivCorrection = false;
        boolean newHistorySpecimen = false;
        boolean correctedStop = false;
        Set<String> changedFields = new HashSet<>();
        Set<String> hiddenReferralAnswers = Collections.emptySet();
        if (PrEPDirectHivStop.isRecorded(event)) {
            if (cards.containsKey(Constants.PrEP_FOLLOWUP_FORMS.VISIT_TYPE)
                    || cards.containsKey(Constants.PrEP_FOLLOWUP_FORMS.SCREENING)) {
                // Saving either source card invalidates the prior explicit choice.
                PrEPDirectHivStop.clear(event);
                changedFields.add(PrEPDirectHivStop.STATUS);
                changedFields.add(PrEPDirectHivStop.REASON);
            } else if (submitting && (stopAdmission(previous, retained, now, zone) == null
                    || !PrEPDirectHivStop.matchesSaved(previous, retained, clinicDay))) {
                throw new IllegalStateException("The saved PrEP stop no longer matches the selected Screening");
            }
        }
        // A Returning Positive Screening ends the visit even when the optional stop card was skipped.
        boolean closePositiveOnSubmit = submitting && condomRule && confirmedHivPositive(event)
                && "returning_client".equals(singleAnswer(event, VISIT_TYPE_FIELD))
                && !isNotInitiated(event) && !PrEPDirectHivStop.isRecorded(event);
        if (confirmStop || closePositiveOnSubmit) {
            String admission = stopAdmission(previous, retained, now, zone);
            if (admission == null) {
                throw new IllegalStateException("The selected PrEP visit cannot record this stop");
            }
            clearCurrentInitiation(event, changedFields);
            PrEPDirectHivStop.record(event, admission);
        }
        for (Map.Entry<String, CardSave> entry : cards.entrySet()) {
            String formName = entry.getKey();
            CardSave card = entry.getValue();
            boolean diabetesTreatmentHidden = false;
            String savedForm = Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(formName)
                    ? PrEPScreeningHivHistory.prepareSave(card.preparedForm, card.savedForm, clinicDay) : card.savedForm;
            if (Constants.PrEP_FOLLOWUP_FORMS.VISIT_TYPE.equals(formName)
                    && PrEPExternalHistory.validation(new JSONObject(card.preparedForm),
                    new JSONObject(savedForm), clinicDay) != 0) {
                throw new IllegalArgumentException("Invalid previous PrEP course");
            }
            Event savedCard = prepareVisitEvent(memberObject.getBaseEntityId(), getEncounterType(),
                    Collections.singletonMap(formName, savedForm), "");
            if (savedCard == null) {
                throw new IllegalArgumentException("The PrEP card could not be converted");
            }
            boolean positiveScreening = Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(formName)
                    && confirmedHivPositive(savedCard);
            if (Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(formName)) {
                JSONObject prepared = new JSONObject(card.preparedForm);
                JSONObject returned = new JSONObject(card.savedForm);
                diabetesTreatmentHidden = !historyEdit && PrEPScreeningDiabetes.treatmentHiddenByHistory(prepared)
                        && !"already_has_diabetes".equals(singleAnswer(savedCard, PrEPDiabetesScreening.STATUS));
                if (!historyEdit && !positiveScreening) {
                    PrEPScreeningDiabetes.verifyLegacyHighSave(prepared, returned, visitRepository(),
                            previous, retained, now.getTime());
                }
                if (historyEdit) {
                    JSONObject globals = prepared.optJSONObject("global");
                    historicalHivCorrection = globals != null && globals.optBoolean("prep_hiv_historical_edit");
                }
                PrEPScreeningWeightCriterion.Result weight = PrEPScreeningWeightCriterion.evaluate(
                        singleAnswer(savedCard, PrEPScreeningWeightCriterion.FIELD));
                if (!positiveScreening && weight == PrEPScreeningWeightCriterion.Result.UNAVAILABLE_OR_INVALID) {
                    throw new IllegalArgumentException("PrEP Screening requires a valid measured weight");
                }
                if (weight == PrEPScreeningWeightCriterion.Result.FAILS_WEIGHT) {
                    // A late Native Form callback cannot persist an eligible decision for a low weight.
                    for (Obs answer : savedCard.getObs()) {
                        if ("should_initiate".equals(answer.getFormSubmissionField())) {
                            answer.setValues(Collections.singletonList("no"));
                        }
                    }
                }
                savedCard.getObs().removeIf(obs ->
                        PrEPScreeningHivHistory.ACTUAL_TEST_DATE.equals(obs.getFormSubmissionField()));
                if (!historyEdit && PrEPScreeningHtsPrefill.hasMarpSuggestion(prepared)) {
                    if (!isExactSavedEvent(previous, event)) {
                        throw new IllegalStateException("The selected PrEP Screening event changed");
                    }
                    Calendar serviceDay = marpPrefillDay(previous, now, zone);
                    Calendar facilityDay = serviceDay == null ? null
                            : PrEPOtherServicesCodedReferralPrefill.referralDay(serviceDay.getTime());
                    VisitRepository repository = visitRepository();
                    Visit completed = PrEPOtherServicesCodedReferralPrefill.latestCompletedBiomedical(
                            type -> repository.getVisits(previous.getBaseEntityId(), type),
                            previous.getBaseEntityId(), facilityDay);
                    PrEPScreeningHtsPrefill.verifyMarpSuggestionSave(prepared, returned, previous, event,
                            repository, facilityDay, clinicDay, completed);
                }
                Event destination = event == null ? savedCard : event;
                if (!historyEdit) {
                    PrEPPendingHepatitis.retain(destination, savedCard, prepared);
                }
                if (positiveScreening) {
                    if (!historyEdit) {
                        PrEPScreeningHepatitis.clearScreeningLinks(destination);
                    }
                } else {
                    PrEPScreeningHepatitis.retainLinks(destination, savedCard, prepared, returned);
                    if (!historyEdit) {
                        PrEPScreeningHepatitis.retainCarriedAnswers(destination, savedCard, prepared);
                    }
                }
                if (!historyEdit && action == PrEPVisitWrite.SAVE_DRAFT && previous != null && condomRule) {
                    PrEPScreeningInjectableRestriction.enforceHivEligibility(savedCard, prepared);
                    savedScreening = savedCard;
                    preparedScreening = prepared;
                    returnedScreening = returned;
                }
            }
            if (!historyEdit && Constants.PrEP_FOLLOWUP_FORMS.VISIT_TYPE.equals(formName)) {
                PrEPCarriedAnswers.retain(event == null ? savedCard : event, savedCard,
                        new JSONObject(card.preparedForm), MarpPregnancyStatus.FIELD);
            }
            if (!sourceDay(previous).isEmpty()) {
                LinkedMarpAnswers.retain(event == null ? savedCard : event, new JSONObject(card.preparedForm));
            }
            Set<String> cardFields = card.changedFields(savedCard);
            if (Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(formName)) {
                // Older drafts can contain an independent radio answer. It never participates in a new Save.
                savedCard.getObs().removeIf(obs ->
                        PrEPScreeningWeightCriterion.LEGACY_FIELD.equals(obs.getFormSubmissionField()));
                if (historyEdit && positiveScreening) {
                    // A shortened correction cannot replace earlier specimen evidence or other hidden answers.
                    cardFields.removeIf(key -> !key.startsWith("prep_hiv_") && !key.startsWith("prep_ctc_")
                            && !"should_initiate".equals(key));
                } else if (historyEdit) {
                    newHistorySpecimen = PrEPCreatinineCapture.prepareHistorySave(savedCard,
                            new JSONObject(card.preparedForm), cardFields, event,
                            PrEPScreeningHivHistory.clinicDay(previous.getDate().getTime()),
                            visitRepository().getReadableDatabase());
                    cardFields.remove(PrEPScreeningWeightCriterion.LEGACY_FIELD);
                    // Native Form clears this control if the specimen question is hidden in History.
                    JSONArray fields = new JSONObject(card.savedForm).getJSONObject(STEP1).getJSONArray(FIELDS);
                    JSONObject returned = org.smartregister.util.JsonFormUtils.getFieldJSONObject(fields, "tested_crcl");
                    if ((returned == null || !returned.optBoolean("is_visible", true))
                            && StringUtils.isBlank(singleAnswer(savedCard, "tested_crcl"))) {
                        cardFields.remove("tested_crcl");
                    }
                } else {
                    cardFields.add(PrEPScreeningWeightCriterion.LEGACY_FIELD);
                }
            }
            if (positiveScreening && !historyEdit) {
                PrEPCreatinineCapture.clearScreeningFields(cardFields);
            } else if (!historyEdit && Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(formName)) {
                JSONObject prepared = new JSONObject(card.preparedForm);
                PrEPScreeningHypertension.discardInactiveTreatment(savedCard, prepared, cardFields);
                JSONObject global = prepared.getJSONObject("global");
                boolean serumScreening = global.optBoolean(PrEPCreatinineCapture.SERUM_SCREENING);
                boolean reusedLow = false;
                if (serumScreening && PrEPScreeningCreatinineResult.isSerum(global.optString("prep_crcl_entry_method"))) {
                    reusedLow = PrEPCreatinineReuse.verifySave(savedCard, prepared, cardFields,
                            visitRepository(), visitId, now.getTime());
                } else {
                    PrEPCreatinineFollowUp.verifySave(savedCard, prepared, visitRepository(), visitId, now.getTime());
                }
                PrEPCreatinineCapture.prepareSave(savedCard, prepared,
                        cardFields, clinicDay, visitRepository().getReadableDatabase());
                if (serumScreening && (reusedLow || PrEPCreatinineCapture.hasCapturedLowSerumClearance(savedCard))) {
                    clearIneligibleInitiationRoute(event, changedFields);
                }
                if (!serumScreening) {
                    PrEPScreeningKidneyTreatment.prepareSave(savedCard, prepared, new JSONObject(card.savedForm),
                            cardFields, visitRepository(), memberObject.getBaseEntityId(), previous, now.getTime());
                } else {
                    cardFields.remove(PrEPScreeningKidneyTreatment.FIELD);
                }
            }
            if (!historyEdit && Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(formName)
                    && "no".equals(singleAnswer(savedCard, "tested_crcl"))) {
                // A late form return can still contain the discarded device-day default.
                cardFields.add("crcl_test_date");
                savedCard.getObs().removeIf(obs -> "crcl_test_date".equals(obs.getFormSubmissionField()));
            }
            if (previous != null && Constants.PrEP_FOLLOWUP_FORMS.OTHER_SERVICES.equals(formName)
                    && (!historyEdit || PrEPOtherServicesActionHelper.hasLegacyPepReferral(event.getObs()))) {
                if (!isExactSavedEvent(previous, event)) {
                    throw new IllegalStateException("The saved PrEP event does not match the selected visit");
                }
                hiddenReferralAnswers = PrEPOtherServicesActionHelper.hiddenReferralAnswers(
                        new JSONObject(card.preparedForm), event.getObs(), savedCard.getObs());
                cardFields.removeAll(hiddenReferralAnswers);
            }
            boolean initiationCard = Constants.PrEP_FOLLOWUP_FORMS.INITIATION.equals(formName);
            boolean servicesCard = Constants.PrEP_FOLLOWUP_FORMS.OTHER_SERVICES.equals(formName);
            if (!historyEdit && (initiationCard || servicesCard) && hivEndsAtScreening(event)) {
                throw new IllegalStateException("This PrEP visit ends at Screening");
            }
            if (initiationCard) {
                // The retired question is kept in the asset for History. Only Visit Type can write pregnancy.
                String legacyPregnancy = PrEPVisitTypePrefill.LEGACY_INITIATION_PREGNANCY;
                cardFields.remove(legacyPregnancy);
                savedCard.getObs().removeIf(obs -> legacyPregnancy.equals(obs.getFormSubmissionField()));
                String cardStatus = singleAnswer(savedCard, "prep_status");
                PrEPInitiationActionHelper.validateNotInitiatedReasons(savedCard, cardStatus);
                boolean initiated = PrEPInitiationDate.isInitiated(savedCard);
                String previousStatus = singleAnswer(event, "prep_status");
                boolean retainDate = initiated && (PrEPInitiationDate.isInitiated(event)
                        || historyEdit && (previousStatus == null || "initiated".equals(previousStatus)));
                if (retainDate) {
                    // Keep the original observation and detail, including absent legacy evidence.
                    cardFields.remove(PrEPInitiationDate.FIELD);
                    if (historyEdit) {
                        // Reopening calculates fresh form metadata and widget bounds. They are not edits.
                        cardFields.removeAll(INITIATION_FORM_METADATA);
                    }
                } else {
                    Event visitEvent = event == null ? savedCard : event;
                    if (visitEvent.getDetails() != null) {
                        visitEvent.getDetails().remove(PrEPInitiationDate.PROOF);
                    }
                    if (!historyEdit && initiated) {
                        PrEPInitiationDate.record(savedCard, visitEvent, clinicDay);
                        cardFields.add(PrEPInitiationDate.FIELD);
                    }
                }
                boolean noSupply = false;
                boolean initiationWindow = false;
                boolean hadInitiationWindow = PrEPOralSupply.usesWindow(event);
                if (!historyEdit) {
                    noSupply = PrEPLenStockOut.prepareSave(savedCard,
                            PrEPLenStockOut.claimsNoSupply(savedCard)
                                    && !initiationRestrictions(previous, retained, now, zone).isEmpty(),
                            cardFields);
                    if (noSupply && PrEPLenStockOut.isRecorded(event)) {
                        // Reopening an unchanged stock-out keeps its provider-selected Other Services date.
                        cardFields.remove(APPOINTMENT);
                    } else if (noSupply || PrEPLenStockOut.claimsNoSupply(event)) {
                        PrEPLenStockOut.clearOutcomeProof(cardFields);
                    }
                    JSONObject prepared = new JSONObject(card.preparedForm);
                    if (PrEPInitiationActionHelper.isOrdinaryInitiationForm(prepared)) {
                        Event target = event == null ? savedCard : event;
                        if (prepared.optBoolean(PrEPInitiationActionHelper.LEN_RESTART)) {
                            if (!"re_start".equals(cardStatus)) {
                                throw new IllegalArgumentException("LEN restart required");
                            }
                            target.addDetails(PrEPInitiationActionHelper.LEN_RESTART, "yes");
                        } else if (target.getDetails() != null) {
                            target.getDetails().remove(PrEPInitiationActionHelper.LEN_RESTART);
                        }
                        PrEPOralDispensing.prepareSave(target, savedCard,
                                new JSONObject(card.savedForm));
                        cardFields.add(PrEPOralDispensing.CONFIRMATION);
                        boolean currentSupply = prepared.getJSONObject("global").optBoolean(PrEPOralSupply.ENABLED);
                        LocalDate actual = PrEPScreeningHivHistory.parseFormDate(singleAnswer(savedCard, PrEPDispensing.DATE));
                        if (currentSupply && actual != null && actual.isAfter(clinicDay)) {
                            throw new DispensingDetailsRequired();
                        }
                        initiationWindow = currentSupply && PrEPOralSupply.schedulesInInitiation(savedCard);
                        PrEPOralSupply.prepareSave(target, savedCard, prepared, clinicDay);
                        cardFields.addAll(PrEPOralSupply.ANSWERS);
                    }
                    PrEPCreatinineReuse.validateReuse(visitRepository(), previous, event, now.getTime());
                    PrEPCreatinineInitiation.apply(savedCard, prepared, visitRepository(),
                            previous, now.getTime(), cardFields);
                }
                validateInitiationRoute(savedCard, previous, retained, now, zone);
                PrEPInitiationActionHelper.validateAllergyAnswers(savedCard, cardStatus,
                        singleAnswer(event, VISIT_TYPE_FIELD));
                if (PrEPDispensing.LEGACY_INJECTABLE.equals(singleAnswer(savedCard, PrEPDispensing.DRUG))) {
                    if (!isExactSavedEvent(previous, event)
                            || !PrEPDispensing.LEGACY_INJECTABLE.equals(singleAnswer(event, PrEPDispensing.DRUG))) {
                        throw new IllegalArgumentException("Legacy injectable is only valid on its original PrEP supply");
                    }
                    // Preserve the original medicine observation and detail on an unrelated edit.
                    cardFields.remove(PrEPDispensing.DRUG);
                }
                if (!historyEdit) {
                    LocalDate openedClinicDay = suppliedAppointmentDay(card.preparedForm);
                    movedAppointment = openedClinicDay != null
                            && (initiationWindow || PrEPSuppliedAppointment.hasValidSupply(savedCard, openedClinicDay));
                    if (movedAppointment && (!clinicDay.equals(openedClinicDay)
                            || !isActiveOrdinaryDraft(previous, now, zone))) {
                        throw new IllegalStateException("The clinic day or selected PrEP supply changed");
                    }
                    if (initiationWindow || hadInitiationWindow) {
                        cardFields.add(APPOINTMENT);
                        if (!initiationWindow) {
                            savedCard.getObs().removeIf(obs -> APPOINTMENT.equals(obs.getFormSubmissionField()));
                        }
                    } else if (movedAppointment) {
                        savedCard.getObs().removeIf(obs -> APPOINTMENT.equals(obs.getFormSubmissionField()));
                        if (recordedAppointment(event) != null || retained.containsKey(APPOINTMENT)) {
                            // A new dispensing answer cannot erase an already recorded follow-up.
                            cardFields.remove(APPOINTMENT);
                        } else {
                            cardFields.add(APPOINTMENT);
                        }
                    } else if ("discontinued_quit".equals(singleAnswer(savedCard, "prep_status"))
                            || (savedSupply != null && isNotInitiated(savedCard))) {
                        cardFields.add(APPOINTMENT);
                        savedCard.getObs().removeIf(obs -> APPOINTMENT.equals(obs.getFormSubmissionField()));
                    }
                }
                if (historyEdit) {
                    cardFields.removeAll(PrEPOralSupply.ANSWERS);
                    cardFields.remove(PrEPDispensing.PILLS);
                    cardFields.remove(PrEPOralDispensing.CONFIRMATION);
                    cardFields.remove(PrEPLenStockOut.STOCK);
                    cardFields.remove(PrEPLenStockOut.NO_SUPPLY);
                }
                if (legacyDispensing) {
                    // A separate History card captures the missing pair on the same supply.
                    cardFields.removeIf(PrEPDispensing::isSupplyField);
                } else if (!noSupply && PrEPDispensing.isDispensing(savedCard)) {
                    if (!movedAppointment && !PrEPDispensing.hasPair(savedCard)) {
                        throw new DispensingDetailsRequired();
                    }
                } else {
                    savedCard.getObs().removeIf(obs -> PrEPDispensing.isSupplyField(obs.getFormSubmissionField()));
                }
            } else if (PrEPDispensing.HISTORY_FORM.equals(formName)) {
                if (!legacyDispensing || !PrEPDispensing.hasPair(savedCard)) {
                    throw new DispensingDetailsRequired();
                }
                cardFields.removeIf(field -> !PrEPDispensing.isSupplyField(field));
            }
            if ((Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(formName) && !condomRule)
                    || (Constants.PrEP_FOLLOWUP_FORMS.OTHER_SERVICES.equals(formName) && condomRule)) {
                // A card outside the saved workflow must not remove or replace its STI answers.
                cardFields.removeIf(PrEPOtherServicesActionHelper::isStiField);
                savedCard.getObs().removeIf(obs -> PrEPOtherServicesActionHelper.isStiField(obs.getFormSubmissionField()));
            }
            if (Constants.PrEP_FOLLOWUP_FORMS.INITIATION.equals(formName) && isNotInitiated(savedCard)
                    && (historyEdit || savedSupply == null)) {
                // Initiation prepares a date for dispensing choices. Its hidden date must not
                // replace or erase the date owned by Other Services for this decision.
                cardFields.remove(APPOINTMENT);
                savedCard.getObs().removeIf(obs -> APPOINTMENT.equals(obs.getFormSubmissionField()));
            }
            if (servicesCard && event != null && event.getDetails() != null
                    && PrEPSavedFollowUp.INITIATION.equals(event.getDetails().get(PrEPSavedFollowUp.APPOINTMENT_OWNER))) {
                cardFields.remove(APPOINTMENT);
                savedCard.getObs().removeIf(obs -> APPOINTMENT.equals(obs.getFormSubmissionField()));
            } else if (servicesCard) {
                if (!historyEdit && savedSupply != null && !clinicDay.equals(suppliedAppointmentDay(card.preparedForm))) {
                    throw new SuppliedAppointmentRequired(savedSupply);
                }
                if (!historyEdit && savedSupply != null && savedSupply.isStockOut()) {
                    PrEPLenStockOut.prepareOtherServicesSave(savedCard, new JSONObject(card.preparedForm),
                            cardFields, savedSupply, clinicDay);
                } else if (savedSupply != null) {
                    if (!savedSupply.allows(savedCard)) {
                        throw new SuppliedAppointmentRequired(savedSupply);
                    }
                } else if (!historyEdit && suppliedAppointmentDay(card.preparedForm) != null) {
                    throw new SuppliedAppointmentRequired();
                } else if (!isNotInitiated(event) && !requiresIneligibleAppointment) {
                    cardFields.remove(APPOINTMENT);
                    savedCard.getObs().removeIf(obs -> APPOINTMENT.equals(obs.getFormSubmissionField()));
                } else if (!isFutureAppointment(savedCard)) {
                    throw new IllegalArgumentException("Other Services requires a future PrEP appointment");
                }
            }
            changedFields.addAll(cardFields);
            if (event == null) {
                event = savedCard;
            } else {
                applyCard(event, savedCard, cardFields);
                if (!historyEdit && Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(formName)
                        && cardFields.contains(PrEPScreeningKidneyTreatment.FIELD)) {
                    PrEPScreeningKidneyTreatment.applyProof(event, savedCard);
                }
            }
            if (Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(formName)) {
                if (!historyEdit) {
                    updateDiabetesTreatmentEvidence(event, diabetesTreatmentHidden);
                    boolean declined = org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningActionHelper
                            .declinedRequiredTest(new JSONObject(card.preparedForm),
                                    singleAnswer(savedCard, PrEPScreeningHivHistory.TESTING));
                    updateHivScreeningOutcome(event, previous, changedFields, clinicDay, declined);
                } else if (positiveScreening && !confirmedHivPositive(MarpPepVisitInteractor.readEvent(previous))
                        && "returning_client".equals(singleAnswer(event, VISIT_TYPE_FIELD))
                        && PrEPDirectHivStop.hasEarlierSupply(visitRepository().getReadableDatabase(), previous)) {
                    correctedStop = true;
                } else if (!hivNoTest(singleAnswer(event, PrEPScreeningHivHistory.TESTING)) && event.getDetails() != null) {
                    event.getDetails().remove(PrEPSavedFollowUp.REQUIRED_TEST_DECLINED);
                }
            }
            if ((initiationCard || servicesCard) && cardFields.contains(APPOINTMENT)) {
                LocalDate savedDate = recordedAppointment(event);
                if (savedDate != null) {
                    String owner = initiationCard ? PrEPSavedFollowUp.INITIATION
                            : savedSupply != null && !savedSupply.isStockOut()
                                ? PrEPSavedFollowUp.LEGACY_SUPPLY : PrEPSavedFollowUp.OTHER_SERVICES;
                    event.addDetails(PrEPSavedFollowUp.APPOINTMENT_OWNER, owner);
                } else if (event.getDetails() != null) {
                    event.getDetails().remove(PrEPSavedFollowUp.APPOINTMENT_OWNER);
                }
            }
        }
        if (event == null || (!historyEdit && action == PrEPVisitWrite.SUBMIT && !hasVisitType(event))) {
            throw new IllegalStateException("Save Visit Type before submitting the PrEP visit");
        }
        if (previous == null) {
            PrEPVisitsUtil.markCondomCompletionRule(event);
        }
        if (submitting) {
            if ("yes".equals(singleAnswer(event, "should_initiate"))
                    && !PrEPScreeningWeightCriterion.passes(singleAnswer(event, PrEPScreeningWeightCriterion.FIELD))) {
                throw new IllegalStateException("Reopen PrEP Screening and save a valid measured weight");
            }
            requireAllowedInitiationRoute(event, submitRestrictions);
            PrEPCreatinineInitiation.validateSubmit(event, visitRepository(), previous, now.getTime());
            SQLiteDatabase db = visitRepository().getReadableDatabase();
            if (!recoveringCollection) {
                PrEPCreatinineCapture.validateSubmitted(db, event, clinicDay);
            }
            PrEPCreatinineCapture.requireReviewedLegacyDisposition(event);
            PrEPCreatinineLoss.validateSubmitted(db, event, clinicDay);
            if (PrEPLenStockOut.claimsNoSupply(event) && savedSupply != null && !savedSupply.hasSavedDate()) {
                throw new SuppliedAppointmentRequired(savedSupply);
            }
            PrEPLenStockOut.requireVerified(event, submitInjectableOnly, clinicDay, retained);
        }
        if (!historyEdit && action == PrEPVisitWrite.SUBMIT && savedSupply != null && !savedSupply.hasSavedDate()) {
            throw new SuppliedAppointmentRequired(savedSupply);
        }
        if (!historyEdit && action == PrEPVisitWrite.SUBMIT && !hivEndsAtScreening(event)
                && requiresIneligibleAppointment
                && !isFutureAppointment(event, recoveringCollection
                        ? PrEPScreeningHivHistory.clinicDay(previous.getDate().getTime()) : LocalDate.now())) {
            throw new IllegalStateException("Save the next PrEP appointment in Other Services before submitting");
        }
        if (correctedStop) {
            clearCurrentInitiation(event, changedFields);
            if (event.getDetails() != null) {
                event.getDetails().remove(PrEPSavedFollowUp.APPOINTMENT_OWNER);
                event.getDetails().remove(PrEPSavedFollowUp.REQUIRED_TEST_DECLINED);
            }
            PrEPDirectHivStop.recordStopAnswers(event);
        }
        if (historyEdit) {
            if (historyLow(previous, event)) {
                requireAllowedInitiationRoute(event,
                        Collections.singleton(PrEPScreeningInjectableRestriction.Reason.LOW_CLEARANCE));
            }
            if (originalAnswers.equals(clinicalAnswers(event))) {
                return null;
            }
            if (legacyDispensing && !PrEPDispensing.hasPair(event)) {
                throw new DispensingDetailsRequired();
            }
            PrEPVisitRevisions.linkReplacement(event, previous.getFormSubmissionId());
        } else if (submitting) {
            PrEPVisitRevisions.restoreReopenedAncestry(visitRepository(), event);
        }
        if (!historyEdit && StringUtils.isNotBlank(linkedDay)) event.addDetails(MarpPrEPLink.DAY, linkedDay);
        event.setFormSubmissionId(KvpJsonFormUtils.generateRandomUUIDString());
        event.setEventId(null);
        String id = previous == null ? KvpJsonFormUtils.generateRandomUUIDString() : previous.getVisitId();
        if (newHistorySpecimen) {
            PrEPCreatinineRegistration.linkHistoryCapture(event, id);
        } else if (!historyEdit && ("yes".equals(singleAnswer(event, PrEPCreatinineCapture.CAPTURE))
                || PrEPCreatinineLoss.hasAction(event))) {
            event.addDetails(PrEPCreatinineRegistration.LINK_VISIT, id);
        }
        Visit replacement = buildVisit(event, id, "");
        if (previous != null) {
            replacement.setCreatedAt(previous.getCreatedAt());
            replacement.setParentVisitID(previous.getParentVisitID());
            replacement.setVisitGroup(previous.getVisitGroup());
            // Keep the existing detail snapshot for hidden answers, including absent detail rows.
            replacement.getVisitDetails().keySet().removeAll(hiddenReferralAnswers);
            // Preserve missing legacy detail evidence instead of synthesizing it on an unrelated save.
            replacement.getVisitDetails().keySet().removeIf(field ->
                    ("diabetes".equals(field) || "blood_pressure".equals(field) || PrEPInitiationDate.FIELD.equals(field))
                            && !changedFields.contains(field) && !retained.containsKey(field));
            retained.forEach((field, values) -> {
                if (!changedFields.contains(field)) {
                    replacement.getVisitDetails().put(field, values);
                }
            });
            if (savedScreening != null) {
                if (!hivEndsAtScreening(event)) {
                    PrEPInitialScreeningReasons.recordDisposition(previous, retained, replacement,
                            preparedScreening, returnedScreening, savedScreening);
                    PrEPScreeningInjectableRestriction.recordFollowUpHivEvidence(
                            replacement, savedScreening, preparedScreening,
                            verifiedDraftServiceDay(previous, now, zone, clinicDay), clinicDay);
                }
            } else if (screeningCorrection) {
                PrEPInitialScreeningReasons.recordCorrectedHistoryDisposition(visitRepository(), previous, replacement, event);
            } else if (historicalHivCorrection) {
                PrEPInitialScreeningReasons.retainIneligibleHistoryDisposition(previous, retained, replacement, event);
            }
        }
        // Keep the explicit UTC offset understood by the prior-supply reader.
        String eventDate = new DateTime(replacement.getDate().getTime(), DateTimeZone.UTC)
                .toString("yyyy-MM-dd'T'HH:mm:ss.SSSZZ");
        replacement.setJson(new JSONObject(replacement.getJson()).put("eventDate", eventDate).toString());
        replacement.setPreProcessedJson(new JSONObject(replacement.getPreProcessedJson())
                .put("eventDate", eventDate).toString());
        if (correctedStop) {
            PrEPDirectHivStop.bindCorrectedStop(visitRepository().getReadableDatabase(), replacement, clinicDay);
        }
        boolean otherServicesSave = cards.containsKey(Constants.PrEP_FOLLOWUP_FORMS.OTHER_SERVICES);
        if (!historyEdit && !confirmStop && (movedAppointment || savedSupply != null && (otherServicesSave || submitting)
                || submitting && PrEPLenStockOut.claimsNoSupply(event))) {
            Map<String, List<VisitDetail>> exactDetails = replacement.getVisitDetails();
            // The only ordinary writes here are Other Services Save and Submit. Screening proof
            // still belongs to the exact persisted draft until the replacement is committed.
            boolean accepted = PrEPLenStockOut.claimsNoSupply(event) && savedScreening == null
                    && (submitting ? submitInjectableOnly : !initiationRestrictions(previous, retained, now, zone).isEmpty());
            PrEPSuppliedAppointment exact = PrEPSuppliedAppointment.evaluateSavedDraft(replacement, exactDetails,
                    memberObject.getBaseEntityId(), id, replacement.getFormSubmissionId(), clinicDay,
                    PrEPLenStockOut.evidence(replacement, event, exactDetails, accepted, clinicDay));
            if (exact == null || movedAppointment && exact.getDecision() == PrEPSuppliedAppointment.Decision.CORRECT_SUPPLY) {
                throw new DispensingDetailsRequired();
            }
            if (movedAppointment) {
                exact.recordElapsedAdmission(replacement, previous, retained);
            }
            exact = exact.requireElapsedAdmission(replacement);
            if ((submitting || otherServicesSave || PrEPOralSupply.usesWindow(event)) && !exact.hasSavedDate()) {
                throw new SuppliedAppointmentRequired(exact);
            }
        }
        if (submitting && (PrEPLenStockOut.claimsNoSupply(event) || PrEPDispensing.isDispensing(event))) {
            PrEPMedicineAdmission.record(replacement, event, clinicDay, submitInjectableOnly);
        } else if (historyEdit) {
            PrEPMedicineAdmission.clearInheritedDecision(replacement);
        }
        return replacement;
    }

    private static void clearIneligibleInitiationRoute(Event event, Set<String> changed) {
        Set<String> cleared = new HashSet<>();
        if (PrEPScreeningInjectableRestriction.hasInvalidLowClearanceRoute(event)) {
            cleared.addAll(Set.of("prep_preferred_type", "prep_preferred_type_other_specification"));
        }
        if (PrEPScreeningInjectableRestriction.hasOralDispensingChoice(event)) {
            cleared.addAll(Set.of(PrEPDispensing.DRUG, PrEPDispensing.PILLS, PrEPDispensing.DATE, PrEPDispensing.DAYS,
                    PrEPOralDispensing.CONFIRMATION));
            cleared.addAll(PrEPOralSupply.ANSWERS);
            if (PrEPOralSupply.usesWindow(event)) {
                cleared.add(APPOINTMENT);
                event.getDetails().remove(PrEPSavedFollowUp.APPOINTMENT_OWNER);
                PrEPOralSupply.clearWindow(event);
            }
            if (event.getDetails() != null) {
                event.getDetails().remove(PrEPSuppliedAppointment.ELAPSED_ADMISSION);
                event.getDetails().remove(PrEPOralDispensing.PILLS_OVERRIDDEN);
            }
        }
        if (!cleared.isEmpty()) {
            event.getObs().removeIf(obs -> cleared.contains(obs.getFormSubmissionField())
                    || cleared.contains(obs.getFieldCode()));
            changed.addAll(cleared);
        }
    }

    private static boolean confirmedHivPositive(Event event) {
        return "tested_received_results".equals(singleAnswer(event, PrEPScreeningHivHistory.TESTING))
                && "positive".equals(singleAnswer(event, PrEPScreeningHivHistory.RESULT));
    }

    private static boolean hivNoTest(String answer) {
        return "not_tested".equals(answer) || "refused_testing".equals(answer) || "refused_results".equals(answer);
    }

    private static boolean declinedRequiredHivTest(Event event) {
        return event != null && event.getDetails() != null
                && "yes".equals(event.getDetails().get(PrEPSavedFollowUp.REQUIRED_TEST_DECLINED))
                && hivNoTest(singleAnswer(event, PrEPScreeningHivHistory.TESTING));
    }

    private static boolean hivEndsAtScreening(Event event) {
        return confirmedHivPositive(event) || declinedRequiredHivTest(event);
    }

    private void updateHivScreeningOutcome(Event event, Visit previous, Set<String> changed,
                                           LocalDate clinicDay, boolean declined) throws JSONException {
        boolean wasFirstPositive = previous != null && confirmedHivPositive(MarpPepVisitInteractor.readEvent(previous))
                && isNotInitiated(event);
        if (wasFirstPositive) {
            event.getObs().removeIf(obs -> PrEPDirectHivStop.STATUS.equals(obs.getFormSubmissionField()));
            changed.add(PrEPDirectHivStop.STATUS);
        }
        if (event.getDetails() != null) {
            event.getDetails().remove(PrEPSavedFollowUp.REQUIRED_TEST_DECLINED);
        }
        if (declined) {
            event.addDetails(PrEPSavedFollowUp.REQUIRED_TEST_DECLINED, "yes");
        }
        boolean positive = confirmedHivPositive(event);
        if (declined || positive) {
            clearCurrentInitiation(event, changed);
            changed.add(APPOINTMENT);
            event.getObs().removeIf(obs -> APPOINTMENT.equals(obs.getFormSubmissionField()));
            if (event.getDetails() != null) {
                event.getDetails().remove(PrEPSavedFollowUp.APPOINTMENT_OWNER);
            }
        }
        if (positive && !PrEPSavedFollowUp.read(visitRepository().getReadableDatabase(), event.getBaseEntityId(),
                clinicDay).previouslyStarted) {
            PrEPDirectHivStop.recordFirstScreeningOutcome(event);
            changed.add(PrEPDirectHivStop.STATUS);
        }
    }

    private void clearCurrentInitiation(Event event, Set<String> changed) throws JSONException {
        JSONObject initiation = FormUtils.getFormUtils().getFormJson(Constants.PrEP_FOLLOWUP_FORMS.INITIATION);
        JSONArray fields = KvpJsonFormUtils.kvpFormFields(initiation);
        Set<String> initiationFields = new HashSet<>();
        for (int index = 0; index < fields.length(); index++) {
            initiationFields.add(fields.getJSONObject(index).getString(KEY));
        }
        initiationFields.add(PrEPCreatinineInitiation.LINK);
        PrEPLenStockOut.clearOutcomeProof(initiationFields);
        event.getObs().removeIf(obs -> initiationFields.contains(obs.getFormSubmissionField())
                || initiationFields.contains(obs.getFieldCode()));
        changed.addAll(initiationFields);
        PrEPOralSupply.clearWindow(event);
        if (event.getDetails() != null) {
            event.getDetails().remove(PrEPInitiationDate.PROOF);
            event.getDetails().remove(PrEPSuppliedAppointment.ELAPSED_ADMISSION);
        }
    }

    private String stopAdmission(Visit visit, Map<String, List<VisitDetail>> details, Date now, TimeZone zone)
            throws JSONException {
        if (!isActiveOrdinaryDraft(visit, now, zone) || !PrEPVisitsUtil.usesCondomCompletion(visit)) {
            return null;
        }
        return PrEPDirectHivStop.admission(visitRepository().getReadableDatabase(), visit, details,
                PrEPScreeningHivHistory.clinicDay(now.getTime()));
    }

    private static LocalDate suppliedAppointmentDay(String form) throws JSONException {
        JSONObject global = new JSONObject(form).optJSONObject("global");
        String formatted = global == null ? null : global.optString(PrEPSuppliedAppointment.CLINIC_DAY, null);
        if (StringUtils.isBlank(formatted)) {
            return null;
        }
        LocalDate date = APPOINTMENT_DATE.parseLocalDate(formatted);
        return formatted.equals(APPOINTMENT_DATE.print(date)) ? date : null;
    }

    private static boolean isNotInitiated(Event event) {
        return "not_initiated".equals(singleAnswer(event, "prep_status"));
    }

    private static boolean isFutureAppointment(Event event) {
        return isFutureAppointment(event, LocalDate.now());
    }

    private static boolean isFutureAppointment(Event event, LocalDate day) {
        LocalDate date = recordedAppointment(event);
        return date != null && date.isAfter(day);
    }

    private static LocalDate recordedAppointment(Event event) {
        String value = singleAnswer(event, APPOINTMENT);
        if (value == null) {
            return null;
        }
        try {
            LocalDate date = APPOINTMENT_DATE.parseLocalDate(value);
            return value.equals(APPOINTMENT_DATE.print(date)) ? date : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void updateDiabetesTreatmentEvidence(Event event, boolean hiddenByHistory) {
        String key = PrEPDiabetesScreening.HIDDEN_TREATMENT_EVIDENCE;
        if (event.getDetails() != null) {
            event.getDetails().remove(key);
        }
        if (hiddenByHistory && event.getObs().stream().noneMatch(obs ->
                PrEPDiabetesScreening.TREATMENT.equalsIgnoreCase(obs.getFormSubmissionField())
                        || PrEPDiabetesScreening.TREATMENT.equalsIgnoreCase(obs.getFieldCode()))) {
            String evidence = PrEPDiabetesScreening.hiddenTreatmentEvidence(
                    singleAnswer(event, PrEPDiabetesScreening.STATUS),
                    singleAnswer(event, PrEPDiabetesScreening.SCREENED_GLUCOSE),
                    singleAnswer(event, PrEPDiabetesScreening.KNOWN_GLUCOSE));
            if (evidence != null) {
                event.addDetails(key, evidence);
            }
        }
    }

    private static String singleAnswer(Event event, String field) {
        String answer = null;
        if (event != null && event.getObs() != null) {
            for (Obs obs : event.getObs()) {
                if (field.equals(obs.getFormSubmissionField())) {
                    List<Object> values = obs.getValues();
                    if (answer != null || values == null || values.size() != 1 || !(values.get(0) instanceof String)) {
                        return null;
                    }
                    answer = (String) values.get(0);
                }
            }
        }
        return answer;
    }

    static void applyCard(Event visit, Event card, Set<String> fields) {
        if (visit.getObs() != null) {
            visit.getObs().removeIf(obs -> fields.contains(obs.getFormSubmissionField()));
        }
        for (Obs obs : card.getObs()) {
            if (fields.contains(obs.getFormSubmissionField())) {
                visit.addObs(obs);
            }
        }
    }

    static List<String> clinicalAnswers(Event event) {
        List<String> answers = new ArrayList<>();
        Gson gson = new Gson();
        if (event.getObs() != null) {
            for (Obs obs : event.getObs()) {
                if (obs == null || !hasAnswer(obs.getValues())) {
                    continue;
                }
                // Native Form regenerates these timestamps whenever the card is saved.
                String field = obs.getFormSubmissionField();
                if ("start".equals(field) || "end".equals(field)) {
                    continue;
                }
                JsonArray answer = new JsonArray();
                answer.add(field);
                answer.add(obs.getFieldCode());
                answer.add(obs.getParentCode());
                answer.add(gson.toJsonTree(obs.getValues()));
                answers.add(answer.toString());
            }
        }
        Collections.sort(answers);
        return answers;
    }

    static boolean hasVisitType(Event event) {
        return event.getObs() != null && event.getObs().stream()
                .anyMatch(obs -> VISIT_TYPE_FIELD.equals(obs.getFormSubmissionField())
                && obs.getValues() != null && obs.getValues().stream()
                        .anyMatch(value -> value != null && StringUtils.isNotBlank(value.toString())));
    }

    private Map<String, List<VisitDetail>> loadDetails(Visit visit) {
        return VisitUtils.getVisitGroups(KvpLibrary.getInstance().visitDetailsRepository().getPrEPVisitDetails(visit.getVisitId()));
    }

    public boolean isInitialScreeningRequired() {
        return initialScreeningRequired;
    }

    private static boolean isInitialFacilityVisit(Event event) {
        return "new_client".equals(singleAnswer(event, VISIT_TYPE_FIELD))
                && "facility".equals(singleAnswer(event, "place"));
    }

    private void rebuildActions(Visit visit, Date now, TimeZone zone)
            throws BaseKvpVisitAction.ValidationException, JSONException {
        details = visit == null ? null : loadDetails(visit);
        Event event = visit == null ? null : new Gson().fromJson(visit.getJson(), Event.class);
        selectedInitiationEvent = isExactSavedEvent(visit, event) ? event : null;
        legacyDispensingHistory = historyEdit && PrEPDispensing.needsHistoryCapture(event);
        legacyInjectable = isExactSavedEvent(visit, event)
                && PrEPDispensing.LEGACY_INJECTABLE.equals(singleAnswer(event, PrEPDispensing.DRUG));
        usesCondomCompletion = visit == null || PrEPVisitsUtil.usesCondomCompletion(visit);
        initialScreeningRequired = !historyEdit && usesCondomCompletion && isInitialFacilityVisit(selectedInitiationEvent)
                && !PrEPInitialScreeningReasons.hasSavedDraftScreening(visit, details);
        acceptedFollowUpScreening = usesCondomCompletion
                && hasAcceptedSavedFollowUpScreening(visit, details, now, zone);
        savedRequiredDecline = !historyEdit && declinedRequiredHivTest(selectedInitiationEvent);
        savedHivPositive = !historyEdit && confirmedHivPositive(selectedInitiationEvent);
        savedInitialDisposition = visit != null && usesCondomCompletion
                ? PrEPInitialScreeningReasons.savedDisposition(visit, details) : null;
        if (savedInitialDisposition != null && visitRepository().getPrEPVisit(
                memberObject.getBaseEntityId(), visit.getVisitId(), visit.getFormSubmissionId()) == null) {
            throw new IllegalStateException("The saved PrEP Screening selection changed");
        }
        ineligibleWithoutSupply = isIneligibleWithoutSupply(visit, details, event, usesCondomCompletion, now, zone);
        suppliedAppointment = suppliedAppointment(visit, details, now, zone);
        actionList.clear();
        rebuilding = true;
        try {
            evaluateVisitType(details);
            if (!historyEdit && stopAdmission(visit, details, now, zone) != null) {
                String title = context.getString(R.string.prep_direct_hiv_stop);
                BaseKvpVisitAction stop = getBuilder(title).withOptional(true)
                        .withFormName(PrEPDirectHivStop.CARD).withJsonPayload("{}").build();
                if (PrEPDirectHivStop.matchesSaved(visit, details, PrEPScreeningHivHistory.clinicDay(now.getTime()))) {
                    stop.setActionStatus(BaseKvpVisitAction.Status.COMPLETED);
                }
                actionList.put(title, stop);
            }
            if (legacyDispensingHistory) {
                evaluateHistoryDispensing();
            }
        } finally {
            rebuilding = false;
        }
        publishActions();
    }

    private void showHivTestNotNeeded(String title, String form) throws BaseKvpVisitAction.ValidationException {
        String reason = context.getString(R.string.prep_hiv_required_not_needed);
        BaseKvpVisitAction action = getBuilder(title).withFormName(form).withJsonPayload("{}")
                .withSubtitle(reason).withDisabledMessage(reason)
                .withValidator(new BaseKvpVisitAction.Validator() {
                    @Override
                    public boolean isValid(String key) {
                        return true;
                    }

                    @Override
                    public boolean isEnabled(String key) {
                        return false;
                    }

                    @Override
                    public void onChanged(String key) {
                        // Skipped forms have no payload.
                    }
                }).build();
        actionList.put(title, action);
    }

    private void publishActions() {
        if (!rebuilding) {
            LinkedHashMap<String, BaseKvpVisitAction> snapshot = new LinkedHashMap<>(actionList);
            appExecutors.mainThread().execute(() -> callBack.preloadActions(snapshot));
        }
    }

    public enum SaveOutcome {
        SAVED, REOPENED_FOR_INITIATION, SCREENING_REQUIRED, INITIATION_REQUIRED, OTHER_SERVICES_REQUIRED, INITIATION_AND_OTHER_SERVICES_REQUIRED,
        DISPENSING_DETAILS_REQUIRED, INJECTABLE_ONLY, HIV_TEST_DATE_FUTURE, FAILED,
        SUPPLY_CORRECTION_REQUIRED, SUPPLY_WINDOW_ELAPSED, STOCK_OUT_REFERRAL_REQUIRED,
        STOCK_OUT_ACTUAL_REFERRAL_REQUIRED, STOCK_OUT_DATE_REQUIRED,
        CREATININE_PENDING_EXISTS, CREATININE_DAY_OCCUPIED, CREATININE_REPLACEMENT_BEFORE_ORIGINAL
    }

    private static final class InjectableOnly extends Exception {
    }

    private static final class DispensingDetailsRequired extends Exception {
    }

    private static final class SuppliedAppointmentRequired extends Exception {
        private final SaveOutcome outcome;

        private SuppliedAppointmentRequired() {
            this(null);
        }

        private SuppliedAppointmentRequired(PrEPSuppliedAppointment appointment) {
            PrEPSuppliedAppointment.Decision decision = appointment == null ? null : appointment.getDecision();
            if (decision == PrEPSuppliedAppointment.Decision.CORRECT_SUPPLY) {
                outcome = SaveOutcome.SUPPLY_CORRECTION_REQUIRED;
            } else if (decision == PrEPSuppliedAppointment.Decision.WINDOW_ENDS_TODAY
                    || decision == PrEPSuppliedAppointment.Decision.UNADMITTED_ELAPSED_WINDOW) {
                outcome = SaveOutcome.SUPPLY_WINDOW_ELAPSED;
            } else if (decision == PrEPSuppliedAppointment.Decision.INCOMPLETE_STOCK_OUT) {
                outcome = SaveOutcome.STOCK_OUT_REFERRAL_REQUIRED;
            } else if (decision == PrEPSuppliedAppointment.Decision.STOCK_OUT_REFERRAL_PENDING) {
                outcome = SaveOutcome.STOCK_OUT_ACTUAL_REFERRAL_REQUIRED;
            } else if (decision == PrEPSuppliedAppointment.Decision.STOCK_OUT) {
                outcome = SaveOutcome.STOCK_OUT_DATE_REQUIRED;
            } else {
                outcome = SaveOutcome.OTHER_SERVICES_REQUIRED;
            }
        }
    }

    public interface SaveResult {
        void complete(SaveOutcome outcome, String visitId, String submissionId);
    }

    private static final class CardSave {
        private final String preparedForm;
        private final String savedForm;
        private final boolean retainStoppingReasons;
        private final boolean legacyStoppingReasons;

        private CardSave(String preparedForm, String savedForm, boolean retainStoppingReasons,
                         boolean legacyStoppingReasons) {
            this.preparedForm = preparedForm;
            this.savedForm = savedForm;
            this.retainStoppingReasons = retainStoppingReasons;
            this.legacyStoppingReasons = legacyStoppingReasons;
        }

        private Set<String> changedFields(Event savedCard) throws Exception {
            Set<String> fields = new HashSet<>();
            JSONArray prepared = KvpJsonFormUtils.kvpFormFields(new JSONObject(preparedForm));
            if (prepared == null) {
                throw new IllegalArgumentException("The prepared PrEP card is missing");
            }
            for (int i = 0; i < prepared.length(); i++) {
                fields.add(prepared.getJSONObject(i).getString(KEY));
            }
            for (Obs obs : savedCard.getObs()) {
                String field = obs.getFormSubmissionField();
                if (!"kvp_visit_date".equals(field)) {
                    fields.add(field);
                }
            }
            if (retainStoppingReasons) {
                fields.remove(STOPPING_REASONS_FIELD);
            }
            return fields;
        }
    }

    private void evaluateVisitType(Map<String, List<VisitDetail>> details) throws BaseKvpVisitAction.ValidationException {
        JSONObject prepVisitType = FormUtils.getFormUtils().getFormJson(Constants.PrEP_FOLLOWUP_FORMS.VISIT_TYPE);

        try {
            JSONObject step = prepVisitType.getJSONObject(STEP1);
            JSONArray fields = step.getJSONArray(FIELDS);
            if (!Constants.FEMALE.equalsIgnoreCase(memberObject.getGender())) {
                for (int i = 0; i < fields.length(); i++) {
                    if (MarpPregnancyStatus.FIELD.equals(fields.getJSONObject(i).optString(KEY))) {
                        fields.remove(i);
                        break;
                    }
                }
            }

            if (linkedDay == null && HfKvpDao.hasPrepFollowup(memberObject.getBaseEntityId())) {
                JSONObject visitType = org.smartregister.util.JsonFormUtils.getFieldJSONObject(fields, "visit_type");
                JSONArray options = visitType.getJSONArray("options");
                List<VisitDetail> retainedType = details == null ? null : details.get(VISIT_TYPE_FIELD);
                String savedType = retainedType == null || retainedType.isEmpty() ? null
                        : retainedType.get(0).getDetails();
                for (int i = options.length() - 1; i >= 0; i--) {
                    String key = options.getJSONObject(i).getString(KEY);
                    if (("new_client".equals(key) || "transfer_in".equals(key)) && !key.equals(savedType)) {
                        options.remove(i);
                    }
                }
            }
        } catch (Exception e) {
            Timber.e(e);
        }

        PrEPVisitTypeActionHelper actionHelper = new PrEPVisitTypeActionHelper();
        BaseKvpVisitAction action = getBuilder(context.getString(R.string.prep_visit_type))
                .withOptional(false)
                .withDetails(details)
                .withJsonPayload(prepVisitType.toString())
                .withHelper(actionHelper)
                .withFormName(Constants.PrEP_FOLLOWUP_FORMS.VISIT_TYPE)
                .build();

        actionList.put(context.getString(R.string.prep_visit_type), action);
    }

    private void evaluatePrEPScreening(Map<String, List<VisitDetail>> details) throws BaseKvpVisitAction.ValidationException {
        PrEPScreeningActionHelper actionHelper = new PrEPScreeningActionHelper(memberObject.getBaseEntityId());
        if (!historyEdit) {
            actionHelper.setFollowUpSelection(visitId, expectedSubmissionId);
        } else if (selectedInitiationEvent != null) {
            // Keep legacy cards on their original questions. Restore each modern section only
            // when the selected submission actually answered its screening question.
            actionHelper.setHistorySelection(visitId, expectedSubmissionId,
                    StringUtils.equalsAny(singleAnswer(selectedInitiationEvent, PrEPScreeningDiabetes.STATUS),
                            "screened", "not_screened", "already_has_diabetes"),
                    StringUtils.equalsAny(singleAnswer(selectedInitiationEvent, "hypertension_screening"),
                            "screened", "not_screened", "already_has_hypertension"),
                    StringUtils.equalsAny(singleAnswer(selectedInitiationEvent, PrEPCreatinineCapture.KNOWN_KIDNEY_DISEASE),
                            "yes", "no"));
        }
        BaseKvpVisitAction action = getBuilder(context.getString(R.string.prep_screening))
                .withOptional(true)
                .withDetails(PrEPScreeningHtsPrefill.withoutUnsetTestDate(details))
                .withHelper(actionHelper)
                .withFormName(Constants.PrEP_FOLLOWUP_FORMS.SCREENING)
                .build();

        actionList.put(context.getString(R.string.prep_screening), action);
    }

    private void evaluatePrEPInitiation(Map<String, List<VisitDetail>> details, String prepVisitType) throws BaseKvpVisitAction.ValidationException {
        JSONObject prepInitiation = FormUtils.getFormUtils().getFormJson(Constants.PrEP_FOLLOWUP_FORMS.INITIATION);
        try {
            // Allergy prefill uses codes and literal text from the same saved event.
            if (details != null && details.keySet().stream().anyMatch(PrEPInitiationActionHelper::isAllergyField)) {
                details = new HashMap<>(details);
                details.keySet().removeIf(PrEPInitiationActionHelper::isAllergyField);
            }
            if (historyEdit) {
                PrEPDispensing.prepareHistoryInitiation(prepInitiation, legacyDispensingHistory);
                PrEPVisitTypePrefill.prepareInitiation(prepInitiation, selectedInitiationEvent);
                String previousStatus = singleAnswer(selectedInitiationEvent, "prep_status");
                String initiatedDay = "";
                if ("initiated".equals(previousStatus)) {
                    Visit selected = visitRepository().getPrEPVisit(memberObject.getBaseEntityId(), visitId,
                            expectedSubmissionId);
                    initiatedDay = PrEPInitiationDate.verifiedDay(selected, selectedInitiationEvent,
                            details.get(PrEPInitiationDate.FIELD));
                } else if (previousStatus != null) {
                    // Preserve the existing date calculation for a deliberate History status change.
                    initiatedDay = PrEPSuppliedAppointment.format(new LocalDate());
                }
                prepInitiation.getJSONObject("global").put(PrEPInitiationDate.FORM_DAY, initiatedDay);
                PrEPCreatinineInitiation.showHistory(prepInitiation, visitRepository().getReadableDatabase(),
                        selectedInitiationEvent, context);
                PrEPLenStockOut.showHistory(prepInitiation, selectedInitiationEvent, context);
            }
            if (legacyInjectable) {
                PrEPDispensing.restoreLegacyMedicine(prepInitiation);
                boolean codedDispensing = PrEPDispensing.isDispensing(selectedInitiationEvent)
                        && selectedInitiationEvent.getObs().stream().anyMatch(obs ->
                        PrEPDispensing.DRUG.equals(obs.getFormSubmissionField())
                                && PrEPDispensing.DRUG.equals(obs.getFieldCode()) && "concept".equals(obs.getFieldType()));
                if (codedDispensing && PrEPDispensing.LEN.equals(PrEPDispensing.clinicalMedicine(
                        singleAnswer(selectedInitiationEvent, PrEPDispensing.DRUG)))) {
                    prepInitiation.getJSONObject("global").put("prep_exact_legacy_len", "yes");
                }
                // Use the exact event's coded answer in the prepared form. KVP population
                // otherwise prefers the detail's human-readable value over its raw code.
                details = new HashMap<>(details);
                details.remove(PrEPDispensing.DRUG);
            }
        } catch (JSONException e) {
            Timber.e(e);
            return;
        }

        PrEPInitiationActionHelper actionHelper = new PrEPInitiationActionHelper(memberObject.getBaseEntityId(),
                prepVisitType, visitId, expectedSubmissionId, openedDay, historyEdit, allergySource(prepVisitType));
        BaseKvpVisitAction action = getBuilder(context.getString(R.string.prep_initiation))
                .withOptional(true)
                .withDetails(details)
                .withHelper(actionHelper)
                .withJsonPayload(prepInitiation.toString())
                .withFormName(Constants.PrEP_FOLLOWUP_FORMS.INITIATION)
                .build();

        actionList.put(context.getString(R.string.prep_initiation), action);
    }

    private Event allergySource(String visitType) {
        if ("new_client".equals(visitType)) {
            return null;
        }
        if (historyEdit || (selectedInitiationEvent != null && selectedInitiationEvent.getObs() != null
                && selectedInitiationEvent.getObs().stream().anyMatch(obs -> obs != null
                        && PrEPInitiationActionHelper.isAllergyField(obs.getFormSubmissionField())))) {
            return selectedInitiationEvent;
        }
        // A fresh card may reuse the prior completed answer. History and a saved current
        // card always use their own event, including an explicit No or an unnamed Other.
        String client = memberObject.getBaseEntityId();
        VisitRepository repository = visitRepository();
        TimeZone zone = TimeZone.getDefault();
        Date latestDate = null;
        Event latestAnswer = null;
        for (Visit prior : repository.getVisits(client, getEncounterType())) {
            Date date = prior.getDate();
            if (StringUtils.isNotBlank(prior.getParentVisitID())
                    || StringUtils.isAnyBlank(prior.getVisitId(), prior.getFormSubmissionId())
                    || Objects.equals(visitId, prior.getVisitId()) || date == null
                    || (latestDate != null && date.before(latestDate))
                    || deviceDay(date, zone).compareTo(openedDay) >= 0) {
                continue;
            }
            Event previous = MarpPepVisitInteractor.readEvent(prior);
            if (isExactSavedEvent(prior, previous) && PrEPInitiationActionHelper.allergyAnswer(previous) != null
                    && isCompletedAllergySource(repository, prior, zone)) {
                latestDate = date;
                latestAnswer = previous;
            }
        }
        return latestAnswer;
    }

    private static boolean isCompletedAllergySource(VisitRepository repository, Visit prior, TimeZone zone) {
        if (prior.getProcessed()) {
            return true;
        }
        PrEPVisitDay day = repository.getPrEPVisitDay(prior.getBaseEntityId(), prior.getDate(), zone);
        return (day.getStatus() == PrEPVisitStatus.SUBMITTED || day.getStatus() == PrEPVisitStatus.RETAINED_PROCESSED)
                && prior.getVisitId().equals(day.getVisitId())
                && prior.getFormSubmissionId().equals(day.getFormSubmissionId());
    }

    private void evaluateHistoryDispensing() throws JSONException, BaseKvpVisitAction.ValidationException {
        JSONObject initiation = FormUtils.getFormUtils().getFormJson(Constants.PrEP_FOLLOWUP_FORMS.INITIATION);
        String title = context.getString(R.string.prep_dispensing_details);
        JSONObject translated = new JSONObject(NativeFormLangUtils.getTranslatedString(initiation.toString(), context));
        BaseKvpVisitAction action = getBuilder(title)
                .withOptional(true)
                .withDetails(details)
                .withJsonPayload(PrEPDispensing.historyForm(translated, title).toString())
                .withFormName(PrEPDispensing.HISTORY_FORM)
                .build();
        actionList.put(title, action);
    }

    private void evaluateOtherServices(Map<String, List<VisitDetail>> details) throws BaseKvpVisitAction.ValidationException {

        PrEPOtherServicesActionHelper actionHelper =
                new PrEPOtherServicesActionHelper(usesCondomCompletion, ineligibleWithoutSupply, suppliedAppointment);
        BaseKvpVisitAction action = getBuilder(context.getString(R.string.other_services))
                .withOptional(true)
                .withDetails(details)
                .withHelper(actionHelper)
                .withFormName(Constants.PrEP_FOLLOWUP_FORMS.OTHER_SERVICES)
                .build();

        actionList.put(context.getString(R.string.other_services), action);
    }

    @Override
    protected String getEncounterType() {
        return Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
    }

    @Override
    protected String getTableName() {
        return Constants.TABLES.PrEP_FOLLOWUP;
    }

    private class PrEPVisitTypeActionHelper extends org.smartregister.chw.hf.actionhelper.prep.PrEPVisitTypeActionHelper {
        @Override
        public String postProcess(String s) {
            if (StringUtils.isNotBlank(visit_type)) {
                clientVisitType = visit_type;
                actionList.remove(context.getString(R.string.prep_screening));
                actionList.remove(context.getString(R.string.prep_initiation));
                actionList.remove(context.getString(R.string.other_services));
                try {
                    evaluatePrEPScreening(details);
                   //evaluatePrEPInitiation(details, visit_type);
                } catch (BaseKvpVisitAction.ValidationException e) {
                   Timber.e(e);
                }
            } else {
                actionList.remove(context.getString(R.string.prep_screening));
                actionList.remove(context.getString(R.string.prep_initiation));
                actionList.remove(context.getString(R.string.other_services));
            }
            publishActions();
            return super.postProcess(s);
        }

    }

    private class PrEPScreeningActionHelper extends org.smartregister.chw.hf.actionhelper.prep.PrEPScreeningActionHelper {
        private Disposition disposition;
        private Boolean followUpEligible;

        public PrEPScreeningActionHelper(String baseEntityId) {
            super(baseEntityId, !historyEdit, usesCondomCompletion);
        }

        @Override
        public void onPayloadReceived(String jsonPayload) {
            super.onPayloadReceived(jsonPayload);
            // History edits still use their existing in-memory payload handling until an exact reload.
            disposition = rebuilding ? savedInitialDisposition : null;
            followUpEligible = rebuilding && !historyEdit && usesCondomCompletion
                    && PrEPScreeningInjectableRestriction.isFollowUpType(clientVisitType)
                    ? acceptedFollowUpScreening : null;
        }

        @Override
        public BaseKvpVisitAction.Status evaluateStatusOnPayload() {
            if (rebuilding && savedHivPositive) {
                return BaseKvpVisitAction.Status.COMPLETED;
            }
            if (Boolean.FALSE.equals(followUpEligible) && StringUtils.isNotBlank(should_initiate)) {
                return BaseKvpVisitAction.Status.PARTIALLY_COMPLETED;
            }
            if (Boolean.TRUE.equals(followUpEligible)) {
                return BaseKvpVisitAction.Status.COMPLETED;
            }
            if (disposition == null) {
                return super.evaluateStatusOnPayload();
            }
            return disposition == Disposition.ELIGIBLE
                    ? BaseKvpVisitAction.Status.COMPLETED : BaseKvpVisitAction.Status.PARTIALLY_COMPLETED;
        }

        private void hideInapplicableFollowUpActions(String initiation) {
            String services = context.getString(R.string.other_services);
            actionList.remove(initiation);
            actionList.remove(services);
            if (savedRequiredDecline) {
                try {
                    showHivTestNotNeeded(initiation, Constants.PrEP_FOLLOWUP_FORMS.INITIATION);
                    showHivTestNotNeeded(services, Constants.PrEP_FOLLOWUP_FORMS.OTHER_SERVICES);
                } catch (BaseKvpVisitAction.ValidationException e) {
                    Timber.e(e);
                }
            }
        }

        @Override
        public String postProcess(String s) {
            String initiation = context.getString(R.string.prep_initiation);
            if (rebuilding && (savedRequiredDecline || savedHivPositive)) {
                hideInapplicableFollowUpActions(initiation);
                return super.postProcess(s);
            }
            boolean meetsExistingEligibility = "yes".equalsIgnoreCase(should_initiate);
            boolean canInitiate = disposition != null ? disposition == Disposition.ELIGIBLE
                    : followUpEligible != null ? followUpEligible : meetsExistingEligibility && hivAllowsInitiation();
            if (!canInitiate) {
                actionList.remove(initiation);
            }
            if (disposition != null || meetsExistingEligibility) {
                try {
                    if (canInitiate && !actionList.containsKey(initiation)) {
                        evaluatePrEPInitiation(details, clientVisitType);
                    }
                    evaluateOtherServices(details);
                } catch (BaseKvpVisitAction.ValidationException e) {
                    e.printStackTrace();
                }
            } else {
                actionList.remove(context.getString(R.string.other_services));
            }
            publishActions();
            return super.postProcess(s);
        }
    }
}
