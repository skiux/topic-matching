package com.topicmatching.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.support.ConcurrentTest;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.Race;
import com.topicmatching.support.TestData;

/** A draft from the template with two dual selection rounds. */
@SpringBootTest
class BatchServiceTests {

    private static final Instant START = Instant.parse("2027-03-01T01:00:00Z");
    private static final RoundSettings DUAL = new RoundSettings(3, 6);
    private static final RoundSettings ALLOCATION = new RoundSettings(3, null);

    @Autowired
    private BatchService batchService;

    @Autowired
    private BatchMapper batchMapper;

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private Clock clock;

    private long admin;
    private long otherAdmin;
    private long batchId;

    @BeforeEach
    void createDraft() {
        databaseCleaner.clean();
        admin = testData.admin("root-admin");
        otherAdmin = testData.admin("other-admin");
        batchId = batchService.save("2027 届", 2, START, admin).batch().getId();
    }

    @Test
    @DisplayName("AC-01 按模板创建的批次为草稿，读出的轮次和时间窗与模板一致，写入流水")
    void createsADraft() {
        BatchDetails details = batchService.get(batchId);

        assertThat(details.batch().getStatus()).isEqualTo(BatchStatus.DRAFT);
        assertThat(details.currentStage()).isNull();
        assertThat(details.schedule().state()).isEqualTo(BatchSchedule.create(2, START).state());
        assertThat(details.schedule().rounds()).allMatch(round -> round.getStatus() == RoundStatus.NOT_STARTED);
        assertThat(testData.operationLogs()).singleElement().asString()
                .startsWith("CREATE_BATCH BATCH " + batchId + " by root-admin -> ")
                .contains("\"status\": \"DRAFT\"", "\"startAt\": \"2027-03-01T01:00:00Z\"");
    }

    @Test
    @DisplayName("修改双选轮数：保留的轮次和调剂轮 ID 不变，序号连续；没有变化时不写流水")
    void changesTheNumberOfRounds() {
        List<Long> ids = roundIds();

        update(List.of(DUAL, DUAL, DUAL));
        assertThat(roundIds()).hasSize(4).startsWith(ids.get(0), ids.get(1)).endsWith(ids.get(2));

        update(List.of(DUAL));
        assertThat(roundIds()).containsExactly(ids.get(0), ids.get(2));
        assertThat(batchService.get(batchId).schedule().state()).isEqualTo(BatchSchedule.create(1, START).state());

        int entries = testData.operationLogs().size();
        update(List.of(DUAL));
        assertThat(testData.operationLogs()).hasSize(entries);
    }

