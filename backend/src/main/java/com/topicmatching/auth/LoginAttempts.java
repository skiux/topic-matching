package com.topicmatching.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.topicmatching.common.text.CollationKey;

import lombok.RequiredArgsConstructor;

/**
 * Locks an account for an address after repeated failed logins (decision 0019, item 16). The numbers are kept in
 * memory, because there is only one instance of the application (NFR-06).
 */
@Component
@RequiredArgsConstructor
class LoginAttempts {

    private static final int MAX_FAILURES = 5;
    /** How long the lock lasts; also after how long without another attempt the failures are forgotten. */
    static final Duration DURATION = Duration.ofMinutes(15);
    /** The longest user name in the database; a much longer text would only fill the memory. */
    private static final int MAX_USERNAME_LENGTH = 50;

    private final Clock clock;
    private final Map<Source, Attempts> attempts = new HashMap<>();

    /** @param username the key of the entered name, whether there is such an account or not (AC-83) */
    private record Source(String username, String address) {

        static Source of(String username, String address) {
            return new Source(keyOf(username), address);
        }
    }

    private record Attempts(int failures, Instant last) {
    }

    /**
     * Whether the two spellings share a counter. An account must accept no others: the database regards more of them
     * as equal, for example with zero width spaces, and each of these would allow more attempts.
     */
    static boolean areTheSame(String username, String other) {
        return keyOf(username).equals(keyOf(other));
    }

    private static String keyOf(String username) {
        return CollationKey.of(username.substring(0, Math.min(username.length(), MAX_USERNAME_LENGTH)));
    }

    /**
     * Counts an attempt before the password is checked, as a failure for the time being, so that many attempts at the
     * same moment do not get around the limit.
     *
     * @return false if the account is locked for this address; such an attempt does not count
     */
    synchronized boolean begin(String username, String address) {
        Instant now = clock.instant();
        attempts.values().removeIf(earlier -> !now.isBefore(earlier.last().plus(DURATION)));
        Source source = Source.of(username, address);
        int failures = attempts.containsKey(source) ? attempts.get(source).failures() : 0;
        if (failures == MAX_FAILURES) {
            return false;
        }
        attempts.put(source, new Attempts(failures + 1, now));
        return true;
    }

    /** The login has succeeded, so the failures before it no longer count. */
    synchronized void forget(String username, String address) {
        attempts.remove(Source.of(username, address));
    }

    /** The password could not be checked, so the attempt was no failure of the user. */
    synchronized void takeBack(String username, String address) {
        attempts.computeIfPresent(Source.of(username, address), (source, present) ->
                new Attempts(present.failures() - 1, present.last()));
    }
}
