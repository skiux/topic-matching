package com.topicmatching.allocation.algorithm;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;

/** The files are described in src/test/resources/allocation/README.md. */
class AllocationGoldenTests {

    @ParameterizedTest(name = "{0}")
    @CsvFileSource(resources = "/allocation/digests.txt", delimiter = ' ')
    @DisplayName("AC-42 固定快照的两个摘要、洗牌顺序和每名学生的结果与预期文件完全一致")
    void theResultIsThatOfTheGoldenFile(String name, String inputSha256, String snapshotSha256) throws Exception {
        AllocationSnapshot snapshot = CanonicalJson.parse(Files.readString(file(name + ".json")));

        assertThat(CanonicalJson.inputSha256(snapshot.input())).isEqualTo(inputSha256);
        assertThat(CanonicalJson.snapshotSha256(snapshot)).isEqualTo(snapshotSha256);
        assertThat(AllocationFiles.allocate(file(name + ".json"))).isEqualTo(Files.readString(file(name + ".tsv")));
    }

    private static Path file(String name) throws URISyntaxException {
        return Path.of(AllocationGoldenTests.class.getResource("/allocation/" + name).toURI());
    }
}
