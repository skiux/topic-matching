package com.topicmatching.user;

import java.time.Instant;

record UserResponse(long id, String username, Role role, boolean enabled, Instant createdAt) {

    static UserResponse of(SysUser user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getRole(), user.isEnabled(),
                user.getCreatedAt());
    }
}
