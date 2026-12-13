package org.smartregister.chw.hf.actionhelper.prep.utils;

import static org.junit.Assert.assertEquals;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import com.google.gson.Gson;

import org.joda.time.LocalDate;
import org.junit.Before;
import org.junit.Test;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.domain.VisitDetail;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.util.Collections;
import java.util.List;

public class PrEPInitiationDateTest {
    private static final String FIELD = "prep_initiation_date";
    private final Event event = new Event();
    private final Visit visit = new Visit();
    private final VisitDetail detail = new VisitDetail();

    @Before
    public void setUp() {
        event.setBaseEntityId("synthetic-client");
        event.setEventType(PrEP_FOLLOWUP_VISIT);
        event.setFormSubmissionId("submitted");
        event.addObs(new Obs("concept", "text", "prep_status", "", List.of("initiated"),
                Collections.emptyList(), null, "prep_status"));
        event.addObs(new Obs("concept", "text", FIELD, "", List.of("28-11-2026"),
                Collections.emptyList(), null, FIELD));
        PrEPInitiationDate.record(event, event, new LocalDate(2026, 11, 27));

        visit.setVisitId("visit");
        visit.setBaseEntityId(event.getBaseEntityId());
        visit.setVisitType(event.getEventType());
        visit.setFormSubmissionId(event.getFormSubmissionId());
        detail.setVisitDetailsId("initiation-date-detail");
        detail.setVisitId(visit.getVisitId());
        detail.setVisitKey(FIELD);
        detail.setDetails("2026-11-27");
        detail.setJsonDetails(new Gson().toJson(event.getObs().get(1)));
    }

    @Test
    public void firstSaveReplacesFormDateAndMatchesTheExactDetail() {
        assertEquals("27-11-2026", PrEPInitiationDate.verifiedDay(visit, event, List.of(detail)));
    }

    @Test
    public void absentOrAmbiguousDetailDoesNotVerify() {
        assertEquals("", PrEPInitiationDate.verifiedDay(visit, event, Collections.emptyList()));
        assertEquals("", PrEPInitiationDate.verifiedDay(visit, event, List.of(detail, detail)));
        detail.setDetails("2026-11-28");
        assertEquals("", PrEPInitiationDate.verifiedDay(visit, event, List.of(detail)));
    }

    @Test
    public void wrongSubmissionOrLegacyDateWithoutWriterEvidenceDoesNotVerify() {
        visit.setFormSubmissionId("wrong-submission");
        assertEquals("", PrEPInitiationDate.verifiedDay(visit, event, List.of(detail)));
        visit.setFormSubmissionId(event.getFormSubmissionId());
        event.getDetails().remove(PrEPInitiationDate.PROOF);
        assertEquals("", PrEPInitiationDate.verifiedDay(visit, event, List.of(detail)));
    }
}
