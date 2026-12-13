package org.smartregister.chw.hf.fragment;

import static com.vijay.jsonwizard.rules.RuleConstant.CALCULATION;
import static org.smartregister.chw.pmtct.util.DBConstants.KEY.FORM_SUBMISSION_ID;
import static org.smartregister.util.JsonFormUtils.FIELDS;
import static org.smartregister.util.JsonFormUtils.STEP1;

import android.content.Context;
import android.content.res.Configuration;
import android.database.Cursor;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;

import com.vijay.jsonwizard.utils.FormUtils;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.core.utils.CoreJsonFormUtils;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.activity.KvpTestResultsViewActivity;
import org.smartregister.chw.hf.model.KvpHepatitisTestResultsFragmentModel;
import org.smartregister.chw.hf.presenter.KvpHepatitisTestResultsFragmentPresenter;
import org.smartregister.chw.hf.sync.utils.HepatitisCollectionDate;
import org.smartregister.chw.kvp.fragment.BaseTestResultsFragment;
import org.smartregister.chw.kvp.provider.TestResultsViewProvider;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.DBConstants;
import org.smartregister.commonregistry.CommonPersonObjectClient;
import org.smartregister.cursoradapter.RecyclerViewPaginatedAdapter;
import org.smartregister.util.LangUtils;
import org.smartregister.util.Utils;
import org.smartregister.view.contract.SmartRegisterClient;

import java.util.Locale;
import java.util.Set;

import timber.log.Timber;

public class KvpHepatitisTestResultsFragment extends BaseTestResultsFragment {

    public static final String BASE_ENTITY_ID = "BASE_ENTITY_ID";
    private long mLastClickTime = 0;
    private String baseEntityId;

    public static KvpHepatitisTestResultsFragment newInstance(String baseEntityId) {
        KvpHepatitisTestResultsFragment hvlResultsFragment = new KvpHepatitisTestResultsFragment();
        Bundle b = new Bundle();
        b.putString(BASE_ENTITY_ID, baseEntityId);
        hvlResultsFragment.setArguments(b);
        return hvlResultsFragment;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        if (getArguments() != null) {
            this.baseEntityId = getArguments().getString(BASE_ENTITY_ID);
        }
        super.onCreate(savedInstanceState);
    }

    @Override
    protected void initializePresenter() {
        if (getActivity() == null) {
            return;
        }
        presenter = new KvpHepatitisTestResultsFragmentPresenter(baseEntityId, this, new KvpHepatitisTestResultsFragmentModel(), null);
    }

    @Override
    public void initializeAdapter(Set<org.smartregister.configurableviews.model.View> visibleColumns) {
        TestResultsViewProvider provider = new TestResultsViewProvider(
                requireActivity(), paginationViewHandler, registerActionHandler, visibleColumns) {
            @Override
            public void getView(Cursor cursor, SmartRegisterClient client, RegisterViewHolder holder) {
                if (!visibleColumns.isEmpty()) {
                    return;
                }
                // KVP sets the current client tag only after binding the date and row actions.
                holder.recordTestResults.setTag(null);
                holder.testDate.setSingleLine(true);
                holder.testDate.setMaxLines(1);
                super.getView(cursor, client, holder);
                CommonPersonObjectClient result = (CommonPersonObjectClient) client;
                boolean hepatitis = HepatitisCollectionDate.isHepatitis(
                        result.getColumnmaps().get(DBConstants.KEY.HEPATITIS_TEST_TYPE));
                boolean bound = holder.recordTestResults.getTag() == client;
                if (!bound) {
                    // The library can stop binding on a missing or unsupported date. Keep the
                    // hepatitis type and result readable without restoring a row action.
                    String savedResult = hepatitis
                            ? Utils.getValue(result.getColumnmaps(), DBConstants.KEY.HEP_TEST_RESULTS, false) : "";
                    holder.testType.setText(null);
                    holder.testDate.setText(null);
                    holder.testResult.setText(savedResult);
                    holder.testResultsWrapper.setVisibility(StringUtils.isBlank(savedResult) ? View.GONE : View.VISIBLE);
                    holder.dueWrapper.setVisibility(View.GONE);
                }
                if (hepatitis || bound) {
                    bindLocalizedLabels(result, holder, resultLabelContext(holder));
                }
                bindCollectionDay(result, holder, hepatitis);
            }
        };
        clientAdapter = new RecyclerViewPaginatedAdapter(null, provider, context().commonrepository(tablename));
        clientAdapter.setCurrentlimit(20);
        clientsView.setAdapter(clientAdapter);
    }

