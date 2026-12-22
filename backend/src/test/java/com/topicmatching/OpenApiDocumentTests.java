package com.topicmatching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** Run with {@code -Dopenapi.write=true} to rewrite the document after changing the API. */
@SpringBootTest
@AutoConfigureMockMvc
class OpenApiDocumentTests {

    private static final Path DOCUMENT = Path.of("../docs/api/openapi.json");

    @Autowired
    private MockMvcTester mvc;

    @Test
    @DisplayName("docs/api/openapi.json 与接口一致")
    void documentShowsTheApi() throws IOException {
        String api = new String(mvc.get().uri("/v3/api-docs").with(user("someone")).exchange()
                .getResponse().getContentAsByteArray(), StandardCharsets.UTF_8) + "\n";

        if (Boolean.getBoolean("openapi.write")) {
            Files.writeString(DOCUMENT, api);
        }
        assertThat(Files.readString(DOCUMENT)).isEqualTo(api);
    }

    @Test
    @DisplayName("开发和测试环境提供文档页面")
    void servesThePage() {
        assertThat(mvc.get().uri("/swagger-ui/index.html").with(user("someone"))).hasStatusOk();
    }
}
