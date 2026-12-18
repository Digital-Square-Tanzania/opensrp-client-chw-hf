package org.smartregister.chw.hf.actionhelper.prep;

import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPExternalHistory;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import android.content.Context;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTimeUtils;
import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.core.utils.CoreJsonFormUtils;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInitialScreeningReasons;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningDiabetes;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.dao.PrEPSavedFollowUp;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHypertension;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningPriorSupply;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningWeightCriterion;
import org.smartregister.chw.hf.dao.HfKvpDao;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.NCUtil;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;

import timber.log.Timber;

public class PrEPScreeningActionHelper implements BaseKvpVisitAction.KvpVisitActionHelper {

    protected String should_initiate;
    private boolean positiveScreening;
    private boolean firstHivTestRequired = true;
    private boolean hivAllowsInitiation;
    private String jsonPayload;
    private Map<String, List<VisitDetail>> details;
    private final String baseEntityId;
    private final boolean allowMarpPrefill;
    private final boolean usesCondomCompletion;
    private boolean ordinaryScreening;
    private boolean savedDiabetesScreening;
    private boolean savedHypertensionScreening;
    private boolean savedKnownKidneyDisease;
    private String selectedVisitId;
    private String selectedSubmissionId;

    public PrEPScreeningActionHelper(String baseEntityId) {
        this(baseEntityId, false);
    }

    public PrEPScreeningActionHelper(String baseEntityId, boolean allowMarpPrefill) {
        this(baseEntityId, allowMarpPrefill, false);
    }

    protected PrEPScreeningActionHelper(String baseEntityId, boolean allowMarpPrefill, boolean usesCondomCompletion) {
        this.baseEntityId = baseEntityId;
        this.allowMarpPrefill = allowMarpPrefill;
        this.usesCondomCompletion = usesCondomCompletion;
    }

    public void setFollowUpSelection(String visitId, String submissionId) {
        this.ordinaryScreening = true;
        this.selectedVisitId = visitId;
        this.selectedSubmissionId = submissionId;
    }

    public void setHistorySelection(String visitId, String submissionId,
                                    boolean savedDiabetesScreening, boolean savedHypertensionScreening,
                                    boolean savedKnownKidneyDisease) {
        this.selectedVisitId = visitId;
        this.selectedSubmissionId = submissionId;
        this.savedDiabetesScreening = savedDiabetesScreening;
        this.savedHypertensionScreening = savedHypertensionScreening;
        this.savedKnownKidneyDisease = savedKnownKidneyDisease;
    }

    @Override
    public void onJsonFormLoaded(String jsonPayload, Context context, Map<String, List<VisitDetail>> map) {
        this.jsonPayload = jsonPayload;
        this.details = map;
    }

    @Override
    public String getPreProcessed() {
        try {
            JSONObject jsonObject = new JSONObject(jsonPayload);
            if (!usesCondomCompletion) {
                PrEPOtherServicesActionHelper.removeStiFields(jsonObject);
            }
            JSONObject global = jsonObject.getJSONObject("global");

            boolean firstTestConfirmedRequired = setHivScreeningFacts(global);
            applyFollowUpHivRequirement(jsonObject);
            PrEPInitialScreeningReasons.prepare(jsonObject, baseEntityId, details,
                    allowMarpPrefill && usesCondomCompletion && firstTestConfirmedRequired,
                    selectedVisitId, selectedSubmissionId);
            if ("PrEP Screening".equals(jsonObject.optString("encounter_type"))
                    && Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(jsonObject.optString("properties_file_name"))) {
                boolean editDiabetes = ordinaryScreening || savedDiabetesScreening;
                boolean editHypertension = ordinaryScreening || savedHypertensionScreening;
                VisitRepository visits = editDiabetes || editHypertension
                        ? KvpLibrary.getInstance().visitRepository() : null;
                long now = DateTimeUtils.currentTimeMillis();
                PrEPScreeningDiabetes.prepare(jsonObject, details, editDiabetes, visits,
                        baseEntityId, selectedVisitId, selectedSubmissionId, now);
                PrEPScreeningHypertension.prepare(jsonObject, details, editHypertension, visits,
                        baseEntityId, selectedVisitId, selectedSubmissionId, now);
                PrEPScreeningCreatinineResult.prepare(jsonObject, ordinaryScreening, savedKnownKidneyDisease);
            }

            Date hbvTestDate = HfKvpDao.getHbvTestDate(baseEntityId);
            if (hbvTestDate != null) {
                Date threeMonthsAgo = new Date(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(180));
                global.put("should_record_hbv_tests", hbvTestDate.before(threeMonthsAgo));
            } else {
                global.put("should_record_hbv_tests", true);
            }

            Date hcvTestDate = HfKvpDao.getHcvTestDate(baseEntityId);
            if (hcvTestDate != null) {
                Date threeMonthsAgo = new Date(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(180));
                global.put("should_record_hcv_tests", hcvTestDate.before(threeMonthsAgo));
            } else {
                global.put("should_record_hcv_tests", true);
            }

            Date crclTestDate = HfKvpDao.getCrclTestDate(baseEntityId);
            if (crclTestDate != null) {
                Date threeMonthsAgo = new Date(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(180));
                global.put("should_record_crcl_tests", crclTestDate.before(threeMonthsAgo));
            } else {
                global.put("should_record_crcl_tests", true);
            }

            String crclResults = HfKvpDao.getCrclResults(baseEntityId);
            global.put("record_rcl_tests_results", crclResults != null && crclResults.equalsIgnoreCase("no_results"));

            if (crclTestDate != null && crclResults != null && crclResults.equalsIgnoreCase("less_than_60")) {
                Date fourDaysAgo = new Date(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(14));
                global.put("should_record_crcl_tests", crclTestDate.before(fourDaysAgo));
            }


            PrEPOtherServicesActionHelper.markStiFieldsPrepared(
                    jsonObject, Constants.PrEP_FOLLOWUP_FORMS.SCREENING, usesCondomCompletion);
            return jsonObject.toString();
        } catch (Exception e) {
            Timber.e(e);
        }


        return null;
    }

