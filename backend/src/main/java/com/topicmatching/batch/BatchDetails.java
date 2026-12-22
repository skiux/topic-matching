package com.topicmatching.batch;

/** A batch with its rounds and time windows. */
record BatchDetails(Batch batch, BatchSchedule schedule) {

    /**
     * The review of the topics or the stage of the round that has started last, even if that round is closed;
     * null while the batch is not in progress.
     */
    StageRef currentStage() {
        if (batch.getStatus() != BatchStatus.IN_PROGRESS) {
            return null;
        }
        return schedule.rounds().stream().filter(Round::hasStarted).reduce((earlier, later) -> later)
                .map(round -> new StageRef(round.getRoundNo(), round.getStage()))
                .orElse(new StageRef(null, Stage.TOPIC_REVIEW));
    }
}
