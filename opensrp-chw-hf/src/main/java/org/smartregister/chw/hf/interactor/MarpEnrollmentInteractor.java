package org.smartregister.chw.hf.interactor;

import static org.smartregister.chw.kvp.util.Constants.ENCOUNTER_TYPE;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_REGISTRATION;
import static org.smartregister.chw.kvp.util.Constants.JSON_FORM_KEY.UIC_ID;

import org.json.JSONObject;
import org.smartregister.chw.hf.utils.MarpEnrollmentDate;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.contract.KvpRegisterContract;
import org.smartregister.chw.kvp.util.AppExecutors;
import org.smartregister.chw.kvp.util.KvpJsonFormUtils;
import org.smartregister.chw.kvp.util.KvpUtil;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;
import org.smartregister.repository.AllSharedPreferences;

import java.util.ArrayList;

import timber.log.Timber;

public final class MarpEnrollmentInteractor implements KvpRegisterContract.Interactor {
    private final AppExecutors executors = new AppExecutors();

    @Override
    public void saveRegistration(String form, KvpRegisterContract.InteractorCallBack callback) {
        executors.diskIO().execute(() -> {
            try {
                saveFormEvent(form);
            } catch (Exception e) {
                Timber.e("Unable to save MARP enrollment (%s)", e.getClass().getSimpleName());
            }
            executors.mainThread().execute(callback::onRegistrationSaved);
        });
    }

    private void saveFormEvent(String form) throws Exception {
        if (!KVP_REGISTRATION.equals(new JSONObject(form).optString(ENCOUNTER_TYPE))) {
            KvpUtil.saveFormEvent(form);
            return;
        }
        if (!KvpUtil.isClientToBeRegistered(form)) {
            return;
        }
        AllSharedPreferences preferences = KvpLibrary.getInstance().context().allSharedPreferences();
        Event event = KvpJsonFormUtils.processJsonForm(preferences, form);
        if (event == null) {
            return;
        }
        // Capture the clinic day while the original Date still carries the actual save instant.
        event.addDetails(MarpEnrollmentDate.REGISTRATION_CLINIC_DAY,
                MarpEnrollmentDate.fromClinicTimestamp(event.getEventDate().getTime()));
        event.addObs(new Obs().withFormSubmissionField(UIC_ID)
                .withValue(KvpUtil.generateUICID(event.getBaseEntityId(), form))
                .withFieldCode(UIC_ID).withFieldType("formsubmissionField").withFieldDataType("text")
                .withParentCode("").withHumanReadableValues(new ArrayList<>()));
        KvpUtil.processEvent(preferences, event);
    }
}
