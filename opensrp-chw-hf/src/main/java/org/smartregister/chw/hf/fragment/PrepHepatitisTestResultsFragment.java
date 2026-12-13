package org.smartregister.chw.hf.fragment;

import static org.smartregister.chw.cdp.util.DBConstants.KEY.FORM_SUBMISSION_ID;
import static org.smartregister.chw.kvp.util.TimeUtils.getElapsedDays;

import android.database.Cursor;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import com.vijay.jsonwizard.utils.FormUtils;
import com.vijay.jsonwizard.utils.NativeFormLangUtils;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.activity.PrepTestResultsViewActivity;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.dao.PrepCreatinineResults;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.hf.model.KvpHepatitisTestResultsFragmentModel;
import org.smartregister.chw.hf.presenter.PrepHepatitisAndCrclTestResultsFragmentPresenter;
import org.smartregister.chw.hf.sync.utils.HepatitisCollectionDate;
import org.smartregister.chw.kvp.provider.TestResultsViewProvider;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.DBConstants;
import org.smartregister.commonregistry.CommonPersonObjectClient;
import org.smartregister.cursoradapter.RecyclerViewPaginatedAdapter;
import org.smartregister.util.JsonFormUtils;
import org.smartregister.view.contract.SmartRegisterClient;

import java.util.Map;
import java.util.Objects;
import java.util.Set;

import timber.log.Timber;

public class PrepHepatitisTestResultsFragment extends KvpHepatitisTestResultsFragment {
    private static final String INCLUDE_MARP = "INCLUDE_MARP";

    private String baseEntityId;
    private boolean includeMarp;
    private long lastClick;

    public static PrepHepatitisTestResultsFragment newInstance(String baseEntityId, boolean includeMarp) {
        PrepHepatitisTestResultsFragment fragment = new PrepHepatitisTestResultsFragment();
        Bundle arguments = new Bundle();
        arguments.putString(BASE_ENTITY_ID, baseEntityId);
        arguments.putBoolean(INCLUDE_MARP, includeMarp);
        fragment.setArguments(arguments);
        return fragment;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        baseEntityId = requireArguments().getString(BASE_ENTITY_ID);
        includeMarp = requireArguments().getBoolean(INCLUDE_MARP);
        super.onCreate(savedInstanceState);
    }

    @Override
    protected void initializePresenter() {
        presenter = new PrepHepatitisAndCrclTestResultsFragmentPresenter(baseEntityId, this,
                new KvpHepatitisTestResultsFragmentModel(includeMarp, baseEntityId), null);
    }

