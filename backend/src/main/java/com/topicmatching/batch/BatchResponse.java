package com.topicmatching.batch;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/**
 * @param currentStage null while the batch is not in progress
 * @param stageEndAt   null if the stage has no time window
 */
record BatchResponse(long id, String name, BatchStatus status, Instant createdAt, @Nullable StageRef currentStage,
        @Nullable Instant stageEndAt) {

    static BatchResponse of(BatchDetails details) {
        Batch batch = details.batch();
        return new BatchResponse(batch.getId(), batch.getName(), batch.getStatus(), batch.getCreatedAt(),
                details.currentStage(), details.stageEndAt());
    }
}
