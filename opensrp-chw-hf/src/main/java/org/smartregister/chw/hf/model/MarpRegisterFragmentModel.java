package org.smartregister.chw.hf.model;

import static org.smartregister.chw.kvp.util.Constants.JSON_FORM_KEY.CLIENT_GROUP;

import org.jetbrains.annotations.NotNull;
import org.smartregister.chw.core.model.CoreKvpRegisterFragmentModel;

import java.util.Arrays;

public class MarpRegisterFragmentModel extends CoreKvpRegisterFragmentModel {
    public static final String PAGE_TOTAL_COLUMN = "marp_page_total";

    @Override
    @NotNull
    public String[] mainColumns(String tableName) {
        String[] baseColumns = super.mainColumns(tableName);
        String[] columns = Arrays.copyOf(baseColumns, baseColumns.length + 2);
        columns[baseColumns.length] = tableName + "." + CLIENT_GROUP;
        columns[baseColumns.length + 1] = "COUNT(*) OVER () AS " + PAGE_TOTAL_COLUMN;
        return columns;
    }
}
