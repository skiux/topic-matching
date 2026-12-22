package com.topicmatching.user;

import java.security.SecureRandom;
import java.util.stream.Collectors;

/** Generates the passwords that are handed out on paper (decision 0014, item 6). */
public final class PasswordGenerator {

    /** Without i, l, o, 0 and 1, which look alike, and without capitals, which can look like small letters. */
    static final String CHARACTERS = "abcdefghjkmnpqrstuvwxyz23456789";

    /** About 69 bits. */
    static final int LENGTH = 14;

    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordGenerator() {
    }

    public static String generate() {
        return RANDOM.ints(LENGTH, 0, CHARACTERS.length())
                .mapToObj(index -> String.valueOf(CHARACTERS.charAt(index)))
                .collect(Collectors.joining());
    }
}
