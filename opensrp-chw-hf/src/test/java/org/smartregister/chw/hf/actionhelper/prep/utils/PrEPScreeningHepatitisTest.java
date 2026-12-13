package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.smartregister.chw.kvp.util.PrEPMarpHepatitis;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

public class PrEPScreeningHepatitisTest {
    private static final String KEY = PrEPMarpHepatitis.key("hep_b");
    private static final String SOURCE = "marp-visit-hep_b:marp-registration";

    @Test
    public void cardSaveTakesProvenanceFromThePreparedCardOnly() throws Exception {
        JSONObject prepared = form("no", null).put(KEY, SOURCE);
        JSONObject returned = form("no", null).put(KEY, "other-visit-hep_b:other-registration");
        Event visit = new Event();
        PrEPScreeningHepatitis.retainLinks(visit, testedCard(), prepared, returned);
        assertEquals(SOURCE, visit.getDetails().get(KEY));

        Event independentVisit = new Event();
        PrEPScreeningHepatitis.retainLinks(independentVisit, testedCard(), form("no", null), returned);
        assertNull(independentVisit.getDetails());
    }

    @Test
    public void editedPrefillCannotReplaceASourceOrWriteItsResult() throws Exception {
        Event visit = new Event();
        JSONObject prepared = form("no", null).put(KEY, SOURCE);
        expectRejection(visit, prepared, form("yes", "positive"));
        assertNull(visit.getDetails());

        visit.addDetails(KEY, SOURCE);
        expectRejection(visit, form("yes", "positive"), form("yes", "negative"));
        assertEquals(SOURCE, visit.getDetails().get(KEY));
    }

    private static void expectRejection(Event visit, JSONObject prepared, JSONObject returned) {
        try {
            PrEPScreeningHepatitis.retainLinks(visit, testedCard(), prepared, returned);
            fail("A change to a linked MARP answer should require a separate result action");
        } catch (IllegalStateException expected) {
            // Existing provenance remains on the visit.
        }
    }

    private static Event testedCard() {
        Event card = new Event();
        card.addObs(new Obs().withFormSubmissionField("tested_hbv").withValue("yes"));
        return card;
    }

    private static JSONObject form(String returned, String result) throws JSONException {
        JSONArray fields = new JSONArray().put(field("tested_hbv", "yes")).put(field("hbv_result_given", returned));
        if (result != null) {
            fields.put(field("hbv_results", result));
        }
        return new JSONObject().put("count", "1").put("step1", new JSONObject().put("fields", fields));
    }

    private static JSONObject field(String key, String value) throws JSONException {
        return new JSONObject().put("key", key).put("value", value);
    }
}
