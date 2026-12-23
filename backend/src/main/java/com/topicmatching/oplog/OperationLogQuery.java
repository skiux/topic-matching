package com.topicmatching.oplog;

import org.springdoc.core.annotations.ParameterObject;

/**
 * Selects entries of the business log; a condition that is null is ignored, but there has to be one.
 *
 * @param studentNo the whole number of the student whom the entry concerns
 */
@ParameterObject
record OperationLogQuery(Long batchId, String studentNo, Long topicId) {

    boolean isEmpty() {
        return batchId == null && studentNo == null && topicId == null;
    }
}
