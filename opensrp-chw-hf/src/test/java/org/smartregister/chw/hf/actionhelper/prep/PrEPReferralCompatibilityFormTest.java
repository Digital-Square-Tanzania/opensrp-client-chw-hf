package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesRequiredFormTest.choose;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesRequiredFormTest.field;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesRequiredFormTest.preparedForm;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesRequiredFormTest.selections;

import android.app.Application;
import android.widget.CheckBox;

import com.google.gson.Gson;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.smartregister.chw.hf.interactor.PrEPVisitInteractor;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.interactor.BaseKvpVisitInteractor;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.repository.VisitRepository.PrEPVisitWrite;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.repository.AllSharedPreferences;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 34)
public class PrEPReferralCompatibilityFormTest {
    private static final String REFERRALS = "services_and_referral";
    private static final Gson GSON = new Gson();

    @Test
    public void newPrEPReferralUsesItsOwnCodeAndReopensInSelectedLanguage() throws Exception {
        KvpLibrary.init(null, null, 67, 32);
        for (String language : List.of("en", "sw")) {
            String otherLanguage = "en".equals(language) ? "sw" : "en";
            JSONObject form = preparedForm(language, otherLanguage);
            assertNoPepOption(form);
            Event saved;
            try (var controller = PrEPPreferredTypeFormTest.open(form)) {
                var activity = controller.get();
                var prep = PrEPPreferredTypeFormTest.widget(activity, CheckBox.class, REFERRALS, "prep");
                assertEquals(caption(language), prep.getText().toString());
                assertFalse(prep.isChecked());
                PrEPPreferredTypeFormTest.select(activity, "condoms_given", "no");
                choose(activity, "services", "none");
                choose(activity, REFERRALS, "prep");
                saved = convert(PrEPPreferredTypeFormTest.save(activity));
            }

            saved.setFormSubmissionId("new-" + language);
            var visit = NCUtil.eventToVisit(saved, "visit-" + language);
            Obs referral = requireReferral(GSON.fromJson(visit.getJson(), Event.class));
            assertEquals(REFERRALS, referral.getFieldCode());
            assertEquals(List.of("prep"), referral.getValues());
            var normalized = visit.getVisitDetails().get(REFERRALS).get(0);
            assertEquals("prep", normalized.getDetails());
            assertEquals(caption(language), normalized.getHumanReadable());
            assertEquals(List.of("prep"), GSON.fromJson(normalized.getJsonDetails(), Obs.class).getValues());

            JSONObject reopened = preparedForm(otherLanguage, language);
            KvpJsonFormUtils.populateForm(reopened, visit.getVisitDetails());
            reopened = PrEPOtherServicesActionHelper.withSavedReferral(reopened, saved.getObs(), Set.of(REFERRALS));
            assertEquals(Set.of("prep"), selections(reopened, REFERRALS));
            try (var controller = PrEPPreferredTypeFormTest.open(reopened)) {
                var option = PrEPPreferredTypeFormTest.widget(controller.get(), CheckBox.class, REFERRALS, "prep");
                assertTrue(option.isChecked());
                assertEquals(caption(otherLanguage), option.getText().toString());
            }
        }
    }

    @Test
    @Config(sdk = 28)
    public void providerCanReplacePrefilledNoneAndReopenTheSavedReferral() throws Exception {
        KvpLibrary.init(null, null, 67, 32);
        for (String language : List.of("en", "sw")) {
            String otherLanguage = "en".equals(language) ? "sw" : "en";
            JSONObject prepared = preparedForm(language, otherLanguage);
            VisitDetail none = new VisitDetail();
            none.setVisitKey(REFERRALS);
            none.setDetails("none");
            JSONObject launch = PrEPOtherServicesActionHelper.withMarpSuggestions(
                    prepared, Map.of(), Map.of(REFERRALS, List.of(none)));
            Event saved;
            try (var controller = PrEPPreferredTypeFormTest.open(launch)) {
                var activity = controller.get();
                assertEquals(Set.of("none"), selections(activity.getmJSONObject(), REFERRALS));
                PrEPPreferredTypeFormTest.select(activity, "condoms_given", "no");
                choose(activity, "services", "none");
                choose(activity, REFERRALS, "sti");
                assertEquals(Set.of("sti"), selections(activity.getmJSONObject(), REFERRALS));
                saved = convert(PrEPPreferredTypeFormTest.save(activity));
            }

            saved.setFormSubmissionId("provider-override-" + language);
            Visit visit = NCUtil.eventToVisit(saved, "visit-" + language);
            Event reopenedEvent = GSON.fromJson(visit.getJson(), Event.class);
            assertEquals(List.of("sti"), requireReferral(reopenedEvent).getValues());
            JSONObject reopened = preparedForm(otherLanguage, language);
            KvpJsonFormUtils.populateForm(reopened, visit.getVisitDetails());
            reopened = PrEPOtherServicesActionHelper.withSavedReferral(
                    reopened, reopenedEvent.getObs(), Set.of(REFERRALS));
            assertFalse(PrEPOtherServicesActionHelper.canSuggestReferral(reopened));
            try (var controller = PrEPPreferredTypeFormTest.open(reopened)) {
                assertEquals(Set.of("sti"), selections(controller.get().getmJSONObject(), REFERRALS));
            }
        }
    }

