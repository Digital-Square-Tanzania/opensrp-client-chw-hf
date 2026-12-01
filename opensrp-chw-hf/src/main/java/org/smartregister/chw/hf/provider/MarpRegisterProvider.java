package org.smartregister.chw.hf.provider;

import static org.smartregister.chw.kvp.util.Constants.JSON_FORM_KEY.CLIENT_GROUP;
import static org.smartregister.util.Utils.getName;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.joda.time.Years;
import org.joda.time.format.ISODateTimeFormat;
import org.smartregister.chw.hf.R;
import org.smartregister.chw.kvp.fragment.BaseKvpRegisterFragment;
import org.smartregister.chw.kvp.provider.KvpRegisterProvider;
import org.smartregister.chw.kvp.util.DBConstants;
import org.smartregister.chw.kvp.util.KvpUtil;
import org.smartregister.commonregistry.CommonPersonObjectClient;
import org.smartregister.util.Utils;
import org.smartregister.view.contract.SmartRegisterClient;

import java.util.Map;
import java.util.Set;

public class MarpRegisterProvider extends KvpRegisterProvider {
    public MarpRegisterProvider(Context context, View.OnClickListener paginationListener,
                                View.OnClickListener rowListener,
                                Set<org.smartregister.configurableviews.model.View> visibleColumns) {
        super(context, paginationListener, rowListener, visibleColumns);
    }

    @Override
    public RegisterViewHolder createViewHolder(ViewGroup parent) {
        return new RegisterViewHolder(inflater().inflate(R.layout.marp_register_list_row, parent, false));
    }

    @Override
    public void getView(Cursor cursor, SmartRegisterClient client, RegisterViewHolder holder) {
        CommonPersonObjectClient person = (CommonPersonObjectClient) client;
        Map<String, String> columns = person.getColumnmaps();
        Context context = holder.itemView.getContext();

        holder.patientName.setText(nameAndAge(columns));
        holder.patientName.setVisibility(holder.patientName.length() == 0 ? View.GONE : View.VISIBLE);

        String category = categoryCaption(context, columns.get(CLIENT_GROUP));
        SpannableStringBuilder details = new SpannableStringBuilder(category);
        if (!category.isEmpty()) {
            details.setSpan(new ForegroundColorSpan(ContextCompat.getColor(context, R.color.mama_kinara_blue)),
                    0, category.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            details.setSpan(new StyleSpan(Typeface.BOLD), 0, category.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        appendDetail(details, Utils.getValue(columns, DBConstants.KEY.VILLAGE_TOWN, true).trim());
        appendDetail(details, KvpUtil.getGenderTranslated(context, StringUtils.trimToEmpty(columns.get(DBConstants.KEY.GENDER))));
        TextView metadata = holder.itemView.findViewById(R.id.marp_register_metadata);
        metadata.setText(details);
        metadata.setVisibility(details.length() == 0 ? View.GONE : View.VISIBLE);

        holder.itemView.setTag(person);
        holder.itemView.setTag(org.smartregister.chw.kvp.R.id.VIEW_ID, BaseKvpRegisterFragment.CLICK_VIEW_NORMAL);
        holder.itemView.setOnClickListener(onClickListener);
    }

    private static String categoryCaption(Context context, String code) {
        if (StringUtils.isBlank(code)) {
            return "";
        }
        // Match BaseKvpProfileActivity's lookup in the merged caption resources.
        int caption = context.getResources().getIdentifier("kvp_" + code, "string", context.getPackageName());
        return caption == 0 ? "" : context.getString(caption).trim();
    }

    private static void appendDetail(SpannableStringBuilder details, String value) {
        if (value.isEmpty()) {
            return;
        }
        if (details.length() > 0) {
            details.append(" · ");
        }
        details.append(value);
    }

    private static String nameAndAge(Map<String, String> columns) {
        String name = getName(
                getName(Utils.getValue(columns, DBConstants.KEY.FIRST_NAME, true),
                        Utils.getValue(columns, DBConstants.KEY.MIDDLE_NAME, true)),
                Utils.getValue(columns, DBConstants.KEY.LAST_NAME, true));
        String dob = StringUtils.trimToEmpty(columns.get(DBConstants.KEY.DOB));
        if (!dob.isEmpty()) {
            try {
                LocalDate birthDate = ISODateTimeFormat.dateOptionalTimeParser().parseLocalDate(dob);
                LocalDate today = LocalDate.now();
                if (!birthDate.isAfter(today)) {
                    String age = Integer.toString(Years.yearsBetween(birthDate, today).getYears());
                    return name.isEmpty() ? age : name + ", " + age;
                }
            } catch (IllegalArgumentException ignored) {
                // Keep the client's name when a legacy date cannot be read.
            }
        }
        return name;
    }
}
