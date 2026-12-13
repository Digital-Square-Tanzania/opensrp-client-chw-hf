package org.smartregister.chw.hf.sync;

import static org.smartregister.chw.anc.util.Constants.EVENT_TYPE.DELETE_EVENT;
import static org.smartregister.chw.core.utils.CoreConstants.EventType.ANC_FOLLOWUP_CLIENT_REGISTRATION;
import static org.smartregister.chw.core.utils.CoreConstants.EventType.ANC_PARTNER_TESTING;
import static org.smartregister.chw.core.utils.CoreConstants.EventType.ANC_PREGNANCY_CONFIRMATION;
import static org.smartregister.chw.hf.interactor.FpRegistrationDetailsInteractor.FP_REGISTRATION_EVENT;
import static org.smartregister.chw.hf.utils.Constants.Events.ANC_FIRST_FACILITY_VISIT;
import static org.smartregister.chw.hf.utils.Constants.Events.ANC_RECURRING_FACILITY_VISIT;
import static org.smartregister.chw.hf.utils.Constants.Events.HEI_FOLLOWUP;
import static org.smartregister.chw.hf.utils.Constants.Events.HEI_NEGATIVE_INFANT;
import static org.smartregister.chw.hf.utils.Constants.Events.HEI_POSITIVE_INFANT;
import static org.smartregister.chw.hf.utils.Constants.Events.LD_ACTIVE_MANAGEMENT_OF_3RD_STAGE_OF_LABOUR;
import static org.smartregister.chw.hf.utils.Constants.Events.LD_GENERAL_EXAMINATION;
import static org.smartregister.chw.hf.utils.Constants.Events.LD_PARTOGRAPHY;
import static org.smartregister.chw.hf.utils.Constants.Events.LD_POST_DELIVERY_MOTHER_MANAGEMENT;
import static org.smartregister.chw.hf.utils.Constants.Events.LD_REGISTRATION;
import static org.smartregister.chw.hf.utils.Constants.Events.PNC_CHILD_FOLLOWUP;
import static org.smartregister.chw.hf.utils.Constants.Events.PNC_VISIT;
import static org.smartregister.chw.hf.utils.Constants.FormConstants.FormSubmissionFields.CTC_NUMBER;
import static org.smartregister.chw.hf.utils.Constants.FormConstants.FormSubmissionFields.HIV_TEST_RESULT;
import static org.smartregister.chw.hf.utils.Constants.FormConstants.FormSubmissionFields.HIV_TEST_RESULT_DATE;
import static org.smartregister.chw.hf.utils.Constants.FormConstants.FormSubmissionFields.TYPE_OF_HIV_TEST;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_REGISTRATION;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_CLIENT_NOT_ELIGIBLE;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
import static org.smartregister.chw.kvp.util.Constants.TABLES.PREP_HEPATITIS_AND_CRCL_TEST_RESULTS;
import static org.smartregister.chw.kvp.util.Constants.TABLES.PrEP_REGISTER;
import static org.smartregister.chw.kvp.util.PrEPVisitsUtil.TEST_RESULTS_EVENT;

import android.content.ContentValues;
import android.content.Context;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.smartregister.chw.anc.util.NCUtils;
import org.smartregister.chw.core.dao.EventDao;
import org.smartregister.chw.core.sync.CoreClientProcessor;
import org.smartregister.chw.fp.util.FamilyPlanningConstants;
import org.smartregister.chw.hf.dao.FamilyDao;
import org.smartregister.chw.hf.dao.HeiDao;
import org.smartregister.chw.hf.dao.HfKvpDao;
import org.smartregister.chw.hf.dao.HfPmtctDao;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.hf.domain.hps_reports.HpsAnnualCensusRegister;
import org.smartregister.chw.hf.repository.HpsAnnualCensorReportsRepository;
import org.smartregister.chw.hf.sync.utils.MarpBiomedicalVisitRevisions;
import org.smartregister.chw.hf.sync.utils.MarpOtherServicesHistory;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineCollectionDay;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineLoss;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineMutation;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineProfileStore;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineRegistration;
import org.smartregister.chw.hf.sync.utils.PrEPProcessingReceipt;
import org.smartregister.chw.hf.sync.utils.PrEPVisitRevisions;
import org.smartregister.chw.hf.utils.MarpEnrollmentDate;
import org.smartregister.chw.hf.BuildConfig;
import org.smartregister.chw.hf.HealthFacilityApplication;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.util.MarpVisitProcessing;
import org.smartregister.chw.pmtct.util.Constants;
import org.smartregister.domain.Client;
import org.smartregister.domain.Event;
import org.smartregister.domain.Obs;
import org.smartregister.domain.db.EventClient;
import org.smartregister.domain.jsonmapping.ClientClassification;
import org.smartregister.domain.jsonmapping.Table;
import org.smartregister.sync.ClientProcessorForJava;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import timber.log.Timber;

