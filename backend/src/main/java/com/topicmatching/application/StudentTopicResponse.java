package com.topicmatching.application;

import org.jspecify.annotations.Nullable;

import com.topicmatching.common.error.ErrorCode;

/**
 * @param activeApplications how many applications of all students count for the limit; never who sent them
 * @param applied            whether one of them is the student's own
 * @param unavailableReason  the error that an application for this topic would get; null if there is none
 */
record StudentTopicResponse(long id, String title, @Nullable String topicType, @Nullable String topicSource,
        String teacherName, int capacity, int remainingPlaces, int activeApplications, int applicationLimit,
        boolean applied, @Nullable ErrorCode unavailableReason) {

    static StudentTopicResponse of(StudentTopic topic) {
        return new StudentTopicResponse(topic.getId(), topic.getTitle(), topic.getTopicType(), topic.getTopicSource(),
                topic.getTeacherName(), topic.getCapacity(), topic.getRemainingPlaces(),
                topic.getActiveApplications(), topic.getApplicationLimit(), topic.isApplied(),
                topic.getUnavailableReason());
    }
}
