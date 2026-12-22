package com.topicmatching.quota;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import net.jqwik.api.ForAll;
import net.jqwik.api.Label;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;
import net.jqwik.api.constraints.Size;

class MajorQuotasTests {

    private static final long COMPUTING = 1;
    private static final long SOFTWARE = 2;
    private static final long NETWORK = 3;

    @ParameterizedTest(name = "容量 {0}：{1} / {2} / {3}")
    @CsvSource({"1, 1, 1, 1", "2, 2, 1, 1", "3, 2, 1, 1"})
    @DisplayName("AC-53 ①、AC-34 ① 计算机 120、软件 60、网络 20 人时的配额；网络专业在每道题上都有 1 个")
    void smallMajorsGetAQuotaOnSmallTopics(int capacity, int computing, int software, int network) {
        Map<Long, Integer> participants = Map.of(COMPUTING, 120, SOFTWARE, 60, NETWORK, 20);

        assertThat(MajorQuotas.calculate(capacity, participants.keySet(), participants))
                .isEqualTo(Map.of(COMPUTING, computing, SOFTWARE, software, NETWORK, network));
    }

    @Test
    @DisplayName("AC-53 ② 2 人和 1 人、容量 3：配额为 2 和 1，没有浮点误差")
    void exactSharesAreNotRoundedUp() {
        Map<Long, Integer> participants = Map.of(COMPUTING, 2, SOFTWARE, 1);

        assertThat(MajorQuotas.calculate(3, participants.keySet(), participants))
                .isEqualTo(Map.of(COMPUTING, 2, SOFTWARE, 1));
    }

    @Test
    @DisplayName("只计算面向专业：其他专业没有配额，人数也不计入分母")
    void onlyEligibleMajorsCount() {
        Map<Long, Integer> participants = Map.of(COMPUTING, 120, SOFTWARE, 60, NETWORK, 20);

        assertThat(MajorQuotas.calculate(4, Set.of(SOFTWARE, NETWORK), participants))
                .isEqualTo(Map.of(SOFTWARE, 3, NETWORK, 1));
    }

    @Test
    @DisplayName("没有参与学生的专业配额为 0；面向专业都没有学生时全部为 0")
    void majorsWithoutParticipantsGetNothing() {
        assertThat(MajorQuotas.calculate(2, Set.of(COMPUTING, SOFTWARE), Map.of(COMPUTING, 5)))
                .isEqualTo(Map.of(COMPUTING, 2, SOFTWARE, 0));
        assertThat(MajorQuotas.calculate(2, Set.of(COMPUTING, SOFTWARE), Map.of()))
                .isEqualTo(Map.of(COMPUTING, 0, SOFTWARE, 0));
    }

    @Property
    @Label("配额是不小于 n × c / N 的最小整数，且在 [0, c] 内；有学生的专业至少为 1")
    void quotaIsTheExactCeiling(@ForAll @IntRange(min = 1, max = 100) int capacity,
            @ForAll @Size(min = 1, max = 8) Map<@LongRange(min = 1, max = 8) Long, @IntRange(max = 2000) Integer> participants) {
        long total = participants.values().stream().mapToLong(Integer::longValue).sum();

        Map<Long, Integer> quotas = MajorQuotas.calculate(capacity, participants.keySet(), participants);

        assertThat(quotas.keySet()).isEqualTo(participants.keySet());
        quotas.forEach((major, quota) -> {
            long count = participants.get(major);
            assertThat(quota).isBetween(count == 0 ? 0 : 1, capacity);
            assertThat(quota * total).isGreaterThanOrEqualTo(count * capacity);
            assertThat((quota - 1) * total).isLessThan(Math.max(count * capacity, 1));
        });
        if (total > 0) {
            assertThat(quotas.values().stream().mapToInt(Integer::intValue).sum()).isGreaterThanOrEqualTo(capacity);
        }
    }
}
