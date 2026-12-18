package org.smartregister.chw.hf;

import android.app.Application;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.repository.Repository;
import org.smartregister.view.activity.DrishtiApplication;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class ReportingSessionTest {
    private DrishtiApplication previous;
    private HealthFacilityApplication app;
    private Repository startup;
    private Repository reports;

    @Before
    public void setUp() {
        previous = ReflectionHelpers.getStaticField(DrishtiApplication.class, "mInstance");
        app = mock(HealthFacilityApplication.class);
        ReflectionHelpers.setStaticField(DrishtiApplication.class, "mInstance", app);
        when(app.getApplicationContext()).thenReturn(RuntimeEnvironment.getApplication());
        startup = mock(Repository.class);
        when(app.getRepository()).thenReturn(startup);
        when(app.createReportingRepository()).thenCallRealMethod();
        reports = app.createReportingRepository();
    }

    @After
    public void tearDown() {
        ReflectionHelpers.setStaticField(DrishtiApplication.class, "mInstance", previous);
    }

    @Test
    public void monthlyReportReadsFromRepositoryCreatedAfterFirstLogin() {
        Repository authenticated = mock(Repository.class);
        when(app.getRepository()).thenReturn(authenticated);
        reports.getReadableDatabase();
        verify(authenticated).getReadableDatabase();
        verifyNoInteractions(startup);
    }

    @Test
    public void workerAndMonthlyReportFollowSubsequentRepositoryReplacement() {
        Repository first = mock(Repository.class);
        Repository second = mock(Repository.class);
        when(app.getRepository()).thenReturn(first);
        reports.getWritableDatabase();
        when(app.getRepository()).thenReturn(second);
        reports.getWritableDatabase();
        reports.getReadableDatabase();
        verify(first).getWritableDatabase();
        verify(second).getWritableDatabase();
        verify(second).getReadableDatabase();
        verifyNoInteractions(startup);
    }
}
