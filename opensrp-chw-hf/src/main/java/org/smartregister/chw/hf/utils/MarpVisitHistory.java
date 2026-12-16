package org.smartregister.chw.hf.utils;

import android.content.Context;
import android.content.res.Configuration;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.anc.domain.VisitDetail;
import org.smartregister.chw.hf.R;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Consumer;

public final class MarpVisitHistory {
    private static final String HISTORY_BUNDLE = "marp_visit_history";
    private static final List<String> FIELDS = List.of(
            "client_status", "enrollment_date", "pregnancy_breastfeeding_status", "other_kvp_category",
            "tested_hiv", "previous_hiv_testing_method", "other_previous_hiv_testing_method",
            "testing_site", "testing_approach", "hiv_status", MarpHts.TEST_DATE, MarpHts.CTC_ENROLLED,
            "ctc_services", "ctc_number", "kits_distributed", MarpPep.PREP_ENROLMENT,
            "condoms_given", "type_of_issued_condoms", "number_of_male_condoms_issued", "number_of_female_condoms_issued",
            "family_planning_service", "condom_provided", "tb_screening", "sti_screening", "treatment_provided",
            "hep_b_result_given", "hep_c_result_given", "vmcc_provided", "cervical_cancer_screening",
            "gbv_screening", "post_gbv_care_provision", "other_services_provided", "others_services_provided",
            "other_services_referrals_provided", "other_other_services_referrals_provided");
    private static final Map<String, Integer> SECTION_START = Map.ofEntries(
            Map.entry("client_status", R.string.kvp_client_status),
            Map.entry("tested_hiv", R.string.kvp_hts),
            Map.entry("condoms_given", R.string.kvp_condom_provision),
            Map.entry("family_planning_service", R.string.kvp_family_planning),
            Map.entry("tb_screening", R.string.kvp_tb_screening),
            Map.entry("sti_screening", R.string.kvp_sti_screening),
            Map.entry("hep_b_result_given", R.string.kvp_heptitis_test),
            Map.entry("vmcc_provided", R.string.kvp_vmmc),
            Map.entry("cervical_cancer_screening", R.string.kvp_cervical_screening),
            Map.entry("gbv_screening", R.string.kvp_gbv_analysis),
            Map.entry("other_services_provided", R.string.kvp_other_services_referrals));
    private static final List<String> FORMS = List.of("kvp_hts", "kvp_prep_pep", "kvp_sti_screening",
            "kvp_tb_investigation", "kvp_vmmc_services", "kvp_cervical_cancer_screening", "kvp_client_status",
            "kvp_condom_provision", "kvp_male_family_planning_services", "kvp_female_family_planning_services",
            "kvp_gbv_analysis", "kvp_other_services_and_referrals");

    private final Map<String, Field> fields = new HashMap<>();
    private final ResourceBundle hepatitisCaptions;

