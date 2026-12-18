package org.smartregister.chw.hf.activity;

import org.smartregister.chw.hf.interactor.MarpPrEPLink;
import static org.smartregister.chw.hf.actionhelper.kvp.KvpClientStatusActionHelper.OTHER_CATEGORY;
import static org.smartregister.chw.hf.utils.Constants.JsonForm.HIV_REGISTRATION;
import static org.smartregister.util.Utils.getName;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;
import com.vijay.jsonwizard.utils.FormUtils;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONException;
import org.smartregister.chw.core.activity.CoreKvpProfileActivity;
import org.smartregister.chw.core.utils.CoreConstants;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.dao.HfKvpDao;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.hf.listener.KvpServiceActionHandler;
import org.smartregister.chw.hf.utils.AllClientsUtils;
import org.smartregister.chw.hf.utils.MarpPrepRegistrationEntry;
import org.smartregister.chw.hf.utils.MarpPrepRegistrationReadback;
import org.smartregister.chw.hf.utils.MarpVisitStatus;
import org.smartregister.chw.hivst.dao.HivstDao;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.dao.KvpDao;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.DBConstants;
import org.smartregister.chw.kvp.util.KvpVisitsUtil;
import org.smartregister.commonregistry.CommonPersonObject;
import org.smartregister.commonregistry.CommonPersonObjectClient;
import org.smartregister.commonregistry.CommonRepository;
import org.smartregister.family.util.Utils;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import timber.log.Timber;

public class KvpProfileActivity extends CoreKvpProfileActivity {

