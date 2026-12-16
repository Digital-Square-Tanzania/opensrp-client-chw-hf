package org.smartregister.chw.hf.interactor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_REGISTRATION;

import com.vijay.jsonwizard.utils.FormUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.smartregister.chw.hf.actionhelper.kvp.KvpHealthEducationHelper;
import org.smartregister.chw.hf.actionhelper.kvp.KvpOtherServicesActionHelper;
import org.smartregister.chw.hf.actionhelper.kvp.MarpServiceEligibility;
import org.smartregister.chw.hf.utils.MarpPregnancyStatus;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.repository.AllSharedPreferences;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.TimeZone;

public class MarpServiceEligibilityTest {

    private static final String CLIENT = "synthetic-client";
    private static final String EDUCATION_FORM = "kvp_health_education";
    private static final String REFERRALS_FORM = "kvp_other_services_and_referrals";
    private static final String TOPICS = "health_education_provided";
    private static final String SERVICES = "other_services_provided";
    private static final String REFERRALS = "other_services_referrals_provided";
    private static final Set<String> MATRIX_TOPICS = Set.of("vmmc", "cacx", "prep");
    private static final Set<String> MATRIX_REFERRALS = Set.of("cecap", "fp", "pep", "rch");
    private static final Locale SWAHILI = new Locale("sw");

    @Test
    public void issue404DominantGroupAndHivHideOnlyInapplicableOptions() throws Exception {
        Event registration = event(KVP_REGISTRATION, "2026-10-01T12:00:00Z",
                answer("client_group", "pregnant_breastfeeding_high_risk"));
        var group = resolve(List.of(biomedical("2026-12-13T10:00:00Z", null, "negative")), List.of(registration));
        var topics = education(Locale.ENGLISH, new KvpHealthEducationHelper(group), Map.of());
        assertFalse(codes(topics, TOPICS, false).contains("cacx"));
        var services = referrals(Locale.ENGLISH, new KvpOtherServicesActionHelper("Female", group), Map.of());
        assertTrue(java.util.Collections.disjoint(codes(services, REFERRALS, false), Set.of("fp", "cecap", "pep", "prep")));
    }

    @Test
    public void issue404PositiveHidesPepEducation() throws Exception {
        var positive = resolve(List.of(biomedical("2026-12-13T10:00:00Z", null, "positive")), List.of());
        var topics = education(SWAHILI, new KvpHealthEducationHelper(positive), Map.of());
        assertFalse(codes(topics, TOPICS, false).contains("pep"));
        assertTrue(codes(topics, TOPICS, false).contains("cacx"));
    }

    @Test
    public void selectionsFollowTheMatrixInBothLanguages() throws Exception {
        for (Locale locale : List.of(Locale.ENGLISH, SWAHILI)) {
            assertMatrix(locale, "Male", null, "negative",
                    Set.of("vmmc", "prep"), Set.of("fp", "pep"));
            assertMatrix(locale, "Male", null, "known_positive",
                    Set.of(), Set.of("fp"));
            assertMatrix(locale, "Female", MarpPregnancyStatus.NEITHER, "negative",
                    Set.of("cacx", "prep"), Set.of("cecap", "fp", "pep", "rch"));
            assertMatrix(locale, "Female", MarpPregnancyStatus.PREGNANT, "negative",
                    Set.of("prep"), Set.of("rch"));
            assertMatrix(locale, "Female", MarpPregnancyStatus.NEITHER, "positive",
                    Set.of("cacx"), Set.of("cecap", "fp", "rch"));
            assertMatrix(locale, "Female", MarpPregnancyStatus.PREGNANT, "positive",
                    Set.of(), Set.of("rch"));
            assertMatrix(locale, "", null, "negative", Set.of("prep"), Set.of("pep"));
        }
    }