    protected static Context resultLabelContext(TestResultsViewProvider.RegisterViewHolder holder) {
        Context context = holder.itemView.getContext();
        Configuration configuration = new Configuration(context.getResources().getConfiguration());
        Locale locale = "sw".equals(LangUtils.getLanguage(context)) ? new Locale("sw") : Locale.ENGLISH;
        configuration.setLocale(locale);
        return context.createConfigurationContext(configuration);
    }

    private void bindCollectionDay(CommonPersonObjectClient client, TestResultsViewProvider.RegisterViewHolder holder,
                                   boolean hepatitis) {
        LocalDate collectionDay = hepatitis
                ? HepatitisCollectionDate.documentedDay(baseEntityId, client.getColumnmaps()) : null;
        holder.itemView.findViewById(org.smartregister.chw.kvp.R.id.rlTestDateWrapper)
                .setVisibility(hepatitis && collectionDay == null ? View.GONE : View.VISIBLE);
        if (hepatitis) {
            holder.testDate.setText(collectionDay == null ? null : collectionDay.toString("dd-MM-yyyy"));
        }
    }

    private void bindLocalizedLabels(CommonPersonObjectClient client, TestResultsViewProvider.RegisterViewHolder holder,
                                     Context localized) {
        String type = Utils.getValue(client.getColumnmaps(), DBConstants.KEY.HEPATITIS_TEST_TYPE, false);
        if (type.contains("hep_b")) {
            holder.testType.setText(localized.getString(R.string.marp_hepatitis_result_type_b));
        } else if (type.contains("hep_c")) {
            holder.testType.setText(localized.getString(R.string.marp_hepatitis_result_type_c));
        }

        String result = Utils.getValue(client.getColumnmaps(), DBConstants.KEY.HEP_TEST_RESULTS, false);
        if ("negative".equalsIgnoreCase(result)) {
            holder.testResult.setText(localized.getString(R.string.prep_hepatitis_negative));
        } else if ("positive".equalsIgnoreCase(result)) {
            holder.testResult.setText(localized.getString(R.string.prep_hepatitis_positive));
        } else if (StringUtils.isBlank(result)) {
            holder.testResult.setText(null);
            holder.recordTestResults.setText(localized.getString(R.string.prep_record_test_results));
        }
    }

    @Override
    protected void onViewClicked(View view) {
        // mis-clicking prevention, using threshold of 5000 ms
        if (SystemClock.elapsedRealtime() - mLastClickTime < 5000) {
            return;
        }
        mLastClickTime = SystemClock.elapsedRealtime();
        if (getActivity() == null || !(view.getTag() instanceof CommonPersonObjectClient)) {
            return;
        }
        CommonPersonObjectClient client = (CommonPersonObjectClient) view.getTag();
        if (view.getTag(org.smartregister.pmtct.R.id.VIEW_ID) == CLICK_VIEW_NORMAL) {
            String result = Utils.getValue(client.getColumnmaps(), DBConstants.KEY.HEP_TEST_RESULTS, false);
            if (StringUtils.isBlank(result)) {
                openResultsForm(client);
            } else {
                openEditResultsForm(client);
            }
        }
    }