    private void applyFollowUpHivRequirement(JSONObject form) throws JSONException {
        if (selectedVisitId == null || selectedSubmissionId == null || details == null
                || !"PrEP Screening".equals(form.optString("encounter_type"))
                || !Constants.PrEP_FOLLOWUP_FORMS.SCREENING.equals(form.optString("properties_file_name"))) {
            return;
        }
        List<VisitDetail> types = details.get(PrEPScreeningPriorSupply.VISIT_TYPE);
        if (types == null || types.size() != 1) {
            return;
        }
        PrEPExternalHistory external = PrEPExternalHistory.fromDetails(details);
        VisitDetail type = types.get(0);
        if (type == null || !PrEPScreeningPriorSupply.VISIT_TYPE.equals(type.getVisitKey())
                || (external == null && !PrEPScreeningPriorSupply.FOLLOW_UP.equals(type.getDetails()))
                || !selectedVisitId.equals(type.getVisitId())
                || (type.getBaseEntityId() != null && !baseEntityId.equals(type.getBaseEntityId()))) {
            return;
        }

        Date now = new Date(DateTimeUtils.currentTimeMillis());
        TimeZone zone = TimeZone.getDefault();
        LocalDate today = PrEPScreeningHivHistory.clinicDay(now.getTime());
        LocalDate requiredFrom;
        try {
            VisitRepository visits = KvpLibrary.getInstance().visitRepository();
            if (visits.getPrEPDraft(baseEntityId, selectedVisitId, selectedSubmissionId, now, zone) == null) {
                return;
            }
            PrEPSavedFollowUp.Snapshot saved = PrEPSavedFollowUp.read(visits.getReadableDatabase(), baseEntityId, today);
            boolean restart = PrEPScreeningPriorSupply.read(visits.getReadableDatabase(), baseEntityId,
                    selectedVisitId, selectedSubmissionId, now.getTime(), DateTimeZone.forID("Africa/Dar_es_Salaam"))
                    .requiresLenRestart(today);
            if (external != null) restart |= external.restartOnly(today);
            requiredFrom = restart ? today : nextHivTestDay(external == null ? saved.firstStartDay : external.start,
                    saved.latestTestDay);
        } catch (RuntimeException e) {
            Timber.w("Could not verify previous PrEP HIV testing (%s)", e.getClass().getSimpleName());
            return;
        }

        boolean required = requiredFrom == null || !today.isBefore(requiredFrom);
        firstHivTestRequired = false;
        form.getJSONObject("global").put("prep_hiv_first_test_required", false);
        form.getJSONObject("global").put("prep_hiv_follow_up_timing", required ? "required" : "optional");
        if (!required) {
            PrEPScreeningHivHistory.limitToCompletedTests(form);
        }
    }

    static LocalDate nextHivTestDay(LocalDate started, LocalDate lastTest) {
        if (started != null && (lastTest == null || !lastTest.isAfter(started))) {
            return started.plusDays(28);
        }
        return lastTest == null ? null : lastTest.plusDays(90);
    }

    public static boolean declinedRequiredTest(JSONObject prepared, String testing) {
        JSONObject global = prepared.optJSONObject("global");
        return global != null && global.optBoolean("prep_part18_ordinary_screening")
                && (global.optBoolean("prep_hiv_first_test_required")
                        || "required".equals(global.optString("prep_hiv_follow_up_timing")))
                && ("not_tested".equals(testing) || "refused_testing".equals(testing)
                        || "refused_results".equals(testing));
    }

