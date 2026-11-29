package org.smartregister.chw.hf.fragment;

import static com.vijay.jsonwizard.constants.JsonFormConstants.ENCOUNTER_TYPE;
import static com.vijay.jsonwizard.constants.JsonFormConstants.STEP1;

import android.view.View;

import androidx.annotation.MainThread;
import androidx.annotation.Nullable;

import com.vijay.jsonwizard.R;
import com.vijay.jsonwizard.customviews.ToasterLinearLayout;

import org.json.JSONObject;
import org.smartregister.chw.hf.fragment.PrEPEligibilityReasonDisplay.Reason;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/** Connects the existing Screening notes to the exact form and view that own them. */
public final class PrEPEligibilityWarningBinding {
    private static final String SCREENING_ENCOUNTER = "PrEP Screening";
    private static final String WARNING_ADDRESS = "step1:prompt_for_prep_ineligibility";
    private static final String ACUTE_HIV_ADDRESS = "step1:prompt_for_prep_ineligibility_acute_hiv";
    private static final String ELIGIBLE_ADDRESS = "step1:prompt_for_prep_eligibility";

    private final Executor mainThread;
    private final BiConsumer<View, Boolean> nativeVisibility;
    private JSONObject form;
    private Supplier<Set<Reason>> reasonSource;
    private View screeningRoot;
    // A widget write can schedule a refresh from a worker. Only the UI thread changes the page.
    private volatile Page currentPage;

    public PrEPEligibilityWarningBinding(Executor mainThread, BiConsumer<View, Boolean> nativeVisibility) {
        this.mainThread = mainThread;
        this.nativeVisibility = nativeVisibility;
    }

    @MainThread
    public void setForm(@Nullable JSONObject form) {
        JSONObject screeningForm = form != null && SCREENING_ENCOUNTER.equals(form.optString(ENCOUNTER_TYPE))
                ? form : null;
        if (this.form != screeningForm) {
            clearPage();
            screeningRoot = null;
            reasonSource = null;
            this.form = screeningForm;
        }
    }

    @MainThread
    public void setReasonSource(JSONObject form, @Nullable Supplier<Set<Reason>> source) {
        if (form != null && form == this.form) {
            reasonSource = source;
            refresh(form);
        }
    }

    @MainThread
    public void openPage(JSONObject form, View root, String step) {
        if (form != null && form == this.form) {
            clearPage();
            screeningRoot = STEP1.equals(step) ? root : null;
        }
    }

    @MainThread
    public void attach(View root, List<View> views) {
        if (screeningRoot == null || root != screeningRoot) {
            return;
        }
        clearPage();

        Map<View, Boolean> legacyVisibility = new LinkedHashMap<>();
        ToasterLinearLayout warning = null;
        for (View view : views) {
            if (!(view instanceof ToasterLinearLayout) || !Boolean.FALSE.equals(view.getTag(R.id.extraPopup))) {
                continue;
            }
            Object address = view.getTag(R.id.address);
            if (WARNING_ADDRESS.equals(address)) {
                warning = (ToasterLinearLayout) view;
            } else if (!ACUTE_HIV_ADDRESS.equals(address) && !ELIGIBLE_ADDRESS.equals(address)) {
                continue;
            }
            legacyVisibility.put(view, view.getVisibility() == View.VISIBLE);
        }
        if (warning != null) {
            Page page = new Page(form, root, warning, legacyVisibility);
            currentPage = page;
            root.addOnAttachStateChangeListener(page);
            refresh(form);
        }
    }

    @MainThread
    public void detach(View root) {
        if (root == screeningRoot) {
            screeningRoot = null;
            clearPage();
        }
    }

    private void clearPage() {
        Page page = currentPage;
        currentPage = null;
        if (page != null) {
            page.root.removeOnAttachStateChangeListener(page);
        }
    }

    public void refresh(JSONObject form) {
        Page page = currentPage;
        if (page != null && page.form == form) {
            mainThread.execute(() -> render(page));
        }
    }

    /** Retains Native Form's latest relevance so it can resume if the result is withdrawn. */
    @MainThread
    public boolean handlesNativeVisibility(View view, boolean visible) {
        Page page = currentPage;
        if (page == null || !page.legacyVisibility.containsKey(view)) {
            return false;
        }
        page.legacyVisibility.put(view, visible);
        return page.showingDisposition;
    }

    private void render(Page page) {
        if (page != currentPage || !page.warning.isAttachedToWindow()) {
            return;
        }
        Set<Reason> reasons = reasonSource == null ? null : reasonSource.get();
        if (reasons != null) {
            String message = PrEPEligibilityReasonDisplay.format(page.warning.getResources(), reasons);
            page.warning.setText(message);
            for (View note : page.legacyVisibility.keySet()) {
                boolean visible = note == page.warning && !message.isEmpty();
                if (!page.showingDisposition || (note.getVisibility() == View.VISIBLE) != visible) {
                    nativeVisibility.accept(note, visible);
                }
            }
            page.showingDisposition = true;
        } else if (page.showingDisposition) {
            page.showingDisposition = false;
            page.warning.setText(page.legacyText);
            page.legacyVisibility.forEach(nativeVisibility);
        }
    }

    private final class Page implements View.OnAttachStateChangeListener {
        private final JSONObject form;
        private final View root;
        private final ToasterLinearLayout warning;
        private final Map<View, Boolean> legacyVisibility;
        private final CharSequence legacyText;
        private boolean showingDisposition;

        private Page(JSONObject form, View root, ToasterLinearLayout warning, Map<View, Boolean> legacyVisibility) {
            this.form = form;
            this.root = root;
            this.warning = warning;
            this.legacyVisibility = legacyVisibility;
            this.legacyText = warning.getText();
        }

        @Override
        public void onViewAttachedToWindow(View view) {
            refresh(form);
        }

        @Override
        public void onViewDetachedFromWindow(View view) {
            // A detached page cannot render. The same view can be attached again by Android.
        }
    }
}