    @Test
    public void historicalPepIsDisplayOnlyAndRetainedOnUnrelatedSave() throws Exception {
        KvpLibrary.init(null, null, 67, 32);
        for (List<String> codes : List.of(List.of("pep"), List.of("pep", "legal_service"))) {
            for (String language : List.of("en", "sw")) {
                Event historical = convert(preparedForm(language, "en".equals(language) ? "sw" : "en"));
                historical.setFormSubmissionId("old");
                historical.addObs(new Obs("concept", "text", REFERRALS, "", List.copyOf(codes),
                        List.of("PEP"), null, REFERRALS));
                var snapshot = NCUtil.eventToVisit(historical, "historical");
                String original = snapshot.getJson();
                var saved = GSON.fromJson(original, Event.class);
                assertEquals(codes, requireReferral(saved).getValues());
                assertTrue(snapshot.getVisitDetails().get(REFERRALS).get(0).getDetails().contains("pep"));

                JSONObject form = preparedForm(language, "en".equals(language) ? "sw" : "en");
                KvpJsonFormUtils.populateForm(form, snapshot.getVisitDetails());
                JSONObject launch = PrEPOtherServicesActionHelper.withSavedReferral(
                        form, saved.getObs(), Set.of(REFERRALS));
                assertNoPepOption(launch);
                String historicalCaption = "en".equals(language)
                        ? "Previously recorded referral: PEP" : "Rufaa iliyorekodiwa awali: PEP";
                String label = field(launch, REFERRALS).getString("label");
                assertTrue(label.endsWith("\n" + historicalCaption));
                assertEquals(label, field(PrEPOtherServicesActionHelper.withSavedReferral(
                        launch, saved.getObs(), Set.of(REFERRALS)), REFERRALS).getString("label"));
                assertEquals(codes.size() > 1, field(launch, REFERRALS).has("v_required"));

                try (var controller = PrEPPreferredTypeFormTest.open(launch)) {
                    var activity = controller.get();
                    PrEPPreferredTypeFormTest.select(activity, "condoms_given", "no");
                    choose(activity, "services", "none");
                    JSONObject returned = PrEPPreferredTypeFormTest.save(activity);
                    for (boolean history : List.of(false, true)) {
                        Visit replacement = prepareReplacement(snapshot, launch, returned, history);
                        Obs retained = requireReferral(GSON.fromJson(replacement.getJson(), Event.class));
                        assertEquals(codes, retained.getValues());
                        assertEquals(List.of("PEP"), retained.getHumanReadableValues());
                        assertEquals(snapshot.getVisitDetails().get(REFERRALS).get(0).getJsonDetails(),
                                replacement.getVisitDetails().get(REFERRALS).get(0).getJsonDetails());
                    }
                }
                assertEquals(original, snapshot.getJson());
            }
        }
    }

