package com.topicmatching.batch;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

/** A started batch whose topic review begins at START: seven days, then three days of filling. */
@SpringBootTest
class StageServiceTests {

    private static final Instant START = Instant.parse("2027-03-01T01:00:00Z");
    private static final Instant REVIEW_END = START.plus(Duration.ofDays(7));
    private static final Instant FILLING_END = REVIEW_END.plus(Duration.ofDays(3));

    @Autowired
    private BatchService batchService;

    @Autowired
    private RoundMapper roundMapper;

    @Autowired
    private TestData testData;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long admin;
    private long batchId;
    private long roundId;

    @BeforeEach
    void createBatch() {
        databaseCleaner.clean();
        admin = testData.admin("root-admin");
        BatchDetails details = batchService.save("2027 届", 1, START, admin);
        batchId = details.batch().getId();
        roundId = details.schedule().rounds().get(0).getId();
    }

    @Test
    @DisplayName("BR-02 出题与审核期：批次开始后，在 [start_at, end_at) 内开放")
    void theTopicReviewIsOpenInItsWindow() {
        assertThat(at(START).isTopicReviewOpen(batchId)).as("draft").isFalse();

        // Earlier than planned
        Instant begun = batchService.start(batchId, admin).schedule().stages().get(0).startAt();

        assertThat(at(begun.minusMillis(1)).isTopicReviewOpen(batchId)).isFalse();
        assertThat(at(begun).isTopicReviewOpen(batchId)).isTrue();
        assertThat(at(REVIEW_END.minusMillis(1)).isTopicReviewOpen(batchId)).isTrue();
        assertThat(at(REVIEW_END).isTopicReviewOpen(batchId)).isFalse();
    }

    @Test
    @DisplayName("第一轮填报开始后，出题与审核期即使时间窗未过也不再开放")
    void theTopicReviewEndsWithTheFirstRound() {
        batchService.start(batchId, admin);
        testData.stage(roundId, "FILLING");

        assertThat(at(START).isTopicReviewOpen(batchId)).isFalse();
    }

    @Test
    @DisplayName("BR-02 轮次的阶段：须为当前阶段，且在 [start_at, end_at) 内")
    void aStageOfARoundIsOpenInItsWindow() {
        assertThat(at(REVIEW_END).isOpen(roundId)).as("not started").isFalse();

        testData.stage(roundId, "FILLING");

        assertThat(at(REVIEW_END.minusMillis(1)).isOpen(roundId)).isFalse();
        assertThat(at(REVIEW_END).isOpen(roundId)).isTrue();
        assertThat(at(FILLING_END.minusMillis(1)).isOpen(roundId)).isTrue();
        assertThat(at(FILLING_END).isOpen(roundId)).as("not advanced").isFalse();

        testData.stage(roundId, "CLOSED");
        assertThat(at(FILLING_END).isOpen(roundId)).as("without a window").isFalse();
    }

    private StageService at(Instant time) {
        return new StageService(roundMapper, Clock.fixed(time, ZoneOffset.UTC));
    }
}
