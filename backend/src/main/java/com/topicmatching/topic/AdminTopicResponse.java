package com.topicmatching.topic;

record AdminTopicResponse(long batchId, long teacherId, String teacherNo, String teacherName,
        TopicResponse topic) {

    static AdminTopicResponse of(Topic topic) {
        return new AdminTopicResponse(topic.getBatchId(), topic.getTeacherId(), topic.getTeacherNo(),
                topic.getTeacherName(), TopicResponse.of(topic));
    }
}
