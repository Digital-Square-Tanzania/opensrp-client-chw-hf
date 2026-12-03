package org.smartregister.chw.hf.actionhelper.prep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesRequiredFormTest.choose;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesRequiredFormTest.field;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesRequiredFormTest.preparedForm;
import static org.smartregister.chw.hf.actionhelper.prep.PrEPOtherServicesRequiredFormTest.selections;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.RadioButton;
import android.widget.TextView;

import com.google.gson.Gson;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowLooper;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.hf.activity.KvpJsonWizardFormActivity;
import org.smartregister.chw.hf.activity.PrEPVisitActivity;
import org.smartregister.chw.hf.interactor.PrEPVisitInteractor;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.domain.MemberObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.interactor.BaseKvpVisitInteractor;
import org.smartregister.chw.kvp.model.BaseKvpVisitAction;
import org.smartregister.chw.kvp.repository.VisitDetailsRepository;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.repository.VisitRepository.PrEPVisitWrite;
import org.smartregister.chw.kvp.util.AppExecutors;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.chw.kvp.util.PrEPVisitsUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.repository.AllSharedPreferences;

import java.lang.reflect.Field;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.stream.Collectors;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 34)
public class PrEPSelectedHistoryOtherServicesTest {
    private static final String CLIENT = "synthetic-history-client";
    private static final String VISIT = "synthetic-selected-visit";
    private static final String SUBMISSION = "synthetic-selected-submission";
    private static final String ENCOUNTER = Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;
    private static final String FORM = Constants.PrEP_FOLLOWUP_FORMS.OTHER_SERVICES;
    private static final String SERVICES = "services";
    private static final String REFERRALS = "services_and_referral";
    private static final Gson GSON = new Gson();

    private final VisitRepository visits = mock(VisitRepository.class);
    private final VisitDetailsRepository details = mock(VisitDetailsRepository.class);
    private final Locale originalLocale = Locale.getDefault();
    private Field librarySlot;
    private Object originalLibrary;
    private PrEPVisitInteractor interactor;

    @Before
    public void installRepositories() throws Exception {
        librarySlot = KvpLibrary.class.getDeclaredField("instance");
        librarySlot.setAccessible(true);
        originalLibrary = librarySlot.get(null);
        KvpLibrary library = mock(KvpLibrary.class);
        librarySlot.set(null, library);
        when(library.visitRepository()).thenReturn(visits);
        when(library.visitDetailsRepository()).thenReturn(details);
        when(library.getSourceDateFormat()).thenReturn("dd-MM-yyyy");
        when(library.getSaveDateFormat()).thenReturn("yyyy-MM-dd");
        org.smartregister.Context context = mock(org.smartregister.Context.class);
        when(context.allSharedPreferences()).thenReturn(mock(AllSharedPreferences.class));
        when(library.context()).thenReturn(context);
        doCallRealMethod().when(visits).getPrEPVisit(anyString(), anyString(), anyString());
    }

    @After
    public void restoreEnvironment() throws Exception {
        librarySlot.set(null, originalLibrary);
        Locale.setDefault(originalLocale);
    }

    @Test
    public void englishPepOnlyAllowsSaveWithAnExistingServiceAnswer() throws Exception {
        verifyUnrelatedSave("en", List.of("pep"), true);
    }

    @Test
    public void kiswahiliPepOnlyAllowsSaveAfterTheProviderAnswersServices() throws Exception {
        verifyUnrelatedSave("sw", List.of("pep"), false);
    }

    @Test
    public void mixedHistoryPreservesPepAndTheEligibleChoiceInBothLanguages() throws Exception {
        for (String language : List.of("en", "sw")) {
            verifyUnrelatedSave(language, List.of("pep", "legal_service"), true);
        }
    }

    @Test
    public void selectedLegacyHistoryMountsBothListsInTheAppLanguage() throws Exception {
        for (String app : List.of("en", "sw")) {
            for (String device : List.of("en", "sw")) {
                Visit selected = seed(List.of("pep", "legal_service"), true);
                String stored = selected.getJson();
                var history = selectedHistory(app, device, selected, SUBMISSION);
                try (var wizard = openWizard(history.openCard())) {
                    var form = wizard.get();
                    PrEPOtherServicesLocaleFormTest.assertCaptions(form, app, true);
                    assertEquals(Set.of("legal_service"), selections(form.getmJSONObject(), REFERRALS));
                    String notice = app.equals("en") ? "Previously recorded referral: PEP"
                            : "Rufaa iliyorekodiwa awali: PEP";
                    assertTrue(displaysText(form.findViewById(com.vijay.jsonwizard.R.id.container), notice));
                    cancel(history, form);
                }
                assertEquals(stored, selected.getJson());
                assertReadOnly();
            }
        }
    }

