package com.topicmatching.quota;

import java.util.List;

import org.jspecify.annotations.Nullable;

import com.topicmatching.batch.RoundType;

/**
 * @param majors empty unless the topic is approved, because only then its quotas are in force
 * @param rounds all rounds of the batch
 */
record TopicQuotasResponse(long topicId, int capacity, int occupied, List<MajorQuotaResponse> majors,
        List<RoundLimitResponse> rounds) {

    record MajorQuotaResponse(long majorId, String majorName, int calculatedQuota, @Nullable Integer overrideQuota,
            @Nullable String overrideReason, int effectiveQuota, int occupied) {
    }

    /** @param applicationLimit null while the topic has no limit in the round */
    record RoundLimitResponse(long roundId, int roundNo, RoundType type, @Nullable Integer applicationLimit,
            int activeCount) {
    }
}
