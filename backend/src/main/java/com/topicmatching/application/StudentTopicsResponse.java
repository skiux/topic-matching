package com.topicmatching.application;

import org.jspecify.annotations.Nullable;

import com.topicmatching.batch.Stage;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.web.PageResult;

/** @param round the round that has started last; null before the first one, while no topic is published */
record StudentTopicsResponse(@Nullable CurrentRoundResponse round, PageResult<StudentTopicResponse> topics) {

    /**
     * @param activeApplications the student's own applications that count for the limit
     * @param unavailableReason  the error that every application would get at present; null if there is none
     */
    record CurrentRoundResponse(long id, int roundNo, Stage stage, int preferenceLimit, int activeApplications,
            @Nullable ErrorCode unavailableReason) {
    }
}
