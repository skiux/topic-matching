package com.topicmatching.allocation;

import java.time.Instant;

import com.topicmatching.allocation.algorithm.CanonicalJson;

import lombok.Getter;
import lombok.Setter;

/** One freeze of an allocation round: the input, the numbers of the plan and what has become of it. */
@Getter
@Setter
public class AllocationRun {

    private Long id;
    private long batchId;
    private long roundId;
    /** Counts the freezes of the round from 1 on. */
    private int runNo;
    private AllocationRunStatus status;

    private String algorithmVersion;
    private long seed;
    /** The canonical text, see {@link CanonicalJson}. */
    private String snapshotJson;
    private String inputSha256;
    private String snapshotSha256;

    private int poolSize;
    private int preferenceCount;
    private int randomCount;
    private int unassignedCount;

    private long triggeredBy;
    private Instant startedAt;
    private Instant finishedAt;
    private Long committedBy;
    private Instant committedAt;
    /** Null for the system. */
    private Long voidedBy;
    private Instant voidedAt;
    private String voidReason;
}
