package org.smartregister.chw.hf.utils;

import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPCarriedAnswers;
import android.database.Cursor;

import com.google.gson.Gson;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.repository.VisitRepository;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.chw.kvp.util.MarpVisitProcessing;
import org.smartregister.clientandeventmodel.Event;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;

import timber.log.Timber;

import static org.smartregister.chw.hf.utils.MarpPrepRegistrationEntry.HIDDEN;
import static org.smartregister.chw.hf.utils.MarpPrepRegistrationEntry.REGISTERED;
import static org.smartregister.chw.kvp.util.Constants.EVENT_TYPE.KVP_BIO_MEDICAL_SERVICE_VISIT;
import static org.smartregister.chw.kvp.util.MarpVisitProcessing.Outcome.LOCAL_SUCCESS;

public final class MarpPrepRegistrationReadback {
    private static final String CONSENT = "agreed_to_use_prep";
    private static final PregnancyAnswers NO_PREGNANCY_ANSWERS = new PregnancyAnswers(null, null);

    private MarpPrepRegistrationReadback() {
    }

    public static MarpPrepRegistrationEntry read(VisitRepository repository, String clientId, int age, Calendar today) {
        try {
            SQLiteDatabase database = repository.getWritableDatabase();
            boolean ownsTransaction = !database.inTransaction();
            // Keep visit snapshots, local outcomes and consent on the same database view.
            if (ownsTransaction) {
                database.beginTransactionNonExclusive();
            }
            try {
                Boolean consent = readConsent(database, clientId);
                if (Boolean.TRUE.equals(consent)) {
                    return REGISTERED;
                }
                if (age < 15) {
                    return HIDDEN;
                }
                JSONObject screening = latestEvent(database, clientId, Constants.EVENT_TYPE.KVP_REGISTRATION);
                if (screening == null) {
                    return HIDDEN;
                }
                String screeningStatus = screeningHivStatus(screening);
                return evaluate(readCards(database, clientId), clientId, age, today, screeningStatus, consent,
                        MarpVisitProcessing::getLocalOutcome);
            } finally {
                if (ownsTransaction) {
                    database.endTransaction();
                }
            }
        } catch (JSONException | RuntimeException exception) {
            Timber.w("Unable to verify local MARP PrEP registration evidence");
            return HIDDEN;
        }
    }

    public static boolean hasPositiveEnrollmentScreening(VisitRepository repository, String clientId) {
        try {
            JSONObject screening = latestEvent(repository.getReadableDatabase(), clientId,
                    Constants.EVENT_TYPE.KVP_REGISTRATION);
            return screening != null && "positive".equals(screeningHivStatus(screening));
        } catch (JSONException | RuntimeException exception) {
            Timber.w("Unable to verify local MARP enrollment Screening HIV status");
            return false;
        }
    }

    public static MarpHts.FollowUp readHtsFollowUp(VisitRepository repository, String clientId, Date before) {
        try {
            SQLiteDatabase database = repository.getWritableDatabase();
            boolean ownsTransaction = !database.inTransaction();
            if (ownsTransaction) {
                database.beginTransactionNonExclusive();
            }
            try {
                List<Visit> visits = new ArrayList<>(repository.getVisits(clientId, KVP_BIO_MEDICAL_SERVICE_VISIT));
                visits.sort(Comparator.comparing(Visit::getDate, Comparator.nullsLast(Comparator.naturalOrder())));
                boolean confirmedPositive = false;
                boolean enrolled = false;
                for (Visit visit : visits) {
                    if (!clientId.equals(visit.getBaseEntityId())
                            || !KVP_BIO_MEDICAL_SERVICE_VISIT.equals(visit.getVisitType())
                            || !Boolean.TRUE.equals(visit.getProcessed())
                            || visit.getDate() == null || !visit.getDate().before(before)) {
                        continue;
                    }
                    try {
                        JSONObject event = biomedicalEvent(visit);
                        String result = biomedicalAnswer(event);
                        boolean positive = MarpHts.isPositiveResult(result);
                        // Later CTC-only visits refer to an already confirmed positive.
                        if ((!positive && (result != null || !confirmedPositive))
                                || MarpVisitProcessing.getLocalOutcome(visit) != LOCAL_SUCCESS) {
                            continue;
                        }
                        confirmedPositive |= positive;
                        String enrollment = recordedAnswer(event, MarpHts.CTC_ENROLLED, true);
                        if ("no".equals(enrollment)) {
                            enrolled = false;
                            continue;
                        }
                        enrolled |= "yes".equals(enrollment)
                                || MarpHts.isCtcEnrolled(recordedAnswer(event, MarpHts.CTC_SERVICES, true));
                        if (enrolled && StringUtils.isNotBlank(recordedAnswer(event, MarpHts.CTC_NUMBER, true))) {
                            return MarpHts.FollowUp.KIT_ONLY;
                        }
                    } catch (JSONException exception) {
                        Timber.w("Skipping unverified MARP Biomedical HIV or CTC evidence");
                    }
                }
                if (confirmedPositive) {
                    return enrolled ? MarpHts.FollowUp.CTC_NUMBER : MarpHts.FollowUp.CTC_ENROLLMENT;
                }
            } finally {
                if (ownsTransaction) {
                    database.endTransaction();
                }
            }
        } catch (RuntimeException exception) {
            Timber.w("Unable to verify prior MARP Biomedical HIV and CTC evidence");
        }
        return MarpHts.FollowUp.STANDARD;
    }

