package org.smartregister.chw.hf.interactor;

import static org.smartregister.chw.hf.utils.MarpEnrollmentDate.observation;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
import static org.smartregister.client.utils.constants.JsonFormConstants.FIELDS;
import static org.smartregister.util.JsonFormUtils.VALUE;
import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

import com.google.gson.Gson;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.utils.MarpPregnancyStatus;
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

    static void apply(JSONObject step, Map<String, List<VisitDetail>> details, Visit draft,
                      String clientId, Calendar today, VisitRepository repository) throws JSONException {
        // The event also protects retained answers if an older draft has missing detail rows.
        Event savedPrEP = draft == null ? null : new Gson().fromJson(draft.getJson(), Event.class);
        if (draft != null && savedPrEP == null) {
            return;
        }
        JSONArray fields = step.getJSONArray(FIELDS);
        JSONObject place = unanswered(fields, "place", details, savedPrEP);
        JSONObject pregnancy = unanswered(fields, MarpPregnancyStatus.FIELD, details, savedPrEP);
        if (place == null && pregnancy == null) {
            return;
        }

        Event biomedical = savedBiomedical(
                repository.getVisits(clientId, KVP_BIO_MEDICAL_SERVICE_VISIT), clientId, today);
        String testingSite = observation(biomedical, "testing_site");
        String status = observation(biomedical, MarpPregnancyStatus.FIELD);

        boolean filledPlace = place != null && ("community".equals(testingSite) || "facility".equals(testingSite));
        if (filledPlace) {
            place.put(VALUE, "community".equals(testingSite) ? "community_outreach" : "facility");
        }
        boolean filledPregnancy = pregnancy != null && MarpPregnancyStatus.isAnswer(status);
        if (filledPregnancy) {
            pregnancy.put(VALUE, status);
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
