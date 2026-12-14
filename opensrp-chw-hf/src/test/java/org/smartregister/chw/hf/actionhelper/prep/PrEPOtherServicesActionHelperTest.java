package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.smartregister.chw.kvp.model.BaseKvpVisitAction.Status.COMPLETED;
import static org.smartregister.chw.kvp.model.BaseKvpVisitAction.Status.PENDING;
import static org.smartregister.chw.kvp.util.Constants.PrEP_FOLLOWUP_FORMS.OTHER_SERVICES;
import static org.smartregister.chw.kvp.util.Constants.PrEP_FOLLOWUP_FORMS.SCREENING;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Obs;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class PrEPOtherServicesActionHelperTest {
    private static final String REFERRALS = "services_and_referral";
    private static final String REFERRAL_OTHER = "services_and_referral_other";
    private static final String SERVICE_OTHER = "services_and_referrals";
    private static final String NOTICE = "prep_condom_prefill_notice";
    private final PrEPOtherServicesActionHelper helper = new PrEPOtherServicesActionHelper(true, false);

    @Test
    public void savedCondomAnswerCompletesOtherServicesWithoutStiEducation() throws Exception {
        for (String answer : new String[]{"yes", "no"}) {
            helper.onPayloadReceived(payload(answer, false));
            assertEquals(COMPLETED, helper.evaluateStatusOnPayload());
        }
    }

    @Test
    public void retainedCardStillUsesItsStiAnswer() throws Exception {
        PrEPOtherServicesActionHelper retained = new PrEPOtherServicesActionHelper(false, false);
        retained.onPayloadReceived(payload("no", false));
        assertEquals(PENDING, retained.evaluateStatusOnPayload());
        retained.onPayloadReceived(payload(null, true));
        assertEquals(COMPLETED, retained.evaluateStatusOnPayload());
    }

    @Test
    public void screeningAnswerAloneDoesNotCompleteOtherServices() throws Exception {
        helper.onPayloadReceived(payload("yes", false));
        helper.onPayloadReceived(payload(null, true));
        assertEquals(PENDING, helper.evaluateStatusOnPayload());
    }

    @Test
    public void blankAndInvalidCondomAnswersRemainPending() throws Exception {
        for (String answer : new String[]{"", "YES", "unknown"}) {
            helper.onPayloadReceived(payload(answer, true));
            assertEquals(PENDING, helper.evaluateStatusOnPayload());
        }
    }

    @Test
    public void selectedNotInitiatedVisitRequiresAppointment() throws Exception {
        JSONObject form = new JSONObject(payload("no", false));
        form.getJSONObject("step1").getJSONArray("fields").put(new JSONObject()
                .put("key", "next_visit_date")
                .put("constraints", new JSONArray().put(new JSONObject())));

        helper.onJsonFormLoaded(form.toString(), null, null);
        JSONObject prepared = new JSONObject(helper.getPreProcessed());
        assertEquals(1, prepared.getJSONObject("step1").getJSONArray("fields").length());

        VisitDetail status = new VisitDetail();
        status.setDetails("not_initiated");
        helper.onJsonFormLoaded(form.toString(), null,
                Collections.singletonMap("prep_status", Collections.singletonList(status)));
        prepared = new JSONObject(helper.getPreProcessed());
        JSONArray fields = prepared.getJSONObject("step1").getJSONArray("fields");
        assertEquals("next_visit_date", fields.getJSONObject(fields.length() - 1).getString("key"));
        helper.onPayloadReceived(prepared.toString());
        assertEquals(PENDING, helper.evaluateStatusOnPayload());

        fields.getJSONObject(fields.length() - 1).put("value", "22-12-2026");
        helper.onPayloadReceived(prepared.toString());
        assertEquals(COMPLETED, helper.evaluateStatusOnPayload());
    }

    @Test
    public void verifiedIneligibleVisitRequiresAppointmentWithoutAnInitiationStatus() throws Exception {
        JSONObject form = new JSONObject(payload("no", false));
        form.getJSONObject("step1").getJSONArray("fields")
                .put(new JSONObject().put("key", "prep_appointment_guidance"))
                .put(new JSONObject().put("key", "next_visit_date")
                        .put("constraints", new JSONArray().put(new JSONObject())));

        PrEPOtherServicesActionHelper ineligible = new PrEPOtherServicesActionHelper(true, true);
        ineligible.onJsonFormLoaded(form.toString(), null, null);
        JSONObject prepared = new JSONObject(ineligible.getPreProcessed());
        JSONArray fields = prepared.getJSONObject("step1").getJSONArray("fields");
        assertEquals("prep_appointment_guidance", fields.getJSONObject(1).getString("key"));
        assertEquals("next_visit_date", fields.getJSONObject(2).getString("key"));
        assertFalse(fields.getJSONObject(2).has("value"));
        ineligible.onPayloadReceived(prepared.toString());
        assertEquals(PENDING, ineligible.evaluateStatusOnPayload());
    }

    @Test
    public void removesStiFromNewOtherServicesAndKeepsItForRetainedVisits() throws Exception {
        String form = payload("no", true);
        helper.onJsonFormLoaded(form, null, null);
        JSONObject preparedForm = new JSONObject(helper.getPreProcessed());
        JSONArray prepared = preparedForm.getJSONObject("step1").getJSONArray("fields");
        assertEquals(1, prepared.length());
        assertEquals("condoms_given", prepared.getJSONObject(0).getString("key"));
        assertTrue(PrEPOtherServicesActionHelper.hasPreparedStiFields(preparedForm, OTHER_SERVICES));
        PrEPOtherServicesActionHelper retained = new PrEPOtherServicesActionHelper(false, false);
        retained.onJsonFormLoaded(form, null, null);
        JSONObject preparedRetained = new JSONObject(retained.getPreProcessed());
        assertEquals(new JSONObject(form).getJSONObject("step1").toString(),
                preparedRetained.getJSONObject("step1").toString());
        assertTrue(PrEPOtherServicesActionHelper.hasPreparedStiFields(preparedRetained, OTHER_SERVICES));
    }

    @Test
    public void rejectsUnpreparedWrongCardAndInconsistentStiFields() throws Exception {
        String raw = payload("no", true);
        assertFalse(PrEPOtherServicesActionHelper.hasPreparedStiFields(new JSONObject(raw), OTHER_SERVICES));
        helper.onJsonFormLoaded(raw, null, null);
        JSONObject prepared = new JSONObject(helper.getPreProcessed());
        assertFalse(PrEPOtherServicesActionHelper.hasPreparedStiFields(prepared, SCREENING));
        prepared.getJSONObject("step1").getJSONArray("fields")
                .put(new JSONObject().put("key", "health_edu_sti_provided"));
        assertFalse(PrEPOtherServicesActionHelper.hasPreparedStiFields(prepared, OTHER_SERVICES));

        PrEPOtherServicesActionHelper retained = new PrEPOtherServicesActionHelper(false, false);
        retained.onJsonFormLoaded(raw, null, null);
        JSONObject duplicate = new JSONObject(retained.getPreProcessed());
        duplicate.getJSONObject("step1").getJSONArray("fields")
                .put(new JSONObject().put("key", "health_edu_sti_provided"));
        assertFalse(PrEPOtherServicesActionHelper.hasPreparedStiFields(duplicate, OTHER_SERVICES));
    }

    @Test
    public void vmmcAndCondomSuggestionsShareOneNoticeOnAnIndependentCopy() throws Exception {
        JSONObject prepared = otherServicesForm();
        field(prepared, SERVICE_OTHER).put("value", "Existing service");
        String original = prepared.toString();
        assertTrue(PrEPOtherServicesActionHelper.canSuggestReferral(prepared));

        JSONObject launch = PrEPOtherServicesActionHelper.withMarpSuggestions(prepared,
                Map.of("condoms_given", answer("no")),
                Map.of(REFERRALS, answer("other"), REFERRAL_OTHER, answer("VMMC")));

        assertEquals(original, prepared.toString());
        assertEquals(NOTICE, fields(launch).getJSONObject(0).getString("key"));
        assertEquals(fields(prepared).length() + 1, fields(launch).length());
        assertEquals("other", field(launch, REFERRALS).getJSONArray("value").getString(0));
        assertEquals("VMMC", field(launch, REFERRAL_OTHER).getString("value"));
        assertEquals("Existing service", field(launch, SERVICE_OTHER).getString("value"));
        assertEquals("no", field(launch, "condoms_given").getString("value"));
        assertSame(prepared, PrEPOtherServicesActionHelper.withMarpSuggestions(prepared,
                Collections.emptyMap(), Collections.emptyMap()));
    }

    @Test
    public void anyPreparedReferralAnswerBlocksThePair() throws Exception {
        JSONObject prepared = otherServicesForm();
        field(prepared, REFERRALS).getJSONArray("options").getJSONObject(0).put("value", true);
        assertFalse(PrEPOtherServicesActionHelper.canSuggestReferral(prepared));
        prepared = otherServicesForm();
        field(prepared, REFERRALS).put("value", new JSONArray().put("none"));
        assertFalse(PrEPOtherServicesActionHelper.canSuggestReferral(prepared));
        prepared = otherServicesForm();
        field(prepared, REFERRAL_OTHER).put("value", "Existing referral");
        assertFalse(PrEPOtherServicesActionHelper.canSuggestReferral(prepared));
    }

    @Test
    public void rejectsAnAmbiguousOrUnusableReferralPair() throws Exception {
        JSONObject prepared = otherServicesForm();
        fields(prepared).put(new JSONObject(field(prepared, REFERRAL_OTHER).toString()));
        assertFalse(PrEPOtherServicesActionHelper.canSuggestReferral(prepared));
        prepared = otherServicesForm();
        field(prepared, REFERRAL_OTHER).put("read_only", true);
        assertFalse(PrEPOtherServicesActionHelper.canSuggestReferral(prepared));
        prepared = otherServicesForm();
        field(prepared, REFERRAL_OTHER).remove("relevance");
        assertFalse(PrEPOtherServicesActionHelper.canSuggestReferral(prepared));
        prepared = otherServicesForm();
        field(prepared, REFERRALS).put("options", new JSONArray());
        assertFalse(PrEPOtherServicesActionHelper.canSuggestReferral(prepared));
    }

    @Test
    public void restoresEventOnlyOtherAndExactSpecifyWithoutAddingASuggestionNotice() throws Exception {
        JSONObject prepared = otherServicesForm();
        List<Obs> saved = List.of(observation(REFERRALS, "other"),
                observation(REFERRAL_OTHER, "Provider referral text"));

        JSONObject launch = PrEPOtherServicesActionHelper.withSavedReferral(prepared, saved, Set.of());

        assertEquals("other", field(launch, REFERRALS).getJSONArray("value").getString(0));
        assertEquals("Provider referral text", field(launch, REFERRAL_OTHER).getString("value"));
        assertEquals(fields(prepared).length(), fields(launch).length());
        assertTrue(PrEPOtherServicesActionHelper.canSuggestReferral(prepared));
        assertFalse(PrEPOtherServicesActionHelper.canSuggestReferral(launch));
    }

    @Test
    public void keepsPreparedAndExactDetailAnswersAheadOfEventRecovery() throws Exception {
        JSONObject prepared = otherServicesForm();
        field(prepared, REFERRAL_OTHER).put("value", "Prepared provider text");
        List<Obs> saved = List.of(observation(REFERRALS, "other"), observation(REFERRAL_OTHER, "Older event text"));
        assertSame(prepared, PrEPOtherServicesActionHelper.withSavedReferral(prepared, saved, Set.of(REFERRALS)));

        JSONObject launch = PrEPOtherServicesActionHelper.withSavedReferral(prepared, saved, Set.of());
        assertEquals("Prepared provider text", field(launch, REFERRAL_OTHER).getString("value"));
    }

    @Test
    public void preservesUnrenderedLegacyAnswersUntilTheReferralSelectionChanges() throws Exception {
        JSONObject prepared = otherServicesForm();
        List<Obs> legacy = List.of(observation(REFERRALS, "legacy_referral"),
                observation(REFERRAL_OTHER, "Legacy text"));
        assertSame(prepared, PrEPOtherServicesActionHelper.withSavedReferral(prepared, legacy, Set.of()));
        assertEquals(Set.of(REFERRALS, REFERRAL_OTHER),
                PrEPOtherServicesActionHelper.hiddenReferralAnswers(prepared, legacy, List.of()));
        assertTrue(PrEPOtherServicesActionHelper.hiddenReferralAnswers(prepared, legacy,
                List.of(observation(REFERRALS, "rch"))).isEmpty());
    }

    @Test
    public void allowsAnExplicitClearOfTheRestoredReferralPair() throws Exception {
        JSONObject prepared = otherServicesForm();
        List<Obs> saved = List.of(observation(REFERRALS, "other"), observation(REFERRAL_OTHER, "Original text"));
        JSONObject launch = PrEPOtherServicesActionHelper.withSavedReferral(prepared, saved, Set.of());
        assertTrue(PrEPOtherServicesActionHelper.hiddenReferralAnswers(launch, saved, List.of()).isEmpty());
    }

    @Test
    public void savedNonmaternalAnswersDoNotExposeMaternalOptions() throws Exception {
        for (String sex : List.of("Male", "")) {
            JSONObject prepared = otherServicesForm();
            field(prepared, "services").put("value", new JSONArray(List.of("mental_health")));
            field(prepared, REFERRALS).put("value", new JSONArray(List.of("legal_service")));

            JSONObject launch = PrEPOtherServicesActionHelper.withMaternalOptions(prepared, sex,
                    List.of(observation("services", "mental_health"), observation(REFERRALS, "legal_service")),
                    Map.of(), false);

            assertFalse(hasMaternalOption(launch, "services"));
            assertFalse(hasMaternalOption(launch, REFERRALS));
            assertEquals("mental_health", field(launch, "services").getJSONArray("value").getString(0));
            assertEquals("legal_service", field(launch, REFERRALS).getJSONArray("value").getString(0));
        }
    }

    @Test
    public void freshControlsUseRegistrationSexAndKeepNoneAvailable() throws Exception {
        for (String sex : List.of("Male", "", " Female ")) {
            JSONObject launch = PrEPOtherServicesActionHelper.withCurrentServiceOptions(
                    otherServicesForm(), sex, List.of(), Map.of());
            assertEquals("Female".equals(sex.trim()), hasMaternalOption(launch, "services"));
            assertEquals("Female".equals(sex.trim()), hasMaternalOption(launch, REFERRALS));
            assertTrue(org.smartregister.util.JsonFormUtils.getFieldJSONObject(
                    field(launch, REFERRALS).getJSONArray("options"), "none") != null);
        }
    }

    @Test
    public void currentVisitClearsRecordedIneligibleChoicesAndRetainsOtherCodesAndText() throws Exception {
        JSONObject prepared = otherServicesForm();
        field(prepared, REFERRAL_OTHER).put("value", "Synthetic specialist referral");
        List<Obs> previous = List.of(observation("services", "rch", "mental_health"),
                observation(REFERRALS, "rch", "prep", "sti", "other"),
                observation(REFERRAL_OTHER, "Synthetic specialist referral"));

        JSONObject current = PrEPOtherServicesActionHelper.withCurrentServiceOptions(prepared, "Male", previous, Map.of());
        current = PrEPOtherServicesActionHelper.withSavedReferral(current, previous, Set.of());
        assertFalse(hasMaternalOption(current, "services"));
        assertFalse(hasMaternalOption(current, REFERRALS));
        assertFalse(hasReferralOption(current, "prep"));
        assertEquals("[\"mental_health\"]", field(current, "services").getJSONArray("value").toString());
        assertEquals("[\"sti\",\"other\"]", field(current, REFERRALS).getJSONArray("value").toString());
        assertEquals("Synthetic specialist referral", field(current, REFERRAL_OTHER).getString("value"));
        List<Obs> returned = List.of(observation(REFERRALS, "sti", "other"),
                observation(REFERRAL_OTHER, "Synthetic specialist referral"));
        assertFalse(PrEPOtherServicesActionHelper.hiddenReferralAnswers(current, previous, returned).contains(REFERRALS));

        JSONObject historical = PrEPOtherServicesActionHelper.withMaternalOptions(prepared, "Male", previous, Map.of(), false);
        assertTrue(hasMaternalOption(historical, "services"));
        assertTrue(hasMaternalOption(historical, REFERRALS));
        assertTrue(hasReferralOption(historical, "prep"));
    }

    @Test
    public void currentVisitDoesNotRetainAnOldReferralWhenAllItsCodesAreFiltered() throws Exception {
        List<Obs> obsolete = List.of(observation(REFERRALS, "prep", "rch"));
        JSONObject live = PrEPOtherServicesActionHelper.withCurrentServiceOptions(
                otherServicesForm(), "Male", obsolete, Map.of());
        assertEquals("[]", field(live, REFERRALS).getJSONArray("value").toString());
        assertFalse(PrEPOtherServicesActionHelper.hiddenReferralAnswers(live, obsolete, List.of()).contains(REFERRALS));

        JSONObject female = PrEPOtherServicesActionHelper.withCurrentServiceOptions(
                otherServicesForm(), "Female", obsolete, Map.of());
        assertEquals("[\"rch\"]", field(female, REFERRALS).getJSONArray("value").toString());
        assertFalse(PrEPOtherServicesActionHelper.hiddenReferralAnswers(
                female, obsolete, List.of(observation(REFERRALS, "rch"))).contains(REFERRALS));
    }

    @Test
    public void explicitNoneSurvivesWhenItIsTheOnlyEligibleSavedReferral() throws Exception {
        List<Obs> previous = List.of(observation(REFERRALS, "prep", "none"));
        JSONObject launch = PrEPOtherServicesActionHelper.withCurrentServiceOptions(
                otherServicesForm(), "Female", previous, Map.of());
        assertEquals("[\"none\"]", field(launch, REFERRALS).getJSONArray("value").toString());
        assertFalse(PrEPOtherServicesActionHelper.hiddenReferralAnswers(
                launch, previous, List.of(observation(REFERRALS, "none"))).contains(REFERRALS));
    }

    @Test
    public void historicalPepIsRetainedWhenNativeFormSavesTheVisibleCodesSeparately() throws Exception {
        List<Obs> previous = List.of(observation(REFERRALS, "pep", "prep", "sti"));
        JSONObject historical = PrEPOtherServicesActionHelper.withMaternalOptions(
                otherServicesForm(), "Female", previous, Map.of(), false);
        historical = PrEPOtherServicesActionHelper.withSavedReferral(historical, previous, Set.of());
        List<Obs> submitted = List.of(observation(REFERRALS, "prep"), observation(REFERRALS, "sti"));

        assertEquals(Set.of(REFERRALS),
                PrEPOtherServicesActionHelper.hiddenReferralAnswers(historical, previous, submitted));
        assertTrue(PrEPOtherServicesActionHelper.hiddenReferralAnswers(
                historical, previous, List.of(observation(REFERRALS, "prep"))).isEmpty());
    }

    @Test
    public void prepReferralOnlyReopensForVisitsWithThatSavedCode() throws Exception {
        JSONObject prepared = otherServicesForm();
        JSONObject referrals = field(prepared, REFERRALS);
        org.smartregister.util.JsonFormUtils.getFieldJSONObject(referrals.getJSONArray("options"), "prep")
                .put("value", true);
        referrals.put("value", new JSONArray(List.of("prep", "sti")));

        JSONObject fresh = PrEPOtherServicesActionHelper.withMaternalOptions(
                prepared, "Female", List.of(), Map.of(), false);
        assertFalse(hasReferralOption(fresh, "prep"));
        assertEquals("[\"sti\"]", field(fresh, REFERRALS).getJSONArray("value").toString());
        assertTrue(hasReferralOption(prepared, "prep"));

        List<Obs> saved = List.of(observation(REFERRALS, "prep"), observation(REFERRALS, "sti"));
        JSONObject reopened = PrEPOtherServicesActionHelper.withMaternalOptions(
                otherServicesForm(), "Female", saved, Map.of(), false);
        assertTrue(hasReferralOption(reopened, "prep"));
        assertEquals("[\"prep\",\"sti\"]", field(reopened, REFERRALS).getJSONArray("value").toString());

        JSONObject staged = PrEPOtherServicesActionHelper.withMaternalOptions(
                otherServicesForm(), "Female", saved, Map.of(), true);
        assertFalse(hasReferralOption(staged, "prep"));
    }

    private static boolean hasReferralOption(JSONObject form, String code) throws Exception {
        JSONArray options = field(form, REFERRALS).getJSONArray("options");
        return org.smartregister.util.JsonFormUtils.getFieldJSONObject(options, code) != null;
    }

    @Test
    public void preparedValuesAndExplicitBlankDoNotCountAsRecordedMaternalAnswers() throws Exception {
        JSONObject prepared = otherServicesForm();
        JSONObject services = field(prepared, "services");
        services.put("value", new JSONArray(List.of("rch", "mental_health")));
        org.smartregister.util.JsonFormUtils.getFieldJSONObject(services.getJSONArray("options"), "rch")
                .put("value", true);
        field(prepared, REFERRALS).put("value", new JSONArray(List.of("none")));

        JSONObject launch = PrEPOtherServicesActionHelper.withMaternalOptions(prepared, "",
                List.of(observation("services", "")), Map.of("services", answer("rch")), false);

        assertFalse(hasMaternalOption(launch, "services"));
        assertFalse(hasMaternalOption(launch, REFERRALS));
        assertEquals(new JSONArray(List.of("mental_health")).toString(), field(launch, "services").getJSONArray("value").toString());
        assertEquals(new JSONArray(List.of("none")).toString(), field(launch, REFERRALS).getJSONArray("value").toString());
        assertTrue(hasMaternalOption(prepared, "services"));
    }

    @Test
    public void restoresDetailOnlyMaternalSelectionWithoutOpeningOtherList() throws Exception {
        JSONObject launch = PrEPOtherServicesActionHelper.withMaternalOptions(otherServicesForm(),
                "Male", List.of(), Map.of(REFERRALS, answer("rch, legal_service")), false);
        assertFalse(hasMaternalOption(launch, "services"));
        assertTrue(hasMaternalOption(launch, REFERRALS));
        assertEquals("[\"rch\",\"legal_service\"]", field(launch, REFERRALS).getJSONArray("value").toString());
    }

    private static boolean hasMaternalOption(JSONObject form, String key) throws Exception {
        return org.smartregister.util.JsonFormUtils.getFieldJSONObject(
                field(form, key).getJSONArray("options"), "rch") != null;
    }

    private static Obs observation(String key, String... values) {
        return new Obs("concept", "text", key, null, List.of(values), List.of(), null, key);
    }

    private static JSONObject otherServicesForm() throws Exception {
        byte[] fixture = Files.readAllBytes(Paths.get("src/main/assets/json.form/prep_other_services.json"));
        return new JSONObject(new String(fixture, StandardCharsets.UTF_8));
    }

    private static JSONArray fields(JSONObject form) throws Exception {
        return form.getJSONObject("step1").getJSONArray("fields");
    }

    private static JSONObject field(JSONObject form, String key) throws Exception {
        return org.smartregister.util.JsonFormUtils.getFieldJSONObject(fields(form), key);
    }

    private static List<VisitDetail> answer(String value) {
        VisitDetail detail = new VisitDetail();
        detail.setDetails(value);
        return Collections.singletonList(detail);
    }

    private static String payload(String condomsGiven, boolean hasStiEducation) throws Exception {
        JSONArray fields = new JSONArray();
        if (condomsGiven != null) {
            fields.put(new JSONObject().put("key", "condoms_given").put("value", condomsGiven));
        }
        if (hasStiEducation) {
            fields.put(new JSONObject().put("key", "health_edu_sti_provided").put("value", "yes"));
            fields.put(new JSONObject().put("key", "sti_rti_screening").put("value", "positive"));
            fields.put(new JSONObject().put("key", "sti_rti_treatment").put("value", "treated"));
        }
        return new JSONObject().put("count", "1").put("step1", new JSONObject().put("fields", fields))
                .toString();
    }
}
