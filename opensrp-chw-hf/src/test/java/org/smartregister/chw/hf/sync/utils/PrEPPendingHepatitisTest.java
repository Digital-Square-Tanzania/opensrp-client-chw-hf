package org.smartregister.chw.hf.sync.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.app.Application;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class PrEPPendingHepatitisTest {
    @Test
    public void issue406UpdatesOnlyTheOriginalSpecimenAndRejectsStaleScreenings() throws Exception {
        assumeTrue(Boolean.getBoolean("prep.renal.restriction.host"));
        Class.forName("org.sqlite.JDBC");
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(":memory:", "", null, 0, null)) {
            db.execSQL("CREATE TABLE visits (base_entity_id TEXT, visit_id TEXT, visit_type TEXT,"
                    + " visit_json TEXT, processed INTEGER, visit_date INTEGER)");
            db.execSQL("CREATE TABLE ec_prep_hepatitis_and_crcl_test_results (entity_id TEXT, base_entity_id TEXT,"
                    + " form_submission_id TEXT, test_results TEXT, test_date TEXT, test_type TEXT,"
                    + " is_closed INTEGER DEFAULT 0, last_interacted_with INTEGER)");
            for (String virus : List.of("hbv", "hcv")) {
                String type = "hbv".equals(virus) ? "hep_b" : "hep_c";
                Visit visit = new Visit();
                visit.setVisitId("current");
                visit.setBaseEntityId(virus);
                db.execSQL("INSERT INTO ec_prep_hepatitis_and_crcl_test_results"
                        + " (entity_id, base_entity_id, form_submission_id, test_date, test_type)"
                        + " VALUES (?, ?, 'revision', '2026-12-15', ?)", new Object[]{virus, "original-" + type, type});
                List<Event> queued = new ArrayList<>();
                JSONObject prepared = prepare(db, virus);
                assertTrue(prepared.toString(), prepared.toString().contains("15-12-2026"));
                PrEPPendingHepatitis.submit(db, visit, card(prepared, virus, "waiting"), new Date(), queued::add);
                assertTrue(prepare(db, virus).has("prep_pending_sample_" + virus));
                Event result = card(prepared, virus, "yes");
                PrEPPendingHepatitis.submit(db, visit, result, new Date(), queued::add);
                assertEquals(1, queued.size());
                PrepTestResults.Row row = PrepTestResults.find(db, virus, "original-" + type, type);
                assertEquals("negative", row.result);
                assertEquals("2026-12-15", row.date);
                assertEquals(row.submissionId, queued.get(0).getFormSubmissionId());
                assertFalse(prepare(db, virus).has("prep_pending_sample_" + virus));
                try {
                    PrEPPendingHepatitis.submit(db, visit, card(prepared, virus, "lost"), new Date(), queued::add);
                    fail("A result was already recorded");
                } catch (IllegalStateException expected) {
                    assertEquals(1, queued.size());
                }
                db.execSQL("INSERT INTO ec_prep_hepatitis_and_crcl_test_results"
                        + " (entity_id, base_entity_id, form_submission_id, test_date, test_type)"
                        + " VALUES (?, ?, 'later', '2027-01-15', ?)", new Object[]{virus, "lost-" + type, type});
                PrEPPendingHepatitis.submit(db, visit, card(prepare(db, virus), virus, "lost"), new Date(), queued::add);
                assertFalse(prepare(db, virus).has("prep_pending_sample_" + virus));
                assertEquals(1, queued.size());
            }
        }
    }

    private JSONObject prepare(SQLiteDatabase db, String virus) throws Exception {
        JSONObject form = new JSONObject("{global:{},step1:{fields:[{key:hbv_pending},{key:hcv_pending}]}}");
        PrEPPendingHepatitis.prepare(form, db, virus, "current", RuntimeEnvironment.getApplication());
        return form;
    }

    private Event card(JSONObject prepared, String virus, String action) {
        Event card = new Event();
        card.addObs(new Obs().withFormSubmissionField(virus + "_follow_up").withValue(action));
        if ("yes".equals(action)) {
            card.addObs(new Obs().withFormSubmissionField(virus + "_results").withValue("negative"));
        }
        PrEPPendingHepatitis.retain(card, card, prepared);
        return card;
    }
}
