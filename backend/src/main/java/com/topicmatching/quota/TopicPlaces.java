package com.topicmatching.quota;

import lombok.Getter;
import lombok.Setter;

/** What a topic has left for students of one major. */
@Getter
@Setter
public class TopicPlaces {

    private long batchId;
    private long teacherId;
    /** Approved and not withdrawn. */
    private boolean approved;
    private int topicPlaces;
    /** Null if the topic is not open to the major. */
    private Integer majorPlaces;
}
