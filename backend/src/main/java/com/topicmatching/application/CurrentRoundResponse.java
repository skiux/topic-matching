package com.topicmatching.application;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

import com.topicmatching.batch.Stage;
import com.topicmatching.common.error.ErrorCode;

/**
 * The round that has started last, as one student sees it.
 *
 * @param stageEndAt         when the stage closes; null if it has no time window
 * @param activeApplications the student's own applications that count for the limit
 * @param unavailableReason  the error that every application would get at present; null if there is none
 */
record CurrentRoundResponse(long id, int roundNo, Stage stage, @Nullable Instant stageEndAt, int preferenceLimit,
        int activeApplications, @Nullable ErrorCode unavailableReason) {
}
