package com.topicmatching.quota;

import lombok.Getter;
import lombok.Setter;

/** How many students a teacher may take in a batch. */
@Getter
@Setter
public class TeacherQuota {

    /** Null in the transaction that sets it for the first time. */
    private Integer capacity;
    private int occupied;
}
