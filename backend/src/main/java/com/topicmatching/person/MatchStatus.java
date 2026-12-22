package com.topicmatching.person;

/** Where a participant stands in a batch (docs/design/state-machines.md, section 4). */
public enum MatchStatus {

    UNMATCHED,
    /** Has a pending or effective admission. */
    MATCHED,
    /** In the pool of a frozen allocation. */
    ALLOCATING,
    /** Left over after the allocation; the administrator assigns a topic by hand. */
    MANUAL,
    /** Does not take part any more. */
    EXCLUDED
}
