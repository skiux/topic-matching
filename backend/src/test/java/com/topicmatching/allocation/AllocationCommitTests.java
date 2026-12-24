package com.topicmatching.allocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;

import com.topicmatching.admission.AdmissionService;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.quota.QuotaService;
import com.topicmatching.support.ConcurrentTest;
import com.topicmatching.support.Race;

/** The plan is carried out (AS-4), given up (AS-5) or does not fit the data any more (AS-6). */
class AllocationCommitTests extends AllocationScenario {

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private AllocationOverviewService allocationOverviewService;

    @MockitoSpyBean
    private AdmissionService admissionService;

    @Test
    @DisplayName("AC-17、AC-18、AC-19 提交：录取与方案一致并立即生效，其余调剂志愿取消，未分到题目的学生转人工兜底")
    void carriesOutThePlan() {
        AllocationRun run = freeze();

        AllocationRun committed = commit();

        assertThat(committed.getId()).isEqualTo(run.getId());
        assertThat(committed.getStatus()).isEqualTo(AllocationRunStatus.COMMITTED);
        assertThat(stage()).isEqualTo("COMMITTED CLOSED");
        assertThat(matchStatuses()).containsExactly("S1 MATCHED", "S2 MATCHED", "S3 MATCHED", "S4 MANUAL",
                "S5 MATCHED", "S6 EXCLUDED");
        assertThat(jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' ', d.match_type, a.source, a.status, a.topic_id = d.topic_id,
                                 a.round_id = r.round_id, a.application_id <=> d.application_id, ap.status,
                                 a.student_id = d.student_id)
                FROM allocation_detail d
                JOIN allocation_run r ON r.id = d.run_id
                LEFT JOIN admission a ON a.id = d.admission_id
                LEFT JOIN application ap ON ap.id = a.application_id
                ORDER BY d.match_type
                """, String.class)).containsExactly(
                "ALLOCATION_PREFERENCE ALLOCATION_PREFERENCE EFFECTIVE 1 1 1 CONFIRMED 1",
                "ALLOCATION_PREFERENCE ALLOCATION_PREFERENCE EFFECTIVE 1 1 1 CONFIRMED 1",
                "ALLOCATION_RANDOM ALLOCATION_RANDOM EFFECTIVE 1 1 1 1", "UNASSIGNED 1");
        assertThat(jdbcTemplate.queryForList(
                "SELECT reason_code FROM application WHERE round_id = ? AND status = 'CANCELLED'", String.class,
                roundId))
                .containsExactly("ALLOCATION_CLOSED", "ALLOCATION_CLOSED");
        assertThat(jdbcTemplate.queryForList("SELECT occupied FROM topic WHERE title IN ('A', 'B')", Integer.class))
                .containsExactly(1, 1);
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-18 调剂志愿都不可用的学生由随机分配得到题目；提交后他的调剂志愿全部取消（ALLOCATION_CLOSED）")
    void cancelsThePreferencesOfAStudentWhoseTopicIsDrawn() {
        student("S8", jdbcTemplate.queryForObject("SELECT id FROM major WHERE name = '软件'", Long.class));
        apply(roundId, "S3", "D", 1);
        apply(roundId, "S8", "D", 1);

        freeze();
        commit();

        // Whoever comes first gets the only place
        assertThat(jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' ', a.source, a.status, p.status, p.reason_code)
                FROM allocation_detail d
                JOIN admission a ON a.id = d.admission_id
                JOIN application p ON p.student_id = d.student_id AND p.round_id = ?
                WHERE d.student_id IN (?, ?)
                ORDER BY d.sequence_no
                """, String.class, roundId, students.get("S3"), students.get("S8"))).containsExactly(
                "ALLOCATION_PREFERENCE EFFECTIVE CONFIRMED", "ALLOCATION_RANDOM EFFECTIVE CANCELLED ALLOCATION_CLOSED");
        reconciliation.verify();
    }

    @Test
    @DisplayName("BR-14 提交的流水：每名学生、每条录取和取消的志愿各一条，由 SYSTEM 触发；汇总一条，由管理员触发")
    void logsEveryChange() {
        freeze();
        int entries = testData.operationLogs().size();

        AllocationRun run = commit();

        List<String> logs = testData.operationLogs().subList(entries, testData.operationLogs().size());
        assertThat(logs).filteredOn(log -> log.startsWith("ALLOCATE ADMISSION ")).hasSize(3)
                .allMatch(log -> log.contains(" by SYSTEM ") && log.contains("\"student\": \"MATCHED\""));
        assertThat(logs).contains("COMMIT_ALLOCATION PARTICIPANT " + students.get("S4")
                + " by SYSTEM {\"status\": \"ALLOCATING\"} -> {\"status\": \"MANUAL\"}");
        assertThat(logs).filteredOn(log -> log.startsWith("CANCEL_APPLICATION ")).hasSize(2)
                .allMatch(log -> log.endsWith(" ALLOCATION_CLOSED"));
        assertThat(logs).hasSize(7).last().asString().startsWith("COMMIT_ALLOCATION ALLOCATION_RUN " + run.getId()
                + " by root-admin ").contains("\"unassigned\": 1", "\"cancelledPreferences\": 2");
    }

    @Test
    @DisplayName("AC-16 ① 对双选轮提交；还没有冻结就提交：ALLOCATION_NOT_READY")
    void refusesToCommitWithoutAPlan() {
        assertRejected(ErrorCode.ALLOCATION_NOT_READY, () -> allocationService.commit(dualSelectionRound, 1, admin));
        assertRejected(ErrorCode.ALLOCATION_NOT_READY, () -> commit());
    }

    @Test
    @DisplayName("AC-21 ①、AC-32 提交之后再次提交、冻结，同一管理员也是 ALLOCATION_ALREADY_EXECUTED；不能作废")
    void commitsOnlyOnce() {
        long run = freeze().getId();
        commit();

        assertRejected(ErrorCode.ALLOCATION_ALREADY_EXECUTED, () -> commit());
        assertRejected(ErrorCode.ALLOCATION_ALREADY_EXECUTED, this::freeze);
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> allocationService.voidPlan(run, "原因", admin));
    }

    @Test
    @DisplayName("管理员看过的方案已被作废并重新生成：INVALID_STATE_TRANSITION，不会提交没有看过的方案")
    void commitsOnlyThePlanThatHasBeenSeen() {
        long seen = freeze().getId();
        allocationService.voidPlan(seen, "调整名额", admin);
        AllocationRun other = freeze();

        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> allocationService.commit(roundId, seen, admin));
        assertThat(allocationService.commit(roundId, other.getId(), admin).getId()).isEqualTo(other.getId());
    }

    @ConcurrentTest
    @DisplayName("AC-21 ② 两个提交同时到达：恰好一个成功，另一个 ALLOCATION_ALREADY_EXECUTED，没有重复的录取")
    void commitsOnlyOnceInARace() throws Exception {
        freeze();
        Callable<Object> commit = this::commit;

        List<Race.Outcome<Object>> outcomes = Race.run(List.of(commit, commit));

        assertThat(outcomes).filteredOn(Race.Outcome::succeeded).hasSize(1);
        assertThat(outcomes).filteredOn(outcome -> !outcome.succeeded()).singleElement()
                .extracting(Race.Outcome::error).isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.ALLOCATION_ALREADY_EXECUTED));
        assertThat(allocated()).isEqualTo(3);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    @DisplayName("AC-43 写入第 k 条录取时发生异常：整批回滚，仍为 PLANNED 和 FROZEN；重试后结果与方案和重算的结果一致")
    void rollsBackAsAWhole(int failing) {
        AllocationRun run = freeze();
        List<String> plan = details(run);
        Object frozen = testData.businessRows();
        AtomicInteger admissions = new AtomicInteger();
        doAnswer(invocation -> {
            if (admissions.incrementAndGet() == failing) {
                throw new IllegalStateException("injected");
            }
            return invocation.callRealMethod();
        }).when(AopTestUtils.<AdmissionService>getTargetObject(admissionService))
                .allocate(anyLong(), anyLong(), anyLong(), anyLong(), anyLong(), any());

        assertThatThrownBy(() -> commit()).hasMessage("injected");
        assertThat(testData.businessRows()).isEqualTo(frozen);

        commit();
        assertThat(details(run)).isEqualTo(plan);
        assertThat(allocated()).isEqualTo(3);
        assertThat(allocationOverviewService.verify(run.getId()))
                .isEqualTo(new AllocationVerificationResponse(null, 0));
        reconciliation.verify();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            UPDATE topic SET capacity = 2 WHERE title = 'A'                  | "topics": {"changed": [{
            UPDATE batch_student SET match_status = 'UNMATCHED' \
                WHERE student_id = (SELECT id FROM student WHERE student_no = 'S1') | "students": {"removed": [{
            UPDATE selection_batch SET random_seed = random_seed ^ 1         | "batchSeed": 
            UPDATE allocation_run SET snapshot_json = LEFT(snapshot_json, 200) | "snapshotSha256": 
            """)
    @DisplayName("AC-67 数据与快照不一致：由 SYSTEM 作废并保存，返回 ALLOCATION_SNAPSHOT_MISMATCH；没有录取，回到 PREF_CLOSED，"
            + "可以再次冻结")
    void voidsAPlanThatDoesNotFitAnyMore(String situation, String difference) {
        AllocationRun run = freeze();
        jdbcTemplate.update(situation);

        assertThatThrownBy(() -> commit())
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.ALLOCATION_SNAPSHOT_MISMATCH));

        assertThat(jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' ', status, void_reason, voided_by IS NULL, voided_at IS NOT NULL) FROM allocation_run
                """, String.class)).containsExactly("VOIDED ALLOCATION_SNAPSHOT_MISMATCH 1 1");
        assertThat(stage()).isEqualTo("PREF_CLOSED IN_PROGRESS");
        assertThat(matchStatuses()).containsExactly("S1 UNMATCHED", "S2 UNMATCHED", "S3 UNMATCHED", "S4 UNMATCHED",
                "S5 MATCHED", "S6 EXCLUDED");
        assertThat(allocated()).isZero();
        assertThat(testData.operationLogs()).filteredOn(log -> log.startsWith("VOID_ALLOCATION ALLOCATION_RUN "
                + run.getId() + " by SYSTEM ")).singleElement().asString().contains("\"mismatch\": {", difference)
                .endsWith(" ALLOCATION_SNAPSHOT_MISMATCH");
        assertThat(freeze().getRunNo()).isEqualTo(2);
        reconciliation.verify();
    }

    @Test
    @DisplayName("冻结后已占用被改动：核对先失败，返回 RECONCILIATION_FAILED，方案保留")
    void keepsThePlanIfTheDataIsInconsistent() {
        freeze();
        jdbcTemplate.update("UPDATE topic SET occupied = 1 WHERE title = 'A'");
        Object frozen = testData.businessRows();

        assertThatThrownBy(() -> commit())
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.RECONCILIATION_FAILED));
        assertThat(testData.businessRows()).isEqualTo(frozen);
    }

    @Test
    @DisplayName("AC-68 作废后调增容量，再冻结：种子不变，运行序号加 1，流水记录输入的差异；提交后只有一条 COMMITTED")
    void freezesAgainWithTheSameSeed() {
        AllocationRun first = freeze();

        AllocationRun voided = allocationService.voidPlan(first.getId(), "数学专业没有名额", admin);

        assertThat(voided.getStatus()).isEqualTo(AllocationRunStatus.VOIDED);
        assertThat(stage()).isEqualTo("PREF_CLOSED IN_PROGRESS");
        assertThat(matchStatuses()).filteredOn(status -> status.endsWith("UNMATCHED")).hasSize(4);
        assertThat(testData.operationLogs()).anyMatch(log -> log.startsWith("VOID_ALLOCATION ALLOCATION_RUN "
                + first.getId() + " by root-admin ") && log.endsWith(" 数学专业没有名额"));
        quotaService.updateTopicCapacity(topics.get("G"), 2, admin);

        AllocationRun second = allocationService.freeze(roundId, null, admin);

        assertThat(second.getSeed()).isEqualTo(first.getSeed());
        assertThat(second.getRunNo()).isEqualTo(2);
        assertThat(second.getInputSha256()).isNotEqualTo(first.getInputSha256());
        assertThat(second.getUnassignedCount()).isZero();
        long g = topics.get("G");
        assertThat(testData.operationLogs()).filteredOn(log -> log.startsWith("FREEZE_ALLOCATION ALLOCATION_RUN "
                + second.getId())).singleElement().asString().contains("\"inputDifference\": {",
                "\"topics\": {\"changed\": [{", "\"majorQuotas\": {\"changed\": [{", "\"topicId\": " + g)
                .doesNotContain("\"students\"", "\"preferences\"", "\"teachers\"", "\"exclusions\"", "\"rules\"");
        commit();
        assertThat(jdbcTemplate.queryForList("SELECT status FROM allocation_run ORDER BY run_no", String.class))
                .containsExactly("VOIDED", "COMMITTED");
        assertThat(details(first)).hasSize(4);
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-32 RUN-3 同一管理员重复作废返回同一条记录，不写入；其他管理员不能再作废，已作废的方案不能提交")
    void voidsAPlanOnce() {
        long run = freeze().getId();
        allocationService.voidPlan(run, "原因", admin);
        Object voided = testData.businessRows();

        assertThat(allocationService.voidPlan(run, "原因", admin).getId()).isEqualTo(run);
        assertThat(testData.businessRows()).isEqualTo(voided);
        long otherAdmin = testData.admin("other-admin");
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> allocationService.voidPlan(run, "原因", otherAdmin));
        assertRejected(ErrorCode.ALLOCATION_NOT_READY, () -> commit());
        assertRejected(ErrorCode.NOT_FOUND, () -> allocationService.voidPlan(0, "原因", admin));
    }

    private int allocated() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM admission WHERE round_id = ?", Integer.class, roundId);
    }
}
