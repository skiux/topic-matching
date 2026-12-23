package com.topicmatching.batch;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class Round {

    /** Applications per topic in the first round (BR-10). */
    public static final int MAX_FIRST_APPLICATION_LIMIT = 6;
    /** Applications per student in a round (BR-10). */
    public static final int MAX_PREFERENCE_LIMIT = 3;

    private Long id;
    private long batchId;
    private int roundNo;
    private RoundType roundType;
    private RoundStatus status = RoundStatus.NOT_STARTED;
    /** Null before the round starts. */
    private Stage stage;
    /** The administrator who brought the round into this stage; null for the system. */
    private Long stageChangedBy;
    /** How many applications a student may have in this round. */
    private int preferenceLimit;
    /** How many applications a topic may have unless it has a limit of its own; null for the size of the pool. */
    private Integer defaultApplicationLimit;

    /** Whether students can change their applications. */
    public boolean isFilling() {
        return stage == Stage.FILLING || stage == Stage.PREF_FILLING;
    }

    boolean hasStarted() {
        return stage != null;
    }

    /** Whether one of the stages of this round is over or going on. */
    public boolean hasBegun(Stage other) {
        return hasStarted() && stage.compareTo(other) >= 0;
    }

    RoundSettings settings() {
        return new RoundSettings(preferenceLimit, defaultApplicationLimit);
    }
}
