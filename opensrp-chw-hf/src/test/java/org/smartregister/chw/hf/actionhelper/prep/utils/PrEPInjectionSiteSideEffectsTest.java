package org.smartregister.chw.hf.actionhelper.prep.utils;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPInjectionSiteSideEffects.allowsInjectionSiteOptions;

public class PrEPInjectionSiteSideEffectsTest {
    @Test
    public void allowsVerifiedCurrentLenIncludingLegacyInjectable() {
        for (String status : new String[]{"continuing", "re_start", "discontinued_quit"}) {
            assertTrue(status, allowsInjectionSiteOptions(status, "len", null));
            assertTrue(status, allowsInjectionSiteOptions(status, "injectable", null));
        }
    }

    @Test
    public void allowsExplicitDraftLenForContinuingAndRestart() {
        assertTrue(allowsInjectionSiteOptions("continuing", null, "len"));
        assertTrue(allowsInjectionSiteOptions("re_start", null, "len"));
    }

    @Test
    public void ignoresDraftMedicineWhenDiscontinuing() {
        assertFalse(allowsInjectionSiteOptions("discontinued_quit", null, "len"));
        assertFalse(allowsInjectionSiteOptions("discontinued_quit", "tdf_ftc", "len"));
        assertTrue(allowsInjectionSiteOptions("discontinued_quit", "len", "tdf_ftc"));
    }

    @Test
    public void requiresAnEligibleKnownStatus() {
        for (String status : new String[]{"initiated", "not_initiated", null, "", "follow_up"}) {
            assertFalse(status, allowsInjectionSiteOptions(status, "len", "len"));
        }
    }

    @Test
    public void permitsLenFromEitherSourceWhenMedicinesDiffer() {
        for (String status : new String[]{"continuing", "re_start"}) {
            assertTrue(status, allowsInjectionSiteOptions(status, "len", "tdf_ftc"));
            assertTrue(status, allowsInjectionSiteOptions(status, "injectable", "other_drugs"));
            assertTrue(status, allowsInjectionSiteOptions(status, "tdf_ftc", "len"));
            assertTrue(status, allowsInjectionSiteOptions(status, "other_drugs", "len"));
            assertFalse(status, allowsInjectionSiteOptions(status, "tdf_ftc", "other_drugs"));
            assertFalse(status, allowsInjectionSiteOptions(status, "other_drugs", "tdf_ftc"));
        }
    }

    @Test
    public void reevaluatesDraftChangesAgainstTheSameVerifiedCurrentMedicine() {
        assertFalse(allowsInjectionSiteOptions("continuing", "tdf_ftc", "tdf_ftc"));
        assertTrue(allowsInjectionSiteOptions("continuing", "tdf_ftc", "len"));
        assertFalse(allowsInjectionSiteOptions("continuing", "tdf_ftc", "other_drugs"));
        assertFalse(allowsInjectionSiteOptions("continuing", "tdf_ftc", null));
        assertTrue(allowsInjectionSiteOptions("continuing", "tdf_ftc", "len"));
    }

    @Test
    public void rejectsAbsentUnexpectedAndPreferenceOnlyMedicineCodes() {
        for (String code : new String[]{null, "", "unexpected", "LEN", "len_injection"}) {
            assertFalse(code, allowsInjectionSiteOptions("continuing", code, null));
            assertFalse(code, allowsInjectionSiteOptions("re_start", null, code));
            assertFalse(code, allowsInjectionSiteOptions("discontinued_quit", code, null));
        }
    }

    @Test
    public void legacyInjectableIsValidOnlyAsVerifiedCurrentMedicine() {
        assertFalse(allowsInjectionSiteOptions("continuing", null, "injectable"));
        assertFalse(allowsInjectionSiteOptions("re_start", "tdf_ftc", "injectable"));
    }
}