    @Test
    public void explicitPrepReplacementStaysSelectedOnAStagedReopen() throws Exception {
        for (String language : List.of("en", "sw")) {
            Visit selected = seed(List.of("pep", "legal_service"), true);
            HistoryHostActivity history = selectedHistory(language, selected, SUBMISSION);
            try (var wizard = openWizard(history.openCard())) {
                var form = wizard.get();
                answerCondomsIfBlank(form);
                choose(form, REFERRALS, "legal_service");
                choose(form, REFERRALS, "prep");
                save(history, form);
            }
            try (var wizard = openWizard(history.openCard())) {
                var form = wizard.get();
                assertEquals(Set.of("prep"), selections(form.getmJSONObject(), REFERRALS));
                assertReferralPicker(form, language, true);
                answerCondomsIfBlank(form);
                save(history, form);
            }
            assertReadOnly();
            Visit replacement = stagedReplacement(selected);
            assertEquals(List.of("prep"), obs(replacement, REFERRALS).getValues());
            assertEquals("prep", replacement.getVisitDetails().get(REFERRALS).get(0).getDetails());
            assertEquals(List.of("pep", "legal_service"), obs(selected, REFERRALS).getValues());
        }
    }

    @Test
    public void historyBlanksStayBlankOnOpenAndCancelWithoutMarpSuggestions() throws Exception {
        for (String language : List.of("en", "sw")) {
            Visit selected = seed(List.of(), false);
            String original = selected.getJson();
            HistoryHostActivity history = selectedHistory(language, selected, SUBMISSION);
            try (var wizard = openWizard(history.openCard())) {
                var form = wizard.get();
                assertEquals(Set.of(), selections(form.getmJSONObject(), SERVICES));
                assertEquals(Set.of(), selections(form.getmJSONObject(), REFERRALS));
                assertTrue(field(form.getmJSONObject(), REFERRALS).has("v_required"));
                answerCondomsIfBlank(form);
                PrEPOtherServicesRequiredFormTest.assertRejected(form, REFERRALS, language.equals("en")
                        ? "Please select at least one answer" : "Tafadhali chagua angalau jibu moja");
                cancel(history, form);
            }
            assertNull(stagedReplacement(selected));
            assertEquals(original, selected.getJson());
            assertFalse(selected.getVisitDetails().containsKey(REFERRALS));
            assertFalse(selected.getVisitDetails().containsKey(SERVICES));
            assertReadOnly();
        }
    }

    @Test
    public void staleSelectionOrMismatchedSavedEventCannotLaunchTheWizard() throws Exception {
        Visit selected = seed(List.of("pep"), true);
        HistoryHostActivity stale = selectedHistory("en", selected, "stale-submission");
        assertUnavailable(stale);
        when(visits.getVisitByVisitId(VISIT)).thenReturn(null);
        assertUnavailable(selectedHistory("en", selected, SUBMISSION));
        when(visits.getVisitByVisitId(VISIT)).thenReturn(selected);
        when(visits.isPrEPVisitDraft(VISIT)).thenReturn(true);
        assertUnavailable(selectedHistory("sw", selected, SUBMISSION));
        when(visits.isPrEPVisitDraft(VISIT)).thenReturn(false);
        selected.setVisitType(Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT);
        assertUnavailable(selectedHistory("sw", selected, SUBMISSION));
        selected.setVisitType(ENCOUNTER);
        Event event = GSON.fromJson(selected.getJson(), Event.class);
        event.setBaseEntityId("different-client");
        selected.setJson(GSON.toJson(event));
        assertUnavailable(selectedHistory("en", selected, SUBMISSION));
        event.setBaseEntityId(CLIENT);
        event.setFormSubmissionId("different-event-submission");
        selected.setJson(GSON.toJson(event));
        assertUnavailable(selectedHistory("sw", selected, SUBMISSION));
        verify(details, never()).getPrEPVisitDetails(anyString());
        assertReadOnly();
    }

