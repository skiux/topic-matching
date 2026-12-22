package com.topicmatching.common.web;

import java.util.List;
import java.util.function.Function;

/**
 * One page of a list.
 *
 * @param total the number of items on all pages
 */
public record PageResult<T>(List<T> items, long total) {

    /** For controllers, which turn entities into response objects. */
    public <R> PageResult<R> map(Function<T, R> mapper) {
        return new PageResult<>(items.stream().map(mapper).toList(), total);
    }
}
