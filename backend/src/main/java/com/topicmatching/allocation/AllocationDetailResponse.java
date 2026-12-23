package com.topicmatching.allocation;

import java.util.List;

import org.jspecify.annotations.Nullable;

import com.topicmatching.allocation.algorithm.AllocationDetail.MatchType;

/**
 * The result of one student and how it came about.
 *
 * @param sequenceNo       the student's place in the shuffled order, from 1 on
 * @param topicTitle       null, like the teacher, if there was no topic for the student
 * @param preferenceRank   the preference that has been met; null if none has
 * @param candidateCount   among how many topics the student's was drawn, 0 if there was none; null for a preference
 * @param drawnIndex       which of them was drawn, from 0 on, in the order of their ids; null if nothing was drawn
 * @param preferenceMisses the preferences that could not be met, in the student's order
 * @param changed          whether an administrator has changed the result since the run was committed
 */
record AllocationDetailResponse(int sequenceNo, long studentId, String studentNo, String studentName,
        String majorName, MatchType matchType, @Nullable String topicTitle, @Nullable String teacherName,
        @Nullable Integer preferenceRank, @Nullable Integer candidateCount, @Nullable Integer drawnIndex,
        List<PreferenceMissResponse> preferenceMisses, boolean changed) {

    static AllocationDetailResponse of(AllocationDetailView detail) {
        return new AllocationDetailResponse(detail.getSequenceNo(), detail.getStudentId(), detail.getStudentNo(),
                detail.getStudentName(), detail.getMajorName(), detail.getMatchType(), detail.getTopicTitle(),
                detail.getTeacherName(), detail.getPreferenceRank(), detail.getCandidateCount(),
                detail.getDrawnIndex(), PreferenceMissResponse.parse(detail.getPreferenceMisses()),
                detail.isChanged());
    }
}
