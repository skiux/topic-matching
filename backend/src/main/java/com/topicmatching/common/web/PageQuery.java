package com.topicmatching.common.web;

import org.springdoc.core.annotations.ParameterObject;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * The query parameters of a list that is returned in pages: a controller method takes {@code @Valid PageQuery},
 * the SQL ends with {@code LIMIT #{page.size} OFFSET #{page.offset}}.
 *
 * @param page counted from 1; the first one by default
 * @param size items per page; {@value #DEFAULT_SIZE} by default
 */
@ParameterObject
public record PageQuery(@Min(1) Integer page, @Min(1) @Max(MAX_SIZE) Integer size) {

    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 100;

    public PageQuery {
        page = page == null ? 1 : page;
        size = size == null ? DEFAULT_SIZE : size;
    }

    public long offset() {
        return (page - 1L) * size;
    }
}
