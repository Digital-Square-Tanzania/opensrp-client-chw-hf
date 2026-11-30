package org.smartregister.chw.hf.interactor;

import org.junit.Test;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.smartregister.chw.hf.interactor.KvpOtherServiceInteractor.serviceAnswers;

public class KvpOtherServiceHistoryAnswersTest {
    @Test
    public void nativeSaveTimestampsDoNotChangeTheServiceAnswers() {
        Event opened = serviceEvent("sti", "Synthetic detail", "Historical COVID", "Historical referral");
        Event saved = serviceEvent("sti", "Synthetic detail", "Historical COVID", "Historical referral");
        saved.addObs(observation("start", "2026-12-01 14:37:00"));
        saved.addObs(observation("end", "2026-12-01 14:37:04"));
        opened.addObs(observation("kvp_visit_date", "30-11-2026"));
        saved.addObs(observation("kvp_visit_date", "01-12-2026"));

        assertEquals(serviceAnswers(opened), serviceAnswers(saved));
    }

    @Test
    public void detectsCodedTypedAndSupportedLegacyChanges() {
        Event original = serviceEvent("sti", "Synthetic detail", "Historical COVID", "Historical referral");

        assertNotEquals(serviceAnswers(original),
                serviceAnswers(serviceEvent("fp", "Synthetic detail", "Historical COVID", "Historical referral")));
        assertNotEquals(serviceAnswers(original),
                serviceAnswers(serviceEvent("sti", "Edited detail", "Historical COVID", "Historical referral")));
        assertNotEquals(serviceAnswers(original),
                serviceAnswers(serviceEvent("sti", "Synthetic detail", "Edited COVID", "Historical referral")));
        assertNotEquals(serviceAnswers(original),
                serviceAnswers(serviceEvent("sti", "Synthetic detail", "Historical COVID", "Edited referral")));
    }

    private static Event serviceEvent(String referral, String detail, String covid, String legacyReferral) {
        Event event = new Event();
        event.addObs(observation("other_services_provided", "other", "covid_vaccine"));
        event.addObs(observation("other_services_referrals_provided", referral, "vaccine_type"));
        event.addObs(observation("others_services_provided", detail));
        event.addObs(observation("covid_vaccine", covid));
        event.addObs(observation("vaccine", legacyReferral));
        return event;
    }

    private static Obs observation(String key, String... values) {
        return new Obs().withFormSubmissionField(key).withValues(new ArrayList<Object>(List.of(values)));
    }
}
