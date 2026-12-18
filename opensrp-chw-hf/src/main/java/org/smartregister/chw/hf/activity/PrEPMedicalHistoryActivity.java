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

import androidx.core.view.ViewCompat;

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
import org.smartregister.chw.hf.utils.MarpVisitHistory;
import org.smartregister.chw.hf.utils.VisitHistoryDate;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.util.LangUtils;

import java.text.DateFormat;
import java.text.MessageFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.TimeZone;
import java.util.stream.Collectors;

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
        private static final String VISIT_TYPE = "visit_type";
        private static final String PLACE = "place";
        private static final String KIDNEY_DISEASE = "kidney_disease";
        private static final String SIDE_EFFECTS = "prep_side_effects";
        private static final String OTHER_SIDE_EFFECT = "other_prep_side_effects";
        private static final String OTHER_STOPPING_REASON = "other_reason_stopping_prep";

        private static final List<String> LEGACY_MARP_SERVICES = List.of("sti_screening", "treatment_provided",
                "tb_screening", "vmcc_provided", "cervical_cancer_screening", "client_status", "other_kvp_category",
                "other_services_referrals_provided", "other_other_services_referrals_provided");

        private static final List<String> LEGACY_VISIT_FIELDS = List.of(
                PLACE, VISIT_TYPE, "diabetes", "blood_pressure", KIDNEY_DISEASE,
                "other_services_referrals_provided", "other_other_services_referrals_provided", "nephrotoxic_drugs",
                "tested_hbv", "hbv_results", "tested_hcv", "hcv_results", "tested_crcl", "crcl_results", "acute_hiv",
                "substantial_criteria", "should_initiate", PrEPDirectHivStop.STATUS, PrEPDispensing.PILLS,
                PrEPDispensing.DATE, PrEPDispensing.DAYS, "prep_adherence", "poor_prep_adherence_reason",
                "other_poor_prep_adherence_reason", SIDE_EFFECTS, OTHER_SIDE_EFFECT, PrEPDirectHivStop.REASON,
                OTHER_STOPPING_REASON, PrEPHistoryAnswers.APPOINTMENT, "sti_screening", "treatment_provided",
                "tb_screening", "vmcc_provided", "cervical_cancer_screening", "client_status", "other_kvp_category");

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

            if (!visits.isEmpty()) {
                int days = Days.daysBetween(new DateTime(visits.get(visits.size() - 1).getDate()),
                        new DateTime()).getDays();
                processLastVisit(days, context);
                processVisit(context, visits);
            }
        }

        private boolean canReadPrEPAnswers(Visit visit) {
            return Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT.equals(visit.getVisitType())
                    && StringUtils.isBlank(visit.getParentVisitID())
                    && StringUtils.isNotBlank(memberId) && memberId.equals(visit.getBaseEntityId())
                    && StringUtils.isNotBlank(visit.getVisitId())
                    && (StringUtils.isNotBlank(visit.getFormSubmissionId()) || StringUtils.isBlank(visit.getJson()));
        }

        private boolean isClientPrEPVisit(Visit visit) {
            return canReadPrEPAnswers(visit) && StringUtils.isNotBlank(visit.getFormSubmissionId());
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
                    String status = savedStatus(visit);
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

        private String savedStatus(Visit visit) throws JSONException {
            String status = savedTitleAnswer(visit, PrEPPreviousStart.STATUS);
            if (status != null) {
                return status;
            }
            String primary = savedTitleAnswer(visit, PrEPPreviousStart.PRIMARY_STATUS);
            String alternate = savedTitleAnswer(visit, PrEPPreviousStart.ALTERNATE_STATUS);
            if (primary != null && alternate == null) {
                return primary;
            }
            return primary == null && (PrEPPreviousStart.RE_START.equals(alternate)
                    || PrEPPreviousStart.NOT_INITIATED.equals(alternate)) ? alternate : null;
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
            SpannableStringBuilder text = new SpannableStringBuilder();
            text.append(title, new StyleSpan(android.graphics.Typeface.BOLD),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE).append("\n").append(value).append("\n");
            addHistoryText(context, layout, text);
        }

        private void addHistoryText(Context context, LinearLayout layout, CharSequence text) {
            TextView row = new TextView(context);
            int padding = Math.round(10 * context.getResources().getDisplayMetrics().density);
            row.setPadding(padding, 0, 0, 0);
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


        private void processVisit(Context context, List<Visit> visits) {
            linearLayoutHealthFacilityVisit.setVisibility(View.VISIBLE);
            Locale locale = "sw".equals(LangUtils.getLanguage(context)) ? new Locale("sw") : Locale.ENGLISH;
            ResourceBundle history = ResourceBundle.getBundle("prep_history",
                    Locale.ENGLISH.equals(locale) ? Locale.ROOT : locale);
            TimeZone clinicZone = TimeZone.getTimeZone("Africa/Dar_es_Salaam");
            DateFormat visitDateFormat = new SimpleDateFormat("dd-MM-yyyy", Locale.ROOT);
            DateFormat visitTimeFormat = new SimpleDateFormat("HH:mm", Locale.ROOT);
            visitDateFormat.setTimeZone(clinicZone);
            visitTimeFormat.setTimeZone(clinicZone);

            Map<String, JSONArray> forms = PrEPHistoryAnswers.forms(context);
            MarpVisitHistory marpCaptions = new MarpVisitHistory(context, locale,
                    name -> PrEPHistoryAnswers.readForm(context, name));
            int latestPrEP = visits.size() - 1;
            while (latestPrEP >= 0 && !Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT
                    .equals(visits.get(latestPrEP).getVisitType())) {
                latestPrEP--;
            }
            for (int x = 0; x < visits.size(); x++) {
                View view = inflater.inflate(R.layout.medical_history_visit, null);
                TextView tvTitle = view.findViewById(R.id.title);
                View edit = view.findViewById(R.id.textview_edit);
                LinearLayout visitDetailsLayout = view.findViewById(R.id.visit_details_layout);

                Visit selected = visits.get(x);
                tvTitle.setText(visitTitle(selected, history, visitDateFormat, visitTimeFormat));

                org.smartregister.chw.kvp.domain.Visit directStop = selectedDirectStop(selected);
                if (x == latestPrEP && directStop == null) {
                    edit.setVisibility(View.VISIBLE);
                    edit.setOnClickListener(view1 -> ((PrEPMedicalHistoryActivity) context).editVisit(selected));
                }

                if (canReadPrEPAnswers(selected)) {
                    renderGroupedVisit(selected, directStop, context, visitDetailsLayout, locale, history, forms, marpCaptions);
                } else if (!Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT.equals(selected.getVisitType())
                        || StringUtils.isNotBlank(selected.getParentVisitID())) {
                    renderLegacyVisit(selected, context, visitDetailsLayout, locale, history, forms, marpCaptions);
                }
                linearLayoutHealthFacilityVisitDetails.addView(view, 0);
            }
        }

        private String visitTitle(Visit selected, ResourceBundle history,
                                  DateFormat visitDateFormat, DateFormat visitTimeFormat) {
            String visitTitle = Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT.equals(selected.getVisitType())
                    ? history.getString(savedVisitTitleKey(selected)) : selected.getVisitType();
            return selected.getDate() == null ? visitTitle
                    : visitTitle + " " + visitDateFormat.format(selected.getDate())
                    + " " + visitTimeFormat.format(selected.getDate());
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

        private boolean canReadLegacyHiv(Visit visit) {
            return isClientPrEPVisit(visit) && StringUtils.isBlank(visit.getJson())
                    && visit.getVisitDetails() != null
                    && visit.getVisitDetails().containsKey(PrEPScreeningHivHistory.TESTING)
                    && KvpLibrary.getInstance().visitRepository().getPrEPVisit(
                            memberId, visit.getVisitId(), visit.getFormSubmissionId()) != null;
        }

        private String displayStatus(Visit visit) {
            try {
                return savedStatus(visit);
            } catch (JSONException e) {
                // A conflicting status must not affect other independently recorded answers.
                return null;
            }
        }

        private void renderGroupedVisit(Visit visit, org.smartregister.chw.kvp.domain.Visit directStop,
                                        Context context, LinearLayout layout, Locale locale, ResourceBundle history,
                                        Map<String, JSONArray> forms, MarpVisitHistory marpCaptions) {
            try {
                boolean legacyHiv = canReadLegacyHiv(visit);
                String status = displayStatus(visit);
                PrEPHistoryAnswers answers = new PrEPHistoryAnswers(visit, status, legacyHiv);
                answers.loadLinkedAnswers(context, forms);
                boolean stopped = directStop != null && PrEPDirectHivStop.matchesSaved(
                        directStop, directStop.getVisitDetails(), PrEPScreeningHivHistory.clinicDay());
                boolean hasCapturedCreatinine = visit.getJson() != null
                        && visit.getJson().contains(PrEPCreatinineCapture.CLEARANCE);
                PrEPCreatinineRestrictionEvidence.Measurement creatinine = hasCapturedCreatinine
                        ? recordedCreatinine(visit) : null;
                org.smartregister.chw.kvp.domain.Visit exact = visitWithSpecialHistory(visit);

                SpecialHistory evidence = new SpecialHistory(creatinine, hasCapturedCreatinine, exact, stopped);

                renderHistoryForms(answers, evidence, context, layout, locale, history, forms, marpCaptions);
            } catch (JSONException e) {
                Timber.w(e);
            }
        }

        private void renderHistoryForms(PrEPHistoryAnswers answers, SpecialHistory evidence, Context context,
                LinearLayout layout, Locale locale, ResourceBundle history, Map<String, JSONArray> forms,
                MarpVisitHistory marpCaptions) throws JSONException {
            for (String form : PrEPHistoryAnswers.FORMS) {
                JSONArray fields = forms.get(form);
                if (fields == null || PrEPHistoryAnswers.OTHER_SERVICES.equals(form)
                        && !answers.includesOtherServices()) {
                    continue;
                }
                int start = layout.getChildCount();
                ResourceBundle captions = PrEPHistoryAnswers.bundle(form, locale);
                boolean hasAppointmentField = renderHistoryFields(fields, form, answers, evidence, context,
                        layout, history, captions);
                if (!hasAppointmentField && PrEPHistoryAnswers.OTHER_SERVICES.equals(form)
                        && answers.asked(form, PrEPHistoryAnswers.APPOINTMENT)) {
                    // A previously saved Other Services date remains visible after its widget is removed.
                    String date = answers.displayedDate(PrEPHistoryAnswers.APPOINTMENT);
                    if (StringUtils.isNotBlank(date)) {
                        addLiteralRow(context, layout, R.string.prep_next_visit_date, date);
                    }
                }
                if (PrEPHistoryAnswers.OTHER_SERVICES.equals(form)) {
                    renderLegacyServices(answers, context, layout, marpCaptions);
                }
                addHistoryHeading(context, layout, history, form, start);
            }
        }

        private boolean renderHistoryFields(JSONArray fields, String form, PrEPHistoryAnswers answers,
                SpecialHistory evidence, Context context, LinearLayout layout, ResourceBundle history, ResourceBundle captions)
                throws JSONException {
            boolean hasAppointmentField = false;
            for (int i = 0; i < fields.length(); i++) {
                JSONObject field = fields.getJSONObject(i);
                String key = field.optString("key");
                hasAppointmentField |= PrEPHistoryAnswers.APPOINTMENT.equals(key);
                // Corrections preserve earlier observations, including specimen evidence, for other views.
                if (answers.hiddenByPositiveResult(form, key)) {
                    continue;
                }
                if (renderSpecialHistoryField(key, form, answers, evidence, context, layout, captions)) {
                    continue;
                }
                if (PrEPHistoryAnswers.isQuestion(field) && answers.asked(form, key)) {
                    renderFormAnswer(field, answers, context, layout, history, captions);
                }
            }
            return hasAppointmentField;
        }

        private void addHistoryHeading(Context context, LinearLayout layout, ResourceBundle history, String form,
                                       int start) {
            if (layout.getChildCount() > start) {
                TextView heading = new TextView(context);
                heading.setText(history.getString(form + "_heading"));
                heading.setTypeface(null, android.graphics.Typeface.BOLD);
                int padding = Math.round(10 * context.getResources().getDisplayMetrics().density);
                heading.setPadding(padding, padding, padding, padding / 2);
                ViewCompat.setAccessibilityHeading(heading, true);
                layout.addView(heading, start, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            }
        }

        private void renderFormAnswer(JSONObject field, PrEPHistoryAnswers answers, Context context,
                                      LinearLayout layout, ResourceBundle history, ResourceBundle captions) {
            String key = field.optString("key");
            String title = PrEPHistoryAnswers.caption(field, captions);
            if (answers.usesLegacyCardLayout()) {
                int legacyTitle = legacyHistoryTitle(key);
                if (legacyTitle != 0) {
                    title = context.getString(legacyTitle);
                }
            }
            List<String> labels = answers.labels(field, captions);
            if (PrEPDispensing.DRUG.equals(key)) {
                String medicine = PrEPDispensing.clinicalMedicine(answers.answer(key));
                if (PrEPDispensing.LEN.equals(medicine)) {
                    labels = List.of(context.getString(R.string.prep_history_dispensed_len));
                }
            } else if ("crcl_results".equals(key) && answers.usesLegacyCardLayout() && !labels.isEmpty()) {
                title = context.getString(R.string.prep_crcl_results);
                if (!"sw".equals(LangUtils.getLanguage(context))) {
                    // The old English History card included guidance beside these two result categories.
                    String category = answers.answer(key);
                    if ("less_than_60".equals(category)) {
                        labels = List.of(context.getString(R.string.less_than_60));
                    } else if ("greater_than_60".equals(category)) {
                        labels = List.of(context.getString(R.string.greater_than_60));
                    }
                }
            } else if (history.containsKey(key)) {
                // Preserve the History captions established by the HIV/CTC and acute-HIV fixes.
                title = history.getString(key);
            }
            if (StringUtils.isNotBlank(title) && !labels.isEmpty()) {
                if (labels.size() == 1) {
                    addLiteralRow(context, layout, title, labels.get(0));
                } else {
                    SpannableStringBuilder text = historyRowTitle(title);
                    for (String label : labels) {
                        text.append(label + "\n", new BulletSpan(10), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    addHistoryText(context, layout, text);
                }
            }
        }

        private int legacyHistoryTitle(String key) {
            switch (key) {
                case VISIT_TYPE:
                    return R.string.prep_visit_type;
                case PrEPDispensing.DRUG:
                    return R.string.prep_prep_drug_offered;
                case PrEPDispensing.OTHER_DRUG:
                    return R.string.prep_history_dispensed_specification;
                case SIDE_EFFECTS:
                    return R.string.prep_prep_side_effects;
                case OTHER_SIDE_EFFECT:
                    return R.string.prep_other_prep_side_effects;
                case PrEPDirectHivStop.REASON:
                    return R.string.prep_reasons_stopping_prep;
                case OTHER_STOPPING_REASON:
                    return R.string.prep_other_reason_stopping_prep;
                case PrEPHistoryAnswers.APPOINTMENT:
                    return R.string.prep_next_visit_date;
                default:
                    return 0;
            }
        }

        private static final class SpecialHistory {
            private final PrEPCreatinineRestrictionEvidence.Measurement creatinine;
            private final boolean hasCapturedCreatinine;
            private final org.smartregister.chw.kvp.domain.Visit exact;
            private final boolean stopped;

            private SpecialHistory(PrEPCreatinineRestrictionEvidence.Measurement creatinine, boolean hasCapturedCreatinine,
                                   org.smartregister.chw.kvp.domain.Visit exact, boolean stopped) {
                this.creatinine = creatinine;
                this.hasCapturedCreatinine = hasCapturedCreatinine;
                this.exact = exact;
                this.stopped = stopped;
            }
        }

        private boolean returnedClearance(PrEPHistoryAnswers answers) {
            return "yes".equals(answers.answer("tested_crcl")) && "yes".equals(answers.answer("crcl_result_given"))
                    && !answers.answer(PrEPCreatinineCapture.CLEARANCE).isEmpty();
        }

        private boolean renderSpecialHistoryField(String key, String form, PrEPHistoryAnswers answers,
                SpecialHistory evidence, Context context, LinearLayout layout, ResourceBundle captions) {
            PrEPCreatinineRestrictionEvidence.Measurement creatinine = evidence.creatinine;
            org.smartregister.chw.kvp.domain.Visit exact = evidence.exact;
            boolean stopped = evidence.stopped;
            boolean hasCapturedCreatinine = evidence.hasCapturedCreatinine;
            switch (key) {
                case PrEPPreviousStart.PRIMARY_STATUS:
                    String status = answers.status();
                    String statusLabel = "prep_status_" + status;
                    if (stopped || !answers.hivEndsVisit() && captions.containsKey(statusLabel)) {
                        addLiteralRow(context, layout, captions.getString("prep_status_prompt"), stopped
                                ? context.getString(R.string.prep_direct_hiv_stop) : captions.getString(statusLabel));
                    }
                    return true;
                case PrEPPreviousStart.ALTERNATE_STATUS:
                    return true;
                case PrEPScreeningWeightCriterion.FIELD:
                    if (answers.answer(key).isEmpty()) {
                        String legacyWeight = answers.answer(PrEPScreeningWeightCriterion.LEGACY_FIELD);
                        if (StringUtils.equalsAny(legacyWeight, "yes", "no")) {
                            addLiteralRow(context, layout, R.string.prep_weight_35_or_above,
                                    captions.getString("prep_hiv_" + legacyWeight));
                        }
                        return true;
                    }
                    return false;
                case "tested_crcl":
                    String tested = answers.answer(key);
                    if ("yes".equals(tested) || "no".equals(tested)) {
                        addLiteralRow(context, layout, captions.getString("prep_kidney_screening"),
                                captions.getString("yes".equals(tested) ? "prep_kidney_screened" : "prep_kidney_not_screened"));
                    }
                    return true;
                case "prep_crcl_collection_documented":
                case "crcl_result_given":
                    return !"yes".equals(answers.answer("tested_crcl"));
                case "prep_crcl_collection_day":
                case "prep_crcl_result_day":
                    if (creatinine != null) {
                        org.joda.time.LocalDate day = "prep_crcl_collection_day".equals(key)
                                ? creatinine.collectionDay : creatinine.resultDay;
                        if (day != null) {
                            addLiteralRow(context, layout, captions.getString(key),
                                    org.joda.time.format.DateTimeFormat.forPattern("dd-MM-yyyy").print(day));
                        }
                    } else if ("yes".equals(answers.answer("tested_crcl")) && !answers.displayedDate(key).isEmpty()
                            && ("prep_crcl_collection_day".equals(key) || "yes".equals(answers.answer("crcl_result_given")))) {
                        addLiteralRow(context, layout, captions.getString(key), answers.displayedDate(key));
                    }
                    return true;
                case "prep_crcl_serum_umol_l":
                case "prep_crcl_serum_mg_dl":
                    if (creatinine != null && key.equals("prep_crcl_serum_" + creatinine.result.unit)
                            && creatinine.result.serumReading() != null) {
                        addLiteralRow(context, layout, captions.getString("prep_crcl_serum_value"),
                                creatinine.result.serumReading());
                    } else if (creatinine == null && returnedClearance(answers)
                            && key.equals("prep_crcl_serum_" + answers.answer("prep_crcl_serum_unit"))
                            && !answers.answer(key).isEmpty()) {
                        addLiteralRow(context, layout, captions.getString("prep_crcl_serum_value"),
                                answers.answer(key) + (key.endsWith("umol_l") ? " µmol/L" : " mg/dL"));
                    }
                    return true;
                case "prep_crcl_estimated":
                case "prep_crcl_lab_ml_min":
                    if (creatinine != null && ("lab".equals(creatinine.result.method)
                            == "prep_crcl_lab_ml_min".equals(key))) {
                        addLiteralRow(context, layout, captions.getString("prep_crcl_history_clearance"),
                                context.getString(R.string.prep_creatinine_clearance_label,
                                        creatinine.result.displayedClearance()));
                    } else if (creatinine == null && returnedClearance(answers)
                            && "prep_crcl_lab_ml_min".equals(key) == "lab".equals(answers.answer("prep_crcl_method"))) {
                        addLiteralRow(context, layout, captions.getString("prep_crcl_history_clearance"),
                                context.getString(R.string.prep_creatinine_clearance_label,
                                        answers.answer(PrEPCreatinineCapture.CLEARANCE)));
                    }
                    return true;
                case "kidney_disease_treatment_new":
                    if (exact != null && answers.answer(key).isEmpty()
                            && answers.answer("kidney_disease_treatment_known").isEmpty()) {
                        String kidney = PrEPScreeningKidneyTreatment.readRecordedChoice(exact);
                        if (kidney != null) {
                            addLiteralRow(context, layout, captions.getString("prep_kidney_disease_treatment"),
                                    captions.getString("prep_diabetes_" + kidney));
                        }
                    }
                    return false;
                case PrEPHistoryAnswers.APPOINTMENT:
                    if (exact != null && form.equals(answers.appointmentForm())) {
                        PrEPSuppliedAppointment elapsed = PrEPSuppliedAppointment.readElapsedHistory(exact);
                        if (elapsed != null) {
                            addLiteralRow(context, layout, R.string.prep_original_appointment_window,
                                    context.getString(R.string.prep_original_appointment_window_dates,
                                            PrEPSuppliedAppointment.format(elapsed.getOriginalWindowStart()),
                                            PrEPSuppliedAppointment.format(elapsed.getOriginalWindowEnd())));
                        }
                    }
                    return false;
                default:
                    return false;
            }
        }

        private PrEPCreatinineRestrictionEvidence.Measurement recordedCreatinine(Visit visit) {
            if (visit.getDate() == null) {
                return null;
            }
            return PrEPCreatinineRestrictionEvidence.selectedHistory(KvpLibrary.getInstance().visitRepository(),
                    memberId, visit.getVisitId(), visit.getFormSubmissionId(), visit.getDate().getTime());
        }

        private org.smartregister.chw.kvp.domain.Visit visitWithSpecialHistory(Visit visit) {
            if (visit.getJson() == null || !visit.getJson().contains(PrEPSuppliedAppointment.ELAPSED_ADMISSION)
                    && !visit.getJson().contains(PrEPScreeningKidneyTreatment.FIELD)) {
                return null;
            }
            org.smartregister.chw.kvp.KvpLibrary library = org.smartregister.chw.kvp.KvpLibrary.getInstance();
            org.smartregister.chw.kvp.domain.Visit exact = library.visitRepository().getPrEPVisit(
                    memberId, visit.getVisitId(), visit.getFormSubmissionId());
            if (exact != null) {
                exact.setVisitDetails(org.smartregister.chw.kvp.util.VisitUtils.getVisitGroups(
                        library.visitDetailsRepository().getPrEPVisitDetails(exact.getVisitId())));
            }
            return exact;
        }

        private void renderLegacyServices(PrEPHistoryAnswers answers, Context context, LinearLayout layout,
                                          MarpVisitHistory captions) {
            if (!answers.usesLegacyCardLayout()) {
                return;
            }
            for (String field : LEGACY_MARP_SERVICES) {
                captions.renderField(field, checklist -> answers.values(field, checklist),
                        (title, labels) -> addLiteralRow(context, layout, title, String.join("\n", labels)));
            }
        }

        private SpannableStringBuilder historyRowTitle(String title) {
            return new SpannableStringBuilder()
                    .append(title, boldSpan, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE).append("\n");
        }

        private void renderLegacyVisit(Visit selected, Context context, LinearLayout layout, Locale locale,
                                       ResourceBundle history, Map<String, JSONArray> forms, MarpVisitHistory marpCaptions) {
            Map<String, List<VisitDetail>> saved = selected.getVisitDetails();
            if (saved == null) {
                return;
            }
            for (String field : LEGACY_VISIT_FIELDS) {
                List<VisitDetail> details = saved.get(field);
                if (details == null || details.isEmpty()) {
                    continue;
                }
                if (LEGACY_MARP_SERVICES.contains(field)) {
                    marpCaptions.renderField(field, checklist -> MarpVisitHistory.recordedAnswers(details, checklist),
                            (title, labels) -> addLiteralRow(context, layout, title, String.join("\n", labels)));
                    continue;
                }
                String title = historyCaption(context, field, locale, history);
                if (StringUtils.isNotBlank(title)) {
                    List<String> labels = legacyVisitLabels(field, details, forms, locale);
                    if (!labels.isEmpty()) {
                        addLiteralRow(context, layout, title, String.join("\n", labels));
                    }
                }
            }
        }

        private List<String> legacyVisitLabels(String field, List<VisitDetail> details, Map<String, JSONArray> forms,
                                               Locale locale) {
            List<String> saved = MarpVisitHistory.recordedAnswers(details, false);
            if (PrEPHistoryAnswers.APPOINTMENT.equals(field) || PrEPDispensing.DATE.equals(field)) {
                return saved.stream().map(VisitHistoryDate::formatDate).filter(StringUtils::isNotBlank)
                        .collect(Collectors.toList());
            }
            if (PrEPDirectHivStop.STATUS.equals(field)) {
                ResourceBundle initiation = PrEPHistoryAnswers.bundle(PrEPHistoryAnswers.INITIATION, locale);
                return saved.stream().map(value -> "prep_status_" + value).filter(initiation::containsKey)
                        .map(initiation::getString).collect(Collectors.toList());
            }
            if ("substantial_criteria".equals(field)) {
                ResourceBundle screening = PrEPHistoryAnswers.bundle(PrEPHistoryAnswers.SCREENING, locale);
                return saved.stream().filter(value -> "yes".equals(value) || "no".equals(value))
                        .map(value -> screening.getString("prep_hiv_" + value))
                        .collect(Collectors.toList());
            }
            for (Map.Entry<String, JSONArray> form : forms.entrySet()) {
                JSONArray fields = form.getValue();
                for (int i = 0; i < fields.length(); i++) {
                    JSONObject definition = fields.optJSONObject(i);
                    JSONArray options = definition == null ? null : definition.optJSONArray("options");
                    if (options != null && field.equals(definition.optString("key"))) {
                        ResourceBundle captions = PrEPHistoryAnswers.bundle(form.getKey(), locale);
                        Map<String, String> choices = PrEPHistoryAnswers.choiceCaptions(options, captions);
                        List<String> values = "check_box".equals(definition.optString("type"))
                                ? MarpVisitHistory.recordedAnswers(details, true) : saved;
                        return values.stream().map(value -> choices.getOrDefault(value, value))
                                .filter(StringUtils::isNotBlank).distinct().collect(Collectors.toList());
                    }
                }
            }
            return saved;
        }
    }
}
