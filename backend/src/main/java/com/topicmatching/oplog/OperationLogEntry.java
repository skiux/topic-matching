package com.topicmatching.oplog;

import java.time.Instant;

import lombok.Getter;
import lombok.Setter;

/** An entry of the business log with the names of what it refers to. */
@Getter
@Setter
class OperationLogEntry {

    private long id;
    private Instant createdAt;
    /** The user name; null for the system. */
    private String actor;
    private OperationType action;
    private EntityType entityType;
    private long entityId;
    private String entityName;
    private Integer roundNo;
    private String studentNo;
    private String studentName;
    private Long topicId;
    private String topicTitle;
    /** JSON, like the state after the change. */
    private String beforeState;
    private String afterState;
    private String reasonCode;
    private String reason;
}
