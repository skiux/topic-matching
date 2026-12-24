package com.topicmatching.auth;

import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.stereotype.Component;

/** Refuses the login while the account is locked for the address, even with the right password (AC-47). */
@Component
class LockingAuthenticationProvider extends DaoAuthenticationProvider {

    private final LoginAttempts loginAttempts;

    LockingAuthenticationProvider(UserDetailsService userDetailsService, PasswordEncoder passwordEncoder,
            LoginAttempts loginAttempts) {
        super(userDetailsService);
        setPasswordEncoder(passwordEncoder);
        this.loginAttempts = loginAttempts;
    }

    @Override
    public Authentication authenticate(Authentication login) {
        String username = login.getName();
        String address = ((WebAuthenticationDetails) login.getDetails()).getRemoteAddress();
        // The same for an unknown user name (AC-83)
        if (!loginAttempts.begin(username, address)) {
            throw new LockedException("Too many failed logins");
        }
        try {
            Authentication user = super.authenticate(login);
            loginAttempts.forget(username, address);
            return user;
        } catch (InternalAuthenticationServiceException e) {
            loginAttempts.takeBack(username, address);
            throw e;
        }
    }
}