public class HfClientProcessor extends CoreClientProcessor {

    private final ThreadLocal<Event> untrackedCreatinineProjection = new ThreadLocal<>();

    private HfClientProcessor(Context context) {
        super(context);
    }

    public static ClientProcessorForJava getInstance(Context context) {
        if (instance == null) {
            instance = new HfClientProcessor(context);
        }
        return instance;
    }

    @Override
    public boolean processHfReportEvents() {
        return true;
    }

    @Override
    public boolean saveReportDateSent() {
        return false;
    }

    @Override
    public Boolean processEvent(Event event, Client client, ClientClassification classification) throws Exception {
        if (KVP_REGISTRATION.equals(event.getEventType()) && event.getEventDate() != null
                && StringUtils.isBlank(HfKvpDao.getStoredEnrollmentDate(event.getBaseEntityId()))) {
            event.addDetails(MarpEnrollmentDate.EVENT_DETAIL, registrationDate(event));
        }
        return super.processEvent(event, client, classification);
    }

    private String registrationDate(Event event) {
        if (event.getObs() != null) {
            for (Obs obs : event.getObs()) {
                if (MarpEnrollmentDate.ENROLLMENT_DATE.equals(obs.getFieldCode())) {
                    String storedDate = String.valueOf(obs.getValue());
                    if (MarpEnrollmentDate.isValid(storedDate)) {
                        return storedDate;
                    }
                }
            }
        }
        if ("nacp".equals(BuildConfig.FLAVOR) && event.getDetails() != null) {
            String clinicDay = event.getDetails().get(MarpEnrollmentDate.REGISTRATION_CLINIC_DAY);
            if (MarpEnrollmentDate.isCalendarDate(clinicDay)) {
                return clinicDay;
            }
        }
        return MarpEnrollmentDate.fromTimestamp(event.getEventDate().getMillis());
    }

    @Override
    public synchronized void processClient(List<EventClient> eventClients) throws Exception {
        super.processClient(eventClients);
        if (!PrEPProcessingReceipt.isProcessingCollection()) {
            replayRetainedCreatinineMutations();
            replayDeferredCreatinineCollections();
        }
    }

    private void replayDeferredCreatinineCollections() throws Exception {
        if (!HealthFacilityApplication.getApplicationFlavor().hasKvpPrEP()) {
            return;
        }
        SQLiteDatabase db = KvpLibrary.getInstance().visitRepository().getReadableDatabase();
        List<String> deferred = PrEPCreatinineRegistration.deferredCollections(db);
        if (!deferred.isEmpty()) {
            super.processClient(org.smartregister.chw.kvp.util.NCUtil.getSyncHelper().getEvents(deferred));
            replayRetainedCreatinineMutations();
        }
    }

    public void retryMarpProjection(Visit card) throws Exception {
        // Reuse per-event Facility dispatch and Core's receipt without running batch recovery.
        MarpVisitProcessing.retryFailedProjection(card, primary -> {
            Event event = primary.getEvent();
            long serverVersion = event.getServerVersion();
            // A retained primary can have been synced already. This local attempt must not move the sync cursor.
            event.setServerVersion(0);
            try {
                super.processClient(Collections.singletonList(primary));
            } finally {
                event.setServerVersion(serverVersion);
            }
        });
    }

