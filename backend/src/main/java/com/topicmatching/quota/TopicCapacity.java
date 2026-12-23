package com.topicmatching.quota;

import lombok.Getter;
import lombok.Setter;

/** The capacity side of a topic; content and review belong to the topic package. */
@Getter
@Setter
class TopicCapacity {

    private Long batchId;
    private Long teacherId;
    private int capacity;
    private int occupied;
    /** Pending review or approved: only such topics count towards the teacher's quota (BR-07). */
    private boolean valid;
    /** Only then the major quotas and application limits of the topic are in force. */
    private boolean approved;
}
