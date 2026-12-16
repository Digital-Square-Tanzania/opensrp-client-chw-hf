package org.smartregister.chw.hf.dao;

import static org.smartregister.chw.kvp.util.Constants.TABLES.PREP_HEPATITIS_AND_CRCL_TEST_RESULTS;

import android.database.Cursor;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTime;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.DBConstants;
import org.smartregister.chw.kvp.util.PrEPMarpHepatitis;
import org.smartregister.chw.kvp.util.TimeUtils;
import org.smartregister.clientandeventmodel.Event;
import org.smartregister.clientandeventmodel.Obs;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

public final class PrepTestResults {
    public static final String EVENT_TYPE = "Prep Test Results";
    public static final String HBV = "hep_b";
    public static final String HCV = "hep_c";
    public static final String CRCL = "crcl";

    private PrepTestResults() {
    }

    public static boolean hasHepatitis(String clientId) {
        return hasResultType("test_type IN (?, ?) AND coalesce(is_closed, 0) = 0", new String[]{clientId, HBV, HCV})
                || !linkedMarpSources(clientId).isEmpty();
    }

    public static boolean hasCreatinine(String clientId) {
        return hasResultType("test_type = ?", new String[]{clientId, CRCL});
    }

    private static boolean hasResultType(String typePredicate, String[] args) {
        if (StringUtils.isBlank(args[0])) {
            return false;
        }
        try (Cursor cursor = database().rawQuery("SELECT 1 FROM " + PREP_HEPATITIS_AND_CRCL_TEST_RESULTS
                + " WHERE entity_id = ? AND " + typePredicate + " LIMIT 1", args)) {
            return cursor.moveToFirst();
        }
    }

    public static Row find(String clientId, String rowId, String type) {
        return find(database(), clientId, rowId, type);
    }

    public static PrepPendingCreatinine.RecordedWait readRecordedCreatinineWait(Row selected) {
        return PrepPendingCreatinine.read(database(), selected);
    }

    public static Row renderedCreatinine(String client, String row, String revision, String date, String result) {
        return new Row(client, row, CRCL, revision, date, result);
    }

    public static Map<String, PrEPMarpHepatitis.Source> linkedMarpSources(String clientId) {
        return PrEPMarpHepatitis.linkedSources(database(), clientId);
    }

    public static boolean hasSavedMarpLink(String clientId, String rowId) {
        return PrEPMarpHepatitis.hasSavedLink(database(), clientId, rowId);
    }

    public static Row findLinkedMarp(String clientId, String rowId, String type) {
        PrEPMarpHepatitis.Source source = linkedMarpSources(clientId).get(rowId);
        return source != null && source.type.equals(type) ? linkedRow(clientId, source) : null;
    }

    public static Row linkedRow(String clientId, PrEPMarpHepatitis.Source source) {
        return new Row(clientId, source.rowId, source.type, source.revision, source.date, source.result, source.link());
    }

    public static Row find(SQLiteDatabase db, String clientId, String rowId, String type) {
        if (StringUtils.isBlank(clientId) || StringUtils.isBlank(rowId) || formName(type) == null) {
            return null;
        }
        try (Cursor cursor = db.rawQuery("SELECT form_submission_id, test_date, test_results FROM "
                + PREP_HEPATITIS_AND_CRCL_TEST_RESULTS
                + " WHERE entity_id = ? AND base_entity_id = ? AND test_type = ? LIMIT 2",
                new String[]{clientId, rowId, type})) {
            if (!cursor.moveToFirst()) {
                return null;
            }
            Row selected = new Row(clientId, rowId, type, cursor.getString(0), cursor.getString(1),
                    cursor.getString(2));
            return selected.isCreatinine() && cursor.moveToNext() ? null : selected;
        }
    }

    private static SQLiteDatabase database() {
        return KvpLibrary.getInstance().visitRepository().getReadableDatabase();
    }

    public static String formName(String type) {
        if (HBV.equals(type)) {
            return Constants.FORMS.PREP_HBV_RESULTS;
        }
        if (HCV.equals(type)) {
            return Constants.FORMS.PREP_HCV_RESULTS;
        }
        if (CRCL.equals(type)) {
            return Constants.FORMS.PREP_CRCL_RESULTS;
        }
        return null;
    }

