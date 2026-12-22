package com.topicmatching.auth;

import com.topicmatching.user.Role;

record CurrentUserResponse(String username, Role role) {

    static CurrentUserResponse of(CurrentUser user) {
        return new CurrentUserResponse(user.getUsername(), user.getRole());
    }
}