    public static String linkedStatus(VisitRepository repository, String client, Calendar day, Event biomedical)
            throws JSONException {
        JSONObject json = latestEvent(repository.getReadableDatabase(), client, Constants.EVENT_TYPE.KVP_REGISTRATION);
        Event registration = json == null ? null : new Gson().fromJson(json.toString(), Event.class);
        return latestStatus(day, biomedical, registration);
    }

    static String latestStatus(Calendar day, Event biomedical, Event screening) {
        String status = PrEPCarriedAnswers.answer(biomedical, MarpPregnancyStatus.FIELD);
        if (!MarpPregnancyStatus.isAnswer(status)) status = "";
        if (screening == null || screening.getEventDate() == null
                || !MarpVisitStatus.isOnDate(screening.getEventDate(), day)
                || (!status.isEmpty() && revision(screening) <= revision(biomedical))) return status;
        String pregnant = PrEPCarriedAnswers.answer(screening, MarpPregnancyScreening.PREGNANCY_FIELD);
        String nursing = PrEPCarriedAnswers.answer(screening, MarpPregnancyScreening.BREASTFEEDING_FIELD);
        if ("yes".equals(pregnant)) return MarpPregnancyStatus.PREGNANT;
        if ("yes".equals(nursing)) return MarpPregnancyStatus.BREASTFEEDING;
        return "no".equals(pregnant) && "no".equals(nursing) ? MarpPregnancyStatus.NEITHER : status;
    }

    private static long revision(Event event) {
        Date date = event.getDateEdited() != null ? event.getDateEdited() : event.getDateCreated();
        if (date == null) date = event.getEventDate();
        return date == null ? 0 : date.getTime();
    }

    public static PregnancyAnswers fromStatus(String status) {
        if (MarpPregnancyStatus.PREGNANT.equals(status)) return new PregnancyAnswers("yes", null);
        if (MarpPregnancyStatus.BREASTFEEDING.equals(status)) return new PregnancyAnswers("no", "yes");
        if (MarpPregnancyStatus.NEITHER.equals(status)) return new PregnancyAnswers("no", "no");
        return NO_PREGNANCY_ANSWERS;
    }

    public static PregnancyAnswers readPregnancyAnswers(VisitRepository repository, String clientId, Calendar today) {
        try {
            SQLiteDatabase database = repository.getWritableDatabase();
            boolean ownsTransaction = !database.inTransaction();
            if (ownsTransaction) {
                database.beginTransactionNonExclusive();
            }
            try {
                JSONObject screening = latestEvent(database, clientId, Constants.EVENT_TYPE.KVP_REGISTRATION);
                return pregnancyAnswers(readCards(database, clientId), clientId, today, screening,
                        MarpVisitProcessing::getLocalOutcome);
            } finally {
                if (ownsTransaction) {
                    database.endTransaction();
                }
            }
        } catch (JSONException | RuntimeException exception) {
            Timber.w("Unable to verify local MARP pregnancy and breastfeeding answers");
            return NO_PREGNANCY_ANSWERS;
        }
    }

