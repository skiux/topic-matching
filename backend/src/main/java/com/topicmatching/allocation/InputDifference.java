package com.topicmatching.allocation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.topicmatching.allocation.AllocationInputMapper.TopicMajorPlaces;
import com.topicmatching.allocation.AllocationInputMapper.TopicPlaces;
import com.topicmatching.allocation.algorithm.AllocationInput;
import com.topicmatching.allocation.algorithm.AllocationInput.Preference;
import com.topicmatching.allocation.algorithm.AllocationInput.Student;
import com.topicmatching.allocation.algorithm.AllocationInput.Teacher;

/**
 * What has been added, removed or changed between two inputs of the allocation, for the business log: ids and
 * numbers only (docs/design/allocation.md, section 5.5).
 */
final class InputDifference {

    private InputDifference() {
    }

    /** By the parts of the input; empty if they are the same. */
    static Map<String, Object> between(AllocationInput before, AllocationInput after) {
        Map<String, Object> difference = new LinkedHashMap<>();
        compare(difference, "rules", List.of(before.rules()), List.of(after.rules()), rules -> 1);
        compare(difference, "students", before.students(), after.students(), Student::studentId);
        compare(difference, "preferences", before.preferences(), after.preferences(), Preference::applicationId);
        compare(difference, "topics", topics(before), topics(after), TopicPlaces::topicId);
        compare(difference, "majorQuotas", majorQuotas(before), majorQuotas(after),
                quota -> List.of(quota.topicId(), quota.majorId()));
        compare(difference, "teachers", before.teachers(), after.teachers(), Teacher::teacherId);
        compare(difference, "exclusions", before.exclusions(), after.exclusions(), exclusion -> exclusion);
        return difference;
    }

    private static List<TopicPlaces> topics(AllocationInput input) {
        return input.topics().stream()
                .map(topic -> new TopicPlaces(topic.topicId(), topic.teacherId(), topic.remaining())).toList();
    }

    private static List<TopicMajorPlaces> majorQuotas(AllocationInput input) {
        return input.topics().stream().flatMap(topic -> topic.majors().stream()
                .map(major -> new TopicMajorPlaces(topic.topicId(), major.majorId(), major.remaining()))).toList();
    }

    private static <T> void compare(Map<String, Object> difference, String part, List<T> before, List<T> after,
            Function<T, Object> key) {
        Map<Object, T> old = before.stream().collect(Collectors.toMap(key, Function.identity()));
        Map<Object, T> present = after.stream().collect(Collectors.toMap(key, Function.identity()));
        Map<String, Object> changes = new LinkedHashMap<>();
        put(changes, "added", after.stream().filter(item -> !old.containsKey(key.apply(item))).toList());
        put(changes, "removed", before.stream().filter(item -> !present.containsKey(key.apply(item))).toList());
        put(changes, "changed", before.stream()
                .filter(item -> present.containsKey(key.apply(item)) && !present.get(key.apply(item)).equals(item))
                .map(item -> Map.of("before", item, "after", present.get(key.apply(item)))).toList());
        if (!changes.isEmpty()) {
            difference.put(part, changes);
        }
    }

    private static void put(Map<String, Object> changes, String kind, List<?> items) {
        if (!items.isEmpty()) {
            changes.put(kind, items);
        }
    }
}
