package org.smartregister.chw.hf.sync.utils;

import org.json.JSONArray;
import org.json.JSONException;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningCreatinineResult;
import org.smartregister.chw.hf.dao.PrepCreatinineResults.Result;

import java.util.Arrays;
import java.util.Objects;

final class PrEPCreatinineResultPayload {
    private PrEPCreatinineResultPayload() {
    }

    static String encode(Result result) {
        return result == null ? null : new JSONArray(Arrays.asList(result.method, result.unit, result.raw,
                result.weightKg, result.age, result.sex, result.clearanceMlMin, result.outcome)).toString();
    }

    static Result decode(String value) {
        if (value == null) {
            return null;
        }
        try {
            JSONArray fields = new JSONArray(value);
            if (fields.length() != 8) {
                throw new IllegalArgumentException("Invalid creatinine result payload");
            }
            return verify(new Result(text(fields, 0), text(fields, 1), text(fields, 2), text(fields, 3),
                    text(fields, 4), text(fields, 5), text(fields, 6), text(fields, 7)));
        } catch (JSONException e) {
            throw new IllegalArgumentException("Invalid creatinine result payload", e);
        }
    }

    static Result verify(Result result) {
        boolean lab = "lab".equals(result.method);
        if (lab && (!"ml_min".equals(result.unit) || result.weightKg != null
                || result.age != null || result.sex != null)) {
            throw new IllegalArgumentException("Lab and serum inputs cannot be combined");
        }
        String numeric = PrEPScreeningCreatinineResult.canonicalClearance(result.method, result.raw,
                result.age, result.sex, result.weightKg, result.unit, result.raw, result.raw);
        String outcome = PrEPScreeningCreatinineResult.outcome(result.method, result.raw,
                result.age, result.sex, result.weightKg, result.unit, result.raw, result.raw);
        if (numeric == null || !Objects.equals(numeric, result.clearanceMlMin) || !outcome.equals(result.outcome)) {
            throw new IllegalArgumentException("Creatinine calculation does not match the saved inputs");
        }
        return result;
    }

    private static String text(JSONArray fields, int index) {
        if (fields.isNull(index)) {
            return null;
        }
        Object value = fields.opt(index);
        if (!(value instanceof String)) {
            throw new IllegalArgumentException("Invalid typed creatinine input");
        }
        return (String) value;
    }
}