    public synchronized void replayRetainedCreatinineMutations() {
        if (!HealthFacilityApplication.getApplicationFlavor().hasKvpPrEP()) {
            return;
        }
        try {
            SQLiteDatabase db = KvpLibrary.getInstance().visitRepository().getWritableDatabase();
            // An older app may already have consumed these server versions. Recovery must not move the sync watermark.
            PrEPCreatinineMutation.recoverRetained(db, this::decodeCreatinineEvent, event ->
                    org.smartregister.CoreLibrary.getInstance().context().getEventClientRepository()
                            .markEventAsProcessed(event.getFormSubmissionId()));
        } catch (RuntimeException unavailable) {
            Timber.d("Retained creatinine mutations unavailable (%s)", unavailable.getClass().getSimpleName());
        }
    }

    private Event decodeCreatinineEvent(org.json.JSONObject json) {
        return org.smartregister.chw.kvp.util.NCUtil.getSyncHelper().convert(json, Event.class);
    }

    @Override
    protected void processEvents(ClientClassification clientClassification, Table vaccineTable, Table serviceTable, EventClient eventClient, Event event, String eventType) throws Exception {
        if (PrEPCreatinineMutation.EVENT_TYPE.equals(eventType)) {
            if (HealthFacilityApplication.getApplicationFlavor().hasKvpPrEP()) {
                SQLiteDatabase db = KvpLibrary.getInstance().visitRepository().getWritableDatabase();
                try {
                    PrEPCreatinineMutation.process(db, event, this::decodeCreatinineEvent, () -> completeProcessing(event));
                } catch (Exception deferred) {
                    // The exact mutation remains retryable. Let later events, including its predecessor, be ingested.
                    Timber.w("Creatinine mutation was deferred (%s)", deferred.getClass().getSimpleName());
                }
            }
            return;
        }
        boolean prepTestResult = TEST_RESULTS_EVENT.equals(eventType)
                || PrepTestResults.EVENT_TYPE.equals(eventType) && PrEPCreatinineRegistration.isCreatinine(event);
        if (HealthFacilityApplication.getApplicationFlavor().hasKvpPrEP()
                && (PrEP_FOLLOWUP_VISIT.equals(eventType) || prepTestResult
                || PrEP_CLIENT_NOT_ELIGIBLE.equals(eventType))) {
            if (prepTestResult && (PrEPCreatinineProfileStore.marked(event)
                    || PrEPCreatinineRegistration.targetsPending(event)
                    || PrEPCreatinineMutation.detail(event, PrEPCreatinineLoss.ROUTE) != null
                    || PrEPCreatinineMutation.detail(event, PrEPCreatinineMutation.TARGET) != null)) {
                throw new IllegalStateException("The creatinine mutation requires its versioned route");
            }
            SQLiteDatabase db = KvpLibrary.getInstance().visitRepository().getWritableDatabase();
            if (PrEPProcessingReceipt.process(db, event,
                    () -> projectTrackedPrEPEvent(db, eventClient, clientClassification),
                    () -> completeProcessing(event))) {
                return;
            }
            if (prepTestResult) {
                try {
                    if (projectUntrackedCreatinine(db, eventClient, clientClassification)) {
                        return;
                    }
                } catch (PrEPCreatinineCollectionDay refusal) {
                    if (refusal.reason != PrEPCreatinineCollectionDay.Reason.PENDING_EXISTS) {
                        throw refusal;
                    }
                    PrEPCreatinineRegistration.deferCollection(db, event);
                    return;
                }
            }
        }
        if (PrEP_FOLLOWUP_VISIT.equals(eventType)) {
            projectPrEPVisit(KvpLibrary.getInstance().visitRepository().getWritableDatabase(),
                    eventClient, clientClassification);
            FamilyDao.fixClientsWithNullDob();
            return;
        }
        if (org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT.equals(eventType)) {
            projectBiomedicalVisit(eventClient, clientClassification);
            FamilyDao.fixClientsWithNullDob();
            return;
        }
        if (org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT.equals(eventType)
                && HealthFacilityApplication.getApplicationFlavor().hasKvpPrEP()
                && projectOtherServicesHistory(eventClient, clientClassification)) {
            FamilyDao.fixClientsWithNullDob();
            return;
        }
        super.processEvents(clientClassification, vaccineTable, serviceTable, eventClient, event, eventType);

        switch (eventType) {
            case org.smartregister.chw.hf.utils.Constants.Events.SEND_MONTHLY_MTUHA_BOOK_3_TO_DHIS2:
            case org.smartregister.chw.hf.utils.Constants.Events.SEND_ANNUAL_REPORTS_TO_DHIS2:
                try {
                    new org.smartregister.chw.hf.repository.Dhis2ReportHistoryRepository().saveFromEvent(event);
                } catch (Exception e) {
                    Timber.e(e, "Failed to persist DHIS2 history from event");
                }
                break;
            case ANC_PREGNANCY_CONFIRMATION:
            case ANC_FOLLOWUP_CLIENT_REGISTRATION:
            case ANC_FIRST_FACILITY_VISIT:
            case ANC_RECURRING_FACILITY_VISIT:
            case PNC_VISIT:
            case PNC_CHILD_FOLLOWUP:
            case LD_PARTOGRAPHY:
            case LD_REGISTRATION:
            case LD_ACTIVE_MANAGEMENT_OF_3RD_STAGE_OF_LABOUR:
            case LD_GENERAL_EXAMINATION:
            case LD_POST_DELIVERY_MOTHER_MANAGEMENT:
            case ANC_PARTNER_TESTING:
            case org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT:
            case org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_STRUCTURAL_SERVICE_VISIT:
            case org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT:
            case org.smartregister.chw.vmmc.util.Constants.EVENT_TYPE.VMMC_SERVICES:
            case org.smartregister.chw.vmmc.util.Constants.EVENT_TYPE.VMMC_PROCEDURE:
            case org.smartregister.chw.vmmc.util.Constants.EVENT_TYPE.VMMC_DISCHARGE:
            case org.smartregister.chw.vmmc.util.Constants.EVENT_TYPE.VMMC_FOLLOW_UP_VISIT:
            case org.smartregister.chw.vmmc.util.Constants.EVENT_TYPE.VMMC_NOTIFIABLE_EVENTS:
            case org.smartregister.chw.cecap.util.Constants.EVENT_TYPE.CECAP_FOLLOW_UP_VISIT:
            case Constants.EVENT_TYPE.PMTCT_FOLLOWUP:
            case FamilyPlanningConstants.EVENT_TYPE.FP_POINT_OF_SERVICE_DELIVERY:
            case FamilyPlanningConstants.EVENT_TYPE.FP_COUNSELING:
            case FamilyPlanningConstants.EVENT_TYPE.FP_PROVIDE_METHOD:
            case FamilyPlanningConstants.EVENT_TYPE.FP_OTHER_SERVICES:
            case org.smartregister.chw.sbc.util.Constants.EVENT_TYPE.SBC_FOLLOW_UP_VISIT:
            case FP_REGISTRATION_EVENT:
            case FamilyPlanningConstants.EVENT_TYPE.FP_ECP_PROVISION:
            case FamilyPlanningConstants.EVENT_TYPE.FP_ECP_SCREENING:
                if (eventClient.getEvent() == null) {
                    return;
                }
                processVisitEvent(eventClient);
                processEvent(eventClient.getEvent(), eventClient.getClient(), clientClassification);
                break;
            case HEI_FOLLOWUP:
            case HEI_POSITIVE_INFANT:
            case HEI_NEGATIVE_INFANT:
                processVisitEvent(eventClient);
                processEvent(eventClient.getEvent(), eventClient.getClient(), clientClassification);
                processHeiFollowupCEvent(eventClient.getEvent());
                break;

            case org.smartregister.chw.ld.util.Constants.EVENT_TYPE.VOID_EVENT:
            case DELETE_EVENT:
                processDeleteEvent(eventClient.getEvent());

             case org.smartregister.chw.hps.util.Constants.EVENT_TYPE.HPS_ANNUAL_CENSUS:
                processHpsAnnualCensusRegisterEvent(eventClient.getEvent());
                break;
            default:
                break;
        }

        //Used to fix instances where clients were registered without a DOB on past app version leading to app crushes
        FamilyDao.fixClientsWithNullDob();
    }
    private void projectPrEPVisit(SQLiteDatabase db, EventClient eventClient, ClientClassification classification)
            throws Exception {
        Event event = eventClient.getEvent();
        PrEPVisitRevisions.project(db, eventClient,
                () -> processEvent(event, eventClient.getClient(), classification), () -> completeProcessing(event));
    }

