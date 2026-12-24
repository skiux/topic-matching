package com.topicmatching.support;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Component;

import com.topicmatching.quota.QuotaService;

import lombok.RequiredArgsConstructor;

/**
 * Inserts rows directly, without the rules of the services, so that a test can also start from data
 * that the application would not produce.
 */
@Component
@RequiredArgsConstructor
public class TestData {

    private final JdbcClient jdbcClient;
    private final QuotaService quotaService;

    public long major(String name) {
        return insert("INSERT INTO major (name) VALUES (?)", name);
    }

    public long student(String studentNo, long majorId) {
        return insert("""
                INSERT INTO student (user_id, student_no, name, major_id, class_name)
                VALUES (?, ?, CONCAT('学生 ', ?), ?, '一班')
                """, user(studentNo, "STUDENT"), studentNo, studentNo, majorId);
    }

    public long teacher(String teacherNo) {
        return insert("INSERT INTO teacher (user_id, teacher_no, name) VALUES (?, ?, CONCAT('教师 ', ?))",
                user(teacherNo, "TEACHER"), teacherNo, teacherNo);
    }

    /** Returns the id of the account. */
    public long admin(String username) {
        return user(username, "ADMIN");
    }

    /** A batch that has been started. */
    public long batch() {
        return insert("INSERT INTO selection_batch (name, status, created_at) VALUES ('批次', 'IN_PROGRESS', NOW(3))");
    }

    /** The window of the topic review, which began an hour ago and ends in an hour. */
    public void topicReview(long batchId) {
        jdbcClient.sql("""
                INSERT INTO batch_stage (batch_id, stage_type, start_at, end_at)
                VALUES (?, 'TOPIC_REVIEW', NOW(3) - INTERVAL 1 HOUR, NOW(3) + INTERVAL 1 HOUR)
                """).param(batchId).update();
    }

    /** A dual selection round that has not started, with three applications per student and six per topic. */
    public long dualSelectionRound(long batchId, int roundNo) {
        return insert("""
                INSERT INTO selection_round
                    (batch_id, round_no, round_type, preference_limit, default_application_limit)
                VALUES (?, ?, 'DUAL_SELECTION', 3, 6)
                """, batchId, roundNo);
    }

    /** An allocation round that has not started, with three preferences per student. */
    public long allocationRound(long batchId, int roundNo) {
        return insert("""
                INSERT INTO selection_round (batch_id, round_no, round_type, preference_limit)
                VALUES (?, ?, 'ALLOCATION', 3)
                """, batchId, roundNo);
    }

    /**
     * Puts the round into the stage, without what the application does when a stage begins or ends. A stage that
     * has no time window yet gets one that began an hour ago and ends in an hour.
     */
    public void stage(long roundId, String stage) {
        jdbcClient.sql("UPDATE selection_round SET status = ?, stage = ? WHERE id = ?")
                .params(List.of("CLOSED", "COMMITTED", "SKIPPED").contains(stage) ? "CLOSED" : "IN_PROGRESS",
                        stage, roundId).update();
        if (!List.of("CLOSED", "PREF_CLOSED", "FROZEN", "COMMITTED", "SKIPPED").contains(stage)) {
            jdbcClient.sql("""
                    INSERT IGNORE INTO round_stage (round_id, stage_type, start_at, end_at)
                    VALUES (?, ?, NOW(3) - INTERVAL 1 HOUR, NOW(3) + INTERVAL 1 HOUR)
                    """).params(roundId, stage).update();
        }
    }

    /** Puts the round into the stage in which the teacher decides on the application. */
    public void processingStage(long applicationId) {
        Map<String, Object> application = jdbcClient
                .sql("SELECT round_id, preference_rank FROM application WHERE id = ?").param(applicationId)
                .query().singleRow();
        stage((long) application.get("round_id"), "PROCESSING_" + application.get("preference_rank"));
    }

    /** The time of the stage is over, but the administrator has not gone on. */
    public void endTime(long roundId) {
        jdbcClient.sql("""
                UPDATE round_stage s
                JOIN selection_round r ON r.id = s.round_id AND r.stage = s.stage_type
                SET s.end_at = NOW(3)
                WHERE r.id = ?
                """).param(roundId).update();
    }

    /** The account of a student. */
    public long studentUser(long studentId) {
        return jdbcClient.sql("SELECT user_id FROM student WHERE id = ?").param(studentId).query(Long.class).single();
    }

    /** The account of a teacher. */
    public long teacherUser(long teacherId) {
        return jdbcClient.sql("SELECT user_id FROM teacher WHERE id = ?").param(teacherId).query(Long.class).single();
    }

