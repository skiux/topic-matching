package com.topicmatching.allocation.algorithm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.topicmatching.allocation.algorithm.AllocationDetail.MatchType;
import com.topicmatching.allocation.algorithm.AllocationInput.Exclusion;
import com.topicmatching.allocation.algorithm.AllocationInput.MajorQuota;
import com.topicmatching.allocation.algorithm.AllocationInput.Preference;
import com.topicmatching.allocation.algorithm.AllocationInput.Rules;
import com.topicmatching.allocation.algorithm.AllocationInput.Student;
import com.topicmatching.allocation.algorithm.AllocationInput.Teacher;
import com.topicmatching.allocation.algorithm.AllocationInput.Topic;

class AllocRsd1Tests {

    private static final long SEED = 20261223;
    private static final long COMPUTING = 11;
    private static final long SOFTWARE = 12;
    private static final long TEACHER = 501;
    private static final long FULL_TEACHER = 502;

    private static final Student ANN = new Student(1001, COMPUTING);
    private static final Student BOB = new Student(1002, COMPUTING);

    @Test
    @DisplayName("AC-17 第一志愿轮到该生时已满：命中第二志愿，志愿序号为 2，并记录第一志愿的未命中原因")
    void theSecondPreferenceIsUsedWhenTheFirstIsFull() {
        List<AllocationDetail> details = allocate(List.of(ANN, BOB),
                List.of(new Preference(1, 1001, 301, 1), new Preference(2, 1001, 302, 2),
                        new Preference(3, 1002, 301, 1), new Preference(4, 1002, 302, 2)),
                List.of(topic(301, 1, 1), topic(302, 1, 1)), List.of());

        assertThat(details.get(0)).returns(301L, AllocationDetail::topicId)
                .returns(1, AllocationDetail::preferenceRank)
                .returns("", AllocationDetail::preferenceMisses);
        AllocationDetail second = details.get(1);
        long application = second.studentId() == 1001 ? 2 : 4;
        assertThat(second).isEqualTo(new AllocationDetail(2, second.studentId(), COMPUTING,
                MatchType.ALLOCATION_PREFERENCE, 302L, TEACHER, 2, application, null, null, "1:TOPIC_FULL", null));
    }

    @Test
    @DisplayName("AC-18、AC-41 志愿都不可用：从当时可分配的全部题目中按题目 ID 升序抽取，位置为 nextInt(候选数)")
    void aCandidateIsDrawnWhenNoPreferenceIsAssignable() {
        List<Topic> topics = List.of(topic(307, 1, 1), topic(305, 2, 1), topic(306, 1, 3),
                topic(301, 1, 1), topic(302, 0, 1), topic(303, 1, 0),
                new Topic(304, FULL_TEACHER, 1, List.of(new MajorQuota(COMPUTING, 1))),
                softwareTopic(308));
        List<Preference> preferences = List.of(
                new Preference(1, 1001, 999, 1), new Preference(2, 1001, 308, 2), new Preference(3, 1001, 301, 3),
                new Preference(4, 1001, 302, 4), new Preference(5, 1001, 304, 5), new Preference(6, 1001, 303, 6));
        // One student is not shuffled, so the draw is the first call of the generator. With this seed it is not the
        // middle candidate, which would be the same in descending order
        int drawn = new Random(SEED).nextInt(3);

        List<AllocationDetail> details =
                allocate(List.of(ANN), preferences, topics, List.of(new Exclusion(1001, 301)));

        assertThat(details).containsExactly(new AllocationDetail(1, 1001, COMPUTING, MatchType.ALLOCATION_RANDOM,
                List.of(305L, 306L, 307L).get(drawn), TEACHER, null, null, 3, drawn,
                "1:NOT_ASSIGNABLE,2:NOT_ASSIGNABLE,3:NOT_ASSIGNABLE,4:TOPIC_FULL,5:TOPIC_FULL,6:MAJOR_QUOTA_FULL",
                null));
    }

