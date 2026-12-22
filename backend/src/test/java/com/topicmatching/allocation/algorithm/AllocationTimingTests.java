package com.topicmatching.allocation.algorithm;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.LongStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.topicmatching.allocation.algorithm.AllocationInput.MajorQuota;
import com.topicmatching.allocation.algorithm.AllocationInput.Preference;
import com.topicmatching.allocation.algorithm.AllocationInput.Rules;
import com.topicmatching.allocation.algorithm.AllocationInput.Student;
import com.topicmatching.allocation.algorithm.AllocationInput.Teacher;
import com.topicmatching.allocation.algorithm.AllocationInput.Topic;

class AllocationTimingTests {

    /** Freezing and committing must end within the lock wait timeout of 5 seconds, most of which the database needs. */
    private static final Duration LIMIT = Duration.ofSeconds(2);

    @Test
    @DisplayName("决策 0016 的规模（1000 名学生、300 道题、每人 3 个志愿）：规范化、两个摘要和算法合计不超过 2 秒")
    void theFullSizeIsFastEnough() {
        AllocationSnapshot snapshot = fullSize();

        long start = System.nanoTime();
        String text = CanonicalJson.write(snapshot);
        String inputDigest = CanonicalJson.inputSha256(snapshot.input());
        String snapshotDigest = CanonicalJson.snapshotSha256(snapshot);
        List<AllocationDetail> details = AllocRsd1.allocate(snapshot);
        Duration duration = Duration.ofNanos(System.nanoTime() - start);

        assertThat(text).isNotEmpty();
        assertThat(inputDigest).isNotEqualTo(snapshotDigest);
        assertThat(details).hasSize(1000);
        assertThat(duration).isLessThan(LIMIT);
    }

    /** 60 teachers with 5 topics each; topics have 1 to 5 places and are open to 1 to 4 of 4 majors. */
    static AllocationSnapshot fullSize() {
        Random random = new Random(1);
        List<Student> students = LongStream.rangeClosed(1, 1000)
                .mapToObj(id -> new Student(id, 1 + random.nextInt(4))).toList();
        List<Topic> topics = LongStream.rangeClosed(1, 300).mapToObj(id -> {
            int places = 1 + random.nextInt(5);
            List<MajorQuota> majors = LongStream.rangeClosed(1, 1 + random.nextInt(4))
                    .mapToObj(major -> new MajorQuota(major, 1 + random.nextInt(places))).toList();
            return new Topic(id, 1 + id % 60, places, majors);
        }).toList();
        List<Teacher> teachers = LongStream.rangeClosed(1, 60)
                .mapToObj(id -> new Teacher(id, topics.stream()
                        .filter(topic -> topic.teacherId() == id).mapToInt(Topic::remaining).sum())).toList();
        List<Preference> preferences = new ArrayList<>();
        for (Student student : students) {
            int first = random.nextInt(300);
            for (int rank = 1; rank <= 3; rank++) {
                preferences.add(new Preference(preferences.size() + 1, student.studentId(),
                        1 + (first + rank * 7) % 300, rank));
            }
        }
        return new AllocationSnapshot(AllocRsd1.VERSION, new AllocationInput(1, 3, new Rules(3), students,
                preferences, topics, teachers, List.of()), 20261222);
    }
}
