package com.topicmatching.user;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class UserService {

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    /** Finds an account by user name, ignoring case as the unique key does. */
    @Transactional(readOnly = true)
    public Optional<SysUser> getByUsername(String username) {
        return Optional.ofNullable(userMapper.selectByUsername(username));
    }

    @Transactional(readOnly = true)
    public int countByRole(Role role) {
        return userMapper.countByRole(role);
    }

    /** Creates an enabled account. */
    @Transactional
    public SysUser save(String username, String password, Role role) {
        Instant now = clock.instant();
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setRole(role);
        user.setEnabled(true);
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        userMapper.insert(user);
        return user;
    }
}
