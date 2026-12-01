package org.smartregister.chw.hf.fragment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;
import static org.smartregister.chw.hf.utils.HfReferralUtils.REGISTER_TYPE;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.database.sqlite.SQLiteDatabase;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.Context;
import org.smartregister.chw.core.utils.CoreConstants;
import org.smartregister.chw.hf.activity.AllClientsMemberProfileActivity;
import org.smartregister.chw.hf.activity.KvpProfileActivity;
import org.smartregister.chw.hf.adapter.FamilyMemberAdapter;
import org.smartregister.chw.hf.configs.AllClientsRegisterRowOptions;
import org.smartregister.chw.hf.provider.HfAllClientsRegisterQueryProvider;
import org.smartregister.chw.hf.utils.HfReferralUtils;
import org.smartregister.chw.hf.utils.MarpPrepRegistrationEntry;
import org.smartregister.chw.hf.utils.MarpPrepRegistrationReadback;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.commonregistry.CommonPersonObject;
import org.smartregister.commonregistry.CommonPersonObjectClient;
import org.smartregister.commonregistry.CommonRepository;
import org.smartregister.cursoradapter.RecyclerViewCursorAdapter;
import org.smartregister.dao.AbstractDao;
import org.smartregister.opd.OpdLibrary;
import org.smartregister.opd.configuration.OpdConfiguration;
import org.smartregister.opd.holders.OpdRegisterViewHolder;
import org.smartregister.repository.Repository;

import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class, shadows = {
        AllClientsMarpRegisterRouteTest.CipherDatabase.class,
        AllClientsMarpRegisterRouteTest.ShadowReferralDay.class
})
public class AllClientsMarpRegisterRouteTest {
    private static final String TABLE = "ec_family_member";
    private static final String MARP_CLIENT = "synthetic-marp-only";
    private static final String DUAL_CLIENT = "synthetic-marp-and-prep";
    private static final String INDEPENDENT_CLIENT = "synthetic-independent";
    private static final String MARP_ENTITY_EXTRA = org.smartregister.chw.kvp.util.Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID;
    private static final String GENERAL_ENTITY_EXTRA = org.smartregister.family.util.Constants.INTENT_KEY.BASE_ENTITY_ID;

    private ActivityController<FragmentActivity> controller;
    private final CommonRepository repository = mock(CommonRepository.class);
    private final Context context = mock(Context.class);
    private OpdLibrary originalOpdLibrary;
    private Repository originalRepository;
    private RegisterFragment register;
    private SQLiteDatabase sqlite;
    private net.zetetic.database.sqlcipher.SQLiteDatabase database;

    @Before
    public void setUp() {
        when(context.commonrepository(TABLE)).thenReturn(repository);
        originalOpdLibrary = ReflectionHelpers.getStaticField(OpdLibrary.class, "instance");
        originalRepository = ReflectionHelpers.getStaticField(AbstractDao.class, "repository");
        ReflectionHelpers.setStaticField(OpdLibrary.class, "instance", null);
        OpdLibrary.init(context, null, new OpdConfiguration.Builder(HfAllClientsRegisterQueryProvider.class)
                .setOpdRegisterRowOptions(AllClientsRegisterRowOptions.class)
                .build(), 1, 1);
        sqlite = SQLiteDatabase.create(null);
        sqlite.execSQL("CREATE TABLE ec_family (base_entity_id TEXT, primary_caregiver TEXT, "
                + "first_name TEXT, village_town TEXT, family_head TEXT)");
        sqlite.execSQL("INSERT INTO ec_family VALUES "
                + "('synthetic-family', 'synthetic-caregiver', 'Synthetic', 'Synthetic', 'synthetic-head')");
        sqlite.execSQL("CREATE TABLE ec_family_member (base_entity_id TEXT, relational_id TEXT)");
        sqlite.execSQL("CREATE TABLE ec_prep_register (base_entity_id TEXT, agreed_to_use_prep TEXT)");
        database = Shadow.newInstanceOf(net.zetetic.database.sqlcipher.SQLiteDatabase.class);
        Shadow.<CipherDatabase>extract(database).sqlite = sqlite;
        Repository familyRepository = mock(Repository.class);
        when(familyRepository.getReadableDatabase()).thenReturn(database);
        ReflectionHelpers.setStaticField(AbstractDao.class, "repository", familyRepository);
        controller = Robolectric.buildActivity(FragmentActivity.class).create();
        register = new RegisterFragment(context);
        controller.get().getSupportFragmentManager().beginTransaction().add(register, null).commitNow();
        register.attachAdapter();
    }

    @After
    public void tearDown() {
        if (controller != null) {
            controller.destroy();
        }
        ReflectionHelpers.setStaticField(OpdLibrary.class, "instance", originalOpdLibrary);
        ReflectionHelpers.setStaticField(AbstractDao.class, "repository", originalRepository);
        if (sqlite != null) {
            sqlite.close();
        }
    }

    @Test
    public void tappingMarpRowOpensSelectedMarpProfile() {
        tapRow(MARP_CLIENT, CoreConstants.REGISTER_TYPE.KVP);

        assertLaunchedProfile(KvpProfileActivity.class, MARP_ENTITY_EXTRA, MARP_CLIENT);
    }

