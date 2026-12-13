package org.smartregister.chw.hf.activity;

import static android.app.Activity.RESULT_OK;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.Context;
import org.smartregister.CoreLibrary;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.fragment.KvpRegisterFragment;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.commonregistry.CommonPersonObject;
import org.smartregister.commonregistry.CommonRepository;
import org.smartregister.domain.db.EventClient;
import org.smartregister.repository.AllSharedPreferences;
import org.smartregister.repository.BaseRepository;
import org.smartregister.receiver.SyncStatusBroadcastReceiver;
import org.smartregister.sync.ClientProcessorForJava;
import org.smartregister.sync.helper.ECSyncHelper;
import org.smartregister.util.Cache;
import org.smartregister.util.JsonFormUtils;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class, qualifiers = "en-land")
public class MarpRegisterPaginationTest {
    private static final String TABLE = Constants.TABLES.KVP_REGISTER;
    private static final String FAMILY_MEMBER = Constants.TABLES.FAMILY_MEMBER_TABLE;
    private final SQLiteDatabase database = SQLiteDatabase.create(null);
    private final List<Cursor> queries = new CopyOnWriteArrayList<>();
    private final AtomicReference<String> pendingEnrollment = new AtomicReference<>();
    private final AtomicInteger projected = new AtomicInteger();
    private final AtomicReference<Runnable> beforePageRead = new AtomicReference<>();
    private CountDownLatch allowEnrolment;
    private CountDownLatch enrolmentProjected;
    private CountDownLatch finishEnrolment;
    private Context previousContext;
    private KvpLibrary previousLibrary;
    private CoreLibrary previousCore;

