package com.topicmatching.quota;

import lombok.Getter;
import lombok.Setter;

/** The capacity side of a topic; content and review belong to the topic package. */
@Getter
@Setter
class TopicCapacity {

    private Long topicId;
    private Long batchId;
    private Long teacherId;
    private int capacity;
    private int occupied;
}
