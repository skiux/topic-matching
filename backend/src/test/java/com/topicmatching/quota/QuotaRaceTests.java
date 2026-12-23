package com.topicmatching.quota;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.Callable;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.support.ConcurrentTest;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.Race;
import com.topicmatching.support.Race.Outcome;
import com.topicmatching.support.TestData;

/** Administrators who change quotas at the same moment. All invariants are checked after every round. */
@SpringBootTest
class QuotaRaceTests {

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private TeacherQuotaService teacherQuotaService;

    @Autowired
    private TestData testData;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long majorId;
    private long batchId;
    private long teacherId;
    private long admin;
    private long otherAdmin;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        majorId = testData.major("计算机");
        batchId = testData.batch();
        testData.participants(batchId, majorId, 1);
        teacherId = testData.teacher("T001");
        admin = testData.admin("root-admin");
        otherAdmin = testData.admin("other-admin");
    }

    @ConcurrentTest
    @DisplayName("BR-07 一人把教师名额从 5 调为 4，另一人同时把容量之和从 4 调为 5：恰好一个成功")
    void theQuotaShrinksWhileACapacityGrows() throws Exception {
        testData.teacherQuota(batchId, teacherId, 5);
        testData.topic(batchId, teacherId, 2, majorId);
        long topicId = testData.topic(batchId, teacherId, 2, majorId);

        List<Outcome<Object>> outcomes = Race.run(List.of(
                () -> updateTeacherQuotas(admin, new TeacherCapacity(teacherId, 4)),
                () -> {
                    quotaService.updateTopicCapacity(topicId, 3, otherAdmin);
                    return null;
                }));

        assertThat(results(outcomes)).containsExactlyInAnyOrder("ok", "QUOTA_SUM_EXCEEDED");
    }

    @ConcurrentTest
    @DisplayName("两人同时首次设置相同教师的名额：都成功，后写的覆盖先写的，流水记录前后的值")
    void twoAdministratorsSetTheFirstQuota() throws Exception {
        long second = testData.teacher("T002");

        List<Outcome<Object>> outcomes = Race.run(List.<Callable<Object>>of(
                () -> updateTeacherQuotas(admin, new TeacherCapacity(teacherId, 1), new TeacherCapacity(second, 1)),
                () -> updateTeacherQuotas(otherAdmin, new TeacherCapacity(second, 2),
                        new TeacherCapacity(teacherId, 2))));

        assertThat(results(outcomes)).containsExactly("ok", "ok");
        List<String> logs = testData.operationLogs();
        assertThat(logs).hasSize(4);
        assertThat(logs.subList(0, 2)).allMatch(log -> log.contains("-admin -> {"));
        assertThat(logs.subList(2, 4)).allMatch(log -> log.contains("} -> {"));
    }

    private Object updateTeacherQuotas(long actorId, TeacherCapacity... capacities) {
        teacherQuotaService.updateAll(batchId, List.of(capacities), actorId);
        return null;
    }

    /** {@code ok} or the error code of each request. */
    private static List<String> results(List<Outcome<Object>> outcomes) {
        return outcomes.stream().map(outcome -> outcome.succeeded() ? "ok"
                : outcome.error() instanceof BusinessException exception ? exception.getCode().name()
                : outcome.error().toString()).toList();
    }
}