    private void verifyUnrelatedSave(String language, List<String> codes, boolean savedServices) throws Exception {
        Visit selected = seed(codes, savedServices);
        String original = selected.getJson();
        var originalDetail = selected.getVisitDetails().get(REFERRALS).get(0);
        HistoryHostActivity history = selectedHistory(language, selected, SUBMISSION);
        try (var wizard = openWizard(history.openCard())) {
            var form = wizard.get();
            assertReferralPicker(form, language, false);
            assertEquals(codes.size() == 1 ? Set.of() : Set.of("legal_service"),
                    selections(form.getmJSONObject(), REFERRALS));
            cancel(history, form);
        }
        assertNull(stagedReplacement(selected));
        assertReadOnly();

        try (var wizard = openWizard(history.openCard())) {
            var form = wizard.get();
            answerCondomsIfBlank(form);
            if (savedServices) {
                assertEquals(Set.of("none"), selections(form.getmJSONObject(), SERVICES));
                choose(form, "prep_iec_communication_channels", "leaflets");
            } else {
                choose(form, SERVICES, "mental_health");
            }
            save(history, form);
            String notice = language.equals("en") ? "Previously recorded referral: PEP"
                    : "Rufaa iliyorekodiwa awali: PEP";
            assertTrue(notice, displaysText(form.findViewById(com.vijay.jsonwizard.R.id.container), notice));
        }
        assertReadOnly();
        Visit replacement = stagedReplacement(selected);
        assertNotNull(replacement);
        assertEquals(VISIT, replacement.getVisitId());
        assertEquals(codes, obs(replacement, REFERRALS).getValues());
        assertEquals(obs(selected, REFERRALS).getHumanReadableValues(),
                obs(replacement, REFERRALS).getHumanReadableValues());
        var retained = replacement.getVisitDetails().get(REFERRALS).get(0);
        assertEquals(originalDetail.getVisitDetailsId(), retained.getVisitDetailsId());
        assertEquals(originalDetail.getJsonDetails(), retained.getJsonDetails());
        assertEquals(original, selected.getJson());
    }

    private Visit seed(List<String> codes, boolean savedServices) throws Exception {
        Event event = new Event();
        event.setBaseEntityId(CLIENT);
        event.setEventType(ENCOUNTER);
        event.setFormSubmissionId(SUBMISSION);
        event.setEventDate(new Date(1795593600000L));
        PrEPVisitsUtil.markCondomCompletionRule(event);
        event.addObs(answer("condoms_given", List.of("no"), List.of("No")));
        if (savedServices) {
            event.addObs(answer(SERVICES, List.of("none"), List.of("None")));
        }
        if (!codes.isEmpty()) {
            event.addObs(answer(REFERRALS, codes, codes.size() > 1
                    ? List.of("PEP", "Legal support services") : List.of("PEP")));
        }
        Visit selected = NCUtil.eventToVisit(event, VISIT);
        selected.setProcessed(true);
        when(visits.getVisitByVisitId(VISIT)).thenReturn(selected);
        when(details.getPrEPVisitDetails(VISIT)).thenReturn(selected.getVisitDetails().values()
                .stream().flatMap(List::stream).collect(Collectors.toList()));
        return selected;
    }

    private HistoryHostActivity selectedHistory(String language, Visit selected, String submission) throws Exception {
        return selectedHistory(language, language.equals("en") ? "sw" : "en", selected, submission);
    }

    private HistoryHostActivity selectedHistory(String language, String device, Visit selected, String submission)
            throws Exception {
        var context = RuntimeEnvironment.getApplication();
        JSONObject form = preparedForm(language, device);
        var action = new BaseKvpVisitAction.Builder(context, "Other Services")
                .withOptional(true).withFormName(FORM).withJsonPayload(form.toString())
                .withDetails(selected.getVisitDetails()).withHelper(new PrEPOtherServicesActionHelper(true)).build();

        Activity launcher = Robolectric.buildActivity(Activity.class).get();
        PrEPVisitActivity.editHistoryVisit(launcher, CLIENT, VISIT, submission);
        Intent selection = Shadow.<ShadowActivity>extract(launcher).getNextStartedActivityForResult().intent;
        interactor = new PrEPVisitInteractor(PrEPVisitInteractor.deviceDay(new Date(), TimeZone.getDefault()),
                true, VISIT, submission);
        var member = mock(MemberObject.class);
        when(member.getBaseEntityId()).thenReturn(CLIENT);
        inject(BaseKvpVisitInteractor.class, interactor, "memberObject", member);
        inject(BaseKvpVisitInteractor.class, interactor, "context", context);
        inject(BaseKvpVisitInteractor.class, interactor, "appExecutors",
                new AppExecutors(Runnable::run, Runnable::run, Runnable::run));

        var history = Robolectric.buildActivity(HistoryHostActivity.class, selection).get();
        inject(PrEPVisitActivity.class, history, "visitInteractor", interactor);
        history.attachAction(action);
        return history;
    }