    static PregnancyAnswers pregnancyAnswers(List<Visit> visits, String clientId, Calendar today,
                                              JSONObject screening, Function<Visit, MarpVisitProcessing.Outcome> outcome)
            throws JSONException {
        Map<String, Visit> cards = new HashMap<>();
        for (Visit visit : visits) {
            String type = visit.getVisitType();
            if (clientId.equals(visit.getBaseEntityId()) && MarpVisitProcessing.isServiceType(type)
                    && MarpVisitStatus.isOnDate(visit.getDate(), today) && !MarpVisitStatus.isDraft(visit)
                    && cards.put(type, visit) != null) {
                return NO_PREGNANCY_ANSWERS;
            }
        }
        if (!MarpVisitStatus.hasAllServiceCards(cards.keySet())
                || cards.values().stream().anyMatch(card -> outcome.apply(card) != LOCAL_SUCCESS)) {
            return NO_PREGNANCY_ANSWERS;
        }

        Visit biomedical = cards.get(KVP_BIO_MEDICAL_SERVICE_VISIT);
        String status = answer(biomedicalEvent(biomedical), MarpPregnancyStatus.FIELD, true,
                MarpPregnancyStatus.PREGNANT, MarpPregnancyStatus.BREASTFEEDING, MarpPregnancyStatus.NEITHER);
        String visitPregnancy = null;
        String visitBreastfeeding = null;
        if (MarpPregnancyStatus.PREGNANT.equals(status)) {
            visitPregnancy = "yes";
        } else if (MarpPregnancyStatus.NEITHER.equals(status)) {
            visitPregnancy = "no";
            visitBreastfeeding = "no";
        } else if (MarpPregnancyStatus.BREASTFEEDING.equals(status)) {
            visitBreastfeeding = "yes";
        }

        String screeningPregnancy = null;
        String screeningBreastfeeding = null;
        if (screening != null && clientId.equals(screening.optString("baseEntityId"))
                && Constants.EVENT_TYPE.KVP_REGISTRATION.equals(screening.optString("eventType"))) {
            Event event = new Gson().fromJson(screening.toString(), Event.class);
            if (event.getEventDate() == null) {
                return NO_PREGNANCY_ANSWERS;
            }
            if (MarpVisitStatus.isOnDate(event.getEventDate(), today)) {
                screeningPregnancy = answer(screening, MarpPregnancyScreening.PREGNANCY_FIELD, true, "yes", "no");
                screeningBreastfeeding = answer(screening, MarpPregnancyScreening.BREASTFEEDING_FIELD, true, "yes", "no");
            }
        }
        if (disagrees(screeningPregnancy, visitPregnancy) || disagrees(screeningBreastfeeding, visitBreastfeeding)) {
            return NO_PREGNANCY_ANSWERS;
        }
        String pregnancy = visitPregnancy == null ? screeningPregnancy : visitPregnancy;
        String breastfeeding = visitBreastfeeding == null ? screeningBreastfeeding : visitBreastfeeding;
        return new PregnancyAnswers(pregnancy, "yes".equals(pregnancy) ? null : breastfeeding);
    }

    private static boolean disagrees(String first, String second) {
        return first != null && second != null && !first.equals(second);
    }

    public static final class PregnancyAnswers {
        public final String pregnancy;
        public final String breastfeeding;

        private PregnancyAnswers(String pregnancy, String breastfeeding) {
            this.pregnancy = pregnancy;
            this.breastfeeding = breastfeeding;
        }
    }

    static MarpPrepRegistrationEntry evaluate(List<Visit> visits, String clientId, int age, Calendar today,
                                               String screeningStatus, Boolean consent,
                                               Function<Visit, MarpVisitProcessing.Outcome> outcome) throws JSONException {
        if (Boolean.TRUE.equals(consent)) {
            return REGISTERED;
        }
        Map<Long, Map<String, List<Visit>>> days = new TreeMap<>(Collections.reverseOrder());
        for (Visit visit : visits) {
            if (!clientId.equals(visit.getBaseEntityId()) || !MarpVisitProcessing.isServiceType(visit.getVisitType())
                    || MarpVisitStatus.isDraft(visit)) {
                continue;
            }
            if (visit.getDate() == null || dayOf(visit.getDate(), today) > dayOf(today.getTime(), today)) {
                return HIDDEN;
            }
            days.computeIfAbsent(dayOf(visit.getDate(), today), day -> new HashMap<>())
                    .computeIfAbsent(visit.getVisitType(), type -> new ArrayList<>()).add(visit);
        }

        boolean closedAndProcessed = false;
        String hts = null;
        for (Map<String, List<Visit>> cards : days.values()) {
            List<Visit> biomedicalCards = cards.get(KVP_BIO_MEDICAL_SERVICE_VISIT);
            if (hts == null && biomedicalCards != null) {
                if (!hasLocalSuccess(biomedicalCards, outcome)) {
                    return HIDDEN;
                }
                hts = biomedicalAnswer(biomedicalEvent(biomedicalCards.get(0)));
            }
            if (!closedAndProcessed && MarpVisitStatus.hasAllServiceCards(cards.keySet())) {
                closedAndProcessed = cards.values().stream().allMatch(card -> hasLocalSuccess(card, outcome));
            }
            if (closedAndProcessed && hts != null) {
                break;
            }
        }
        return MarpPrepRegistrationEntry.evaluate(closedAndProcessed, age, hts, screeningStatus, consent);
    }

