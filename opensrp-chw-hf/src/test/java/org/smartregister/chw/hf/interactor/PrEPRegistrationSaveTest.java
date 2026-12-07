package org.smartregister.chw.hf.interactor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class PrEPRegistrationSaveTest {
    @Test
    public void acceptsOnlyARegistrationAnswerForTheLaunchedClient() throws Exception {
        assertEquals("yes", PrEPRegistrationSave.consentForClient(form("yes"), "synthetic-client"));
        assertEquals("no", PrEPRegistrationSave.consentForClient(
                form(new JSONObject().put("value", "no").put("text", "Hapana")), "synthetic-client"));
        assertNull(PrEPRegistrationSave.consentForClient(form("yes"), "other-client"));
        assertNull(PrEPRegistrationSave.consentForClient(form("yes"), ""));
        assertNull(PrEPRegistrationSave.consentForClient(form(""), "synthetic-client"));
        assertNull(PrEPRegistrationSave.consentForClient(
                form("yes").put("encounter_type", "PrEP Screening"), "synthetic-client"));
    }

    private static JSONObject form(Object consent) throws Exception {
        JSONObject field = new JSONObject().put("key", "agreed_to_use_prep").put("value", consent);
        return new JSONObject().put("entity_id", "synthetic-client")
                .put("encounter_type", "PrEP Registration")
                .put("properties_file_name", "prep_registration")
                .put("step1", new JSONObject().put("fields", new JSONArray().put(field)));
    }
}