    @Override
    public void setupViews(View view) {
        super.setupViews(view);
        TextView title = view.findViewById(org.smartregister.chw.kvp.R.id.txt_title_label);
        if (title != null) {
            title.setText(PrepTestResultsViewActivity.title(baseEntityId, includeMarp));
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        lastClick = 0;
        if (clientAdapter != null) {
            filterandSortExecute();
        }
    }

    @Override
    public void initializeAdapter(Set<org.smartregister.configurableviews.model.View> visibleColumns) {
        TestResultsViewProvider provider = new TestResultsViewProvider(
                getActivity(), paginationViewHandler, registerActionHandler, visibleColumns) {
            @Override
            public void getView(Cursor cursor, SmartRegisterClient client, RegisterViewHolder holder) {
                bindResult((CommonPersonObjectClient) client, holder);
            }
        };
        clientAdapter = new RecyclerViewPaginatedAdapter(null, provider, context().commonrepository(tablename));
        clientAdapter.setCurrentlimit(20);
        clientsView.setAdapter(clientAdapter);
    }

    private void bindResult(CommonPersonObjectClient client, TestResultsViewProvider.RegisterViewHolder holder) {
        Map<String, String> row = client.getColumnmaps();
        String type = row.get(DBConstants.KEY.HEPATITIS_TEST_TYPE);
        String result = row.get(DBConstants.KEY.HEP_TEST_RESULTS);
        String date = row.get(DBConstants.KEY.TEST_DATE);
        DateTime testDate = null;
        if (StringUtils.isNotBlank(date)) {
            try {
                testDate = DateTime.parse(date).withZone(DateTimeZone.getDefault());
            } catch (IllegalArgumentException e) {
                Timber.w("Unrecognized test date format");
            }
        }

        if (StringUtils.contains(type, PrepTestResults.HBV)) {
            holder.testType.setText(org.smartregister.chw.kvp.R.string.test_type_hepb);
        } else if (StringUtils.contains(type, PrepTestResults.HCV)) {
            holder.testType.setText(org.smartregister.chw.kvp.R.string.test_type_hepc);
        } else {
            holder.testType.setText(type);
        }
        boolean hepatitis = HepatitisCollectionDate.isHepatitis(type);
        boolean prepResult = "1".equals(row.get(KvpHepatitisTestResultsFragmentModel.IS_PREP_RESULT));
        LocalDate collectionDay;
        if (!hepatitis) {
            collectionDay = testDate == null ? null : testDate.toLocalDate();
        } else if (includeMarp) {
            collectionDay = HepatitisCollectionDate.documentedDay(baseEntityId, row);
        } else {
            collectionDay = HepatitisCollectionDate.verifiedDay(baseEntityId, row, prepResult);
        }
        boolean unverifiedHepatitis = hepatitis && collectionDay == null;
        boolean hideDate = includeMarp && unverifiedHepatitis;
        holder.itemView.findViewById(org.smartregister.chw.kvp.R.id.rlTestDateWrapper)
                .setVisibility(hideDate ? View.GONE : View.VISIBLE);
        boolean showUnverifiedLabel = unverifiedHepatitis && !hideDate;
        if (showUnverifiedLabel) {
            holder.testDate.setText(resultLabelContext(holder).getString(R.string.hepatitis_collection_date_unverified));
        } else {
            holder.testDate.setText(collectionDay == null ? "" : collectionDay.toString("dd-MM-yyyy"));
        }
        if ("negative".equalsIgnoreCase(result)) {
            holder.testResult.setText(R.string.prep_hepatitis_negative);
        } else if ("positive".equalsIgnoreCase(result)) {
            holder.testResult.setText(R.string.prep_hepatitis_positive);
        } else {
            holder.testResult.setText(result);
        }
        boolean waiting = StringUtils.isBlank(result);
        boolean editable = testDate != null && getElapsedDays(testDate.toDate()) < 30
                && (!PrepTestResults.CRCL.equals(type) || PrepTestResults.isCreatinineCategory(result));
        boolean showSpecimen = false;
        PrepCreatinineResults.Selection exact = null;
        if (PrepTestResults.CRCL.equals(type)
                && "1".equals(row.get(KvpHepatitisTestResultsFragmentModel.IS_PREP_RESULT))) {
            try {
                exact = PrepCreatinineResults.readSelected(PrepCreatinineResults.store(requireContext()),
                        PrepTestResults.renderedCreatinine(row.get(DBConstants.KEY.BASE_ENTITY_ID),
                                row.get(DBConstants.KEY.ENTITY_ID), row.get(FORM_SUBMISSION_ID), date, result));
            } catch (IllegalArgumentException | IllegalStateException e) {
                Timber.w("Could not verify the displayed creatinine row");
            }
            if (exact != null || waiting) {
                showSpecimen = true;
                String unknownDate = getString(R.string.prep_creatinine_collection_unknown);
                String unknownId = getString(R.string.prep_creatinine_identifier_unavailable);
                holder.testDate.setText(getString(R.string.prep_creatinine_specimen_label,
                        exact == null ? unknownDate : exact.collectionLabel(unknownDate),
                        exact == null ? unknownId : exact.identifierLabel(unknownId)));
                if (exact != null) {
                    waiting = exact.status == PrepCreatinineResults.SpecimenStatus.PENDING;
                    editable = !waiting && exact.canEdit();
                    if (exact.status == PrepCreatinineResults.SpecimenStatus.LOST) {
                        holder.testResult.setText(R.string.prep_creatinine_lab_confirmed_lost);
                    } else if (exact.result != null) {
                        String value = getString(R.string.prep_creatinine_clearance_label,
                                exact.result.displayedClearance());
                        String serumReading = exact.result.serumReading();
                        if (serumReading != null) {
                            value += "\n" + getString(R.string.prep_serum_creatinine_result, serumReading);
                        }
                        String dateLabel = exact.resultDateLabel();
                        if (dateLabel != null) {
                            value += "\n" + getString(R.string.prep_creatinine_result_date, dateLabel);
                        }
                        holder.testResult.setText(value);
                    }
                }
            }
        }
        holder.itemView.findViewById(org.smartregister.chw.kvp.R.id.test_date_title)
                .setVisibility(showSpecimen ? View.GONE : View.VISIBLE);
        boolean wrapDate = showSpecimen || showUnverifiedLabel;
        holder.testDate.setSingleLine(!wrapDate);
        holder.testDate.setMaxLines(wrapDate ? Integer.MAX_VALUE : 1);
        holder.testResult.setSingleLine(!showSpecimen);
        holder.testResult.setMaxLines(showSpecimen ? Integer.MAX_VALUE : 1);
        holder.testResultsWrapper.setVisibility(waiting ? View.GONE : View.VISIBLE);
        holder.dueWrapper.setVisibility((waiting || editable) && (!showSpecimen || exact != null)
                ? View.VISIBLE : View.GONE);
        holder.recordTestResults.setText(waiting ? R.string.prep_record_test_results : org.smartregister.chw.kvp.R.string.edit);
        holder.recordTestResults.setTag(exact == null ? client : new RenderedSpecimen(client, exact));
        holder.recordTestResults.setTag(org.smartregister.chw.kvp.R.id.VIEW_ID, CLICK_VIEW_NORMAL);
        holder.recordTestResults.setOnClickListener(registerActionHandler);
    }

    @Override
    protected void onViewClicked(View view) {
        Object selection = view.getTag();
        if (view.getTag(org.smartregister.chw.kvp.R.id.VIEW_ID) == CLICK_VIEW_NORMAL
                && (selection instanceof CommonPersonObjectClient || selection instanceof RenderedSpecimen)) {
            long now = SystemClock.elapsedRealtime();
            if (lastClick == 0 || now - lastClick >= 5000) {
                lastClick = now;
                if (selection instanceof RenderedSpecimen) {
                    RenderedSpecimen specimen = (RenderedSpecimen) selection;
                    openResultsForm(specimen.client, specimen.selection);
                } else {
                    openResultsForm((CommonPersonObjectClient) selection);
                }
            }
        }
    }

    @Override
    public void openResultsForm(CommonPersonObjectClient client) {
        openResultsForm(client, null);
    }

    private void openResultsForm(CommonPersonObjectClient client, PrepCreatinineResults.Selection rendered) {
        Map<String, String> columns = client.getColumnmaps();
        if (!baseEntityId.equals(columns.get(DBConstants.KEY.BASE_ENTITY_ID))) {
            return;
        }
        String origin = columns.get(KvpHepatitisTestResultsFragmentModel.IS_PREP_RESULT);
        String type = columns.get(DBConstants.KEY.HEPATITIS_TEST_TYPE);
        String rowId = columns.get(DBConstants.KEY.ENTITY_ID);
        PrepTestResults.Row row = "1".equals(origin) ? PrepTestResults.find(baseEntityId, rowId, type)
                : PrepTestResults.findLinkedMarp(baseEntityId, rowId, type);
        if (row == null && "0".equals(origin)) {
            if (PrepTestResults.hasSavedMarpLink(baseEntityId, rowId)) {
                return;
            }
            if (StringUtils.isBlank(columns.get(DBConstants.KEY.HEP_TEST_RESULTS))) {
                super.openResultsForm(client);
            } else {
                super.openEditResultsForm(client);
            }
            return;
        }

        if ("1".equals(origin) && PrepTestResults.CRCL.equals(type)
                && (row == null || !row.matchesCreatinineSelection(columns.get(FORM_SUBMISSION_ID),
                columns.get(DBConstants.KEY.TEST_DATE), columns.get(DBConstants.KEY.HEP_TEST_RESULTS)))) {
            showCreatinineMessage(R.string.prep_creatinine_selection_changed);
            filterandSortExecute();
            return;
        }
        if (row == null || (row.marpLink != null && (!row.canRecordLinkedMarpResult()
                || !Objects.equals(row.submissionId, columns.get(FORM_SUBMISSION_ID))))) {
            return;
        }
        try {
            PrepCreatinineResults.Selection specimen = null;
            if (row.isCreatinine()) {
                specimen = PrepCreatinineResults.readSelected(PrepCreatinineResults.store(requireContext()), row);
                if (rendered == null ? specimen != null || !row.canEditCreatinineCategory()
                        : specimen == null || !specimen.canEdit() || !specimen.matchesRenderedSelection(rendered)) {
                    showCreatinineMessage(R.string.prep_creatinine_selection_changed);
                    filterandSortExecute();
                    return;
                }
            }
            JSONObject raw = new FormUtils().getFormJsonFromRepositoryOrAssets(requireContext(),
                    PrepTestResults.formName(type));
            if (raw == null) {
                return;
            }
            if (row.isCreatinine()) {
                raw = new JSONObject(raw.toString());
                PrepCreatinineResults.prepareForm(raw, specimen, PrEPScreeningHivHistory.clinicDay());
            }
            JSONObject form = new JSONObject(NativeFormLangUtils.getTranslatedString(raw.toString(), requireContext()));
            if (row.marpLink != null) {
                String formName = PrepTestResults.HBV.equals(type)
                        ? Constants.FORMS.HEPATITIS_B_RESULTS : Constants.FORMS.HEPATITIS_C_RESULTS;
                JSONObject marp = new FormUtils().getFormJsonFromRepositoryOrAssets(requireContext(), formName);
                if (marp == null) {
                    return;
                }
                form = prepareMarpResultForm(marp, form, row);
            } else if (specimen == null && row.accepts(row.result)) {
                JsonFormUtils.getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), row.answerKey())
                        .put("value", row.result);
            }
            PrepTestResultsViewActivity.startResultsForm(requireContext(), form, row, specimen);
        } catch (JSONException | IllegalArgumentException | IllegalStateException e) {
            if (row.isCreatinine()) {
                Timber.w("Could not open the selected creatinine result (%s)", e.getClass().getSimpleName());
                showCreatinineMessage(R.string.prep_creatinine_result_unverified);
            } else {
                Timber.e(e);
            }
        }
    }

    private static final class RenderedSpecimen {
        final CommonPersonObjectClient client;
        final PrepCreatinineResults.Selection selection;

        RenderedSpecimen(CommonPersonObjectClient client, PrepCreatinineResults.Selection selection) {
            this.client = client;
            this.selection = selection;
        }
    }

    private void showCreatinineMessage(int message) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
    }

    static JSONObject prepareMarpResultForm(JSONObject marp, JSONObject translatedPrep, PrepTestResults.Row row)
            throws JSONException {
        JSONObject step = marp.getJSONObject("step1");
        JSONObject translatedStep = translatedPrep.getJSONObject("step1");
        JSONObject answer = JsonFormUtils.getFieldJSONObject(
                translatedStep.getJSONArray("fields"), PrepTestResults.answerKey(row.type));
        JSONObject marpAnswer = JsonFormUtils.getFieldJSONObject(step.getJSONArray("fields"), row.answerKey());
        step.put("title", translatedStep.getString("title"));
        marpAnswer.put("label", answer.getString("label"));
        marpAnswer.put("v_required", answer.getJSONObject("v_required"));
        if (row.accepts(row.result)) {
            marpAnswer.put("value", row.result);
        }
        JSONArray marpOptions = marpAnswer.getJSONArray("options");
        JSONArray translatedOptions = answer.getJSONArray("options");
        for (int i = 0; i < marpOptions.length(); i++) {
            JSONObject option = marpOptions.getJSONObject(i);
            option.put("text", JsonFormUtils.getFieldJSONObject(translatedOptions, option.getString("key")).getString("text"));
        }
        return marp;
    }
}
