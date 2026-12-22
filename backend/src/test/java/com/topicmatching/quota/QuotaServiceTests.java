package com.topicmatching.quota;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

@SpringBootTest
class QuotaServiceTests {

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long computing;
    private long software;
    private long network;
    private long batchId;
    private long teacherId;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        computing = testData.major("计算机");
        software = testData.major("软件");
        network = testData.major("网络");
        batchId = testData.batch();
        teacherId = testData.teacher("T001");
    }

    @Test
    @DisplayName("AC-53 ① 审核通过的题目按参与名单的人数生成各面向专业的配额")
    void createsTheMajorQuotasOfAnApprovedTopic() {
        testData.participants(batchId, computing, 12);
        testData.participants(batchId, software, 6);
        testData.participants(batchId, network, 2);

        assertThat(effectiveQuotas(testData.topic(batchId, teacherId, 1, computing, software, network)))
                .containsExactly(1, 1, 1);
        assertThat(effectiveQuotas(testData.topic(batchId, teacherId, 2, computing, software, network)))
                .containsExactly(2, 1, 1);
        assertThat(effectiveQuotas(testData.topic(batchId, teacherId, 3, computing, software, network)))
                .containsExactly(2, 1, 1);
        assertThat(effectiveQuotas(testData.topic(batchId, teacherId, 4, software, network))).containsExactly(3, 1);
    }

    @Test
    @DisplayName("有效配额取覆盖值，没有覆盖值时取计算值")
    void theOverrideTakesPrecedence() {
        testData.participants(batchId, computing, 1);
        testData.participants(batchId, software, 1);
        long topicId = testData.topic(batchId, teacherId, 2, computing, software);

        jdbcTemplate.update("UPDATE topic_major_quota SET override_quota = 2 WHERE major_id = ?", computing);
        assertThat(effectiveQuotas(topicId)).containsExactly(2, 1);

        jdbcTemplate.update("UPDATE topic_major_quota SET override_quota = 0 WHERE major_id = ?", computing);
        assertThat(effectiveQuotas(topicId)).containsExactly(0, 1);

        jdbcTemplate.update("UPDATE topic_major_quota SET override_quota = NULL WHERE major_id = ?", computing);
        assertThat(effectiveQuotas(topicId)).containsExactly(1, 1);
    }

    @Test
    @DisplayName("为本批次每个有默认选报上限的轮次生成一行限额")
    void createsTheApplicationLimitsOfAnApprovedTopic() {
        testData.dualSelectionRound(testData.batch(), 1);
        long firstRound = testData.dualSelectionRound(batchId, 1);
        long secondRound = testData.dualSelectionRound(batchId, 2);
        jdbcTemplate.update("UPDATE selection_round SET default_application_limit = 9 WHERE id = ?", secondRound);
        testData.allocationRound(batchId, 3);

        long topicId = testData.topic(batchId, teacherId, 1, computing);

        assertThat(jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' ', round_id, topic_id, application_limit, active_count)
                FROM round_topic_limit ORDER BY round_id
                """, String.class)).containsExactly(
                        firstRound + " " + topicId + " 6 0", secondRound + " " + topicId + " 9 0");
    }

    private List<Integer> effectiveQuotas(long topicId) {
        return jdbcTemplate.queryForList(
                "SELECT effective_quota FROM topic_major_quota WHERE topic_id = ? ORDER BY major_id",
                Integer.class, topicId);
    }
}
