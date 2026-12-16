package org.smartregister.chw.hf.activity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BulletSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTime;
import org.joda.time.Days;
import org.smartregister.chw.anc.domain.Visit;
import org.smartregister.chw.anc.domain.VisitDetail;
import org.smartregister.chw.anc.presenter.BaseAncMedicalHistoryPresenter;
import org.smartregister.chw.core.activity.CoreAncMedicalHistoryActivity;
import org.smartregister.chw.core.activity.DefaultAncMedicalHistoryActivityFlv;
import org.smartregister.chw.core.utils.FormUtils;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.interactor.KvpMedicalHistoryInteractor;
import org.smartregister.chw.hf.utils.MarpHealthEducationHistory;
import org.smartregister.chw.hf.utils.MarpPep;
import org.smartregister.chw.hf.utils.MarpVisitHistory;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.Constants.EVENT_TYPE;
import org.smartregister.util.LangUtils;

import java.text.MessageFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;

public class KvpMedicalHistoryActivity extends CoreAncMedicalHistoryActivity {
    private static MemberObject kvpMemberObject;
    private final Flavor flavor = new KvpPrEPMedicalHistoryActivityFlv();
    private ProgressBar progressBar;

    public static void startMe(Activity activity, MemberObject memberObject) {
        Intent intent = new Intent(activity, KvpMedicalHistoryActivity.class);
        kvpMemberObject = memberObject;
        activity.startActivity(intent);
    }