    @Test
    public void tappingDualEnrolledRowStillOpensSelectedMarpProfile() {
        sqlite.execSQL("INSERT INTO ec_prep_register VALUES (?, 'yes')", new Object[]{DUAL_CLIENT});
        VisitRepository visits = mock(VisitRepository.class);
        when(visits.getWritableDatabase()).thenReturn(database);
        assertEquals(MarpPrepRegistrationEntry.REGISTERED,
                MarpPrepRegistrationReadback.read(visits, DUAL_CLIENT, 30, Calendar.getInstance()));

        tapRow(DUAL_CLIENT, CoreConstants.REGISTER_TYPE.KVP);

        assertLaunchedProfile(KvpProfileActivity.class, MARP_ENTITY_EXTRA, DUAL_CLIENT);
    }

    @Test
    public void tappingNonMarpIndependentRowStillOpensSelectedGeneralProfile() {
        tapRow(INDEPENDENT_CLIENT, CoreConstants.REGISTER_TYPE.INDEPENDENT);

        assertLaunchedProfile(AllClientsMemberProfileActivity.class, GENERAL_ENTITY_EXTRA, INDEPENDENT_CLIENT);
    }

    @Test
    public void familyMemberGeneralProfileActionStillOpensTheMarpClientGeneralProfile() {
        CommonPersonObjectClient client = new CommonPersonObjectClient(MARP_CLIENT,
                Collections.singletonMap(REGISTER_TYPE, CoreConstants.REGISTER_TYPE.KVP), "");
        client.setColumnmaps(Collections.singletonMap("entity_type", CoreConstants.TABLE_NAME.INDEPENDENT_CLIENT));
        FamilyMemberAdapter adapter = new FamilyMemberAdapter(controller.get(), Collections.emptyList(), true);

        adapter.goToOtherMemberProfileActivity(client, null);

        assertLaunchedProfile(AllClientsMemberProfileActivity.class, GENERAL_ENTITY_EXTRA, MARP_CLIENT);
    }

    private void tapRow(String id, String registerType) {
        sqlite.execSQL("INSERT INTO ec_family_member VALUES (?, 'synthetic-family')", new Object[]{id});
        Map<String, String> columns = new HashMap<>();
        columns.put(REGISTER_TYPE, registerType);
        columns.put("first_name", "Synthetic");
        columns.put("last_name", id);
        columns.put("dob", "1990-01-01T00:00:00.000+0000");
        CommonPersonObject person = new CommonPersonObject(id, null, columns, TABLE);
        person.setColumnmaps(columns);
        try (MatrixCursor cursor = new MatrixCursor(new String[]{"base_entity_id"})) {
            cursor.addRow(new Object[]{id});
            assertTrue(cursor.moveToFirst());
            when(repository.readAllcommonforCursorAdapter(cursor)).thenReturn(person);
            assertTrue(register.bindRow(cursor).childColumn.performClick());
        }
    }

    private void assertLaunchedProfile(Class<? extends Activity> profile, String extra, String id) {
        Intent intent = shadowOf(controller.get()).getNextStartedActivity();
        assertNotNull("Expected a profile launch for " + id, intent);
        assertEquals(new ComponentName(controller.get(), profile), intent.getComponent());
        assertEquals(id, intent.getStringExtra(extra));
    }

    public static final class RegisterFragment extends AllClientsRegisterFragment {
        private final Context context;

        RegisterFragment(Context context) {
            this.context = context;
        }

        @Override
        protected Context context() {
            return context;
        }

        void attachAdapter() {
            tablename = TABLE;
            clientsView = new RecyclerView(requireActivity());
            clientsView.setLayoutManager(new LinearLayoutManager(requireActivity()));
            initializeAdapter();
        }

        OpdRegisterViewHolder bindRow(MatrixCursor cursor) {
            OpdRegisterViewHolder row = (OpdRegisterViewHolder) clientAdapter.onCreateViewHolder(
                    clientsView, RecyclerViewCursorAdapter.Type.ITEM.ordinal());
            clientAdapter.onBindViewHolder(row, cursor);
            return row;
        }
    }

    @Implements(value = net.zetetic.database.sqlcipher.SQLiteDatabase.class, isInAndroidSdk = false)
    public static class CipherDatabase {
        private SQLiteDatabase sqlite;

        @Implementation
        protected Cursor rawQuery(String query, String[] args) {
            return sqlite.rawQuery(query, args);
        }

        @Implementation
        protected boolean inTransaction() {
            return sqlite.inTransaction();
        }

        @Implementation
        protected void beginTransactionNonExclusive() {
            sqlite.beginTransactionNonExclusive();
        }

        @Implementation
        protected void endTransaction() {
            sqlite.endTransaction();
        }
    }

    @Implements(HfReferralUtils.class)
    public static class ShadowReferralDay {
        @Implementation
        protected static void displayReferralDay(CommonPersonObjectClient client, String type, TextView label) {
            // Referral status has no bearing on opening the row profile.
        }
    }
}
