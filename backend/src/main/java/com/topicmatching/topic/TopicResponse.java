package com.topicmatching.topic;

import java.util.List;

import org.jspecify.annotations.Nullable;

import com.topicmatching.person.MajorResponse;

record TopicResponse(long id, String title, @Nullable String requirements, @Nullable String topicType,
        @Nullable String topicSource, @Nullable String content, List<MajorResponse> eligibleMajors, int capacity,
        int occupied, ReviewStatus reviewStatus, @Nullable String reviewComment) {

    static TopicResponse of(Topic topic) {
        return new TopicResponse(topic.getId(), topic.getTitle(), topic.getRequirements(), topic.getTopicType(),
                topic.getTopicSource(), topic.getContent(),
                topic.getEligibleMajors().stream().map(MajorResponse::of).toList(), topic.getCapacity(),
                topic.getOccupied(), topic.getReviewStatus(), topic.getReviewComment());
    }
}