    @Before
    public void setUp() throws Exception {
        database.execSQL("CREATE TABLE ec_kvp_register (id TEXT PRIMARY KEY, base_entity_id TEXT, "
                + "is_closed INTEGER, last_interacted_with INTEGER, client_group TEXT)");
        database.execSQL("CREATE TABLE ec_family_member (base_entity_id TEXT PRIMARY KEY, relational_id TEXT, "
                + "first_name TEXT, middle_name TEXT, last_name TEXT, dob TEXT, gender TEXT, "
                + "unique_id TEXT, phone_number TEXT, other_phone_number TEXT)");
        database.execSQL("CREATE TABLE ec_family (base_entity_id TEXT PRIMARY KEY, primary_caregiver TEXT, "
                + "family_head TEXT, village_town TEXT, first_name TEXT)");
        database.execSQL("INSERT INTO ec_family (base_entity_id) VALUES ('synthetic-family')");

        CommonRepository registerRepository = mock(CommonRepository.class);
        when(registerRepository.getCommonPersonObjectFromCursor(any(Cursor.class))).thenCallRealMethod();
        when(registerRepository.readAllcommonforCursorAdapter(any(Cursor.class))).thenCallRealMethod();
        when(registerRepository.rawCustomQueryForAdapter(anyString())).thenAnswer(call -> {
            String query = call.getArgument(0);
            if (!query.toLowerCase(Locale.ROOT).startsWith("select count(*)")) {
                Runnable beforeRead = beforePageRead.getAndSet(null);
                if (beforeRead != null) {
                    beforeRead.run();
                }
            }
            Cursor cursor = database.rawQuery(query, null);
            queries.add(cursor);
            return cursor;
        });

        Context context = mock(Context.class);
        AllSharedPreferences preferences = mock(AllSharedPreferences.class);
        when(preferences.fetchRegisteredANM()).thenReturn("synthetic-provider");
        when(context.IsUserLoggedOut()).thenReturn(false);
        when(context.updateApplicationContext(any(android.content.Context.class))).thenReturn(context);
        when(context.applicationContext()).thenReturn(RuntimeEnvironment.getApplication());
        when(context.typefaceCache()).thenReturn(new Cache<>());
        when(context.allSharedPreferences()).thenReturn(preferences);
        when(context.commonrepository(TABLE)).thenReturn(registerRepository);
        when(context.getStringResource(org.smartregister.R.string.search_hint)).thenReturn("Search");
        CommonRepository members = mock(CommonRepository.class);
        when(context.commonrepository(FAMILY_MEMBER)).thenReturn(members);
        when(members.findByBaseEntityId(anyString())).thenAnswer(call -> {
            CommonPersonObject person = new CommonPersonObject(call.getArgument(0), null, Map.of(), "synthetic");
            person.setColumnmaps(Map.of("first_name", "Sample", "last_name", "Enrollment",
                    "gender", "Male", "dob", "1990-01-01T00:00:00.000Z"));
            return person;
        });
        previousContext = Context.getInstance();
        Context.setInstance(context);
        previousCore = ReflectionHelpers.getStaticField(CoreLibrary.class, "instance");
        CoreLibrary.reset(context);
        SyncStatusBroadcastReceiver.init(RuntimeEnvironment.getApplication());

        ECSyncHelper sync = mock(ECSyncHelper.class);
        KvpLibrary library = mock(KvpLibrary.class);
        ClientProcessorForJava processor = mock(ClientProcessorForJava.class);
        when(library.context()).thenReturn(context);
        when(library.getEcSyncHelper()).thenReturn(sync);
        when(library.getClientProcessorForJava()).thenReturn(processor);
        EventClient batchEntry = mock(EventClient.class);
        when(sync.getEvents(any(java.util.Date.class), eq(BaseRepository.TYPE_Unprocessed)))
                .thenReturn(Collections.singletonList(batchEntry));
        doAnswer(call -> {
            assertEquals(Constants.EVENT_TYPE.KVP_REGISTRATION, ((JSONObject) call.getArgument(1)).getString("eventType"));
            if (allowEnrolment != null) {
                assertTrue("List did not start its page query", allowEnrolment.await(5, TimeUnit.SECONDS));
            }
            pendingEnrollment.set(call.getArgument(0));
            return null;
        }).when(sync).addEvent(anyString(), any(JSONObject.class), eq(BaseRepository.TYPE_Unprocessed));
        // Model the local projection at the processor boundary. The real form result, event
        // construction, write scheduling, completion callback and list loader all run.
        doAnswer(call -> {
            String id = pendingEnrollment.getAndSet(null);
            if (id != null) {
                insertRegisterRow(id, projected.incrementAndGet());
                if (enrolmentProjected != null) {
                    enrolmentProjected.countDown();
                    assertTrue("Test did not release the save callback", finishEnrolment.await(6, TimeUnit.SECONDS));
                }
            }
            return null;
        }).when(processor).processClient(Collections.singletonList(batchEntry));
        previousLibrary = ReflectionHelpers.getStaticField(KvpLibrary.class, "instance");
        ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", library);
    }

    @After
    public void tearDown() throws InterruptedException {
        try {
            await(() -> queries.stream().allMatch(Cursor::isClosed));
        } finally {
            queries.stream().filter(cursor -> !cursor.isClosed()).forEach(Cursor::close);
            SyncStatusBroadcastReceiver.destroy(RuntimeEnvironment.getApplication());
            ReflectionHelpers.setStaticField(KvpLibrary.class, "instance", previousLibrary);
            ReflectionHelpers.setStaticField(CoreLibrary.class, "instance", previousCore);
            Context.setInstance(previousContext);
            database.close();
        }
    }