    @Override
    public void openResultsForm(CommonPersonObjectClient client) {
        String testType = Utils.getValue(client.getColumnmaps(), DBConstants.KEY.HEPATITIS_TEST_TYPE, false);

        if (testType.contains("hep_b")) {
            String baseEntityId = Utils.getValue(client.getColumnmaps(), DBConstants.KEY.BASE_ENTITY_ID, false);
            String entityId = Utils.getValue(client.getColumnmaps(), DBConstants.KEY.ENTITY_ID, false);

            try {
                JSONObject jsonObject = (new FormUtils()).getFormJsonFromRepositoryOrAssets(requireContext(), Constants.FORMS.HEPATITIS_B_RESULTS);
                assert jsonObject != null;
                KvpTestResultsViewActivity.startResultsForm(getContext(), jsonObject.toString(), baseEntityId, entityId);
            } catch (JSONException e) {
                Timber.e(e);
            }
        } else if (testType.contains("hep_c")) {
            String baseEntityId = Utils.getValue(client.getColumnmaps(), DBConstants.KEY.BASE_ENTITY_ID, false);
            String entityId = Utils.getValue(client.getColumnmaps(), DBConstants.KEY.ENTITY_ID, false);

            try {
                JSONObject jsonObject = (new FormUtils()).getFormJsonFromRepositoryOrAssets(requireContext(), Constants.FORMS.HEPATITIS_C_RESULTS);
                assert jsonObject != null;
                KvpTestResultsViewActivity.startResultsForm(getContext(), jsonObject.toString(), baseEntityId, entityId);
            } catch (JSONException e) {
                Timber.e(e);
            }
        }


    }


    protected void openEditResultsForm(CommonPersonObjectClient client) {
        String baseEntityId = Utils.getValue(client.getColumnmaps(), DBConstants.KEY.BASE_ENTITY_ID, false);
        String formSubmissionId = Utils.getValue(client.getColumnmaps(), DBConstants.KEY.ENTITY_ID, false);
        try {
            JSONObject jsonObject = null;
            String resultFieldKey = null;
            String testType = Utils.getValue(client.getColumnmaps(), DBConstants.KEY.HEPATITIS_TEST_TYPE, false);
            if (testType.contains("hep_b")) {
                jsonObject = (new FormUtils()).getFormJsonFromRepositoryOrAssets(requireContext(), Constants.FORMS.HEPATITIS_B_RESULTS);
                resultFieldKey = "hep_b_result";
            } else if (testType.contains("hep_c")) {
                jsonObject = (new FormUtils()).getFormJsonFromRepositoryOrAssets(requireContext(), Constants.FORMS.HEPATITIS_C_RESULTS);
                resultFieldKey = "hep_c_result";
            }

            assert jsonObject != null;

            try {
                JSONObject testResultDateObject = org.smartregister.util.JsonFormUtils.getFieldJSONObject(jsonObject.getJSONObject(STEP1).getJSONArray(FIELDS), "test_results_date");
                if (testResultDateObject != null)
                    testResultDateObject.remove(CALCULATION);
            } catch (Exception e) {
                Timber.e(e);
            }

            jsonObject.put(FORM_SUBMISSION_ID, Utils.getValue(client.getColumnmaps(), FORM_SUBMISSION_ID, false));

            CoreJsonFormUtils.populateJsonForm(jsonObject, client.getColumnmaps());

            // The projection stores the result under test_results; the wizard renders a virus-specific field.
            String savedResult = Utils.getValue(client.getColumnmaps(), DBConstants.KEY.HEP_TEST_RESULTS, false);
            if ("negative".equals(savedResult) || "positive".equals(savedResult)) {
                JSONObject resultField = org.smartregister.util.JsonFormUtils.getFieldJSONObject(
                        jsonObject.getJSONObject(STEP1).getJSONArray(FIELDS), resultFieldKey);
                if (resultField != null) {
                    resultField.put("value", savedResult);
                }
            }

            KvpTestResultsViewActivity.startResultsForm(getContext(), jsonObject.toString(), baseEntityId, formSubmissionId);
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

}
