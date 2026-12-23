package com.topicmatching.application;

import org.springdoc.core.annotations.ParameterObject;

import jakarta.validation.constraints.NotNull;

/**
 * @param keyword       a part of the title or of the teacher's name; null for all topics
 * @param availableOnly leaves out the topics that the student cannot apply for; false by default
 */
@ParameterObject
public record StudentTopicQuery(@NotNull Long batchId, String keyword, Boolean availableOnly) {

    public StudentTopicQuery {
        availableOnly = Boolean.TRUE.equals(availableOnly);
    }
}