    @Test
    @DisplayName("AC-19 没有任何可分配的题目：未分配，原因为 NO_ASSIGNABLE_TOPIC")
    void aStudentWithoutAssignableTopicsIsUnassigned() {
        List<AllocationDetail> details = allocate(List.of(ANN), List.of(new Preference(1, 1001, 301, 1)),
                List.of(topic(301, 0, 1), topic(302, 1, 0)), List.of());

        assertThat(details).containsExactly(new AllocationDetail(1, 1001, COMPUTING, MatchType.UNASSIGNED,
                null, null, null, null, 0, null, "1:TOPIC_FULL", "NO_ASSIGNABLE_TOPIC"));
    }

    @Test
    @DisplayName("志愿按 rank 的先后处理；rank 不连续时，志愿序号为志愿在该生志愿中的位置")
    void thePreferenceRankIsThePositionAmongTheRemainingPreferences() {
        List<AllocationDetail> details = allocate(List.of(ANN),
                List.of(new Preference(1, 1001, 302, 5), new Preference(2, 1001, 301, 2)),
                List.of(topic(301, 0, 1), topic(302, 1, 1)), List.of());

        assertThat(details.get(0)).returns(2, AllocationDetail::preferenceRank)
                .returns(1L, AllocationDetail::applicationId)
                .returns("1:TOPIC_FULL", AllocationDetail::preferenceMisses);
    }

    @Test
    @DisplayName("候选数为 1 时仍调用 nextInt(1)，之后的抽取使用下一个随机数")
    void aSingleCandidateStillUsesTheGenerator() {
        Student cat = new Student(1003, SOFTWARE);
        List<Topic> topics = List.of(topic(301, 1, 1), softwareTopic(302), softwareTopic(303), softwareTopic(304));
        // With this seed the shuffle keeps Ann first, and leaving out nextInt(1) would change Cat's draw
        long seed = 3;

        List<AllocationDetail> details =
                AllocRsd1.allocate(snapshot(List.of(ANN, cat), List.of(), topics, List.of(), seed));

        Random expected = new Random(seed);
        assertThat(expected.nextInt(2)).isEqualTo(1);
        expected.nextInt(1);
        assertThat(details.get(0)).returns(1001L, AllocationDetail::studentId)
                .returns(1, AllocationDetail::candidateCount).returns(0, AllocationDetail::drawnIndex);
        assertThat(details.get(1)).returns(expected.nextInt(3), AllocationDetail::drawnIndex);
    }

    @Test
    @DisplayName("空调剂池没有明细；其他算法版本的快照被拒绝")
    void anEmptyPoolAndAnotherVersion() {
        assertThat(allocate(List.of(), List.of(), List.of(topic(301, 1, 1)), List.of())).isEmpty();

        AllocationSnapshot snapshot = snapshot(List.of(), List.of(), List.of(), List.of(), SEED);
        assertThatThrownBy(() -> AllocRsd1.allocate(new AllocationSnapshot("ALLOC-RSD-2", snapshot.input(), SEED)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Topic topic(long id, int remaining, int computingRemaining) {
        return new Topic(id, TEACHER, remaining, List.of(new MajorQuota(COMPUTING, computingRemaining)));
    }

    private static Topic softwareTopic(long id) {
        return new Topic(id, TEACHER, 1, List.of(new MajorQuota(SOFTWARE, 1)));
    }

    private static List<AllocationDetail> allocate(List<Student> students, List<Preference> preferences,
            List<Topic> topics, List<Exclusion> exclusions) {
        return AllocRsd1.allocate(snapshot(students, preferences, topics, exclusions, SEED));
    }

    private static AllocationSnapshot snapshot(List<Student> students, List<Preference> preferences,
            List<Topic> topics, List<Exclusion> exclusions, long seed) {
        List<Teacher> teachers = List.of(new Teacher(TEACHER, 10), new Teacher(FULL_TEACHER, 0));
        return new AllocationSnapshot(AllocRsd1.VERSION,
                new AllocationInput(1, 1, new Rules(3), students, preferences, topics, teachers, exclusions), seed);
    }
}
