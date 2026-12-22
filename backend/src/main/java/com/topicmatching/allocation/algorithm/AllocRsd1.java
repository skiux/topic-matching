package com.topicmatching.allocation.algorithm;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;

import com.topicmatching.allocation.algorithm.AllocationDetail.MatchType;
import com.topicmatching.allocation.algorithm.AllocationDetail.MissReason;
import com.topicmatching.allocation.algorithm.AllocationInput.Exclusion;
import com.topicmatching.allocation.algorithm.AllocationInput.MajorQuota;
import com.topicmatching.allocation.algorithm.AllocationInput.Preference;
import com.topicmatching.allocation.algorithm.AllocationInput.Student;
import com.topicmatching.allocation.algorithm.AllocationInput.Topic;

/**
 * Random serial dictatorship, version ALLOC-RSD-1 (docs/design/allocation.md, section 2). Any change of the output,
 * which includes the number and order of the calls of the random generator, needs a new version and a new class.
 */
public final class AllocRsd1 {

    public static final String VERSION = "ALLOC-RSD-1";

    private final Random random;
    private final List<Student> students;
    private final Map<Long, List<Preference>> preferences = new TreeMap<>();
    private final Map<Long, Topic> topics = new TreeMap<>();
    private final TreeSet<Exclusion> exclusions = new TreeSet<>(AllocationInput.EXCLUSION_ORDER);

    private final Map<Long, Integer> teacherRemaining = new TreeMap<>();
    private final Map<Long, Integer> topicRemaining = new TreeMap<>();
    private final Map<Long, Map<Long, Integer>> majorRemaining = new TreeMap<>();

    private AllocRsd1(AllocationSnapshot snapshot) {
        AllocationInput input = snapshot.input();
        random = new Random(snapshot.seed());
        students = new ArrayList<>(input.students());
        input.preferences().forEach(preference ->
                preferences.computeIfAbsent(preference.studentId(), id -> new ArrayList<>()).add(preference));
        exclusions.addAll(input.exclusions());
        input.teachers().forEach(teacher -> teacherRemaining.put(teacher.teacherId(), teacher.remaining()));
        for (Topic topic : input.topics()) {
            topics.put(topic.topicId(), topic);
            topicRemaining.put(topic.topicId(), topic.remaining());
            Map<Long, Integer> majors = new TreeMap<>();
            for (MajorQuota major : topic.majors()) {
                majors.put(major.majorId(), major.remaining());
            }
            majorRemaining.put(topic.topicId(), majors);
        }
    }

    /** Returns one detail per student in the order of processing. */
    public static List<AllocationDetail> allocate(AllocationSnapshot snapshot) {
        if (!VERSION.equals(snapshot.algorithmVersion())) {
            throw new IllegalArgumentException("Not a snapshot of " + VERSION + ": " + snapshot.algorithmVersion());
        }
        return new AllocRsd1(snapshot).run();
    }

    private List<AllocationDetail> run() {
        shuffle();
        List<AllocationDetail> details = new ArrayList<>();
        for (Student student : students) {
            details.add(allocate(details.size() + 1, student));
        }
        return List.copyOf(details);
    }

    /** Fisher-Yates, written out because the calls of the random generator are part of the version. */
    private void shuffle() {
        for (int i = students.size() - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            Student moved = students.get(i);
            students.set(i, students.get(j));
            students.set(j, moved);
        }
    }

    private AllocationDetail allocate(int sequenceNo, Student student) {
        List<String> missed = new ArrayList<>();
        for (Preference preference : preferences.getOrDefault(student.studentId(), List.of())) {
            int position = missed.size() + 1;
            MissReason reason = miss(student, preference.topicId());
            if (reason == null) {
                Topic topic = topics.get(preference.topicId());
                take(topic, student);
                return new AllocationDetail(sequenceNo, student.studentId(), student.majorId(),
                        MatchType.ALLOCATION_PREFERENCE, topic.topicId(), topic.teacherId(),
                        position, preference.applicationId(), null, null, String.join(",", missed), null);
            }
            missed.add(position + ":" + reason);
        }

        String misses = String.join(",", missed);
        List<Topic> candidates =
                topics.values().stream().filter(topic -> miss(student, topic.topicId()) == null).toList();
        if (candidates.isEmpty()) {
            return new AllocationDetail(sequenceNo, student.studentId(), student.majorId(), MatchType.UNASSIGNED,
                    null, null, null, null, 0, null, misses, AllocationDetail.NO_ASSIGNABLE_TOPIC);
        }
        int drawn = random.nextInt(candidates.size());
        Topic topic = candidates.get(drawn);
        take(topic, student);
        return new AllocationDetail(sequenceNo, student.studentId(), student.majorId(), MatchType.ALLOCATION_RANDOM,
                topic.topicId(), topic.teacherId(), null, null, candidates.size(), drawn, misses, null);
    }

    /** The first reason why the student cannot get the topic now, or null if the topic is assignable. */
    private MissReason miss(Student student, long topicId) {
        Topic topic = topics.get(topicId);
        if (topic == null) {
            return MissReason.NOT_ASSIGNABLE;
        }
        Integer majorPlaces = majorRemaining.get(topicId).get(student.majorId());
        if (majorPlaces == null || exclusions.contains(new Exclusion(student.studentId(), topicId))) {
            return MissReason.NOT_ASSIGNABLE;
        }
        if (teacherRemaining.get(topic.teacherId()) == 0 || topicRemaining.get(topicId) == 0) {
            return MissReason.TOPIC_FULL;
        }
        return majorPlaces == 0 ? MissReason.MAJOR_QUOTA_FULL : null;
    }

    private void take(Topic topic, Student student) {
        teacherRemaining.merge(topic.teacherId(), -1, Integer::sum);
        topicRemaining.merge(topic.topicId(), -1, Integer::sum);
        majorRemaining.get(topic.topicId()).merge(student.majorId(), -1, Integer::sum);
    }
}
