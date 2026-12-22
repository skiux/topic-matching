package com.topicmatching.batch;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class Round {

    private long id;
    private long batchId;
    /** Null before the round starts. */
    private RoundStage stage;
    /** How many applications a student may have in this round. */
    private int preferenceLimit;

    /** Whether students can change their applications. */
    public boolean isFilling() {
        return stage == RoundStage.FILLING || stage == RoundStage.PREF_FILLING;
    }
}