    private final ThreadLocal<Event> biomedicalProjection = new ThreadLocal<>();
    private final ThreadLocal<Event> otherServicesHistoryProjection = new ThreadLocal<>();

    private boolean projectOtherServicesHistory(EventClient eventClient, ClientClassification classification) throws Exception {
        Event event = eventClient.getEvent();
        SQLiteDatabase db = KvpLibrary.getInstance().visitRepository().getWritableDatabase();
        boolean tracked;
        otherServicesHistoryProjection.set(event);
        try {
            tracked = MarpOtherServicesHistory.projectIfTracked(db, eventClient,
                    () -> processEvent(event, eventClient.getClient(), classification));
        } finally {
            otherServicesHistoryProjection.remove();
        }
        if (tracked) {
            completeProcessing(event);
        }
        return tracked;
    }

    private void projectBiomedicalVisit(EventClient eventClient, ClientClassification classification) throws Exception {
        Event event = eventClient.getEvent();
        SQLiteDatabase db = KvpLibrary.getInstance().visitRepository().getWritableDatabase();
        biomedicalProjection.set(event);
        try {
            MarpBiomedicalVisitRevisions.project(db, eventClient,
                    () -> processEvent(event, eventClient.getClient(), classification));
        } finally {
            biomedicalProjection.remove();
        }
        // Client-core normally acknowledges before classification and can advance the server
        // watermark. Acknowledge here only after the projection transaction has committed.
        completeProcessing(event);
    }

