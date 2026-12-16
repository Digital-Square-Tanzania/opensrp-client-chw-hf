package org.smartregister.chw.hf.actionhelper.kvp;

import org.apache.commons.lang3.StringUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.utils.MarpHts;
import org.smartregister.chw.hf.utils.MarpPregnancyStatus;
import org.smartregister.chw.kvp.util.Constants;

import java.util.HashSet;
import java.util.Set;

public final class MarpServiceEligibility {

    private final boolean female;
    private final boolean male;
    private final boolean pregnant;
    private final boolean hivPositive;

    public MarpServiceEligibility(String registrationSex, String pregnancyStatus, String hivResult) {
        String sex = StringUtils.trimToEmpty(registrationSex);
        female = Constants.FEMALE.equalsIgnoreCase(sex);
        male = Constants.MALE.equalsIgnoreCase(sex);
        pregnant = MarpPregnancyStatus.PREGNANT.equals(pregnancyStatus);
        hivPositive = MarpHts.isPositiveResult(hivResult);
    }

    Set<String> excludedTopics() {
        Set<String> codes = new HashSet<>();
        if (!male || hivPositive) {
            codes.add("vmmc");
        }
        if (!female || pregnant) {
            codes.add("cacx");
        }
        if (hivPositive) {
            codes.add("prep");
            codes.add("pep");
        }
        return codes;
    }

    Set<String> excludedReferrals() {
        Set<String> codes = new HashSet<>();
        if (!female || pregnant) {
            codes.add("cecap");
        }
        if (pregnant || (!female && !male)) {
            codes.add("fp");
        }
        if (hivPositive || pregnant) {
            codes.add("pep");
        }
        return codes;
    }

    static void removeOptions(JSONObject checklist, Set<String> codes) throws JSONException {
        JSONArray options = checklist.getJSONArray("options");
        for (int i = options.length() - 1; i >= 0; i--) {
            if (codes.contains(options.getJSONObject(i).getString("key"))) {
                options.remove(i);
            }
        }
        JSONArray selected = checklist.optJSONArray("value");
        if (selected != null) {
            for (int i = selected.length() - 1; i >= 0; i--) {
                if (codes.contains(selected.optString(i))) {
                    selected.remove(i);
                }
            }
            if (selected.length() == 0) {
                checklist.remove("value");
            }
        }
    }
}
