package com.topicmatching.application;

/** Why an application was returned or cancelled (section 6.3 of the requirements specification). */
public enum ApplicationReason {

    /** Returned by the teacher. */
    TEACHER,
    /** Returned because the teacher had not decided when the stage ended. */
    PHASE_TIMEOUT,

    STUDENT_DECLINED,
    CONFIRM_TIMEOUT,
    /** Another application of the student was admitted. */
    STUDENT_ADMITTED,
    TOPIC_WITHDRAWN,
    ADMIN_REVOKED,
    ALLOCATION_CLOSED,
    STUDENT_EXCLUDED
}
