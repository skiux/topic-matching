package com.topicmatching.oplog;

/** What was changed; docs/design/database.md, section 2, tells which id belongs to each type. */
public enum EntityType {

    BATCH,
    TEACHER_QUOTA,
    TOPIC,
    MAJOR_QUOTA,
    ROUND,
    APPLICATION,
    ADMISSION,
    ACCOUNT
}
