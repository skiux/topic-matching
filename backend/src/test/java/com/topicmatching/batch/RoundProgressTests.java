package com.topicmatching.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;

/** What happens when the administrator goes on, extends a stage or settles a round (BR-12). */
class RoundProgressTests extends RoundScenario {

    private static final String LATER = "须晚于原来的截止时间和现在的时间";

    @Test
    @DisplayName("AC-59、DS-2 填报结束：志愿序号规范化为 1..n 并锁定；第 1 分段中只能处理序号为 1 的申请")
    void closesTheGapsInTheOrder() {
        long a = apply(0, 0);
        long b = apply(0, 1);
        long c = apply(0, 2);
        applicationService.updateOrder(students.get(0), firstRound, List.of(b, a, c));
        applicationService.withdraw(students.get(0), b);
        apply(1, 1);

        advance();

        assertThat(rankOf(a)).isEqualTo(1);
        assertThat(rankOf(c)).isEqualTo(2);
        assertThat(testData.operationLogs()).last().asString().contains("\"renumberedApplications\": 2");
        assertRejected(ErrorCode.NOT_CURRENT_PREFERENCE_STAGE, () -> admissionService.admit(teacher, c));
        assertRejected(ErrorCode.STAGE_CLOSED,
                () -> applicationService.updateOrder(students.get(0), firstRound, List.of(c, a)));
        admissionService.admit(teacher, a);
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-35 ②、AC-56 ② 分段结束：本段未处理的申请由 SYSTEM 退回（PHASE_TIMEOUT），条数与预览一致；其余志愿不变")
    void returnsWhatHasNotBeenDecided() {
        long undecided = apply(0, 0);
        long second = apply(0, 1);
        long admitted = apply(1, 2);
        long returned = apply(2, 3);
        advance();
        admissionService.admit(teacher, admitted);
        applicationService.returnToStudent(teacher, returned, null);

        AdvancePreviewResponse preview = advanceService.getPreview(firstRound);
        assertThat(preview).isEqualTo(new AdvancePreviewResponse(new StageRef(1, Stage.PROCESSING_1),
                new StageRef(1, Stage.PROCESSING_2), 0, 1, 0, null));
        int entries = testData.operationLogs().size();
        advance();

        assertThat(applications()).containsExactly(undecided + " RETURNED PHASE_TIMEOUT", second + " SUBMITTED",
                admitted + " ADMITTED", returned + " RETURNED TEACHER");
        assertThat(jdbcTemplate.queryForList("""
                SELECT active_count FROM round_topic_limit WHERE round_id = ? ORDER BY topic_id
                """, Integer.class, firstRound)).containsExactly(0, 1, 1, 0);
        List<String> logs = testData.operationLogs();
        assertThat(logs.subList(entries, logs.size())).hasSize(2).startsWith("RETURN_APPLICATION APPLICATION "
                + undecided + " by SYSTEM {\"status\": \"SUBMITTED\"} -> {\"status\": \"RETURNED\"} PHASE_TIMEOUT")
                .last().asString().contains("\"returnedApplications\": 1");
        reconciliation.verify();
    }

    @Test
    @DisplayName("DS-4 最后一个分段推进到确认阶段后，本轮没有 SUBMITTED 的志愿；因超时退回的题目下一轮可以再报（AC-60）")
    void leavesNothingOpenAfterTheLastProcessingStage() {
        for (int rank = 0; rank < 3; rank++) {
            apply(0, rank);
        }
        for (Stage stage : List.of(Stage.PROCESSING_1, Stage.PROCESSING_2, Stage.PROCESSING_3, Stage.CONFIRMING)) {
            assertThat(advance().currentStage()).isEqualTo(new StageRef(1, stage));
        }

        assertThat(applications()).hasSize(3).allMatch(application -> application.endsWith("PHASE_TIMEOUT"));
        advance();
        advance();
        applicationService.save(students.get(0), secondRound, topics.get(0), null);
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-15、AC-36 结算：未确认的录取由 SYSTEM 取消（CONFIRM_TIMEOUT）并释放名额，条数与预览一致；本轮关闭，保存快照")
    void settlesTheRound() {
        List<Long> admissions = admitStudents(firstRound, 3);
        long unconfirmed = admissions.get(1);
        advanceTo(Stage.CONFIRMING);
        admissionService.confirm(students.get(0), admissions.get(0));
        admissionService.decline(students.get(2), admissions.get(2));
        assertThat(advanceService.getPreview(firstRound)).isEqualTo(new AdvancePreviewResponse(
                new StageRef(1, Stage.CONFIRMING), new StageRef(1, Stage.CLOSED), 0, 0, 1, null));
        int entries = testData.operationLogs().size();

        BatchDetails batch = advance();

        assertThat(batch.currentStage()).isEqualTo(new StageRef(1, Stage.CLOSED));
        assertThat(batch.schedule().rounds()).extracting(Round::getStatus)
                .containsExactly(RoundStatus.CLOSED, RoundStatus.NOT_STARTED, RoundStatus.NOT_STARTED);
        assertThat(jdbcTemplate.queryForList("SELECT status FROM admission ORDER BY id", String.class))
                .containsExactly("EFFECTIVE", "CANCELLED", "CANCELLED");
        assertThat(applications()).map(application -> application.replaceFirst("\\d+ ", "")).containsExactly(
                "CONFIRMED", "CANCELLED CONFIRM_TIMEOUT", "CANCELLED STUDENT_DECLINED");
        assertThat(occupiedTopics()).containsExactly(1, 0, 0, 0);
        List<String> logs = testData.operationLogs();
        assertThat(logs.subList(entries, logs.size())).hasSize(2).startsWith("CANCEL_ADMISSION ADMISSION "
                + unconfirmed + " by SYSTEM"
                + " {\"status\": \"PENDING\", \"student\": \"MATCHED\", \"application\": \"ADMITTED\"} -> "
                + "{\"status\": \"CANCELLED\", \"student\": \"UNMATCHED\", \"application\": \"CANCELLED\"}"
                + " CONFIRM_TIMEOUT").last().asString().contains("\"cancelledAdmissions\": 1");
        assertThatTheSnapshotIsRight();
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-29 ①、AC-15、AC-32 关闭之后和下一轮开始之后，本轮都不再接受写入；下一轮中未匹配的学生可以再报逾期的题目，已匹配的不能")
    void aClosedRoundIsFinal() {
        long withdrawn = apply(2, 2);
        applicationService.withdraw(students.get(2), withdrawn);
        long returned = apply(2, 3);
        List<Long> admissions = admitStudents(firstRound, 2);
        long unconfirmed = admissions.get(1);
        long application = jdbcTemplate.queryForObject("SELECT MAX(id) FROM application", Long.class);
        advanceTo(Stage.CONFIRMING);
        admissionService.confirm(students.get(0), admissions.get(0));
        advanceTo(Stage.CLOSED);

        List<ThrowingCallable> changes = List.of(() -> apply(2, 2), () -> apply(3, 0),
                () -> applicationService.withdraw(students.get(1), application),
                () -> applicationService.withdraw(students.get(2), returned),
                () -> applicationService.updateOrder(students.get(2), firstRound, List.of(returned)),
                () -> admissionService.admit(teacher, application), () -> admissionService.admit(teacher, withdrawn),
                () -> admissionService.admit(teacher, returned),
                () -> applicationService.returnToStudent(teacher, withdrawn, null),
                () -> applicationService.returnToStudent(teacher, returned, null));
        assertRejected(ErrorCode.CONFIRM_EXPIRED, () -> admissionService.confirm(students.get(1), unconfirmed));
        changes.forEach(change -> assertRejected(ErrorCode.STAGE_CLOSED, change));

        advance();
        assertRejected(ErrorCode.CONFIRM_EXPIRED, () -> admissionService.confirm(students.get(1), unconfirmed));
        changes.forEach(change -> assertRejected(ErrorCode.STAGE_CLOSED, change));
        applicationService.save(students.get(1), secondRound, topics.get(1), null);
        assertRejected(ErrorCode.STUDENT_ALREADY_ADMITTED,
                () -> applicationService.save(students.get(0), secondRound, topics.get(3), null));
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-65 最后一个双选轮结算后没有未匹配的学生：调剂轮由 SYSTEM 置为 SKIPPED 并关闭；重复请求返回当前数据")
    void skipsANeedlessAllocation() {
        keepTheFirstStudent();
        beginTheSecondRound();
        long admission = admitStudents(secondRound, 1).get(0);
        advanceTo(Stage.CONFIRMING);
        admissionService.confirm(students.get(0), admission);

        BatchDetails batch = advance();

        assertThat(batch.currentStage()).isEqualTo(new StageRef(3, Stage.SKIPPED));
        assertThat(batch.schedule().rounds()).extracting(Round::getStatus).containsOnly(RoundStatus.CLOSED);
        assertThat(jdbcTemplate.queryForList("SELECT id FROM allocation_run")).isEmpty();
        assertThat(jdbcTemplate.queryForObject("SELECT random_seed FROM selection_batch", Long.class)).isNull();
        assertThat(testData.operationLogs()).last().isEqualTo("ADVANCE_STAGE ROUND " + rounds.get(2).getId()
                + " by SYSTEM -> {\"stage\": {\"stage\": \"SKIPPED\", \"roundNo\": 3}}");
        Object settled = testData.businessRows();
        StageRef confirming = new StageRef(2, Stage.CONFIRMING);
        assertThat(advanceService.advance(secondRound, confirming, null, admin).currentStage())
                .isEqualTo(new StageRef(3, Stage.SKIPPED));
        assertThat(testData.businessRows()).isEqualTo(settled);
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-36 最后一个双选轮中只有逾期未确认的学生：结算后回到未匹配，调剂轮不跳过，可以推进到调剂志愿填报")
    void keepsTheAllocationForAnUnconfirmedAdmission() {
        keepTheFirstStudent();
        beginTheSecondRound();
        admitStudents(secondRound, 1);

        advanceTo(Stage.CLOSED);

        assertThat(batchService.get(batchId).currentStage()).isEqualTo(new StageRef(2, Stage.CLOSED));
        assertThat(jdbcTemplate.queryForList("SELECT match_status FROM batch_student", String.class))
                .containsExactly("UNMATCHED");
        assertThatTheSnapshotIsRight();
        assertThat(advance().currentStage()).isEqualTo(new StageRef(3, Stage.PREF_FILLING));
        reconciliation.verify();
    }

    @Test
    @DisplayName("最后一个双选轮结算后还有未匹配的学生：调剂轮仍未开始")
    void keepsTheAllocationForThoseWhoAreLeft() {
        beginTheSecondRound();
        advanceTo(Stage.CLOSED);

        BatchDetails batch = batchService.get(batchId);
        assertThat(batch.currentStage()).isEqualTo(new StageRef(2, Stage.CLOSED));
        assertThat(batch.schedule().rounds().get(2).getStatus()).isEqualTo(RoundStatus.NOT_STARTED);
        assertThatTheSnapshotIsRight();
    }

    @Test
    @DisplayName("AC-31 在一个批次中填报、录取、确认和结算，同一师生的另一个批次不变；不在另一批次名单中的学生不能填报它的题目")
    void leavesOtherBatchesAlone() {
        long other = testData.batch();
        long otherRound = testData.dualSelectionRound(other, 1);
        testData.stage(otherRound, "FILLING");
        jdbcTemplate.update("INSERT INTO batch_student (batch_id, student_id, major_id, joined_at) "
                + "SELECT ?, id, major_id, NOW(3) FROM student WHERE user_id = ?", other, students.get(0));
        long teacherId = jdbcTemplate.queryForObject("SELECT id FROM teacher", Long.class);
        testData.teacherQuota(other, teacherId, 5);
        long otherTopic = testData.topic(other, teacherId, 2,
                jdbcTemplate.queryForObject("SELECT id FROM major", Long.class));
        applicationService.save(students.get(0), otherRound, otherTopic, null);
        assertRejected(ErrorCode.ACCESS_DENIED,
                () -> applicationService.save(students.get(1), otherRound, otherTopic, null));
        Object before = rowsOf(other);

        List<Long> admissions = admitStudents(firstRound, 2);
        advanceTo(Stage.CONFIRMING);
        admissionService.confirm(students.get(0), admissions.get(0));
        advance();

        assertThat(rowsOf(other)).isEqualTo(before);
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-54 ③ 推进到后续轮次：总量或专业不足都只警告（CONFIRMATION_REQUIRED），填写原因后继续，写入流水")
    void onlyWarnsBeforeLaterRounds() {
        testData.stage(firstRound, "CLOSED");
        jdbcTemplate.update("UPDATE topic SET review_status = 'WITHDRAWN' WHERE id = ?", topics.get(0));
        StageRef closed = new StageRef(1, Stage.CLOSED);

        assertThat(advanceService.getPreview(secondRound).supply()).satisfies(supply -> {
            assertThat(supply.freePlaces()).isEqualTo(3);
            assertThat(supply.unmatched()).isEqualTo(4);
        });
        assertRejected(ErrorCode.CONFIRMATION_REQUIRED,
                () -> advanceService.advance(secondRound, closed, null, admin),
                "合计：可录名额 3 / 未匹配人数 4", "计算机：可录名额 3 / 未匹配人数 4");

        assertThat(advanceService.advance(secondRound, closed, "人工兜底", admin).currentStage())
                .isEqualTo(new StageRef(2, Stage.FILLING));
        assertThat(testData.operationLogs()).last().asString().endsWith(" 人工兜底")
                .contains("\"unmatched\": 4", "\"freePlaces\": 3", "\"shortMajors\": [{");
        assertThat(batchService.get(batchId).schedule().rounds()).extracting(Round::getStatus)
                .containsExactly(RoundStatus.CLOSED, RoundStatus.IN_PROGRESS, RoundStatus.NOT_STARTED);
    }

    @Test
    @DisplayName("AC-55 ② 提前推进分段：本阶段在推进时刻结束，下一阶段同时开始，其余时间窗不变，写入流水")
    void movesTheTimeWindows() {
        List<StageWindow> before = batchService.get(batchId).schedule().stages();

        List<StageWindow> after = advance().schedule().stages();

        assertThat(after.get(1).endAt()).isEqualTo(after.get(2).startAt()).isBefore(before.get(1).endAt());
        assertThat(after.get(2).endAt()).isEqualTo(before.get(2).endAt());
        assertThat(after.subList(3, after.size())).isEqualTo(before.subList(3, before.size()));
        assertThat(testData.operationLogs()).last().asString().contains(after.get(2).startAt().toString());
    }

    @Test
    @DisplayName("AC-55 ③ 截止时间已过、尚未推进时延长：该阶段重新开放，之后各阶段顺延，流水记录原因；相同的请求不再写入")
    void extendsAStageThatIsOver() {
        testData.endTime(firstRound);
        assertRejected(ErrorCode.STAGE_CLOSED, () -> apply(0, 0));
        List<StageWindow> before = batchService.get(batchId).schedule().stages();
        StageRef filling = new StageRef(1, Stage.FILLING);
        Instant end = before.get(1).endAt().plus(Duration.ofHours(1));

        List<StageWindow> after = batchService.extendStage(batchId, filling, end, "系统故障", admin).schedule().stages();

        assertThat(after.subList(0, 1)).isEqualTo(before.subList(0, 1));
        assertThat(after.get(1).startAt()).isEqualTo(before.get(1).startAt());
        assertThat(after.get(1).endAt()).isEqualTo(end);
        for (int index = 2; index < before.size(); index++) {
            assertThat(Duration.between(before.get(index).startAt(), after.get(index).startAt())).hasHours(1);
            assertThat(Duration.between(before.get(index).endAt(), after.get(index).endAt())).hasHours(1);
        }
        assertThat(batchService.get(batchId).schedule().stages()).isEqualTo(after);
        assertThat(testData.operationLogs()).last().asString().startsWith("EXTEND_STAGE BATCH " + batchId
                + " by root-admin ").endsWith(" 系统故障").contains(end.toString());
        apply(0, 0);

        Object extended = testData.businessRows();
        batchService.extendStage(batchId, filling, end, "系统故障", admin);
        assertThat(testData.businessRows()).isEqualTo(extended);
    }

    @Test
    @DisplayName("AC-55 ④ 延长已推进的阶段、尚未开始的阶段和没有截止时间的阶段：INVALID_STATE_TRANSITION；提早或已过的时间：VALIDATION_FAILED")
    void extendsThePresentStageOnly() {
        advance();
        Instant later = clock.instant().plus(Duration.ofDays(30));
        for (StageRef stage : List.of(new StageRef(null, Stage.TOPIC_REVIEW), new StageRef(1, Stage.FILLING),
                new StageRef(1, Stage.PROCESSING_2), new StageRef(2, Stage.PROCESSING_1))) {
            assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                    () -> batchService.extendStage(batchId, stage, later, "原因", admin));
        }
        StageRef present = new StageRef(1, Stage.PROCESSING_1);
        Instant end = batchService.get(batchId).stageEndAt();
        assertRejected(ErrorCode.VALIDATION_FAILED,
                () -> batchService.extendStage(batchId, present, end.minusMillis(1), "原因", admin), LATER);
        testData.endTime(firstRound);
        assertRejected(ErrorCode.VALIDATION_FAILED, () -> batchService.extendStage(batchId, present,
                batchService.get(batchId).stageEndAt().plusMillis(1), "原因", admin), LATER);

        testData.stage(firstRound, "CLOSED");
        StageRef closed = new StageRef(1, Stage.CLOSED);
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                () -> batchService.extendStage(batchId, closed, later, "原因", admin));

        // What is wrong with the request itself comes first, also in a closed batch
        jdbcTemplate.update("UPDATE selection_batch SET status = 'CLOSED'");
        assertRejected(ErrorCode.VALIDATION_FAILED,
                () -> batchService.extendStage(batchId, closed, clock.instant(), "原因", admin), LATER);
        assertRejected(ErrorCode.VALIDATION_FAILED,
                () -> batchService.extendStage(batchId, closed, Instant.MAX, "原因", admin));
        assertRejected(ErrorCode.STAGE_CLOSED,
                () -> batchService.extendStage(batchId, closed, later, "原因", admin));
    }

    @Test
    @DisplayName("AC-56 ① 已占用比录取数多 1：RECONCILIATION_FAILED，没有退回申请；修正后推进成功")
    void refusesInconsistentData() {
        long application = apply(0, 0);
        advance();
        jdbcTemplate.update("UPDATE topic SET occupied = 1 WHERE id = ?", topics.get(3));
        Object before = testData.businessRows();
        assertThatThrownBy(this::advance).isInstanceOfSatisfying(BusinessException.class,
                exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.RECONCILIATION_FAILED));
        assertThat(testData.businessRows()).isEqualTo(before);

        jdbcTemplate.update("UPDATE topic SET occupied = 0");
        advance();
        assertThat(applications()).containsExactly(application + " RETURNED PHASE_TIMEOUT");
    }

    @ParameterizedTest(name = "{0}: {1} -> {2}")
    @CsvSource({"1, FILLING, 1 PROCESSING_1", "1, PROCESSING_1, 1 PROCESSING_2", "1, PROCESSING_2, 1 PROCESSING_3",
            "1, PROCESSING_3, 1 CONFIRMING", "1, CONFIRMING, 1 CLOSED", "1, CLOSED, 2 FILLING",
            "2, FILLING, 2 PROCESSING_1", "2, CLOSED, 3 PREF_FILLING", "3, PREF_FILLING, 3 PREF_CLOSED"})
    @DisplayName("AC-32 DS-1 至 DS-5、AS-1、AS-2 只能从当前阶段推进到下一阶段；同一管理员重复请求返回当前数据，他人和其他阶段被拒绝")
    void goesFromEachStageToTheNextOnly(int roundNo, Stage stage, String expected) {
        rounds.subList(0, roundNo - 1).forEach(round -> testData.stage(round.getId(), "CLOSED"));
        testData.stage(rounds.get(roundNo - 1).getId(), stage.name());
        jdbcTemplate.update("UPDATE selection_round SET stage_changed_by = NULL");
        StageRef present = new StageRef(roundNo, stage);
        long target = rounds.get(Integer.parseInt(expected.substring(0, 1)) - 1).getId();
        for (Round round : rounds) {
            for (Stage from : Stage.values()) {
                StageRef other = new StageRef(round.getRoundNo(), from);
                if (!other.equals(present)) {
                    assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                            () -> advanceService.advance(target, other, null, admin));
                }
            }
            if (round.getId() != target) {
                assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                        () -> advanceService.advance(round.getId(), present, null, admin));
                assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> advanceService.getPreview(round.getId()));
            }
        }

        StageRef next = advanceService.getPreview(target).nextStage();
        assertThat(next.roundNo() + " " + next.stage()).isEqualTo(expected);
        assertThat(advanceService.advance(target, present, null, admin).currentStage()).isEqualTo(next);
        Object advanced = testData.businessRows();
        assertThat(advanceService.advance(target, present, null, admin).currentStage()).isEqualTo(next);
        assertThat(testData.businessRows()).isEqualTo(advanced);
        long otherAdmin = testData.admin("other-admin");
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                () -> advanceService.advance(target, present, null, otherAdmin));
    }

    @ParameterizedTest
    @EnumSource(names = {"PREF_CLOSED", "FROZEN", "COMMITTED", "SKIPPED"})
    @DisplayName("AS-2 之后的阶段由调剂决定，不能用推进接口改变")
    void leavesTheRestToTheAllocation(Stage stage) {
        rounds.subList(0, 2).forEach(round -> testData.stage(round.getId(), "CLOSED"));
        long allocationRound = rounds.get(2).getId();
        testData.stage(allocationRound, stage.name());

        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> advanceService.getPreview(allocationRound));
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                () -> advanceService.advance(allocationRound, new StageRef(3, stage), null, admin));
    }

    @Test
    @DisplayName("K = 1：第 1 分段之后直接进入确认阶段")
    void skipsMissingProcessingStages() {
        jdbcTemplate.update("UPDATE selection_round SET preference_limit = 1");
        jdbcTemplate.update("DELETE FROM round_stage WHERE stage_type IN ('PROCESSING_2', 'PROCESSING_3')");
        advance();

        assertThat(advance().currentStage()).isEqualTo(new StageRef(1, Stage.CONFIRMING));
    }

    private void keepTheFirstStudent() {
        jdbcTemplate.update("""
                DELETE FROM batch_student WHERE student_id NOT IN (SELECT id FROM student WHERE user_id = ?)
                """, students.get(0));
    }

    private List<List<Map<String, Object>>> rowsOf(long batch) {
        return Stream.of("batch_student t WHERE t.batch_id = ?", "teacher_quota t WHERE t.batch_id = ?",
                        "topic t WHERE t.batch_id = ?", "admission t WHERE t.batch_id = ?",
                        "operation_log t WHERE t.batch_id = ?",
                        "topic_major_quota t JOIN topic p ON p.id = t.topic_id WHERE p.batch_id = ?",
                        "round_topic_limit t JOIN selection_round r ON r.id = t.round_id WHERE r.batch_id = ?",
                        "application t JOIN selection_round r ON r.id = t.round_id WHERE r.batch_id = ?")
                .map(rows -> jdbcTemplate.queryForList("SELECT t.* FROM " + rows, batch)).toList();
    }

    private List<Integer> occupiedTopics() {
        return jdbcTemplate.queryForList("SELECT occupied FROM topic ORDER BY id", Integer.class);
    }

    /** Compares the latest snapshot with the unmatched participants and the free places of the moment. */
    private void assertThatTheSnapshotIsRight() {
        assertThat(jdbcTemplate.queryForList("""
                SELECT j.id
                FROM round_settlement s, JSON_TABLE(s.unmatched_students, '$[*]' COLUMNS (id BIGINT PATH '$')) j
                WHERE s.round_id = (SELECT MAX(round_id) FROM round_settlement)
                """, Long.class)).containsExactlyInAnyOrderElementsOf(jdbcTemplate.queryForList(
                "SELECT student_id FROM batch_student WHERE match_status = 'UNMATCHED'", Long.class));
        assertThat(jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' ', j.topic_id, j.topic_places, j.teacher_places, j.major_id, j.major_places)
                FROM round_settlement s, JSON_TABLE(s.free_places, '$[*]' COLUMNS (
                    topic_id BIGINT PATH '$.topicId', topic_places INT PATH '$.topicPlaces',
                    teacher_places INT PATH '$.teacherPlaces', NESTED PATH '$.majors[*]' COLUMNS (
                        major_id BIGINT PATH '$.majorId', major_places INT PATH '$.places'))) j
                WHERE s.round_id = (SELECT MAX(round_id) FROM round_settlement)
                """, String.class)).isNotEmpty().containsExactlyInAnyOrderElementsOf(jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' ', t.id, t.capacity - t.occupied, p.capacity - p.occupied, q.major_id,
                                 q.effective_quota - q.occupied)
                FROM topic t
                JOIN teacher_quota p ON p.batch_id = t.batch_id AND p.teacher_id = t.teacher_id
                JOIN topic_major_quota q ON q.topic_id = t.id
                WHERE t.occupied < t.capacity
                """, String.class));
    }

    private int rankOf(long applicationId) {
        return applicationService.get(applicationId).getPreferenceRank();
    }
}
