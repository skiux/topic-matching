package com.topicmatching.auth;

import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.stereotype.Service;

import com.topicmatching.user.SysUser;

import lombok.RequiredArgsConstructor;

/** The sessions of the logged-in users, which exist in the memory of this server only (NFR-06). */
@Service
@RequiredArgsConstructor
public class SessionService {

    private final SessionRegistry sessionRegistry;

    /**
     * Ends all sessions of an account: the next request of each is answered with 401. Call it after the change
     * to the account has been committed. A login that is under way at that moment is stopped by
     * {@link SecurityResponses#loginSucceeded}.
     */
    public void endAll(SysUser user) {
        // The registry finds the sessions because principals with the same user name are equal
        sessionRegistry.getAllSessions(new CurrentUser(user), false).forEach(SessionInformation::expireNow);
    }
}
