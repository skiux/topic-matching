package com.topicmatching.topic;

record TopicSummaryResponse(long id, String title, long teacherId, String teacherNo, String teacherName,
        int capacity, int occupied, ReviewStatus reviewStatus) {

    static TopicSummaryResponse of(Topic topic) {
        return new TopicSummaryResponse(topic.getId(), topic.getTitle(), topic.getTeacherId(), topic.getTeacherNo(),
                topic.getTeacherName(), topic.getCapacity(), topic.getOccupied(), topic.getReviewStatus());
    }
}