    @Test
    public void firstClientAndSecondPageAppearOnFirstDraw() throws Exception {
        try (ActivityController<HostRegister> entry = openRegister()) {
            await(() -> cursorCount(entry.get().register()) == 0);
            assertFooter(entry.get().register(), "Page 1 of 0", false, false);
            submit(entry.get(), "first");
            await(() -> entry.get().completedSaves == 1);
            assertEquals(1, projected.get());
        }
        try (ActivityController<HostRegister> list = openRegister()) {
            KvpRegisterFragment register = list.get().register();
            await(() -> cursorCount(register) == 1);
            assertFooter(register, "Page 1 of 1", false, false);
            for (int i = 2; i <= 20; i++) {
                insertRegisterRow("seed-" + i, i);
            }
            projected.set(20);
            submit(list.get(), "twenty-first");
            await(() -> list.get().completedSaves == 1);
            assertEquals(21, projected.get());
        }
        try (ActivityController<HostRegister> list = openRegister()) {
            KvpRegisterFragment register = list.get().register();
            await(() -> cursorCount(register) == 20);
            View pageOne = assertFooter(register, "Page 1 of 2", true, false);
            pageOne.findViewById(org.smartregister.R.id.btn_next_page).performClick();
            await(() -> cursorCount(register) == 1);
            View pageTwo = assertFooter(register, "Page 2 of 2", false, true);
            pageTwo.findViewById(org.smartregister.R.id.btn_previous_page).performClick();
            await(() -> cursorCount(register) == 20);
            assertFooter(register, "Page 1 of 2", true, false);
        }
    }

    @Test
    public void registrationBetweenCountAndRowsUpdatesTheFirstDraw() throws Exception {
        try (ActivityController<HostRegister> activity = openRegister()) {
            KvpRegisterFragment register = activity.get().register();
            await(() -> cursorCount(register) == 0);
            assertFooter(register, "Page 1 of 0", false, false);
            submitDuringPageRead(activity, "first");
            try {
                await(() -> cursorCount(register) == 1);
                assertFooter(register, "Page 1 of 1", false, false);
            } finally {
                finishEnrolment.countDown();
                await(() -> activity.get().completedSaves == 1);
            }
        }
    }

    @Test
    public void registrationBetweenCountAndRowsOpensTheSecondPage() throws Exception {
        for (int i = 1; i <= 20; i++) {
            insertRegisterRow("seed-" + i, i);
        }
        projected.set(20);
        try (ActivityController<HostRegister> activity = openRegister()) {
            KvpRegisterFragment register = activity.get().register();
            await(() -> cursorCount(register) == 20);
            assertFooter(register, "Page 1 of 1", false, false);
            Cursor before = register.getClientsCursorAdapter().getCursor();
            submitDuringPageRead(activity, "twenty-first");
            try {
                await(() -> cursorCount(register) == 20 && register.getClientsCursorAdapter().getCursor() != before);
                assertFooter(register, "Page 1 of 2", true, false);
            } finally {
                finishEnrolment.countDown();
                await(() -> activity.get().completedSaves == 1);
            }
            View pageOne = assertFooter(register, "Page 1 of 2", true, false);
            pageOne.findViewById(org.smartregister.R.id.btn_next_page).performClick();
            await(() -> cursorCount(register) == 1);
            View pageTwo = assertFooter(register, "Page 2 of 2", false, true);
            pageTwo.findViewById(org.smartregister.R.id.btn_previous_page).performClick();
            await(() -> cursorCount(register) == 20);
            View firstPage = assertFooter(register, "Page 1 of 2", true, false);
            firstPage.findViewById(org.smartregister.R.id.btn_next_page).performClick();
            await(() -> cursorCount(register) == 1);
            database.execSQL("UPDATE ec_kvp_register SET is_closed = 1 WHERE base_entity_id = 'seed-1'");
            register.filterandSortExecute();
            await(() -> cursorCount(register) == 20);
            assertFooter(register, "Page 1 of 1", false, false);
        }
    }

    @Test
    public void completionRefreshesAListThatLoadedBeforeProjection() throws Exception {
        try (ActivityController<HostRegister> activity = openRegister()) {
            KvpRegisterFragment register = activity.get().register();
            await(() -> cursorCount(register) == 0);
            Cursor before = register.getClientsCursorAdapter().getCursor();
            activity.pause();
            allowEnrolment = new CountDownLatch(1);
            submit(activity.get(), "first");
            activity.resume();
            try {
                await(() -> cursorCount(register) == 0
                        && register.getClientsCursorAdapter().getCursor() != before);
            } finally {
                allowEnrolment.countDown();
            }
            await(() -> activity.get().completedSaves == 1);
            assertEquals(1, projected.get());
            await(() -> cursorCount(register) == 1);
            assertFooter(register, "Page 1 of 1", false, false);
        }
    }

