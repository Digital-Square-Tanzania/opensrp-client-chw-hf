package org.smartregister.chw.hf.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.VectorDrawable;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.joda.time.LocalDate;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.smartregister.CoreLibrary;
import org.smartregister.chw.core.model.CoreKvpRegisterFragmentModel;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.activity.KvpProfileActivity;
import org.smartregister.chw.hf.fragment.KvpRegisterFragment;
import org.smartregister.chw.hf.model.MarpRegisterFragmentModel;
import org.smartregister.chw.kvp.contract.KvpRegisterFragmentContract;
import org.smartregister.chw.kvp.provider.KvpRegisterProvider.RegisterViewHolder;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.commonregistry.CommonPersonObject;
import org.smartregister.commonregistry.CommonPersonObjectClient;
import org.smartregister.commonregistry.CommonRepository;
import org.smartregister.cursoradapter.RecyclerViewCursorAdapter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class, qualifiers = "en")
public class MarpRegisterProviderTest {

    @Test
    public void projectsRecordedGroupWithoutChangingSearchFilterOrPageResults() {
        String table = Constants.TABLES.KVP_REGISTER;
        String condition = table + ".is_closed IS 0";
        String base = new CoreKvpRegisterFragmentModel().mainSelect(table, condition);
        String marp = new MarpRegisterFragmentModel().mainSelect(table, condition);
        String sort = " ORDER BY " + table + ".last_interacted_with DESC";
        assertEquals(base, marp.replace(" , " + table + ".client_group", "")
                .replace(" , COUNT(*) OVER () AS " + MarpRegisterFragmentModel.PAGE_TOTAL_COLUMN, ""));

        try (SQLiteDatabase db = SQLiteDatabase.create(null)) {
            db.execSQL("CREATE TABLE ec_kvp_register (id TEXT PRIMARY KEY, base_entity_id TEXT, "
                    + "is_closed INTEGER, last_interacted_with INTEGER, client_group TEXT)");
            db.execSQL("CREATE TABLE ec_family_member (base_entity_id TEXT PRIMARY KEY, relational_id TEXT, "
                    + "first_name TEXT, middle_name TEXT, last_name TEXT, dob TEXT, gender TEXT, "
                    + "unique_id TEXT, phone_number TEXT, other_phone_number TEXT)");
            db.execSQL("CREATE TABLE ec_family (base_entity_id TEXT PRIMARY KEY, primary_caregiver TEXT, "
                    + "family_head TEXT, village_town TEXT, first_name TEXT)");
            db.execSQL("INSERT INTO ec_family (base_entity_id) VALUES ('family')");
            for (int i = 1; i <= 22; i++) {
                String id = "client-" + i;
                db.execSQL("INSERT INTO ec_family_member (base_entity_id, relational_id, first_name, unique_id) "
                                + "VALUES (?, 'family', ?, ?)",
                        new Object[]{id, i == 2 ? "Searchable" : "Synthetic", "uid-" + i});
                db.execSQL("INSERT INTO ec_kvp_register VALUES (?, ?, ?, ?, ?)",
                        new Object[]{id, id, i == 22 ? 1 : 0, i, i == 2 ? "prisoner" : null});
            }

            for (String suffix : Arrays.asList(sort + " LIMIT 20 OFFSET 0", sort + " LIMIT 20 OFFSET 20",
                    " AND ec_family_member.first_name LIKE '%rchable%'" + sort,
                    " AND ec_family_member.unique_id LIKE '%uid-2%'" + sort)) {
                assertEquals(ids(db, base + suffix), ids(db, marp + suffix));
            }
            assertEquals(Collections.singletonList("client-1"), ids(db, marp + sort + " LIMIT 20 OFFSET 20"));
            try (Cursor cursor = db.rawQuery(marp + sort + " LIMIT 20 OFFSET 20", null)) {
                assertTrue(cursor.moveToFirst());
                assertEquals(21, cursor.getInt(cursor.getColumnIndexOrThrow(MarpRegisterFragmentModel.PAGE_TOTAL_COLUMN)));
            }
            try (Cursor cursor = db.rawQuery(marp + " AND ec_family_member.unique_id = 'uid-2'", null)) {
                assertTrue(cursor.moveToFirst());
                assertEquals("prisoner", cursor.getString(cursor.getColumnIndexOrThrow("client_group")));
                assertEquals(1, cursor.getInt(cursor.getColumnIndexOrThrow(MarpRegisterFragmentModel.PAGE_TOTAL_COLUMN)));
            }
            try (Cursor cursor = db.rawQuery(marp + " AND ec_family_member.unique_id = 'uid-1'", null)) {
                assertTrue(cursor.moveToFirst());
                assertTrue(cursor.isNull(cursor.getColumnIndexOrThrow("client_group")));
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void inflatesTheApprovedGeometryTypographyAndPalette() {
        Context context = RuntimeEnvironment.application;
        MarpRegisterProvider provider = new MarpRegisterProvider(context, null, null, Collections.emptySet());
        RegisterViewHolder row = provider.createViewHolder(new FrameLayout(context));
        TextView metadata = row.itemView.findViewById(R.id.marp_register_metadata);
        ImageView chevron = (ImageView) ((ViewGroup) row.itemView).getChildAt(1);
        LinearLayout.LayoutParams metadataParams = (LinearLayout.LayoutParams) metadata.getLayoutParams();
        LinearLayout.LayoutParams chevronParams = (LinearLayout.LayoutParams) chevron.getLayoutParams();

        assertEquals(dp(context, 84), row.itemView.getMinimumHeight());
        assertEquals(dp(context, 16), row.itemView.getPaddingStart());
        assertEquals(dp(context, 14), row.itemView.getPaddingEnd());
        assertEquals(dp(context, 12), row.itemView.getPaddingTop());
        assertEquals(dp(context, 12), row.itemView.getPaddingBottom());
        assertEquals(dp(context, 3), metadataParams.topMargin);
        assertEquals(dp(context, 12), chevronParams.getMarginStart());
        assertEquals(dp(context, 20), chevronParams.width);
        assertEquals(dp(context, 20), chevronParams.height);
        assertEquals(spInPixels(context, 14.5f), row.patientName.getTextSize(), 0.01f);
        assertEquals(500, row.patientName.getTypeface().getWeight());
        assertEquals(spInPixels(context, 12f), metadata.getTextSize(), 0.01f);
        assertEquals(400, metadata.getTypeface().getWeight());
        assertEquals(0xFFFFFFFF, ((ColorDrawable) row.itemView.getBackground()).getColor());
        assertEquals(0xFF0F1A26, row.patientName.getCurrentTextColor());
        assertEquals(0xFF6A7686, metadata.getCurrentTextColor());
        assertTrue(chevron.getDrawable() instanceof VectorDrawable);
        assertTrue(chevron.getDrawable().isAutoMirrored());
        assertEquals(dp(context, 20), chevron.getDrawable().getIntrinsicWidth());
        assertEquals(dp(context, 20), chevron.getDrawable().getIntrinsicHeight());
        assertEquals(0xFFC0C0C0, context.getColor(R.color.mama_kinara_chevron));
    }

    @Test
    @Config(application = RegisterLayoutApplication.class)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void mountsOneOpaqueDividerAtTheInheritedHeight() {
        ActivityController<FragmentActivity> controller = Robolectric.buildActivity(FragmentActivity.class);
        FragmentActivity activity = controller.get();
        activity.setTheme(R.style.HFTheme_NoActionBar);
        controller.create();
        try {
            RoutingFragment fragment = new RoutingFragment();
            activity.getSupportFragmentManager().beginTransaction().add(fragment, null).commitNow();
            RecyclerView list = fragment.mountRegisterList();
            assertEquals(1, list.getItemDecorationCount());
            Drawable divider = ((DividerItemDecoration) list.getItemDecorationAt(0)).getDrawable();
            Drawable inherited = new DividerItemDecoration(activity, DividerItemDecoration.VERTICAL).getDrawable();
            int height = inherited.getIntrinsicHeight();
            assertEquals(height, divider.getIntrinsicHeight());
            Bitmap pixels = Bitmap.createBitmap(8, height, Bitmap.Config.ARGB_8888);
            pixels.eraseColor(Color.WHITE);
            divider.setBounds(0, 0, pixels.getWidth(), height);
            divider.draw(new Canvas(pixels));
            assertEquals(0xFFEEEEEE, pixels.getPixel(4, height / 2));
        } finally {
            controller.destroy();
        }
    }

    @Test
    public void bindsOnlyTheDominantCodeAndClearsRecycledTextAndSpans() {
        Context context = RuntimeEnvironment.application;
        MarpRegisterProvider provider = new MarpRegisterProvider(context, null, null, Collections.emptySet());
        RegisterViewHolder row = provider.createViewHolder(new FrameLayout(context));
        TextView metadata = row.itemView.findViewById(R.id.marp_register_metadata);

        CommonPersonObjectClient first = person("one", "fisherfolk", "Village", "female");
        first.getColumnmaps().put("dob", "2010-01-01");
        provider.getView(null, first, row);
        assertEquals("Synthetic, " + (LocalDate.now().getYear() - 2010), row.patientName.getText().toString());
        assertEquals(0xFF0F1A26, row.patientName.getCurrentTextColor());
        assertMetadata(context.getString(R.string.kvp_fisherfolk), "Village",
                context.getString(org.smartregister.chw.kvp.R.string.female), metadata);

        provider.getView(null, person("two", "prisoner", null, null), row);
        assertEquals("Prisoners", metadata.getText().toString());

        provider.getView(null, person("three", "   ", "Village", "female"), row);
        assertEquals("Village · " + context.getString(org.smartregister.chw.kvp.R.string.female),
                metadata.getText().toString());
        assertEquals(0xFF6A7686, metadata.getCurrentTextColor());
        Spanned detailsWithoutCategory = (Spanned) metadata.getText();
        assertEquals(0, detailsWithoutCategory.getSpans(0, metadata.length(), ForegroundColorSpan.class).length);
        provider.getView(null, person("four", "unmapped_code", null, "male"), row);
        assertEquals(context.getString(org.smartregister.chw.kvp.R.string.male), metadata.getText().toString());

        provider.getView(null, person("five", null, "  ", ""), row);
        assertEquals(View.GONE, metadata.getVisibility());
        assertEquals(0, metadata.length());
        assertEquals(0xFF6A7686, metadata.getCurrentTextColor());
        assertEquals("Synthetic", row.patientName.getText().toString());
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void allowsTheEntireLocalizedCaptionToWrapAtLargerFontSizes() {
        Context app = RuntimeEnvironment.application;
        for (String language : Arrays.asList("en", "sw")) {
            Configuration configuration = new Configuration(app.getResources().getConfiguration());
            configuration.setLocale(new Locale(language));
            configuration.fontScale = 1.8f;
            Context context = app.createConfigurationContext(configuration);
            MarpRegisterProvider provider = new MarpRegisterProvider(context, null, null, Collections.emptySet());
            RegisterViewHolder row = provider.createViewHolder(new FrameLayout(context));
            TextView metadata = row.itemView.findViewById(R.id.marp_register_metadata);
            CommonPersonObjectClient client = person("long", "pregnant_breastfeeding_high_risk", "Village", null);
            client.getColumnmaps().put("first_name", "Synthetic Long Given Name");
            provider.getView(null, client, row);
            row.itemView.measure(View.MeasureSpec.makeMeasureSpec(dp(context, 160), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));

            String expected = "en".equals(language) ? "Pregnant or breastfeeding women at high risk"
                    : "Wajawazito na wanaonyonyesha walio katika hatari";
            assertEquals(expected + " · Village", metadata.getText().toString());
            assertTrue(row.patientName.getLineCount() > 1);
            assertTrue(metadata.getLineCount() > 2);
            assertTrue(row.itemView.getMeasuredHeight() > row.itemView.getMinimumHeight());
            assertEquals(row.patientName.length(),
                    row.patientName.getLayout().getLineEnd(row.patientName.getLineCount() - 1));
            assertEquals(metadata.length(), metadata.getLayout().getLineEnd(metadata.getLineCount() - 1));
            assertNull(row.patientName.getEllipsize());
            assertNull(metadata.getEllipsize());
            assertEquals(Integer.MAX_VALUE, metadata.getMaxLines());
            assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, metadata.getLayoutParams().height);
            assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, row.itemView.getLayoutParams().height);
        }
    }

    @Test
    public void tappingTheReboundRowOpensTheSelectedMarpProfile() {
        ActivityController<FragmentActivity> controller = Robolectric.buildActivity(FragmentActivity.class).create();
        try {
            FragmentActivity activity = controller.get();
            RoutingFragment fragment = new RoutingFragment();
            activity.getSupportFragmentManager().beginTransaction().add(fragment, null).commitNow();
            RegisterViewHolder row = fragment.bindRecycledRow();

            assertTrue(row.itemView.performClick());
            Intent intent = shadowOf(activity).getNextStartedActivity();
            assertEquals(KvpProfileActivity.class.getName(), intent.getComponent().getClassName());
            assertEquals("selected", intent.getStringExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID));
            assertEquals(Constants.PROFILE_TYPES.KVP_PROFILE, intent.getStringExtra(Constants.ACTIVITY_PAYLOAD.PROFILE_TYPE));
        } finally {
            controller.destroy();
        }
    }

    private static List<String> ids(SQLiteDatabase db, String query) {
        List<String> ids = new ArrayList<>();
        try (Cursor cursor = db.rawQuery(query, null)) {
            while (cursor.moveToNext()) {
                ids.add(cursor.getString(cursor.getColumnIndexOrThrow("_id")));
            }
        }
        return ids;
    }

    private static void assertMetadata(String caption, String village, String sex, TextView metadata) {
        assertEquals(caption + " · " + village + " · " + sex, metadata.getText().toString());
        assertEquals(0xFF6A7686, metadata.getCurrentTextColor());
        Spanned text = (Spanned) metadata.getText();
        ForegroundColorSpan[] spans = text.getSpans(0, text.length(), ForegroundColorSpan.class);
        assertEquals(1, spans.length);
        assertEquals(0, text.getSpanStart(spans[0]));
        assertEquals(caption.length(), text.getSpanEnd(spans[0]));
        assertEquals(0xFF218CC5, spans[0].getForegroundColor());
        assertEquals(0, text.getSpans(0, text.length(), StyleSpan.class).length);
    }

    private static int dp(Context context, int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics()));
    }

    private static int spInPixels(Context context, float value) {
        // TextView resolves XML text sizes with getDimensionPixelSize.
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, value, context.getResources().getDisplayMetrics()));
    }

    private static CommonPersonObjectClient person(String id, String category, String village, String sex) {
        CommonPersonObjectClient client = new CommonPersonObjectClient(id, Collections.emptyMap(), "");
        Map<String, String> columns = new HashMap<>();
        columns.put("first_name", "Synthetic");
        columns.put("dob", "missing");
        columns.put("client_group", category);
        columns.put("other_kvp_category", "[msm, fsw]");
        columns.put("village_town", village);
        columns.put("gender", sex);
        client.setColumnmaps(columns);
        return client;
    }

    public static class RegisterLayoutApplication extends Application {
        @Override
        public void onCreate() {
            super.onCreate();
            CoreLibrary.init(org.smartregister.Context.getInstance().updateApplicationContext(this));
        }
    }

    public static class RoutingFragment extends KvpRegisterFragment {
        private final org.smartregister.Context context = mock(org.smartregister.Context.class);

        @Override
        protected org.smartregister.Context context() {
            return context;
        }

        @Override
        protected void initializePresenter() {
            // Mount the real adapter without the signed-in application's singleton setup.
        }

        @Override
        protected void attachQrCode(View view) {
            // The host activity only supplies the production register theme and layout.
        }

        RecyclerView mountRegisterList() {
            presenter = mock(KvpRegisterFragmentContract.Presenter.class);
            setupViews(requireActivity().getLayoutInflater().inflate(getLayout(), null));
            return clientsView;
        }

        RegisterViewHolder bindRecycledRow() {
            tablename = Constants.TABLES.KVP_REGISTER;
            CommonRepository repository = mock(CommonRepository.class);
            when(context.commonrepository(tablename)).thenReturn(repository);
            clientsView = new RecyclerView(requireActivity());
            clientsView.setLayoutManager(new LinearLayoutManager(requireActivity()));
            initializeAdapter(Collections.emptySet());
            RegisterViewHolder row = (RegisterViewHolder) clientAdapter.onCreateViewHolder(
                    clientsView, RecyclerViewCursorAdapter.Type.ITEM.ordinal());
            try (MatrixCursor cursor = new MatrixCursor(new String[]{"_id"})) {
                CommonPersonObject first = new CommonPersonObject("first", "", Collections.emptyMap(), tablename);
                first.setColumnmaps(person("first", "fisherfolk", null, null).getColumnmaps());
                CommonPersonObject selected = new CommonPersonObject("selected", "", Collections.emptyMap(), tablename);
                selected.setColumnmaps(person("selected", null, null, null).getColumnmaps());
                when(repository.readAllcommonforCursorAdapter(cursor)).thenReturn(first, selected);
                clientAdapter.onBindViewHolder(row, cursor);
                clientAdapter.onBindViewHolder(row, cursor);
            }
            return row;
        }
    }
}