    @Test
    public void reopeningAfterSameDayBiomedicalEditsClearsOnlyIneligibleAnswers() throws Exception {
        Event negative = biomedical("2026-12-13T08:00:00Z", MarpPregnancyStatus.NEITHER, "negative");
        Event positive = biomedical("2026-12-13T09:00:00Z", MarpPregnancyStatus.NEITHER, "positive");
        Event pregnant = biomedical("2026-12-13T10:00:00Z", MarpPregnancyStatus.PREGNANT, "");
        Event refused = biomedical("2026-12-13T10:30:00Z", null, "refused_results");

        Map<String, List<VisitDetail>> education = Map.of(TOPICS, detail("prep, cacx, sti"),
                "health_education_delivery_modes_prep", detail("leaflets"),
                "health_education_delivery_modes_cacx", detail("leaflets"),
                "health_education_delivery_modes_sti", detail("leaflets"));
        Map<String, List<VisitDetail>> referrals = Map.of(SERVICES, detail("rch"),
                REFERRALS, detail("pep, fp, cecap, rch, sti"));

        MarpServiceEligibility afterHiv = resolve(List.of(positive, negative), List.of());
        JSONObject hivEducation = education(SWAHILI, new KvpHealthEducationHelper(afterHiv), education);
        assertEquals(Set.of("cacx", "sti"), selected(hivEducation, TOPICS));
        assertFalse(FormUtils.getFieldFromForm(hivEducation, "health_education_delivery_modes_prep").has("key"));
        assertEquals(Set.of("fp", "cecap", "rch", "sti"),
                selected(referrals(SWAHILI, new KvpOtherServicesActionHelper("Female", afterHiv), referrals), REFERRALS));

        MarpServiceEligibility afterPregnancy = resolve(List.of(pregnant, negative, refused, positive), List.of());
        JSONObject pregnantEducation = education(Locale.ENGLISH, new KvpHealthEducationHelper(afterPregnancy), education);
        assertEquals(Set.of("sti"), selected(pregnantEducation, TOPICS));
        assertFalse(FormUtils.getFieldFromForm(pregnantEducation, "health_education_delivery_modes_cacx").has("key"));
        JSONObject pregnantReferrals = referrals(Locale.ENGLISH, new KvpOtherServicesActionHelper("Female", afterPregnancy), referrals);
        assertEquals(Set.of("rch", "sti"), selected(pregnantReferrals, REFERRALS));
        assertEquals(Set.of("rch"), selected(pregnantReferrals, SERVICES));
    }

    @Test
    public void pregnancyUsesTodayWithBiomedicalPrecedenceAndHivUsesLatestActualResult() throws Exception {
        Event yesterday = biomedical("2026-12-12T20:59:00Z", MarpPregnancyStatus.PREGNANT, "positive");
        Event screening = event(KVP_REGISTRATION, "2026-12-12T21:01:00Z",
                answer("is_pregnant", "yes"), answer("hiv_status_on_screening", "negative"));
        Event today = biomedical("2026-12-13T08:00:00Z", MarpPregnancyStatus.NEITHER, "negative");
        Event noResult = biomedical("2026-12-13T09:00:00Z", null, "refused_results");

        JSONObject previousOnly = education(Locale.ENGLISH, new KvpHealthEducationHelper(
                resolve(List.of(yesterday), List.of())), Map.of());
        assertTrue(codes(previousOnly, TOPICS, false).contains("cacx"));
        assertFalse(codes(previousOnly, TOPICS, false).contains("prep"));

        JSONObject fromScreening = education(Locale.ENGLISH, new KvpHealthEducationHelper(
                resolve(List.of(yesterday), List.of(screening))), Map.of());
        assertFalse(codes(fromScreening, TOPICS, false).contains("cacx"));
        assertFalse(codes(fromScreening, TOPICS, false).contains("prep"));

        JSONObject current = education(Locale.ENGLISH, new KvpHealthEducationHelper(
                resolve(List.of(yesterday, today, noResult), List.of(screening))), Map.of());
        assertTrue(codes(current, TOPICS, false).containsAll(Set.of("cacx", "prep")));
    }

