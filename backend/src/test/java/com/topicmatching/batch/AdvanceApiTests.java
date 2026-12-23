package com.topicmatching.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.topicmatching.support.ConcurrentTest;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.Race;
import com.topicmatching.support.TestData;
import com.topicmatching.topic.TopicService;

/** From the first draft of a topic to the list of the students, over HTTP. */
@SpringBootTest
@AutoConfigureMockMvc
class AdvanceApiTests {

    private static final String FROM_REVIEW = "{\"currentStage\": {\"stage\": \"TOPIC_REVIEW\"}}";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Autowired
    private BatchService batchService;

    @Autowired
    private TopicService topicService;

    @Autowired
    private TestData testData;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private Clock clock;

    private long computing;
    private long teacherId;
    private long batchId;
    private String round;

    @BeforeEach
    void createBatch() {
        databaseCleaner.clean();
        long admin = testData.admin("root-admin");
        BatchDetails batch = batchService.save("2027 届", 1, clock.instant(), admin);
        batchId = batch.batch().getId();
        round = "/api/admin/rounds/" + batch.schedule().rounds().get(0).getId();
        batchService.start(batchId, admin);
        computing = testData.major("计算机");
        testData.participant(batchId, testData.student("S001", computing));
        teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 1);
    }

    @Test
    @DisplayName("AC-03 题目提交、退回、再次提交并通过后推进到第一轮填报：面向专业的学生在列表中看到该题")
    void aReviewedTopicIsPublished() {
        assertThat(createTopic()).hasStatus(HttpStatus.CREATED);
        String topic = "/topics/" + testData.operationLogs().stream().filter(log -> log.startsWith("CREATE_TOPIC"))
                .findFirst().orElseThrow().split(" ")[2];
        for (String decision : new String[] {"RETURN", "APPROVE"}) {
            assertThat(send("T001", HttpMethod.POST, "/api/teacher" + topic + "/submit", "")).hasStatusOk();
            assertThat(send("root-admin", HttpMethod.POST, "/api/admin" + topic + "/review",
                    "{\"decision\": \"%s\", \"comment\": \"意见\"}".formatted(decision))).hasStatusOk();
        }

        assertThat(send("root-admin", HttpMethod.GET, round + "/advance-preview", "")).hasStatusOk().bodyJson()
                .isLenientlyEqualTo("{\"topicsToWithdraw\": 0, \"supply\": {\"freePlaces\": 1, \"unmatched\": 1}}");
        assertThat(send("root-admin", HttpMethod.POST, round + "/advance", FROM_REVIEW)).hasStatusOk().bodyJson()
                .isLenientlyEqualTo("{\"currentStage\": {\"roundNo\": 1, \"stage\": \"FILLING\"}}");

        assertThat(send("S001", HttpMethod.GET, "/api/student/topics?batchId=" + batchId, "")).hasStatusOk()
                .bodyJson().extractingPath("$.topics.items[*].title").asArray().containsExactly("推荐系统");
    }

    @Test
    @DisplayName("总量不足：409 SUPPLY_INSUFFICIENT，errors 列出数字；缺少当前阶段：400；教师：403")
    void rejectsRequests() {
        MvcTestResult result = send("root-admin", HttpMethod.POST, round + "/advance", FROM_REVIEW);
        assertRejected(result, HttpStatus.CONFLICT, "SUPPLY_INSUFFICIENT");
        assertThat(result).bodyJson().extractingPath("$.errors[*].reason").asArray()
                .containsExactly("合计：可录名额 0 / 未匹配人数 1");

        assertRejected(send("root-admin", HttpMethod.POST, round + "/advance", "{\"currentStage\": {}}"),
                HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        // AC-54: confirmed without a reason
        assertRejected(send("root-admin", HttpMethod.POST, round + "/advance",
                "{\"currentStage\": {\"stage\": \"TOPIC_REVIEW\"}, \"confirmationReason\": \" \\n\"}"),
                HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        assertRejected(send("T001", HttpMethod.POST, round + "/advance", FROM_REVIEW),
                HttpStatus.FORBIDDEN, "ACCESS_DENIED");
    }

    @ConcurrentTest
    @DisplayName("教师新增题目与推进同时进行：题目被拒绝或随发布撤下，不会留下草稿")
    void noDraftIsLeftAfterThePublication() throws Exception {
        testData.topic(batchId, teacherId, 1, computing);

        List<Race.Outcome<MvcTestResult>> outcomes = Race.run(List.<Callable<MvcTestResult>>of(() -> {
            // The advance checks the data first; without a pause the topic would always be there before that ends
            Thread.sleep(ThreadLocalRandom.current().nextInt(20));
            return createTopic();
        }, () -> send("root-admin", HttpMethod.POST, round + "/advance", FROM_REVIEW)));

        assertThat(outcomes.get(1).value()).hasStatusOk();
        assertThat(topicService.countUnapproved(batchId)).isZero();
    }

    private MvcTestResult createTopic() {
        return send("T001", HttpMethod.POST, "/api/teacher/topics?batchId=" + batchId, """
                {"title": "推荐系统", "requirements": "要求", "topicType": "设计", "topicSource": "科研",
                 "content": "内容"}
                """);
    }

    private MvcTestResult send(String username, HttpMethod method, String path, String body) {
        return mvc.method(method).uri(path).with(user(accounts.loadUserByUsername(username))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private static void assertRejected(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
