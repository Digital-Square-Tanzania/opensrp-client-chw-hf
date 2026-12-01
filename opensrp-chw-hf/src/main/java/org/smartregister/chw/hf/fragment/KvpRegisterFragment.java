package org.smartregister.chw.hf.fragment;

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
    protected void openProfile(String baseEntityId) {
        KvpProfileActivity.startProfile(requireActivity(), baseEntityId);
    }

    @Override
    protected int getTitleString() {
        return R.string.kvp_clients;
    }
}
