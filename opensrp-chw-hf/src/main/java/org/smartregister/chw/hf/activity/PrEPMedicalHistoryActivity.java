package org.smartregister.chw.hf.activity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BulletSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTime;
import org.joda.time.Days;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.anc.domain.Visit;
import org.smartregister.chw.anc.domain.VisitDetail;
import org.smartregister.chw.anc.presenter.BaseAncMedicalHistoryPresenter;
import org.smartregister.chw.core.activity.CoreAncMedicalHistoryActivity;
import org.smartregister.chw.core.activity.DefaultAncMedicalHistoryActivityFlv;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.PrEPInitiationActionHelper;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDirectHivStop;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPDispensing;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningKidneyTreatment;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningWeightCriterion;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPSuppliedAppointment;
import org.smartregister.chw.hf.interactor.PrEPMedicalHistoryInteractor;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineCapture;
import org.smartregister.chw.hf.sync.utils.PrEPCreatinineRestrictionEvidence;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.util.LangUtils;

import java.text.DateFormat;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.regex.Pattern;

import timber.log.Timber;

public class PrEPMedicalHistoryActivity extends CoreAncMedicalHistoryActivity {
    private static MemberObject kvpMemberObject;
    private Flavor flavor;
    private ProgressBar progressBar;
    private View renderedHistory;
    private String historyClientId;
    private String editedVisitId;
    private String editedSubmissionId;

    public static void startMe(Activity activity, MemberObject memberObject) {
        Intent intent = new Intent(activity, PrEPMedicalHistoryActivity.class);
        kvpMemberObject = memberObject;
        activity.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            editedVisitId = state.getString(PrEPVisitActivity.VISIT_ID);
            editedSubmissionId = state.getString(PrEPVisitActivity.SUBMISSION_ID);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString(PrEPVisitActivity.VISIT_ID, editedVisitId);
        state.putString(PrEPVisitActivity.SUBMISSION_ID, editedSubmissionId);
    }