    public MarpVisitHistory(Context context, Locale locale, Function<String, JSONObject> loadForm) {
        Locale swahiliLocale = new Locale("sw");
        ResourceBundle englishHistory = ResourceBundle.getBundle(HISTORY_BUNDLE, Locale.ROOT);
        ResourceBundle swahiliHistory = ResourceBundle.getBundle(HISTORY_BUNDLE, swahiliLocale);
        boolean swahili = "sw".equals(locale.getLanguage());
        ResourceBundle history = swahili ? swahiliHistory : englishHistory;
        hepatitisCaptions = ResourceBundle.getBundle("marp_biomedical", swahili ? swahiliLocale : Locale.ROOT);
        Context englishResources = localizedResources(context, Locale.ENGLISH);
        Context swahiliResources = localizedResources(context, swahiliLocale);
        Context resources = swahili ? swahiliResources : englishResources;
        for (String formName : FORMS) {
            JSONObject form = loadForm.apply(formName);
            JSONObject step = form == null ? null : form.optJSONObject("step1");
            JSONArray definitions = step == null ? null : step.optJSONArray("fields");
            if (definitions == null) {
                continue;
            }
            String bundle = form.optString("properties_file_name");
            ResourceBundle englishForm = bundle.isEmpty() ? null : ResourceBundle.getBundle(bundle, Locale.ROOT);
            ResourceBundle swahiliForm = bundle.isEmpty() ? null : ResourceBundle.getBundle(bundle, swahiliLocale);
            ResourceBundle localizedForm = swahili ? swahiliForm : englishForm;
            for (int i = 0; i < definitions.length(); i++) {
                JSONObject def = definitions.optJSONObject(i);
                String key = def.optString("key");
                if (!FIELDS.contains(key)) {
                    continue;
                }
                Field field = fields.computeIfAbsent(key, unused -> new Field());
                field.label = caption(def.optString("label", def.optString("hint")), localizedForm);
                field.multiple = "check_box".equals(def.optString("type"));
                JSONArray options = def.optJSONArray("options");
                for (int j = 0; options != null && j < options.length(); j++) {
                    JSONObject option = options.optJSONObject(j);
                    String code = option.optString("key");
                    String text = option.optString("text");
                    String local = historyCaption(history, key + "." + code, caption(text, localizedForm), resources);
                    field.addOption(code, local, caption(text, englishForm), caption(text, swahiliForm));
                }
            }
        }
        for (String key : FIELDS) {
            Field field = fields.computeIfAbsent(key, unused -> new Field());
            field.label = historyCaption(history, key, field.label, resources);
            String prefix = key + ".";
            for (String entry : englishHistory.keySet()) {
                if (entry.startsWith(prefix)) {
                    field.addOption(entry.substring(prefix.length()), historyCaption(history, entry, "", resources),
                            historyCaption(englishHistory, entry, "", englishResources),
                            historyCaption(swahiliHistory, entry, "", swahiliResources));
                }
            }
        }
        for (String key : List.of("tested_hiv", "kits_distributed", MarpPep.PREP_ENROLMENT, "condoms_given",
                "post_gbv_care_provision")) {
            Field field = fields.get(key);
            field.alias("true", "yes");
            field.alias("false", "no");
            field.alias("ndio", "yes");
            field.alias("ndiyo", "yes");
        }
        fields.get("testing_site").alias("Health Facility", "facility");
        Field ctcEnrollment = fields.get(MarpHts.CTC_ENROLLED);
        ctcEnrollment.label = resources.getString(R.string.marp_hts_ctc_enrollment_question);
        ctcEnrollment.addOption("yes", resources.getString(R.string.marp_hts_yes));
        ctcEnrollment.addOption("no", resources.getString(R.string.marp_hts_no));
        fields.get("previous_hiv_testing_method").alias("Self Testing", "hivst");
        fields.get("ctc_services").alias("Enrolled but not initiated on ARV", "enrolled_but_not_on_arv");
        fields.get("ctc_services").alias("Enrolled and initiated on ARV", "enrolled_and_on_arv");
        fields.get("sti_screening").alias("not_screened", "screening_not_conducted");
        fields.get("treatment_provided").alias("Treated/is doing well", "treated");
        fields.get("treatment_provided").alias("Not treated/not doing well", "not_treated");
        fields.get("other_services_referrals_provided").alias("legal_services", "legal_service");
        fields.get("other_services_referrals_provided").alias("iga", "iga1");
    }

    public void render(Map<String, List<VisitDetail>> saved, BiConsumer<String, List<String>> consumer) {
        render(saved, ignored -> { }, consumer);
    }

    public void render(Map<String, List<VisitDetail>> saved, Consumer<Integer> heading,
                       BiConsumer<String, List<String>> consumer) {
        if (saved == null) {
            return;
        }
        int section = 0;
        for (String key : FIELDS) {
            section = SECTION_START.getOrDefault(key, section);
            if (hidden(key, saved)) {
                continue;
            }
            Map<String, List<String>> row = new HashMap<>();
            if ("hep_b_result_given".equals(key) || "hep_c_result_given".equals(key)) {
                renderWaitingHepatitisResult(saved.get(key), key.startsWith("hep_b")
                        ? "hbv_result_returned_label" : "hcv_result_returned_label", row::put);
            } else {
                renderField(key, checklist -> recordedAnswers(saved.get(key), checklist), row::put);
            }
            if (!row.isEmpty()) {
                if (section != 0) {
                    heading.accept(section);
                    section = 0;
                }
                row.forEach(consumer);
            }
        }
    }

    private static boolean hidden(String key, Map<String, List<VisitDetail>> saved) {
        switch (key) {
            case MarpPep.PREP_ENROLMENT:
                return true;
            case MarpHts.TEST_DATE:
                return recordedAnswers(saved.get("hiv_status"), false).isEmpty();
            case "enrollment_date":
                return recordedAnswers(saved.get("client_status"), false).stream()
                        .noneMatch(value -> "return".equals(value) || "transfer_in".equals(value));
            case "type_of_issued_condoms":
            case "number_of_male_condoms_issued":
            case "number_of_female_condoms_issued":
                return recordedAnswers(saved.get("condoms_given"), false).contains("no");
            case "treatment_provided":
                return recordedAnswers(saved.get("sti_screening"), false).contains("negative");
            default:
                return false;
        }
    }

