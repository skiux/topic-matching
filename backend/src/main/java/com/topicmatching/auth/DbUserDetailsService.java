package com.topicmatching.auth;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import com.topicmatching.user.UserService;

import lombok.RequiredArgsConstructor;

/** Loads accounts from the database for Spring Security, which rejects disabled ones. */
@Service
@RequiredArgsConstructor
class DbUserDetailsService implements UserDetailsService {

    private final UserService userService;

    @Override
    public UserDetails loadUserByUsername(String username) {
        return userService.getByUsername(username)
                .map(CurrentUser::new)
                .orElseThrow(() -> new UsernameNotFoundException("No such account"));
    }
}
