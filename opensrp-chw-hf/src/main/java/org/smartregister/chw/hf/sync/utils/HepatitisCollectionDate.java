package org.smartregister.chw.hf.sync.utils;

import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.PrEP_FOLLOWUP_VISIT;

import android.database.Cursor;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.joda.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.DBConstants;
import org.smartregister.chw.kvp.util.PrEPHepatitisSpecimens;
import org.smartregister.chw.kvp.util.PrEPMarpHepatitis;
import org.smartregister.chw.kvp.util.PrEPVisitsUtil;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import timber.log.Timber;

/** Read-only evidence for the hepatitis collection-day label. */
public final class HepatitisCollectionDate {
    private static final DateTimeZone CLINIC_ZONE = DateTimeZone.forID("Africa/Dar_es_Salaam");
    private static final String ISO_DAY = "[0-9]{4}-[0-9]{2}-[0-9]{2}";
    private static final Pattern DATE_ONLY = Pattern.compile(ISO_DAY);
    private static final Pattern EXPLICIT_OFFSET = Pattern.compile(
            ISO_DAY + "T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\\.[0-9]{1,3})?[+-][0-9]{2}:?[0-9]{2}");
    private static final Pattern MILLIS_Z = Pattern.compile(
            "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}\\.[0-9]{3}Z");
    private static final String RECEIPT = "prep_processing_receipt";
    private static final String MARP_REGISTRATION = "Hepatitis Test Results Registration";

    private HepatitisCollectionDate() {
    }

    public static boolean isHepatitis(String type) {
        return PrepTestResults.HBV.equals(type) || PrepTestResults.HCV.equals(type);
    }

    /** Returns the documented specimen day for the MARP list. */
    public static LocalDate documentedDay(String profileClient, Map<String, String> row) {
        return verifiedDay(profileClient, row, false, false);
    }

    /** Returns the proven day for a hepatitis row, or null when the evidence is insufficient. */
    public static LocalDate verifiedDay(String profileClient, Map<String, String> row, boolean prep) {
        return verifiedDay(profileClient, row, prep, true);
    }

