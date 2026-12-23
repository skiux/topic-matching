package com.topicmatching.batch;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface RoundMapper {

    Round selectById(long id);

    /** In their order. */
    List<Round> selectByBatch(long batchId);

    /** The round that has started last. */
    Round selectCurrent(long batchId);

    boolean selectRoundInProgress(long batchId);

    boolean selectAllocationClosed(long batchId);

    boolean selectAllocationFrozen(long batchId);

    /** Inserts a round that has not started and sets its generated id. */
    int insert(@Param("batchId") long batchId, @Param("round") Round round);

    /** Stores the number and the settings, not the progress. */
    int update(Round round);

    /** Stores the status and the stage. */
    int updateProgress(Round round);

    int delete(long id);

    /** The time windows of the batch and its rounds in the order of the stages. */
    List<StageWindow> selectStages(long batchId);

    /** Null if the batch is not in this stage: not started, or the first round has begun. */
    StageWindow selectCurrentTopicReview(long batchId);

    /** Null if the round is in no stage or in one without a time window. */
    StageWindow selectCurrentStage(long roundId);

    int insertStage(@Param("batchId") long batchId, @Param("window") StageWindow window);

    int deleteStages(long batchId);

    /** Replaces all time windows of the batch. */
    default void updateStages(long batchId, List<StageWindow> windows) {
        deleteStages(batchId);
        windows.forEach(window -> insertStage(batchId, window));
    }
}
