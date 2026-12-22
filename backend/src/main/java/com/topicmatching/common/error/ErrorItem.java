package com.topicmatching.common.error;

import org.jspecify.annotations.Nullable;

/**
 * One entry of the {@code errors} list in an error response.
 *
 * @param field  the request field or parameter the entry refers to; null if it is about the request as a whole
 * @param reason why it was rejected, in words the user can read
 */
public record ErrorItem(@Nullable String field, String reason) {
}
