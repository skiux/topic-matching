package com.topicmatching.common.error;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * One entry of the {@code errors} list in an error response.
 *
 * @param row    the row of an imported file, counted from 1 like Excel does; left out of the response if there is none
 * @param field  the request field, parameter or column the entry refers to; null if it is about the request or the
 *               file as a whole
 * @param reason why it was rejected, in words the user can read
 */
public record ErrorItem(@Nullable @JsonInclude(JsonInclude.Include.NON_NULL) Integer row, @Nullable String field,
        String reason) {

    public ErrorItem(@Nullable String field, String reason) {
        this(null, field, reason);
    }
}
