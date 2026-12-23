package com.topicmatching.topic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@AutoConfigureMockMvc
class AdminTopicApiTests extends TopicScenario {

    private static final String TOPICS = "/api/admin/topics";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Test
    @DisplayName("FR-03 查询待审核的题目、查看全部字段、退回并填写意见、撤下")
    void reviewsTopics() {
        long topicId = topicWith(ReviewStatus.PENDING_REVIEW, 2);
        draft(1);

        String query = "?batchId=" + batchId + "&status=PENDING_REVIEW&teacherId=" + teacherId + "&keyword=T001&size=5";
        assertThat(send("root-admin", HttpMethod.GET, TOPICS + query, "")).hasStatusOk().bodyJson().isEqualTo("""
                        {"items": [{"id": %d, "title": "题目", "teacherId": %d, "teacherNo": "T001",
                          "teacherName": "教师 T001", "capacity": 2, "occupied": 0, "reviewStatus": "PENDING_REVIEW"}],
                         "total": 1}
                        """.formatted(topicId, teacherId));
        assertThat(send("root-admin", HttpMethod.GET, TOPICS + "/" + topicId, "")).hasStatusOk()
                .bodyJson().isLenientlyEqualTo("""
                        {"batchId": %d, "teacherNo": "T001", "teacherName": "教师 T001", "topic": {"title": "题目",
                          "requirements": "熟悉 Java", "topicType": "应用开发", "topicSource": "教师自拟",
                          "content": "研究内容", "eligibleMajors": [{"name": "计算机"}, {"name": "软件"}]}}
                        """.formatted(batchId));

        assertThat(send("root-admin", HttpMethod.POST, TOPICS + "/" + topicId + "/review",
                "{\"decision\": \"RETURN\", \"comment\": \"请补充\"}")).hasStatusOk().bodyJson().isLenientlyEqualTo(
                        "{\"topic\": {\"reviewStatus\": \"RETURNED\", \"reviewComment\": \"请补充\"}}");
        assertThat(send("root-admin", HttpMethod.POST, TOPICS + "/" + topicId + "/withdraw", "")).hasStatusOk()
                .bodyJson().extractingPath("$.topic.reviewStatus").isEqualTo("WITHDRAWN");
    }

    @Test
    @DisplayName("没有审核结论、意见超长、列表未指定批次：400 VALIDATION_FAILED；题目不存在：404 NOT_FOUND")
    void validatesTheRequests() {
        long topicId = topicWith(ReviewStatus.PENDING_REVIEW, 1);

        MvcTestResult review = send("root-admin", HttpMethod.POST, TOPICS + "/" + topicId + "/review",
                "{\"comment\": \"" + "字".repeat(501) + "\"}");
        assertRejected(review, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        assertThat(review).bodyJson().extractingPath("$.errors[*].field").asArray()
                .containsExactlyInAnyOrder("decision", "comment");
        assertRejected(send("root-admin", HttpMethod.GET, TOPICS, ""), HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        assertRejected(send("root-admin", HttpMethod.GET, TOPICS + "/0", ""), HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    @Test
    @DisplayName("AC-22 教师不能审核题目：403 ACCESS_DENIED，题目不变")
    void onlyAdministratorsReview() {
        long topicId = topicWith(ReviewStatus.PENDING_REVIEW, 1);

        assertRejected(send("T001", HttpMethod.POST, TOPICS + "/" + topicId + "/review",
                "{\"decision\": \"APPROVE\"}"), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
        assertThat(statusOf(topicId)).isEqualTo("PENDING_REVIEW");
    }

    private MvcTestResult send(String username, HttpMethod method, String path, String body) {
        return mvc.method(method).uri(path).with(user(accounts.loadUserByUsername(username))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private static void assertRejected(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