    private static boolean hasLocalSuccess(List<Visit> cards, Function<Visit, MarpVisitProcessing.Outcome> outcome) {
        return cards.size() == 1 && outcome.apply(cards.get(0)) == LOCAL_SUCCESS;
    }

    private static String biomedicalAnswer(JSONObject event) throws JSONException {
        return answer(event, "hiv_status", "negative", "positive", "known_positive", "inconclusive", "refused_results");
    }

    private static JSONObject biomedicalEvent(Visit visit) throws JSONException {
        JSONObject payload = new JSONObject(visit.getJson());
        if (!matchesEvent(payload, visit.getBaseEntityId(), visit.getVisitType(), visit.getFormSubmissionId())) {
            throw new JSONException("Biomedical payload identity is unverified");
        }
        return payload;
    }

    private static long dayOf(Date date, Calendar calendar) {
        Calendar day = (Calendar) calendar.clone();
        day.setTime(date);
        day.set(Calendar.HOUR_OF_DAY, 0);
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
        return day.getTimeInMillis();
    }

    private static List<Visit> readCards(SQLiteDatabase database, String clientId) {
        List<Visit> visits = new ArrayList<>();
        // A failed read must not appear as an empty result from a newer Biomedical visit.
        try (Cursor rows = database.rawQuery("SELECT visit_id, visit_type, visit_date, form_submission_id, "
                + "processed, visit_json FROM visits WHERE base_entity_id = ? AND visit_type IN (?, ?, ?, ?)",
                new String[]{clientId, KVP_BIO_MEDICAL_SERVICE_VISIT,
                        Constants.EVENT_TYPE.KVP_BEHAVIORAL_SERVICE_VISIT, Constants.EVENT_TYPE.KVP_STRUCTURAL_SERVICE_VISIT,
                        Constants.EVENT_TYPE.KVP_OTHER_SERVICE_VISIT})) {
            while (rows.moveToNext()) {
                Visit visit = new Visit();
                visit.setBaseEntityId(clientId);
                visit.setVisitId(rows.getString(0));
                visit.setVisitType(rows.getString(1));
                visit.setFormSubmissionId(rows.getString(3));
                visit.setProcessed(rows.getInt(4) == 1);
                if (MarpVisitStatus.isDraft(visit)) {
                    continue;
                }
                visit.setDate(new Date(Long.parseLong(rows.getString(2))));
                visit.setJson(rows.getString(5));
                visits.add(visit);
            }
        }
        return visits;
    }

    public static boolean hasSavedRegistration(VisitRepository repository, String clientId, String submissionId,
                                                String consent) throws JSONException {
        SQLiteDatabase database = repository.getReadableDatabase();
        String type = Constants.EVENT_TYPE.PrEP_REGISTRATION;
        // Confirm the newly queued event by submission, not an older registration for this client.
        try (Cursor rows = database.rawQuery("SELECT json FROM event "
                + "WHERE formSubmissionId = ? AND baseEntityId = ? AND eventType = ?",
                new String[]{submissionId, clientId, type})) {
            if (!rows.moveToFirst()) {
                return false;
            }
            JSONObject event = new JSONObject(rows.getString(0));
            if (rows.moveToNext() || !matchesEvent(event, clientId, type, submissionId)
                    || !consent.equals(answer(event, CONSENT, "yes", "no"))) {
                return false;
            }
        }
        // A decline can be recorded without an enrollment projection. The PrEP profile needs the
        // projected register row when consent is Yes.
        if ("no".equals(consent)) {
            return true;
        }
        try (Cursor rows = database.rawQuery("SELECT " + CONSENT + " FROM ec_prep_register WHERE base_entity_id = ?",
                new String[]{clientId})) {
            return rows.moveToFirst() && "yes".equalsIgnoreCase(rows.getString(0)) && !rows.moveToNext();
        }
    }

