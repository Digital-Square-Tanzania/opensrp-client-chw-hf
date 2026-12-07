package org.smartregister.chw.hf.activity;

import static org.smartregister.chw.hf.actionhelper.kvp.KvpClientStatusActionHelper.OTHER_CATEGORY;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.text.Spannable;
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
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.interactor.KvpMedicalHistoryInteractor;
import org.smartregister.chw.hf.utils.MarpHealthEducationHistory;
import org.smartregister.chw.hf.utils.MarpPep;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.Constants.EVENT_TYPE;
import org.smartregister.util.LangUtils;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;

import timber.log.Timber;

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

            if (!visits.isEmpty()) {
                int days = 0;
                List<LinkedHashMap<String, String>> hf_visits = new ArrayList<>();

                int x = 0;
                while (x < visits.size()) {
                    LinkedHashMap<String, String> visitDetails = new LinkedHashMap<>();

                    // the first object in this list is the days difference
                    if (x == 0) {
                        days = Days.daysBetween(new DateTime(visits.get(visits.size() - 1).getDate()), new DateTime()).getDays();
                    }

                    String[] htsParams = {"previous_hiv_testing_method", "other_previous_hiv_testing_method", "testing_site", "testing_approach", "tested_hiv", "hiv_status", "ctc_services", "ctc_number", "kits_distributed"};
                    extractVisitDetails(visits, htsParams, visitDetails, x, context);

                    String[] otherServicesParams = {"other_services_referrals_provided", "other_other_services_referrals_provided"};
                    extractVisitDetails(visits, otherServicesParams, visitDetails, x, context);

                    extractVisitDetails(visits, new String[]{MarpPep.PREP_ENROLMENT}, visitDetails, x, context);
                    Map<String, List<VisitDetail>> saved = visits.get(x).getVisitDetails();
                    if (saved != null) {
                        MarpPep.addHistoryAnswers(getTexts(context, saved.get(MarpPep.NEED)),
                                getTexts(context, saved.get(MarpPep.SERVICE)), visitDetails);
                    }

                    String[] stiScreeningServicesParams = {"sti_screening", "treatment_provided"};
                    extractVisitDetails(visits, stiScreeningServicesParams, visitDetails, x, context);

                    String[] tbScreeningServicesParams = {"tb_screening"};
                    extractVisitDetails(visits, tbScreeningServicesParams, visitDetails, x, context);

                    String[] vmmcServicesParams = {"vmcc_provided"};
                    extractVisitDetails(visits, vmmcServicesParams, visitDetails, x, context);

                    String[] cervicalCancerScreeningServicesParams = {"cervical_cancer_screening"};
                    extractVisitDetails(visits, cervicalCancerScreeningServicesParams, visitDetails, x, context);

                    String[] clientStatusServicesParams = {"client_status", OTHER_CATEGORY};
                    extractVisitDetails(visits, clientStatusServicesParams, visitDetails, x, context);

                    String[] condomProvisionParams = {"condoms_given", "type_of_issued_condoms", "number_of_male_condoms_issued", "number_of_female_condoms_issued"};
                    extractVisitDetails(visits, condomProvisionParams, visitDetails, x, context);

                    String[] familyPlanningServiceParams = {"family_planning_service"};
                    extractVisitDetails(visits, familyPlanningServiceParams, visitDetails, x, context);

                    String[] gbvServiceParams = {"gbv_screening"};
                    extractVisitDetails(visits, gbvServiceParams, visitDetails, x, context);

                    hf_visits.add(visitDetails);

                    x++;
                }

                processLastVisit(days, context);
                processVisit(hf_visits, context, visits);
            }
        }

        private void extractVisitDetails(List<Visit> sourceVisits, String[] hf_params, LinkedHashMap<String, String> visitDetailsMap, int iteration, Context context) {
            // get the hf details
            Map<String, String> map = new HashMap<>();
            for (String param : hf_params) {
                try {
                    List<VisitDetail> details = sourceVisits.get(iteration).getVisitDetails().get(param);
                    map.put(param, getTexts(context, details));
                } catch (Exception e) {
                    Timber.e(e);
                }

            }
            visitDetailsMap.putAll(map);
        }


        private void processLastVisit(int days, Context context) {
            linearLayoutLastVisit.setVisibility(View.VISIBLE);
            if (days < 1) {
                customFontTextViewLastVisit.setText(org.smartregister.chw.core.R.string.less_than_twenty_four);
            } else {
                customFontTextViewLastVisit.setText(StringUtils.capitalize(MessageFormat.format(context.getString(org.smartregister.chw.core.R.string.days_ago), String.valueOf(days))));
            }
        }


        private String getVisitTitle(Context context, String visitType) {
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

        protected void processVisit(List<LinkedHashMap<String, String>> community_visits, Context context, List<Visit> visits) {
            VisitRepository visitRepository = new VisitRepository();
            if (community_visits != null && !community_visits.isEmpty()) {
                linearLayoutHealthFacilityVisit.setVisibility(View.VISIBLE);

                int x = 0;
                for (LinkedHashMap<String, String> vals : community_visits) {
                    View view = inflater.inflate(R.layout.medical_history_visit, null);
                    TextView tvTitle = view.findViewById(R.id.title);
                    View edit = view.findViewById(R.id.textview_edit);
                    LinearLayout visitDetailsLayout = view.findViewById(R.id.visit_details_layout);

                    Visit visit = visits.get(x);
                    tvTitle.setText(getVisitTitle(context, visit.getVisitType()) + " " + visit.getDate());

                    org.smartregister.chw.kvp.domain.Visit latest = visit.getDate() != null && shouldShowEditButton(visit.getDate())
                            ? visitRepository.getLatestVisit(visit.getBaseEntityId(), visit.getVisitType()) : null;
                    boolean otherServices = EVENT_TYPE.KVP_OTHER_SERVICE_VISIT.equalsIgnoreCase(visit.getVisitType());
                    if (latest != null && Objects.equals(visit.getVisitId(), latest.getVisitId())
                            && (!otherServices || (latest.getDate() != null && StringUtils.isNotBlank(visit.getFormSubmissionId())
                            && visit.getFormSubmissionId().equals(latest.getFormSubmissionId())))) {
                        edit.setVisibility(View.VISIBLE);
                        int position = x;
                        edit.setOnClickListener(view1 -> {
                            if (visits.get(position).getVisitType().equalsIgnoreCase("KVP Bio Medical Service Visit")) {
                                KvpBioMedicalServiceActivity.startKvpBioMedicalServiceActivity((Activity) context,
                                        visit.getBaseEntityId(), visit.getVisitId(), visit.getFormSubmissionId());
                            } else if (visits.get(position).getVisitType().equalsIgnoreCase("KVP Structural Service Visit")) {
                                KvpStructuralServiceActivity.startKvpStructuralServiceActivity((Activity) context, visits.get(position).getBaseEntityId(), true);
                            } else if (otherServices) {
                                // The History display copy has second precision. Pass the repository instant.
                                KvpOtherServiceActivity.startHistoryEdit((Activity) context, visit.getBaseEntityId(),
                                        visit.getVisitId(), visit.getFormSubmissionId(), latest.getDate().getTime());
                            } else if (visits.get(position).getVisitType().equalsIgnoreCase("KVP Behavioral Service Visit")) {
                                Visit selected = visits.get(position);
                                KvpBehavioralServiceActivity.startKvpBehavioralServiceActivity((Activity) context,
                                        selected.getBaseEntityId(), true, selected.getVisitId());
                            }
                        });
                    }


                    for (LinkedHashMap.Entry<String, String> entry : vals.entrySet()) {
                        TextView visitDetailTv = getTextView(context);
                        visitDetailsLayout.addView(visitDetailTv);


                        try {
                            String key = entry.getKey();
                            boolean otherCategory = OTHER_CATEGORY.equals(key);
                            int resource = otherCategory ? R.string.marp_other_client_category
                                    : context.getResources().getIdentifier("kvp_" + key, "string", context.getPackageName());
                            String valuePrefix = otherCategory ? "kvp_" : "";
                            if (MarpPep.NEED.equals(key) || MarpPep.SERVICE.equals(key)) {
                                valuePrefix = "marp_pep_";
                            }
                            evaluateView(context, vals, visitDetailTv, key, resource, valuePrefix);
                        } catch (Exception e) {
                            Timber.e(e);
                        }
                    }
                    if (EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT.equals(visit.getVisitType())) {
                        addHealthEducation(visit, context, visitDetailsLayout);
                    }
                    linearLayoutHealthFacilityVisitDetails.addView(view, 0);

                    x++;
                }
            }
        }

        private void addHealthEducation(Visit visit, Context context, LinearLayout visitDetailsLayout) {
            Locale locale = "sw".equals(LangUtils.getLanguage(context)) ? new Locale("sw") : Locale.ROOT;
            ResourceBundle captions = ResourceBundle.getBundle("kvp_health_education", locale);
            List<String> topics = MarpHealthEducationHistory.topicLines(visit.getVisitDetails(), captions);
            if (topics.isEmpty()) {
                return;
            }
            SpannableStringBuilder text = new SpannableStringBuilder()
                    .append(captions.getString("education_history_title"), new StyleSpan(android.graphics.Typeface.BOLD),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    .append("\n");
            for (String topic : topics) {
                text.append(topic + "\n", new BulletSpan(10), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            TextView row = getTextView(context);
            row.setText(text);
            visitDetailsLayout.addView(row);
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

        private void evaluateView(Context context, Map<String, String> vals, TextView tv, String valueKey, int viewTitleStringResource, String valuePrefixInStringResources) {
            if (StringUtils.isNotBlank(getMapValue(vals, valueKey))) {
                SpannableStringBuilder spannableStringBuilder = new SpannableStringBuilder();
                spannableStringBuilder.append(context.getString(viewTitleStringResource), boldSpan, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE).append("\n");

                String stringValue = getMapValue(vals, valueKey);
                String[] stringValueArray;
                if (stringValue.contains(",")) {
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
                return resourceName;
            }
        }
    }
}
