package com.topicmatching.allocation.algorithm;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.topicmatching.allocation.algorithm.AllocationInput.Exclusion;
import com.topicmatching.allocation.algorithm.AllocationInput.MajorQuota;
import com.topicmatching.allocation.algorithm.AllocationInput.Preference;
import com.topicmatching.allocation.algorithm.AllocationInput.Student;
import com.topicmatching.allocation.algorithm.AllocationInput.Teacher;
import com.topicmatching.allocation.algorithm.AllocationInput.Topic;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

/**
 * The canonical text of a snapshot and its digests (docs/design/allocation.md, sections 3.3 and 3.4). The text is
 * written here and not by Jackson, so that an update of the library cannot change it.
 */
public final class CanonicalJson {

    private static final long MAX_NUMBER = (1L << 53) - 1;

    private static final JsonMapper PARSER =
            JsonMapper.builder().propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE).build();

    private CanonicalJson() {
    }

    public static String write(AllocationSnapshot snapshot) {
        return object(
                field("algorithm_version", '"' + snapshot.algorithmVersion() + '"'),
                field("input", write(snapshot.input())),
                field("seed", snapshot.seed()));
    }

    // The fields of every object are in the order of their names
    public static String write(AllocationInput input) {
        return object(
                field("batch_id", input.batchId()),
                field("exclusions", array(input.exclusions(), CanonicalJson::exclusion)),
                field("preferences", array(input.preferences(), CanonicalJson::preference)),
                field("round_id", input.roundId()),
                field("rules", object(field("preference_limit", input.rules().preferenceLimit()))),
                field("students", array(input.students(), CanonicalJson::student)),
                field("teachers", array(input.teachers(), CanonicalJson::teacher)),
                field("topics", array(input.topics(), CanonicalJson::topic)));
    }

    /** Reads a canonical text; any other text is refused, because its digests would not be those of the result. */
    public static AllocationSnapshot parse(String text) {
        AllocationSnapshot snapshot = read(text);
        if (!write(snapshot).equals(text)) {
            throw new IllegalArgumentException("The snapshot is not in the canonical form");
        }
        return snapshot;
    }

    static AllocationSnapshot read(String json) {
        return PARSER.readValue(json, AllocationSnapshot.class);
    }

    public static String inputSha256(AllocationInput input) {
        return sha256(write(input));
    }

    public static String snapshotSha256(AllocationSnapshot snapshot) {
        return sha256(write(snapshot));
    }

    private static String exclusion(Exclusion exclusion) {
        return object(field("student_id", exclusion.studentId()), field("topic_id", exclusion.topicId()));
    }

    private static String preference(Preference preference) {
        return object(
                field("application_id", preference.applicationId()),
                field("rank", preference.rank()),
                field("student_id", preference.studentId()),
                field("topic_id", preference.topicId()));
    }

    private static String student(Student student) {
        return object(field("major_id", student.majorId()), field("student_id", student.studentId()));
    }

    private static String teacher(Teacher teacher) {
        return object(field("remaining", teacher.remaining()), field("teacher_id", teacher.teacherId()));
    }

    private static String topic(Topic topic) {
        return object(
                field("majors", array(topic.majors(), CanonicalJson::major)),
                field("remaining", topic.remaining()),
                field("teacher_id", topic.teacherId()),
                field("topic_id", topic.topicId()));
    }

    private static String major(MajorQuota major) {
        return object(field("major_id", major.majorId()), field("remaining", major.remaining()));
    }

    private static String object(String... fields) {
        return '{' + String.join(",", fields) + '}';
    }

    private static <T> String array(List<T> items, Function<T, String> writer) {
        return items.stream().map(writer).collect(Collectors.joining(",", "[", "]"));
    }

    private static String field(String name, long value) {
        if (value < 0 || value > MAX_NUMBER) {
            throw new IllegalArgumentException(name + " is outside 0 to 2^53 - 1: " + value);
        }
        return field(name, Long.toString(value));
    }

    private static String field(String name, String json) {
        return '"' + name + "\":" + json;
    }

    /** The digest of a text that has been stored. */
    public static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
