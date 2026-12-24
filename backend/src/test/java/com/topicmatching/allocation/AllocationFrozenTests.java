package com.topicmatching.allocation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.topicmatching.admission.AdmissionService;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.person.ParticipantService;
import com.topicmatching.quota.MajorOverride;
import com.topicmatching.quota.QuotaService;
import com.topicmatching.quota.TeacherCapacity;
import com.topicmatching.quota.TeacherQuotaService;
import com.topicmatching.topic.TopicService;

/** While the round is frozen, nothing changes that the plan depends on (docs/design/allocation.md, section 5.6). */
class AllocationFrozenTests extends AllocationScenario {

    @Autowired
    private TeacherQuotaService teacherQuotaService;

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private TopicService topicService;

    @Autowired
    private AdmissionService admissionService;

    @Autowired
    private ParticipantService participantService;

    private long teacherId;
    private long mathematics;
    private long admission;

    @BeforeEach
    void findTheRows() {
        teacherId = jdbcTemplate.queryForObject("SELECT id FROM teacher", Long.class);
        mathematics = jdbcTemplate.queryForObject("SELECT id FROM major WHERE name = '数学'", Long.class);
        admission = jdbcTemplate.queryForObject("SELECT id FROM admission", Long.class);
        testData.student("S7", mathematics);
    }

    @Test
    @DisplayName("AC-66 冻结后调整（含调增）名额、容量和配额，撤题，指派，解除，标记和取消 EXCLUDED，修改参与名单："
            + "ALLOCATION_FROZEN；作废后可以执行")
    void refusesEveryChangeOfTheInput() {
        List<ThrowingCallable> changes = List.of(
                () -> teacherQuotaService.updateAll(batchId, List.of(new TeacherCapacity(teacherId, 21)), admin),
                () -> quotaService.updateOverrides(topics.get("G"), List.of(new MajorOverride(mathematics, 1)), "原因",
                        admin),
                () -> quotaService.updateTopicCapacity(topics.get("G"), 2, admin),
                () -> topicService.withdrawAsAdmin(admin, topics.get("F")),
                () -> admissionService.revoke(admin, admission, "原因"),
                () -> participantService.save(batchId, "S7", "原因", admin),
                () -> participantService.updateMajor(batchId, students.get("S4"), majorOf("S1"), "原因", admin),
                () -> participantService.exclude(batchId, students.get("S1"), "原因", admin),
                () -> participantService.readmit(batchId, students.get("S6"), "原因", admin));
        long run = freeze().getId();

        changes.forEach(change -> assertRejected(ErrorCode.ALLOCATION_FROZEN, change));
        // Reported before the state of the student, who is on the list already
        assertRejected(ErrorCode.ALLOCATION_FROZEN, () -> participantService.save(batchId, "S1", "原因", admin));
        assertRejected(ErrorCode.ALLOCATION_FROZEN,
                () -> admissionService.assign(admin, batchId, students.get("S4"), topics.get("D"), "原因", false));

        allocationService.voidPlan(run, "调整名额", admin);
        assertThat(changes).allSatisfy(ThrowingCallable::call);
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-66 冻结后调减名额、容量和配额同样返回 ALLOCATION_FROZEN")
    void refusesLowerNumbers() {
        quotaService.updateTopicCapacity(topics.get("G"), 3, admin);
        freeze();

        for (ThrowingCallable change : List.<ThrowingCallable>of(
                () -> teacherQuotaService.updateAll(batchId, List.of(new TeacherCapacity(teacherId, 19)), admin),
                () -> quotaService.updateTopicCapacity(topics.get("G"), 2, admin),
                () -> quotaService.updateOverrides(topics.get("G"), List.of(new MajorOverride(mathematics, 1)), "原因",
                        admin))) {
            assertRejected(ErrorCode.ALLOCATION_FROZEN, change);
        }
    }

    @Test
    @DisplayName("与现有的值相同的请求在冻结期间也按重复请求处理，不报错，不写入")
    void acceptsWhatChangesNothing() {
        freeze();
        Object frozen = testData.businessRows();

        teacherQuotaService.updateAll(batchId, List.of(new TeacherCapacity(teacherId, 20)), admin);
        quotaService.updateTopicCapacity(topics.get("G"), 1, admin);
        quotaService.updateOverrides(topics.get("G"), List.of(new MajorOverride(mathematics, null)), "原因", admin);
        participantService.updateMajor(batchId, students.get("S4"), mathematics, "原因", admin);

        assertThat(testData.businessRows()).isEqualTo(frozen);
    }

    private long majorOf(String student) {
        return jdbcTemplate.queryForObject("SELECT major_id FROM batch_student WHERE student_id = ?", Long.class,
                students.get(student));
    }
}
