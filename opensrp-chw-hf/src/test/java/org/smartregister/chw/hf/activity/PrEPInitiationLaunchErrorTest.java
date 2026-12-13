package org.smartregister.chw.hf.activity;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.smartregister.chw.kvp.util.Constants.PrEP_FOLLOWUP_FORMS.INITIATION;
import static org.smartregister.chw.kvp.util.Constants.PrEP_FOLLOWUP_FORMS.VISIT_TYPE;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPInitiationLaunchErrorTest {
    @Test
    public void missingInitiationShowsEnglishError() {
        RuntimeEnvironment.setQualifiers("en");
        checkMissingForm(INITIATION, "unable to save visit");
    }

    @Test
    public void missingInitiationShowsKiswahiliError() {
        RuntimeEnvironment.setQualifiers("sw");
        checkMissingForm(INITIATION, "Imeshindwa kuitunza hii visit");
    }

    @Test
    public void missingVisitTypeStillUsesSharedError() {
        RuntimeEnvironment.setQualifiers("sw");
        checkMissingForm(VISIT_TYPE, RuntimeEnvironment.getApplication()
                .getString(org.smartregister.chw.kvp.R.string.error_unable_save_visit));
    }

    private void checkMissingForm(String formName, String message) {
        PrEPVisitActivity activity = mock(PrEPVisitActivity.class, CALLS_REAL_METHODS);
        doReturn(RuntimeEnvironment.getApplication().getResources()).when(activity).getResources();
        doNothing().when(activity).displayToast(any());
        BaseKvpVisitAction action = mock(BaseKvpVisitAction.class);
        when(action.getFormName()).thenReturn(formName);
        when(action.isEnabled()).thenReturn(true);

        activity.startForm(action);

        verify(activity).displayToast(message);
        verify(activity, never()).startFormActivity(any());
    }
}