    private static final String EXTRA_OPENED_FROM_ENROLLMENT = "opened_from_marp_enrollment";
    private TextView enrollmentDateView;
    private TextView prepServiceLink;
    private TextView prepRegisteredBadge;
    private final BroadcastReceiver deviceDateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            setupViews();
        }
    };

    public static void startProfile(Activity activity, String baseEntityId) {
        activity.startActivity(profileIntent(activity, baseEntityId));
    }

    static void startProfileFromEnrollment(Activity activity, String baseEntityId) {
        Intent intent = profileIntent(activity, baseEntityId);
        intent.putExtra(EXTRA_OPENED_FROM_ENROLLMENT, true);
        activity.startActivity(intent);
    }

    private static Intent profileIntent(Activity activity, String baseEntityId) {
        Intent intent = new Intent(activity, KvpProfileActivity.class);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID, baseEntityId);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.PROFILE_TYPE, Constants.PROFILE_TYPES.KVP_PROFILE);
        return intent;
    }

    @Override
    protected void onCreation() {
        super.onCreation();
        if (getIntent().getBooleanExtra(EXTRA_OPENED_FROM_ENROLLMENT, false)) {
            getIntent().removeExtra(EXTRA_OPENED_FROM_ENROLLMENT);
            Snackbar message = Snackbar.make(findViewById(android.R.id.content),
                    R.string.marp_enrollment_already_enrolled, Snackbar.LENGTH_LONG);
            TextView text = message.getView().findViewById(com.google.android.material.R.id.snackbar_text);
            text.setMaxLines(Integer.MAX_VALUE);
            message.show();
        }
    }

    @Override
    protected void setupViews() {
        super.setupViews();
        if (HfKvpDao.wereSelfTestingKitsDistributed(memberObject.getBaseEntityId())) {
            if (HivstDao.isRegisteredForHivst(memberObject.getBaseEntityId())) {
                boolean shouldIssueHivSelfTestingKits = false;
                String lastSelfTestingFollowupDateString = HivstDao.clientLastFollowup(memberObject.getBaseEntityId());
                if (lastSelfTestingFollowupDateString == null) {
                    shouldIssueHivSelfTestingKits = true;
                } else {
                    try {
                        Date lastSelfTestingFollowupDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).parse(lastSelfTestingFollowupDateString);
                        Visit lastVisit = getVisit(org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT);
                        if (truncateTimeFromDate(lastSelfTestingFollowupDate).before(truncateTimeFromDate(lastVisit.getDate())) && lastVisit.getProcessed()) {
                            shouldIssueHivSelfTestingKits = true;
                        }
                    } catch (Exception e) {
                        Timber.e(e);
                    }
                }

                if (shouldIssueHivSelfTestingKits) {
                    textViewRecordKvp.setVisibility(View.GONE);
                    visitDone.setVisibility(View.VISIBLE);
                    textViewVisitDoneEdit.setText(R.string.issue_selft_testing_kits);
                    textViewVisitDone.setText(getContext().getString(R.string.pending_hivst_followup));
                    textViewVisitDone.setVisibility(View.VISIBLE);
                    textViewVisitDoneEdit.setOnClickListener(view -> HivstProfileActivity.startProfile(KvpProfileActivity.this, memberObject.getBaseEntityId(), true));
                    imageViewCross.setImageResource(org.smartregister.chw.core.R.drawable.activityrow_notvisited);
                } else {
                    textViewRecordKvp.setVisibility(View.VISIBLE);
                    visitDone.setVisibility(View.GONE);
                    textViewVisitDone.setVisibility(View.GONE);
                    if (isVisitOnProgress(profileType)) {
                        textViewRecordKvp.setVisibility(View.GONE);
                        visitInProgress.setVisibility(View.VISIBLE);
                    }
                }
            } else {
                textViewRecordKvp.setVisibility(View.GONE);
                visitDone.setVisibility(View.VISIBLE);
                textViewVisitDoneEdit.setText(R.string.register_client);
                textViewVisitDone.setText(getContext().getString(R.string.pending_hivst_registration));
                textViewVisitDone.setVisibility(View.VISIBLE);
                textViewVisitDoneEdit.setOnClickListener(v -> startHivstRegistration());
                imageViewCross.setImageResource(org.smartregister.chw.core.R.drawable.activityrow_notvisited);
            }
        }
        refreshMedicalHistory(true);
    }

    @Override
    protected boolean isVisitOnProgress(String profileType) {
        VisitRepository repository = KvpLibrary.getInstance().visitRepository();
        String baseEntityId = memberObject.getBaseEntityId();
        return MarpVisitStatus.read(repository, baseEntityId, Calendar.getInstance())
                .isInProgress(repository, baseEntityId);
    }

    private Date truncateTimeFromDate(Date date) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(date);
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTime();
    }

    @Override
    public void openFollowupVisit() {
        String baseEntityId = memberObject.getBaseEntityId();
        VisitRepository repository = KvpLibrary.getInstance().visitRepository();
        if (!MarpVisitStatus.read(repository, baseEntityId, Calendar.getInstance()).isCompleteToday()) {
            KvpServiceActivity.startMe(this, baseEntityId);
        }
    }

    @Override
    protected void setupKvpProfile() {
        if (!Constants.PROFILE_TYPES.KVP_PROFILE.equalsIgnoreCase(profileType)) {
            super.setupKvpProfile();
            return;
        }
        try {
            KvpVisitsUtil.processVisits();
        } catch (Exception exception) {
            Timber.e(exception);
        }
        MarpPrepRegistrationEntry entry = readPrEPRegistration();
        renderPrEPRegistration(entry);
        if (entry == MarpPrepRegistrationEntry.REGISTERED) renderServiceLink();
    }

    private void renderServiceLink() {
        String client = memberObject.getBaseEntityId();
        MarpPrEPLink link = MarpPrEPLink.read(KvpLibrary.getInstance().visitRepository(), client);
        boolean open = link.state == MarpPrEPLink.State.OPEN;
        if (link.state != MarpPrEPLink.State.LOCKED) {
            prepServiceLink.setVisibility(View.VISIBLE);
            prepServiceLink.setText((open ? getString(R.string.go_to_prep_services) + "\n" : "")
                    + link.message(this, true));
            prepServiceLink.setOnClickListener(open
                    ? view -> PrEPProfileActivity.startLinkedProfile(this, client, link.day.toString()) : null);
            prepServiceLink.setClickable(open);
            prepServiceLink.setTextColor(open ? 0xff00669b : 0xff414141);
        }
    }

    MarpPrepRegistrationEntry readPrEPRegistration() {
        return MarpPrepRegistrationReadback.read(KvpLibrary.getInstance().visitRepository(),
                memberObject.getBaseEntityId(), memberObject.getAge(), Calendar.getInstance());
    }

    void renderPrEPRegistration(MarpPrepRegistrationEntry entry) {
        boolean canRegister = entry.canRegister();
        pendingPrEPRegistration.setVisibility(canRegister ? View.VISIBLE : View.GONE);
        textview_register.setVisibility(canRegister ? View.VISIBLE : View.GONE);
        if (canRegister) {
            TextView label = pendingPrEPRegistration.findViewById(org.smartregister.chw.kvp.R.id.textview_pending_registration);
            label.setText(entry == MarpPrepRegistrationEntry.PENDING
                    ? R.string.marp_prep_registration_pending : R.string.marp_prep_registration_declined);
        }

        boolean registered = entry == MarpPrepRegistrationEntry.REGISTERED;
        if (registered && prepRegisteredBadge == null) {
            ViewGroup header = findViewById(org.smartregister.chw.kvp.R.id.profile_name_layout);
            prepRegisteredBadge = (TextView) getLayoutInflater().inflate(R.layout.marp_profile_prep_registered, header, false);
            header.addView(prepRegisteredBadge);
            prepServiceLink = new TextView(this);
            prepServiceLink.setGravity(android.view.Gravity.CENTER);
            prepServiceLink.setPadding(8, 12, 8, 12);
            header.addView(prepServiceLink);
        }
        if (prepRegisteredBadge != null) {
            prepRegisteredBadge.setVisibility(registered ? View.VISIBLE : View.GONE);
            prepRegisteredBadge.setOnClickListener(registered
                    ? view -> PrEPProfileActivity.startProfile(this, memberObject.getBaseEntityId()) : null);
            prepRegisteredBadge.setClickable(registered);
            prepServiceLink.setVisibility(View.GONE);
            prepRegisteredBadge.setFocusable(registered);
        }
    }

    @Override
    protected void startPrEPRegistration() {
        if (Constants.PROFILE_TYPES.KVP_PROFILE.equalsIgnoreCase(profileType)) {
            MarpPrepRegistrationEntry entry = readPrEPRegistration();
            renderPrEPRegistration(entry);
            if (!entry.canRegister()) {
                return;
            }
            PrEPRegisterActivity.startFromMarp(this, memberObject.getBaseEntityId(),
                    memberObject.getGender(), memberObject.getAge());
            return;
        }
        PrEPRegisterActivity.startMe(this, memberObject.getBaseEntityId(), memberObject.getGender(), memberObject.getAge());
    }


    @Override
    public void refreshMedicalHistory(boolean hasHistory) {
        VisitRepository repository = KvpLibrary.getInstance().visitRepository();
        String baseEntityId = memberObject.getBaseEntityId();
        Calendar today = Calendar.getInstance();
        MarpVisitStatus status = MarpVisitStatus.read(repository, baseEntityId, today);
        renderMarpVisitStatus(status);
        if (Constants.PROFILE_TYPES.KVP_PROFILE.equalsIgnoreCase(profileType)) {
            boolean offerProcessing = status.isCompleteToday()
                    && MarpVisitStatus.findProcessableCardsToday(repository, baseEntityId, today).stream()
                            .anyMatch(new KvpServiceActionHandler()::canOfferProcessVisit);
            manualProcessVisit.setVisibility(offerProcessing ? View.VISIBLE : View.GONE);
            manualProcessVisit.setOnClickListener(offerProcessing
                    ? view -> KvpServiceActivity.startProcessing(this, baseEntityId) : null);
        }
    }

    void renderMarpVisitStatus(MarpVisitStatus status) {
        if (status.hasVisitHistory()) {
            rlLastVisit.setVisibility(View.VISIBLE);
            findViewById(R.id.view_notification_and_referral_row).setVisibility(View.VISIBLE);
            ((TextView) findViewById(R.id.vViewHistory)).setText(R.string.visits_history);
            ((TextView) findViewById(R.id.ivViewHistoryArrow)).setText(getString(R.string.view_visits_history));
        } else {
            rlLastVisit.setVisibility(View.GONE);
        }
        textViewRecordKvp.setText(status.hasSubmittedVisit() ? R.string.record_kvp_followup_visit : R.string.record_kvp);
        if (status.isCompleteToday()) {
            textViewRecordKvp.setVisibility(View.GONE);
            visitInProgress.setVisibility(View.GONE);
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        super.onCreateOptionsMenu(menu);

        CommonRepository commonRepository = Utils.context().commonrepository(Utils.metadata().familyMemberRegister.tableName);
        final CommonPersonObject commonPersonObject = commonRepository.findByBaseEntityId(memberObject.getBaseEntityId());
        final CommonPersonObjectClient client = new CommonPersonObjectClient(commonPersonObject.getCaseId(), commonPersonObject.getDetails(), "");
        client.setColumnmaps(commonPersonObject.getColumnmaps());

        AllClientsUtils.updateOptionsMenu(menu, client);

        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int i = item.getItemId();
        if (i == android.R.id.home) {
            onBackPressed();
            return true;
        } else if (i == org.smartregister.chw.core.R.id.action_anc_registration) {
            startAncRegister();
            return true;
        } else if (i == org.smartregister.chw.core.R.id.action_pregnancy_out_come) {
            startPncRegister();
            return true;
        } else if (i == org.smartregister.chw.core.R.id.action_fp_initiation) {
            startFpRegister();
            return true;
        } else if (i == org.smartregister.chw.core.R.id.action_fp_ecp_provision) {
            startFpEcpScreening();
            return true;
        } else if (i == org.smartregister.chw.core.R.id.action_malaria_registration) {
            startMalariaRegister();
            return true;
        } else if (i == org.smartregister.chw.core.R.id.action_iccm_registration) {
            startIntegratedCommunityCaseManagementEnrollment();
            return true;
        } else if (i == org.smartregister.chw.core.R.id.action_vmmc_registration) {
            startVmmcRegister();
            return true;
        } else if (i == org.smartregister.chw.core.R.id.action_hiv_registration) {
            startHivRegister();
            return true;
        } else if (i == org.smartregister.chw.core.R.id.action_cbhs_registration) {
            startHivRegister();
            return true;
        } else if (i == org.smartregister.chw.core.R.id.action_tb_registration) {
            startTbRegister();
        } else if (i == org.smartregister.chw.core.R.id.action_pmtct_register) {
            startPmtctRegisration();
            return true;
        } else if (i == org.smartregister.chw.core.R.id.action_ld_registration) {
            startLDRegistration();
            return true;
        } else if (i == org.smartregister.chw.core.R.id.action_hivst_registration) {
            startHivstRegistration();
            return true;
        } else if (i == org.smartregister.chw.core.R.id.action_prep_registration) {
            startPrEPRegistration();
            return true;
        } else if (i == org.smartregister.chw.core.R.id.action_sbc_registration) {
            startSbcRegistration();
        } else if (i == org.smartregister.chw.core.R.id.action_gbv_registration) {
            startGbvRegistration();
        } else if (i == org.smartregister.chw.core.R.id.action_cancer_preventive_services_registration) {
            startCancerPreventiveServicesRegistration();
        }
        return super.onOptionsItemSelected(item);
    }

    protected void startSbcRegistration() {
        SbcRegisterActivity.startRegistration(KvpProfileActivity.this, memberObject.getBaseEntityId());
    }

    protected void startAncRegister() {
        AncRegisterActivity.startAncRegistrationActivity(KvpProfileActivity.this, memberObject.getBaseEntityId(), memberObject.getPhoneNumber(), CoreConstants.JSON_FORM.getAncRegistration(), null, memberObject.getFamilyBaseEntityId(), memberObject.getFamilyName());
    }

    protected void startPncRegister() {
        PncRegisterActivity.startPncRegistrationActivity(KvpProfileActivity.this, memberObject.getBaseEntityId(), memberObject.getPhoneNumber(), CoreConstants.JSON_FORM.getPregnancyOutcome(), null, memberObject.getFamilyBaseEntityId(), memberObject.getFamilyName(), null, false);
    }

    protected void startMalariaRegister() {
        MalariaRegisterActivity.startMalariaRegistrationActivity(KvpProfileActivity.this, memberObject.getBaseEntityId());

    }

    protected void startVmmcRegister() {

        VmmcRegisterActivity.startVmmcRegistrationActivity(KvpProfileActivity.this, memberObject.getBaseEntityId());
    }

    protected void startIntegratedCommunityCaseManagementEnrollment() {

    }

    protected void startHivRegister() {
        try {
            HivRegisterActivity.startHIVFormActivity(KvpProfileActivity.this, memberObject.getBaseEntityId(), HIV_REGISTRATION, (new FormUtils()).getFormJsonFromRepositoryOrAssets(this, HIV_REGISTRATION).toString());
        } catch (JSONException e) {
            Timber.e(e);
        }
    }

    protected void startTbRegister() {
        try {
            TbRegisterActivity.startTbFormActivity(KvpProfileActivity.this, memberObject.getBaseEntityId(), CoreConstants.JSON_FORM.getTbRegistration(), (new FormUtils()).getFormJsonFromRepositoryOrAssets(this, CoreConstants.JSON_FORM.getTbRegistration()).toString());
        } catch (JSONException e) {
            Timber.e(e);
        }
    }

    protected void startFpRegister() {
        FpRegisterActivity.startFpRegistrationActivity(this, memberObject.getBaseEntityId(), CoreConstants.JSON_FORM.getFpRegistrationForm(memberObject.getGender()));
    }

    protected void startFpEcpScreening() {
        FpRegisterActivity.startFpRegistrationActivity(this, memberObject.getBaseEntityId(), org.smartregister.chw.hf.utils.Constants.JsonForm.getFPEcpScreening());
    }

    protected void startPmtctRegisration() {
        PncRegisterActivity.startPncRegistrationActivity(KvpProfileActivity.this, memberObject.getBaseEntityId(), memberObject.getPhoneNumber(), org.smartregister.chw.hf.utils.Constants.JsonForm.getPmtctRegistrationForClientsPostPnc(), null, memberObject.getFamilyBaseEntityId(), memberObject.getFamilyName(), null, false);
    }

    protected void startLDRegistration() {
        String firstName = memberObject.getFirstName();
        String middleName = memberObject.getMiddleName();
        String lastName = memberObject.getLastName();
        try {
            LDRegistrationFormActivity.startMe(this, memberObject.getBaseEntityId(), false, getName(getName(firstName, middleName), lastName), String.valueOf(memberObject.getAge()));
        } catch (Exception e) {
            Timber.e(e);
        }
    }

    protected void startGbvRegistration() {
        //Implement
    }

    protected void startCancerPreventiveServicesRegistration() {
        CecapRegisterActivity.startRegistration(KvpProfileActivity.this, memberObject.getBaseEntityId());
    }


    @Override
    public void startHivstRegistration() {
        CommonRepository commonRepository = Utils.context().commonrepository(Utils.metadata().familyMemberRegister.tableName);

        final CommonPersonObject commonPersonObject = commonRepository.findByBaseEntityId(memberObject.getBaseEntityId());
        final CommonPersonObjectClient client =
                new CommonPersonObjectClient(commonPersonObject.getCaseId(), commonPersonObject.getDetails(), "");
        client.setColumnmaps(commonPersonObject.getColumnmaps());
        String gender = Utils.getValue(commonPersonObject.getColumnmaps(), DBConstants.KEY.GENDER, false);
        HivstRegisterActivity.startHivstRegistrationActivity(this, memberObject.getBaseEntityId(), gender);
    }

    @Override
    public void openMedicalHistory() {
        KvpMedicalHistoryActivity.startMe(this, memberObject);
    }

    @Override
    protected void showKvpGroups(String baseEntityId) {
        super.showKvpGroups(baseEntityId);
        KvpLibrary library = KvpLibrary.getInstance();
        Visit visit = library.visitRepository().getLatestVisit(baseEntityId, Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT);
        if (visit == null || Boolean.TRUE.equals(visit.getProcessed())) {
            return;
        }

        // A submitted visit has local details before its event reaches the processed profile table.
        List<VisitDetail> details = library.visitDetailsRepository().getVisits(visit.getVisitId());
        List<String> groups = new ArrayList<>();
        for (VisitDetail detail : details) {
            if (OTHER_CATEGORY.equals(detail.getVisitKey()) && StringUtils.isNotBlank(detail.getDetails())) {
                groups.addAll(Arrays.asList(detail.getDetails().trim().split(",\\s*")));
            }
        }

        String labels = groups.size() == 1 && "none".equalsIgnoreCase(groups.get(0))
                ? "" : readStringResourcesWithPrefix(groups, "kvp_");
        textViewOtherKvpGroups.setVisibility(labels.isEmpty() ? View.GONE : View.VISIBLE);
        textViewOtherKvpGroups.setText(getString(R.string.other_kvp_groups, labels));
    }

    private Visit getVisit(String eventType) {
        return KvpLibrary.getInstance().visitRepository().getLatestVisit(memberObject.getBaseEntityId(), eventType);
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(Intent.ACTION_DATE_CHANGED);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        ContextCompat.registerReceiver(this, deviceDateReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @Override
    protected void onStop() {
        unregisterReceiver(deviceDateReceiver);
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshMarpEnrollmentDate();
        fetchProfileData();
        profilePresenter.refreshProfileBottom();
        String clientId = memberObject.getBaseEntityId();
        boolean hasPrepHepatitis = PrepTestResults.hasHepatitis(clientId);
        if (hasPrepHepatitis || KvpDao.hasTestResults(clientId)) {
            ((TextView) findViewById(R.id.textview_baseline_results)).setText(R.string.marp_hepatitis_test_results_title);
            rlTestResults.setVisibility(View.VISIBLE);
            viewSeparator1.setVisibility(View.VISIBLE);
        } else {
            rlTestResults.setVisibility(View.GONE);
            viewSeparator1.setVisibility(View.GONE);
        }
    }

    private void refreshMarpEnrollmentDate() {
        if (enrollmentDateView == null) {
            ViewGroup header = (ViewGroup) textViewOtherKvpGroups.getParent();
            enrollmentDateView = (TextView) getLayoutInflater().inflate(R.layout.marp_profile_enrolment_date, header, false);
            header.addView(enrollmentDateView);
        }
        String date = HfKvpDao.getClientEnrollmentDate(memberObject.getBaseEntityId());
        enrollmentDateView.setVisibility(StringUtils.isBlank(date) ? View.GONE : View.VISIBLE);
        enrollmentDateView.setText(getString(R.string.marp_profile_enrolment_date, date));
    }

    @Override
    public void openTestResults() {
        String clientId = memberObject.getBaseEntityId();
        if (PrepTestResults.hasHepatitis(clientId)) {
            PrepTestResultsViewActivity.startList(this, clientId, true);
            return;
        }
        Intent intent = new Intent(this, KvpTestResultsViewActivity.class);
        intent.putExtra(org.smartregister.chw.cecap.util.Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID, clientId);
        startActivity(intent);
    }
}
