package com.topicmatching.application;

import java.util.List;

import org.jspecify.annotations.Nullable;

/** @param eligibleMajors the names of the majors that the topic is open to */
record StudentTopicDetailResponse(CurrentRoundResponse round, StudentTopicResponse topic,
        @Nullable String requirements, @Nullable String content, @Nullable String reviewComment,
        List<String> eligibleMajors, @Nullable String teacherTitle, @Nullable String teacherResearchArea,
        @Nullable String teacherContact) {

    static StudentTopicDetailResponse of(CurrentRoundResponse round, StudentTopic topic,
            List<String> eligibleMajors) {
        return new StudentTopicDetailResponse(round, StudentTopicResponse.of(topic), topic.getRequirements(),
                topic.getContent(), topic.getReviewComment(), eligibleMajors, topic.getTeacherTitle(),
                topic.getTeacherResearchArea(), topic.getTeacherContact());
    }
}
