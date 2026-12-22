package com.topicmatching.allocation.algorithm;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.stream.IntStream;

import com.topicmatching.allocation.algorithm.AllocationDetail.MatchType;
import com.topicmatching.allocation.algorithm.AllocationInput.Exclusion;
import com.topicmatching.allocation.algorithm.AllocationInput.MajorQuota;
import com.topicmatching.allocation.algorithm.AllocationInput.Preference;
import com.topicmatching.allocation.algorithm.AllocationInput.Rules;
import com.topicmatching.allocation.algorithm.AllocationInput.Student;
import com.topicmatching.allocation.algorithm.AllocationInput.Teacher;
import com.topicmatching.allocation.algorithm.AllocationInput.Topic;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Label;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.RandomDistribution;

/**
 * The properties of docs/design/allocation.md, section 7.2, on small random snapshots. The remaining places are
 * chosen independently on the three levels, so every level can be the one that runs out first.
 */
class AllocationPropertyTests {

    private static final String ASSIGNABLE = "";

    @Property
    @Label("三层余量都不超额")
    void noLevelIsExceeded(@ForAll("snapshots") AllocationSnapshot snapshot) {
        List<AllocationDetail> details = AllocRsd1.allocate(snapshot);

        for (Teacher teacher : snapshot.input().teachers()) {
            assertThat(remaining(teacher, details)).isNotNegative();
        }
        for (Topic topic : snapshot.input().topics()) {
            assertThat(remaining(topic, details)).isNotNegative();
            for (MajorQuota major : topic.majors()) {
                assertThat(remaining(topic, major, details)).isNotNegative();
            }
        }
    }

    @Property
    @Label("调剂池每名学生恰有一条明细，顺序为按 seed 洗牌的结果，sequence_no 为 1 到 n")
    void everyStudentHasOneDetailInTheShuffledOrder(@ForAll("snapshots") AllocationSnapshot snapshot) {
        List<AllocationDetail> details = AllocRsd1.allocate(snapshot);

        assertThat(details).extracting(detail -> new Student(detail.studentId(), detail.majorId()))
                .containsExactlyElementsOf(shuffled(snapshot.input().students(), new Random(snapshot.seed())));
        assertThat(details).extracting(AllocationDetail::sequenceNo)
                .containsExactlyElementsOf(IntStream.rangeClosed(1, details.size()).boxed().toList());
    }

    @Property
    @Label("AC-17、AC-18、AC-19 每名学生的结果、依据和未命中原因与按当时余量逐步推算的一致")
    void everyDetailFollowsFromThePlacesLeftAtThatMoment(@ForAll("snapshots") AllocationSnapshot snapshot) {
        List<AllocationDetail> details = AllocRsd1.allocate(snapshot);
        Random random = new Random(snapshot.seed());
        shuffled(snapshot.input().students(), random);

        for (int i = 0; i < details.size(); i++) {
            AllocationDetail detail = details.get(i);
            List<AllocationDetail> earlier = details.subList(0, i);
            List<Preference> preferences = snapshot.input().preferences().stream()
                    .filter(preference -> preference.studentId() == detail.studentId()).toList();
            List<String> reasons = preferences.stream()
                    .map(preference -> miss(snapshot, earlier, detail, preference.topicId())).toList();
            int hit = reasons.indexOf(ASSIGNABLE);
            int missed = hit == -1 ? reasons.size() : hit;
            assertThat(detail.preferenceMisses()).isEqualTo(String.join(",",
                    IntStream.range(0, missed).mapToObj(r -> r + 1 + ":" + reasons.get(r)).toList()));

            if (hit >= 0) {
                assertPreferenceHit(detail, preferences.get(hit), hit + 1);
                continue;
            }
            List<Long> candidates = snapshot.input().topics().stream().map(Topic::topicId)
                    .filter(topicId -> miss(snapshot, earlier, detail, topicId).equals(ASSIGNABLE)).toList();
            if (candidates.isEmpty()) {
                assertUnassigned(detail);
            } else {
                assertDrawn(detail, candidates, random.nextInt(candidates.size()));
            }
        }
    }

    @Property
    @Label("AC-41 排除名单中的组合和不面向其专业的题目不会被分配")
    void excludedAndClosedTopicsAreNeverAssigned(@ForAll("snapshots") AllocationSnapshot snapshot) {
        for (AllocationDetail detail : AllocRsd1.allocate(snapshot)) {
            if (detail.topicId() != null) {
                assertThat(snapshot.input().exclusions())
                        .doesNotContain(new Exclusion(detail.studentId(), detail.topicId()));
                Topic topic = topic(snapshot, detail.topicId());
                assertThat(topic.teacherId()).isEqualTo(detail.teacherId());
                assertThat(topic.majors()).extracting(MajorQuota::majorId).contains(detail.majorId());
            }
        }
    }

