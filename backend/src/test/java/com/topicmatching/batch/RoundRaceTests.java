package com.topicmatching.batch;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.DisplayName;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.support.ConcurrentTest;
import com.topicmatching.support.Race;
import com.topicmatching.support.Race.Outcome;

/**
 * Requests that meet the end of their stage (BR-12): either they are finished before it and taken into account, or
 * they are refused. All invariants are checked after every round.
 */
class RoundRaceTests extends RoundScenario {

    @ConcurrentTest
    @DisplayName("学生提交志愿，同时推进到第 1 分段：志愿被计入并编入序号，或返回 STAGE_CLOSED")
    void submittingMeetsTheEndOfTheFilling() throws Exception {
        long withdrawn = apply(0, 0);
        long present = apply(0, 1);
        applicationService.withdraw(students.get(0), withdrawn);

        List<Outcome<Object>> outcomes = race(() -> apply(0, 2));

        boolean submitted = outcomes.get(0).succeeded();
        assertThat(results(outcomes)).containsExactly(submitted ? "ok" : "STAGE_CLOSED", "ok");
        assertThat(jdbcTemplate.queryForList("""
                SELECT preference_rank FROM application WHERE status = 'SUBMITTED' ORDER BY id
                """, Integer.class)).isEqualTo(submitted ? List.of(1, 2) : List.of(1));
        assertThat(applicationService.get(present).getPreferenceRank()).isEqualTo(1);
    }

    @ConcurrentTest
    @DisplayName("AC-39 教师录取，同时把最后一个分段推进到确认阶段：录取进入确认阶段，或申请已超时退回、录取返回 STAGE_CLOSED")
    void admittingMeetsTheEndOfTheProcessing() throws Exception {
        apply(0, 0);
        apply(0, 1);
        long application = apply(0, 2);
        advanceTo(Stage.PROCESSING_3);

        List<Outcome<Object>> outcomes = race(() -> admissionService.admit(teacher, application));

        boolean admitted = outcomes.get(0).succeeded();
        assertThat(results(outcomes)).containsExactly(admitted ? "ok" : "STAGE_CLOSED", "ok");
        assertThat(applications()).last()
                .isEqualTo(application + (admitted ? " ADMITTED" : " RETURNED PHASE_TIMEOUT"));
        assertThat(admissions()).isEqualTo(admitted ? List.of("PENDING") : List.of());
    }

    @ConcurrentTest
    @DisplayName("AC-29 ② 学生确认，同时结算：录取生效、不被取消，或已逾期取消、确认返回 CONFIRM_EXPIRED")
    void confirmingMeetsTheSettlement() throws Exception {
        long admission = admitStudents(firstRound, 1).get(0);
        advanceTo(Stage.CONFIRMING);

        List<Outcome<Object>> outcomes = race(() -> admissionService.confirm(students.get(0), admission));

        boolean confirmed = outcomes.get(0).succeeded();
        assertThat(results(outcomes)).containsExactly(confirmed ? "ok" : "CONFIRM_EXPIRED", "ok");
        assertThat(admissions()).containsExactly(confirmed ? "EFFECTIVE" : "CANCELLED");
        assertThat(applications()).singleElement().asString()
                .endsWith(confirmed ? " CONFIRMED" : " CANCELLED CONFIRM_TIMEOUT");
    }

    @ConcurrentTest
    @DisplayName("管理员解除待确认的录取，同时结算：先完成的一方决定结果，名额只释放一次")
    void revokingMeetsTheSettlement() throws Exception {
        long admission = admitStudents(firstRound, 1).get(0);
        advanceTo(Stage.CONFIRMING);

        List<Outcome<Object>> outcomes = race(() -> admissionService.revoke(admin, admission, "原因"));

        boolean revoked = outcomes.get(0).succeeded();
        assertThat(results(outcomes)).containsExactly(revoked ? "ok" : "INVALID_STATE_TRANSITION", "ok");
        assertThat(admissions()).containsExactly(revoked ? "REVOKED" : "CANCELLED");
    }

    /** Runs the request against the end of the stage. Either has to be able to be the first one. */
    private List<Outcome<Object>> race(Callable<Object> request) throws Exception {
        return Race.run(List.of(() -> {
            Thread.sleep(ThreadLocalRandom.current().nextInt(8));
            return request.call();
        }, () -> {
            Thread.sleep(ThreadLocalRandom.current().nextInt(8));
            return advance();
        }));
    }

    private List<String> admissions() {
        return jdbcTemplate.queryForList("SELECT status FROM admission", String.class);
    }

    /** {@code ok} or the error code of each request. */
    private static List<String> results(List<Outcome<Object>> outcomes) {
        return outcomes.stream().map(outcome -> outcome.succeeded() ? "ok"
                : outcome.error() instanceof BusinessException exception
                        ? exception.getCode().name() : outcome.error().toString()).toList();
    }
}
