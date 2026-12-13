package org.smartregister.chw.hf.fragment;

import static org.smartregister.chw.hf.utils.Constants.ENABLE_DATE_RANGE_FILTER;
import static org.smartregister.chw.hf.utils.Constants.ENABLE_HIV_STATUS_FILTER;
import static org.smartregister.chw.hf.utils.Constants.ENABLE_PREP_STATUS_FILTER;
import static org.smartregister.chw.hf.utils.Constants.FILTERS_ENABLED;
import static org.smartregister.chw.hf.utils.Constants.FILTER_APPOINTMENT_DATE;
import static org.smartregister.chw.hf.utils.Constants.FILTER_APPOINTMENT_DATE_RANGE_END_DATE;
import static org.smartregister.chw.hf.utils.Constants.FILTER_APPOINTMENT_DATE_RANGE_START_DATE;
import static org.smartregister.chw.hf.utils.Constants.FILTER_HIV_STATUS;
import static org.smartregister.chw.hf.utils.Constants.FILTER_IS_REFERRED;
import static org.smartregister.chw.hf.utils.Constants.FILTER_PREP_STATUS;
import static org.smartregister.chw.hf.utils.Constants.REQUEST_FILTERS;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.loader.content.CursorLoader;
import androidx.loader.content.Loader;

import com.google.android.material.tabs.TabLayout;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.smartregister.chw.anc.util.DBConstants;
import org.smartregister.chw.core.fragment.CoreKvpRegisterFragment;
import org.smartregister.chw.core.utils.CoreConstants;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.activity.PrEPProfileActivity;
import org.smartregister.chw.hf.activity.RegisterFilterActivity;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.dao.PrEPOverdueQuery;
import org.smartregister.chw.hf.utils.PrEPStatusLabel;
import org.smartregister.chw.kvp.provider.KvpRegisterProvider;
import org.smartregister.chw.hf.model.PrepRegisterFragmentModel;
import org.smartregister.chw.hf.presenter.PrEPRegisterFragmentPresenter;
import org.smartregister.view.contract.SmartRegisterClient;
import org.smartregister.cursoradapter.RecyclerViewPaginatedAdapter;
import org.smartregister.cursoradapter.SmartRegisterQueryBuilder;

import java.text.MessageFormat;
import java.util.Set;

import timber.log.Timber;

public class PrEPRegisterFragment extends CoreKvpRegisterFragment implements android.view.View.OnClickListener {
    private int appointmentTab;
    private String appointmentDate;
    private String appointmentStartDate;
    private String appointmentEndDate;
    private String filterHivStatus;
    private String filterPrepStatus;
    private boolean filterIsReferred = false;
    private boolean filterEnabled = false;
    private TextView filterSortTextView;

    @Override
    protected void initializePresenter() {
        if (getActivity() == null) {
            return;
        }
        presenter = new PrEPRegisterFragmentPresenter(this, new PrepRegisterFragmentModel(), null);
    }

    @Override
    protected int getTitleString() {
        return R.string.menu_prep;
    }

    @Override
    public void initializeAdapter(Set<org.smartregister.configurableviews.model.View> visibleColumns) {
        KvpRegisterProvider provider = new KvpRegisterProvider(requireActivity(), paginationViewHandler,
                registerActionHandler, visibleColumns) {
            @Override
            public void getView(Cursor cursor, SmartRegisterClient client, RegisterViewHolder holder) {
                super.getView(cursor, client, holder);
                PrEPStatusLabel.bind(holder.tvPrepStatus, cursor.getString(cursor.getColumnIndexOrThrow("prep_status")));
            }
        };
        clientAdapter = new RecyclerViewPaginatedAdapter(null, provider, context().commonrepository(tablename));
        clientAdapter.setCurrentlimit(20);
        clientsView.setAdapter(clientAdapter);
    }

    @Override
    protected void openProfile(String baseEntityId) {
        PrEPProfileActivity.startProfile(requireActivity(), baseEntityId);
    }

