package com.topicmatching.allocation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.DisplayName;
import org.springframework.beans.factory.annotation.Autowired;

import com.topicmatching.admission.AdmissionService;
import com.topicmatching.batch.CloseService;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.person.ParticipantService;
import com.topicmatching.publication.PublicationService;
import com.topicmatching.quota.QuotaService;
import com.topicmatching.support.ConcurrentTest;
import com.topicmatching.support.Race;
import com.topicmatching.support.Race.Outcome;

/**
 * Two administrators at the same time (NFR-02): one of the requests comes first, and the other one finds its result.
 * All invariants are checked after every round.
 */
class AllocationRaceTests extends AllocationScenario {

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private ParticipantService participantService;

    @Autowired
    private AdmissionService admissionService;

    @Autowired
    private PublicationService publicationService;

    @Autowired
    private CloseService closeService;

    @ConcurrentTest
    @DisplayName("AC-66 冻结，同时调增容量：调增计入快照，或返回 ALLOCATION_FROZEN；提交时快照总是一致")
    void raisingACapacityMeetsTheFreeze() throws Exception {
        List<Outcome<Object>> outcomes =
                race(() -> quotaService.updateTopicCapacity(topics.get("G"), 2, admin), () -> freeze());

        boolean raised = outcomes.get(0).succeeded();
        assertThat(results(outcomes)).containsExactly(raised ? "ok" : "ALLOCATION_FROZEN", "ok");
        allocationService.commit(roundId, admin);
        // S4 can only get a topic if there is a second place
        assertThat(matchStatuses()).contains(raised ? "S4 MATCHED" : "S4 MANUAL");
    }

    @ConcurrentTest
    @DisplayName("AC-66 冻结，同时标记 EXCLUDED：学生不在调剂池中，或返回 ALLOCATION_FROZEN")
    void excludingMeetsTheFreeze() throws Exception {
        List<Outcome<Object>> outcomes = race(
                () -> participantService.exclude(batchId, students.get("S1"), "休学", admin), () -> freeze());

        boolean excluded = outcomes.get(0).succeeded();
        assertThat(results(outcomes)).containsExactly(excluded ? "ok" : "ALLOCATION_FROZEN", "ok");
        assertThat(jdbcTemplate.queryForObject("SELECT pool_size FROM allocation_run", Integer.class))
                .isEqualTo(excluded ? 3 : 4);
        allocationService.commit(roundId, admin);
    }

    @ConcurrentTest
    @DisplayName("提交，同时作废：恰好一个成功，没有录取或全部录取")
    void committingMeetsAVoid() throws Exception {
        long run = freeze().getId();

        List<Outcome<Object>> outcomes = race(() -> allocationService.commit(roundId, admin),
                () -> allocationService.voidPlan(run, "调整名额", admin));

        boolean committed = outcomes.get(0).succeeded();
        assertThat(results(outcomes)).isEqualTo(committed
                ? List.of("ok", "INVALID_STATE_TRANSITION") : List.of("ALLOCATION_NOT_READY", "ok"));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM admission WHERE round_id = ?", Integer.class,
                roundId)).isEqualTo(committed ? 3 : 0);
    }

    @ConcurrentTest
    @DisplayName("AC-72 结束批次，同时解除录取：批次已结束，或因为有待指派的学生而不能结束")
    void closingMeetsARevocation() throws Exception {
        freeze();
        allocationService.commit(roundId, admin);
        participantService.exclude(batchId, students.get("S4"), "没有题目", admin);
        publicationService.saveFinal(batchId, admin);
        long admission = jdbcTemplate.queryForObject("SELECT MAX(id) FROM admission", Long.class);

        List<Outcome<Object>> outcomes = race(() -> closeService.close(batchId, admin),
                () -> admissionService.revoke(admin, admission, "录错"));

        assertThat(results(outcomes)).isEqualTo(outcomes.get(0).succeeded()
                ? List.of("ok", "STAGE_CLOSED") : List.of("INVALID_STATE_TRANSITION", "ok"));
    }

    /** Either request has to be able to be the first one. */
    private static List<Outcome<Object>> race(Runnable first, Runnable second) throws Exception {
        return Race.run(List.of(afterAPause(first), afterAPause(second)));
    }

    private static Callable<Object> afterAPause(Runnable request) {
        return () -> {
            Thread.sleep(ThreadLocalRandom.current().nextInt(8));
            request.run();
            return null;
        };
    }

    /** {@code ok} or the error code of each request. */
    private static List<String> results(List<Outcome<Object>> outcomes) {
        return outcomes.stream().map(outcome -> outcome.succeeded() ? "ok"
                : outcome.error() instanceof BusinessException exception
                        ? exception.getCode().name() : outcome.error().toString()).toList();
    }
}
