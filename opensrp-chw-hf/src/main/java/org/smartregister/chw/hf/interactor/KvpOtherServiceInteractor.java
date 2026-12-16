package org.smartregister.chw.hf.interactor;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.kvp.KvpOtherServicesActionHelper;
import org.smartregister.chw.hf.sync.utils.MarpOtherServicesHistory;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.contract.BaseKvpVisitContract;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.interactor.BaseKvpVisitInteractor;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import timber.log.Timber;

public class KvpOtherServiceInteractor extends BaseKvpVisitInteractor {

    private final String visitType;
    private final boolean historyEdit;
    private final String selectedVisitId;
    private final String selectedSubmissionId;
    private final long selectedInstant;
    private Visit openedVisit;
    private String openedPayload;

    public KvpOtherServiceInteractor(String visitType) {
        this(visitType, false, null, null, Long.MIN_VALUE);
    }

    public KvpOtherServiceInteractor(String visitId, String submissionId, long instant) {
        this(Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT, true, visitId, submissionId, instant);
    }

    private KvpOtherServiceInteractor(String visitType, boolean historyEdit, String visitId,
                                      String submissionId, long instant) {
        this.visitType = visitType;
        this.historyEdit = historyEdit;
        selectedVisitId = visitId;
        selectedSubmissionId = submissionId;
        selectedInstant = instant;
    }

    @Override
    protected String getCurrentVisitType() {
        if (StringUtils.isNotBlank(visitType)) {
            return visitType;
        }
        return super.getCurrentVisitType();
    }

    @Override
    public void calculateActions(BaseKvpVisitContract.View view, MemberObject member,
                                 BaseKvpVisitContract.InteractorCallBack callBack) {
        memberObject = member;
        super.calculateActions(view, member, callBack);
    }

    @Override
    protected void getDetailsOnEdit(BaseKvpVisitContract.View view, MemberObject member) {
        if (!historyEdit) {
            super.getDetailsOnEdit(view, member);
            return;
        }
        openedVisit = null;
        openedPayload = null;
        details = null;
        if (view.getEditMode() && !StringUtils.isAnyBlank(selectedVisitId, selectedSubmissionId)) {
            Visit latest = visitRepository().getLatestVisit(member.getBaseEntityId(), getEncounterType());
            Visit selected = visitRepository().getVisitByVisitId(selectedVisitId);
            if (matchesSelection(latest, member.getBaseEntityId()) && MarpPepVisitInteractor.sameSnapshot(latest, selected)
                    && matchesSelection(selected, member.getBaseEntityId())) {
                openedVisit = selected;
                details = MarpPepVisitInteractor.visitDetails(selected);
            }
        }
    }

    private boolean matchesSelection(Visit visit, String memberId) {
        return visit != null && memberId.equals(visit.getBaseEntityId()) && getEncounterType().equals(visit.getVisitType())
                && selectedVisitId.equals(visit.getVisitId()) && selectedSubmissionId.equals(visit.getFormSubmissionId())
                && visit.getDate() != null && selectedInstant == visit.getDate().getTime();
    }

    @Override
    protected void populateActionList(BaseKvpVisitContract.InteractorCallBack callBack) {
        final Runnable runnable = () -> {
            try {
                if (!historyEdit || openedVisit != null) {
                    evaluateOtherServices(details);
                }
            } catch (BaseKvpVisitAction.ValidationException e) {
                Timber.e(e);
            }

            appExecutors.mainThread().execute(() -> callBack.preloadActions(actionList));
        };

        appExecutors.diskIO().execute(runnable);
    }

    private void evaluateOtherServices(Map<String, List<VisitDetail>> details) throws BaseKvpVisitAction.ValidationException {

        String sex = memberObject.getGender();
        KvpOtherServicesActionHelper actionHelper = new KvpOtherServicesActionHelper(sex,
                MarpServiceEligibilityReadback.read(visitRepository(), memberObject,
                        historyEdit ? openedVisit.getDate() : null));
        BaseKvpVisitAction action = getBuilder(context.getString(R.string.kvp_other_services_referrals))
                .withOptional(false)
                .withDetails(details)
                .withHelper(actionHelper)
                .withFormName(Constants.KVP_STRUCTURAL_AND_OTHER_SERVICES_FORMS.KVP_OTHER_SERVICES_REFERRALS)
                .build();

        actionList.put(context.getString(R.string.kvp_other_services_referrals), action);
        if (historyEdit) {
            openedPayload = action.getJsonPayload();
        }
    }