    @Override
    public void setupViews(android.view.View view) {
        super.setupViews(view);

        android.view.View sortFilterBarLayout = view.findViewById(org.smartregister.chw.core.R.id.register_sort_filter_bar_layout);
        sortFilterBarLayout.setVisibility(android.view.View.GONE);

        android.view.View dueOnlyLayout = view.findViewById(org.smartregister.chw.core.R.id.due_only_layout);
        dueOnlyLayout.setVisibility(android.view.View.GONE);

        android.view.View filterSortLayout = view.findViewById(org.smartregister.chw.core.R.id.filter_sort_layout);
        filterSortTextView = view.findViewById(org.smartregister.chw.core.R.id.filter_text_view);
        filterSortTextView.setText(R.string.filter);

        filterSortLayout.setVisibility(android.view.View.VISIBLE);
        filterSortLayout.setOnClickListener(this);

        setUpTabLayout(view, true);

    }

    @Override
    public void onClick(android.view.View view) {
        if (view.getId() == R.id.filter_sort_layout) {
            Intent intent = new Intent(getContext(), RegisterFilterActivity.class);
            intent.putExtra(FILTERS_ENABLED, filterEnabled);
            intent.putExtra(FILTER_HIV_STATUS, filterHivStatus);
            intent.putExtra(FILTER_PREP_STATUS, filterPrepStatus);
            intent.putExtra(FILTER_IS_REFERRED, filterIsReferred);
            intent.putExtra(FILTER_APPOINTMENT_DATE, appointmentDate);
            intent.putExtra(FILTER_APPOINTMENT_DATE_RANGE_START_DATE, appointmentStartDate);
            intent.putExtra(FILTER_APPOINTMENT_DATE_RANGE_END_DATE, appointmentEndDate);
            intent.putExtra(ENABLE_HIV_STATUS_FILTER, false);
            intent.putExtra(ENABLE_PREP_STATUS_FILTER, true);
            intent.putExtra(ENABLE_DATE_RANGE_FILTER, true);
            ((Activity) getContext()).startActivityForResult(intent, REQUEST_FILTERS);
        }

    }

    public void onFiltersUpdated(int requestCode, @Nullable Intent data) {
        if (requestCode == REQUEST_FILTERS) {
            if (data != null) {
                filterEnabled = data.getBooleanExtra(FILTERS_ENABLED, false);
                if (filterEnabled) {
                    setTextViewDrawableColor(filterSortTextView, R.color.hf_accent_yellow);
                    filterSortTextView.setText(R.string.filter_applied);
                    filterHivStatus = data.getStringExtra(FILTER_HIV_STATUS);
                    filterPrepStatus = data.getStringExtra(FILTER_PREP_STATUS);
                    filterIsReferred = data.getBooleanExtra(FILTER_IS_REFERRED, false);
                    appointmentDate = data.getStringExtra(FILTER_APPOINTMENT_DATE);
                    appointmentStartDate = data.getStringExtra(FILTER_APPOINTMENT_DATE_RANGE_START_DATE);
                    appointmentEndDate = data.getStringExtra(FILTER_APPOINTMENT_DATE_RANGE_END_DATE);
                    filter(prepClientsSearchText(), "", ((PrEPRegisterFragmentPresenter) presenter()).getDueFilterCondition(appointmentStartDate, appointmentEndDate, filterIsReferred, filterPrepStatus, getContext()), false);
                } else {
                    setTextViewDrawableColor(filterSortTextView, R.color.grey);
                    filterSortTextView.setText(R.string.filter);
                }
            }
        }
    }


    private String prepClientsSearchText() {
        String searchTextInput;
        if (this.getSearchView() == null) {
            searchTextInput = "";
        } else {
            searchTextInput = this.getSearchView().getText().toString();
        }
        return searchTextInput;
    }

    private void setTextViewDrawableColor(TextView textView, int color) {
        for (Drawable drawable : textView.getCompoundDrawablesRelative()) {
            if (drawable != null) {
                drawable.setColorFilter(new PorterDuffColorFilter(ContextCompat.getColor(textView.getContext(), color), PorterDuff.Mode.SRC_IN));
            }
        }
    }

