package com.topicmatching.common.text;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Compares texts as the database does (utf8mb4_0900_ai_ci). */
public final class CollationKey {

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");

    private CollationKey() {
    }

    /**
     * Texts that the database regards as equal have the same key: its unique keys ignore case, accents and the
     * difference between full-width and half-width characters.
     */
    public static String of(String text) {
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFKD);
        return MARKS.matcher(decomposed).replaceAll("").toLowerCase(Locale.ROOT);
    }
}
