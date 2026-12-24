package com.topicmatching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.net.URI;
import java.time.Instant;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.SettableClock;
import com.topicmatching.support.TestData;

/** An account may change its applications 30 times a minute (decision 0019, item 10). */
@SpringBootTest
@AutoConfigureMockMvc
class SubmissionLimitTests {

    @TestConfiguration
    static class StoppedClock {

        @Bean
        @Primary
        SettableClock settableClock() {
            return new SettableClock();
        }
    }

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private SettableClock clock;

    @Autowired
    private UserDetailsService accounts;

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long batchId;
    private long roundId;
    private long topicId;

    @ParameterizedTest
    @ValueSource(strings = {"FILLING", "PREF_FILLING"})
    @DisplayName("AC-79 1 分钟内第 31 次提交、撤回或保存顺序：429 RATE_LIMITED，数据不变；查询和其他账号不受影响，1 分钟后恢复")
    void limitsTheRequestsOfAnAccount(String stage) {
        openRound(stage);
        Instant start = clock.instant();

        assertThat(submit("S001")).hasStatus(HttpStatus.CREATED);
        long applicationId = jdbcTemplate.queryForObject("SELECT id FROM application", Long.class);
        String withdrawal = "applications/" + applicationId + "/withdraw";
        String order = "rounds/" + roundId + "/application-order";
        assertThat(send("S001", HttpMethod.PUT, order, "{\"applicationIds\": [" + applicationId + "]}")).hasStatusOk();
        assertRejected(send("S001", HttpMethod.PUT, order, "{}"), HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        clock.set(start.plusSeconds(30));
        IntStream.rangeClosed(4, 30).forEach(number ->
                assertRejected(submit("S001"), HttpStatus.CONFLICT, "DUPLICATE_APPLICATION"));

        clock.set(start.plusSeconds(60).minusMillis(1));
        Object before = testData.businessRows();
        assertRejected(submit("S001"), HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED");
        assertRejected(send("S001", HttpMethod.POST, withdrawal, ""), HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED");
        assertRejected(send("S001", HttpMethod.PUT, order, "{}"), HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED");
        assertRejected(send("S001", HttpMethod.POST, withdrawal.replace("s/", "%73/"), ""),
                HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED");
        assertThat(testData.businessRows()).isEqualTo(before);
        assertThat(mvc.get().uri("/api/student/applications?batchId=" + batchId)
                .with(user(accounts.loadUserByUsername("S001")))).hasStatusOk();
        assertThat(submit("S002")).hasStatus(HttpStatus.CREATED);

        clock.set(start.plusSeconds(120));
        assertThat(send("S001", HttpMethod.POST, withdrawal, "")).hasStatusOk();
    }

    private void openRound(String stage) {
        databaseCleaner.clean();
        long majorId = testData.major("计算机");
        batchId = testData.batch();
        roundId = stage.equals("FILLING") ? testData.dualSelectionRound(batchId, 1)
                : testData.allocationRound(batchId, 1);
        jdbcTemplate.update("UPDATE selection_round SET default_application_limit = 6");
        testData.stage(roundId, stage);
        testData.participant(batchId, testData.student("S001", majorId));
        testData.participant(batchId, testData.student("S002", majorId));
        long teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 5);
        topicId = testData.topic(batchId, teacherId, 1, majorId);
    }

    private MvcTestResult submit(String username) {
        return send(username, HttpMethod.POST, "applications",
                "{\"roundId\": %d, \"topicId\": %d}".formatted(roundId, topicId));
    }

    private MvcTestResult send(String username, HttpMethod method, String path, String content) {
        return mvc.method(method).uri(URI.create("/api/student/" + path))
                .with(user(accounts.loadUserByUsername(username))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(content).exchange();
    }

    private static void assertRejected(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
