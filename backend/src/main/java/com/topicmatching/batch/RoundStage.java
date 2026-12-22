package com.topicmatching.batch;

/** The stages of dual selection rounds, then those of the allocation round (docs/design/state-machines.md). */
public enum RoundStage {

    FILLING,
    PROCESSING_1,
    PROCESSING_2,
    PROCESSING_3,
    CONFIRMING,
    CLOSED,

    PREF_FILLING,
    PREF_CLOSED,
    FROZEN,
    COMMITTED,
    SKIPPED
}