    private static LocalDate verifiedDay(String profileClient, Map<String, String> row, boolean prep,
                                         boolean allowVisitDerivedDate) {
        // The register query aliases the client and specimen columns in this order.
        String specimen = row.get(DBConstants.KEY.ENTITY_ID);
        String type = row.get(DBConstants.KEY.HEPATITIS_TEST_TYPE);
        String revision = row.get("form_submission_id");
        String raw = row.get(DBConstants.KEY.TEST_DATE);
        if (StringUtils.isAnyBlank(profileClient, raw)
                || !profileClient.equals(row.get(DBConstants.KEY.BASE_ENTITY_ID)) || !isHepatitis(type)
                || (!allowVisitDerivedDate && PrEPHepatitisSpecimens.isLocalSubmission(revision))) {
            return null;
        }

        try {
            if (DATE_ONLY.matcher(raw).matches()) {
                return LocalDate.parse(raw);
            }
            if (EXPLICIT_OFFSET.matcher(raw).matches()) {
                return DateTime.parse(raw).withZone(DateTimeZone.getDefault()).toLocalDate();
            }
            // A literal-Z timestamp can come from the visit, leaving the specimen day unverified.
            if (!allowVisitDerivedDate) {
                return null;
            }
            if (prep && PrEPHepatitisSpecimens.isLocalSubmission(revision) && raw.endsWith("Z")) {
                // Screening Card Save serializes the local clock fields with a literal Z.
                return DateTime.parse(raw).withZone(DateTimeZone.UTC).toLocalDate();
            }
            if (StringUtils.isAnyBlank(specimen, revision) || !specimen.endsWith("-" + type)
                    || specimen.length() <= type.length() + 1 || !MILLIS_Z.matcher(raw).matches()
                    || PrEPHepatitisSpecimens.isLocalSubmission(revision)) {
                return null;
            }
            SQLiteDatabase db = KvpLibrary.getInstance().visitRepository().getReadableDatabase();
            String visit = specimen.substring(0, specimen.length() - type.length() - 1);
            String encounter = prep ? PrEP_FOLLOWUP_VISIT : KVP_BIO_MEDICAL_SERVICE_VISIT;
            String registrationType = prep ? PrEPVisitsUtil.TEST_RESULTS_EVENT : MARP_REGISTRATION;
            String table = prep ? Constants.TABLES.PREP_HEPATITIS_AND_CRCL_TEST_RESULTS
                    : Constants.TABLES.KVP_HEPATITIS_TEST_RESULTS;
            String result = StringUtils.defaultString(row.get(DBConstants.KEY.HEP_TEST_RESULTS));

            String parentId;
            long epoch;
            JSONObject saved;
            try (Cursor source = db.rawQuery("SELECT form_submission_id, visit_date, visit_json, "
                    + "base_entity_id, visit_type, processed FROM " + VisitRepository.VISIT_TABLE
                    + " WHERE visit_id = ? LIMIT 2", new String[]{visit})) {
                if (!source.moveToFirst() || !profileClient.equals(source.getString(3))
                        || !encounter.equals(source.getString(4)) || source.getInt(5) != 1) {
                    return null;
                }
                parentId = source.getString(0);
                epoch = Long.parseLong(source.getString(1));
                saved = new JSONObject(source.getString(2));
                if (source.moveToNext() || StringUtils.isBlank(parentId) || epoch <= 0) {
                    return null;
                }
            }
            DateTime utc = DateTime.parse(raw).withZone(DateTimeZone.UTC);
            DateTime wall = utc.withZoneRetainFields(CLINIC_ZONE);
            boolean clinicWallTime = wall.getMillis() == epoch;
            boolean utcInstant = utc.getMillis() == epoch;
            if (clinicWallTime == utcInstant) {
                return null;
            }

            JSONObject parent = activeEvent(db, parentId, profileClient, encounter);
            String tested = prep ? (PrepTestResults.HBV.equals(type) ? "tested_hbv" : "tested_hcv") : type + "_testing";
            if (parent == null || !matchesEvent(saved, parentId, profileClient, encounter)
                    || !"yes".equals(observation(saved, tested)) || !"yes".equals(observation(parent, tested))
                    || !corroboratesEpoch(saved, parent, epoch, prep)) {
                return null;
            }

            // The pinned writers derive registrations from the original submitted encounter.
            String registrationId = derivedId(prep ? "prep:" + type + ":" + parentId
                    : "marp:" + type + ":" + visit + ":" + parentId);
            JSONObject registration = activeEvent(db, registrationId, profileClient, registrationType);
            if (!matchesSpecimen(registration, specimen, type, raw)
                    || !hasRegistrationSource(db, registration, parent, saved, prep, profileClient, visit,
                            encounter, parentId, registrationId, registrationType, type)) {
                return null;
            }

            if (registrationId.equals(revision)) {
                if (!result.equals(observation(registration, DBConstants.KEY.HEP_TEST_RESULTS))) {
                    return null;
                }
            } else {
                // Only the verified editor edge attests to the original date for a result revision.
                String key = (prep ? "prep-test-result:" : "prep-marp-test-result:")
                        + profileClient + ":" + specimen + ":" + type + ":" + registrationId;
                if (!derivedId(key).equals(revision) || !("negative".equals(result) || "positive".equals(result))) {
                    return null;
                }
                JSONObject edit = activeEvent(db, revision, profileClient,
                        prep ? PrepTestResults.EVENT_TYPE : PrEPMarpHepatitis.RESULT_EVENT);
                if (!matchesSpecimen(edit, specimen, type, raw)
                        || !result.equals(observation(edit, DBConstants.KEY.HEP_TEST_RESULTS))
                        || (!prep && !detail(edit, PrEPMarpHepatitis.key(type)).equals(specimen + ":" + registrationId))) {
                    return null;
                }
            }
            if (!matchesProjection(db, table, profileClient, specimen, type, revision, raw, result)) {
                return null;
            }
            return clinicWallTime ? wall.toLocalDate() : utc.withZone(CLINIC_ZONE).toLocalDate();
        } catch (JSONException | IllegalArgumentException | IllegalStateException
                 | android.database.SQLException e) {
            Timber.d("No corroborated hepatitis collection date for the displayed row");
            return null;
        }
    }

    private static boolean corroboratesEpoch(JSONObject saved, JSONObject parent, long epoch, boolean prep)
            throws JSONException {
        DateTime retained = DateTime.parse(saved.getString("eventDate")).withZone(DateTimeZone.UTC);
        DateTime queued = DateTime.parse(parent.getString("eventDate")).withZone(DateTimeZone.UTC);
        if (prep) {
            // The PrEP queue writes an explicit UTC event instant from the visit epoch. Older
            // retained snapshots can use the literal-Z wall clock for the same instant.
            return queued.getMillis() == epoch && (retained.getMillis() == epoch
                    || saved.getString("eventDate").endsWith("Z")
                    && retained.withZoneRetainFields(CLINIC_ZONE).getMillis() == epoch);
        }
        // The local MARP snapshot keeps milliseconds. Its separately queued parent passes
        // through Gson before the wall-clock serializer and may retain only whole seconds.
        if (!MILLIS_Z.matcher(saved.getString("eventDate")).matches()
                || retained.withZoneRetainFields(CLINIC_ZONE).getMillis() != epoch
                || !MILLIS_Z.matcher(parent.getString("eventDate")).matches()) {
            return false;
        }
        return queued.getMillis() == retained.getMillis() || queued.getMillisOfSecond() == 0
                && queued.getMillis() == retained.withMillisOfSecond(0).getMillis();
    }