    @Test
    public void eligibleAndHistoricalCodesRoundTripAcrossLanguages() throws Exception {
        for (Locale locale : List.of(Locale.ENGLISH, SWAHILI)) {
            Locale otherLocale = locale.equals(SWAHILI) ? Locale.ENGLISH : SWAHILI;
            MarpServiceEligibility eligibility = new MarpServiceEligibility("Female", MarpPregnancyStatus.NEITHER, "positive");
            Map<String, List<VisitDetail>> activeEducation = Map.of(TOPICS, detail("cacx"),
                    "health_education_delivery_modes_cacx", detail("leaflets"));
            JSONObject current = education(locale, new KvpHealthEducationHelper(eligibility), activeEducation);
            Map<String, List<VisitDetail>> currentDetails = save(current, Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT);
            assertEquals("cacx", currentDetails.get(TOPICS).get(0).getDetails());
            assertEquals(Set.of("cacx"), selected(education(otherLocale, new KvpHealthEducationHelper(eligibility), currentDetails), TOPICS));

            Map<String, List<VisitDetail>> activeReferrals = Map.of(SERVICES, detail("rch"), REFERRALS, detail("cecap, rch"));
            JSONObject referrals = referrals(locale, new KvpOtherServicesActionHelper("Female", eligibility), activeReferrals);
            Map<String, List<VisitDetail>> referralDetails = save(referrals, Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT);
            assertEquals(Set.of("cecap", "rch"), selected(referrals(otherLocale,
                    new KvpOtherServicesActionHelper("Female", eligibility), referralDetails), REFERRALS));

            Map<String, List<VisitDetail>> historicalEducation = Map.of(TOPICS, detail("prep, sti"),
                    "health_education_delivery_modes_prep", detail("leaflets"),
                    "health_education_delivery_modes_sti", detail("leaflets"));
            JSONObject historical = education(locale, new KvpHealthEducationHelper(), historicalEducation);
            Map<String, List<VisitDetail>> historyDetails = save(historical, Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT);
            assertEquals(Set.of("prep", "sti"), selected(education(otherLocale, new KvpHealthEducationHelper(), historyDetails), TOPICS));

            Map<String, List<VisitDetail>> historicalReferrals = Map.of(SERVICES, detail("none"), REFERRALS, detail("pep, sti"));
            JSONObject oldReferrals = referrals(locale, new KvpOtherServicesActionHelper("Female"), historicalReferrals);
            Map<String, List<VisitDetail>> oldDetails = save(oldReferrals, Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT);
            assertEquals(Set.of("pep", "sti"), selected(referrals(otherLocale, new KvpOtherServicesActionHelper("Female"), oldDetails), REFERRALS));
        }
    }

    private static void assertMatrix(Locale locale, String sex, String pregnancy, String hiv,
                                     Set<String> topics, Set<String> referrals) throws Exception {
        MarpServiceEligibility eligibility = new MarpServiceEligibility(sex, pregnancy, hiv);
        JSONObject education = education(locale, new KvpHealthEducationHelper(eligibility), Map.of());
        Set<String> displayedTopics = codes(education, TOPICS, false);
        displayedTopics.retainAll(MATRIX_TOPICS);
        assertEquals(topics, displayedTopics);
        JSONObject other = referrals(locale, new KvpOtherServicesActionHelper(sex, eligibility), Map.of());
        Set<String> displayedReferrals = codes(other, REFERRALS, false);
        displayedReferrals.retainAll(MATRIX_REFERRALS);
        assertEquals(referrals, displayedReferrals);
        assertEquals("Female".equals(sex), codes(other, SERVICES, false).contains("rch"));
    }

    private static JSONObject education(Locale locale, KvpHealthEducationHelper helper,
                                         Map<String, List<VisitDetail>> details) throws Exception {
        JSONObject initial = form(EDUCATION_FORM, locale);
        KvpJsonFormUtils.populateForm(initial, details);
        helper.onJsonFormLoaded(initial.toString(), null, details);
        JSONObject prepared = helper.getPreProcessed() == null ? initial : new JSONObject(helper.getPreProcessed());
        KvpJsonFormUtils.populateForm(prepared, details);
        helper.onPayloadReceived(prepared.toString());
        return new JSONObject(helper.postProcess(prepared.toString()));
    }

