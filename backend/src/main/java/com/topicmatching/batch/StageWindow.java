package com.topicmatching.batch;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * The time window of a stage, half open: {@code startAt <= t < endAt}.
 *
 * @param roundNo null for the stage that belongs to the batch itself
 */
public record StageWindow(@Nullable Integer roundNo, @NotNull Stage stage, @NotNull Instant startAt,
        @NotNull Instant endAt) {

    StageRef ref() {
        return new StageRef(roundNo, stage);
    }

    boolean contains(Instant time) {
        return !time.isBefore(startAt) && time.isBefore(endAt);
    }

    /** The window if the stage is left at this moment: before its beginning, during it or after its end. */
    StageWindow endedAt(Instant time) {
        return new StageWindow(roundNo, stage, earlier(startAt, time), earlier(endAt, time));
    }

    private static Instant earlier(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    /** In the precision of the database, so that the window that has been checked is the one that is stored. */
    StageWindow inMilliseconds() {
        return new StageWindow(roundNo, stage, startAt.truncatedTo(ChronoUnit.MILLIS),
                endAt.truncatedTo(ChronoUnit.MILLIS));
    }
}
