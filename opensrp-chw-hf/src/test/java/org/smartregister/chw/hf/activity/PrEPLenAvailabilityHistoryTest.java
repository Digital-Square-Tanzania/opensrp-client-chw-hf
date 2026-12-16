package org.smartregister.chw.hf.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPLenStockOut.NO_SUPPLY;
import static org.smartregister.chw.hf.actionhelper.prep.utils.PrEPLenStockOut.STOCK;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import android.app.Application;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.anc.domain.Visit;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPLenStockOut;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.util.JsonFormUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPLenAvailabilityHistoryTest {
    @Test
    public void rendersHistoricalStockCodesAsAvailabilityAndKeepsTheRecordedSupplyMeaning() throws Exception {
        Visit selected = new Visit();
        selected.setBaseEntityId("synthetic-len-history");
        selected.setVisitType(PrEP_FOLLOWUP_VISIT);
        selected.setFormSubmissionId("synthetic-len-submission");

        JSONArray initiation = PrEPHistoryAnswers.forms(RuntimeEnvironment.getApplication()).get(PrEPHistoryAnswers.INITIATION);
        JSONObject field = JsonFormUtils.getFieldJSONObject(initiation, STOCK);
        for (String stockOut : List.of("yes", "no")) {
            boolean outOfStock = "yes".equals(stockOut);
            String original = new JSONObject().put("baseEntityId", selected.getBaseEntityId())
                    .put("formSubmissionId", selected.getFormSubmissionId()).put("eventType", PrEP_FOLLOWUP_VISIT)
                    .put("obs", new JSONArray().put(answer(stockOut, outOfStock ? "Yes" : "No"))).toString();
            selected.setJson(original);
            PrEPHistoryAnswers history = new PrEPHistoryAnswers(selected, "continuing", false);
            Event returned = new Event();
            returned.addObs(coded("prep_status", "continuing"));
            returned.addObs(coded(STOCK, stockOut));
            if (outOfStock) {
                returned.addObs(coded(NO_SUPPLY, "yes"));
            }
            assertEquals(outOfStock, PrEPLenStockOut.prepareSave(returned, true, new HashSet<>()));
            assertEquals(List.of(stockOut), returned.getObs().get(1).getValues());
            assertTrue(history.asked(PrEPHistoryAnswers.INITIATION, STOCK));
            assertEquals(outOfStock, history.asked(PrEPHistoryAnswers.INITIATION, NO_SUPPLY));
            assertEquals(stockOut, history.answer(STOCK));

            ResourceBundle en = PrEPHistoryAnswers.bundle(PrEPHistoryAnswers.INITIATION, Locale.ENGLISH);
            ResourceBundle sw = PrEPHistoryAnswers.bundle(PrEPHistoryAnswers.INITIATION, Locale.forLanguageTag("sw"));
            assertEquals("Is LEN available today?", PrEPHistoryAnswers.caption(field, en));
            assertEquals("Je, LEN inapatikana leo?", PrEPHistoryAnswers.caption(field, sw));
            assertEquals(List.of(outOfStock ? "No" : "Yes"), history.labels(field, en));
            assertEquals(List.of(outOfStock ? "Hapana" : "Ndiyo"), history.labels(field, sw));
            assertEquals(original, selected.getJson());
        }
        Event oral = new Event();
        oral.addObs(coded("prep_status", "initiated"));
        oral.addObs(coded("prep_drug_offered", "tdf_ftc"));
        assertFalse(PrEPLenStockOut.prepareSave(oral, false, new HashSet<>()));
        assertEquals(List.of("tdf_ftc"), oral.getObs().get(1).getValues());
    }

    private static JSONObject answer(String code, String oldLabel) throws Exception {
        return new JSONObject().put("formSubmissionField", STOCK).put("fieldCode", STOCK)
                .put("values", new JSONArray().put(code)).put("humanReadableValues", new JSONArray().put(oldLabel));
    }

    private static Obs coded(String field, String value) {
        return new Obs().withFormSubmissionField(field).withFieldCode(field).withValue(value);
    }
}
