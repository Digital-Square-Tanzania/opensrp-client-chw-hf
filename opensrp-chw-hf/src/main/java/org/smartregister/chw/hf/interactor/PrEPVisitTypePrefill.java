package org.smartregister.chw.hf.interactor;

import static org.smartregister.chw.hf.utils.MarpEnrollmentDate.observation;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
import static org.smartregister.client.utils.constants.JsonFormConstants.FIELDS;
import static org.smartregister.util.JsonFormUtils.STEP1;
import static org.smartregister.util.JsonFormUtils.VALUE;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPCarriedAnswers;
import org.smartregister.chw.hf.utils.MarpPregnancyStatus;
import org.smartregister.chw.hf.utils.MarpPrepRegistrationReadback;
import org.smartregister.chw.hf.utils.MarpVisitStatus;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.clientandeventmodel.Event;

import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class PrEPVisitTypePrefill {
    private PrEPVisitTypePrefill() {
    }

    static final String INITIATION_PREGNANCY = "prep_visit_type_pregnancy";
    private static final String INITIATION_FIELD = "pregnancy_breast_feeding_status";

    static void apply(JSONObject form, Map<String, List<VisitDetail>> details, Event savedPrEP,
                      String clientId, Calendar day, VisitRepository repository) throws JSONException {
        JSONObject step = form.getJSONObject(STEP1);
        JSONArray fields = step.getJSONArray(FIELDS);
        JSONObject place = unanswered(fields, "place", details, savedPrEP);
        boolean filledPlace = false;
        if (place != null && day != null) {
            Event biomedical = savedBiomedical(
                    repository.getVisits(clientId, KVP_BIO_MEDICAL_SERVICE_VISIT), clientId, day);
            String site = observation(biomedical, "testing_site");
            if ("community".equals(site) || "facility".equals(site)) {
                place.put(VALUE, "community".equals(site) ? "community_outreach" : "facility");
                filledPlace = true;
            }
        }

        boolean filledPregnancy = false;
        if (getFieldJSONObject(fields, MarpPregnancyStatus.FIELD) != null) {
            Visit source = PrEPOtherServicesCodedReferralPrefill.latestCompletedBiomedical(
                    type -> repository.getVisits(clientId, type), clientId, day);
            Event biomedical = MarpPepVisitInteractor.readEvent(source);
            String status = PrEPCarriedAnswers.answer(biomedical, MarpPregnancyStatus.FIELD);
            Event origin = biomedical;
            if (!MarpPregnancyStatus.isAnswer(status) && repository.getReadableDatabase() != null) {
                origin = MarpPrepRegistrationReadback.prepRegistration(repository.getReadableDatabase(), clientId);
                status = registrationPregnancy(origin);
            }
            if (MarpPregnancyStatus.isAnswer(status)) {
                filledPregnancy = PrEPCarriedAnswers.offer(form, fields, savedPrEP, details,
                        origin.getFormSubmissionId(), new String[]{MarpPregnancyStatus.FIELD},
                        new String[]{status}, false);
            }
        }
        if (filledPlace || filledPregnancy) {
            JSONArray withPrompt = new JSONArray().put(new JSONObject()
                    .put("key", "marp_prefill_prompt")
                    .put("type", "toaster_notes")
                    .put("toaster_type", "warning")
                    .put("text", "{{marp_prefill_prompt}}"));
            for (int i = 0; i < fields.length(); i++) {
                withPrompt.put(fields.getJSONObject(i));
            }
            step.put(FIELDS, withPrompt);
        }
    }

    static String registrationPregnancy(Event registration) {
        String pregnant = PrEPCarriedAnswers.answer(registration, "is_the_client_pregnant");
        String breastfeeding = PrEPCarriedAnswers.answer(registration, "is_the_client_breast_feeding");
        if ("yes".equals(pregnant)) {
            return MarpPregnancyStatus.PREGNANT;
        }
        if ("no".equals(pregnant) && "yes".equals(breastfeeding)) {
            return MarpPregnancyStatus.BREASTFEEDING;
        }
        return "no".equals(pregnant) && "no".equals(breastfeeding) ? MarpPregnancyStatus.NEITHER : "";
    }

    static void prepareInitiation(JSONObject form, Event exactVisit) throws JSONException {
        String status = PrEPCarriedAnswers.answer(exactVisit, MarpPregnancyStatus.FIELD);
        if (!MarpPregnancyStatus.isAnswer(status)) {
            return;
        }
        // Visit Type is the stable read for #368. Keep the present Initiation field until that change.
        form.getJSONObject("global").put(INITIATION_PREGNANCY, status);
        JSONObject field = getFieldJSONObject(form.getJSONObject(STEP1).getJSONArray(FIELDS), INITIATION_FIELD);
        if (field != null && StringUtils.isBlank(field.optString(VALUE))) {
            String code = MarpPregnancyStatus.PREGNANT.equals(status) ? "pregnant"
                    : MarpPregnancyStatus.BREASTFEEDING.equals(status) ? "breast_feeding" : "none";
            field.put(VALUE, code);
        }
    }

    private static JSONObject unanswered(JSONArray fields, String key, Map<String, List<VisitDetail>> details,
                                        Event savedPrEP) {
        if ((details != null && details.containsKey(key))
                || (savedPrEP != null && savedPrEP.getObs() != null && savedPrEP.getObs().stream().anyMatch(
                        obs -> obs != null && (key.equals(obs.getFormSubmissionField()) || key.equals(obs.getFieldCode()))))) {
            return null;
        }
        JSONObject field = getFieldJSONObject(fields, key);
        return field != null && StringUtils.isBlank(field.optString(VALUE)) ? field : null;
    }

    private static Event savedBiomedical(List<Visit> visits, String clientId, Calendar today) {
        Visit selected = null;
        for (Visit visit : visits) {
            // KVP stores the service date as epoch milliseconds, separate from queue and processing times.
            if (clientId.equals(visit.getBaseEntityId()) && KVP_BIO_MEDICAL_SERVICE_VISIT.equals(visit.getVisitType())
                    && !MarpVisitStatus.isDraft(visit) && MarpVisitStatus.isOnDate(visit.getDate(), today)) {
                if (selected != null) {
                    return null; // A retained duplicate leaves the source encounter ambiguous.
                }
                selected = visit;
            }
        }
        Event event = MarpPepVisitInteractor.readEvent(selected);
        if (event == null || !clientId.equals(event.getBaseEntityId())
                || !KVP_BIO_MEDICAL_SERVICE_VISIT.equals(event.getEventType())
                || !Objects.equals(selected.getFormSubmissionId(), event.getFormSubmissionId())) {
            return null;
        }
        return event;
    }
}
