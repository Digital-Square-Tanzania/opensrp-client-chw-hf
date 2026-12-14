package org.smartregister.chw.hf.fragment;

import android.database.Cursor;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;

import androidx.core.content.ContextCompat;
import androidx.loader.app.LoaderManager;
import androidx.loader.content.CursorLoader;
import androidx.loader.content.Loader;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.RecyclerView;

import org.smartregister.chw.core.fragment.CoreKvpRegisterFragment;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.activity.KvpProfileActivity;
import org.smartregister.chw.hf.model.MarpRegisterFragmentModel;
import org.smartregister.chw.hf.presenter.KvpRegisterFragmentPresenter;
import org.smartregister.chw.hf.provider.MarpRegisterProvider;
import org.smartregister.configurableviews.model.View;
import org.smartregister.cursoradapter.RecyclerViewPaginatedAdapter;

import java.util.Set;

public class KvpRegisterFragment extends CoreKvpRegisterFragment {

    @Override
    public void setupViews(android.view.View view) {
        super.setupViews(view);

        // Keep the inherited decoration and its dimensions with an opaque MARP divider.
        for (int index = 0; index < clientsView.getItemDecorationCount(); index++) {
            RecyclerView.ItemDecoration decoration = clientsView.getItemDecorationAt(index);
            if (decoration instanceof DividerItemDecoration) {
                DividerItemDecoration divider = (DividerItemDecoration) decoration;
                Drawable inherited = divider.getDrawable();
                GradientDrawable solid = new GradientDrawable();
                solid.setSize(inherited.getIntrinsicWidth(), inherited.getIntrinsicHeight());
                solid.setColor(ContextCompat.getColor(view.getContext(), R.color.mama_kinara_divider));
                divider.setDrawable(solid);
                break;
            }
        }
    }

    @Override
    protected void initializePresenter() {
        if (getActivity() == null) {
            return;
        }
        presenter = new KvpRegisterFragmentPresenter(this, new MarpRegisterFragmentModel(), null);
    }

    @Override
    public void initializeAdapter(Set<View> visibleColumns) {
        MarpRegisterProvider provider = new MarpRegisterProvider(
                requireActivity(), paginationViewHandler, registerActionHandler, visibleColumns);
        clientAdapter = new RecyclerViewPaginatedAdapter(null, provider, context().commonrepository(tablename));
        clientAdapter.setCurrentlimit(20);
        clientsView.setAdapter(clientAdapter);
    }

    @Override
    public Loader<Cursor> onCreateLoader(int id, Bundle args) {
        if (id != LOADER_ID) {
            return super.onCreateLoader(id, args);
        }
        if (args != null) {
            clientAdapter.setCurrentoffset(0);
        }
        // Reuse Core's page query without its separate count. Fill the cursor on the worker
        // so the rows and their total are available before the UI binds the footer.
        CursorLoader pageQuery = (CursorLoader) super.onCreateLoader(id, null);
        return new CursorLoader(requireContext()) {
            @Override
            public Cursor loadInBackground() {
                Cursor page = pageQuery.loadInBackground();
                if (page != null) {
                    try {
                        page.getCount();
                    } catch (RuntimeException e) {
                        page.close();
                        throw e;
                    }
                }
                return page;
            }
        };
    }

    @Override
    public void onLoadFinished(Loader<Cursor> loader, Cursor cursor) {
        if (cursor != null && cursor.moveToFirst()) {
            clientAdapter.setTotalcount(cursor.getInt(cursor.getColumnIndexOrThrow(
                    MarpRegisterFragmentModel.PAGE_TOTAL_COLUMN)));
        } else if (cursor != null && clientAdapter.hasPreviousPage()) {
            // The last page may disappear when the register changes.
            showProgressView();
            clientAdapter.swapCursor(null);
            filterandSortExecute(countBundle());
            return;
        } else {
            clientAdapter.setTotalcount(0);
        }
        super.onLoadFinished(loader, cursor);
        setTotalPatients();
    }

    public void refreshAfterEnrollment() {
        if (getView() != null) {
            Loader<Cursor> loader = LoaderManager.getInstance(this).getLoader(LOADER_ID);
            if (loader != null) {
                loader.onContentChanged();
            }
        }
    }

    @Override
    protected void openProfile(String baseEntityId) {
        KvpProfileActivity.startProfile(requireActivity(), baseEntityId);
    }

    @Override
    protected int getTitleString() {
        return R.string.kvp_clients;
    }
}