    @Override
    public Loader<Cursor> onCreateLoader(int id, final Bundle args) {
        if (id == LOADER_ID) {
            return new CursorLoader(getActivity()) {
                @Override
                public Cursor loadInBackground() {
                    // Count query
                    final String COUNT = "count_execute";
                    if (args != null && args.getBoolean(COUNT)) {
                        countExecute();
                    }
                    String query = defaultFilterAndSortQuery();
                    return commonRepository().rawCustomQueryForAdapter(query);
                }
            };
        }
        return super.onCreateLoader(id, args);
    }

    @Override
    public void countExecute() {
        try (Cursor cursor = commonRepository().rawCustomQueryForAdapter(
                "SELECT count(*) FROM (" + filteredQuery() + ")")) {
            if (cursor.moveToFirst()) {
                clientAdapter.setTotalcount(cursor.getInt(0));
            }
            clientAdapter.setCurrentlimit(20);
            clientAdapter.setCurrentoffset(0);
        } catch (Exception e) {
            Timber.e(e);
        }
    }

    private String defaultFilterAndSortQuery() {
        SmartRegisterQueryBuilder query = new SmartRegisterQueryBuilder(filteredQuery());
        return query.Endquery(query.addlimitandOffset(query.orderbyCondition(Sortqueries),
                clientAdapter.getCurrentlimit(), clientAdapter.getCurrentoffset()));
    }

    private String filteredQuery() {
        StringBuilder query = new StringBuilder(new PrepRegisterFragmentModel().mainSelect(tablename,
                presenter().getMainCondition()));
        if (StringUtils.isNotBlank(filters)) {
            String term = filters.replace("'", "''");
            query.append(MessageFormat.format(" AND ( {0}.{1} LIKE ''%{2}%'' ",
                    CoreConstants.TABLE_NAME.FAMILY_MEMBER, DBConstants.KEY.FIRST_NAME, term));
            query.append(MessageFormat.format(" OR {0}.{1} LIKE ''%{2}%'' ",
                    CoreConstants.TABLE_NAME.FAMILY_MEMBER, DBConstants.KEY.LAST_NAME, term));
            query.append(MessageFormat.format(" OR {0}.{1} LIKE ''%{2}%'' ",
                    CoreConstants.TABLE_NAME.FAMILY_MEMBER, DBConstants.KEY.MIDDLE_NAME, term));
            query.append(MessageFormat.format(" OR {0}.{1} LIKE ''%{2}%'' ) ",
                    CoreConstants.TABLE_NAME.FAMILY_MEMBER, DBConstants.KEY.UNIQUE_ID, term));
        }
        if (filterEnabled) {
            query.append(((PrEPRegisterFragmentPresenter) presenter()).getDueFilterCondition(
                    appointmentStartDate, appointmentEndDate, filterIsReferred, filterPrepStatus, getContext()));
        }
        LocalDate day = PrEPScreeningHivHistory.clinicDay();
        if (appointmentTab == 1) {
            query.append(" AND saved_follow_up.hiv_positive = 0 AND (saved_follow_up.test_due = 1"
                    + " OR (saved_follow_up.appointment_day = '").append(day)
                    .append("' AND saved_follow_up.last_visit_day < saved_follow_up.appointment_day))");
        } else if (appointmentTab == 2) {
            query.append(" AND saved_follow_up.hiv_positive = 0 AND saved_follow_up.test_due = 0"
                    + " AND saved_follow_up.appointment_day = '").append(day.plusDays(1)).append("'");
        } else if (appointmentTab == 3) {
            query.append(" AND ").append(PrEPOverdueQuery.isOverdue("saved_follow_up", day));
        }
        return query.toString();
    }

    @Override
    protected int getLayout() {
        return R.layout.fragment_prep_register;
    }


    protected void setUpTabLayout(View view, boolean enabled) {
        TabLayout tabLayout = view.findViewById(R.id.tab_layout);
        if (enabled) {
            tabLayout.setVisibility(View.VISIBLE);
            tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
                @Override
                public void onTabSelected(TabLayout.Tab tab) {
                    appointmentTab = tab.getPosition();
                    filterandSortExecute();
                }

                @Override
                public void onTabUnselected(TabLayout.Tab tab) {
                    //do something
                }

                @Override
                public void onTabReselected(TabLayout.Tab tab) {
                    //do something
                }
            });
        }
    }

}
