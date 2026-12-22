package com.topicmatching.oplog;

import java.util.Map;

import lombok.Builder;

/**
 * An entry of the business log (BR-14).
 *
 * @param actorId the user who made the change; null if the system made it as a consequence of another change
 * @param before  codes, ids and numbers only, never personal data; null for something new
 * @param after   like {@code before}
 */
@Builder
public record OperationLog(Long batchId, Long roundId, Long actorId, OperationType action, EntityType entityType,
        long entityId, Long studentId, Long topicId, Map<String, ?> before, Map<String, ?> after,
        String reasonCode, String reason) {
}