    @Override
    public void completeProcessing(Event event) {
        if (event != biomedicalProjection.get() && event != otherServicesHistoryProjection.get()
                && event != untrackedCreatinineProjection.get()) {
            super.completeProcessing(event);
        }
    }

    private final ThreadLocal<PrEPProjection> trackedPrEPProjection = new ThreadLocal<>();

    private boolean projectUntrackedCreatinine(SQLiteDatabase db, EventClient eventClient,
                                                 ClientClassification classification) throws Exception {
        Event event = eventClient.getEvent();
        boolean screening = PrEPCreatinineRegistration.isLinked(event);
        if (!screening && !PrEPCreatinineRegistration.isCreatinine(event)) {
            return false;
        }
        boolean deferred;
        db.beginTransactionNonExclusive();
        untrackedCreatinineProjection.set(event);
        try {
            if (screening) {
                boolean resultOnly = PrEPCreatinineRegistration.applyDownloaded(db, event, null);
                if (!resultOnly && !PrEPProcessingReceipt.hasProjection(db, event, PREP_HEPATITIS_AND_CRCL_TEST_RESULTS)) {
                    if (!Boolean.TRUE.equals(processEvent(event, eventClient.getClient(), classification))
                            || !PrEPProcessingReceipt.hasProjection(db, event, PREP_HEPATITIS_AND_CRCL_TEST_RESULTS)) {
                        throw new IllegalStateException("The downloaded creatinine projection did not commit");
                    }
                }
            } else if (PrEPCreatinineRegistration.shouldProjectLegacy(db, event)
                    && (!Boolean.TRUE.equals(processEvent(event, eventClient.getClient(), classification))
                        || !PrEPProcessingReceipt.hasProjection(db, event, PREP_HEPATITIS_AND_CRCL_TEST_RESULTS))) {
                throw new IllegalStateException("The legacy creatinine projection did not commit");
            }
            deferred = PrEPCreatinineRegistration.clearDeferredCollection(db, event);
            if (deferred) {
                // A later server version can already have been processed while this collection was held.
                org.smartregister.CoreLibrary.getInstance().context().getEventClientRepository()
                        .markEventAsProcessed(event.getFormSubmissionId());
            }
            db.setTransactionSuccessful();
        } finally {
            untrackedCreatinineProjection.remove();
            db.endTransaction();
        }
        if (!deferred) {
            completeProcessing(event);
        }
        return true;
    }

