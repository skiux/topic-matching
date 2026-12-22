package com.topicmatching.user;

import java.time.Instant;

import lombok.Getter;
import lombok.Setter;

/** An account. It has no {@code toString}, so the password hash cannot end up in a log by accident. */
@Getter
@Setter
public class SysUser {

    private Long id;
    private String username;
    private String passwordHash;
    private Role role;
    private boolean enabled;
    /** The administrator who disabled the account. */
    private Long disabledBy;
    private Instant createdAt;
    private Instant updatedAt;
}
