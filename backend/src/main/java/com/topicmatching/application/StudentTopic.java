package com.topicmatching.application;

import com.topicmatching.common.error.ErrorCode;

import lombok.Getter;
import lombok.Setter;

/** A published topic as one student sees it in the present round. */
@Getter
@Setter
class StudentTopic {

    private long id;
    private String title;
    private String topicType;
    private String topicSource;
    private String teacherName;
    private int capacity;
    private int remainingPlaces;
    /** The applications that count for the limit, of all students. */
    private int activeApplications;
    private int applicationLimit;
    /** Whether one of them is the student's own. */
    private boolean applied;
    /** The error that an application for this topic would get; null if there is none. */
    private ErrorCode unavailableReason;

    // Only for the page of a single topic
    private String requirements;
    private String content;
    private String reviewComment;
    private String teacherTitle;
    private String teacherResearchArea;
    private String teacherContact;
}