    @Override
    protected void submitVisit(boolean editMode, String memberId, Map<String, BaseKvpVisitAction> actions,
                               String parentEventType) throws Exception {
        if (!historyEdit) {
            super.submitVisit(editMode, memberId, actions, parentEventType);
            return;
        }

        String title = context.getString(R.string.kvp_other_services_referrals);
        BaseKvpVisitAction action = actions.get(title);
        if (!editMode || openedVisit == null || actions.size() != 1 || action == null
                || action.getActionStatus() != BaseKvpVisitAction.Status.COMPLETED
                || StringUtils.isAnyBlank(openedPayload, action.getJsonPayload())
                || StringUtils.isNotBlank(parentEventType)) {
            throw new IllegalStateException("The selected Other Services visit is unavailable");
        }

        // The regular projection and scheduled retry use this monitor before writing visits.
        synchronized (NCUtil.getClientProcessorForJava()) {
            submitHistoryEdit(memberId, title, action);
        }
    }

    private void submitHistoryEdit(String memberId, String title, BaseKvpVisitAction action) throws Exception {
        SQLiteDatabase db = visitRepository().getWritableDatabase();
        db.beginTransactionNonExclusive();
        try {
            Visit current = visitRepository().getVisitByVisitId(db, selectedVisitId);
            Visit latest = visitRepository().getLatestVisit(memberId, getEncounterType(), db);
            if (!matchesSelection(current, memberId) || !matchesSelection(latest, memberId)
                    || !MarpPepVisitInteractor.sameSnapshot(openedVisit, current)) {
                throw new IllegalStateException("The selected Other Services visit changed before Submit");
            }
            Event event = prepareVisitEvent(memberId, getEncounterType(),
                    Collections.singletonMap(title, action.getJsonPayload()), "");
            Event initial = prepareVisitEvent(memberId, getEncounterType(),
                    Collections.singletonMap(title, openedPayload), "");
            if (event == null || initial == null) {
                throw new IllegalStateException("The Other Services answers could not be read");
            }
            if (!serviceAnswers(initial).equals(serviceAnswers(event))) {
                Event prior = MarpPepVisitInteractor.readEvent(current);
                MarpPepVisitInteractor.setVisitDate(event, current.getDate());
                MarpOtherServicesHistory.linkCorrection(event, prior, current);
                Visit replacement = buildVisit(event, current.getVisitId(), "");
                MarpOtherServicesHistory.stage(db, visitRepository(), current, replacement, event);
                saveVisitDetails(replacement, action.getPayloadType().name(), action.getPayloadDetails());
                int expected = replacement.getVisitDetails().values().stream().mapToInt(List::size).sum();
                if (expected != KvpLibrary.getInstance().visitDetailsRepository().getVisits(current.getVisitId()).size()) {
                    throw new IllegalStateException("The corrected Other Services details could not be saved");
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    static Map<String, Set<Object>> serviceAnswers(Event event) {
        Map<String, Set<Object>> answers = new HashMap<>();
        if (event.getObs() != null) {
            for (Obs obs : event.getObs()) {
                String field = obs.getFormSubmissionField();
                // Native Form adds timing metadata on Save, even when the service answers are unchanged.
                if (!"kvp_visit_date".equals(field) && !"start".equals(field) && !"end".equals(field)
                        && obs.getValues() != null) {
                    answers.computeIfAbsent(field, key -> new HashSet<>()).addAll(obs.getValues());
                }
            }
        }
        return answers;
    }

    @Override
    protected String getEncounterType() {
        return Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT;
    }

    @Override
    protected String getTableName() {
        return Constants.TABLES.KVP_FOLLOW_UP;
    }
}