    private static boolean hasRegistrationSource(SQLiteDatabase db, JSONObject registration, JSONObject parent,
            JSONObject saved, boolean prep, String client, String visit, String encounter, String parentId,
            String registrationId, String registrationType, String type) {
        if (!prep) {
            return visit.equals(detail(registration, "marp_parent_visit_id"))
                    && parentId.equals(detail(registration, "marp_parent_submission_id"));
        }
        String link = PrEPMarpHepatitis.key(type);
        if (!detail(saved, link).isEmpty() || !detail(parent, link).isEmpty() || !hasTable(db, RECEIPT)) {
            return false;
        }
        try (Cursor receipt = db.rawQuery("SELECT 1 FROM " + RECEIPT + " item JOIN " + RECEIPT + " primary_item"
                + " ON primary_item.item_id = item.primary_id AND primary_item.primary_id = item.primary_id"
                + " AND primary_item.client_id = item.client_id AND primary_item.visit_id = item.visit_id"
                + " AND primary_item.encounter = item.encounter AND primary_item.event_type = item.encounter"
                + " AND primary_item.position = 0 AND primary_item.succeeded = 1"
                + " WHERE item.item_id = ? AND item.primary_id = ? AND item.client_id = ? AND item.visit_id = ?"
                + " AND item.encounter = ? AND item.event_type = ? AND item.position > 0 AND item.succeeded = 1",
                new String[]{registrationId, parentId, client, visit, encounter, registrationType})) {
            return receipt.moveToFirst() && !receipt.moveToNext();
        }
    }

    private static boolean matchesProjection(SQLiteDatabase db, String table, String client, String specimen,
            String type, String revision, String raw, String result) {
        try (Cursor projection = db.rawQuery("SELECT entity_id, test_type, form_submission_id, test_date,"
                + " test_results, is_closed FROM " + table + " WHERE base_entity_id = ? LIMIT 2",
                new String[]{specimen})) {
            return projection.moveToFirst() && client.equals(projection.getString(0))
                    && type.equals(projection.getString(1)) && revision.equals(projection.getString(2))
                    && raw.equals(projection.getString(3)) && result.equals(StringUtils.defaultString(projection.getString(4)))
                    && !projection.isNull(5) && projection.getInt(5) == 0 && !projection.moveToNext();
        }
    }

    private static boolean matchesSpecimen(JSONObject event, String specimen, String type, String raw) throws JSONException {
        return event != null && specimen.equals(observation(event, DBConstants.KEY.VISIT_ID))
                && type.equals(observation(event, DBConstants.KEY.HEPATITIS_TEST_TYPE))
                && raw.equals(observation(event, DBConstants.KEY.TEST_DATE));
    }

    private static JSONObject activeEvent(SQLiteDatabase db, String revision, String client, String type) throws JSONException {
        JSONObject event;
        try (Cursor row = db.rawQuery("SELECT baseEntityId, eventType, json FROM event"
                + " WHERE formSubmissionId = ? LIMIT 2", new String[]{revision})) {
            if (!row.moveToFirst() || !client.equals(row.getString(0)) || !type.equals(row.getString(1))) {
                return null;
            }
            event = new JSONObject(row.getString(2));
            if (row.moveToNext() || !matchesEvent(event, revision, client, type)) {
                return null;
            }
        }
        try (Cursor deletions = db.rawQuery("SELECT json FROM event WHERE baseEntityId = ? AND eventType = ?"
                + " AND instr(json, ?) > 0", new String[]{client, Constants.EVENT_TYPE.DELETE_EVENT, revision})) {
            while (deletions.moveToNext()) {
                if (revision.equals(detail(new JSONObject(deletions.getString(0)),
                        Constants.JSON_FORM_EXTRA.DELETE_FORM_SUBMISSION_ID))) {
                    return null;
                }
            }
        }
        return event;
    }

    private static boolean matchesEvent(JSONObject event, String revision, String client, String type) {
        return revision.equals(event.opt("formSubmissionId")) && client.equals(event.opt("baseEntityId"))
                && type.equals(event.opt("eventType"));
    }

    private static String detail(JSONObject event, String key) {
        JSONObject details = event.optJSONObject("details");
        return details == null ? "" : details.optString(key);
    }

    private static String observation(JSONObject event, String key) throws JSONException {
        JSONArray observations = event.getJSONArray("obs");
        String value = null;
        for (int i = 0; i < observations.length(); i++) {
            JSONObject obs = observations.getJSONObject(i);
            if (key.equals(obs.opt("fieldCode")) || key.equals(obs.opt("formSubmissionField"))) {
                JSONArray values = obs.getJSONArray("values");
                if (value != null || values.length() != 1 || !(values.opt(0) instanceof String)) {
                    throw new JSONException("Ambiguous hepatitis observation");
                }
                value = values.getString(0);
            }
        }
        return StringUtils.defaultString(value);
    }

    private static boolean hasTable(SQLiteDatabase db, String name) {
        try (Cursor table = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
                new String[]{name})) {
            return table.moveToFirst();
        }
    }

    private static String derivedId(String key) {
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
    }
}
