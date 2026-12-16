package org.smartregister.chw.hf.activity;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.utils.MarpPrepRegistrationEntry;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.util.Constants;

import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28, qualifiers = "w320dp-mdpi")
public class MarpPrepRegisteredBadgeTest {
    @Test
    public void englishBadgeFitsANarrowHeaderAtLargeFontScale() {
        assertBadge("en", "PrEP Registered ✓");
    }

    @Test
    public void kiswahiliBadgeFitsANarrowHeaderAtLargeFontScale() {
        assertBadge("sw", "Amesajiliwa PrEP ✓");
    }

    @Test
    public void registeredBadgeOpensOnlyTheDisplayedClientsPrepProfile() {
        for (String language : new String[]{"en", "sw"}) {
            RuntimeEnvironment.setQualifiers(language);
            KvpProfileActivity profile = Robolectric.buildActivity(KvpProfileActivity.class).get();
            LinearLayout header = new LinearLayout(profile);
            header.setId(org.smartregister.chw.kvp.R.id.profile_name_layout);
            profile.getWindow().setContentView(header);
            ReflectionHelpers.setField(profile, "pendingPrEPRegistration", new RelativeLayout(profile));
            ReflectionHelpers.setField(profile, "textview_register", new TextView(profile));

            for (String id : new String[]{"client-one", "client-two"}) {
                MemberObject member = new MemberObject();
                member.setFirstName("Amani");
                member.setBaseEntityId(id);
                ReflectionHelpers.setField(profile, "memberObject", member);
                profile.renderPrEPRegistration(MarpPrepRegistrationEntry.REGISTERED);
                TextView badge = header.findViewById(R.id.marp_profile_prep_registered);
                assertNotNull(badge);
                assertTrue(badge.isClickable());
                assertTrue(badge.isFocusable());
                assertTrue(badge.performClick());
                Intent opened = shadowOf(profile).getNextStartedActivity();
                assertNotNull(opened);
                assertEquals(PrEPProfileActivity.class.getName(), opened.getComponent().getClassName());
                assertEquals(id, opened.getStringExtra(Constants.ACTIVITY_PAYLOAD.BASE_ENTITY_ID));
                assertEquals(Constants.PROFILE_TYPES.PrEP_PROFILE,
                        opened.getStringExtra(Constants.ACTIVITY_PAYLOAD.PROFILE_TYPE));
                assertEquals(0, opened.getFlags());
                assertFalse(profile.isFinishing());

                profile.renderPrEPRegistration(MarpPrepRegistrationEntry.HIDDEN);
                assertEquals(View.GONE, badge.getVisibility());
                assertFalse(badge.isClickable());
                assertFalse(badge.isFocusable());
                assertFalse(badge.performClick());
                assertNull(shadowOf(profile).getNextStartedActivity());
            }
        }
    }

    private void assertBadge(String language, String caption) {
        Context application = RuntimeEnvironment.getApplication();
        Configuration configuration = new Configuration(application.getResources().getConfiguration());
        configuration.setLocale(new Locale(language));
        configuration.fontScale = 2f;
        Context context = application.createConfigurationContext(configuration);
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.VERTICAL);
        TextView badge = (TextView) LayoutInflater.from(context)
                .inflate(R.layout.marp_profile_prep_registered, header, false);
        header.addView(badge);

        assertEquals(View.GONE, badge.getVisibility());
        assertEquals(caption, badge.getText().toString());
        assertFalse(badge.isClickable());
        assertFalse(badge.isFocusable());
        assertFalse(badge.performClick());
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, badge.getLayoutParams().width);
        assertEquals(Gravity.CENTER_HORIZONTAL, ((LinearLayout.LayoutParams) badge.getLayoutParams()).gravity);

        badge.setVisibility(View.VISIBLE);
        header.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        header.layout(0, 0, header.getMeasuredWidth(), header.getMeasuredHeight());

        assertEquals(26f, badge.getTextSize(), 0.1f);
        assertTrue(badge.getWidth() < header.getWidth());
        assertTrue(Math.abs(badge.getLeft() - (header.getWidth() - badge.getRight())) <= 1);
        int lastLine = badge.getLineCount() - 1;
        assertEquals(caption.length(), badge.getLayout().getLineEnd(lastLine));
        assertEquals(0, badge.getLayout().getEllipsisCount(lastLine));
    }
}
