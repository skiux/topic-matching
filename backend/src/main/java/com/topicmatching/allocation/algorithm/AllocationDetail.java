package com.topicmatching.allocation.algorithm;

/**
 * The result of one student (docs/design/allocation.md, section 4.3). Values that do not apply to the match type are
 * null; preferenceMisses is empty when no preference was missed.
 */
public record AllocationDetail(
        int sequenceNo,
        long studentId,
        long majorId,
        MatchType matchType,
        Long topicId,
        Long teacherId,
        Integer preferenceRank,
        Long applicationId,
        Integer candidateCount,
        Integer drawnIndex,
        String preferenceMisses,
        String unmatchedReasonCode) {

    public static final String NO_ASSIGNABLE_TOPIC = "NO_ASSIGNABLE_TOPIC";

    public enum MatchType {

        ALLOCATION_PREFERENCE,
        ALLOCATION_RANDOM,
        UNASSIGNED
    }

    /** Why a preference could not be met (section 2.5). */
    public enum MissReason {

        NOT_ASSIGNABLE,
        TOPIC_FULL,
        MAJOR_QUOTA_FULL
    }
}