    public void renderField(String key, Function<Boolean, List<String>> readAnswers,
                            BiConsumer<String, List<String>> consumer) {
        Field field = fields.get(key);
        if (field == null || StringUtils.isBlank(field.label)) {
            return;
        }
        LinkedHashSet<String> answers = new LinkedHashSet<>();
        for (String value : readAnswers.apply(field.multiple)) {
            String code = code(value);
            if (field.multiple && ("false".equals(code) || "true".equals(code))) {
                continue;
            }
            if (MarpHts.TEST_DATE.equals(key) || "enrollment_date".equals(key)) {
                String date = VisitHistoryDate.formatDate(value);
                if (!date.isEmpty()) {
                    answers.add(date);
                }
            } else {
                answers.add(field.options.getOrDefault(code, value));
            }
        }
        if (!answers.isEmpty()) {
            consumer.accept(field.label, new ArrayList<>(answers));
        }
    }

    private void renderWaitingHepatitisResult(List<VisitDetail> details, String questionKey,
                                             BiConsumer<String, List<String>> consumer) {
        if (recordedAnswers(details, false).stream().anyMatch(answer -> "no".equalsIgnoreCase(answer.trim()))) {
            consumer.accept(hepatitisCaptions.getString(questionKey),
                    List.of(hepatitisCaptions.getString("hepatitis_waiting")));
        }
    }

    private static Context localizedResources(Context context, Locale locale) {
        Configuration configuration = new Configuration(context.getResources().getConfiguration());
        configuration.setLocale(locale);
        return context.createConfigurationContext(configuration);
    }

    private static String historyCaption(ResourceBundle bundle, String key, String fallback, Context context) {
        String value = lookup(bundle, key, fallback);
        String resourcePrefix = "@string/";
        if (value != null && value.startsWith(resourcePrefix)) {
            int id = context.getResources().getIdentifier(value.substring(resourcePrefix.length()),
                    "string", context.getPackageName());
            return id == 0 ? fallback : context.getString(id);
        }
        return value;
    }

    private static String caption(String value, ResourceBundle captions) {
        if (value.startsWith("{{") && value.endsWith("}}")) {
            return lookup(captions, value.substring(2, value.length() - 2), "");
        }
        return value;
    }

    private static String lookup(ResourceBundle bundle, String key, String fallback) {
        return bundle != null && bundle.containsKey(key) ? bundle.getString(key) : fallback;
    }

    private static class Field {
        private final Map<String, String> options = new HashMap<>();
        private String label;
        private boolean multiple;

        private void addOption(String key, String caption, String... historicLabels) {
            options.put(code(key), caption);
            for (String label : historicLabels) {
                options.put(code(label), caption);
            }
        }

        private void alias(String saved, String key) {
            String caption = options.get(code(key));
            if (caption != null) {
                options.put(code(saved), caption);
            }
        }
    }

    static String code(String value) {
        return value.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
    }

    public static List<String> recordedAnswers(List<VisitDetail> details, boolean multiple) {
        List<String> answers = new ArrayList<>();
        if (details == null) {
            return answers;
        }
        for (VisitDetail detail : details) {
            JSONArray values = savedValues(detail);
            if (values != null) {
                for (int i = 0; i < values.length(); i++) {
                    Object value = values.opt(i);
                    if (value instanceof String || value instanceof Number || value instanceof Boolean) {
                        addAnswer(answers, value.toString());
                    }
                }
            } else {
                String value = StringUtils.defaultIfBlank(detail.getDetails(), detail.getHumanReadable());
                if (StringUtils.isNotBlank(value) && multiple) {
                    for (String item : value.split(",")) {
                        addAnswer(answers, item.trim());
                    }
                } else {
                    addAnswer(answers, value);
                }
            }
        }
        return answers;
    }

    private static void addAnswer(List<String> answers, String answer) {
        if (StringUtils.isNotBlank(answer)) {
            answers.add(answer);
        }
    }

    private static JSONArray savedValues(VisitDetail detail) {
        if (StringUtils.isBlank(detail.getJsonDetails())) {
            return null;
        }
        try {
            return new JSONObject(detail.getJsonDetails()).optJSONArray("values");
        } catch (JSONException e) {
            return null;
        }
    }
}
