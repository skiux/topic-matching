package com.topicmatching.batch;

import java.time.Clock;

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

    /** Whether teachers can submit and change topics. */
    @Transactional(readOnly = true)
    public boolean isTopicReviewOpen(long batchId) {
        return isOpen(roundMapper.selectCurrentTopicReview(batchId));
    }

    /** @param stage a stage with a time window */
    @Transactional(readOnly = true)
    public boolean isOpen(long roundId, Stage stage) {
        return isOpen(roundMapper.selectCurrentStage(roundId, stage));
    }

    private boolean isOpen(StageWindow window) {
        return window != null && window.contains(clock.instant());
    }
}
