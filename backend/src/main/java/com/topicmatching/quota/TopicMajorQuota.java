package com.topicmatching.quota;

import lombok.Getter;
import lombok.Setter;

/** A major quota together with what is needed of its topic. */
@Getter
@Setter
class TopicMajorQuota extends MajorQuota {

    private long topicId;
    private String title;
    private int capacity;
    private String majorName;
}
