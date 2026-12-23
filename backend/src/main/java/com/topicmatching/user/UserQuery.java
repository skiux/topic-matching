package com.topicmatching.user;

import org.springdoc.core.annotations.ParameterObject;

/**
 * Selects accounts; a condition that is null is ignored.
 *
 * @param username a part of the user name
 */
@ParameterObject
public record UserQuery(Role role, String username) {
}
