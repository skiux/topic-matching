package com.topicmatching.allocation.algorithm;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.topicmatching.allocation.algorithm.AllocationInput.MajorQuota;
import com.topicmatching.allocation.algorithm.AllocationInput.Preference;
import com.topicmatching.allocation.algorithm.AllocationInput.Rules;
import com.topicmatching.allocation.algorithm.AllocationInput.Student;
import com.topicmatching.allocation.algorithm.AllocationInput.Teacher;
import com.topicmatching.allocation.algorithm.AllocationInput.Topic;

class AllocationFilesTests {

    @Test
    @DisplayName("每个 x.json 写出一个 x.tsv：一行表头，每条明细一行，没有的值为空字段")
    void everySnapshotFileGivesATable(@TempDir Path input, @TempDir Path output) throws IOException {
        Files.writeString(input.resolve("full.json"), snapshot(0));
        Files.writeString(input.resolve("free.json"), snapshot(1));

        AllocationFiles.main(new String[] {input.toString(), output.toString()});

        String header = "sequence_no\tstudent_id\tmajor_id\tmatch_type\ttopic_id\tteacher_id\tpreference_rank\t"
                + "application_id\tcandidate_count\tdrawn_index\tpreference_misses\tunmatched_reason_code\n";
        assertThat(output.resolve("full.tsv"))
                .hasContent(header + "1\t1001\t11\tUNASSIGNED\t\t\t\t\t0\t\t1:TOPIC_FULL\tNO_ASSIGNABLE_TOPIC\n");
        assertThat(output.resolve("free.tsv"))
                .hasContent(header + "1\t1001\t11\tALLOCATION_PREFERENCE\t301\t501\t1\t9001\t\t\t\t\n");
    }

    private static String snapshot(int remaining) {
        AllocationInput input = new AllocationInput(1, 3, new Rules(3), List.of(new Student(1001, 11)),
                List.of(new Preference(9001, 1001, 301, 1)),
                List.of(new Topic(301, 501, remaining, List.of(new MajorQuota(11, 1)))),
                List.of(new Teacher(501, remaining)), List.of());
        return CanonicalJson.write(new AllocationSnapshot(AllocRsd1.VERSION, input, 0));
    }
}
