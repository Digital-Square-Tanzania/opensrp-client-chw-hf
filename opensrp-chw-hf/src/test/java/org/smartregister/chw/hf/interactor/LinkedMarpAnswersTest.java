package org.smartregister.chw.hf.interactor;

import org.smartregister.chw.hf.sync.utils.PrEPCreatinineScreeningAlerts;
import android.app.Application;
import android.widget.LinearLayout;
import android.widget.RadioButton;

import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPExternalHistory;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;

import static org.junit.Assert.*;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
public class LinkedMarpAnswersTest {
    private final LocalDate today = new LocalDate(2026, 12, 18);
    private final Calendar day = MarpPrEPLink.calendar(today);

    private static JSONObject form(String name) throws Exception {
        return new JSONObject(new String(Files.readAllBytes(Paths.get("src/main/assets/json.form", name + ".json")),
                StandardCharsets.UTF_8));
    }

    private static JSONObject field(JSONObject form, String key) throws Exception {
        return getFieldJSONObject(form.getJSONObject("step1").getJSONArray("fields"), key);
    }

    private static Event event(String... answers) {
        Event event = new Event();
        for (int i = 0; i < answers.length; i += 2) {
            String key = answers[i];
            event.addObs(new Obs("concept", "coded", key, "", Arrays.asList(answers[i + 1].split(",")),
                    Collections.emptyList(), null, key));
        }
        return event;
    }

    private static LinkedMarpAnswers bind(JSONObject form, Event previous) throws Exception {
        return new LinkedMarpAnswers(form, previous, RuntimeEnvironment.getApplication());
    }

    @Test public void serumReminderUsesOriginalStartUnlessAResultOrPendingSampleExists() throws Exception {
        JSONObject form = form("prep_screening");
        JSONObject global = form.getJSONObject("global").put("prep_crcl_serum_screening", true);
        JSONObject note = field(form, "prep_crcl_request_test");
        String original = note.getString("text");
        LocalDate start = new LocalDate(2026, 3, 10);
        Application app = RuntimeEnvironment.getApplication();
        global.put("prep_crcl_prior_window", "recent");
        PrEPCreatinineScreeningAlerts.prepareTransferReminder(form, start, today, app);
        assertEquals(original, note.getString("text"));
        global.put("prep_crcl_prior_window", "").put("prep_crcl_pending_mode", "single");
        PrEPCreatinineScreeningAlerts.prepareTransferReminder(form, start, today, app);
        assertEquals(original, note.getString("text"));
        global.put("prep_crcl_pending_mode", "");
        PrEPCreatinineScreeningAlerts.prepareTransferReminder(form, start, today, app);
        assertTrue(note.getString("text"), note.getString("text").contains("10-06-2026"));
    }

    @Test public void newLocksAndCorrectedReturnRestoresTheFourChoicesAndProviderSite() throws Exception {
        JSONObject type = form("prep_visit_type");
        bind(type, null).visitType(event("testing_site", "facility", "client_status", "new_client"), "pregnant");
        assertTrue(field(type, "visit_type").getBoolean(LinkedMarpAnswers.LOCK));
        assertTrue(field(type, "pregnancy_breastfeeding_status").getBoolean(LinkedMarpAnswers.LOCK));
        assertFalse(field(type, "place").getBoolean(LinkedMarpAnswers.LOCK));
        Event prior = event("place", "community_outreach", "visit_type", "new_client");
        LinkedMarpAnswers.retain(prior, type);
        field(type, "place").put("value", "community_outreach");
        bind(type, prior).visitType(event("testing_site", "facility", "client_status", "return"), "breastfeeding");
        assertEquals("community_outreach", field(type, "place").getString("value"));
        assertEquals("breastfeeding", field(type, "pregnancy_breastfeeding_status").getString("value"));
        assertEquals(4, field(type, "visit_type").getJSONArray("options").length());
        assertFalse(field(type, "visit_type").getBoolean(LinkedMarpAnswers.LOCK));
        assertEquals("", field(type, "visit_type").getString("value"));
        bind(type, null).visitType(event("client_status", "transfer_in"), "");
        assertEquals("", field(type, "visit_type").getString("value"));
    }

    @Test public void correctionsRefreshUnchangedSiteAndMissingSourcesRemainEditable() throws Exception {
        JSONObject type = form("prep_visit_type");
        bind(type, null).visitType(event("testing_site", "facility"), "");
        Event prior = event("place", "facility");
        LinkedMarpAnswers.retain(prior, type);
        bind(type, prior).visitType(event("testing_site", "community"), "");
        assertEquals("community_outreach", field(type, "place").getString("value"));
        assertFalse(field(type, "pregnancy_breastfeeding_status").optBoolean(LinkedMarpAnswers.LOCK));
    }

    @Test public void screeningLocksExactAnswersOnly() throws Exception {
        JSONObject f = form("prep_screening");
        Event source = event("tested_hiv","yes","hiv_status","inconclusive","hep_b_testing","yes",
                "hep_b_result_given","yes","hep_b_result","negative","hep_c_testing","no",
                "sti_screening","positive","treatment_provided","treated");
        bind(f, null).screening(source, event("health_education_provided","sti,tb"), "pregnant");
        assertEquals("indeterminate", field(f,"prep_hiv_result").getString("value"));
        for (String key : Arrays.asList("prep_hiv_testing","prep_hiv_result","tested_hbv","hbv_result_given",
                "hbv_results","tested_hcv","sti_rti_treatment")) {
            assertTrue(key,field(f,key).getBoolean(LinkedMarpAnswers.LOCK));
        }
        assertFalse(field(f,"hcv_results").optBoolean(LinkedMarpAnswers.LOCK));
        assertFalse(field(f,"sti_rti_screening").getBoolean(LinkedMarpAnswers.LOCK));
        assertFalse(field(f,"health_edu_sti_provided").getBoolean(LinkedMarpAnswers.LOCK));
        assertEquals("yes",field(f,"health_edu_sti_provided").getString("value"));
    }

