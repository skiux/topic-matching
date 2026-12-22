package com.topicmatching.oplog;

/** What was done; the values of {@code operation_log.action}. */
public enum OperationType {

    UPDATE_TEACHER_QUOTA,
    UPDATE_TOPIC_CAPACITY,
    OVERRIDE_MAJOR_QUOTA,

    SUBMIT_APPLICATION,
    WITHDRAW_APPLICATION,
    REORDER_APPLICATIONS,
    CANCEL_APPLICATION,

    ADMIT,
    CONFIRM_ADMISSION,
    DECLINE_ADMISSION,
    REVOKE_ADMISSION,
    ASSIGN_MANUALLY,

    CREATE_ACCOUNT,
    RESET_PASSWORD,
    DISABLE_ACCOUNT
}