    /** Adds the student to the batch with the student's present major. */
    public void participant(long batchId, long studentId) {
        jdbcClient.sql("""
                INSERT INTO batch_student (batch_id, student_id, major_id, joined_at)
                SELECT ?, id, major_id, NOW(3) FROM student WHERE id = ?
                """).params(batchId, studentId).update();
    }

    /** Takes a student without open applications and admissions out of all batches (MS-11). */
    public void exclude(String studentNo) {
        jdbcClient.sql("""
                UPDATE batch_student SET match_status = 'EXCLUDED'
                WHERE student_id = (SELECT id FROM student WHERE student_no = ?)
                """).param(studentNo).update();
    }

    /** Creates students of the major and adds them to the batch. */
    public List<Long> participants(long batchId, long majorId, int count) {
        return IntStream.range(0, count).mapToObj(number -> {
            long studentId = student("S" + majorId + "-" + number, majorId);
            participant(batchId, studentId);
            return studentId;
        }).toList();
    }

    public void teacherQuota(long batchId, long teacherId, int capacity) {
        jdbcClient.sql("INSERT INTO teacher_quota (batch_id, teacher_id, capacity) VALUES (?, ?, ?)")
                .params(batchId, teacherId, capacity).update();
    }

    /** An approved topic with its major quotas and application limits; add participants and rounds before. */
    public long topic(long batchId, long teacherId, int capacity, long... eligibleMajors) {
        long topicId = insert("""
                INSERT INTO topic (batch_id, teacher_id, title, capacity, review_status)
                VALUES (?, ?, '题目', ?, 'APPROVED')
                """, batchId, teacherId, capacity);
        for (long majorId : eligibleMajors) {
            jdbcClient.sql("INSERT INTO topic_eligible_major (topic_id, major_id) VALUES (?, ?)")
                    .params(topicId, majorId).update();
        }
        quotaService.saveForApprovedTopic(topicId);
        return topicId;
    }

    /** Inserts the application only; the counter of the round and topic stays as it is. */
    public long application(long roundId, long studentId, long topicId, int rank, String status, String reasonCode) {
        return insert("""
                INSERT INTO application (round_id, student_id, topic_id, preference_rank, status, reason_code,
                                         submitted_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, NOW(3), NOW(3))
                """, roundId, studentId, topicId, rank, status, reasonCode);
    }

    /** Inserts the admission that belongs to an application; the occupied counters stay as they are. */
    public long admission(long applicationId, String status) {
        return insert("""
                INSERT INTO admission (batch_id, student_id, topic_id, teacher_id, major_id, source, status,
                                       application_id, round_id, created_at)
                SELECT t.batch_id, ap.student_id, t.id, t.teacher_id, bs.major_id, 'DUAL_SELECTION', ?,
                       ap.id, ap.round_id, NOW(3)
                FROM application ap
                JOIN topic t ON t.id = ap.topic_id
                JOIN batch_student bs ON bs.batch_id = t.batch_id AND bs.student_id = ap.student_id
                WHERE ap.id = ?
                """, status, applicationId);
    }

    /** All rows that business writes can change, to compare them before and after a rejected request. */
    public Map<String, List<Map<String, Object>>> businessRows() {
        return Stream.of("selection_batch", "batch_stage", "selection_round", "round_stage", "batch_student",
                        "teacher_quota", "topic", "topic_eligible_major", "topic_major_quota", "round_topic_limit",
                        "application", "admission", "allocation_run", "allocation_detail", "publication",
                        "student", "teacher", "operation_log")
                .collect(Collectors.toMap(Function.identity(),
                        table -> jdbcClient.sql("SELECT * FROM " + table).query().listOfRows()));
    }

    /**
     * The entries of the business log from the first to the last, for example
     * {@code UPDATE_TOPIC_CAPACITY TOPIC 7 by admin {"capacity": 2} -> {"capacity": 4}}, followed by the
     * reason code and the reason if there are any.
     */
    public List<String> operationLogs() {
        return jdbcClient.sql("""
                SELECT CONCAT_WS(' ', action, entity_type, entity_id, 'by', COALESCE(username, 'SYSTEM'),
                                 before_state, '->', after_state, reason_code, reason)
                FROM operation_log l
                LEFT JOIN sys_user u ON u.id = l.actor_id
                ORDER BY l.id
                """).query(String.class).list();
    }

    private long user(String username, String role) {
        return insert("""
                INSERT INTO sys_user (username, password_hash, role, enabled, created_at, updated_at)
                VALUES (?, '{noop}password', ?, 1, NOW(3), NOW(3))
                """, username, role);
    }

    private long insert(String sql, Object... values) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbcClient.sql(sql).params(values).update(key);
        return key.getKeyAs(Number.class).longValue();
    }
}
