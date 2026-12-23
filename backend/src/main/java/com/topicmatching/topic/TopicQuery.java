package com.topicmatching.topic;

import org.springdoc.core.annotations.ParameterObject;

import jakarta.validation.constraints.NotNull;

/**
 * Selects topics of a batch; a condition that is null is ignored.
 *
 * @param status  null for all topics that have not been withdrawn
 * @param keyword a part of the title or of the teacher's number or name
 */
@ParameterObject
record TopicQuery(@NotNull Long batchId, ReviewStatus status, Long teacherId, String keyword) {
}