    @Test
    @DisplayName("AC-58 ③④ 批次开始后、第一轮填报开始前修改 K：分段和时间窗重新生成，流水记录前后的值")
    void changesThePreferenceLimitOfAStartedBatch() {
        batchService.start(batchId, admin);
        List<StageWindow> original = batchService.get(batchId).schedule().stages();

        update(List.of(new RoundSettings(2, 6), DUAL));

        BatchSchedule changed = batchService.get(batchId).schedule();
        assertThat(changed.rounds().get(0).getPreferenceLimit()).isEqualTo(2);
        assertThat(changed.stages()).filteredOn(window -> Integer.valueOf(1).equals(window.roundNo()))
                .extracting(StageWindow::stage)
                .containsExactly(Stage.FILLING, Stage.PROCESSING_1, Stage.PROCESSING_2, Stage.CONFIRMING);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT CONCAT_WS(' ',
                                 before_state->'$.rounds[0].preferenceLimit', JSON_LENGTH(before_state->'$.stages'),
                                 after_state->'$.rounds[0].preferenceLimit', JSON_LENGTH(after_state->'$.stages'))
                FROM operation_log WHERE action = 'UPDATE_ROUNDS'
                """, String.class)).isEqualTo("3 12 2 11");

        update(List.of(DUAL, DUAL));
        assertThat(batchService.get(batchId).schedule().stages()).isEqualTo(original);
    }

    @Test
    @DisplayName("已有通过的题目时修改轮次：新增的轮补齐选报限额，删除的轮连同限额删除，逐题调整过的上限不变")
    void keepsTheApplicationLimitsInStep() {
        long teacherId = testData.teacher("T001");
        long majorId = testData.major("计算机");
        long topic = testData.topic(batchId, teacherId, 1, majorId);
        long adjusted = testData.topic(batchId, teacherId, 1, majorId);
        long draft = testData.topic(batchId, teacherId, 1, majorId);
        jdbcTemplate.update("DELETE FROM round_topic_limit WHERE topic_id = ?", draft);
        jdbcTemplate.update("UPDATE topic SET review_status = 'DRAFT' WHERE id = ?", draft);
        jdbcTemplate.update("UPDATE round_topic_limit SET application_limit = 2 WHERE topic_id = ?", adjusted);

        update(List.of(new RoundSettings(3, 5), DUAL, new RoundSettings(3, 8)), new RoundSettings(3, 40));
        assertThat(limitsOf(topic)).containsExactly("1 5", "2 6", "3 8", "4 40");
        assertThat(limitsOf(adjusted)).containsExactly("1 2", "2 2", "3 8", "4 40");
        assertThat(limitsOf(draft)).isEmpty();

        jdbcTemplate.update("UPDATE round_topic_limit SET application_limit = 30 WHERE topic_id = ?"
                + " AND application_limit = 40", adjusted);
        update(List.of(new RoundSettings(3, 5)), ALLOCATION);
        assertThat(limitsOf(topic)).containsExactly("1 5");
        assertThat(limitsOf(adjusted)).containsExactly("1 2", "2 30");
    }

    @Test
    @DisplayName("BR-02 第一轮填报开始后修改双选轮数或该轮的 K：STAGE_CLOSED，数据不变；第二轮仍可修改")
    void refusesToChangeWhatIsFrozen() {
        batchService.start(batchId, admin);
        testData.stage(roundIds().get(0), "FILLING");

        assertRejected(ErrorCode.STAGE_CLOSED, () -> update(List.of(DUAL)));
        assertRejected(ErrorCode.STAGE_CLOSED, () -> update(List.of(new RoundSettings(2, 6), DUAL)));

        update(List.of(DUAL, new RoundSettings(1, 9)));
        BatchDetails details = batchService.get(batchId);
        assertThat(details.schedule().rounds().get(1).settings()).isEqualTo(new RoundSettings(1, 9));
        assertThat(details.currentStage()).isEqualTo(new StageRef(1, Stage.FILLING));
    }

    @Test
    @DisplayName("批次已结束时修改轮次：STAGE_CLOSED；参数有误时先返回 VALIDATION_FAILED")
    void refusesToChangeAClosedBatch() {
        jdbcTemplate.update("UPDATE selection_batch SET status = 'CLOSED'");

        assertRejected(ErrorCode.STAGE_CLOSED, () -> update(List.of(DUAL)));
        assertRejected(ErrorCode.VALIDATION_FAILED, () -> update(List.of(new RoundSettings(3, 7))));
    }

    @Test
    @DisplayName("AC-32 BAT-1 启动草稿：批次进行中，当前为出题与审核期，写一条流水；同一管理员重复启动不再写入")
    void startsADraft() {
        batchId = batchService.save("2026 届", 2, clock.instant(), admin).batch().getId();
        batchService.start(batchId, admin);
        Object started = testData.businessRows();

        assertThat(batchService.get(batchId).batch().getStatus()).isEqualTo(BatchStatus.IN_PROGRESS);
        assertThat(batchService.get(batchId).currentStage()).isEqualTo(new StageRef(null, Stage.TOPIC_REVIEW));
        assertThat(testData.operationLogs()).last().asString().isEqualTo("START_BATCH BATCH " + batchId
                + " by root-admin {\"status\": \"DRAFT\"} -> {\"status\": \"IN_PROGRESS\"}");

        assertThat(batchService.start(batchId, admin).batch().getStatus()).isEqualTo(BatchStatus.IN_PROGRESS);
        assertThat(testData.businessRows()).isEqualTo(started);
    }

    @Test
    @DisplayName("FR-01 出题与审核期随启动开始：早于原定时间启动时，它的开始时间改为启动的时间，其余时间不变，流水记录前后的时间窗")
    void beginsTheReviewWithTheStart() {
        Instant before = clock.instant();
        Instant plannedStart = before.plus(Duration.ofDays(7));
        batchId = batchService.save("2026 届", 2, plannedStart, admin).batch().getId();
        List<StageWindow> planned = batchService.get(batchId).schedule().stages();

        BatchDetails started = batchService.start(batchId, admin);

        List<StageWindow> stages = batchService.get(batchId).schedule().stages();
        assertThat(started.schedule().stages()).isEqualTo(stages);
        assertThat(stages.get(0).startAt()).isBetween(before, clock.instant());
        assertThat(stages.get(0).endAt()).isEqualTo(planned.get(0).endAt());
        assertThat(stages.subList(1, stages.size())).isEqualTo(planned.subList(1, planned.size()));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT CONCAT_WS(' ', before_state->>'$.stages[0].startAt', after_state->>'$.stages[0].startAt')
                FROM operation_log WHERE action = 'START_BATCH'
                """, String.class)).isEqualTo(plannedStart + " " + stages.get(0).startAt());
    }

    @Test
    @DisplayName("AC-32 BAT-1 他人已启动：INVALID_STATE_TRANSITION；批次已结束：STAGE_CLOSED")
    void startsABatchOnlyOnce() {
        batchService.start(batchId, admin);
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> batchService.start(batchId, otherAdmin));

        jdbcTemplate.update("UPDATE selection_batch SET status = 'CLOSED'");
        assertRejected(ErrorCode.STAGE_CLOSED, () -> batchService.start(batchId, admin));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "DELETE FROM batch_stage",
        "DELETE FROM round_stage WHERE stage_type = 'PROCESSING_2'",
        "UPDATE round_stage SET start_at = end_at WHERE stage_type = 'CONFIRMING'",
        "UPDATE batch_stage SET end_at = end_at + INTERVAL 1 SECOND",
        "UPDATE selection_round SET round_type = 'DUAL_SELECTION', default_application_limit = 6",
        "UPDATE selection_round SET default_application_limit = 7 WHERE round_no = 1"
    })
    @DisplayName("AC-01、AC-32 BAT-1 结构或时间窗无效：启动返回 VALIDATION_FAILED，批次仍为草稿")
    void refusesToStartAnInvalidBatch(String damage) {
        jdbcTemplate.update(damage);

        assertRejected(ErrorCode.VALIDATION_FAILED, () -> batchService.start(batchId, admin));
        assertThat(batchService.get(batchId).batch().getStatus()).isEqualTo(BatchStatus.DRAFT);
    }

    @ConcurrentTest
    @DisplayName("两名管理员同时启动同一批次：恰好一人成功，另一人 INVALID_STATE_TRANSITION，只有一条启动流水")
    void onlyOneAdministratorStartsTheBatch() throws Exception {
        List<Race.Outcome<BatchDetails>> outcomes = Race.run(List.<Callable<BatchDetails>>of(
                () -> batchService.start(batchId, admin), () -> batchService.start(batchId, otherAdmin)));

        assertThat(outcomes).filteredOn(outcome -> !outcome.succeeded()).singleElement()
                .satisfies(outcome -> assertThat(outcome.error()).isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.INVALID_STATE_TRANSITION)));
        assertThat(testData.operationLogs()).filteredOn(entry -> entry.startsWith("START_BATCH")).hasSize(1);
    }

    @Test
    @DisplayName("修改轮次时持有批次排他锁：在共享锁下读取 K 和选报上限的提交志愿须等待")
    void changesTheRoundsUnderTheExclusiveLock() {
        transaction.executeWithoutResult(status -> {
            update(List.of(DUAL));
            assertThat(CompletableFuture.runAsync(() -> jdbcTemplate.queryForList(
                    "SELECT id FROM selection_batch FOR SHARE NOWAIT"))).failsWithin(Duration.ofSeconds(10))
                    .withThrowableThat().withStackTraceContaining("NOWAIT");
        });
    }

    @Test
    @DisplayName("批次没有时间窗时，须给出时间窗才能修改轮次")
    void aBatchWithoutWindowsNeedsThem() {
        long empty = testData.batch();

        assertRejected(ErrorCode.VALIDATION_FAILED,
                () -> batchService.updateRounds(empty, List.of(DUAL), ALLOCATION, null, admin));

        List<StageWindow> windows = BatchSchedule.create(1, START).stages();
        batchService.updateRounds(empty, List.of(DUAL), ALLOCATION, windows, admin);
        assertThat(batchService.get(empty).schedule().stages()).isEqualTo(windows);
    }

    @Test
    @DisplayName("开发环境的示例批次由模板生成，重复启动不重复创建")
    void createsTheDevelopmentBatchOnce() {
        databaseCleaner.clean();
        DevBatchCreator creator = new DevBatchCreator(batchMapper, batchService, clock);

        creator.run(null);
        creator.run(null);

        assertThat(batchMapper.selectAll()).singleElement().satisfies(batch ->
                assertThat(batchService.get(batch.getId()).schedule().stages()).hasSize(12));
        assertThat(testData.operationLogs()).singleElement().asString().contains(" by SYSTEM ");
    }

    private void update(List<RoundSettings> dualSelection) {
        update(dualSelection, ALLOCATION);
    }

    private void update(List<RoundSettings> dualSelection, RoundSettings allocation) {
        batchService.updateRounds(batchId, dualSelection, allocation, null, admin);
    }

    private List<Long> roundIds() {
        return batchService.get(batchId).schedule().rounds().stream().map(Round::getId).toList();
    }

    /** The number of each round with the topic's limit in it. */
    private List<String> limitsOf(long topicId) {
        return jdbcTemplate.queryForList("""
                SELECT CONCAT(round_no, ' ', application_limit)
                FROM round_topic_limit l JOIN selection_round r ON r.id = l.round_id
                WHERE topic_id = ? ORDER BY round_no
                """, String.class, topicId);
    }

    /** Also checks that the rejected request has changed nothing. */
    private void assertRejected(ErrorCode code, ThrowingCallable request) {
        Object before = testData.businessRows();
        assertThatThrownBy(request).isInstanceOfSatisfying(BusinessException.class,
                exception -> assertThat(exception.getCode()).isEqualTo(code));
        assertThat(testData.businessRows()).isEqualTo(before);
    }
}
