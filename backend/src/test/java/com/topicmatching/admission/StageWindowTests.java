package com.topicmatching.admission;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.convention.TestBean;

import com.topicmatching.batch.StageService;
import com.topicmatching.batch.StageWindow;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.support.SettableClock;

/** The first and the last moment of the stages: {@code start_at <= t < end_at} (BR-02). */
class StageWindowTests extends SelectionScenario {

    @TestBean
    private Clock clock;

    @Autowired
    private StageService stageService;

    static Clock clock() {
        return new SettableClock();
    }

    @Test
    @DisplayName("AC-55 ① 在 start_at 和 end_at 前 1 毫秒提交志愿被接受，在 end_at 被拒绝（STAGE_CLOSED）")
    void acceptsApplicationsInTheWindow() {
        testData.stage(roundId, "FILLING");
        long first = topic();
        long second = topic();
        long third = topic();

        at(window().startAt());
        applicationService.save(student, roundId, first, null);
        at(window().endAt().minusMillis(1));
        applicationService.save(student, roundId, second, null);
        at(window().endAt());
        assertRejected(ErrorCode.STAGE_CLOSED, () -> applicationService.save(student, roundId, third, null));

        assertThat(applications()).containsExactly("SUBMITTED", "SUBMITTED");
    }

    private StageWindow window() {
        return stageService.getCurrentStage(roundId).orElseThrow();
    }

    private void at(Instant time) {
        ((SettableClock) clock).set(time);
    }
}
