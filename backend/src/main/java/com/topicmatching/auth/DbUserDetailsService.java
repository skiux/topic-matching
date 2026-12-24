package com.topicmatching.auth;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import com.topicmatching.user.UserService;

import lombok.RequiredArgsConstructor;

/**
 * Loads accounts from the database for Spring Security, which rejects disabled ones. An unusual spelling of the name
 * that {@link LoginAttempts} would count separately is treated as unknown.
 */
@Service
@RequiredArgsConstructor
class DbUserDetailsService implements UserDetailsService {

    private final UserService userService;

    @Override
    public UserDetails loadUserByUsername(String username) {
        return userService.getByUsername(username)
                .filter(user -> LoginAttempts.areTheSame(user.getUsername(), username))
                .map(CurrentUser::new)
                .orElseThrow(() -> new UsernameNotFoundException("No such account"));
    }
}
