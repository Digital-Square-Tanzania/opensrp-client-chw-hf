package org.smartregister.chw.hf.actionhelper.prep.utils;

import android.content.Context;

import org.joda.time.LocalDate;
import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.kvp.domain.VisitDetail;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.smartregister.util.JsonFormUtils.getFieldJSONObject;

/** A previous course recorded on the first applicable Visit Type, never a new initiation. */
public final class PrEPExternalHistory {
    public static final String START = "prep_prior_start";
    public static final String TYPE = "prep_prior_type";
    public static final String INJECTION = "prep_prior_injection";
    public static final String REFILL = "prep_prior_refill";
    public static final String DAYS = "prep_prior_days";
    private static final DateTimeFormatter DATE = DateTimeFormat.forPattern("dd-MM-yyyy");

    public final LocalDate start;
    public final LocalDate dose;
    public final boolean len;
    public final int days;

    private PrEPExternalHistory(LocalDate start, LocalDate dose, boolean len, int days) {
        this.start = start;
        this.dose = dose;
        this.len = len;
        this.days = days;
    }

    public static PrEPExternalHistory fromDetails(Map<String, List<VisitDetail>> details) {
        if (details == null) return null;
        return read(key -> {
            List<VisitDetail> list = details.get(key);
            return list == null || list.size() != 1 ? null : list.get(0).getDetails();
        });
    }

    public static PrEPExternalHistory read(Function<String, String> field) {
        String type = field.apply(TYPE);
        boolean len = "len".equals(type);
        if (!len && !"oral".equals(type)) return null;
        try {
            LocalDate start = date(field.apply(START));
            LocalDate last = date(field.apply(len ? INJECTION : REFILL));
            String count = len ? String.valueOf(PrEPDispensing.LEN_INJECTION_DAYS) : field.apply(DAYS);
            if (start == null || last == null || count == null || !count.matches("[1-9][0-9]*")) return null;
            PrEPExternalHistory history = new PrEPExternalHistory(start, last, len, Integer.parseInt(count));
            history.due();
            return history;
        } catch (IllegalArgumentException | ArithmeticException invalid) {
            return null;
        }
    }

    private static LocalDate date(String raw) {
        if (raw == null || !raw.matches("[0-9]{2}-[0-9]{2}-[0-9]{4}")) return null;
        return DATE.parseLocalDate(raw);
    }

    public LocalDate due() {
        return dose.plusDays(days);
    }

    public boolean restartOnly(LocalDate day) {
        return len && day.isAfter(dose.plusWeeks(28));
    }

    public static boolean required(String type, boolean askTransfer, boolean askReturn) {
        return "transfer_in".equals(type) ? askTransfer : askReturn
                && ("returning_client".equals(type) || "visited_another_facility".equals(type));
    }

    public static int validation(JSONObject prepared, JSONObject returned, LocalDate today) throws JSONException {
        JSONObject global = prepared.optJSONObject("global");
        if (global == null || !global.has("ask_transfer_history")) return 0;
        JSONArray fields = returned.getJSONObject("step1").getJSONArray("fields");
        Function<String, String> value = key -> {
            JSONObject field = getFieldJSONObject(fields, key);
            return field == null ? "" : field.optString("value");
        };
        if (!required(value.apply("visit_type"), global.optBoolean("ask_transfer_history"),
                global.optBoolean("ask_return_history"))) return 0;
        PrEPExternalHistory history = read(value);
        if (history == null) return "oral".equals(value.apply(TYPE)) ? R.string.prep_prior_invalid : R.string.prep_prior_required;
        if (history.start.isAfter(today) || history.dose.isAfter(today)) return R.string.prep_prior_future;
        if (history.start.equals(today)) return R.string.prep_prior_today;
        if (history.dose.isBefore(history.start)) return R.string.prep_prior_before;
        return 0;
    }

    public static void statusChoices(JSONObject primary, JSONObject global, String type) throws JSONException {
        global.put("prep_status", "");
        List<String> allowed = "visited_another_facility".equals(type) ? Arrays.asList("continuing")
                : Arrays.asList("continuing", "re_start", "discontinued_quit");
        JSONArray options = primary.getJSONArray("options");
        for (int i = options.length() - 1; i >= 0; i--) {
            if (!allowed.contains(options.getJSONObject(i).getString("key"))) options.remove(i);
        }
    }

    public String describe(Context context) {
        return context.getString(R.string.prep_prior_history) + " · " + context.getString(R.string.prep_prior_options)
                .split(" / ")[len ? 1 : 0] + "\n" + context.getString(R.string.prep_prior_start) + ": " + DATE.print(start)
                + "\n" + context.getString(len ? R.string.prep_prior_injection : R.string.prep_prior_refill) + ": "
                + DATE.print(dose) + (len ? "" : "\n" + context.getString(R.string.prep_prior_days) + ": " + days)
                + "\n" + context.getString(R.string.prep_prior_due) + ": " + DATE.print(due());
    }
}
