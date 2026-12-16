package org.smartregister.chw.hf.model;

import static org.smartregister.chw.cdp.util.DBConstants.KEY.FORM_SUBMISSION_ID;

import android.database.DatabaseUtils;

import androidx.annotation.NonNull;

import org.apache.commons.lang3.StringUtils;

import org.smartregister.chw.core.utils.ChildDBConstants;
import org.smartregister.chw.core.utils.CoreConstants;
import org.smartregister.chw.hf.dao.PrepTestResults;
import org.smartregister.chw.kvp.model.BaseTestResultsFragmentModel;
import org.smartregister.chw.kvp.util.Constants;
import org.smartregister.cursoradapter.SmartRegisterQueryBuilder;
import org.smartregister.family.util.DBConstants;

import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

public class KvpHepatitisTestResultsFragmentModel extends BaseTestResultsFragmentModel {
    public static final String IS_PREP_RESULT = "is_prep_result";
    public static final String LINKED_MARP_RESULT = "2";
    private final boolean includeMarp;
    private final String prepClientId;

    public KvpHepatitisTestResultsFragmentModel() {
        this(false, null);
    }

    public KvpHepatitisTestResultsFragmentModel(boolean includeMarp, String prepClientId) {
        this.includeMarp = includeMarp;
        this.prepClientId = prepClientId;
    }

    @Override
    public String countSelect(String tableName, String mainCondition) {
        if (prepClientId == null) {
            return super.countSelect(tableName, mainCondition);
        }
        return new SmartRegisterQueryBuilder("SELECT COUNT(*) FROM " + tableSource(tableName))
                .mainCondition(mainCondition);
    }

    private String tableSource(String tableName) {
        String fields = "id, base_entity_id, entity_id, test_type, test_date, test_results, form_submission_id";
        String linked = PrepTestResults.linkedMarpSources(prepClientId).values().stream()
                .map(source -> "(base_entity_id = " + DatabaseUtils.sqlEscapeString(source.rowId)
                        + " AND test_type = " + DatabaseUtils.sqlEscapeString(source.type)
                        + " AND form_submission_id = " + DatabaseUtils.sqlEscapeString(source.revision) + ")")
                .collect(Collectors.joining(" OR "));
        String linkedCondition = linked.isEmpty() ? "0"
                : "entity_id = " + DatabaseUtils.sqlEscapeString(prepClientId) + " AND is_closed = 0 AND (" + linked + ")";
        return "(SELECT " + fields + ", 1 AS " + IS_PREP_RESULT + " FROM " + tableName
                + " WHERE (test_type NOT IN ('hep_b', 'hep_c') OR coalesce(is_closed, 0) = 0)"
                + (includeMarp ? " AND test_type IN ('hep_b', 'hep_c')" : "")
                + " UNION ALL SELECT " + fields + ", CASE WHEN " + linkedCondition + " THEN "
                + LINKED_MARP_RESULT + " ELSE 0 END AS " + IS_PREP_RESULT + " FROM "
                + Constants.TABLES.KVP_HEPATITIS_TEST_RESULTS
                + (includeMarp ? "" : " WHERE " + linkedCondition) + ") AS " + tableName;
    }

