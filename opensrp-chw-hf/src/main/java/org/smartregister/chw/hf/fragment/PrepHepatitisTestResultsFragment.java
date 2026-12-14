package org.smartregister.chw.hf.fragment;

import static org.smartregister.chw.cdp.util.DBConstants.KEY.FORM_SUBMISSION_ID;
import static org.smartregister.chw.kvp.util.TimeUtils.getElapsedDays;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.View;
import android.view.ViewGroup;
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
        Context localized = resultLabelContext(view.getContext());
        TextView toolbarTitle = requireActivity().findViewById(org.smartregister.chw.kvp.R.id.textview_title);
        if (toolbarTitle != null) {
            toolbarTitle.setText(localized.getString(R.string.prep_test_results));
        }
        TextView title = view.findViewById(org.smartregister.chw.kvp.R.id.txt_title_label);
        if (title != null) {
            int titleId = PrepTestResultsViewActivity.title(baseEntityId, includeMarp);
            title.setText(localized.getString(titleId));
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
            public RegisterViewHolder createViewHolder(ViewGroup parent) {
                return new RegisterViewHolder(inflater().inflate(R.layout.prep_test_result_row, parent, false));
            }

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

        boolean creatinine = PrepTestResults.CRCL.equals(type);
        boolean prepResult = "1".equals(row.get(KvpHepatitisTestResultsFragmentModel.IS_PREP_RESULT));
        boolean waiting = StringUtils.isBlank(result);
        boolean showPendingHepatitis = waiting && !includeMarp && HepatitisCollectionDate.isHepatitis(type);
        boolean editable = testDate != null && getElapsedDays(testDate.toDate()) < 30
                && (!creatinine || PrepTestResults.isCreatinineCategory(result));
        PrepCreatinineResults.Selection exact = null;
        if (creatinine && prepResult) {
            try {
                exact = PrepCreatinineResults.readSelected(PrepCreatinineResults.store(requireContext()),
                        PrepTestResults.renderedCreatinine(row.get(DBConstants.KEY.BASE_ENTITY_ID),
                                row.get(DBConstants.KEY.ENTITY_ID), row.get(FORM_SUBMISSION_ID), date, result));
            } catch (IllegalArgumentException | IllegalStateException e) {
                Timber.w("Could not verify the displayed creatinine row");
            }
            if (exact != null) {
                waiting = exact.status == PrepCreatinineResults.SpecimenStatus.PENDING;
                editable = !waiting && exact.canEdit();
            }
        }
        Context localized = resultLabelContext(holder.itemView.getContext());
        if (creatinine) {
            bindCreatinineCard(holder, localized, exact, result, waiting);
        } else {
            bindOtherResult(holder, localized, row, type, result, testDate, showPendingHepatitis);
        }
        holder.testResultsWrapper.setVisibility(!waiting || creatinine || showPendingHepatitis ? View.VISIBLE : View.GONE);
        boolean showAction = waiting ? !creatinine || !prepResult || exact != null : editable;
        holder.dueWrapper.setVisibility(showAction ? View.VISIBLE : View.GONE);
        int action = waiting ? R.string.prep_record_test_results : R.string.prep_edit_test_results;
        holder.recordTestResults.setText(localized.getString(action));
        holder.recordTestResults.setTag(exact == null ? client : new RenderedSpecimen(client, exact));
        holder.recordTestResults.setTag(org.smartregister.chw.kvp.R.id.VIEW_ID, CLICK_VIEW_NORMAL);
        holder.recordTestResults.setOnClickListener(registerActionHandler);
    }

    private void bindOtherResult(TestResultsViewProvider.RegisterViewHolder holder, Context localized,
                                 Map<String, String> row, String type, String result, DateTime testDate,
                                 boolean showPendingHepatitis) {
        if (StringUtils.contains(type, PrepTestResults.HBV)) {
            holder.testType.setText(localized.getString(R.string.marp_hepatitis_result_type_b));
        } else if (StringUtils.contains(type, PrepTestResults.HCV)) {
            holder.testType.setText(localized.getString(R.string.marp_hepatitis_result_type_c));
        } else {
            holder.testType.setText(type);
        }
        boolean hepatitis = HepatitisCollectionDate.isHepatitis(type);
        LocalDate collectionDay = hepatitis ? HepatitisCollectionDate.documentedDay(baseEntityId, row)
                : (testDate == null ? null : testDate.toLocalDate());
        String dateLabel = null;
        if (collectionDay != null) {
            dateLabel = localized.getString(R.string.prep_specimen_collection_date, collectionDay.toString("dd-MM-yyyy"));
        } else if (hepatitis && !includeMarp) {
            dateLabel = localized.getString(R.string.prep_hepatitis_date_not_recorded);
        }
        bindDate(holder, dateLabel);
        if (showPendingHepatitis) {
            holder.testResult.setText(localized.getString(R.string.prep_hepatitis_waiting_for_result));
        } else if ("negative".equalsIgnoreCase(result)) {
            holder.testResult.setText(localized.getString(R.string.prep_hepatitis_negative));
        } else if ("positive".equalsIgnoreCase(result)) {
            holder.testResult.setText(localized.getString(R.string.prep_hepatitis_positive));
        } else {
            holder.testResult.setText(result);
        }
    }

    private static void bindDate(TestResultsViewProvider.RegisterViewHolder holder, String label) {
        holder.testDate.setText(label);
        holder.itemView.findViewById(org.smartregister.chw.kvp.R.id.rlTestDateWrapper)
                .setVisibility(StringUtils.isBlank(label) ? View.GONE : View.VISIBLE);
    }

    private void bindCreatinineCard(TestResultsViewProvider.RegisterViewHolder holder, Context localized,
                                   PrepCreatinineResults.Selection exact, String projectedResult, boolean waiting) {
        holder.testType.setText(localized.getString(R.string.prep_creatinine_test_type));

        bindCreatinineSpecimenDetails(holder, localized, exact);

        CharSequence display = projectedResult;
        // Legacy result forms stored a category key. Their threshold captions are the same in both languages.
        if ("less_than_60".equals(projectedResult)) {
            display = "< 60 ml/min";
        } else if ("greater_than_60".equals(projectedResult)) {
            display = "> 60 ml/min";
        }
        if (waiting) {
            display = localized.getString(R.string.prep_creatinine_waiting_for_result);
        } else if (exact != null && exact.status == PrepCreatinineResults.SpecimenStatus.LOST) {
            display = localized.getString(R.string.prep_creatinine_lab_confirmed_lost);
        } else if (exact != null && exact.result != null) {
            display = creatinineResultText(localized, exact);
        }
        holder.testResult.setText(display);
    }

    private void bindCreatinineSpecimenDetails(TestResultsViewProvider.RegisterViewHolder holder, Context localized,
                                               PrepCreatinineResults.Selection exact) {
        String day = exact == null ? null : exact.collectionLabel(null);
        String identifier = exact == null ? null : exact.identifierLabel(null);
        String details = day == null ? "" : localized.getString(R.string.prep_specimen_collection_date, day);
        if (identifier != null) {
            details += (details.isEmpty() ? "" : "\n")
                    + localized.getString(R.string.prep_creatinine_specimen_identifier, identifier);
        }
        bindDate(holder, details);
    }

    private CharSequence creatinineResultText(Context localized, PrepCreatinineResults.Selection exact) {
        SpannableStringBuilder reading = new SpannableStringBuilder(
                localized.getString(R.string.prep_creatinine_card_clearance, exact.result.displayedClearance()));
        reading.setSpan(new StyleSpan(Typeface.BOLD), 0, reading.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        String serumReading = exact.result.serumReading();
        if (serumReading != null) {
            reading.append('\n').append(localized.getString(R.string.prep_serum_creatinine_result, serumReading));
        }
        String resultDay = exact.resultDateLabel();
        if (resultDay != null) {
            reading.append('\n').append(localized.getString(R.string.prep_creatinine_result_date, resultDay));
        }
        return reading;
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
