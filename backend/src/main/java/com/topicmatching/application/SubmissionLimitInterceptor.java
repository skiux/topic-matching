package com.topicmatching.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

import org.springframework.http.HttpMethod;
import org.springframework.security.core.Authentication;
import org.springframework.web.servlet.HandlerInterceptor;

import com.topicmatching.auth.CurrentUser;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * Limits how often an account may submit, withdraw and order its applications (decision 0019, item 10). The numbers
 * are kept in memory, because there is only one instance of the application (NFR-06).
 */
@RequiredArgsConstructor
class SubmissionLimitInterceptor implements HandlerInterceptor {

    private static final int MAX_REQUESTS = 30;
    private static final Duration PERIOD = Duration.ofMinutes(1);

    private final Clock clock;
    /** The times of the latest requests by user id, at most {@link #MAX_REQUESTS} of each. */
    private final Map<Long, Deque<Instant>> requests = new HashMap<>();

    /** Before the content of the request is read, see section 1.5 of {@code docs/design/state-machines.md}. */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!HttpMethod.GET.matches(request.getMethod()) && !add(userIdOf(request))) {
            throw new BusinessException(ErrorCode.RATE_LIMITED, "操作过于频繁，请在 1 分钟后重试");
        }
        return true;
    }

    /** Rejected requests count, too. Returns false if there have been too many before this one. */
    private synchronized boolean add(long userId) {
        Instant now = clock.instant();
        Deque<Instant> latest = requests.computeIfAbsent(userId, id -> new ArrayDeque<>());
        boolean allowed = latest.size() < MAX_REQUESTS
                || !now.isBefore(latest.removeFirst().plus(PERIOD));
        latest.addLast(now);
        return allowed;
    }

    private static long userIdOf(HttpServletRequest request) {
        return ((CurrentUser) ((Authentication) request.getUserPrincipal()).getPrincipal()).getId();
    }
}