    @Property
    @Label("打乱输入的顺序后，规范化文本、两个摘要和结果都不变")
    void theOrderOfTheInputDoesNotMatter(@ForAll("snapshots") AllocationSnapshot snapshot, @ForAll Random random) {
        AllocationInput input = snapshot.input();
        List<Topic> topics = input.topics().stream().map(topic -> new Topic(topic.topicId(), topic.teacherId(),
                topic.remaining(), shuffled(topic.majors(), random))).toList();
        AllocationInput reordered = new AllocationInput(input.batchId(), input.roundId(), input.rules(),
                shuffled(input.students(), random), shuffled(input.preferences(), random), shuffled(topics, random),
                shuffled(input.teachers(), random), shuffled(input.exclusions(), random));
        AllocationSnapshot other = new AllocationSnapshot(snapshot.algorithmVersion(), reordered, snapshot.seed());

        assertThat(CanonicalJson.write(other)).isEqualTo(CanonicalJson.write(snapshot));
        assertThat(CanonicalJson.inputSha256(reordered)).isEqualTo(CanonicalJson.inputSha256(input));
        assertThat(CanonicalJson.snapshotSha256(other)).isEqualTo(CanonicalJson.snapshotSha256(snapshot));
        assertThat(AllocRsd1.allocate(other)).isEqualTo(AllocRsd1.allocate(snapshot));
    }

    @Property
    @Label("同一快照运行两次结果相同；由规范化文本解析出的快照也得到相同的结果")
    void theSameSnapshotGivesTheSameResult(@ForAll("snapshots") AllocationSnapshot snapshot) {
        List<AllocationDetail> details = AllocRsd1.allocate(snapshot);

        assertThat(AllocRsd1.allocate(snapshot)).isEqualTo(details);
        assertThat(AllocRsd1.allocate(CanonicalJson.parse(CanonicalJson.write(snapshot)))).isEqualTo(details);
    }

    /**
     * Up to 15 students of 3 majors, 9 topics of 3 teachers, 45 preferences (the ranks of a student may have gaps
     * or be equal) and 20 exclusions. Topic 310 never exists; the preferences and exclusions may name it.
     */
    @Provide
    Arbitrary<AllocationSnapshot> snapshots() {
        Arbitrary<Long> studentIds = Arbitraries.longs().between(1001, 1015);
        Arbitrary<Long> majorIds = Arbitraries.longs().between(11, 13);
        Arbitrary<Long> topicIds = Arbitraries.longs().between(301, 310);
        Arbitrary<Integer> places = Arbitraries.integers().between(0, 3)
                .withDistribution(RandomDistribution.uniform());

        Arbitrary<List<Student>> students = Combinators.combine(studentIds, majorIds).as(Student::new)
                .list().uniqueElements(Student::studentId).ofMaxSize(15)
                .withSizeDistribution(RandomDistribution.uniform());
        Arbitrary<List<MajorQuota>> majors = Combinators.combine(majorIds, places).as(MajorQuota::new)
                .list().uniqueElements(MajorQuota::majorId).ofMinSize(1).ofMaxSize(3)
                .withSizeDistribution(RandomDistribution.uniform());
        Arbitrary<List<Topic>> topics = Combinators
                .combine(topicIds.filter(id -> id != 310), Arbitraries.longs().between(501, 503), places, majors)
                .as(Topic::new).list().uniqueElements(Topic::topicId).ofMaxSize(9)
                .withSizeDistribution(RandomDistribution.uniform());
        Arbitrary<List<Teacher>> teachers = Arbitraries.integers().between(0, 6)
                .withDistribution(RandomDistribution.uniform()).list().ofSize(3)
                .map(remaining -> IntStream.range(0, 3)
                        .mapToObj(i -> new Teacher(501 + i, remaining.get(i))).toList());
        Arbitrary<List<Preference>> preferences = Combinators
                .combine(Arbitraries.longs().between(9001, 9999), studentIds, topicIds,
                        Arbitraries.integers().between(1, 3))
                .as(Preference::new).list()
                .uniqueElements(Preference::applicationId)
                .uniqueElements(preference -> List.of(preference.studentId(), preference.topicId()))
                .ofMaxSize(45).withSizeDistribution(RandomDistribution.uniform());
        Arbitrary<List<Exclusion>> exclusions =
                Combinators.combine(studentIds, topicIds).as(Exclusion::new).list().ofMaxSize(20);
        Arbitrary<Long> seeds = Arbitraries.longs().between(0, (1L << 48) - 1);

        return Combinators.combine(students, preferences, topics, teachers, exclusions, seeds)
                .as((pool, wishes, offers, staff, refused, seed) -> {
                    List<Long> ids = pool.stream().map(Student::studentId).toList();
                    AllocationInput input = new AllocationInput(1, 3, new Rules(3), pool,
                            wishes.stream().filter(preference -> ids.contains(preference.studentId())).toList(),
                            offers, staff,
                            refused.stream().filter(exclusion -> ids.contains(exclusion.studentId())).toList());
                    return new AllocationSnapshot(AllocRsd1.VERSION, input, seed);
                });
    }