    private static void inject(Class<?> owner, Object target, String name, Object value) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static ActivityController<KvpJsonWizardFormActivity> openWizard(Intent intent) {
        assertNotNull(intent);
        var controller = Robolectric.buildActivity(KvpJsonWizardFormActivity.class, intent);
        controller.get().setTheme(R.style.HFTheme_NoActionBar);
        controller.setup();
        idle();
        return controller;
    }

    private static void assertReferralPicker(KvpJsonWizardFormActivity form, String language, boolean checked)
            throws Exception {
        var prep = PrEPPreferredTypeFormTest.widget(form, CheckBox.class, REFERRALS, "prep");
        assertEquals(language.equals("en") ? "PrEP services" : "Huduma za PrEP", prep.getText().toString());
        assertEquals(checked, prep.isChecked());
        var options = field(form.getmJSONObject(), REFERRALS).getJSONArray("options");
        for (int i = 0; i < options.length(); i++) {
            assertFalse("pep".equals(options.getJSONObject(i).getString("key")));
        }
    }

    private static void answerCondomsIfBlank(KvpJsonWizardFormActivity form) {
        if (!PrEPPreferredTypeFormTest.widget(form, RadioButton.class, "condoms_given", "no").isChecked()) {
            PrEPPreferredTypeFormTest.select(form, "condoms_given", "no");
        }
    }

    private static boolean displaysText(View view, String text) {
        if (view instanceof TextView && ((TextView) view).getText().toString().contains(text)) {
            return view.isShown();
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (displaysText(group.getChildAt(i), text)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void save(HistoryHostActivity history, KvpJsonWizardFormActivity form) throws Exception {
        PrEPPreferredTypeFormTest.save(form);
        var result = Shadow.<ShadowActivity>extract(form);
        history.returnFromWizard(result.getResultCode(), result.getResultIntent());
    }

    private static void cancel(HistoryHostActivity history, KvpJsonWizardFormActivity activity) {
        activity.onBackPressed();
        idle();
        var result = Shadow.<ShadowActivity>extract(activity);
        assertEquals(Activity.RESULT_CANCELED, result.getResultCode());
        assertNull(result.getResultIntent());
        history.returnFromWizard(result.getResultCode(), result.getResultIntent());
    }

    private static void assertUnavailable(HistoryHostActivity history) {
        assertNull(history.openCard());
        assertEquals(1, history.launchErrors);
    }

    private static void idle() {
        Shadow.<ShadowLooper>extract(Looper.getMainLooper()).idle();
    }

    private void assertReadOnly() {
        verify(visits, never()).getWritableDatabase();
        verify(visits, never()).getVisits(anyString(), anyString());
    }

    private Visit stagedReplacement(Visit selected) throws Exception {
        Field changes = PrEPVisitInteractor.class.getDeclaredField("historyChanges");
        changes.setAccessible(true);
        Map<?, ?> staged = (Map<?, ?>) changes.get(interactor);
        if (staged.isEmpty()) {
            return null;
        }
        var build = PrEPVisitInteractor.class.getDeclaredMethod("prepareReplacement", Visit.class,
                Map.class, PrEPVisitWrite.class, Date.class, TimeZone.class, boolean.class);
        build.setAccessible(true);
        // Ordinary History Submit has no direct HIV stop confirmation.
        return (Visit) build.invoke(interactor, selected, staged, PrEPVisitWrite.SUBMIT, new Date(),
                TimeZone.getDefault(), false);
    }

    private static Obs answer(String key, List<String> values, List<String> captions) {
        return new Obs("concept", "text", key, "", List.copyOf(values), List.copyOf(captions), null, key);
    }

    private static Obs obs(Visit visit, String key) {
        return GSON.fromJson(visit.getJson(), Event.class).getObs().stream()
                .filter(obs -> key.equals(obs.getFormSubmissionField())).findFirst().orElseThrow();
    }

    public static class HistoryHostActivity extends PrEPVisitActivity {
        private BaseKvpVisitAction action;
        private int launchErrors;

        void attachAction(BaseKvpVisitAction card) {
            action = card;
            actionList.put(card.getTitle(), card);
        }

        Intent openCard() {
            startForm(action);
            idle();
            ShadowActivity.IntentForResult request = Shadow.<ShadowActivity>extract(this)
                    .getNextStartedActivityForResult();
            if (request == null) {
                return null;
            }
            assertEquals(Constants.REQUEST_CODE_GET_JSON, request.requestCode);
            return request.intent;
        }

        void returnFromWizard(int result, Intent data) {
            onActivityResult(Constants.REQUEST_CODE_GET_JSON, result, data);
        }

        @Override public void redrawVisitUI() { }
        @Override public void displayProgressBar(boolean state) { }
        @Override public void displayToast(String message) { launchErrors++; }
    }
}
