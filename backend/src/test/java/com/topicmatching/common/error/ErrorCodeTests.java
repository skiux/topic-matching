package com.topicmatching.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class ErrorCodeTests {

    @ParameterizedTest
    @EnumSource
    @DisplayName("错误码和 HTTP 状态与需求规格 9.5 节的表一致")
    void matchesTheRequirements(ErrorCode code) throws IOException {
        assertThat(Files.readString(Path.of("../docs/requirements/srs.md")))
                .contains("\n| " + code + " | " + code.status().value() + " | ");
    }
}
