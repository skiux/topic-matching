package com.topicmatching.person;

import static com.topicmatching.support.TableFiles.csv;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.quota.MajorOverride;
import com.topicmatching.quota.QuotaService;
import com.topicmatching.support.ConcurrentTest;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.Race;
import com.topicmatching.support.TestData;

@SpringBootTest
class ParticipantServiceTests {

    @Autowired
    private ParticipantService participantService;

    @Autowired
    private PersonService personService;

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private TestData testData;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long admin;
    private long majorA;
    private long majorB;
    private long batchId;
    private long roundId;
    private long teacherId;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        admin = testData.admin("admin");
        majorA = testData.major("A");
        majorB = testData.major("B");
        batchId = testData.batch();
        roundId = testData.dualSelectionRound(batchId, 1);
        teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 10);
    }

    @Test
    @DisplayName("导入参与名单：保存当时的专业，已在名单中的学生不变；每名新增学生一条流水（AC-32 MS-1）")
    void importsParticipants() {
        long present = testData.student("S1", majorA);
        testData.participant(batchId, present);
        long added = testData.student("S2", majorB);

        ParticipantImportResponse response = importStudents("s2", "S1");

        assertThat(response).isEqualTo(new ParticipantImportResponse(1, 1));
        assertThat(participants()).containsExactly("S1 A UNMATCHED", "S2 B UNMATCHED");
        assertThat(testData.operationLogs()).containsExactly("ADD_PARTICIPANT PARTICIPANT " + added
                + " by admin -> {\"status\": \"UNMATCHED\", \"majorId\": " + majorB + "}");

        Object before = testData.businessRows();
        assertThat(importStudents("s2", "S1")).isEqualTo(new ParticipantImportResponse(0, 2));
        assertThat(testData.businessRows()).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-46 参与名单中有重复、缺少或系统中没有的学号：IMPORT_INVALID，列出全部行号，名单不变")
    void rejectsAnInvalidFile() {
        testData.student("S1", majorA);

        BusinessException rejection = assertRejected(ErrorCode.IMPORT_INVALID,
                () -> participantService.saveAll(batchId, new MockMultipartFile("file", "a.csv", null,
                        csv("学号,姓名", "S1,", "s1,", ",张三", "S9,", "T001,")), admin));

        assertThat(rejection.getErrors()).extracting(error -> error.row() + " " + error.reason()).containsExactly(
                "3 与第 2 行重复", "4 不能为空", "5 系统中没有这个学号的学生，请先导入学生",
                "6 系统中没有这个学号的学生，请先导入学生");
    }

    @Test
    @DisplayName("第一轮开始前，导入、补充、更正和删除后，全部题目的配额与按 BR-08 重新计算的结果一致")
    void everyChangeRecalculatesTheQuotas() {
        long majorC = testData.major("C");
        testData.participants(batchId, majorA, 3);
        testData.participants(batchId, majorB, 2);
        long wide = testData.topic(batchId, teacherId, 3, majorA, majorB, majorC);
        long narrow = testData.topic(batchId, teacherId, 2, majorB, majorC);
        long overridden = testData.topic(batchId, teacherId, 3, majorA, majorB);
        quotaService.updateOverrides(overridden, List.of(new MajorOverride(majorA, 3)), "原因", admin);
        assertThat(quotas(wide)).containsExactly(2, 2, 0);
        IntStream.rangeClosed(1, 9).forEach(number -> testData.student("N" + number, majorC));

        importStudents(IntStream.rangeClosed(1, 8).mapToObj(number -> "N" + number).toArray(String[]::new));
        assertThat(quotas(wide)).containsExactly(1, 1, 2);
        assertThat(quotas(narrow)).containsExactly(1, 2);
        assertQuotasFollowTheFormula();

        long studentId = participantService.save(batchId, "N9", "原因", admin).participant().getStudent().getId();
        assertQuotasFollowTheFormula();
        participantService.updateMajor(batchId, studentId, majorA, "原因", admin);
        assertQuotasFollowTheFormula();
        participantService.remove(batchId, studentId, admin);
        assertQuotasFollowTheFormula();
        assertThat(quotas(overridden)).as("The override stays").containsExactly(3, 2);
    }

    @Test
    @DisplayName("AC-81 重算会使配额低于已占用：CAPACITY_BELOW_OCCUPIED，名单和配额不变；先覆盖后可以导入")
    void refusesChangesThatTakeOccupiedPlaces() {
        testData.participants(batchId, majorA, 3);
        List<Long> others = testData.participants(batchId, majorB, 3);
        long topicId = testData.topic(batchId, teacherId, 3, majorA, majorB);
        jdbcTemplate.update("UPDATE topic SET occupied = 2");
        jdbcTemplate.update("UPDATE topic_major_quota SET occupied = 2 WHERE major_id = ?", majorA);
        String[] numbers = IntStream.rangeClosed(1, 6).mapToObj(number -> "N" + number).toArray(String[]::new);
        Stream.of(numbers).forEach(number -> testData.student(number, majorB));

        BusinessException rejection = assertRejected(ErrorCode.CAPACITY_BELOW_OCCUPIED, () -> importStudents(numbers));
        assertThat(rejection.getErrors()).singleElement()
                .satisfies(error -> assertThat(error.reason()).isEqualTo("题目“题目”对“A”的配额将为 1，低于已占用的 2"));

        quotaService.updateOverrides(topicId, List.of(new MajorOverride(majorA, 2)), "预分配", admin);
        importStudents(numbers);
        assertThat(quotas(topicId)).containsExactly(2, 3);

        // Taking the override back would lower the quota as well
        assertRejected(ErrorCode.CAPACITY_BELOW_OCCUPIED,
                () -> quotaService.updateOverrides(topicId, List.of(new MajorOverride(majorA, null)), "原因", admin));
        participantService.remove(batchId, others.get(0), admin);
    }

    @Test
    @DisplayName("AC-51 ① 更正人员的专业：写入流水，参与名单中的专业和配额不变；重复请求不再写入")
    void correctingThePersonKeepsTheSnapshot() {
        long studentId = testData.student("S1", majorA);
        testData.participant(batchId, studentId);
        testData.participants(batchId, majorB, 1);
        long topicId = testData.topic(batchId, teacherId, 2, majorA, majorB);

        personService.updateMajor(studentId, majorB, "转专业", admin);
        personService.updateMajor(studentId, majorB, "转专业", admin);

        assertThat(jdbcTemplate.queryForObject("SELECT major_id FROM student WHERE id = ?", Long.class, studentId))
                .isEqualTo(majorB);
        assertThat(participants()).contains("S1 A UNMATCHED");
        assertThat(quotas(topicId)).containsExactly(1, 1);
        assertThat(testData.operationLogs()).containsExactly("CORRECT_STUDENT_MAJOR STUDENT " + studentId
                + " by admin {\"majorId\": " + majorA + "} -> {\"majorId\": " + majorB + "} 转专业");
    }

    @ParameterizedTest
    @CsvSource({"FILLING, PREF_FILLING, UNMATCHED", "CLOSED, COMMITTED, MANUAL", "CLOSED, SKIPPED, MANUAL"})
    @DisplayName("AC-51 ② 第一轮开始后补充：调剂轮关闭前为 UNMATCHED，关闭后为 MANUAL；配额不变（AC-32 MS-1、MS-2）")
    void addsAStudentAfterTheStart(String stage, String allocationStage, MatchStatus expected) {
        testData.participants(batchId, majorA, 1);
        long topicId = testData.topic(batchId, teacherId, 2, majorA, majorB);
        long studentId = testData.student("S1", majorB);
        testData.stage(roundId, stage);
        testData.stage(testData.allocationRound(batchId, 2), allocationStage);

        ParticipantDetails added = participantService.save(batchId, "s1", "补录", admin).participant();

        assertThat(added.getMatchStatus()).isEqualTo(expected);
        assertThat(quotas(topicId)).containsExactly(2, 0);
        assertThat(testData.operationLogs()).containsExactly("ADD_PARTICIPANT PARTICIPANT " + studentId
                + " by admin -> {\"status\": \"" + expected + "\", \"majorId\": " + majorB + "} 补录");
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("补充已在名单中的学生：同一管理员重复请求不再写入；他人加入的或状态已变化的，INVALID_STATE_TRANSITION")
    void addsAStudentOnlyOnce(MatchStatus status) {
        testData.student("S1", majorA);
        participantService.save(batchId, "S1", "原因", admin);
        jdbcTemplate.update("UPDATE batch_student SET match_status = ?", status.name());

        if (status == MatchStatus.UNMATCHED) {
            Object before = testData.businessRows();
            participantService.save(batchId, "S1", "原因", admin);
            assertThat(testData.businessRows()).isEqualTo(before);
        } else {
            assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                    () -> participantService.save(batchId, "S1", "原因", admin));
        }
        long other = testData.admin("other-admin");
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> participantService.save(batchId, "S1", "原因", other));
    }

    @Test
    @DisplayName("第一轮开始前更正专业快照：已有录取的学生也可以；写入流水，重复请求不再写入")
    void correctsTheSnapshotBeforeTheStart() {
        long studentId = testData.participants(batchId, majorA, 1).get(0);
        jdbcTemplate.update("UPDATE batch_student SET match_status = 'MATCHED'");

        participantService.updateMajor(batchId, studentId, majorB, "录错", admin);
        ParticipantDetails repeated = participantService.updateMajor(batchId, studentId, majorB, "录错", admin);

        assertThat(repeated.getMajor().getId()).isEqualTo(majorB);
        assertThat(repeated.getPresentMajor().getId()).isEqualTo(majorA);
        assertThat(testData.operationLogs()).containsExactly("CORRECT_PARTICIPANT_MAJOR PARTICIPANT " + studentId
                + " by admin {\"majorId\": " + majorA + "} -> {\"majorId\": " + majorB + "} 录错");
    }

    @ParameterizedTest
    @CsvSource({"SUBMITTED, UNMATCHED, false", "ADMITTED, MATCHED, false", "CONFIRMED, MATCHED, false",
            "WITHDRAWN, UNMATCHED, true", "RETURNED, UNMATCHED, true", "CANCELLED, UNMATCHED, true",
            "CONFIRMED, UNMATCHED, true"})
    @DisplayName("AC-51 ③ 第一轮开始后更正专业快照：有录取或未处理完的志愿时 INVALID_STATE_TRANSITION，否则成功，配额不变")
    void correctsTheSnapshotAfterTheStart(String application, String status, boolean allowed) {
        List<Long> students = testData.participants(batchId, majorA, 2);
        long topicId = testData.topic(batchId, teacherId, 2, majorA, majorB);
        testData.stage(roundId, "PROCESSING_1");
        testData.application(roundId, students.get(0), topicId, 1, application, null);
        jdbcTemplate.update("UPDATE batch_student SET match_status = ? WHERE student_id = ?", status, students.get(0));

        ThrowingCallable request =
                () -> participantService.updateMajor(batchId, students.get(0), majorB, "原因", admin);

        if (allowed) {
            participantService.updateMajor(batchId, students.get(0), majorB, "原因", admin);
            assertThat(participants()).contains("S" + majorA + "-0 B " + status);
            assertThat(quotas(topicId)).containsExactly(2, 0);
        } else {
            assertRejected(ErrorCode.INVALID_STATE_TRANSITION, request);
        }
    }

    @ParameterizedTest
    @CsvSource({"UNMATCHED,", "MATCHED, STUDENT_ALREADY_ADMITTED", "EXCLUDED, STUDENT_EXCLUDED_FROM_BATCH",
            "ALLOCATING, INVALID_STATE_TRANSITION", "MANUAL, INVALID_STATE_TRANSITION"})
    @DisplayName("AC-32 MS-15 第一轮开始前移出参与名单：只限 UNMATCHED，写入流水")
    void removesAParticipant(MatchStatus status, ErrorCode expected) {
        long studentId = testData.participants(batchId, majorA, 1).get(0);
        jdbcTemplate.update("UPDATE batch_student SET match_status = ?", status.name());

        if (expected != null) {
            assertRejected(expected, () -> participantService.remove(batchId, studentId, admin));
            return;
        }
        participantService.remove(batchId, studentId, admin);
        assertThat(participants()).isEmpty();
        assertThat(testData.operationLogs()).containsExactly("REMOVE_PARTICIPANT PARTICIPANT " + studentId
                + " by admin {\"status\": \"UNMATCHED\", \"majorId\": " + majorA + "} ->");
        assertRejected(ErrorCode.NOT_FOUND, () -> participantService.remove(batchId, studentId, admin));
    }

    @ParameterizedTest
    @ValueSource(strings = {"FILLING", "CLOSED"})
    @DisplayName("AC-51 ④ 第一轮开始后不能导入名单或从名单中删除：STAGE_CLOSED")
    void theListIsFixedAfterTheStart(String stage) {
        long studentId = testData.participants(batchId, majorA, 1).get(0);
        testData.student("S1", majorA);
        testData.stage(roundId, stage);

        assertRejected(ErrorCode.STAGE_CLOSED, () -> participantService.remove(batchId, studentId, admin));
        assertRejected(ErrorCode.STAGE_CLOSED, () -> importStudents("S1"));
    }

    @Test
    @DisplayName("批次已结束：所有修改 STAGE_CLOSED；批次、学生或专业不存在先报告 NOT_FOUND")
    void reportsMissingThingsBeforeAClosedBatch() {
        long studentId = testData.participants(batchId, majorA, 1).get(0);
        testData.student("S1", majorA);
        jdbcTemplate.update("UPDATE selection_batch SET status = 'CLOSED'");

        List<ThrowingCallable> closed = List.of(
                () -> importStudents("S1"),
                () -> participantService.save(batchId, "S1", "原因", admin),
                () -> participantService.updateMajor(batchId, studentId, majorB, "原因", admin),
                () -> participantService.remove(batchId, studentId, admin));
        closed.forEach(request -> assertRejected(ErrorCode.STAGE_CLOSED, request));

        List<ThrowingCallable> missing = List.of(
                () -> participantService.saveAll(0, file("S1"), admin),
                () -> participantService.save(0, "S1", "原因", admin),
                () -> participantService.save(batchId, "S9", "原因", admin),
                () -> participantService.updateMajor(batchId, 0, majorB, "原因", admin),
                () -> participantService.updateMajor(batchId, studentId, 0, "原因", admin),
                () -> participantService.remove(batchId, 0, admin),
                () -> personService.updateMajor(0, majorB, "原因", admin),
                () -> personService.updateMajor(studentId, 0, "原因", admin));
        missing.forEach(request -> assertRejected(ErrorCode.NOT_FOUND, request));
    }

    @ConcurrentTest
    @DisplayName("同时补充学生、更正快照和调整题目容量：都成功，配额与按 BR-08 重新计算的结果一致")
    void concurrentChangesOfTheList() throws Exception {
        List<Long> present = testData.participants(batchId, majorA, 6);
        testData.participants(batchId, majorB, 1);
        long topicId = testData.topic(batchId, teacherId, 4, majorA, majorB);
        testData.topic(batchId, teacherId, 2, majorA, majorB);
        IntStream.range(0, 4).forEach(number -> testData.student("N" + number, majorB));

        List<Callable<Void>> tasks = new ArrayList<>();
        Consumer<Runnable> add = task -> tasks.add(() -> {
            task.run();
            return null;
        });
        IntStream.range(0, 4).forEach(number ->
                add.accept(() -> participantService.save(batchId, "N" + number, "原因", admin)));
        IntStream.range(0, 2).forEach(number ->
                add.accept(() -> participantService.updateMajor(batchId, present.get(number), majorB, "原因", admin)));
        add.accept(() -> quotaService.updateTopicCapacity(topicId, 7, admin));
        List<Race.Outcome<Void>> outcomes = Race.run(tasks);

        assertThat(outcomes).allSatisfy(outcome -> assertThat(outcome.error()).isNull());
        assertThat(participants()).hasSize(11);
        assertQuotasFollowTheFormula();
    }

    private ParticipantImportResponse importStudents(String... numbers) {
        return participantService.saveAll(batchId, file(numbers), admin);
    }

    private static MockMultipartFile file(String... numbers) {
        return new MockMultipartFile("file", "a.csv", null, csv("学号\r\n" + String.join("\r\n", numbers)));
    }

    /** Number, major of the snapshot and status. */
    private List<String> participants() {
        return jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' ', s.student_no, m.name, bs.match_status)
                FROM batch_student bs JOIN student s ON s.id = bs.student_id JOIN major m ON m.id = bs.major_id
                ORDER BY s.student_no
                """, String.class);
    }

    /** The effective quotas in the order of the majors. */
    private List<Integer> quotas(long topicId) {
        return jdbcTemplate.queryForList(
                "SELECT effective_quota FROM topic_major_quota WHERE topic_id = ? ORDER BY major_id",
                Integer.class, topicId);
    }

    /** BR-08 once more in SQL, from the present participants. */
    private void assertQuotasFollowTheFormula() {
        assertThat(jdbcTemplate.queryForList("""
                WITH quota AS (
                    SELECT q.topic_id, q.major_id, q.calculated_quota, t.capacity,
                           (SELECT COUNT(*) FROM batch_student bs
                            WHERE bs.batch_id = t.batch_id AND bs.major_id = q.major_id) AS n
                    FROM topic_major_quota q JOIN topic t ON t.id = q.topic_id),
                expected AS (
                    SELECT quota.*, LEAST(capacity, CEIL(n * capacity / SUM(n) OVER (PARTITION BY topic_id))) AS value
                    FROM quota)
                SELECT * FROM expected WHERE calculated_quota <> value
                """)).isEmpty();
    }

    /** Also checks that the rejected request has changed nothing. */
    private BusinessException assertRejected(ErrorCode code, ThrowingCallable request) {
        Object before = testData.businessRows();
        List<BusinessException> rejection = new ArrayList<>();
        assertThatThrownBy(request).isInstanceOfSatisfying(BusinessException.class, rejection::add);
        assertThat(rejection.get(0).getCode()).isEqualTo(code);
        assertThat(testData.businessRows()).isEqualTo(before);
        return rejection.get(0);
    }
}
