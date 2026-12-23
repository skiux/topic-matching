package com.topicmatching.quota;

import lombok.Getter;
import lombok.Setter;

/** How many students a teacher may take in a batch. */
@Getter
@Setter
public class TeacherQuota {

    private int capacity;
    private int occupied;
}
