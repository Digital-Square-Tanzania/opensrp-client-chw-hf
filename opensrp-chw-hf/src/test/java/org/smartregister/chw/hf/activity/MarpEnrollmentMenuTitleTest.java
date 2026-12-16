package org.smartregister.chw.hf.activity;

import android.app.Application;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.hf.R;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28, qualifiers = "en")
public class MarpEnrollmentMenuTitleTest {
    private static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";
    private static final int[] MENUS_WITH_BOTH_ACTIONS = {
            R.menu.anc_member_profile_menu, R.menu.hivst_profile_menu,
            R.menu.other_member_menu, R.menu.pnc_member_profile_menu
    };

    @Test
    public void registrationMenusUseMarpEnrollmentInEnglish() throws Exception {
        assertRegistrationTitles("MARP Enrollment");
    }

    @Test
    @Config(qualifiers = "sw")
    public void registrationMenusUseMarpEnrollmentInKiswahili() throws Exception {
        assertRegistrationTitles("Usajili wa MARP");
    }

    @Test
    public void prepRegistrationMenusUseMarpEnrollmentInEnglish() throws Exception {
        assertPrepRegistrationTitles("MARP Enrollment");
    }

    @Test
    @Config(qualifiers = "sw")
    public void prepRegistrationMenusUseMarpEnrollmentInKiswahili() throws Exception {
        assertPrepRegistrationTitles("Usajili wa MARP");
    }

    private void assertRegistrationTitles(String caption) throws Exception {
        for (int menu : MENUS_WITH_BOTH_ACTIONS) {
            assertTitle(menu, R.id.action_kvp_registration, R.string.kvp_registration, caption);
        }
        assertTitle(R.menu.family_planning_member_profile_menu, R.id.action_kvp_registration,
                R.string.kvp_registration, caption);
    }

    private void assertPrepRegistrationTitles(String caption) throws Exception {
        for (int menu : MENUS_WITH_BOTH_ACTIONS) {
            assertTitle(menu, R.id.action_kvp_prep_registration, R.string.kvp_prep_registration, caption);
        }
    }

    private void assertTitle(int menu, int action, int alias, String caption) throws Exception {
        Resources resources = RuntimeEnvironment.application.getResources();
        String item = resources.getResourceEntryName(menu) + "/" + resources.getResourceEntryName(action);
        try (XmlResourceParser xml = resources.getLayout(menu)) {
            for (int event = xml.next(); event != XmlResourceParser.END_DOCUMENT; event = xml.next()) {
                if (event == XmlResourceParser.START_TAG && "item".equals(xml.getName())
                        && xml.getAttributeResourceValue(ANDROID_NS, "id", 0) == action) {
                    int title = xml.getAttributeResourceValue(ANDROID_NS, "title", 0);
                    assertEquals(item + " title alias", alias, title);
                    assertEquals(item + " caption", caption, resources.getString(title));
                    return;
                }
            }
        }
        fail("Missing menu item " + item);
    }
}