    @Test
    public void explicitlyReplacingHistoricalPepDoesNotRestoreItOnHistoryReopen() throws Exception {
        KvpLibrary.init(null, null, 67, 32);
        List<Obs> previous = List.of(new Obs("concept", "text", REFERRALS, "", List.of("pep"),
                List.of("PEP"), null, REFERRALS));
        JSONObject prepared = preparedForm("en", "sw");
        JSONObject launch = PrEPOtherServicesActionHelper.withSavedReferral(prepared, previous, Set.of(REFERRALS));
        try (var controller = PrEPPreferredTypeFormTest.open(launch)) {
            var activity = controller.get();
            PrEPPreferredTypeFormTest.select(activity, "condoms_given", "no");
            choose(activity, "services", "none");
            choose(activity, REFERRALS, "prep");
            JSONObject staged = PrEPPreferredTypeFormTest.save(activity);
            JSONObject reopened = PrEPOtherServicesActionHelper.withSavedReferral(staged, previous, Set.of(REFERRALS));
            List<Obs> replacement = convert(reopened).getObs();
            assertTrue(PrEPOtherServicesActionHelper.hiddenReferralAnswers(reopened, previous, replacement).isEmpty());
        }
    }

    private static String caption(String language) {
        return "en".equals(language) ? "PrEP services" : "Huduma za PrEP";
    }

    private static void assertNoPepOption(JSONObject form) throws Exception {
        var options = field(form, REFERRALS).getJSONArray("options");
        for (int index = 0; index < options.length(); index++) {
            var option = options.getJSONObject(index);
            assertFalse("pep".equals(option.getString("key")));
            assertFalse("pep".equals(option.getString("openmrs_entity_id")));
        }
    }

    private static Event convert(JSONObject form) {
        // The same KVP form-to-event converter called by BaseKvpVisitInteractor.prepareVisitEvent.
        return KvpJsonFormUtils.processVisitJsonForm(mock(AllSharedPreferences.class), "synthetic-client",
                Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT, Map.of("prep_other_services", form.toString()),
                Constants.TABLES.PrEP_FOLLOWUP);
    }

    private static Visit prepareReplacement(Visit selected, JSONObject prepared, JSONObject returned,
                                            boolean historyEdit) throws Exception {
        var slot = KvpLibrary.class.getDeclaredField("instance");
        slot.setAccessible(true);
        Object original = slot.get(null);
        try {
            var library = mock(KvpLibrary.class);
            slot.set(null, library);
            var dbContext = mock(org.smartregister.Context.class);
            when(dbContext.allSharedPreferences()).thenReturn(mock(AllSharedPreferences.class));
            when(library.context()).thenReturn(dbContext);
            when(library.visitRepository()).thenReturn(mock(VisitRepository.class));
            var details = mock(VisitDetailsRepository.class);
            when(library.visitDetailsRepository()).thenReturn(details);
            when(details.getPrEPVisitDetails(selected.getVisitId())).thenReturn(selected.getVisitDetails()
                    .values().stream().flatMap(List::stream).collect(java.util.stream.Collectors.toList()));

            Date now = new Date();
            TimeZone zone = TimeZone.getDefault();
            var interactor = new PrEPVisitInteractor(PrEPVisitInteractor.deviceDay(now, zone), historyEdit,
                    selected.getVisitId(), selected.getFormSubmissionId());
            var member = mock(MemberObject.class);
            when(member.getBaseEntityId()).thenReturn(selected.getBaseEntityId());
            var memberField = BaseKvpVisitInteractor.class.getDeclaredField("memberObject");
            memberField.setAccessible(true);
            memberField.set(interactor, member);
            var context = BaseKvpVisitInteractor.class.getDeclaredField("context");
            context.setAccessible(true);
            context.set(interactor, RuntimeEnvironment.getApplication());

            Class<?> cardType = Class.forName(PrEPVisitInteractor.class.getName() + "$CardSave");
            var cardConstructor = cardType.getDeclaredConstructor(String.class, String.class,
                    boolean.class, boolean.class);
            cardConstructor.setAccessible(true);
            Object card = cardConstructor.newInstance(prepared.toString(), returned.toString(), false, false);
            var build = PrEPVisitInteractor.class.getDeclaredMethod("prepareReplacement",
                    Visit.class, Map.class, Map.class, PrEPVisitWrite.class, Date.class, TimeZone.class,
                    boolean.class, boolean.class);
            build.setAccessible(true);
            return (Visit) build.invoke(interactor, selected, selected.getVisitDetails(), Map.of("prep_other_services", card),
                    historyEdit ? PrEPVisitWrite.SUBMIT : PrEPVisitWrite.SAVE_DRAFT, now, zone, false, false);
        } finally {
            slot.set(null, original);
        }
    }

    private static Obs requireReferral(Event event) {
        return event.getObs().stream().filter(obs -> REFERRALS.equals(obs.getFormSubmissionField()))
                .findFirst().orElseThrow();
    }
}
