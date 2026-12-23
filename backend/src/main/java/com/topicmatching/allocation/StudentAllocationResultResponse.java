package com.topicmatching.allocation;

import java.util.List;

import org.jspecify.annotations.Nullable;

import com.topicmatching.allocation.algorithm.AllocationDetail.MatchType;

/**
 * What the allocation has given the student. An administrator can have changed the admission since then.
 *
 * @param sequenceNo       the student's place in the shuffled order, from 1 on
 * @param topicTitle       null, like the teacher, if there was no topic left when it was the student's turn
 * @param preferenceRank   the preference that has been met; null if none has
 * @param preferenceMisses the preferences that could not be met, in the student's order
 */
record StudentAllocationResultResponse(int sequenceNo, MatchType matchType, @Nullable String topicTitle,
        @Nullable String teacherName, @Nullable Integer preferenceRank,
        List<PreferenceMissResponse> preferenceMisses) {

    static StudentAllocationResultResponse of(AllocationDetailView detail) {
        return new StudentAllocationResultResponse(detail.getSequenceNo(), detail.getMatchType(),
                detail.getTopicTitle(), detail.getTeacherName(), detail.getPreferenceRank(),
                PreferenceMissResponse.parse(detail.getPreferenceMisses()));
    }
}
