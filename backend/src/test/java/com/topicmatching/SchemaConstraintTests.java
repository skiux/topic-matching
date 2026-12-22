package com.topicmatching;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

/** The constraints of docs/design/database.md, section 3: the last line of defence behind the services. */
@SpringBootTest
class SchemaConstraintTests {

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long majorId;
    private long studentId;
    private long batchId;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        majorId = testData.major("计算机");
        studentId = testData.student("S001", majorId);
        batchId = testData.batch();
    }

    @Test
    @DisplayName("同一批次的轮次序号唯一")
    void roundNumbersAreUniqueInABatch() {
        testData.dualSelectionRound(batchId, 1);

        assertDuplicate("uk_selection_round_no", () -> testData.dualSelectionRound(batchId, 1));
    }

    @Test
    @DisplayName("学生在同一批次只有一条参与记录")
    void aStudentJoinsABatchOnce() {
        testData.participant(batchId, studentId);

        assertDuplicate("batch_student.PRIMARY", () -> testData.participant(batchId, studentId));
    }

    @Test
    @DisplayName("每个批次每个专业只有一条冻结人数")
    void majorCountsAreUniqueInABatch() {
        String insert = """
                INSERT INTO batch_major_count (batch_id, major_id, participant_count, frozen_at)
                VALUES (?, ?, 1, NOW(3))
                """;
        jdbcTemplate.update(insert, batchId, majorId);

        assertDuplicate("batch_major_count.PRIMARY", () -> jdbcTemplate.update(insert, batchId, majorId));
    }

    private static void assertDuplicate(String key, ThrowingCallable statement) {
        assertThatThrownBy(statement).isInstanceOf(DuplicateKeyException.class).hasMessageContaining(key);
    }
}