    private void projectTrackedPrEPEvent(SQLiteDatabase db, EventClient eventClient,
                                         ClientClassification classification) throws Exception {
        Event event = eventClient.getEvent();
        boolean primary = PrEP_FOLLOWUP_VISIT.equals(event.getEventType());
        boolean closure = PrEP_CLIENT_NOT_ELIGIBLE.equals(event.getEventType());
        String table = primary ? "ec_prep_followup" : closure ? PrEP_REGISTER : PREP_HEPATITIS_AND_CRCL_TEST_RESULTS;
        PrEPProjection projection = new PrEPProjection(db, event, table, closure);
        trackedPrEPProjection.set(projection);
        try {
            if (primary) {
                projectPrEPVisit(db, eventClient, classification);
            } else {
                if (!closure && PrEPCreatinineRegistration.apply(db, event)) {
                    completeProcessing(event);
                    return;
                }
                if (!closure && !PrEPCreatinineRegistration.isLinked(event)
                        && PrEPCreatinineRegistration.isCreatinine(event)
                        && !PrEPCreatinineRegistration.shouldProjectLegacy(db, event)) {
                    completeProcessing(event);
                    return;
                }
                if (!Boolean.TRUE.equals(processEvent(event, eventClient.getClient(), classification))) {
                    throw new IllegalStateException("Could not classify the tracked PrEP event");
                }
            }
            if (!projection.applied || !PrEPProcessingReceipt.hasProjection(db, event, table)) {
                throw new IllegalStateException("Could not apply the tracked PrEP event");
            }
            FamilyDao.fixClientsWithNullDob();
        } finally {
            trackedPrEPProjection.remove();
        }
    }

    @Override
    public Boolean processCaseModel(Event event, Client client, List<String> tables) {
        Boolean success = super.processCaseModel(event, client, tables);
        PrEPProjection projection = trackedPrEPProjection.get();
        if (projection != null && !projection.closure && projection.event == event
                && Boolean.TRUE.equals(success) && tables.contains(projection.table)) {
            projection.applied = true;
        }
        return success;
    }

    @Override
    public Boolean closeCase(Client client, List<String> tables) {
        Boolean success = super.closeCase(client, tables);
        PrEPProjection projection = trackedPrEPProjection.get();
        if (projection != null && projection.closure && Boolean.TRUE.equals(success)
                && projection.event.getBaseEntityId().equals(client.getBaseEntityId())
                && tables.contains(projection.table)) {
            projection.applied = true;
        }
        return success;
    }

    @Override
    public Long executeInsertStatement(ContentValues values, String table) {
        Long inserted = super.executeInsertStatement(values, table);
        PrEPProjection projection = trackedPrEPProjection.get();
        if (projection != null && !projection.closure && projection.table.equals(table)
                && (inserted == null || inserted == -1L)) {
            throw new IllegalStateException("Could not write the tracked PrEP projection");
        }
        return inserted;
    }

    @Override
    public void closeCase(String table, String clientId) {
        PrEPProjection projection = trackedPrEPProjection.get();
        if (projection == null || !projection.closure || !projection.table.equals(table)
                || !projection.event.getBaseEntityId().equals(clientId)) {
            super.closeCase(table, clientId);
            return;
        }
        // The default repository swallows write errors. Require an actual update for this closure.
        ContentValues closed = new ContentValues();
        closed.put("is_closed", 1);
        if (projection.database.update(table, closed, "base_entity_id = ?", new String[]{clientId}) != 1) {
            throw new IllegalStateException("Could not apply the tracked PrEP closure");
        }
    }

    private static final class PrEPProjection {
        final SQLiteDatabase database;
        final Event event;
        final String table;
        final boolean closure;
        boolean applied;

        PrEPProjection(SQLiteDatabase database, Event event, String table, boolean closure) {
            this.database = database;
            this.event = event;
            this.table = table;
            this.closure = closure;
        }
    }

