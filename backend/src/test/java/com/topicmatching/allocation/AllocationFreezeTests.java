package com.topicmatching.allocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;

import com.topicmatching.allocation.algorithm.AllocRsd1;
import com.topicmatching.allocation.algorithm.CanonicalJson;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.topic.TopicService;

/** The administrator freezes the round: the input is saved and the plan is calculated from it (AS-3). */
class AllocationFreezeTests extends AllocationScenario {

    @Autowired
    private TopicService topicService;

    @Test
    @DisplayName("AC-17、AC-18、AC-19、AC-41 方案：第一志愿已满时取第二志愿；没有志愿的随机分配，候选中没有被退回过的题目；没有题目的为未分配")
    void plansEveryKindOfResult() {
        AllocationRun run = freeze();

        List<String> details = details(run);
        assertThat(details).hasSize(4);
        assertThat(details.stream().filter(detail -> detail.matches("S[12] .*")).map(detail -> detail.substring(3)))
                .containsExactly("ALLOCATION_PREFERENCE A 1", "ALLOCATION_PREFERENCE B 2 1:TOPIC_FULL");
        assertThatS3GetsDOrE(run);
        assertThat(details).contains("S4 UNASSIGNED 0 NO_ASSIGNABLE_TOPIC");
        assertThat(run.getPoolSize()).isEqualTo(4);
        assertThat(run.getPreferenceCount()).isEqualTo(2);
        assertThat(run.getRandomCount()).isEqualTo(1);
        assertThat(run.getUnassignedCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-41 学生拒绝过录取的题目，与被教师退回过的一样，不在随机分配的候选中")
    void leavesOutWhatAStudentHasDeclined() {
        jdbcTemplate.update("""
                UPDATE application SET status = 'CANCELLED', reason_code = 'STUDENT_DECLINED' WHERE status = 'RETURNED'
                """);

        assertThatS3GetsDOrE(freeze());
    }

    @Test
    @DisplayName("AC-51 ① 只更正人员的专业时，调剂仍按参与名单中的专业快照")
    void usesTheMajorsOfTheParticipants() {
        jdbcTemplate.update("UPDATE student SET major_id = (SELECT id FROM major WHERE name = '数学')");

        assertThatS3GetsDOrE(freeze());
    }

    private void assertThatS3GetsDOrE(AllocationRun run) {
        assertThat(details(run)).filteredOn(detail -> detail.startsWith("S3")).singleElement()
                .isIn("S3 ALLOCATION_RANDOM D 2 0", "S3 ALLOCATION_RANDOM E 2 1");
    }

    @Test
    @DisplayName("AS-3、RUN-1、MS-6 冻结：生成种子，保存快照和 PLANNED 的运行记录，调剂池学生为 ALLOCATING；没有录取")
    void freezesTheRound() {
        AllocationRun run = freeze();

        assertThat(stage()).isEqualTo("FROZEN IN_PROGRESS");
        assertThat(matchStatuses()).containsExactly("S1 ALLOCATING", "S2 ALLOCATING", "S3 ALLOCATING",
                "S4 ALLOCATING", "S5 MATCHED", "S6 EXCLUDED");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM admission", Integer.class)).isEqualTo(1);
        assertThat(run.getSeed()).isBetween(0L, (1L << 48) - 1)
                .isEqualTo(jdbcTemplate.queryForObject("SELECT random_seed FROM selection_batch", Long.class));
        assertThat(run.getRunNo()).isEqualTo(1);
        assertThat(run.getStatus()).isEqualTo(AllocationRunStatus.PLANNED);
        assertThat(testData.operationLogs()).hasSize(5).first().asString()
                .startsWith("FREEZE_ALLOCATION ALLOCATION_RUN " + run.getId()
                        + " by root-admin {\"stage\": \"PREF_CLOSED\"} -> ")
                .endsWith(" 人工兜底").contains("\"poolSize\": 4", run.getInputSha256(), run.getSnapshotSha256(),
                        "\"shortMajors\": [{");
        assertThat(testData.operationLogs()).contains("FREEZE_ALLOCATION PARTICIPANT " + students.get("S1")
                + " by SYSTEM {\"status\": \"UNMATCHED\"} -> {\"status\": \"ALLOCATING\"}");
        reconciliation.verify();
    }

    @Test
    @DisplayName("保存的快照逐字节不变，摘要相符；用它重算的结果与保存的明细相同")
    void storesWhatThePlanWasCalculatedFrom() {
        AllocationRun run = freeze();

        String stored = jdbcTemplate.queryForObject("SELECT snapshot_json FROM allocation_run", String.class);
        assertThat(stored).isEqualTo(run.getSnapshotJson());
        assertThat(CanonicalJson.snapshotSha256(CanonicalJson.parse(stored))).isEqualTo(run.getSnapshotSha256());
        assertThat(CanonicalJson.inputSha256(CanonicalJson.parse(stored).input())).isEqualTo(run.getInputSha256());
        assertThat(AllocRsd1.allocate(CanonicalJson.parse(stored))).extracting(detail -> detail.studentId())
                .isEqualTo(jdbcTemplate.queryForList(
                        "SELECT student_id FROM allocation_detail ORDER BY sequence_no", Long.class));
    }

    @Test
    @DisplayName("批次已有种子时沿用；同一输入和种子的方案相同")
    void usesTheSeedOfTheBatch() {
        jdbcTemplate.update("UPDATE selection_batch SET random_seed = 42");

        assertThat(freeze().getSeed()).isEqualTo(42);
    }

    @Test
    @DisplayName("填报结束后撤题：冻结时重新规范化志愿序号，方案中的志愿序号与学生看到的一致")
    void numbersThePreferencesAgain() {
        topicService.withdrawAsAdmin(admin, topics.get("A"));

        AllocationRun run = freeze();

        assertThat(jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' ', t.title, a.preference_rank, a.status)
                FROM application a JOIN topic t ON t.id = a.topic_id
                WHERE a.round_id = ? AND a.student_id = ? ORDER BY t.title
                """, String.class, roundId, students.get("S1"))).containsExactly("A 1 CANCELLED", "B 1 SUBMITTED");
        assertThat(details(run).stream().filter(detail -> detail.matches("S[12] .*"))
                .map(detail -> detail.substring(3))).containsExactly("ALLOCATION_PREFERENCE B 1",
                "UNASSIGNED 0 1:TOPIC_FULL NO_ASSIGNABLE_TOPIC");
        assertThat(testData.operationLogs()).filteredOn(log -> log.startsWith("FREEZE_ALLOCATION ALLOCATION_RUN "))
                .singleElement().asString().contains("\"renumberedApplications\": 2");
    }

    @Test
    @DisplayName("AC-16 对双选轮冻结、调剂志愿填报未结束时冻结：ALLOCATION_NOT_READY；不生成运行记录和种子")
    void refusesToFreezeTooEarly() {
        assertRejected(ErrorCode.ALLOCATION_NOT_READY, () -> allocationService.freeze(dualSelectionRound, null, admin));

        testData.stage(roundId, "PREF_FILLING");
        assertRejected(ErrorCode.ALLOCATION_NOT_READY, this::freeze);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            UPDATE selection_round SET status = 'IN_PROGRESS', stage = 'CONFIRMING' WHERE round_no = 1
            UPDATE application SET status = 'ADMITTED' WHERE status = 'CONFIRMED'
            UPDATE application SET status = 'SUBMITTED' WHERE status = 'RETURNED'
            """)
    @DisplayName("需求规格 §7.1 双选轮没有关闭，或还有 ADMITTED、SUBMITTED 的双选志愿：ALLOCATION_NOT_READY")
    void refusesToFreezeWithAnUnfinishedRound(String situation) {
        jdbcTemplate.update(situation);

        assertRejected(ErrorCode.ALLOCATION_NOT_READY, this::freeze);
    }

    @Test
    @DisplayName("AC-54 ③ 某个专业可录名额不足：没有确认时 CONFIRMATION_REQUIRED；总量也不足时先列出合计")
    void warnsOfTooFewPlaces() {
        assertRejected(ErrorCode.CONFIRMATION_REQUIRED, () -> allocationService.freeze(roundId, null, admin),
                "数学：可录名额 0 / 未匹配人数 1");

        jdbcTemplate.update("UPDATE topic SET review_status = 'WITHDRAWN' WHERE title IN ('D', 'E')");
        assertRejected(ErrorCode.CONFIRMATION_REQUIRED, () -> allocationService.freeze(roundId, null, admin),
                "合计：可录名额 3 / 未匹配人数 4", "数学：可录名额 0 / 未匹配人数 1");
    }

    @Test
    @DisplayName("同一管理员重复冻结返回同一方案，不写入；其他管理员：INVALID_STATE_TRANSITION")
    void repeatsNothing() {
        AllocationRun run = freeze();
        Object frozen = testData.businessRows();

        assertThat(freeze().getId()).isEqualTo(run.getId());
        assertThat(testData.businessRows()).isEqualTo(frozen);
        long otherAdmin = testData.admin("other-admin");
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> allocationService.freeze(roundId, null, otherAdmin));
    }

    @Test
    @DisplayName("核对不一致：RECONCILIATION_FAILED，数据不变")
    void refusesInconsistentData() {
        jdbcTemplate.update("UPDATE round_topic_limit SET active_count = 5 WHERE topic_id = ? AND round_id = ?",
                topics.get("A"), roundId);
        Object before = testData.businessRows();

        assertThatThrownBy(this::freeze).isInstanceOfSatisfying(BusinessException.class, exception -> {
            assertThat(exception.getCode()).isEqualTo(ErrorCode.RECONCILIATION_FAILED);
            assertThat(exception.getErrors()).singleElement().asString().contains("核对项 C7", "active_count=5");
        });
        assertThat(testData.businessRows()).isEqualTo(before);
    }

    @Test
    @DisplayName("调剂池为空（剩余学生都已退出）：仍可以冻结，方案为空")
    void freezesAnEmptyPool() {
        jdbcTemplate.update("""
                UPDATE application SET status = 'CANCELLED', reason_code = 'STUDENT_EXCLUDED' WHERE round_id = ?
                """, roundId);
        jdbcTemplate.update("UPDATE round_topic_limit SET active_count = 0 WHERE round_id = ?", roundId);
        List.of("S1", "S2", "S3", "S4").forEach(testData::exclude);

        AllocationRun run = allocationService.freeze(roundId, null, admin);

        assertThat(run.getPoolSize()).isZero();
        assertThat(details(run)).isEmpty();
        assertThat(stage()).isEqualTo("FROZEN IN_PROGRESS");
        reconciliation.verify();
    }
}
