package com.topicmatching.auth;

import java.time.Instant;
import java.util.List;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

import com.topicmatching.user.Role;
import com.topicmatching.user.SysUser;

import lombok.Getter;

/**
 * The logged-in user, kept in the session. Controllers receive it with {@code @AuthenticationPrincipal};
 * the user's identity is never read from the request itself.
 */
@Getter
public class CurrentUser extends User {

    private final long id;
    private final Role role;
    /** When the account was last changed before the login. */
    private final Instant updatedAt;

    CurrentUser(SysUser user) {
        super(user.getUsername(), user.getPasswordHash(), user.isEnabled(), true, true, true,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole())));
        this.id = user.getId();
        this.role = user.getRole();
        this.updatedAt = user.getUpdatedAt();
    }
}