    @NonNull
    @Override
    public String mainSelect(@NonNull String tableName, @NonNull String mainCondition) {
        SmartRegisterQueryBuilder queryBuilder = new SmartRegisterQueryBuilder();
        if (prepClientId != null) {
            queryBuilder.setSelectquery("SELECT " + tableName + ".id AS _id, "
                    + StringUtils.join(mainColumns(tableName), ", ") + " FROM " + tableSource(tableName));
        } else {
            queryBuilder.selectInitiateMainTable(tableName, mainColumns(tableName));
        }
        queryBuilder.customJoin("INNER JOIN " + CoreConstants.TABLE_NAME.FAMILY_MEMBER + " ON  " + tableName + "." + org.smartregister.chw.cecap.util.DBConstants.KEY.ENTITY_ID + "= " + CoreConstants.TABLE_NAME.FAMILY_MEMBER + "." + DBConstants.KEY.BASE_ENTITY_ID + " COLLATE NOCASE ");
        queryBuilder.customJoin("INNER JOIN " + CoreConstants.TABLE_NAME.FAMILY + " ON  " + CoreConstants.TABLE_NAME.FAMILY_MEMBER + "." + DBConstants.KEY.RELATIONAL_ID + " = " + CoreConstants.TABLE_NAME.FAMILY + "." + DBConstants.KEY.BASE_ENTITY_ID);
        queryBuilder.customJoin("LEFT JOIN " + CoreConstants.TABLE_NAME.FAMILY_MEMBER + " as T1 ON  " + CoreConstants.TABLE_NAME.FAMILY + "." + DBConstants.KEY.PRIMARY_CAREGIVER + " = T1." + DBConstants.KEY.BASE_ENTITY_ID);
        queryBuilder.customJoin("LEFT JOIN " + CoreConstants.TABLE_NAME.FAMILY_MEMBER + " as T2 ON  " + CoreConstants.TABLE_NAME.FAMILY + "." + DBConstants.KEY.FAMILY_HEAD + " = T2." + DBConstants.KEY.BASE_ENTITY_ID);
        return queryBuilder.mainCondition(mainCondition);
    }

    @Override
    protected String[] mainColumns(String tableName) {
        Set<String> columnList = new HashSet<>();
        columnList.add(CoreConstants.TABLE_NAME.FAMILY_MEMBER + "." + DBConstants.KEY.RELATIONAL_ID + " as " + ChildDBConstants.KEY.RELATIONAL_ID);
        columnList.add(CoreConstants.TABLE_NAME.FAMILY_MEMBER + "." + DBConstants.KEY.FIRST_NAME);
        columnList.add(CoreConstants.TABLE_NAME.FAMILY_MEMBER + "." + DBConstants.KEY.MIDDLE_NAME);
        columnList.add(CoreConstants.TABLE_NAME.FAMILY_MEMBER + "." + DBConstants.KEY.LAST_NAME);
        columnList.add(CoreConstants.TABLE_NAME.FAMILY_MEMBER + "." + DBConstants.KEY.DOB);
        columnList.add(CoreConstants.TABLE_NAME.FAMILY_MEMBER + "." + DBConstants.KEY.GENDER);
        columnList.add(CoreConstants.TABLE_NAME.FAMILY_MEMBER + "." + DBConstants.KEY.UNIQUE_ID);
        columnList.add(CoreConstants.TABLE_NAME.FAMILY_MEMBER + "." + DBConstants.KEY.RELATIONAL_ID);
        columnList.add(CoreConstants.TABLE_NAME.FAMILY_MEMBER + "." + DBConstants.KEY.PHONE_NUMBER);
        columnList.add(CoreConstants.TABLE_NAME.FAMILY_MEMBER + "." + DBConstants.KEY.OTHER_PHONE_NUMBER);
        columnList.add(tableName + "." + org.smartregister.chw.cecap.util.DBConstants.KEY.ENTITY_ID + " as " + DBConstants.KEY.BASE_ENTITY_ID);
        columnList.add(tableName + "." + DBConstants.KEY.BASE_ENTITY_ID + " as " + org.smartregister.chw.cecap.util.DBConstants.KEY.ENTITY_ID);
        columnList.add(tableName+ "." + org.smartregister.chw.kvp.util.DBConstants.KEY.HEPATITIS_TEST_TYPE);
        columnList.add(tableName+ "." + org.smartregister.chw.kvp.util.DBConstants.KEY.TEST_DATE);
        columnList.add(tableName+ "." + org.smartregister.chw.kvp.util.DBConstants.KEY.HEP_TEST_RESULTS);
        columnList.add(tableName+ "." + FORM_SUBMISSION_ID);

        if (prepClientId != null) {
            columnList.add(tableName + "." + IS_PREP_RESULT);
        }
        return columnList.toArray(new String[0]);

    }
}
