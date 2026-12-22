package com.topicmatching.allocation.algorithm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.topicmatching.allocation.algorithm.AllocationInput.Exclusion;
import com.topicmatching.allocation.algorithm.AllocationInput.MajorQuota;
import com.topicmatching.allocation.algorithm.AllocationInput.Preference;
import com.topicmatching.allocation.algorithm.AllocationInput.Rules;
import com.topicmatching.allocation.algorithm.AllocationInput.Student;
import com.topicmatching.allocation.algorithm.AllocationInput.Teacher;
import com.topicmatching.allocation.algorithm.AllocationInput.Topic;

class CanonicalJsonTests {

    private static final long SEED = 140737488355327L;

    /** The example of docs/design/allocation.md, section 3.2. */
    private static final String EXAMPLE = """
            {
              "algorithm_version": "ALLOC-RSD-1",
              "input": {
                "batch_id": 1,
                "exclusions": [{"student_id": 1002, "topic_id": 301}],
                "preferences": [
                  {"application_id": 9001, "rank": 1, "student_id": 1001, "topic_id": 301},
                  {"application_id": 9002, "rank": 2, "student_id": 1001, "topic_id": 302}
                ],
                "round_id": 3,
                "rules": {"preference_limit": 3},
                "students": [
                  {"major_id": 11, "student_id": 1001},
                  {"major_id": 12, "student_id": 1002}
                ],
                "teachers": [{"remaining": 2, "teacher_id": 501}],
                "topics": [
                  {"majors": [{"major_id": 11, "remaining": 1}, {"major_id": 12, "remaining": 1}],
                   "remaining": 1, "teacher_id": 501, "topic_id": 301},
                  {"majors": [{"major_id": 11, "remaining": 1}],
                   "remaining": 1, "teacher_id": 501, "topic_id": 302}
                ]
              },
              "seed": 140737488355327
            }
            """.replaceAll("\\s", "");

    // Computed from the example with Python's json and hashlib
    private static final String INPUT_SHA256 = "3953ac716e89f6ac8b15d84fde2c3b2bbe6ccb6666d48428adf8609c7d3ad693";
    private static final String SNAPSHOT_SHA256 = "b5e470d98df8b5ba4bcb4035f60582eb494f7c90baae21031aeaba2f699593ba";

    @Test
    @DisplayName("示例快照以打乱的顺序构造，规范化文本与设计文档的示例一致，两个摘要与独立计算的值相同")
    void theExampleGivesTheDocumentedTextInAnyOrder() {
        AllocationInput input = new AllocationInput(1, 3, new Rules(3),
                List.of(new Student(1002, 12), new Student(1001, 11)),
                List.of(new Preference(9002, 1001, 302, 2), new Preference(9001, 1001, 301, 1)),
                List.of(new Topic(302, 501, 1, List.of(new MajorQuota(11, 1))),
                        new Topic(301, 501, 1, List.of(new MajorQuota(12, 1), new MajorQuota(11, 1)))),
                List.of(new Teacher(501, 2)),
                List.of(new Exclusion(1002, 301), new Exclusion(1002, 301)));
        AllocationSnapshot snapshot = new AllocationSnapshot("ALLOC-RSD-1", input, SEED);

        assertThat(CanonicalJson.write(snapshot)).isEqualTo(EXAMPLE);
        assertThat(CanonicalJson.inputSha256(input)).isEqualTo(INPUT_SHA256);
        assertThat(CanonicalJson.snapshotSha256(snapshot)).isEqualTo(SNAPSHOT_SHA256);
    }

    @Test
    @DisplayName("规范化文本经解析再序列化，结果相同；空数组输出 []")
    void parsingAndWritingGivesTheSameText() {
        String empty = "{\"algorithm_version\":\"ALLOC-RSD-1\",\"input\":{\"batch_id\":1,\"exclusions\":[],"
                + "\"preferences\":[],\"round_id\":3,\"rules\":{\"preference_limit\":3},\"students\":[],"
                + "\"teachers\":[],\"topics\":[]},\"seed\":0}";

        assertThat(CanonicalJson.write(CanonicalJson.parse(EXAMPLE))).isEqualTo(EXAMPLE);
        assertThat(CanonicalJson.write(CanonicalJson.parse(empty))).isEqualTo(empty);
    }

    @Test
    @DisplayName("input 中任何一个数字变化，input_sha256 都改变")
    void everyNumberOfTheInputChangesTheInputDigest() {
        int end = EXAMPLE.indexOf(",\"seed\"");
        Matcher number = Pattern.compile("(?<=:)\\d+").matcher(EXAMPLE).region(0, end);

        assertThat(number.results().toList()).hasSize(31).allSatisfy(match -> {
            String changed = EXAMPLE.substring(0, match.start()) + "0" + EXAMPLE.substring(match.end());
            AllocationInput input = CanonicalJson.read(changed).input();
            assertThat(CanonicalJson.inputSha256(input)).isNotEqualTo(INPUT_SHA256);
        });
    }

    @Test
    @DisplayName("只改 seed：input_sha256 不变，snapshot_sha256 改变")
    void theSeedOnlyChangesTheSnapshotDigest() {
        AllocationInput input = CanonicalJson.parse(EXAMPLE).input();
        AllocationSnapshot other = new AllocationSnapshot("ALLOC-RSD-1", input, SEED - 1);

        assertThat(CanonicalJson.inputSha256(other.input())).isEqualTo(INPUT_SHA256);
        assertThat(CanonicalJson.snapshotSha256(other)).isNotEqualTo(SNAPSHOT_SHA256);
    }

    @Test
    @DisplayName("不是规范化文本的快照不能解析：有空白、顺序不同、缺少字段或有多余字段")
    void otherTextsAreRefused() {
        List<String> texts = List.of(
                EXAMPLE + "\n",
                EXAMPLE.replace("{\"major_id\":11,\"student_id\":1001},{\"major_id\":12,\"student_id\":1002}",
                        "{\"major_id\":12,\"student_id\":1002},{\"major_id\":11,\"student_id\":1001}"),
                EXAMPLE.replace("\"batch_id\":1,", ""),
                EXAMPLE.replace("\"batch_id\":1,", "\"batch_id\":1,\"name\":1,"));

        assertThat(texts).doesNotContain(EXAMPLE).allSatisfy(
                text -> assertThatThrownBy(() -> CanonicalJson.parse(text)).isInstanceOf(RuntimeException.class));
    }

    @Test
    @DisplayName("超出 0 到 2^53 − 1 的整数和超出 48 位的 seed 被拒绝")
    void numbersOutsideTheRangeAreRefused() {
        AllocationInput input = CanonicalJson.parse(EXAMPLE).input();

        for (long batchId : new long[] {-1, 1L << 53}) {
            AllocationInput invalid = new AllocationInput(batchId, 3, input.rules(), input.students(),
                    input.preferences(), input.topics(), input.teachers(), input.exclusions());
            assertThatThrownBy(() -> CanonicalJson.write(invalid)).isInstanceOf(IllegalArgumentException.class);
        }
        for (long seed : new long[] {-1, 1L << 48}) {
            assertThatThrownBy(() -> new AllocationSnapshot("ALLOC-RSD-1", input, seed))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
