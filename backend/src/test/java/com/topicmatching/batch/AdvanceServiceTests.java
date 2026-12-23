package com.topicmatching.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.topicmatching.batch.AdvancePreviewResponse.MajorPlacesResponse;
import com.topicmatching.batch.AdvancePreviewResponse.SupplyResponse;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;
import com.topicmatching.person.ParticipantService;
import com.topicmatching.quota.QuotaService;
import com.topicmatching.support.ConcurrentTest;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.Race;
import com.topicmatching.support.ReconciliationInvariant;
import com.topicmatching.support.TestData;

/** A batch in its topic review: four participants and one approved topic with just enough places for them. */
@SpringBootTest
class AdvanceServiceTests {

    private static final StageRef TOPIC_REVIEW = new StageRef(null, Stage.TOPIC_REVIEW);
    private static final StageRef FILLING = new StageRef(1, Stage.FILLING);

    @Autowired
    private AdvanceService advanceService;

    @Autowired
    private BatchService batchService;

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private ParticipantService participantService;

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private ReconciliationInvariant reconciliation;

    @Autowired
    private Clock clock;

    private long computing;
    private long network;
    private long admin;
    private long otherAdmin;
    private long batchId;
    private long roundId;
    private long teacherId;
    private long topicId;

    @BeforeEach
    void createBatch() {
        databaseCleaner.clean();
        computing = testData.major("计算机");
        network = testData.major("网络");
        admin = testData.admin("root-admin");
        otherAdmin = testData.admin("other-admin");
        BatchDetails batch = batchService.save("2027 届", 1, clock.instant().minus(Duration.ofDays(1)), admin);
        batchId = batch.batch().getId();
        roundId = batch.schedule().rounds().get(0).getId();
        batchService.start(batchId, admin);
        testData.participants(batchId, computing, 3);
        testData.participants(batchId, network, 1);
        teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 20);
        topicId = testData.topic(batchId, teacherId, 4, computing, network);
    }

    @Test
    @DisplayName("AC-48、AC-32 DS-1、RND-1、TOP-8 推进到第一轮填报：已通过的题目发布，其余由 SYSTEM 撤下，各写一条流水")
    void publishesTheApprovedTopics() {
        long draft = topicIn("DRAFT");
        long pending = topicIn("PENDING_REVIEW");
        long returned = topicIn("RETURNED");
        int entries = testData.operationLogs().size();

        BatchDetails batch = advanceService.advance(roundId, TOPIC_REVIEW, null, admin);

        assertThat(batch.currentStage()).isEqualTo(FILLING);
        assertThat(batch.schedule().rounds()).extracting(Round::getStatus)
                .containsExactly(RoundStatus.IN_PROGRESS, RoundStatus.NOT_STARTED);
        assertThat(jdbcTemplate.queryForList("SELECT review_status FROM topic ORDER BY id", String.class))
                .containsExactly("APPROVED", "WITHDRAWN", "WITHDRAWN", "WITHDRAWN");
        List<String> logs = testData.operationLogs();
        assertThat(logs.subList(entries, logs.size())).hasSize(4).startsWith(
                "WITHDRAW_TOPIC TOPIC " + draft + " by SYSTEM {\"status\": \"DRAFT\"} -> {\"status\": \"WITHDRAWN\"}",
                "WITHDRAW_TOPIC TOPIC " + pending
                        + " by SYSTEM {\"status\": \"PENDING_REVIEW\"} -> {\"status\": \"WITHDRAWN\"}",
                "WITHDRAW_TOPIC TOPIC " + returned
                        + " by SYSTEM {\"status\": \"RETURNED\"} -> {\"status\": \"WITHDRAWN\"}")
                .last().asString().startsWith("ADVANCE_STAGE ROUND " + roundId + " by root-admin ")
                .contains("\"stage\": {\"stage\": \"FILLING\", \"roundNo\": 1}");
        reconciliation.verify();
    }

    @Test
    @DisplayName("决策 0019 第 12 条 提前推进：出题与审核期在推进时刻结束，填报在同一时刻开始，之后的时间窗不变")
    void movesTheTimeWindows() {
        List<StageWindow> before = batchService.get(batchId).schedule().stages();
        Instant start = clock.instant();

        List<StageWindow> after = advanceService.advance(roundId, TOPIC_REVIEW, null, admin).schedule().stages();

        assertThat(after.get(0).endAt()).isEqualTo(after.get(1).startAt()).isBetween(start, clock.instant());
        assertThat(after.get(0).startAt()).isEqualTo(before.get(0).startAt());
        assertThat(after.get(1).endAt()).isEqualTo(before.get(1).endAt());
        assertThat(after.subList(2, after.size())).isEqualTo(before.subList(2, before.size()));
    }

    @Test
    @DisplayName("BR-08 推进时冻结各专业人数：之后补充学生，配额仍按冻结的人数计算")
    void freezesTheNumberOfParticipants() {
        advanceService.advance(roundId, TOPIC_REVIEW, null, admin);
        testData.student("S900", computing);
        participantService.save(batchId, "S900", "补充", admin);

        quotaService.updateTopicCapacity(topicId, 8, admin);

        // With five participants the first one would be 7
        assertThat(quotas()).containsExactly(computing + " 6", network + " 2");
    }

    @Test
    @DisplayName("BR-08 总量不足：SUPPLY_INSUFFICIENT，附带确认原因也不能继续，数据不变")
    void needsEnoughPlacesInTotal() {
        jdbcTemplate.update("UPDATE topic SET capacity = 3");

        for (String reason : new String[] {null, "已知晓"}) {
            assertRejected(ErrorCode.SUPPLY_INSUFFICIENT,
                    () -> advanceService.advance(roundId, TOPIC_REVIEW, reason, admin),
                    "合计：可录名额 3 / 未匹配人数 4");
        }
    }

    @Test
    @DisplayName("AC-34 ② 某专业可录名额不足：CONFIRMATION_REQUIRED 并列出该专业；填写原因后继续，原因写入流水")
    void asksToConfirmAMajorWithTooFewPlaces() {
        jdbcTemplate.update("DELETE FROM topic_major_quota WHERE major_id = ?", network);
        jdbcTemplate.update("DELETE FROM topic_eligible_major WHERE major_id = ?", network);

        assertRejected(ErrorCode.CONFIRMATION_REQUIRED,
                () -> advanceService.advance(roundId, TOPIC_REVIEW, null, admin), "网络：可录名额 0 / 未匹配人数 1");

        advanceService.advance(roundId, TOPIC_REVIEW, "人工兜底", admin);
        assertThat(testData.operationLogs()).last().asString().endsWith(" 人工兜底")
                .contains("\"shortMajors\": [{\"majorId\": " + network, "\"unmatched\": 1", "\"freePlaces\": 0");
    }

    @Test
    @DisplayName("决策 0011 第 5 条 计数与明细不一致：RECONCILIATION_FAILED，指出核对项，数据不变")
    void refusesInconsistentData() {
        jdbcTemplate.update("UPDATE teacher_quota SET occupied = 1");

        assertThatThrownBy(() -> advanceService.advance(roundId, TOPIC_REVIEW, null, admin))
                .isInstanceOfSatisfying(BusinessException.class, exception -> {
                    assertThat(exception.getCode()).isEqualTo(ErrorCode.RECONCILIATION_FAILED);
                    assertThat(exception.getErrors()).singleElement().extracting(ErrorItem::reason).asString()
                            .startsWith("核对项 C6：");
                });
        assertThat(batchService.get(batchId).currentStage()).isEqualTo(TOPIC_REVIEW);
    }

    @Test
    @DisplayName("AC-32 DS-1 同一管理员重复推进：返回当前数据，不再写入；他人重复推进：INVALID_STATE_TRANSITION")
    void repeatsTheAdvanceForTheSameAdministratorOnly() {
        advanceService.advance(roundId, TOPIC_REVIEW, null, admin);
        Object advanced = testData.businessRows();

        assertThat(advanceService.advance(roundId, TOPIC_REVIEW, null, admin).currentStage()).isEqualTo(FILLING);
        assertThat(testData.businessRows()).isEqualTo(advanced);
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                () -> advanceService.advance(roundId, TOPIC_REVIEW, null, otherAdmin));
    }

    @Test
    @DisplayName("AC-32 DS-1 阶段与预期不符、不是第一轮、草稿：INVALID_STATE_TRANSITION；批次已结束：STAGE_CLOSED")
    void needsTheExpectedStage() {
        long allocationRound = batchService.get(batchId).schedule().rounds().get(1).getId();
        long draftRound = batchService.save("草稿", 1, clock.instant(), admin).schedule().rounds().get(0).getId();

        assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                () -> advanceService.advance(roundId, FILLING, null, admin));
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                () -> advanceService.advance(allocationRound, TOPIC_REVIEW, null, admin));
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                () -> advanceService.advance(draftRound, TOPIC_REVIEW, null, admin));
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> advanceService.getPreview(draftRound));
        assertRejected(ErrorCode.NOT_FOUND, () -> advanceService.advance(0, TOPIC_REVIEW, null, admin));

        jdbcTemplate.update("UPDATE selection_batch SET status = 'CLOSED'");
        assertRejected(ErrorCode.STAGE_CLOSED, () -> advanceService.advance(roundId, TOPIC_REVIEW, null, admin));
    }

    @Test
    @DisplayName("影响预览：将撤下的题目数，总量和各专业的可录名额与未匹配人数")
    void previewsTheAdvance() {
        topicIn("DRAFT");
        topicIn("WITHDRAWN");

        AdvancePreviewResponse preview = advanceService.getPreview(roundId);

        assertThat(preview).isEqualTo(new AdvancePreviewResponse(TOPIC_REVIEW, FILLING, 1, 0, 0,
                new SupplyResponse(4, 4, List.of(new MajorPlacesResponse(computing, "计算机", 3, 3),
                        new MajorPlacesResponse(network, "网络", 1, 1)))));
    }

    @ConcurrentTest
    @DisplayName("两名管理员同时推进：恰好一人成功，另一人 INVALID_STATE_TRANSITION，只有一条推进流水")
    void onlyOneAdministratorAdvances() throws Exception {
        List<Race.Outcome<BatchDetails>> outcomes = Race.run(List.<Callable<BatchDetails>>of(
                () -> advanceService.advance(roundId, TOPIC_REVIEW, null, admin),
                () -> advanceService.advance(roundId, TOPIC_REVIEW, null, otherAdmin)));

        assertThat(outcomes).filteredOn(outcome -> !outcome.succeeded()).singleElement()
                .satisfies(outcome -> assertThat(outcome.error()).isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.INVALID_STATE_TRANSITION)));
        assertThat(testData.operationLogs()).filteredOn(entry -> entry.startsWith("ADVANCE_STAGE")).hasSize(1);
    }

    @ConcurrentTest
    @DisplayName("补充学生与推进同时进行：先加入的计入冻结人数，后加入的不计入，配额与冻结人数一致")
    void aStudentAddedMeanwhileCountsOrNot() throws Exception {
        jdbcTemplate.update("UPDATE topic SET capacity = 10");
        testData.student("S900", computing);

        Race.run(List.<Callable<Object>>of(
                () -> participantService.save(batchId, "S900", "补充", admin),
                () -> advanceService.advance(roundId, TOPIC_REVIEW, null, admin)));

        List<String> order = testData.operationLogs().stream().map(entry -> entry.split(" ")[0])
                .filter(List.of("ADD_PARTICIPANT", "ADVANCE_STAGE")::contains).toList();
        boolean counted = order.equals(List.of("ADD_PARTICIPANT", "ADVANCE_STAGE"));
        assertThat(order).hasSize(2);
        assertThat(jdbcTemplate.queryForObject("SELECT participant_count FROM batch_major_count WHERE major_id = ?",
                Integer.class, computing)).isEqualTo(counted ? 4 : 3);
        assertThat(quotas()).containsExactly(computing + " 8", network + (counted ? " 2" : " 3"));
    }

    /** A topic with one place in the given state. */
    private long topicIn(String status) {
        long id = testData.topic(batchId, teacherId, 1, computing, network);
        jdbcTemplate.update("UPDATE topic SET review_status = ? WHERE id = ?", status, id);
        return id;
    }

    /** The majors of the topic with their effective quotas. */
    private List<String> quotas() {
        return jdbcTemplate.queryForList("""
                SELECT CONCAT(major_id, ' ', effective_quota)
                FROM topic_major_quota WHERE topic_id = ? ORDER BY major_id
                """, String.class, topicId);
    }

    /** Also checks that the rejected request has changed nothing. */
    private void assertRejected(ErrorCode code, ThrowingCallable request, String... reasons) {
        Object before = testData.businessRows();
        assertThatThrownBy(request).isInstanceOfSatisfying(BusinessException.class, exception -> {
            assertThat(exception.getCode()).isEqualTo(code);
            assertThat(exception.getErrors()).extracting(ErrorItem::reason).containsExactly(reasons);
        });
        assertThat(testData.businessRows()).isEqualTo(before);
    }
}