    private boolean setHivScreeningFacts(JSONObject global) throws JSONException {
        String selectedVisitId = null;
        String savedDate = "";
        if (details != null) {
            for (List<VisitDetail> values : details.values()) {
                for (VisitDetail detail : values) {
                    // Part 3 loads these details by the already validated visit ID. Its combined
                    // observation conversion leaves the detail's own client ID unset.
                    if (detail.getBaseEntityId() == null || baseEntityId.equals(detail.getBaseEntityId())) {
                        selectedVisitId = detail.getVisitId();
                        if (PrEPScreeningHivHistory.TEST_DATE.equals(detail.getVisitKey())
                                && !isUnsetHivTestDate(detail)) {
                            String formDate = NCUtil.getFormattedDate(
                                    NCUtil.getSaveDateFormat(), NCUtil.getSourceDateFormat(), detail.getDetails());
                            LocalDate date = PrEPScreeningHivHistory.parseFormDate(formDate);
                            if (date != null) {
                                savedDate = date.toString("dd-MM-yyyy");
                            }
                        }
                    }
                }
            }
        }
        global.put("prep_hiv_existing_test_date", savedDate);
        boolean testHistoryRead = false;
        try {
            LocalDate lastTest = PrEPScreeningHivHistory.latestTest(
                    KvpLibrary.getInstance().visitRepository().getReadableDatabase(),
                    baseEntityId, selectedVisitId, new LocalDate(DateTimeZone.forTimeZone(TimeZone.getDefault())));
            firstHivTestRequired = lastTest == null;
            testHistoryRead = true;
        } catch (RuntimeException e) {
            Timber.e(e);
            firstHivTestRequired = true;
        }
        global.put("prep_hiv_first_test_required", firstHivTestRequired);
        return testHistoryRead && firstHivTestRequired;
    }

    private static boolean isUnsetHivTestDate(VisitDetail detail) {
        if ("0".equals(detail.getDetails())) {
            return true;
        }
        String rawObservation = detail.getJsonDetails();
        if (StringUtils.isBlank(rawObservation)) {
            return false;
        }
        // KVP date normalization turns the hidden form's no-date value into the epoch.
        // The original observation identifies that sentinel without discarding a stored date.
        try {
            JSONArray values = new JSONObject(rawObservation).optJSONArray("values");
            return values != null && values.length() == 1 && "0".equals(values.optString(0));
        } catch (JSONException e) {
            return false;
        }
    }

    @Override
    public void onPayloadReceived(String jsonPayload) {
        positiveScreening = false;
        should_initiate = "";
        hivAllowsInitiation = false;
        try {
            JSONObject jsonObject = new JSONObject(jsonPayload);
            positiveScreening = "tested_received_results".equals(CoreJsonFormUtils.getValue(jsonObject, PrEPScreeningHivHistory.TESTING))
                    && "positive".equals(CoreJsonFormUtils.getValue(jsonObject, PrEPScreeningHivHistory.RESULT));
            should_initiate = CoreJsonFormUtils.getValue(jsonObject, "should_initiate");
            if (ordinaryScreening && "yes".equals(should_initiate)
                    && !PrEPScreeningWeightCriterion.passes(
                            CoreJsonFormUtils.getValue(jsonObject, PrEPScreeningWeightCriterion.FIELD))) {
                positiveScreening = false;
        should_initiate = "";
            }
            hivAllowsInitiation = hivAllowsInitiation(
                    CoreJsonFormUtils.getValue(jsonObject, PrEPScreeningHivHistory.TESTING),
                    CoreJsonFormUtils.getValue(jsonObject, PrEPScreeningHivHistory.RESULT),
                    firstHivTestRequired);
        } catch (JSONException e) {
            Timber.e(e);
        }
    }

    public static boolean hivAllowsInitiation(String testing, String result, boolean testRequired) {
        if (StringUtils.isBlank(testing)) {
            return true; // Retained Screening assessments predate the required question.
        }
        if ("tested_received_results".equals(testing)) {
            return "negative".equals(result);
        }
        return !testRequired && ("refused_testing".equals(testing)
                || "refused_results".equals(testing) || "not_tested".equals(testing));
    }

    protected boolean hivAllowsInitiation() {
        return hivAllowsInitiation;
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
        if (positiveScreening) {
            return BaseKvpVisitAction.Status.COMPLETED;
        }
        if (StringUtils.isBlank(should_initiate)) {
            return BaseKvpVisitAction.Status.PENDING;
        } else if (should_initiate.equalsIgnoreCase("no") || !hivAllowsInitiation()) {
            return BaseKvpVisitAction.Status.PARTIALLY_COMPLETED;
        } else {
            return BaseKvpVisitAction.Status.COMPLETED;
        }
    }

    @Override
    public void onPayloadReceived(BaseKvpVisitAction baseKvpVisitAction) {
        //overridden
    }
}
