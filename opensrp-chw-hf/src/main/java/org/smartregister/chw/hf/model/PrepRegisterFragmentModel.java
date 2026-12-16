package org.smartregister.chw.hf.model;

import androidx.annotation.NonNull;

import org.smartregister.chw.core.model.CoreKvpRegisterFragmentModel;
import org.smartregister.chw.core.utils.CoreConstants;
import org.smartregister.chw.hf.actionhelper.prep.utils.PrEPScreeningHivHistory;
import org.smartregister.chw.hf.dao.PrEPSavedFollowUp;
import org.smartregister.chw.kvp.KvpLibrary;
import org.smartregister.cursoradapter.SmartRegisterQueryBuilder;
import org.smartregister.family.util.DBConstants;

public class PrepRegisterFragmentModel extends CoreKvpRegisterFragmentModel {
    @Override
    public String countSelect(String tableName, String mainCondition) {
        return "SELECT count(*) FROM (" + mainSelect(tableName, mainCondition) + ")";
    }

    @NonNull
    @Override
    public String mainSelect(@NonNull String tableName, @NonNull String mainCondition) {
        SmartRegisterQueryBuilder queryBuilder = new SmartRegisterQueryBuilder();
        String[] columns = mainColumns(tableName);
        for (int i = 0; i < columns.length; i++) {
            if ((tableName + ".prep_status").equals(columns[i])) {
                columns[i] = "saved_follow_up.status AS prep_status";
            }
        }
        queryBuilder.selectInitiateMainTable(tableName, columns);
        queryBuilder.customJoin("INNER JOIN " + CoreConstants.TABLE_NAME.FAMILY_MEMBER + " ON  " + tableName+ "." + DBConstants.KEY.BASE_ENTITY_ID  + " = " + CoreConstants.TABLE_NAME.FAMILY_MEMBER + "." + DBConstants.KEY.BASE_ENTITY_ID + " COLLATE NOCASE ");
        queryBuilder.customJoin("INNER JOIN " + CoreConstants.TABLE_NAME.FAMILY + " ON  " + CoreConstants.TABLE_NAME.FAMILY_MEMBER + "." + DBConstants.KEY.RELATIONAL_ID + " = " + CoreConstants.TABLE_NAME.FAMILY + "." + DBConstants.KEY.BASE_ENTITY_ID);
        queryBuilder.customJoin("LEFT JOIN " + CoreConstants.TABLE_NAME.FAMILY_MEMBER + " as T1 ON  " + CoreConstants.TABLE_NAME.FAMILY + "." + DBConstants.KEY.PRIMARY_CAREGIVER + " = T1." + DBConstants.KEY.BASE_ENTITY_ID);
        queryBuilder.customJoin("LEFT JOIN " + CoreConstants.TABLE_NAME.FAMILY_MEMBER + " as T2 ON  " + CoreConstants.TABLE_NAME.FAMILY + "." + DBConstants.KEY.FAMILY_HEAD + " = T2." + DBConstants.KEY.BASE_ENTITY_ID);
        String savedFollowUp = PrEPSavedFollowUp.select(
                KvpLibrary.getInstance().visitRepository().getReadableDatabase(), PrEPScreeningHivHistory.clinicDay());
        queryBuilder.customJoin("LEFT JOIN (" + savedFollowUp + ") saved_follow_up ON saved_follow_up.entity_id = "
                + tableName + "." + DBConstants.KEY.BASE_ENTITY_ID);

        return queryBuilder.mainCondition(mainCondition);
    }
}