    private void submitDuringPageRead(ActivityController<HostRegister> activity, String id) throws Exception {
        activity.pause();
        allowEnrolment = new CountDownLatch(1);
        enrolmentProjected = new CountDownLatch(1);
        finishEnrolment = new CountDownLatch(1);
        beforePageRead.set(() -> {
            allowEnrolment.countDown();
            try {
                assertTrue("Enrollment did not reach the register table", enrolmentProjected.await(5, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        });
        submit(activity.get(), id);
        activity.resume();
    }

    private ActivityController<HostRegister> openRegister() {
        ActivityController<HostRegister> controller = Robolectric.buildActivity(HostRegister.class);
        controller.get().setTheme(R.style.HFTheme_NoActionBar);
        return controller.setup();
    }

    private void submit(HostRegister activity, String id) throws Exception {
        database.execSQL("INSERT INTO ec_family_member (base_entity_id, relational_id, first_name, unique_id) "
                + "VALUES (?, 'synthetic-family', 'Sample', ?)", new Object[]{id, id});
        JSONObject form;
        try (InputStream file = activity.getAssets().open("json.form/kvp_screening_male.json")) {
            form = new JSONObject(new String(file.readAllBytes(), StandardCharsets.UTF_8));
        }
        form.put("entity_id", id);
        form.getJSONObject("metadata").put("encounter_location", "synthetic-clinic");
        for (Map.Entry<String, String> field : Map.of("should_enroll", "yes", "client_group", "fisherfolk",
                "birth_region", "Arusha").entrySet()) {
            JsonFormUtils.getFieldJSONObject(KvpJsonFormUtils.kvpFormFields(form), field.getKey())
                    .put("value", field.getValue());
        }
        activity.submit(form);
    }

    private void insertRegisterRow(String id, int ordering) {
        database.execSQL("INSERT OR IGNORE INTO ec_family_member (base_entity_id, relational_id, first_name, unique_id) "
                + "VALUES (?, 'synthetic-family', 'Sample', ?)", new Object[]{id, id});
        database.execSQL("INSERT INTO ec_kvp_register VALUES (?, ?, 0, ?, 'fisherfolk')",
                new Object[]{id, id, ordering});
    }

    private int cursorCount(KvpRegisterFragment register) {
        Cursor cursor = register.getClientsCursorAdapter().getCursor();
        return cursor == null ? -1 : cursor.getCount();
    }

    private View assertFooter(KvpRegisterFragment register, String text, boolean next, boolean previous) {
        RecyclerView.Adapter adapter = register.clientsView.getAdapter();
        int position = adapter.getItemCount() - 1;
        RecyclerView.ViewHolder footer = adapter.createViewHolder(register.clientsView, adapter.getItemViewType(position));
        adapter.bindViewHolder(footer, position);
        assertEquals(text, ((TextView) footer.itemView.findViewById(org.smartregister.R.id.txt_page_info)).getText().toString());
        assertEquals(next ? View.VISIBLE : View.INVISIBLE, footer.itemView.findViewById(org.smartregister.R.id.btn_next_page).getVisibility());
        assertEquals(previous ? View.VISIBLE : View.INVISIBLE, footer.itemView.findViewById(org.smartregister.R.id.btn_previous_page).getVisibility());
        return footer.itemView;
    }

    private void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }
        assertTrue("Timed out waiting for main-thread delivery", condition.getAsBoolean());
    }

    public static class HostRegister extends KvpRegisterActivity {
        private int completedSaves;

        KvpRegisterFragment register() {
            return (KvpRegisterFragment) mBaseFragment;
        }

        void submit(JSONObject form) {
            onActivityResult(Constants.REQUEST_CODE_GET_JSON, RESULT_OK,
                    new Intent().putExtra(Constants.JSON_FORM_EXTRA.JSON, form.toString()));
        }

        @Override
        public void hideProgressDialog() {
            super.hideProgressDialog();
            completedSaves++;
        }
    }
}
