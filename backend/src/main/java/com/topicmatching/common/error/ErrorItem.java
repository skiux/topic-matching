package com.topicmatching.common.error;

/**
 * One entry of the {@code errors} list in an error response.
 *
 * @param field  the request field or parameter the entry refers to; null if it is about the request as a whole
 * @param reason why it was rejected, in words the user can read
 */
public record ErrorItem(String field, String reason) {
}
