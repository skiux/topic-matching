package com.topicmatching.allocation.algorithm;

import java.util.Comparator;
import java.util.List;

/**
 * The data an allocation is calculated from (docs/design/allocation.md, section 3.1). Every list is brought into its
 * total order (section 2.1) when the record is created, so the order of the arguments does not matter;
 * repeated exclusions are kept once.
 */
public record AllocationInput(
        long batchId,
        long roundId,
        Rules rules,
        List<Student> students,
        List<Preference> preferences,
        List<Topic> topics,
        List<Teacher> teachers,
        List<Exclusion> exclusions) {

    static final Comparator<Exclusion> EXCLUSION_ORDER =
            Comparator.comparingLong(Exclusion::studentId).thenComparingLong(Exclusion::topicId);

    public AllocationInput {
        students = sorted(students, Comparator.comparingLong(Student::studentId));
        preferences = sorted(preferences, Comparator.comparingLong(Preference::studentId)
                .thenComparingInt(Preference::rank)
                .thenComparingLong(Preference::applicationId));
        topics = sorted(topics, Comparator.comparingLong(Topic::topicId));
        teachers = sorted(teachers, Comparator.comparingLong(Teacher::teacherId));
        exclusions = exclusions.stream().distinct().sorted(EXCLUSION_ORDER).toList();
    }

    public record Rules(int preferenceLimit) {
    }

    public record Student(long studentId, long majorId) {
    }

    /** The rank is the stored one; it may have gaps after a topic was withdrawn. */
    public record Preference(long applicationId, long studentId, long topicId, int rank) {
    }

    /** A topic with its remaining places and those of each major it is open to. */
    public record Topic(long topicId, long teacherId, int remaining, List<MajorQuota> majors) {

        public Topic {
            majors = sorted(majors, Comparator.comparingLong(MajorQuota::majorId));
        }
    }

    public record MajorQuota(long majorId, int remaining) {
    }

    public record Teacher(long teacherId, int remaining) {
    }

    public record Exclusion(long studentId, long topicId) {
    }

    private static <T> List<T> sorted(List<T> items, Comparator<T> order) {
        return items.stream().sorted(order).toList();
    }
}
