package org.smartregister.chw.hf.utils;

import static org.smartregister.chw.hf.actionhelper.kvp.KvpClientStatusActionHelper.OTHER_CATEGORY;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONObject;
import org.smartregister.chw.kvp.dao.KvpDao;
import org.smartregister.chw.kvp.domain.Visit;
import org.smartregister.chw.kvp.util.Constants;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Checks submitted Kituoni Biomedical answers without modifying the saved observations. */
public final class MarpBiomedicalCompletion {
    // Native Form stores the New option's entity code, new_visit. Retain the older answer key too.
    private static final Set<String> CLIENT_STATUS = Set.of("new_visit", "new_client", "transfer_in", "return");
    private static final Set<String> CONDOM_TYPES = Set.of("male_condoms", "female_condoms");
    private static final Set<String> TB_ANSWERS = Set.of("presumptive", "not_presumptive", "not_screened");
    private static final String CONDOMS = "condoms_given";
    private static final String CONDOM_TYPE = "type_of_issued_condoms";
    private static final String MALE_COUNT = "number_of_male_condoms_issued";
    private static final String FEMALE_COUNT = "number_of_female_condoms_issued";

    private MarpBiomedicalCompletion() {
    }

    public static boolean isComplete(Visit visit, String gender, JSONArray observations) {
        Map<String, JSONArray> answers = new HashMap<>();
        for (int i = 0; i < observations.length(); i++) {
            JSONObject observation = observations.optJSONObject(i);
            if (observation == null) {
                return false;
            }
            answers.put(observation.optString("fieldCode"), observation.optJSONArray("values"));
        }

        Set<String> categories = MarpVisitCategories.codes(values(answers, OTHER_CATEGORY));
        return CLIENT_STATUS.contains(answer(answers, MarpEnrollmentDate.CLIENT_STATUS))
                && MarpVisitCategories.isCompleteSelection(categories)
                && (!Constants.FEMALE.equalsIgnoreCase(gender)
                    || !MarpPregnancyStatus.appliesTo(gender, KvpDao.getDominantKVPGroup(visit.getBaseEntityId()))
                    || MarpPregnancyStatus.isAnswer(answer(answers, MarpPregnancyStatus.FIELD)))
                && condomsComplete(answers)
                && (!answers.containsKey("tb_screening") || TB_ANSWERS.contains(answer(answers, "tb_screening")))
                && hepatitisComplete(answers)
                && htsComplete(answers);
    }

    private static boolean condomsComplete(Map<String, JSONArray> answers) {
        if (!hasAny(answers, CONDOMS, CONDOM_TYPE, MALE_COUNT, FEMALE_COUNT)) {
            return true;
        }
        String given = answer(answers, CONDOMS);
        if ("no".equals(given)) {
            return true;
        }
        Set<String> types = MarpVisitCategories.codes(values(answers, CONDOM_TYPE));
        return "yes".equals(given) && !types.isEmpty() && CONDOM_TYPES.containsAll(types)
                && (!types.contains("male_condoms") || validCount(answer(answers, MALE_COUNT)))
                && (!types.contains("female_condoms") || validCount(answer(answers, FEMALE_COUNT)));
    }

    private static boolean validCount(String value) {
        try {
            BigDecimal count = new BigDecimal(value);
            return count.signum() >= 0 && count.compareTo(BigDecimal.valueOf(999)) <= 0;
        } catch (NumberFormatException invalidCount) {
            return false;
        }
    }

    private static boolean hepatitisComplete(Map<String, JSONArray> answers) {
        return (!hasAny(answers, "hep_b_testing", "hep_b_testing_given", "hep_b_result",
                "hep_c_testing", "hep_c_testing_given", "hep_c_result"))
                || (hepatitisTestComplete(answers, "hep_b") && hepatitisTestComplete(answers, "hep_c"));
    }

    private static boolean hepatitisTestComplete(Map<String, JSONArray> answers, String test) {
        String testing = answer(answers, test + "_testing");
        String delivered = answer(answers, test + "_testing_given");
        String result = answer(answers, test + "_result");
        return "no".equals(testing) || ("yes".equals(testing)
                && (("no".equals(delivered) && result.isEmpty())
                    || ("yes".equals(delivered) && ("negative".equals(result) || "positive".equals(result)))));
    }

    private static boolean htsComplete(Map<String, JSONArray> answers) {
        String tested = answer(answers, "tested_hiv");
        if ("yes".equals(tested) || "no".equals(tested)) {
            return true;
        }
        if (MarpHts.hasTestingAnswers(answers.keySet())) {
            return false;
        }
        boolean hasCtcStatus = answers.containsKey(MarpHts.CTC_SERVICES);
        boolean hasCtcNumber = answers.containsKey(MarpHts.CTC_NUMBER);
        boolean kitAnswered = MarpHts.isKitProvisionAnswer(answer(answers, MarpHts.KITS_DISTRIBUTED));
        String enrollment = answer(answers, MarpHts.CTC_ENROLLED);
        if (answers.containsKey(MarpHts.CTC_ENROLLED)) {
            return kitAnswered && ("no".equals(enrollment) && !hasCtcStatus && !hasCtcNumber
                    || "yes".equals(enrollment) && MarpHts.isCtcEnrolled(answer(answers, MarpHts.CTC_SERVICES))
                    && StringUtils.isNotBlank(answer(answers, MarpHts.CTC_NUMBER)));
        }
        if (hasCtcStatus || hasCtcNumber) {
            return kitAnswered && !hasCtcStatus && StringUtils.isNotBlank(answer(answers, MarpHts.CTC_NUMBER));
        }
        return !answers.containsKey(MarpHts.KITS_DISTRIBUTED) || kitAnswered;
    }

    private static boolean hasAny(Map<String, JSONArray> answers, String... keys) {
        for (String key : keys) {
            if (answers.containsKey(key)) {
                return true;
            }
        }
        return false;
    }

    private static String values(Map<String, JSONArray> answers, String key) {
        JSONArray values = answers.get(key);
        return values == null ? "" : values.toString();
    }

    private static String answer(Map<String, JSONArray> answers, String key) {
        JSONArray values = answers.get(key);
        return values != null && values.length() == 1 && !values.isNull(0)
                ? StringUtils.trimToEmpty(values.optString(0)) : "";
    }
}
