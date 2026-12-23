package com.topicmatching.common.table;

import java.util.ArrayList;
import java.util.List;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;

/** Collects everything that is wrong with an uploaded table, so that the user sees all of it at once. */
public class TableErrors {

    private final List<ErrorItem> errors = new ArrayList<>();

    /** An error of the file as a whole. */
    void add(String reason) {
        errors.add(new ErrorItem(null, reason));
    }

    public void add(TableRow row, String column, String reason) {
        errors.add(new ErrorItem(row.number(), column, reason));
    }

    public void throwIfAny() {
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.IMPORT_INVALID, "文件没有通过校验，没有导入任何数据", errors);
        }
    }
}
