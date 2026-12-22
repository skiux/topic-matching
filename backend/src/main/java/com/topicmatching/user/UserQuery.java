package com.topicmatching.user;

/**
 * Selects accounts; a condition that is null is ignored.
 *
 * @param username a part of the user name
 */
public record UserQuery(Role role, String username) {
}
