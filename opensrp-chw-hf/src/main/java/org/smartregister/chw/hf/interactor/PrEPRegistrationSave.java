package org.smartregister.chw.hf.interactor;

import static com.vijay.jsonwizard.constants.JsonFormConstants.ENCOUNTER_TYPE;
import static com.vijay.jsonwizard.constants.JsonFormConstants.FIELDS;
import static com.vijay.jsonwizard.constants.JsonFormConstants.MLS.PROPERTIES_FILE_NAME;
import static com.vijay.jsonwizard.constants.JsonFormConstants.STEP1;
import static org.smartregister.chw.hf.utils.JsonFormUtils.getFieldJSONObject;
import static org.smartregister.util.JsonFormUtils.ENTITY_ID;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.vijay.jsonwizard.utils.Utils;

import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.utils.MarpPrepRegistrationReadback;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.util.AppExecutors;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.chw.kvp.util.KvpUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.repository.AllSharedPreferences;

import timber.log.Timber;

public final class PrEPRegistrationSave extends ViewModel {
    public enum Outcome { SAVING, ENROLLED, DECLINED, FAILED }

    private final AppExecutors executors = new AppExecutors();
    private final MutableLiveData<Outcome> outcome = new MutableLiveData<>();

    public LiveData<Outcome> outcome() {
        return outcome;
    }

    public void save(String clientId, String submissionId, String payload) {
        save(clientId, submissionId, payload, null);
    }

    public void save(String clientId, String submissionId, String payload, String linkedDay) {
        Outcome previous = outcome.getValue();
        if (previous != null && previous != Outcome.FAILED) {
            return;
        }
        outcome.setValue(Outcome.SAVING);
        executors.diskIO().execute(() -> {
            Outcome saved = Outcome.FAILED;
            try {
                saved = persist(clientId, submissionId, payload, linkedDay);
            } catch (Exception error) {
                Timber.e("Unable to save PrEP registration (%s)", error.getClass().getSimpleName());
            }
            outcome.postValue(saved);
        });
    }

    private Outcome persist(String clientId, String submissionId, String payload, String linkedDay) throws Exception {
        if (payload == null || submissionId == null || submissionId.isEmpty()) {
            return Outcome.FAILED;
        }
        String consent = consentForClient(new JSONObject(payload), clientId);
        if (consent == null) {
            return Outcome.FAILED;
        }

        KvpLibrary library = KvpLibrary.getInstance();
        AllSharedPreferences preferences = library.context().allSharedPreferences();
        Event event = KvpJsonFormUtils.processJsonForm(preferences, payload);
        if (event == null || !clientId.equals(event.getBaseEntityId())
                || !Constants.EVENT_TYPE.PrEP_REGISTRATION.equals(event.getEventType())) {
            return Outcome.FAILED;
        }
        // PrEP Registration uses the standard event queue and local projection. Retrying the form
        // uses the same submission ID even if the event was queued before projection failed.
        if (linkedDay != null && "yes".equals(consent)) {
            MarpPrEPLink link = MarpPrEPLink.read(library.visitRepository(), clientId);
            if (!link.permits(linkedDay)) return Outcome.FAILED;
            event.addDetails(MarpPrEPLink.DAY, linkedDay);
        }
        event.setFormSubmissionId(submissionId);
        KvpUtil.processEvent(preferences, event);
        if (!MarpPrepRegistrationReadback.hasSavedRegistration(library.visitRepository(), clientId,
                submissionId, consent)) {
            return Outcome.FAILED;
        }
        return "yes".equals(consent) ? Outcome.ENROLLED : Outcome.DECLINED;
    }

    static String consentForClient(JSONObject form, String clientId) throws JSONException {
        if (clientId == null || clientId.trim().isEmpty() || !clientId.equals(form.optString(ENTITY_ID))
                || !Constants.EVENT_TYPE.PrEP_REGISTRATION.equals(form.optString(ENCOUNTER_TYPE))
                || !Constants.FORMS.PrEP_REGISTRATION.equals(form.optString(PROPERTIES_FILE_NAME))) {
            return null;
        }
        String consent = Utils.getValueAfterTranslation(getFieldJSONObject(
                form.getJSONObject(STEP1).getJSONArray(FIELDS), "agreed_to_use_prep"));
        return "yes".equals(consent) || "no".equals(consent) ? consent : null;
    }
}
