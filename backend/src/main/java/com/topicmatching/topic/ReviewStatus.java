package com.topicmatching.topic;

/** The states of a topic (docs/design/state-machines.md, section 10). */
public enum ReviewStatus {

    DRAFT,
    PENDING_REVIEW,
    APPROVED,
    /** Sent back to the teacher, who can change and submit it again. */
    RETURNED,
    WITHDRAWN;

    /** Whether the capacity counts towards the teacher's quota (BR-07). */
    boolean isValid() {
        return this == PENDING_REVIEW || this == APPROVED;
    }
}
