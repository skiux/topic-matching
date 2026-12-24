package com.topicmatching.topic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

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

import com.jayway.jsonpath.JsonPath;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

@SpringBootTest
@AutoConfigureMockMvc
class TeacherTopicApiTests {

    private static final String TOPICS = "/api/teacher/topics";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Autowired
    private TestData testData;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long majorId;
    private long batchId;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        majorId = testData.major("计算机");
        batchId = testData.batch();
        testData.topicReview(batchId);
        testData.participants(batchId, majorId, 1);
        testData.teacherQuota(batchId, testData.teacher("T001"), 3);
        testData.teacher("T002");
        testData.admin("root-admin");
    }

    @Test
    @DisplayName("FR-08 新增、提交、修改、撤下，查询返回题目、名额、可选专业和能否编辑")
    void maintainsTopics() throws Exception {
        MvcTestResult created = send("T001", HttpMethod.POST, TOPICS + "?batchId=" + batchId, """
                {"title": "选题系统", "requirements": "熟悉 Java", "topicType": "应用开发", "topicSource": "教师自拟",
                 "content": "研究内容", "eligibleMajorIds": [%d], "capacity": 2}
                """.formatted(majorId));
        assertThat(created).hasStatus(HttpStatus.CREATED);
        Number id = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        assertThat(send("T001", HttpMethod.POST, TOPICS + "/" + id + "/submit", "")).hasStatusOk();

        assertThat(send("T001", HttpMethod.GET, TOPICS + "?batchId=" + batchId, "")).hasStatusOk()
                .bodyJson().isLenientlyEqualTo("""
                        {"editable": true, "topicReview": {"stage": "TOPIC_REVIEW"},
                         "quota": 3, "quotaOccupied": 0, "validCapacitySum": 2,
                         "majors": [{"id": %d, "name": "计算机"}],
                         "topics": [{"title": "选题系统", "requirements": "熟悉 Java", "topicType": "应用开发",
                           "topicSource": "教师自拟", "content": "研究内容", "capacity": 2, "occupied": 0,
                           "eligibleMajors": [{"id": %d, "name": "计算机"}], "reviewStatus": "PENDING_REVIEW",
                           "reviewComment": null}]}
                        """.formatted(majorId, majorId));

        assertThat(send("T001", HttpMethod.PUT, TOPICS + "/" + id, """
                {"title": "新名称", "requirements": "熟悉 Java", "topicType": "应用开发", "topicSource": "教师自拟",
                 "content": "研究内容"}
                """)).hasStatusOk().bodyJson().isLenientlyEqualTo("{\"title\": \"新名称\", \"capacity\": 1}");
        assertThat(send("T001", HttpMethod.POST, TOPICS + "/" + id + "/withdraw", "")).hasStatusOk();
        assertThat(send("T001", HttpMethod.GET, TOPICS + "?batchId=" + batchId, "")).hasStatusOk()
                .bodyJson().extractingPath("$.topics").asArray().isEmpty();
    }

    @Test
    @DisplayName("名称为空、文本超长、容量小于 1、面向专业为空列表：400 VALIDATION_FAILED，errors 指出字段")
    void validatesTheFields() {
        MvcTestResult result = send("T001", HttpMethod.POST, TOPICS + "?batchId=" + batchId, """
                {"title": " ", "requirements": "%s", "topicType": "%s", "topicSource": "%s", "content": "%s",
                 "capacity": 0, "eligibleMajorIds": []}
                """.formatted("字".repeat(2001), "字".repeat(51), "字".repeat(51), "字".repeat(5001)));

        assertRejected(result, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray().containsExactlyInAnyOrder(
                "title", "requirements", "topicType", "topicSource", "content", "capacity", "eligibleMajorIds");
        assertThat(result).bodyJson().extractingPath("$.errors[*].reason").asArray()
                .contains("不能为空", "至少选择一个专业");
    }

    @Test
    @DisplayName("AC-22 在本批次没有名额的教师和管理员：403 ACCESS_DENIED")
    void onlyTeachersOfTheBatch() {
        String path = TOPICS + "?batchId=" + batchId;

        MvcTestResult withoutQuota = send("T002", HttpMethod.POST, path, "{\"title\": \"题目\"}");
        assertRejected(withoutQuota, HttpStatus.FORBIDDEN, "ACCESS_DENIED");
        assertThat(withoutQuota).bodyJson().extractingPath("$.detail").isEqualTo("您在本批次没有教师名额");
        assertRejected(send("T002", HttpMethod.GET, path, ""), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
        assertRejected(send("root-admin", HttpMethod.GET, path, ""), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
    }

    private MvcTestResult send(String username, HttpMethod method, String path, String body) {
        return mvc.method(method).uri(path).with(user(accounts.loadUserByUsername(username))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private static void assertRejected(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