    private void processHpsAnnualCensusRegisterEvent(Event event) {
        try {
            List<Obs> censusObs = event.getObs();

            HpsAnnualCensusRegister dto = new HpsAnnualCensusRegister();
            dto.setBaseEntityId(event.getBaseEntityId());
            dto.setProviderId(event.getProviderId());
            dto.setLastInteractedWith(event.getVersion());

            // Identify special typed columns
            java.util.Set<String> realColumns = new java.util.HashSet<>(java.util.Arrays.asList(
                    "amount_of_solid_waste_generated_annually_tons",
                    "amount_of_solid_waste_disposed_at_a_designated_site_annually_tons"
            ));
            java.util.Set<String> textColumns = new java.util.HashSet<>(java.util.Arrays.asList(
                    "select_age_group",
                    "select_centers_category",
                    "types_of_pesticides_used_ponds",
                    "types_of_pesticides_used_cans",
                    "types_of_pesticides_used_drums",
                    "types_of_pesticides_used_barrels",
                    "types_of_pesticides_used_coconut_shells",
                    "amount_of_pesticide_used_ponds",
                    "amount_of_pesticide_used_cans",
                    "amount_of_pesticide_used_drums",
                    "amount_of_pesticide_used_barrels",
                    "amount_of_pesticide_used_coconut_shells"
            ));

            if (censusObs != null && !censusObs.isEmpty()) {
                for (Obs obs : censusObs) {
                    String field = obs.getFormSubmissionField();
                    Object rawVal = obs.getValue();
                    String stringVal = rawVal != null ? String.valueOf(rawVal) : null;

                    if ("year".equals(field)) {
                        try {
                            if (stringVal != null && stringVal.trim().length() > 0) {
                                dto.setYear(Integer.valueOf(stringVal.trim()));
                            }
                        } catch (Exception ignore) { /* leave null if not parsable */ }
                        continue;
                    }

                    if ("select_age_group".equals(field)) {
                        // Multi-select may be in values list
                        String val = (obs.getValues() != null && !obs.getValues().isEmpty()) ? obs.getValues().toString() : stringVal;
                        dto.setSelectAgeGroup(val);
                        dto.putString(field, val);
                        continue;
                    }

                    if (textColumns.contains(field)) {
                        String val = (obs.getValues() != null && !obs.getValues().isEmpty()) ? obs.getValues().toString() : stringVal;
                        dto.putString(field, val);
                        continue;
                    }

                    if (realColumns.contains(field)) {
                        try {
                            if (stringVal != null && stringVal.trim().length() > 0) {
                                dto.putReal(field, Double.valueOf(stringVal.trim()));
                            }
                        } catch (NumberFormatException e) {
                            // If value is not a valid double, skip it
                        }
                        continue;
                    }

                    // Default: attempt to store as integer
                    try {
                        if (stringVal != null && stringVal.trim().length() > 0) {
                            dto.putInteger(field, Integer.valueOf(stringVal.trim()));
                        }
                    } catch (NumberFormatException e) {
                        // if not an integer, fallback to string to avoid data loss
                        dto.putString(field, stringVal);
                    }
                }
            }

            // Save or update (upsert) using (year, provider_id) composite key
            if (dto.getYear() == null || dto.getProviderId() == null || dto.getProviderId().trim().isEmpty()) {
                Timber.w("Skipping HPS annual census save: missing year/provider_id (year=%s, provider_id=%s)",
                        String.valueOf(dto.getYear()), dto.getProviderId());
                return;
            }
            new HpsAnnualCensorReportsRepository().save(dto);
        } catch (Exception e) {
            Timber.e(e, "Error processing HPS Annual Census register event");
        }
    }

    private void processVisitEvent(EventClient eventClient) {
        try {
            NCUtils.processHomeVisit(eventClient); // save locally
        } catch (Exception e) {
            String formID = (eventClient != null && eventClient.getEvent() != null) ? eventClient.getEvent().getFormSubmissionId() : "no form id";
            Timber.e("Form id " + formID + ". " + e.toString());
        }
    }

