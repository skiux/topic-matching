package com.topicmatching.topic;

import java.util.List;

import org.jspecify.annotations.Nullable;

import com.topicmatching.batch.StageWindow;
import com.topicmatching.person.MajorResponse;

/**
 * What a teacher needs to maintain topics in a batch.
 *
 * @param editable         whether topics can be created, changed and submitted now
 * @param topicReview      the time window for that; null before the batch starts and once the topics have been
 *                         published. Until then they can be withdrawn, also after the window.
 * @param quota            how many students the teacher may take
 * @param quotaOccupied    how many of these places are taken
 * @param validCapacitySum the capacities of the topics that are pending review or approved, at most the quota
 * @param majors           the ones to choose from
 */
record TeacherTopicsResponse(boolean editable, @Nullable StageWindow topicReview, int quota, int quotaOccupied,
        long validCapacitySum, List<MajorResponse> majors, List<TopicResponse> topics) {
}
