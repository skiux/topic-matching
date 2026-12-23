package com.topicmatching.application;

import org.springdoc.core.annotations.ParameterObject;

import jakarta.validation.constraints.NotNull;

/**
 * @param topicId       one of the teacher's topics; null for all of them
 * @param decidableOnly only the applications of the present processing stage that have not been decided on; false
 *                      by default
 */
@ParameterObject
public record TeacherApplicationQuery(@NotNull Long batchId, Long topicId, Boolean decidableOnly) {

    public TeacherApplicationQuery {
        decidableOnly = Boolean.TRUE.equals(decidableOnly);
    }
}
