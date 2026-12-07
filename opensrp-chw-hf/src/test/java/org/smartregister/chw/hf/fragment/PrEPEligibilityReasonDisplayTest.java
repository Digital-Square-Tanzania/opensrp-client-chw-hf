package org.smartregister.chw.hf.fragment;

import android.app.Application;
import android.content.res.Configuration;
import android.content.res.Resources;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.hf.fragment.PrEPEligibilityReasonDisplay.Reason;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.smartregister.chw.hf.fragment.PrEPEligibilityReasonDisplay.format;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPEligibilityReasonDisplayTest {
    private static final Reason[] DISPLAY_ORDER = {
            Reason.AGE_BELOW_MINIMUM,
            Reason.REQUIRED_HIV_TEST_NO_RESULT,
            Reason.HIV_RESULT_NOT_NEGATIVE,
            Reason.WEIGHT_BELOW_MINIMUM,
            Reason.ACUTE_HIV_SYMPTOMS
    };

    @Test
    public void formatsEveryEnglishReasonSetInDisplayOrder() {
        assertAllReasonSets(Locale.ENGLISH, "Not eligible: ",
                "age below 15 years",
                "HIV test is required at this visit and there is no result",
                "HIV test result is not Negative",
                "weight 35 kg or less",
                "symptoms of acute HIV infection");
    }

    @Test
    public void formatsEveryKiswahiliReasonSetInDisplayOrder() {
        assertAllReasonSets(Locale.forLanguageTag("sw"), "Hastahili: ",
                "umri chini ya miaka 15",
                "kipimo cha VVU ni lazima katika hudhurio hili na hakuna majibu",
                "majibu ya kipimo cha VVU si Hasi",
                "uzito wa kg 35 au chini",
                "dalili za maambukizi mapya ya VVU");
    }

    @Test
    public void clearsRemovedReasonsInEnglish() {
        assertReasonRemoval(Locale.ENGLISH,
                "Not eligible: weight 35 kg or less; symptoms of acute HIV infection",
                "Not eligible: symptoms of acute HIV infection");
    }

    @Test
    public void clearsRemovedReasonsInKiswahili() {
        assertReasonRemoval(Locale.forLanguageTag("sw"),
                "Hastahili: uzito wa kg 35 au chini; dalili za maambukizi mapya ya VVU",
                "Hastahili: dalili za maambukizi mapya ya VVU");
    }

    private static void assertAllReasonSets(Locale locale, String prefix, String... labels) {
        Resources resources = resourcesFor(locale);
        for (int mask = 0; mask < (1 << DISPLAY_ORDER.length); mask++) {
            List<Reason> reasons = new ArrayList<>();
            List<String> expectedLabels = new ArrayList<>();
            for (int index = 0; index < DISPLAY_ORDER.length; index++) {
                if ((mask & (1 << index)) != 0) {
                    reasons.add(DISPLAY_ORDER[index]);
                    expectedLabels.add(labels[index]);
                }
            }
            String expected = reasons.isEmpty() ? "" : prefix + String.join("; ", expectedLabels);
            assertEquals("display order, mask " + mask, expected,
                    format(resources, new LinkedHashSet<>(reasons)));
            Collections.reverse(reasons);
            assertEquals("reverse order, mask " + mask, expected,
                    format(resources, new LinkedHashSet<>(reasons)));
        }
    }

    private static void assertReasonRemoval(Locale locale, String twoReasons, String oneReason) {
        Resources resources = resourcesFor(locale);
        Set<Reason> reasons = new LinkedHashSet<>();
        reasons.add(Reason.ACUTE_HIV_SYMPTOMS);
        reasons.add(Reason.WEIGHT_BELOW_MINIMUM);
        reasons.add(Reason.ACUTE_HIV_SYMPTOMS);
        assertEquals(twoReasons, format(resources, reasons));

        reasons.remove(Reason.WEIGHT_BELOW_MINIMUM);
        assertEquals(oneReason, format(resources, reasons));

        reasons.clear();
        assertEquals("", format(resources, reasons));
    }

    private static Resources resourcesFor(Locale locale) {
        Application application = RuntimeEnvironment.getApplication();
        Configuration configuration = new Configuration(application.getResources().getConfiguration());
        configuration.setLocale(locale);
        return application.createConfigurationContext(configuration).getResources();
    }
}
