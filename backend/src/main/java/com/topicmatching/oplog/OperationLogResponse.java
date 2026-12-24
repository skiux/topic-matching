package com.topicmatching.oplog;

import java.time.Instant;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * A change that has been made.
 *
 * @param actor      the user name; null if the system made the change as a consequence of another one
 * @param entityId   what was changed, see docs/design/database.md, section 2
 * @param entityName the teacher or the major whose quota was changed; null for everything else
 * @param before     codes, ids and numbers; null for something new
 * @param after      like {@code before}
 * @param reasonCode why the system or the user made the change, if there is a code for it
 * @param reason     what the user has entered
 */
record OperationLogResponse(long id, Instant createdAt, @Nullable String actor, OperationType action,
        EntityType entityType, long entityId, @Nullable String entityName, @Nullable Integer roundNo,
        @Nullable String studentNo, @Nullable String studentName, @Nullable Long topicId,
        @Nullable String topicTitle, @Nullable Map<String, Object> before, @Nullable Map<String, Object> after,
        @Nullable String reasonCode, @Nullable String reason) {
}