    public static String answerKey(String type) {
        if (HBV.equals(type)) {
            return "hbv_results";
        }
        if (HCV.equals(type)) {
            return "hcv_results";
        }
        return "crcl_results";
    }

    public static boolean isCreatinineCategory(String answer) {
        return "greater_than_60".equals(answer) || "less_than_60".equals(answer);
    }

    public static final class Row {
        public final String clientId;
        public final String rowId;
        public final String type;
        public final String submissionId;
        public final String date;
        public final String result;
        public final String marpLink;

        Row(String clientId, String rowId, String type, String submissionId, String date, String result) {
            this(clientId, rowId, type, submissionId, date, result, null);
        }

        private Row(String clientId, String rowId, String type, String submissionId, String date, String result,
                    String marpLink) {
            this.clientId = clientId;
            this.rowId = rowId;
            this.type = type;
            this.submissionId = submissionId;
            this.date = date;
            this.result = result;
            this.marpLink = marpLink;
        }

        public String eventType() {
            return marpLink == null ? EVENT_TYPE : PrEPMarpHepatitis.RESULT_EVENT;
        }

        public String resultTable() {
            return marpLink == null ? PREP_HEPATITIS_AND_CRCL_TEST_RESULTS : Constants.TABLES.KVP_HEPATITIS_TEST_RESULTS;
        }

        public String answerKey() {
            return marpLink == null ? PrepTestResults.answerKey(type) : type + "_result";
        }

        public boolean canRecordLinkedMarpResult() {
            return StringUtils.isBlank(result) || TimeUtils.getElapsedDays(DateTime.parse(date).toDate()) < 30;
        }

        public boolean isCreatinine() {
            return CRCL.equals(type);
        }

        public boolean matchesCreatinineSelection(String revision, String selectedDate, String selectedResult) {
            return isCreatinine() && StringUtils.isNotBlank(submissionId) && submissionId.equals(revision)
                    && Objects.equals(date, selectedDate) && Objects.equals(result, selectedResult);
        }

        /** The legacy editor can correct an existing category. Completion requires the pending writer. */
        public boolean canEditCreatinineCategory() {
            return isCreatinine() && marpLink == null && accepts(result);
        }

        public boolean matchesLegacyCreatinineEdit(String operationId, String selectedDate, String answer) {
            return canEditCreatinineCategory() && accepts(answer) && Objects.equals(date, selectedDate)
                    && StringUtils.isNotBlank(submissionId) && resultSubmissionId().equals(operationId);
        }

        public boolean accepts(String answer) {
            if (isCreatinine()) {
                return isCreatinineCategory(answer);
            }
            return "negative".equals(answer) || "positive".equals(answer);
        }

        public Event linkResult(Event event, String answer) {
            if ((isCreatinine() && !canEditCreatinineCategory()) || !accepts(answer)
                    || event == null || !eventType().equals(event.getEventType())) {
                throw new IllegalArgumentException("Invalid PrEP test result");
            }
            if (marpLink != null) {
                event.addDetails(PrEPMarpHepatitis.key(type), marpLink);
            }
            event.setBaseEntityId(clientId);
            event.setFormSubmissionId(resultSubmissionId());
            addObservation(event, DBConstants.KEY.VISIT_ID, rowId);
            addObservation(event, DBConstants.KEY.HEPATITIS_TEST_TYPE, type);
            if (StringUtils.isNotBlank(date)) {
                addObservation(event, DBConstants.KEY.TEST_DATE, date);
            }
            // The submitted answer is authoritative, even if the form calculation was stale.
            if (event.getObs() != null) {
                event.getObs().removeIf(obs -> DBConstants.KEY.HEP_TEST_RESULTS.equals(obs.getFieldCode()));
            }
            addObservation(event, DBConstants.KEY.HEP_TEST_RESULTS, answer);
            return event;
        }

        private String resultSubmissionId() {
            // One result submission per selection, including retries before projection completes.
            String scope = marpLink == null ? "prep-test-result:" : "prep-marp-test-result:";
            String key = scope + clientId + ":" + rowId + ":" + type + ":" + submissionId;
            return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
        }

        private void addObservation(Event event, String key, String value) {
            event.addObs(new Obs().withFormSubmissionField(key).withFieldCode(key)
                    .withFieldType("formsubmissionField").withFieldDataType("text")
                    .withParentCode("").withValue(value).withHumanReadableValues(Collections.emptyList()));
        }
    }
}
