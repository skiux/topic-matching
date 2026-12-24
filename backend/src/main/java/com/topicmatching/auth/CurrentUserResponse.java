package com.topicmatching.auth;

import org.jspecify.annotations.Nullable;

import com.topicmatching.user.Role;

/** @param name of the student or teacher; null for administrators */
record CurrentUserResponse(String username, Role role, @Nullable String name) {

    static CurrentUserResponse of(CurrentUser user, String name) {
        return new CurrentUserResponse(user.getUsername(), user.getRole(), name);
    }
}
