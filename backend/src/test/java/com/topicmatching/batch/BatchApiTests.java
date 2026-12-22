package com.topicmatching.batch;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.topicmatching.support.DatabaseCleaner;

@SpringBootTest
@AutoConfigureMockMvc
class BatchApiTests {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private BatchMapper batchMapper;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void emptyDatabase() {
        databaseCleaner.clean();
    }

    @Test
    @WithMockUser(roles = "STUDENT")
    @DisplayName("登录后返回数据库中的批次，新的在前；时间输出为带偏移的 ISO-8601")
    void listsBatchesNewestFirst() {
        long older = saveAt("2026 届", "2025-12-19T23:30:00.500Z");
        long newer = saveAt("2027 届", "2026-12-20T01:00:00Z");

        assertThat(mvc.get().uri("/api/batches")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                [
                  {"id": %d, "name": "2027 届", "createdAt": "2026-12-20T01:00:00Z"},
                  {"id": %d, "name": "2026 届", "createdAt": "2025-12-19T23:30:00.500Z"}
                ]
                """.formatted(newer, older));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT CAST(created_at AS CHAR) FROM selection_batch WHERE id = ?", String.class, newer))
                .isEqualTo("2026-12-20 01:00:00.000");
    }

    @Test
    @DisplayName("未登录：401")
    void requiresLogin() {
        assertThat(mvc.get().uri("/api/batches")).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    private long saveAt(String name, String instant) {
        Batch batch = new Batch();
        batch.setName(name);
        batch.setStatus(BatchStatus.DRAFT);
        batch.setCreatedAt(Instant.parse(instant));
        batchMapper.insert(batch);
        return batch.getId();
    }
}
