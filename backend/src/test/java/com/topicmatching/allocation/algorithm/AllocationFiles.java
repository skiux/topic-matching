package com.topicmatching.allocation.algorithm;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Writes the results of snapshot files as tab-separated text, to compare them with another implementation. */
public final class AllocationFiles {

    private static final String HEADER = String.join("\t", "sequence_no", "student_id", "major_id", "match_type",
            "topic_id", "teacher_id", "preference_rank", "application_id", "candidate_count", "drawn_index",
            "preference_misses", "unmatched_reason_code") + "\n";

    private AllocationFiles() {
    }

    /** Arguments: input directory, output directory. Writes x.tsv for every x.json. */
    public static void main(String[] args) throws IOException {
        Path output = Files.createDirectories(Path.of(args[1]));
        try (DirectoryStream<Path> snapshots = Files.newDirectoryStream(Path.of(args[0]), "*.json")) {
            for (Path snapshot : snapshots) {
                String name = snapshot.getFileName().toString().replaceFirst("json$", "tsv");
                Files.writeString(output.resolve(name), allocate(snapshot));
            }
        }
    }

    public static String allocate(Path snapshot) throws IOException {
        List<AllocationDetail> details = AllocRsd1.allocate(CanonicalJson.parse(Files.readString(snapshot)));
        return details.stream().map(AllocationFiles::line).collect(Collectors.joining("", HEADER, ""));
    }

    private static String line(AllocationDetail detail) {
        return Stream.of(detail.sequenceNo(), detail.studentId(), detail.majorId(), detail.matchType(),
                        detail.topicId(), detail.teacherId(), detail.preferenceRank(), detail.applicationId(),
                        detail.candidateCount(), detail.drawnIndex(), detail.preferenceMisses(),
                        detail.unmatchedReasonCode())
                .map(value -> Objects.toString(value, "")).collect(Collectors.joining("\t", "", "\n"));
    }
}
