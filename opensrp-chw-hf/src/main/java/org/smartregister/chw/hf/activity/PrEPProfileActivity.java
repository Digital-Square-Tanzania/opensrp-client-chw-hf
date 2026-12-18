package org.smartregister.chw.hf.activity;

import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPExternalHistory;
import org.smartregister.chw.hf.interactor.MarpPrEPLink;
import static org.smartregister.chw.core.utils.CoreJsonFormUtils.getAutoPopulatedJsonEditFormString;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import org.joda.time.DateTimeUtils;
import org.json.JSONObject;
import org.smartregister.chw.core.activity.CoreKvpProfileActivity;
import org.smartregister.chw.core.utils.CoreConstants;
import org.smartregister.chw.core.utils.UpdateDetailsUtil;
import org.smartregister.chw.hf.HealthFacilityApplication;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.hf.sync.utils.PrEPProcessingReceipt;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineCollectionDay;
import org.smartregister.chw.hf.utils.LFTUFormUtils;
import org.smartregister.chw.hf.utils.PrEPProfileVisitState;
import org.smartregister.chw.hf.utils.PrEPProfileVisitState.Action;
import org.smartregister.chw.hivst.dao.HivstDao;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.dao.PrEPSavedFollowUp;
import org.smartregister.chw.hf.utils.PrEPStatusLabel;
import org.smartregister.chw.kvp.dao.KvpDao;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.listener.OnClickFloatingMenu;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.DBConstants;
import org.smartregister.commonregistry.CommonPersonObject;
import org.smartregister.commonregistry.CommonPersonObjectClient;
import org.smartregister.commonregistry.CommonRepository;
import org.smartregister.family.util.Utils;

import java.util.Date;
import java.util.TimeZone;

import timber.log.Timber;

public class PrEPProfileActivity extends CoreKvpProfileActivity {

    private PrEPProfileVisitState renderedVisitState;
    private boolean launchingVisit;

