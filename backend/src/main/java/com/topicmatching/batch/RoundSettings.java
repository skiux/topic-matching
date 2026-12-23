package com.topicmatching.batch;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * What an administrator configures for a round besides the time windows.
 *
 * @param preferenceLimit         applications per student; also the number of processing stages of a dual
 *                                selection round
 * @param defaultApplicationLimit applications per topic; null, for the allocation round only, stands for the
 *                                number of participants when it starts (decision 0020)
 */
public record RoundSettings(@NotNull @Min(1) @Max(Round.MAX_PREFERENCE_LIMIT) Integer preferenceLimit,
        @Nullable @Min(1) Integer defaultApplicationLimit) {
}
