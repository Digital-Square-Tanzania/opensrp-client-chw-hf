package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart.CONTINUING;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart.DISCONTINUED_QUIT;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPPreviousStart.RE_START;

public final class PrEPInjectionSiteSideEffects {
    private PrEPInjectionSiteSideEffects() {
    }

    /**
     * Evaluates the normalized Initiation status, a verified current supply's stored medicine code,
     * and the explicit medicine choice in an active dispensing draft. Pass null for either absent input.
     */
    public static boolean allowsInjectionSiteOptions(String status, String verifiedCurrentMedicineCode,
                                                     String currentDraftDispensingMedicineCode) {
        boolean currentMedicineIsLen =
                PrEPDispensing.LEN.equals(PrEPDispensing.clinicalMedicine(verifiedCurrentMedicineCode));
        if (DISCONTINUED_QUIT.equals(status)) {
            return currentMedicineIsLen;
        }
        return (CONTINUING.equals(status) || RE_START.equals(status))
                && (currentMedicineIsLen || PrEPDispensing.LEN.equals(currentDraftDispensingMedicineCode));
    }
}