    private void editVisit(Visit selected) {
        editedVisitId = selected.getVisitId();
        editedSubmissionId = selected.getFormSubmissionId();
        PrEPVisitActivity.editHistoryVisit(this, selected.getBaseEntityId(), editedVisitId, editedSubmissionId);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PrEPVisitActivity.HISTORY_EDIT_REQUEST) {
            return;
        }
        boolean changed = resultCode == RESULT_OK && data != null && editedVisitId != null
                && editedVisitId.equals(data.getStringExtra(PrEPVisitActivity.VISIT_ID))
                && historyClientId.equals(
                        data.getStringExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID));
        String submission = changed ? data.getStringExtra(PrEPVisitActivity.SUBMISSION_ID) : null;
        boolean reload = StringUtils.isNotBlank(submission) && !submission.equals(editedSubmissionId);
        editedVisitId = null;
        editedSubmissionId = null;
        if (reload) {
            getPresenter().initialize();
        }
    }

    @Override
    public void onDataReceived(List<Visit> visits) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        View refreshed = renderView(visits);
        if (renderedHistory != null) {
            linearLayout.removeView(renderedHistory);
        }
        renderedHistory = refreshed;
        linearLayout.addView(renderedHistory, 0);
    }

    @Override
    public void initializePresenter() {
        historyClientId = kvpMemberObject.getBaseEntityId();
        flavor = new KvpPrEPMedicalHistoryActivityFlv(historyClientId);
        presenter = new BaseAncMedicalHistoryPresenter(new PrEPMedicalHistoryInteractor(), this, historyClientId);
    }

    @Override
    public void setUpView() {
        linearLayout = findViewById(org.smartregister.chw.opensrp_chw_anc.R.id.linearLayoutMedicalHistory);
        progressBar = findViewById(org.smartregister.chw.opensrp_chw_anc.R.id.progressBarMedicalHistory);

        TextView tvTitle = findViewById(org.smartregister.chw.opensrp_chw_anc.R.id.tvTitle);
        tvTitle.setText(getString(org.smartregister.chw.opensrp_chw_anc.R.string.back_to, kvpMemberObject.getFullName()));

        ((TextView) findViewById(R.id.medical_history)).setText(getString(R.string.visits_history));
    }

    @Override
    public View renderView(List<Visit> visits) {
        super.renderView(visits);
        View view = flavor.bindViews(this);
        displayLoadingState(true);
        flavor.processViewData(visits, this);
        displayLoadingState(false);
        TextView agywVisitTitle = view.findViewById(org.smartregister.chw.core.R.id.customFontTextViewHealthFacilityVisitTitle);
        agywVisitTitle.setText(R.string.visits_history);
        return view;
    }

    @Override
    public void displayLoadingState(boolean state) {
        progressBar.setVisibility(state ? View.VISIBLE : View.GONE);
    }

    private static class KvpPrEPMedicalHistoryActivityFlv extends DefaultAncMedicalHistoryActivityFlv {
        private static final String PREFERRED_TYPE = "prep_preferred_type";
        private static final String OTHER_SPECIFICATION = "prep_preferred_type_other_specification";
        private static final String VISIT_TYPE = "visit_type";
        private static final String PLACE = "place";
        private static final String KIDNEY_DISEASE = "kidney_disease";
        private static final String RECEIVED_RESULTS = "tested_received_results";
        private static final String CTC_ENROLLED = "prep_ctc_enrolled";
        private static final String CTC_ID = "prep_ctc_id";
        private static final String SIDE_EFFECTS = "prep_side_effects";
        private static final String OTHER_SIDE_EFFECT = "other_prep_side_effects";
        private static final String OTHER_STOPPING_REASON = "other_reason_stopping_prep";
        private static final String OTHER_EFFECT_CODE = "others";
        private static final List<String> VISIT_TYPE_CHOICES = Arrays.asList(
                "new_client", "returning_client", "transfer_in", "visited_another_facility");
        private static final Pattern NON_WHITESPACE = Pattern.compile("[^\\p{javaWhitespace}\\p{Z}\\u0085]");

        private final StyleSpan boldSpan = new StyleSpan(android.graphics.Typeface.BOLD);
        private final String memberId;

        private KvpPrEPMedicalHistoryActivityFlv(String memberId) {
            this.memberId = memberId;
        }

        @Override
        protected void processAncCard(String has_card, Context context) {
            // super.processAncCard(has_card, context);
            linearLayoutAncCard.setVisibility(View.GONE);
        }

        @Override
        protected void processHealthFacilityVisit(List<Map<String, String>> hf_visits, Context context) {
            //super.processHealthFacilityVisit(hf_visits, context);
        }

        @Override
        public void processViewData(List<Visit> visits, Context context) {

            if (visits.size() > 0) {
                int days = 0;
                List<LinkedHashMap<String, String>> hf_visits = new ArrayList<>();

                int x = 0;
                while (x < visits.size()) {
                    LinkedHashMap<String, String> visitDetails = new LinkedHashMap<>();

                    // the first object in this list is the days difference
                    if (x == 0) {
                        days = Days.daysBetween(new DateTime(visits.get(visits.size() - 1).getDate()), new DateTime()).getDays();
                    }

                    String[] visitTypeParams = {PLACE, VISIT_TYPE};
                    extractVisitDetails(visits, visitTypeParams, visitDetails, x, context);

                    String[] prepScreeningParams = {"diabetes", "blood_pressure", KIDNEY_DISEASE, ""};
                    extractVisitDetails(visits, prepScreeningParams, visitDetails, x, context);
                    String measuredWeight = getMeasuredWeight(visits.get(x));
                    if (measuredWeight != null) {
                        visitDetails.put(PrEPScreeningWeightCriterion.FIELD, measuredWeight);
                    }

                    String[] otherServicesParams = {"other_services_referrals_provided", "other_other_services_referrals_provided", "nephrotoxic_drugs", "tested_hbv", "hbv_results", "tested_hcv", "hcv_results", "tested_crcl", "crcl_results", "acute_hiv", "substantial_criteria", "should_initiate"};
                    if (isClientPrEPVisit(visits.get(x)) && visits.get(x).getVisitDetails() != null
                            && !visits.get(x).getVisitDetails().containsKey(PrEPScreeningWeightCriterion.FIELD)) {
                        List<String> codes = getSelectedCodes(visits.get(x), PrEPScreeningWeightCriterion.LEGACY_FIELD);
                        if (codes.size() == 1 && ("yes".equals(codes.get(0)) || "no".equals(codes.get(0)))) {
                            visitDetails.put(PrEPScreeningWeightCriterion.LEGACY_FIELD, codes.get(0));
                        }
                    }
                    extractVisitDetails(visits, otherServicesParams, visitDetails, x, context);

                    String[] prepInitiationServicesParams = {PrEPDirectHivStop.STATUS, PrEPDispensing.PILLS,
                            PrEPDispensing.DATE, PrEPDispensing.DAYS, "prep_adherence", "poor_prep_adherence_reason",
                            "other_poor_prep_adherence_reason", SIDE_EFFECTS, OTHER_SIDE_EFFECT,
                            PrEPDirectHivStop.REASON, OTHER_STOPPING_REASON, "next_visit_date"};
                    extractVisitDetails(visits, prepInitiationServicesParams, visitDetails, x, context);

                    String[] stiScreeningServicesParams = {"sti_screening", "treatment_provided"};
                    extractVisitDetails(visits, stiScreeningServicesParams, visitDetails, x, context);

                    String[] tbScreeningServicesParams = {"tb_screening"};
                    extractVisitDetails(visits, tbScreeningServicesParams, visitDetails, x, context);

                    String[] vmmcServicesParams = {"vmcc_provided"};
                    extractVisitDetails(visits, vmmcServicesParams, visitDetails, x, context);

                    String[] cervicalCancerScreeningServicesParams = {"cervical_cancer_screening"};
                    extractVisitDetails(visits, cervicalCancerScreeningServicesParams, visitDetails, x, context);

                    String[] clientStatusServicesParams = {"client_status", "other_kvp_category"};
                    extractVisitDetails(visits, clientStatusServicesParams, visitDetails, x, context);
                    
                    String[] nextAppointmentDateParams = {"next_visit_date"};
                    extractVisitDetails(visits, nextAppointmentDateParams, visitDetails, x, context);

                    hf_visits.add(visitDetails);

                    x++;
                }

                processLastVisit(days, context);
                processVisit(hf_visits, context, visits);
            }
        }

        private String getMeasuredWeight(Visit visit) {
            if (!Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT.equals(visit.getVisitType())
                    || StringUtils.isNotBlank(visit.getParentVisitID())
                    || StringUtils.isBlank(memberId) || !memberId.equals(visit.getBaseEntityId())
                    || StringUtils.isBlank(visit.getVisitId()) || visit.getVisitDetails() == null) {
                return null;
            }

            String field = PrEPScreeningWeightCriterion.FIELD;
            List<VisitDetail> weights = visit.getVisitDetails().get(field);
            if (weights == null || weights.size() != 1) {
                return null;
            }

            VisitDetail weight = weights.get(0);
            // The writer can leave the detail's client ID unset. Its visit ID links it to the client-owned row.
            if (weight == null || !field.equals(weight.getVisitKey())
                    || !visit.getVisitId().equals(weight.getVisitId())
                    || (StringUtils.isNotBlank(weight.getBaseEntityId()) && !memberId.equals(weight.getBaseEntityId()))) {
                return null;
            }

            String value = weight.getDetails();
            return PrEPScreeningWeightCriterion.evaluate(value) == PrEPScreeningWeightCriterion.Result.UNAVAILABLE_OR_INVALID
                    ? null : value;
        }

        private void extractVisitDetails(List<Visit> sourceVisits, String[] hf_params, LinkedHashMap<String, String> visitDetailsMap, int iteration, Context context) {
            // get the hf details
            Map<String, String> map = new HashMap<>();
            for (String param : hf_params) {
                try {
                    List<VisitDetail> details = sourceVisits.get(iteration).getVisitDetails().get(param);
                    map.put(param, getTexts(context, details));
                } catch (Exception e) {
                    e.printStackTrace();
                }

            }
            visitDetailsMap.putAll(map);
        }

        private void renderPreferredType(Visit visit, Context context, LinearLayout layout) {
            if (!isClientPrEPVisit(visit) || visit.getVisitDetails() == null) {
                return;
            }

            String preference = getSavedAnswer(visit, PREFERRED_TYPE);
            if (preference == null) {
                return;
            }
            int label;
            switch (preference) {
                case "oral_prep":
                    label = R.string.prep_history_preference_oral;
                    break;
                case "len_injection":
                    label = R.string.prep_history_preference_len;
                    break;
                case "other":
                    label = R.string.prep_history_preference_other;
                    break;
                default:
                    return;
            }
            addLiteralRow(context, layout, R.string.prep_history_preference_question, context.getString(label));
            if ("other".equals(preference)) {
                String specification = getSavedAnswer(visit, OTHER_SPECIFICATION);
                if (specification != null && NON_WHITESPACE.matcher(specification).find()) {
                    addLiteralRow(context, layout, R.string.prep_history_preference_specification, specification);
                }
            }
        }

        private boolean isClientPrEPVisit(Visit visit) {
            return Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT.equals(visit.getVisitType())
                    && StringUtils.isBlank(visit.getParentVisitID())
                    && StringUtils.isNotBlank(memberId) && memberId.equals(visit.getBaseEntityId())
                    && StringUtils.isNotBlank(visit.getVisitId()) && StringUtils.isNotBlank(visit.getFormSubmissionId());
        }

        private void renderDispensedMedicine(Visit visit, Context context, LinearLayout layout) {
            if (!isClientPrEPVisit(visit)) {
                return;
            }
            try {
                // Read the exact source event when available, including visits projected by sync.
                String rawCode = getRecordedAnswer(visit, PrEPDispensing.DRUG);
                String medicine = PrEPDispensing.clinicalMedicine(rawCode);
                if (StringUtils.isBlank(medicine)) {
                    return;
                }
                String label;
                switch (medicine) {
                    case PrEPDispensing.LEN:
                        label = context.getString(R.string.prep_history_dispensed_len);
                        break;
                    case "tdf_ftc":
                        label = "TDF/FTC";
                        break;
                    case "other_drugs":
                        label = context.getString(R.string.prep_history_dispensed_other);
                        break;
                    default:
                        label = medicine;
                        break;
                }
                addLiteralRow(context, layout, R.string.prep_prep_drug_offered, label);
                if ("other_drugs".equals(rawCode)) {
                    String specification = getRecordedAnswer(visit, PrEPDispensing.OTHER_DRUG);
                    if (StringUtils.isNotBlank(specification)) {
                        addLiteralRow(context, layout, R.string.prep_history_dispensed_specification, specification);
                    }
                }
            } catch (JSONException e) {
                Timber.w(e);
            }
        }

        private void renderNotInitiatedReasons(Visit visit, Context context, LinearLayout layout) {
            if (!isClientPrEPVisit(visit) || visit.getVisitDetails() == null) {
                return;
            }
            try {
                if (!"not_initiated".equals(getRecordedAnswer(visit, "prep_status"))) {
                    return;
                }
                String field = PrEPInitiationActionHelper.NOT_INITIATED_REASONS;
                List<String> saved = getSelectedCodes(visit, field);
                if (saved.isEmpty()) {
                    return;
                }
                Locale locale = "sw".equals(LangUtils.getLanguage(context)) ? new Locale("sw") : Locale.ROOT;
                ResourceBundle captions = ResourceBundle.getBundle("prep_initiation", locale);
                List<String> labels = new ArrayList<>();
                for (String code : PrEPInitiationActionHelper.NOT_INITIATED_REASON_OPTIONS) {
                    if (saved.contains(code)) {
                        labels.add(captions.getString(field + "_" + code));
                    }
                }
                if (!labels.isEmpty()) {
                    addLiteralRow(context, layout, captions.getString(field + "_prompt"), String.join("\n", labels));
                }
                if (saved.contains("other")) {
                    String otherField = PrEPInitiationActionHelper.NOT_INITIATED_OTHER_REASON;
                    String other = getRecordedAnswer(visit, otherField);
                    if (other != null && NON_WHITESPACE.matcher(other).find()) {
                        addLiteralRow(context, layout, captions.getString(otherField + "_hint"), other);
                    }
                }
            } catch (JSONException e) {
                Timber.w(e);
            }
        }

        private String getRecordedAnswer(Visit visit, String field) throws JSONException {
            if (StringUtils.isNotBlank(visit.getJson())) {
                return singleObservationValue(getProjectedObservation(visit, field), field);
            }
            return getSavedAnswer(visit, field);
        }

        private String getSavedAnswer(Visit visit, String field) {
            List<VisitDetail> details = visit.getVisitDetails() == null ? null : visit.getVisitDetails().get(field);
            if (details == null || details.size() != 1) {
                return null;
            }
            VisitDetail detail = details.get(0);
            if (!isSelectedDetail(visit, field, detail)) {
                return null;
            }

            // The flattened detail cannot distinguish a singleton containing commas from multiple values.
            try {
                JSONObject observation = StringUtils.isNotBlank(detail.getJsonDetails())
                        ? new JSONObject(detail.getJsonDetails()) : getProjectedObservation(visit, field);
                return singleObservationValue(observation, field);
            } catch (JSONException e) {
                return null;
            }
        }

        private boolean isSelectedDetail(Visit visit, String field, VisitDetail detail) {
            // A detail can omit its owner. The exact visit ID links it to the client-scoped row.
            return detail != null && field.equals(detail.getVisitKey()) && visit.getVisitId().equals(detail.getVisitId())
                    && (StringUtils.isBlank(detail.getBaseEntityId()) || memberId.equals(detail.getBaseEntityId()));
        }

        private String singleObservationValue(JSONObject observation, String field) {
            if (observation == null || !field.equals(observation.opt("formSubmissionField"))
                    || !field.equals(observation.opt("fieldCode"))) {
                return null;
            }
            JSONArray values = observation.optJSONArray("values");
            Object value = values != null && values.length() == 1 ? values.opt(0) : null;
            return value instanceof String ? (String) value : null;
        }

        private JSONObject getProjectedObservation(Visit visit, String field) throws JSONException {
            return getProjectedObservation(visit, field, false);
        }

        private JSONObject getProjectedObservation(Visit visit, String field, boolean rejectDuplicates) throws JSONException {
            // Sync projection can omit detail JSON while retaining the source event on the same visit row.
            if (StringUtils.isBlank(visit.getJson())) {
                return null;
            }
            JSONObject event = new JSONObject(visit.getJson());
            JSONArray observations = event.optJSONArray("obs");
            if (observations == null || !visit.getBaseEntityId().equals(event.opt("baseEntityId"))
                    || !visit.getFormSubmissionId().equals(event.opt("formSubmissionId"))
                    || !visit.getVisitType().equals(event.opt("eventType"))) {
                return null;
            }

            JSONObject match = null;
            for (int index = 0; index < observations.length(); index++) {
                JSONObject observation = observations.optJSONObject(index);
                if (observation != null && (field.equals(observation.opt("formSubmissionField"))
                        || field.equals(observation.opt("fieldCode")))) {
                    if (match != null) {
                        if (rejectDuplicates) {
                            throw new JSONException("Duplicate saved observation for " + field);
                        }
                        return null;
                    }
                    match = observation;
                }
            }
            return match;
        }

        private String savedVisitTitleKey(Visit visit) {
            if (isClientPrEPVisit(visit)) {
                try {
                    String status = savedTitleAnswer(visit, PrEPPreviousStart.STATUS);
                    if (status == null) {
                        // Older records may retain only one of the two Initiation radio fields.
                        String primary = savedTitleAnswer(visit, PrEPPreviousStart.PRIMARY_STATUS);
                        String alternate = savedTitleAnswer(visit, PrEPPreviousStart.ALTERNATE_STATUS);
                        if (primary != null && alternate == null) {
                            status = primary;
                        } else if (primary == null && (PrEPPreviousStart.RE_START.equals(alternate)
                                || PrEPPreviousStart.NOT_INITIATED.equals(alternate))) {
                            status = alternate;
                        }
                    }
                    if (PrEPPreviousStart.RE_START.equals(status)) {
                        return "restart_visit";
                    }
                    if ((PrEPPreviousStart.INITIATED.equals(status) || PrEPPreviousStart.NOT_INITIATED.equals(status))
                            && PrEPPreviousStart.NEW_CLIENT.equals(savedTitleAnswer(visit, VISIT_TYPE))) {
                        return "initial_visit";
                    }
                } catch (JSONException e) {
                    Timber.w(e);
                }
            }
            // Retain the existing heading when the saved visit cannot establish Initial or Re-start.
            return "follow_up_visit";
        }

        private String savedTitleAnswer(Visit visit, String field) throws JSONException {
            // The selected event takes precedence. Only an absent field can fall back to a legacy selector.
            if (StringUtils.isNotBlank(visit.getJson())) {
                JSONObject observation = getProjectedObservation(visit, field, true);
                return observation == null ? null : StringUtils.defaultString(singleObservationValue(observation, field));
            }
            List<VisitDetail> details = visit.getVisitDetails() == null ? null : visit.getVisitDetails().get(field);
            if (details == null || details.isEmpty()) {
                return null;
            }
            if (details.size() != 1 || !isSelectedDetail(visit, field, details.get(0))) {
                return "";
            }
            VisitDetail detail = details.get(0);
            return StringUtils.isBlank(detail.getJsonDetails()) ? StringUtils.trimToEmpty(detail.getDetails())
                    : StringUtils.defaultString(getSavedAnswer(visit, field));
        }

        private void addLiteralRow(Context context, LinearLayout layout, int title, String value) {
            addLiteralRow(context, layout, context.getString(title), value);
        }

        private void addLiteralRow(Context context, LinearLayout layout, String title, String value) {
            TextView row = new TextView(context);
            int padding = (int) (10 * context.getResources().getDisplayMetrics().density + 0.5f);
            row.setPadding(padding, 0, 0, 0);
            SpannableStringBuilder text = new SpannableStringBuilder();
            text.append(title, new StyleSpan(android.graphics.Typeface.BOLD),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE).append("\n").append(value).append("\n");
            row.setText(text);
            layout.addView(row, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        }

        private void processLastVisit(int days, Context context) {
            linearLayoutLastVisit.setVisibility(View.VISIBLE);
            if (days < 1) {
                customFontTextViewLastVisit.setText(org.smartregister.chw.core.R.string.less_than_twenty_four);
            } else {
                customFontTextViewLastVisit.setText(StringUtils.capitalize(MessageFormat.format(context.getString(org.smartregister.chw.core.R.string.days_ago), String.valueOf(days))));
            }
        }


        protected void processVisit(List<LinkedHashMap<String, String>> community_visits, Context context, List<Visit> visits) {
            if (community_visits != null && community_visits.size() > 0) {
                linearLayoutHealthFacilityVisit.setVisibility(View.VISIBLE);
                Locale locale = "sw".equals(LangUtils.getLanguage(context)) ? new Locale("sw") : Locale.ENGLISH;
                ResourceBundle history = ResourceBundle.getBundle("prep_history",
                        Locale.ENGLISH.equals(locale) ? Locale.ROOT : locale);
                DateFormat visitDateFormat = DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.LONG, locale);

                int latestPrEP = visits.size() - 1;
                while (latestPrEP >= 0 && !Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT
                        .equals(visits.get(latestPrEP).getVisitType())) {
                    latestPrEP--;
                }
                int x = 0;
                for (LinkedHashMap<String, String> vals : community_visits) {
                    View view = inflater.inflate(R.layout.medical_history_visit, null);
                    TextView tvTitle = view.findViewById(R.id.title);
                    View edit = view.findViewById(R.id.textview_edit);
                    LinearLayout visitDetailsLayout = view.findViewById(R.id.visit_details_layout);

                    Visit selected = visits.get(x);
                    if (Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT.equals(selected.getVisitType())) {
                        String visitTitle = history.getString(savedVisitTitleKey(selected));
                        tvTitle.setText(selected.getDate() == null ? visitTitle
                                : visitTitle + " " + visitDateFormat.format(selected.getDate()));
                    } else {
                        tvTitle.setText(selected.getVisitType() + " " + selected.getDate());
                    }

                    org.smartregister.chw.kvp.domain.Visit directStop = selectedDirectStop(selected);
                    if (x == latestPrEP && directStop == null) {
                        edit.setVisibility(View.VISIBLE);
                        edit.setOnClickListener(view1 -> ((PrEPMedicalHistoryActivity) context).editVisit(selected));
                    }

                    renderPreferredType(selected, context, visitDetailsLayout);
                    renderDispensedMedicine(selected, context, visitDetailsLayout);
                    renderNotInitiatedReasons(selected, context, visitDetailsLayout);
                    renderExactPrEPDetails(selected, context, visitDetailsLayout);
                    renderRecordedCreatinine(selected, context, visitDetailsLayout);
                    renderScreeningHiv(selected, context, visitDetailsLayout, locale, history);
                    if (directStop != null && PrEPDirectHivStop.matchesSaved(directStop, directStop.getVisitDetails(),
                            PrEPScreeningHivHistory.clinicDay())) {
                        addLiteralRow(context, visitDetailsLayout,
                                historyCaption(context, PrEPDirectHivStop.STATUS, locale, history),
                                context.getString(R.string.prep_direct_hiv_stop));
                        vals.remove(PrEPDirectHivStop.STATUS);
                        vals.remove(PrEPDirectHivStop.REASON);
                    }

                    for (LinkedHashMap.Entry<String, String> entry : vals.entrySet()) {
                        TextView visitDetailTv = new TextView(context);
                        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams
                                ((int) LinearLayout.LayoutParams.MATCH_PARENT, (int) LinearLayout.LayoutParams.WRAP_CONTENT);

                        visitDetailTv.setLayoutParams(params);
                        float scale = context.getResources().getDisplayMetrics().density;
                        int dpAsPixels = (int) (10 * scale + 0.5f);
                        visitDetailTv.setPadding(dpAsPixels, 0, 0, 0);
                        visitDetailsLayout.addView(visitDetailTv);


                        try {
                            String field = entry.getKey();
                            String title = historyCaption(context, field, locale, history);
                            if (title != null && !renderLocalizedPrEPAnswer(selected, context, visitDetailTv,
                                    field, title, entry.getValue(), locale)) {
                                evaluateView(context, vals, visitDetailTv, field, title, "");
                            }
                        } catch (Exception e) {
                            Timber.e(e);
                        }
                    }
                    linearLayoutHealthFacilityVisitDetails.addView(view, 0);

                    x++;
                }
            }
        }

        private String historyCaption(Context context, String field, Locale locale, ResourceBundle history) {
            switch (field) {
                case PrEPDirectHivStop.STATUS:
                    return ResourceBundle.getBundle("prep_initiation", locale).getString("prep_status_prompt");
                case PLACE:
                    return ResourceBundle.getBundle("prep_visit_type", locale).getString("service_provision_site");
                case "acute_hiv":
                    if (history.containsKey("acute_hiv")) {
                        return history.getString("acute_hiv");
                    }
                    return ResourceBundle.getBundle("prep_screening", locale).getString("prep_acute_hiv");
                case KIDNEY_DISEASE:
                case "nephrotoxic_drugs":
                    return ResourceBundle.getBundle("prep_screening", locale).getString("prep_" + field);
                case "tested_hbv":
                    return ResourceBundle.getBundle("prep_screening", locale).getString("prep_hbv_tested");
                case "tested_hcv":
                    return ResourceBundle.getBundle("prep_screening", locale).getString("prep_hcv_tested");
                case "tested_crcl":
                    return ResourceBundle.getBundle("prep_screening", locale).getString("prep_tested_serum_creatinine");
                case PrEPScreeningWeightCriterion.FIELD:
                    return context.getString(R.string.prep_client_weight);
                default:
                    int resource = context.getResources().getIdentifier(
                            "prep_" + field, "string", context.getPackageName());
                    return resource == 0 ? null : context.getString(resource);
            }
        }

        private void renderScreeningHiv(Visit visit, Context context, LinearLayout layout,
                                        Locale locale, ResourceBundle history) {
            if (!isClientPrEPVisit(visit)) {
                return;
            }
            // History groups details by visit ID, which is reused when the submission changes.
            if (StringUtils.isBlank(visit.getJson()) && (visit.getVisitDetails() == null
                    || !visit.getVisitDetails().containsKey(PrEPScreeningHivHistory.TESTING)
                    || KvpLibrary.getInstance().visitRepository().getPrEPVisit(
                            memberId, visit.getVisitId(), visit.getFormSubmissionId()) == null)) {
                return;
            }
            try {
                String testing = getRecordedAnswer(visit, PrEPScreeningHivHistory.TESTING);
                if (!StringUtils.equalsAny(testing, RECEIVED_RESULTS,
                        "not_tested", "refused_testing", "refused_results")) {
                    return;
                }
                ResourceBundle screening = ResourceBundle.getBundle("prep_screening", locale);
                addLiteralRow(context, layout, screening.getString(PrEPScreeningHivHistory.TESTING),
                        screening.getString("prep_hiv_" + testing));
                if (!RECEIVED_RESULTS.equals(testing)) {
                    return;
                }

                String result = getRecordedAnswer(visit, PrEPScreeningHivHistory.RESULT);
                if (!StringUtils.equalsAny(result, "positive", "negative", "indeterminate")) {
                    return;
                }
                addLiteralRow(context, layout, history.getString(PrEPScreeningHivHistory.RESULT),
                        screening.getString("prep_hiv_" + result));
                if (!"positive".equals(result)) {
                    return;
                }

                String enrolled = getRecordedAnswer(visit, CTC_ENROLLED);
                if (!StringUtils.equalsAny(enrolled, "yes", "no")) {
                    return;
                }
                addLiteralRow(context, layout, screening.getString(CTC_ENROLLED),
                        screening.getString("prep_hiv_" + enrolled));
                if ("yes".equals(enrolled)) {
                    String id = getRecordedAnswer(visit, CTC_ID);
                    if (id != null && NON_WHITESPACE.matcher(id).find()) {
                        addLiteralRow(context, layout, history.getString(CTC_ID), id);
                    }
                }
            } catch (JSONException e) {
                Timber.w(e);
            }
        }

        private org.smartregister.chw.kvp.domain.Visit selectedDirectStop(Visit displayed) {
            if (!isClientPrEPVisit(displayed) || !PrEPDirectHivStop.hasMarker(displayed.getJson())) {
                return null;
            }
            org.smartregister.chw.kvp.KvpLibrary library = org.smartregister.chw.kvp.KvpLibrary.getInstance();
            org.smartregister.chw.kvp.domain.Visit exact = library.visitRepository().getPrEPVisit(
                    memberId, displayed.getVisitId(), displayed.getFormSubmissionId());
            if (!PrEPDirectHivStop.isRecorded(exact)) {
                return null;
            }
            exact.setVisitDetails(org.smartregister.chw.kvp.util.VisitUtils.getVisitGroups(
                    library.visitDetailsRepository().getPrEPVisitDetails(exact.getVisitId())));
            return exact;
        }

        private void renderRecordedCreatinine(Visit selected, Context context, LinearLayout layout) {
            if (!isClientPrEPVisit(selected) || selected.getDate() == null || selected.getJson() == null
                    || !selected.getJson().contains(PrEPCreatinineCapture.CLEARANCE)) {
                return;
            }
            PrEPCreatinineRestrictionEvidence.Measurement result = PrEPCreatinineRestrictionEvidence.selectedHistory(
                    KvpLibrary.getInstance().visitRepository(), memberId, selected.getVisitId(),
                    selected.getFormSubmissionId(), selected.getDate().getTime());
            if (result == null) {
                return;
            }
            try {
                JSONObject labels = new JSONObject().put("properties_file_name", "prep_screening")
                        .put("result", "{{prep_crcl_result}}").put("date", "{{prep_crcl_collection_day}}")
                        .put("serum", "{{prep_crcl_serum_value}}").put("resultDate", "{{prep_crcl_result_day}}");
                JSONObject localized = new JSONObject(com.vijay.jsonwizard.utils.NativeFormLangUtils
                        .getTranslatedString(labels.toString(), context));
                addLiteralRow(context, layout, localized.getString("result"),
                        context.getString(R.string.prep_creatinine_clearance_label, result.result.displayedClearance()));
                String reading = result.result.serumReading();
                if (reading != null) {
                    addLiteralRow(context, layout, localized.getString("serum"), reading);
                }
                if (result.collectionDay != null) {
                    addLiteralRow(context, layout, localized.getString("date"),
                            org.joda.time.format.DateTimeFormat.forPattern("dd-MM-yyyy").print(result.collectionDay));
                }
                if (result.resultDay != null) {
                    addLiteralRow(context, layout, localized.getString("resultDate"),
                            org.joda.time.format.DateTimeFormat.forPattern("dd-MM-yyyy").print(result.resultDay));
                }
            } catch (JSONException e) {
                Timber.w(e);
            }
        }

        private void renderExactPrEPDetails(Visit displayed, Context context, LinearLayout layout) {
            if (!isClientPrEPVisit(displayed) || displayed.getJson() == null
                    || !displayed.getJson().contains(PrEPSuppliedAppointment.ELAPSED_ADMISSION)
                            && !displayed.getJson().contains(PrEPScreeningKidneyTreatment.FIELD)) {
                return;
            }
            org.smartregister.chw.kvp.KvpLibrary library = org.smartregister.chw.kvp.KvpLibrary.getInstance();
            org.smartregister.chw.kvp.domain.Visit exact = library.visitRepository().getPrEPVisit(
                    memberId, displayed.getVisitId(), displayed.getFormSubmissionId());
            if (exact == null) {
                return;
            }
            exact.setVisitDetails(org.smartregister.chw.kvp.util.VisitUtils.getVisitGroups(
                    library.visitDetailsRepository().getPrEPVisitDetails(exact.getVisitId())));
            PrEPSuppliedAppointment elapsed = PrEPSuppliedAppointment.readElapsedHistory(exact);
            if (elapsed != null) {
                addLiteralRow(context, layout, R.string.prep_original_appointment_window,
                        context.getString(R.string.prep_original_appointment_window_dates,
                                PrEPSuppliedAppointment.format(elapsed.getOriginalWindowStart()),
                                PrEPSuppliedAppointment.format(elapsed.getOriginalWindowEnd())));
            }
            String kidney = PrEPScreeningKidneyTreatment.readRecordedChoice(exact);
            if (kidney != null) {
                try {
                    JSONObject labels = new JSONObject().put("properties_file_name", "prep_screening")
                            .put("title", "{{prep_kidney_disease_treatment}}")
                            .put("answer", "{{prep_diabetes_" + kidney + "}}");
                    JSONObject localized = new JSONObject(com.vijay.jsonwizard.utils.NativeFormLangUtils
                            .getTranslatedString(labels.toString(), context));
                    addLiteralRow(context, layout, localized.getString("title"), localized.getString("answer"));
                } catch (JSONException e) {
                    Timber.w(e);
                }
            }
        }

        private boolean renderLocalizedPrEPAnswer(Visit visit, Context context, TextView row, String field,
                                                  String title, String previousText, Locale locale) {
            boolean visitType = VISIT_TYPE.equals(field);
            boolean place = PLACE.equals(field);
            boolean kidneyDisease = KIDNEY_DISEASE.equals(field);
            boolean otherSideEffect = OTHER_SIDE_EFFECT.equals(field);
            boolean literalField = otherSideEffect || OTHER_STOPPING_REASON.equals(field);
            if (!visitType && !place && !kidneyDisease && !literalField && !SIDE_EFFECTS.equals(field)
                    && !PrEPDirectHivStop.STATUS.equals(field) && !PrEPDirectHivStop.REASON.equals(field)) {
                return false;
            }
            if (!Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT.equals(visit.getVisitType())
                    || StringUtils.isNotBlank(visit.getParentVisitID()) || StringUtils.isBlank(memberId)
                    || !memberId.equals(visit.getBaseEntityId())
                    || StringUtils.isBlank(visit.getVisitId()) || visit.getVisitDetails() == null) {
                return false;
            }
            if (literalField) {
                if (otherSideEffect && !getSelectedCodes(visit, SIDE_EFFECTS).contains(OTHER_EFFECT_CODE)) {
                    return false;
                }
                String literal = getLiteralAnswer(visit, field);
                if (literal == null || !NON_WHITESPACE.matcher(literal).find()) {
                    return false;
                }
                row.setText(historyRowTitle(title).append(literal).append("\n"));
                return true;
            }

            List<String> codes = getSelectedCodes(visit, field);
            if (codes.isEmpty()) {
                return false;
            }
            String bundle = "prep_initiation";
            if (visitType || place) {
                bundle = "prep_visit_type";
            } else if (kidneyDisease) {
                bundle = "prep_screening";
            }
            ResourceBundle captions = ResourceBundle.getBundle(bundle, locale);
            String[] previousValues = StringUtils.split(previousText, ',');
            SpannableStringBuilder text = historyRowTitle(title);
            boolean localized = false;
            for (int index = 0; index < codes.size(); index++) {
                String code = codes.get(index);
                String key = historyAnswerKey(field, code);
                boolean known = key != null && captions.containsKey(key);
                String value;
                if (known) {
                    value = captions.getString(key);
                    localized = true;
                } else {
                    String fallback = previousValues != null && previousValues.length == codes.size()
                            ? previousValues[index].trim() : code;
                    value = getStringResource(context, "", fallback);
                }
                if (codes.size() > 1) {
                    text.append(value + "\n", new BulletSpan(10), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else {
                    text.append(value).append("\n");
                }
            }
            if (localized) {
                row.setText(text);
            }
            return localized;
        }

        private String historyAnswerKey(String field, String code) {
            switch (field) {
                case VISIT_TYPE:
                    return VISIT_TYPE_CHOICES.contains(code) ? code : null;
                case PLACE:
                    return "facility".equals(code) || "community_outreach".equals(code) ? code : null;
                case KIDNEY_DISEASE:
                    return "treated".equals(code) || "not_treated".equals(code) || "no_disease".equals(code)
                            ? "prep_kidney_disease_" + code : null;
                default:
                    return "prompt".equals(code) ? null : field + "_" + code;
            }
        }

        private List<String> getSelectedCodes(Visit visit, String field) {
            List<String> codes = new ArrayList<>();
            List<VisitDetail> details = visit.getVisitDetails().get(field);
            if (details == null) {
                return codes;
            }
            for (VisitDetail detail : details) {
                if (!isSelectedDetail(visit, field, detail)) {
                    continue;
                }
                JSONArray values = getSelectedChoiceValues(visit, field, detail, details.size() == 1);
                if (values != null) {
                    for (int index = 0; index < values.length(); index++) {
                        Object value = values.opt(index);
                        if (value instanceof String && StringUtils.isNotBlank((String) value)) {
                            codes.add(((String) value).trim());
                        }
                    }
                } else if (StringUtils.isNotBlank(detail.getDetails())) {
                    // Older rows may retain only the flattened, comma-separated codes.
                    for (String value : detail.getDetails().split(",")) {
                        if (StringUtils.isNotBlank(value)) {
                            codes.add(value.trim());
                        }
                    }
                }
            }
            return codes;
        }

        private JSONArray getSelectedChoiceValues(Visit visit, String field, VisitDetail detail, boolean singleDetail) {
            try {
                JSONObject observation = null;
                if (StringUtils.isNotBlank(detail.getJsonDetails())) {
                    observation = new JSONObject(detail.getJsonDetails());
                } else if (singleDetail && isClientPrEPVisit(visit)) {
                    observation = getProjectedObservation(visit, field);
                }
                if (observation != null && field.equals(observation.opt("formSubmissionField"))
                        && field.equals(observation.opt("fieldCode"))) {
                    return observation.optJSONArray("values");
                }
            } catch (JSONException e) {
                Timber.w(e);
            }
            return null;
        }

        private String getLiteralAnswer(Visit visit, String field) {
            String literal = isClientPrEPVisit(visit) ? getSavedAnswer(visit, field) : null;
            List<VisitDetail> details = visit.getVisitDetails().get(field);
            if (literal == null && StringUtils.isBlank(visit.getJson()) && details != null && details.size() == 1) {
                VisitDetail detail = details.get(0);
                if (isSelectedDetail(visit, field, detail) && StringUtils.isBlank(detail.getJsonDetails())) {
                    return detail.getDetails();
                }
            }
            return literal;
        }

        private SpannableStringBuilder historyRowTitle(String title) {
            return new SpannableStringBuilder()
                    .append(title, boldSpan, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE).append("\n");
        }

        private void evaluateView(Context context, Map<String, String> vals, TextView tv, String valueKey, String title, String valuePrefixInStringResources) {
            if (StringUtils.isNotBlank(getMapValue(vals, valueKey))) {
                SpannableStringBuilder spannableStringBuilder = historyRowTitle(title);

                String stringValue = getMapValue(vals, valueKey);
                String[] stringValueArray;
                if (PrEPScreeningWeightCriterion.FIELD.equals(valueKey)) {
                    spannableStringBuilder.append(stringValue).append("\n");
                } else if (PrEPScreeningWeightCriterion.LEGACY_FIELD.equals(valueKey)) {
                    Locale locale = "sw".equals(LangUtils.getLanguage(context)) ? new Locale("sw") : Locale.ROOT;
                    String answer = ResourceBundle.getBundle("prep_screening", locale).getString("prep_hiv_" + stringValue);
                    spannableStringBuilder.append(answer).append("\n");
                } else if (stringValue.contains(",")) {
                    stringValueArray = stringValue.split(",");
                    for (String value : stringValueArray) {
                        spannableStringBuilder.append(getStringResource(context, valuePrefixInStringResources, value.trim()) + "\n", new BulletSpan(10), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                } else {
                    spannableStringBuilder.append(getStringResource(context, valuePrefixInStringResources, stringValue)).append("\n");
                }
                tv.setText(spannableStringBuilder);
            } else {
                tv.setVisibility(View.GONE);
            }
        }


        private String getMapValue(Map<String, String> map, String key) {
            if (map.containsKey(key)) {
                return map.get(key);
            }
            return "";
        }

        private String getStringResource(Context context, String prefix, String resourceName) {
            int resourceId = context.getResources().
                    getIdentifier(prefix + resourceName.trim(), "string", context.getPackageName());
            try {
                return context.getString(resourceId);
            } catch (Exception e) {
                Timber.e(e);
                return prefix + resourceName;
            }
        }
    }
}