    private static void assertPreferenceHit(AllocationDetail detail, Preference preference, int position) {
        assertThat(detail).returns(MatchType.ALLOCATION_PREFERENCE, AllocationDetail::matchType)
                .returns(preference.topicId(), AllocationDetail::topicId)
                .returns(position, AllocationDetail::preferenceRank)
                .returns(preference.applicationId(), AllocationDetail::applicationId)
                .returns(null, AllocationDetail::candidateCount)
                .returns(null, AllocationDetail::drawnIndex)
                .returns(null, AllocationDetail::unmatchedReasonCode);
    }

    private static void assertDrawn(AllocationDetail detail, List<Long> candidates, int drawn) {
        assertThat(detail).returns(MatchType.ALLOCATION_RANDOM, AllocationDetail::matchType)
                .returns(candidates.get(drawn), AllocationDetail::topicId)
                .returns(null, AllocationDetail::preferenceRank)
                .returns(null, AllocationDetail::applicationId)
                .returns(candidates.size(), AllocationDetail::candidateCount)
                .returns(drawn, AllocationDetail::drawnIndex)
                .returns(null, AllocationDetail::unmatchedReasonCode);
    }

    private static void assertUnassigned(AllocationDetail detail) {
        assertThat(detail).returns(MatchType.UNASSIGNED, AllocationDetail::matchType)
                .returns(null, AllocationDetail::topicId)
                .returns(null, AllocationDetail::teacherId)
                .returns(null, AllocationDetail::preferenceRank)
                .returns(null, AllocationDetail::applicationId)
                .returns(0, AllocationDetail::candidateCount)
                .returns(null, AllocationDetail::drawnIndex)
                .returns("NO_ASSIGNABLE_TOPIC", AllocationDetail::unmatchedReasonCode);
    }

    /** The judgement of section 2.5, from the snapshot and the results of the students processed earlier. */
    private static String miss(AllocationSnapshot snapshot, List<AllocationDetail> earlier, AllocationDetail student,
            long topicId) {
        Topic topic = topic(snapshot, topicId);
        if (topic == null || snapshot.input().exclusions().contains(new Exclusion(student.studentId(), topicId))) {
            return "NOT_ASSIGNABLE";
        }
        MajorQuota major = topic.majors().stream()
                .filter(quota -> quota.majorId() == student.majorId()).findAny().orElse(null);
        if (major == null) {
            return "NOT_ASSIGNABLE";
        }
        Teacher teacher = snapshot.input().teachers().stream()
                .filter(candidate -> candidate.teacherId() == topic.teacherId()).findAny().orElseThrow();
        if (remaining(teacher, earlier) < 1 || remaining(topic, earlier) < 1) {
            return "TOPIC_FULL";
        }
        return remaining(topic, major, earlier) < 1 ? "MAJOR_QUOTA_FULL" : ASSIGNABLE;
    }

    private static Topic topic(AllocationSnapshot snapshot, long topicId) {
        return snapshot.input().topics().stream()
                .filter(topic -> topic.topicId() == topicId).findAny().orElse(null);
    }

    private static long remaining(Teacher teacher, List<AllocationDetail> details) {
        return teacher.remaining() - details.stream()
                .filter(detail -> Objects.equals(detail.teacherId(), teacher.teacherId())).count();
    }

    private static long remaining(Topic topic, List<AllocationDetail> details) {
        return topic.remaining() - details.stream()
                .filter(detail -> Objects.equals(detail.topicId(), topic.topicId())).count();
    }

    private static long remaining(Topic topic, MajorQuota major, List<AllocationDetail> details) {
        return major.remaining() - details.stream()
                .filter(detail -> Objects.equals(detail.topicId(), topic.topicId())
                        && detail.majorId() == major.majorId()).count();
    }

    /** Collections.shuffle makes the same calls as section 2.3; the algorithm itself must not rely on that. */
    private static <T> List<T> shuffled(List<T> items, Random random) {
        List<T> copy = new ArrayList<>(items);
        Collections.shuffle(copy, random);
        return copy;
    }
}
