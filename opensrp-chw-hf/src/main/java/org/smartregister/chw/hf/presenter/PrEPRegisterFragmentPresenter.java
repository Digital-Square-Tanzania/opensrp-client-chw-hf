package org.smartregister.chw.hf.presenter;

import android.content.Context;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.LocalDate;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.kvp.contract.KvpRegisterFragmentContract;
import org.smartregister.chw.kvp.presenter.BaseKvpRegisterFragmentPresenter;
import org.smartregister.chw.kvp.util.Constants;

import java.text.MessageFormat;

public class PrEPRegisterFragmentPresenter extends BaseKvpRegisterFragmentPresenter {
    private static final String DISCONTINUED = "Discontinued/Quit";

    public PrEPRegisterFragmentPresenter(KvpRegisterFragmentContract.View view, KvpRegisterFragmentContract.Model model, String viewConfigurationIdentifier) {
        super(view, model, viewConfigurationIdentifier);
    }

    @Override
    public String getMainTable() {
        return Constants.TABLES.PrEP_REGISTER;
    }

    public String getDueFilterCondition(String nextAppointmentStartDate, String nextAppointmentEndDate, boolean isReferred, String prepClientStatus, Context context) {
        StringBuilder customFilter = new StringBuilder();

        LocalDate start = PrEPScreeningHivHistory.parseFormDate(nextAppointmentStartDate);
        LocalDate end = PrEPScreeningHivHistory.parseFormDate(nextAppointmentEndDate);
        if (start != null) {
            customFilter.append(" AND saved_follow_up.appointment_day >= '").append(start).append("'");
        }
        if (end != null) {
            customFilter.append(" AND saved_follow_up.appointment_day <= '").append(end).append("'");
        }

        // Append referral filter if necessary
        if (isReferred) {
            customFilter.append(MessageFormat.format(" and {0}.{1} IN (SELECT for FROM task WHERE business_status = ''Referred'') ", getMainTable(), "base_entity_id"));
        }

        // Translate prepClientStatus and append to filter
        if (StringUtils.isNotBlank(prepClientStatus)) {
            String prepStatus;
            switch (prepClientStatus) {
                case "Initiated":
                    prepStatus = "initiated";
                    break;
                case "Continuing":
                    prepStatus = "continuing";
                    break;
                case "Restarted":
                    prepStatus = "re_start";
                    break;
                case "Not initiated":
                    prepStatus = "not_initiated";
                    break;
                case DISCONTINUED:
                    prepStatus = "discontinued_quit";
                    break;
                default:
                    prepStatus = null;  // fallback to the original value if none matches
            }
            if (StringUtils.isNotBlank(prepStatus))
                customFilter.append(MessageFormat.format(" and {0} = ''{1}'' ", "saved_follow_up.status", prepStatus));
        }

        return customFilter.toString();
    }

    @Override
    public String getMainCondition() {
        return getMainCondition(null);
    }

    public String getMainCondition(String statusFilter) {
        String open = getMainTable() + ".is_closed IS 0";
        String stopped = "(saved_follow_up.status IS 'discontinued_quit' AND saved_follow_up.hiv_positive IS 1)";
        // A processed stop can have either register flag while the closure is projected.
        String visible = DISCONTINUED.equals(statusFilter)
                ? "(" + open + " OR " + stopped + ")"
                : open + " AND NOT " + stopped;
        return getMainTable() + ".agreed_to_use_prep = 'yes' AND " + visible;
    }
}
