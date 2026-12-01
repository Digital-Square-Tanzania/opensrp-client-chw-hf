package org.smartregister.chw.hf.activity;

import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.hf.R;

import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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
