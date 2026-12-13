package org.smartregister.chw.hf.sync.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT;

import android.app.Application;

import com.google.gson.Gson;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.util.NCUtil;
import org.smartregister.clientandeventmodel.Event;

import java.util.Date;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, manifest = Config.NONE, sdk = 28)
public class MarpOtherServicesHistoryTest {
    private static final String CLIENT = "synthetic-history-client";
    private static final Date SERVICE_INSTANT = new Date(1795903072819L);
    private static final String PREDECESSORS = "kituoniMarpOtherServicesPredecessors";
    private static final String INSTANT = "kituoniMarpOtherServicesServiceInstant";

    @Test
    public void correctionKeepsExactInstantAndBothAuditIdentities() throws Exception {
        Event original = event(CLIENT, "original", SERVICE_INSTANT);
        original.setEventId("original-audit-event");
        Visit selected = NCUtil.eventToVisit(original, "same-visit");
        Event retained = new Gson().fromJson(selected.getJson(), Event.class);
        Event correction = event(CLIENT, "correction", SERVICE_INSTANT);
        Date correctedAt = new Date(SERVICE_INSTANT.getTime() + 86_400_000L);
        correction.setDateCreated(correctedAt);

        MarpOtherServicesHistory.linkCorrection(correction, retained, selected);

        assertEquals(SERVICE_INSTANT, correction.getEventDate());
        assertEquals(correctedAt, correction.getDateCreated());
        assertEquals("correction", correction.getFormSubmissionId());
        assertNull(correction.getEventId());
        assertEquals("original-audit-event", retained.getEventId());
        assertEquals("[\"original\"]", correction.getDetails().get(PREDECESSORS));
        assertEquals(Long.toString(SERVICE_INSTANT.getTime()), correction.getDetails().get(INSTANT));
    }

    @Test
    public void subsequentCorrectionCarriesEveryGenuinePredecessor() throws Exception {
        Event original = event(CLIENT, "original", SERVICE_INSTANT);
        Event firstCorrection = event(CLIENT, "first", SERVICE_INSTANT);
        MarpOtherServicesHistory.linkCorrection(firstCorrection, original, NCUtil.eventToVisit(original, "same-visit"));
        Event secondCorrection = event(CLIENT, "second", SERVICE_INSTANT);

        MarpOtherServicesHistory.linkCorrection(secondCorrection, firstCorrection,
                NCUtil.eventToVisit(firstCorrection, "same-visit"));

        assertEquals("[\"original\",\"first\"]", secondCorrection.getDetails().get(PREDECESSORS));
        assertEquals(SERVICE_INSTANT, secondCorrection.getEventDate());
    }

    @Test
    public void rejectsWrongClientSubmissionOrServiceInstant() throws Exception {
        Event original = event(CLIENT, "original", SERVICE_INSTANT);
        Visit selected = NCUtil.eventToVisit(original, "same-visit");
        Event correction = event(CLIENT, "correction", SERVICE_INSTANT);

        assertThrows(IllegalStateException.class, () -> MarpOtherServicesHistory.linkCorrection(correction,
                event("different-client", "original", SERVICE_INSTANT), selected));
        assertThrows(IllegalStateException.class, () -> MarpOtherServicesHistory.linkCorrection(correction,
                event(CLIENT, "different-submission", SERVICE_INSTANT), selected));
        assertThrows(IllegalStateException.class, () -> MarpOtherServicesHistory.linkCorrection(
                event(CLIENT, "correction", new Date(SERVICE_INSTANT.getTime() + 1)), original, selected));
    }

    private static Event event(String client, String submission, Date instant) {
        Event event = new Event();
        event.setBaseEntityId(client);
        event.setEventType(KVP_OTHER_SERVICE_VISIT);
        event.setFormSubmissionId(submission);
        event.setEventDate(instant);
        return event;
    }
}