    private static JSONObject referrals(Locale locale, KvpOtherServicesActionHelper helper,
                                         Map<String, List<VisitDetail>> details) throws Exception {
        JSONObject initial = form(REFERRALS_FORM, locale);
        KvpJsonFormUtils.populateForm(initial, details);
        helper.onJsonFormLoaded(initial.toString(), null, details);
        JSONObject prepared = new JSONObject(helper.getPreProcessed());
        KvpJsonFormUtils.populateForm(prepared, details);
        helper.onPayloadReceived(prepared.toString());
        return new JSONObject(helper.postProcess(prepared.toString()));
    }

    private static JSONObject form(String name, Locale locale) throws Exception {
        String json = Files.readString(Path.of("src/main/assets/json.form", name + ".json"));
        ResourceBundle strings = ResourceBundle.getBundle(name, locale);
        for (String key : strings.keySet()) {
            json = json.replace("{{" + key + "}}", strings.getString(key));
        }
        return new JSONObject(json);
    }

    private static Set<String> codes(JSONObject form, String key, boolean selectedOnly) throws Exception {
        JSONArray options = FormUtils.getFieldFromForm(form, key).getJSONArray("options");
        Set<String> codes = new HashSet<>();
        for (int i = 0; i < options.length(); i++) {
            JSONObject option = options.getJSONObject(i);
            if (!selectedOnly || option.optBoolean("value")) {
                codes.add(option.getString("key"));
            }
        }
        return codes;
    }

    private static Set<String> selected(JSONObject form, String key) throws Exception {
        JSONObject field = FormUtils.getFieldFromForm(form, key);
        JSONArray answers = field.getJSONArray("value");
        Set<String> selected = new HashSet<>();
        for (int i = 0; i < answers.length(); i++) {
            selected.add(answers.getString(i));
        }
        assertEquals(selected, codes(form, key, true));
        return selected;
    }

    private static Map<String, List<VisitDetail>> save(JSONObject form, String type) throws JSONException {
        KvpLibrary.init(null, null, 67, 32);
        AllSharedPreferences preferences = new AllSharedPreferences(null) {
            @Override
            public String fetchRegisteredANM() {
                return "synthetic-provider";
            }
        };
        Event event = KvpJsonFormUtils.processVisitJsonForm(preferences, CLIENT, type,
                Map.of(type, form.toString()), Constants.TABLES.KVP_FOLLOW_UP);
        return NCUtil.eventsObsToDetails(event.getObs(), "synthetic-visit", CLIENT);
    }

    private static List<VisitDetail> detail(String value) {
        VisitDetail detail = new VisitDetail();
        detail.setDetails(value);
        return List.of(detail);
    }

    private static MarpServiceEligibility resolve(List<Event> biomedical, List<Event> screening) {
        Calendar today = Calendar.getInstance(TimeZone.getTimeZone("Africa/Dar_es_Salaam"));
        today.setTime(Date.from(Instant.parse("2026-12-13T11:00:00Z")));
        return MarpServiceEligibilityReadback.resolve("Female", CLIENT, today, biomedical, screening, () -> "positive");
    }

    private static Obs answer(String key, String value) {
        return new Obs().withFieldCode(key).withFormSubmissionField(key).withValues(List.of(value));
    }

    private static Event biomedical(String date, String pregnancy, String hiv) {
        return pregnancy == null ? event(KVP_BIO_MEDICAL_SERVICE_VISIT, date, answer("hiv_status", hiv))
                : event(KVP_BIO_MEDICAL_SERVICE_VISIT, date,
                        answer(MarpPregnancyStatus.FIELD, pregnancy), answer("hiv_status", hiv));
    }

    private static Event event(String type, String date, Obs... answers) {
        return new Event().withBaseEntityId(CLIENT).withEventType(type)
                .withEventDate(Date.from(Instant.parse(date))).withObs(List.of(answers));
    }
}
