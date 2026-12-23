package com.topicmatching.allocation;

/** What has become of a run; the last two are final (docs/design/state-machines.md, section 9). */
public enum AllocationRunStatus {

    PLANNED,
    COMMITTED,
    VOIDED
}