    private static Boolean readConsent(SQLiteDatabase database, String clientId) throws JSONException {
        String projected = null;
        boolean hasProjection;
        try (Cursor rows = database.rawQuery("SELECT " + CONSENT + " FROM ec_prep_register WHERE base_entity_id = ?",
                new String[]{clientId})) {
            hasProjection = rows.moveToFirst();
            if (hasProjection) {
                projected = rows.getString(0);
                if (rows.moveToNext()) {
                    throw new JSONException("PrEP registration projection is ambiguous");
                }
            }
        }
        if ("yes".equalsIgnoreCase(projected)) {
            return true;
        }
        JSONObject registration = latestEvent(database, clientId, Constants.EVENT_TYPE.PrEP_REGISTRATION);
        if (registration != null) {
            if ("no".equals(answer(registration, CONSENT, "yes", "no"))) {
                return false;
            }
            // Consent Yes can be persisted before the register projection is updated.
            throw new JSONException("PrEP consent has no confirmed register projection");
        }
        if ("no".equalsIgnoreCase(projected)) {
            return false;
        }
        if (hasProjection) {
            throw new JSONException("PrEP consent is unverified");
        }
        return null;
    }

    public static Event prepRegistration(SQLiteDatabase database, String clientId) {
        try {
            JSONObject saved = latestEvent(database, clientId, Constants.EVENT_TYPE.PrEP_REGISTRATION);
            if (saved != null && "yes".equals(answer(saved, CONSENT, "yes", "no"))) {
                return new Gson().fromJson(saved.toString(), Event.class);
            }
        } catch (JSONException | RuntimeException exception) {
            Timber.w("Unable to verify saved PrEP registration answers");
        }
        return null;
    }

    private static JSONObject latestEvent(SQLiteDatabase database, String clientId, String type) throws JSONException {
        try (Cursor rows = database.rawQuery("SELECT json, formSubmissionId, eventDate, dateCreated FROM event "
                + "WHERE baseEntityId = ? AND eventType = ? ORDER BY eventDate DESC, dateCreated DESC LIMIT 2",
                new String[]{clientId, type})) {
            if (!rows.moveToFirst()) {
                return null;
            }
            JSONObject payload = new JSONObject(rows.getString(0));
            String submission = rows.getString(1);
            String eventDate = rows.getString(2);
            String dateCreated = rows.getString(3);
            if (!matchesEvent(payload, clientId, type, submission) || StringUtils.isBlank(eventDate)
                    || (rows.moveToNext() && eventDate.equals(rows.getString(2))
                    && Objects.equals(dateCreated, rows.getString(3)))) {
                throw new JSONException("Local registration event identity or order is unverified");
            }
            return payload;
        }
    }

    private static boolean matchesEvent(JSONObject payload, String clientId, String type, String submission) {
        return StringUtils.isNotBlank(submission) && submission.equals(payload.optString("formSubmissionId"))
                && clientId.equals(payload.optString("baseEntityId")) && type.equals(payload.optString("eventType"));
    }

    private static String screeningHivStatus(JSONObject screening) throws JSONException {
        return answer(screening, "hiv_status_on_screening", "positive", "negative");
    }

    private static String answer(JSONObject event, String field, String... choices) throws JSONException {
        return answer(event, field, false, choices);
    }

    private static String answer(JSONObject event, String field, boolean allowUnanswered, String... choices)
            throws JSONException {
        String recorded = recordedAnswer(event, field, allowUnanswered);
        if (recorded == null) {
            return null;
        }
        for (String choice : choices) {
            if (choice.equalsIgnoreCase(recorded)) {
                return choice;
            }
        }
        throw new JSONException("Local registration answer is unverified");
    }

    private static String recordedAnswer(JSONObject event, String field, boolean allowUnanswered) throws JSONException {
        JSONArray observations = event.getJSONArray("obs");
        String recorded = null;
        for (int index = 0; index < observations.length(); index++) {
            JSONObject observation = observations.getJSONObject(index);
            if (!field.equals(observation.optString("fieldCode"))
                    && !field.equals(observation.optString("formSubmissionField"))) {
                continue;
            }
            JSONArray values = observation.getJSONArray("values");
            if (allowUnanswered && recorded == null && (values.length() == 0
                    || (values.length() == 1 && "".equals(values.opt(0))))) {
                recorded = "";
                continue;
            }
            if (recorded != null || values.length() != 1) {
                throw new JSONException("Local registration answer is ambiguous");
            }
            if (!(values.opt(0) instanceof String)) {
                throw new JSONException("Local registration answer is unverified");
            }
            recorded = values.getString(0);
        }
        return allowUnanswered ? StringUtils.defaultIfEmpty(recorded, null) : recorded;
    }
}