    private final BroadcastReceiver deviceDateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            setupButtons();
        }
    };

    public static void startProfile(Activity activity, String baseEntityId) {
        startLinkedProfile(activity, baseEntityId, null);
    }

    static void startLinkedProfile(Activity activity, String baseEntityId, String day) {
        Intent intent = new Intent(activity, PrEPProfileActivity.class);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID, baseEntityId);
        intent.putExtra(Constants.ACTIVITY_PAYLOAD.PROFILE_TYPE, Constants.PROFILE_TYPES.PrEP_PROFILE);
        if (day != null) intent.putExtra(MarpPrEPLink.DAY, day);
        activity.startActivity(intent);
    }

    @Override
    protected void setupViews() {
        super.setupViews();
        refreshTestResults();
    }

    private void refreshTestResults() {
        String clientId = memberObject.getBaseEntityId();
        boolean hasResults = PrepTestResults.hasHepatitis(clientId) || PrepTestResults.hasCreatinine(clientId);
        rlTestResults.setVisibility(hasResults ? View.VISIBLE : View.GONE);
        viewSeparator1.setVisibility(hasResults ? View.VISIBLE : View.GONE);
        if (hasResults) {
            ((TextView) findViewById(R.id.textview_baseline_results))
                    .setText(PrepTestResultsViewActivity.title(clientId, false));
        }
    }

    @Override
    protected void setupPrEPProfile() {
        // Keep scheduled processing on entry and resume. Facility owns all three action views.
        try {
            PrEPProcessingReceipt.processScheduledVisits();
        } catch (Exception e) {
            Timber.e(e);
        }
    }

    private TextView priorHistory;

    @Override
    protected void setupButtons() {
        renderPrEPVisitActions(readVisitState());
        if (memberObject != null) {
            PrEPExternalHistory prior = MarpPrEPLink.externalHistory(KvpLibrary.getInstance().visitRepository(),
                    memberObject.getBaseEntityId(), null);
            if (prior != null && priorHistory == null) {
                priorHistory = new TextView(this);
                priorHistory.setGravity(android.view.Gravity.CENTER);
                ((android.view.ViewGroup) findViewById(org.smartregister.chw.kvp.R.id.profile_name_layout))
                        .addView(priorHistory);
            }
            if (priorHistory != null) {
                priorHistory.setVisibility(prior == null ? View.GONE : View.VISIBLE);
                priorHistory.setText(prior == null ? "" : prior.describe(this));
            }
        }
    }

    private PrEPProfileVisitState readVisitState() {
        String clientId = memberObject.getBaseEntityId();
        return PrEPProfileVisitState.read(KvpLibrary.getInstance().visitRepository(), clientId,
                new Date(DateTimeUtils.currentTimeMillis()), TimeZone.getDefault(),
                !KvpDao.isClientClosed(clientId, profileType));
    }

    private PrEPSavedFollowUp.Snapshot readSavedFollowUp(String clientId) {
        return PrEPSavedFollowUp.read(KvpLibrary.getInstance().visitRepository().getReadableDatabase(),
                clientId, PrEPScreeningHivHistory.clinicDay());
    }

    @Override
    protected void showInitiatedStatusForPrep(String profileType, String baseEntityId) {
        String status = readSavedFollowUp(baseEntityId).status;
        PrEPStatusLabel.bind(prep_status, status);
    }

    private boolean renderPrEPVisitActions(PrEPProfileVisitState state) {
        renderedVisitState = state;
        boolean available = allowsVisitAction(state);
        boolean canStart = available && state.action == Action.PROVIDE;
        boolean canProcess = available && (state.action == Action.OPEN_SUBMIT || state.action == Action.PROCESS);
        MarpPrEPLink link = canStart ? serviceLink() : null;
        boolean linked = canStart && link.permits(getIntent().getStringExtra(MarpPrEPLink.DAY));
        textViewRecordKvp.setText(getString(R.string.prep_visit_provide_services)
                + (linked ? "\n" + link.message(this, false) : ""));
        textViewRecordKvp.setEnabled(canStart);
        textViewRecordKvp.setOnClickListener(canStart ? view -> runVisitAction(state) : null);
        textViewRecordKvp.setAlpha(linked ? 1f : 0.6f);
        textViewRecordKvp.setVisibility(canStart || (available && state.action == Action.PROCESSED_TODAY) ? View.VISIBLE : View.GONE);
        boolean canContinue = available && state.action == Action.CONTINUE;
        visitInProgress.setVisibility(canContinue ? View.VISIBLE : View.GONE);
        textViewContinue.setOnClickListener(canContinue ? view -> runVisitAction(state) : null);
        manualProcessVisit.setVisibility(canProcess ? View.VISIBLE : View.GONE);
        manualProcessVisit.setEnabled(canProcess);
        manualProcessVisit.setOnClickListener(canProcess ? view -> runVisitAction(state) : null);

        textViewVisitDone.setText(R.string.prep_visit_services_conducted);
        textViewVisitDoneEdit.setVisibility(View.GONE);
        visitDone.setVisibility(state.conductedToday ? View.VISIBLE : View.GONE);
        return available;
    }

    private boolean allowsVisitAction(PrEPProfileVisitState state) {
        // The submitted positive visit itself still needs Process.
        return state.action == Action.PROCESS || state.action == Action.NONE
                || !readSavedFollowUp(memberObject.getBaseEntityId()).hivPositive;
    }

    private MarpPrEPLink serviceLink() {
        return MarpPrEPLink.read(KvpLibrary.getInstance().visitRepository(), memberObject.getBaseEntityId());
    }

    private void runVisitAction(PrEPProfileVisitState shown) {
        if (launchingVisit || shown != renderedVisitState) {
            return;
        }
        PrEPProfileVisitState current = readVisitState();
        if (!renderPrEPVisitActions(current) || !shown.sameAction(current)) {
            return;
        }

        String clientId = memberObject.getBaseEntityId();
        Action requested = shown.action;
        if (requested != Action.PROCESS) {
            MarpPrEPLink link = serviceLink();
            if (!link.permits(getIntent().getStringExtra(MarpPrEPLink.DAY))) {
                String prompt = link.state == MarpPrEPLink.State.OPEN ? getString(R.string.marp_first)
                        : link.message(this, false);
                android.widget.Toast.makeText(this, prompt, android.widget.Toast.LENGTH_LONG).show();
                return;
            }
        }
        if (requested == Action.PROVIDE) {
            launchingVisit = true;
            PrEPVisitActivity.startPrEPVisitActivity(this, clientId, false);
        } else if (requested == Action.CONTINUE || requested == Action.OPEN_SUBMIT) {
            launchingVisit = true;
            // A complete draft opens the existing cards and explicit Submit button.
            PrEPVisitActivity.continuePrEPVisitActivity(this, clientId, current.visit.getVisitId(),
                    current.visit.getFormSubmissionId());
        } else if (requested == Action.PROCESS) {
            try {
                PrEPProcessingReceipt.processSelectedVisit(current.visit);
                displayToast(org.smartregister.chw.kvp.R.string.prep_visit_conducted);
            } catch (PrEPCreatinineCollectionDay refusal) {
                displayToast(refusal.message());
            } catch (Exception e) {
                Timber.e(e);
                displayToast(R.string.prep_process_unconfirmed);
            } finally {
                setupButtons();
                refreshMedicalHistory(true);
                refreshTestResults();
                showInitiatedStatusForPrep(profileType, clientId);
            }
        }
    }

    @Override
    public void openFollowupVisit() {
        if (renderedVisitState != null && renderedVisitState.action == Action.PROVIDE) {
            runVisitAction(renderedVisitState);
        }
    }

    @Override
    public void refreshMedicalHistory(boolean hasHistory) {
        Visit lastVisit = getVisit(Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT);
        if (lastVisit != null) {
            rlLastVisit.setVisibility(View.VISIBLE);
            findViewById(R.id.view_notification_and_referral_row).setVisibility(View.VISIBLE);
            ((TextView) findViewById(R.id.vViewHistory)).setText(R.string.visits_history);
            ((TextView) findViewById(R.id.ivViewHistoryArrow)).setText(getString(R.string.view_visits_history));
        } else {
            rlLastVisit.setVisibility(View.GONE);
        }
    }

    @Override
    public void openMedicalHistory() {
        PrEPMedicalHistoryActivity.startMe(this, memberObject);
    }

    private Visit getVisit(String eventType) {
        return KvpLibrary.getInstance().visitRepository().getLatestVisit(memberObject.getBaseEntityId(), eventType);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        super.onCreateOptionsMenu(menu);

        if (HealthFacilityApplication.getApplicationFlavor().hasHivst()) {
            int age = memberObject.getAge();
            menu.findItem(R.id.action_hivst_registration).setVisible(!HivstDao.isRegisteredForHivst(memberObject.getBaseEntityId()) && age >= 15);
        }

        return true;
    }

    @Override
    public void startHivstRegistration() {
        CommonRepository commonRepository = Utils.context().commonrepository(Utils.metadata().familyMemberRegister.tableName);

        final CommonPersonObject commonPersonObject = commonRepository.findByBaseEntityId(memberObject.getBaseEntityId());
        final CommonPersonObjectClient client = new CommonPersonObjectClient(commonPersonObject.getCaseId(), commonPersonObject.getDetails(), "");
        client.setColumnmaps(commonPersonObject.getColumnmaps());
        String gender = Utils.getValue(commonPersonObject.getColumnmaps(), DBConstants.KEY.GENDER, false);
        HivstRegisterActivity.startHivstRegistrationActivity(this, memberObject.getBaseEntityId(), gender);
    }

    @Override
    public void initializeFloatingMenu() {
        super.initializeFloatingMenu();
        CommonRepository commonRepository = Utils.context().commonrepository(Utils.metadata().familyMemberRegister.tableName);
        final CommonPersonObject commonPersonObject = commonRepository.findByBaseEntityId(memberObject.getBaseEntityId());
        final CommonPersonObjectClient client = new CommonPersonObjectClient(commonPersonObject.getCaseId(), commonPersonObject.getDetails(), "");

        baseKvpFloatingMenu.findViewById(org.smartregister.chw.kvp.R.id.refer_to_facility_layout).setVisibility(View.VISIBLE);
        ((TextView) baseKvpFloatingMenu.findViewById(org.smartregister.chw.kvp.R.id.refer_to_facility_text)).setText(R.string.lost_to_followup_referral);

        OnClickFloatingMenu onClickFloatingMenu = viewId -> {
            if (viewId == org.smartregister.chw.kvp.R.id.kvp_fab) {
                baseKvpFloatingMenu.animateFAB();
            } else if (viewId == org.smartregister.chw.kvp.R.id.call_layout) {
                baseKvpFloatingMenu.launchCallWidget();
                baseKvpFloatingMenu.animateFAB();
            } else if (viewId == org.smartregister.chw.kvp.R.id.refer_to_facility_layout) {
                String gender = org.smartregister.chw.core.utils.Utils.getValue(commonPersonObject.getColumnmaps(), org.smartregister.family.util.DBConstants.KEY.GENDER, false);
                String dob = org.smartregister.chw.core.utils.Utils.getValue(commonPersonObject.getColumnmaps(), org.smartregister.family.util.DBConstants.KEY.DOB, false);
                LFTUFormUtils.startLTFUReferral(this, memberObject.getBaseEntityId(), gender, org.smartregister.chw.core.utils.Utils.getAgeFromDate(dob));
            } else {
                Timber.d("Unknown FAB action");
            }
        };

        baseKvpFloatingMenu.setFloatMenuClickListener(onClickFloatingMenu);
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
        launchingVisit = false;
        super.onResume();
        fetchProfileData();
        profilePresenter.refreshProfileBottom();
    }

    @Override
    public void openTestResults() {
        PrepTestResultsViewActivity.startList(this, memberObject.getBaseEntityId(), false);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == android.R.id.home) {
            onBackPressed();
            return true;
        } else if (itemId == org.smartregister.chw.core.R.id.action_registration) {
            if (UpdateDetailsUtil.isIndependentClient(memberObject.getBaseEntityId())) {
                startFormForEdit(org.smartregister.chw.core.R.string.registration_info,
                        CoreConstants.JSON_FORM.getAllClientUpdateRegistrationInfoForm());
            } else {
                startFormForEdit(org.smartregister.chw.core.R.string.edit_member_form_title,
                        CoreConstants.JSON_FORM.getFamilyMemberRegister());
            }
            return true;
        } else if (itemId == org.smartregister.chw.core.R.id.action_location_info) {
            JSONObject preFilledForm = getAutoPopulatedJsonEditFormString(
                    CoreConstants.JSON_FORM.getFamilyDetailsRegister(), this,
                    UpdateDetailsUtil.getFamilyRegistrationDetails(memberObject.getFamilyBaseEntityId()), Utils.metadata().familyRegister.updateEventType);
            if (preFilledForm != null)
                UpdateDetailsUtil.startUpdateClientDetailsActivity(preFilledForm, this);
            return true;
        } else if (itemId == org.smartregister.chw.core.R.id.action_hivst_registration) {
            startHivstRegistration();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
