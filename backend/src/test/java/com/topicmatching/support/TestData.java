package com.topicmatching.support;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * Inserts rows directly, without the rules of the services, so that a test can also start from data
 * that the application would not produce.
 */
@Component
@RequiredArgsConstructor
public class TestData {

    private final JdbcClient jdbcClient;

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

    /** A batch that has been started. */
    public long batch() {
        return insert("INSERT INTO selection_batch (name, status, created_at) VALUES ('批次', 'IN_PROGRESS', NOW(3))");
    }

    /** A dual selection round that has not started, with three applications per student and six per topic. */
    public long dualSelectionRound(long batchId, int roundNo) {
        return insert("""
                INSERT INTO selection_round
                    (batch_id, round_no, round_type, preference_limit, default_application_limit)
                VALUES (?, ?, 'DUAL_SELECTION', 3, 6)
                """, batchId, roundNo);
    }

    /** Adds the student to the batch with the student's present major. */
    public void participant(long batchId, long studentId) {
        jdbcClient.sql("""
                INSERT INTO batch_student (batch_id, student_id, major_id, joined_at)
                SELECT ?, id, major_id, NOW(3) FROM student WHERE id = ?
                """).params(batchId, studentId).update();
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