    @Test public void missingHtsDoesNotLockAnAutomaticallySuggestedNegative() throws Exception {
        JSONObject form = form("prep_screening");
        field(form,"prep_hiv_result").put("value","negative");
        bind(form,null).screening(event(),event(),"breastfeeding");
        assertFalse(field(form,"prep_hiv_result").optBoolean(LinkedMarpAnswers.LOCK));
        bind(form,null).screening(event("hiv_status","refused_results"),event(),"");
        assertEquals("refused_results",field(form,"prep_hiv_testing").getString("value"));
    }

    @Test public void condomNumbersLockedGroupedServicesEditableNoticeUnique() throws Exception {
        JSONObject f = form("prep_other_services");
        Event source = event("condoms_given","yes","type_of_issued_condoms","male_condoms,female_condoms",
                "number_of_male_condoms_issued","6","number_of_female_condoms_issued","3");
        Event other = event("other_services_provided","rch,legal_services,iga,other,covid_vaccine",
                "others_services_provided","Sports","other_services_referrals_provided","pep,sti,hvbc,vmmc,mat");
        bind(f,null).otherServices(source, other, PrEPOtherServicesIecPrefill.project(Collections.emptyList(),"id",day));
        assertEquals(2,field(f,"type_of_issued_condoms").getJSONArray("value").length());
        for (String key : Arrays.asList("condoms_given","type_of_issued_condoms","number_of_male_condoms_issued",
                "number_of_female_condoms_issued")) assertTrue(field(f,key).getBoolean(LinkedMarpAnswers.LOCK));
        assertTrue(field(f,"services_and_referrals").getString("value").contains("Sports"));
        assertTrue(field(f,"services_and_referral").getString("value").contains("pep"));
        assertFalse(field(f,"services").getBoolean(LinkedMarpAnswers.LOCK));
        assertFalse(field(f,"services_and_referral").getBoolean(LinkedMarpAnswers.LOCK));
        JSONArray fields = f.getJSONObject("step1").getJSONArray("fields");
        for (int i = 0; i < 2; i++) LinkedMarpAnswers.notice(f,RuntimeEnvironment.getApplication());
        JSONArray after = f.getJSONObject("step1").getJSONArray("fields");
        assertEquals(fields.length() + 1, after.length());
        assertEquals("marp_prefill_prompt",after.getJSONObject(0).getString("key"));
    }

    @Test public void disablingGroupDisablesChildren() {
        LinearLayout parent = new LinearLayout(RuntimeEnvironment.getApplication());
        RadioButton radio = new RadioButton(parent.getContext());
        parent.addView(radio);
        LinkedMarpAnswers.lock(parent);
        assertFalse(parent.isEnabled());
        assertFalse(radio.isEnabled());
    }

    @Test public void historyGatingAndDates() throws Exception {
        assertFalse(PrEPExternalHistory.required("new_client",true,true));
        assertTrue(PrEPExternalHistory.required("transfer_in",true,false));
        assertFalse(PrEPExternalHistory.required("transfer_in",false,false));
        for (String key : Arrays.asList("returning_client","visited_another_facility")) {
            assertTrue(PrEPExternalHistory.required(key,true,true));
            assertFalse(PrEPExternalHistory.required(key,true,false));
        }
        JSONObject f = form("prep_visit_type");
        f.getJSONObject("global").put("ask_transfer_history",true);
        field(f,"visit_type").put("value","transfer_in");
        field(f,"prep_prior_type").put("value","oral");
        field(f,"prep_prior_start").put("value","18-12-2026");
        field(f,"prep_prior_refill").put("value","18-12-2026");
        field(f,"prep_prior_days").put("value","30");
        assertEquals(R.string.prep_prior_today,PrEPExternalHistory.validation(f,f,today));
        field(f,"prep_prior_start").put("value","17-12-2026");
        assertEquals(0,PrEPExternalHistory.validation(f,f,today));
        field(f,"prep_prior_refill").put("value","19-12-2026");
        assertEquals(R.string.prep_prior_future,PrEPExternalHistory.validation(f,f,today));
        field(f,"prep_prior_refill").put("value","16-12-2026");
        assertEquals(R.string.prep_prior_before,PrEPExternalHistory.validation(f,f,today));
        for (String invalid : Arrays.asList("", "0", "-1", "1.5")) {
            field(f,"prep_prior_days").put("value",invalid);
            assertEquals(R.string.prep_prior_invalid,PrEPExternalHistory.validation(f,f,today));
        }
    }

    @Test public void injectionBoundariesAndStatusOptions() throws Exception {
        PrEPExternalHistory prior = PrEPExternalHistory.read(java.util.Map.of("prep_prior_start","01-01-2026",
                "prep_prior_type","len","prep_prior_injection","01-05-2026")::get);
        assertNotNull(prior);
        assertEquals(prior.dose.plusDays(180),prior.due());
        assertFalse(prior.restartOnly(prior.dose.plusWeeks(28)));
        assertTrue(prior.restartOnly(prior.dose.plusWeeks(28).plusDays(1)));
        for (String key : Arrays.asList("transfer_in","returning_client","visited_another_facility")) {
            JSONObject primary = field(form("prep_initiation"),"prep_status_not_discontinued");
            PrEPExternalHistory.statusChoices(primary,new JSONObject(),key);
            JSONArray choices = primary.getJSONArray("options");
            assertEquals(key.equals("visited_another_facility") ? 1 : 3,choices.length());
            assertEquals("continuing",choices.getJSONObject(0).getString("key"));
        }
    }
}