    @Override
    public void initializePresenter() {
        presenter = new BaseAncMedicalHistoryPresenter(new KvpMedicalHistoryInteractor(), this, kvpMemberObject.getBaseEntityId());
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

    static void bindVisitHeader(View row, Context context, Visit visit, VisitRepository visitRepository) {
        TextView tvTitle = row.findViewById(R.id.title);
        View edit = row.findViewById(R.id.textview_edit);

        // This title shares a header with Edit; wrap within the width left by that action.
        tvTitle.setSingleLine(false);
        tvTitle.setEllipsize(null);
        String day = visit.getDate() == null ? "" : " " + PrEPScreeningHivHistory
                .clinicDay(visit.getDate().getTime()).toString("dd-MM-yyyy");
        tvTitle.setText(getVisitTitle(context, visit.getVisitType()) + day);

        org.smartregister.chw.kvp.domain.Visit latest = visit.getDate() != null && shouldShowEditButton(visit.getDate())
                ? visitRepository.getLatestVisit(visit.getBaseEntityId(), visit.getVisitType()) : null;
        boolean otherServices = EVENT_TYPE.KVP_OTHER_SERVICE_VISIT.equalsIgnoreCase(visit.getVisitType());
        if (latest != null && Objects.equals(visit.getVisitId(), latest.getVisitId())
                && (!otherServices || (latest.getDate() != null && StringUtils.isNotBlank(visit.getFormSubmissionId())
                && visit.getFormSubmissionId().equals(latest.getFormSubmissionId())))) {
            edit.setVisibility(View.VISIBLE);
            edit.setOnClickListener(view1 -> {
                if (visit.getVisitType().equalsIgnoreCase("KVP Bio Medical Service Visit")) {
                    KvpBioMedicalServiceActivity.startKvpBioMedicalServiceActivity((Activity) context,
                            visit.getBaseEntityId(), visit.getVisitId(), visit.getFormSubmissionId());
                } else if (visit.getVisitType().equalsIgnoreCase("KVP Structural Service Visit")) {
                    KvpStructuralServiceActivity.startKvpStructuralServiceActivity((Activity) context, visit.getBaseEntityId(), true);
                } else if (otherServices) {
                    // The History display copy has second precision. Pass the repository instant.
                    KvpOtherServiceActivity.startHistoryEdit((Activity) context, visit.getBaseEntityId(),
                            visit.getVisitId(), visit.getFormSubmissionId(), latest.getDate().getTime());
                } else if (visit.getVisitType().equalsIgnoreCase("KVP Behavioral Service Visit")) {
                    KvpBehavioralServiceActivity.startKvpBehavioralServiceActivity((Activity) context,
                            visit.getBaseEntityId(), true, visit.getVisitId());
                }
            });
        }
    }

    private static String getVisitTitle(Context context, String visitType) {
        if (visitType == null) {
            return null;
        }
        switch (visitType) {
            case EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT:
                return context.getString(R.string.marp_biomedical_service_visit);
            case EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT:
                return context.getString(R.string.marp_behavioral_service_visit);
            case EVENT_TYPE.KVP_STRUCTURAL_SERVICE_VISIT:
                return context.getString(R.string.marp_structural_service_visit);
            case EVENT_TYPE.KVP_OTHER_SERVICE_VISIT:
                return context.getString(R.string.marp_other_service_visit);
            default:
                return visitType;
        }
    }

    //editing option should be active till 5th of the next month
    private static boolean shouldShowEditButton(Date providedDate) {
        // Get the current date
        Calendar currentDate = Calendar.getInstance();

        // Convert provided Date to Calendar
        Calendar providedCal = Calendar.getInstance();
        providedCal.setTime(providedDate);

        // Clone the provided date to avoid modifying the original
        Calendar nextMonth = (Calendar) providedCal.clone();
        nextMonth.add(Calendar.MONTH, 1); // Add one month

        // Set the date to the 5th of the next month
        nextMonth.set(Calendar.DAY_OF_MONTH, 5);

        // Check if the 5th of the next month is after the current date
        if (nextMonth.after(currentDate)) {
            return true; // Valid if 5th of next month is after the current date
        }

        // Check if the provided date is after the 5th of the next month and before the current date
        return providedCal.after(nextMonth) && providedCal.before(currentDate);
    }

    private static class KvpPrEPMedicalHistoryActivityFlv extends DefaultAncMedicalHistoryActivityFlv {
        private final StyleSpan boldSpan = new StyleSpan(android.graphics.Typeface.BOLD);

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

            if (visits.isEmpty()) {
                return;
            }
            int days = Days.daysBetween(new DateTime(visits.get(visits.size() - 1).getDate()),
                    new DateTime()).getDays();
            processLastVisit(days, context);
            processVisits(visits, context);
        }

        private void processLastVisit(int days, Context context) {
            linearLayoutLastVisit.setVisibility(View.VISIBLE);
            if (days < 1) {
                customFontTextViewLastVisit.setText(org.smartregister.chw.core.R.string.less_than_twenty_four);
            } else {
                customFontTextViewLastVisit.setText(StringUtils.capitalize(MessageFormat.format(context.getString(org.smartregister.chw.core.R.string.days_ago), String.valueOf(days))));
            }
        }


        private void processVisits(List<Visit> visits, Context context) {
            Locale locale = "sw".equals(LangUtils.getLanguage(context)) ? new Locale("sw") : Locale.ROOT;
            MarpVisitHistory captions = new MarpVisitHistory(context, locale, FormUtils.getFormUtils()::getFormJson);
            ResourceBundle education = ResourceBundle.getBundle("kvp_health_education", locale);
            VisitRepository visitRepository = new VisitRepository();
            linearLayoutHealthFacilityVisit.setVisibility(View.VISIBLE);

            for (Visit visit : visits) {
                View view = inflater.inflate(R.layout.medical_history_visit, linearLayoutHealthFacilityVisitDetails, false);
                bindVisitHeader(view, context, visit, visitRepository);
                LinearLayout visitDetailsLayout = view.findViewById(R.id.visit_details_layout);
                Map<String, List<VisitDetail>> saved = visit.getVisitDetails();
                captions.render(saved, section -> {
                    TextView heading = getTextView(context);
                    heading.setText(section);
                    heading.setTextSize(17);
                    heading.setTypeface(null, android.graphics.Typeface.BOLD);
                    visitDetailsLayout.addView(heading);
                }, (label, answers) -> addRow(context, visitDetailsLayout, label, answers));
                addPepHistory(saved, context, visitDetailsLayout);
                if (EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT.equals(visit.getVisitType())) {
                    addHealthEducation(visit, context, visitDetailsLayout, education);
                }
                linearLayoutHealthFacilityVisitDetails.addView(view, 0);
            }
        }

        private void addPepHistory(Map<String, List<VisitDetail>> saved, Context context, LinearLayout layout) {
            if (saved == null) {
                return;
            }
            Map<String, String> answers = new LinkedHashMap<>();
            MarpPep.addHistoryAnswers(getTexts(context, saved.get(MarpPep.NEED)),
                    getTexts(context, saved.get(MarpPep.SERVICE)), answers);
            for (Map.Entry<String, String> answer : answers.entrySet()) {
                int label = MarpPep.NEED.equals(answer.getKey()) ? R.string.kvp_pep_required : R.string.kvp_pep_provision;
                int caption = context.getResources().getIdentifier("marp_pep_" + answer.getValue(),
                        "string", context.getPackageName());
                addRow(context, layout, context.getString(label), List.of(context.getString(caption)));
            }
        }

        private void addHealthEducation(Visit visit, Context context, LinearLayout layout, ResourceBundle captions) {
            List<String> topics = MarpHealthEducationHistory.selectedTopicLines(visit, captions);
            if (!topics.isEmpty()) {
                addRow(context, layout, captions.getString("education_history_title"), topics, true);
            }
        }

        private void addRow(Context context, LinearLayout layout, String label, List<String> answers) {
            addRow(context, layout, label, answers, answers.size() > 1);
        }

        private void addRow(Context context, LinearLayout layout, String label, List<String> answers, boolean bullets) {
            SpannableStringBuilder text = new SpannableStringBuilder()
                    .append(label, boldSpan, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    .append("\n");
            for (String answer : answers) {
                if (bullets) {
                    text.append(answer + "\n", new BulletSpan(10), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else {
                    text.append(answer).append("\n");
                }
            }
            TextView row = getTextView(context);
            row.setText(text);
            layout.addView(row);
        }

        private static @NonNull TextView getTextView(Context context) {
            TextView visitDetailTv = new TextView(context);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams
                    ((int) LinearLayout.LayoutParams.MATCH_PARENT, (int) LinearLayout.LayoutParams.WRAP_CONTENT);

            visitDetailTv.setLayoutParams(params);
            float scale = context.getResources().getDisplayMetrics().density;
            int dpAsPixels = (int) (10 * scale + 0.5f);
            visitDetailTv.setPadding(dpAsPixels, 0, 0, 0);
            return visitDetailTv;
        }

    }
}
