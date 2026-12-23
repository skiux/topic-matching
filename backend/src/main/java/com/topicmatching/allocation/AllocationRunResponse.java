package com.topicmatching.allocation;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/**
 * @param runNo       counts the freezes of the round from 1 on
 * @param triggeredBy the user name of the administrator who has frozen the round, like the other two names
 * @param voidedBy    null for a run that the system has voided, because the data had changed
 */
record AllocationRunResponse(long id, long roundId, int runNo, AllocationRunStatus status, String algorithmVersion,
        long seed, String inputSha256, String snapshotSha256, int poolSize, int preferenceCount, int randomCount,
        int unassignedCount, String triggeredBy, Instant startedAt, Instant finishedAt, @Nullable String committedBy,
        @Nullable Instant committedAt, @Nullable String voidedBy, @Nullable Instant voidedAt,
        @Nullable String voidReason) {
}
