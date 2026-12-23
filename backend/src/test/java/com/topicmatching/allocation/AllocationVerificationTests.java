package com.topicmatching.allocation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;

import com.topicmatching.admission.AdmissionService;
import com.topicmatching.common.web.PageQuery;

/** A run is calculated again from what has been saved (docs/design/allocation.md, section 6). */
class AllocationVerificationTests extends AllocationScenario {

    @Autowired
    private AllocationOverviewService allocationOverviewService;

    @Autowired
    private AdmissionService admissionService;

    @Test
    @DisplayName("AC-20 重算的洗牌顺序和每名学生的结果与明细逐条一致；提交后人工修改的标为已变更，不计为不一致")
    void reproducesTheRun() {
        long run = freeze().getId();
        assertThat(verify(run)).isEqualTo(new AllocationVerificationResponse(null, 0));

        allocationService.commit(roundId, admin);
        assertThat(verify(run)).isEqualTo(new AllocationVerificationResponse(null, 0));

        long admission = jdbcTemplate.queryForObject("SELECT id FROM admission WHERE student_id = ?", Long.class,
                students.get("S3"));
        long freed = jdbcTemplate.queryForObject("SELECT topic_id FROM admission WHERE id = ?", Long.class, admission);
        admissionService.revoke(admin, admission, "学生申请更换");
        assertThat(verify(run)).isEqualTo(new AllocationVerificationResponse(null, 1));
        assertThat(changed(run)).containsExactly("S3");

        // The same topic again is a change, too
        admissionService.assign(admin, batchId, students.get("S3"), freed, "恢复", false);
        testData.exclude("S4");
        assertThat(verify(run)).isEqualTo(new AllocationVerificationResponse(null, 2));
        assertThat(changed(run)).containsExactlyInAnyOrder("S3", "S4");
    }

    @ParameterizedTest(name = "{1}")
    @CsvSource(delimiter = '|', textBlock = """
            UPDATE allocation_run SET snapshot_json = CONCAT(snapshot_json, ' ')  | 快照与保存的摘要不符
            UPDATE allocation_run SET input_sha256 = REPEAT('0', 64)              | 输入数据与保存的摘要不符
            UPDATE selection_batch SET random_seed = random_seed ^ 1              | 快照、运行记录和批次中的种子不同
            DELETE FROM allocation_detail WHERE sequence_no = 4                   | 重算得到 4 条明细，保存的有 3 条
            UPDATE allocation_detail SET candidate_count = 9 WHERE sequence_no = 2 | 第 2 条明细与重算的结果不同
            UPDATE admission SET topic_id = 0 WHERE source = 'ALLOCATION_RANDOM'  | 录取关系与明细中的学生或题目不同
            """)
    @DisplayName("保存的内容被改动：指出第一处不符")
    void findsWhatHasBeenTamperedWith(String situation, String problem) {
        long run = freeze().getId();
        allocationService.commit(roundId, admin);

        jdbcTemplate.update(situation);

        assertThat(verify(run).problem()).isEqualTo(problem);
    }

    private AllocationVerificationResponse verify(long run) {
        return allocationOverviewService.verify(run);
    }

    private List<String> changed(long run) {
        return allocationOverviewService.listDetails(run, new AllocationDetailQuery(null, null), new PageQuery(1, 10))
                .items().stream().filter(AllocationDetailResponse::changed).map(AllocationDetailResponse::studentNo)
                .toList();
    }
}
