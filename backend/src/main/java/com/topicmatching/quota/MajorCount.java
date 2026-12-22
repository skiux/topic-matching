package com.topicmatching.quota;

import lombok.Getter;
import lombok.Setter;

/** The number of participants of one major in a batch. */
@Getter
@Setter
class MajorCount {

    private Long majorId;
    private int participants;
}
