package com.topicmatching.topic;

import java.util.List;
import java.util.Objects;

import com.topicmatching.person.Major;

import lombok.Getter;
import lombok.Setter;

/** A topic of a teacher in a batch. */
@Getter
@Setter
public class Topic {

    private Long id;
    private long batchId;
    private long teacherId;
    private String teacherNo;
    private String teacherName;
    private String title;
    private String requirements;
    private String topicType;
    private String topicSource;
    private String content;
    private int capacity;
    /** The number of pending and effective admissions; kept by the quota package. */
    private int occupied;
    private ReviewStatus reviewStatus;
    /** Null for the system. */
    private Long statusChangedBy;
    private String reviewComment;
    /** In the order of the ids; null in a list for the administrator. */
    private List<Major> eligibleMajors;

    /** A repeated request of the same user, which gets the present state (section 9.3 of the requirements). */
    boolean hasBeenBroughtTo(ReviewStatus status, long userId) {
        return reviewStatus == status && Objects.equals(statusChangedBy, userId);
    }
}
