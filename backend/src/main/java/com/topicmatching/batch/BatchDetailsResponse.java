package com.topicmatching.batch;

import java.time.Instant;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * @param currentStage null while the batch is not in progress
 * @param stages       the time windows; stages without one are not listed
 */
record BatchDetailsResponse(long id, String name, BatchStatus status, Instant createdAt,
        @Nullable StageRef currentStage, List<RoundResponse> rounds, List<StageWindow> stages) {

    /** @param stage null before the round starts */
    record RoundResponse(long id, int roundNo, RoundType type, RoundStatus status, @Nullable Stage stage,
            int preferenceLimit, @Nullable Integer defaultApplicationLimit) {

        static RoundResponse of(Round round) {
            return new RoundResponse(round.getId(), round.getRoundNo(), round.getRoundType(), round.getStatus(),
                    round.getStage(), round.getPreferenceLimit(), round.getDefaultApplicationLimit());
        }
    }

    static BatchDetailsResponse of(BatchDetails details) {
        Batch batch = details.batch();
        return new BatchDetailsResponse(batch.getId(), batch.getName(), batch.getStatus(), batch.getCreatedAt(),
                details.currentStage(), details.schedule().rounds().stream().map(RoundResponse::of).toList(),
                details.schedule().stages());
    }
}
