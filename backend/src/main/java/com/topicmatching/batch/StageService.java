package com.topicmatching.batch;

import java.time.Clock;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/**
 * Answers whether a stage is open: it is the current one and the present moment lies in its time window
 * (BR-02). A stage whose window is over stays the current one until the administrator goes on, but is not
 * open. For a write, ask after the batch has been locked; before that the answer can change at any time.
 */
@Service
@RequiredArgsConstructor
public class StageService {

    private final RoundMapper roundMapper;
    private final Clock clock;

    /**
     * The time window of the topic review from the start of the batch until the first round begins, which
     * publishes the topics (decision 0013, item 2); empty before and after that.
     */
    @Transactional(readOnly = true)
    public Optional<StageWindow> getTopicReview(long batchId) {
        return Optional.ofNullable(roundMapper.selectCurrentTopicReview(batchId));
    }

    /** Whether teachers can submit and change topics. */
    @Transactional(readOnly = true)
    public boolean isTopicReviewOpen(long batchId) {
        return isOpen(roundMapper.selectCurrentTopicReview(batchId));
    }

    /** The time window of the stage that the round is in; empty if there is no such stage or it has no window. */
    @Transactional(readOnly = true)
    public Optional<StageWindow> getCurrentStage(long roundId) {
        return Optional.ofNullable(roundMapper.selectCurrentStage(roundId));
    }

    /** Whether the stage that the round is in is open. */
    @Transactional(readOnly = true)
    public boolean isOpen(long roundId) {
        return isOpen(roundMapper.selectCurrentStage(roundId));
    }

    private boolean isOpen(StageWindow window) {
        return window != null && window.contains(clock.instant());
    }
}
