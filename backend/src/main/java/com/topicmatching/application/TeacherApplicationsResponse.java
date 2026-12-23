package com.topicmatching.application;

import java.time.Instant;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.topicmatching.batch.Stage;
import com.topicmatching.common.web.PageResult;

/**
 * The applications for the topics of a teacher and the places that are left.
 *
 * @param round         the round that has started last; null before the first one starts
 * @param quota         how many students the teacher may take
 * @param quotaOccupied how many of these places are taken
 */
record TeacherApplicationsResponse(@Nullable ProcessedRoundResponse round, int quota, int quotaOccupied,
        List<OwnTopicResponse> topics, PageResult<TeacherApplicationResponse> applications) {

    /**
     * @param stageEndAt    when the stage closes; null if it has no time window
     * @param processedRank the rank of the applications that are decided on in this stage; 0 for none
     * @param open          whether the teacher can decide on them at present
     */
    record ProcessedRoundResponse(int roundNo, Stage stage, @Nullable Instant stageEndAt, int processedRank,
            boolean open) {
    }

    /** A published topic of the teacher. */
    record OwnTopicResponse(long id, String title, int capacity, int occupied) {
    }
}
