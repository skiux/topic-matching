package com.topicmatching.allocation;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;

/** The plan cannot be committed any more. The only rejection after which changes are kept: the plan is voided. */
class SnapshotMismatchException extends BusinessException {

    SnapshotMismatchException() {
        super(ErrorCode.ALLOCATION_SNAPSHOT_MISMATCH, "数据与冻结时不一致，方案已作废，请重新冻结");
    }
}