    @Override
    protected String getHumanReadableConceptResponse(String value, Object object) {
        try {
            if (StringUtils.isBlank(value) || (object != null && !(object instanceof Obs))) {
                return value;
            }
            // Skip human readable values and just get values which would aid in translations
            final String VALUES = "values";
            List values = new ArrayList();

            Object valueObject = getValue(object, VALUES);
            if (valueObject instanceof List) {
                values = (List) valueObject;
            }
            if (object == null || values.isEmpty()) {
                return value;
            }

            return values.size() == 1 ? values.get(0).toString() : values.toString();

        } catch (Exception e) {
            Timber.e(e);
        }
        return value;
    }

    private void processHeiFollowupCEvent(Event event) {
        List<Obs> heiFollowupObs = event.getObs();
        String typeOfHivTest = null;
        String hivTestResult = null;
        String hivTestResultDate = null;
        String ctcNumber = null;
        if (heiFollowupObs.size() > 0) {
            for (Obs obs : heiFollowupObs) {
                if (TYPE_OF_HIV_TEST.equals(obs.getFormSubmissionField())) {
                    typeOfHivTest = (String) obs.getValue();
                } else if (HIV_TEST_RESULT.equals(obs.getFormSubmissionField())) {
                    hivTestResult = (String) obs.getValue();
                } else if (HIV_TEST_RESULT_DATE.equals(obs.getFormSubmissionField())) {
                    hivTestResultDate = (String) obs.getValue();
                } else if (CTC_NUMBER.equals(obs.getFormSubmissionField())) {
                    ctcNumber = (String) obs.getValue();
                }
            }

            if (typeOfHivTest != null && typeOfHivTest.equals("Antibody Test"))
                HeiDao.saveAntiBodyTestResults(event.getBaseEntityId(), event.getFormSubmissionId(), hivTestResult, hivTestResultDate, ctcNumber);
        }
    }

    @Override
    public void processDeleteEvent(Event event) {
        try {
            List<String> pmtctFollowupTables = Arrays.asList("ec_ld_partograph", "ec_pmtct_followup", "ec_pmtct_hvl_results", "ec_pmtct_cd4_results", "ec_hei_followup", "ec_hei_hiv_results", "ec_anc_followup", "ec_pnc_followup", "ec_prep_followup", "ec_cecap_test_results", "ec_kvp_hepatitis_test_results");
            if (event.getDetails().containsKey(org.smartregister.chw.anc.util.Constants.JSON_FORM_EXTRA.DELETE_FORM_SUBMISSION_ID)) {
                // delete from vaccine table
                EventDao.deleteVaccineByFormSubmissionId(event.getDetails().get(org.smartregister.chw.anc.util.Constants.JSON_FORM_EXTRA.DELETE_FORM_SUBMISSION_ID));
                // delete from visit table
                EventDao.deleteVisitByFormSubmissionId(event.getDetails().get(org.smartregister.chw.anc.util.Constants.JSON_FORM_EXTRA.DELETE_FORM_SUBMISSION_ID));
                // delete from recurring service table
                EventDao.deleteServiceByFormSubmissionId(event.getDetails().get(org.smartregister.chw.anc.util.Constants.JSON_FORM_EXTRA.DELETE_FORM_SUBMISSION_ID));

                //delete from all PMTCT Case Based Management tables that use formSubmissionIds as primaryKeys
                for (String tableName : pmtctFollowupTables) {
                    try {
                        HfPmtctDao.deleteEntryFromTableByFormSubmissionId(tableName, event.getDetails().get(org.smartregister.chw.anc.util.Constants.JSON_FORM_EXTRA.DELETE_FORM_SUBMISSION_ID));
                    } catch (Exception e) {
                        Timber.e(e);
                    }
                }
            } else {
                super.processDeleteEvent(event);
                //delete from all PMTCT Case Based Management tables that use formSubmissionIds as primaryKeys
                for (String tableName : pmtctFollowupTables) {
                    try {
                        HfPmtctDao.deleteEntryFromTableByFormSubmissionId(tableName, event.getFormSubmissionId());
                    } catch (Exception e) {
                        Timber.e(e);
                    }
                }
            }

            Timber.d("Ending processDeleteEvent: %s", event.getEventId());
        } catch (Exception e) {
            Timber.e(e);
        }
    }
}
