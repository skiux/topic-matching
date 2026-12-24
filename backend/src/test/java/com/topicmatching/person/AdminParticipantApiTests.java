package com.topicmatching.person;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TableFiles;
import com.topicmatching.support.TestData;

@SpringBootTest
@AutoConfigureMockMvc
class AdminParticipantApiTests {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Autowired
    private TestData testData;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long software;
    private long network;
    private long student;
    private String participants;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        testData.admin("root-admin");
        testData.teacher("T001");
        software = testData.major("软件");
        network = testData.major("网络");
        long batchId = testData.batch();
        testData.dualSelectionRound(batchId, 1);
        student = testData.student("S1", software);
        testData.participant(batchId, student);
        testData.participant(batchId, testData.student("S2", network));
        testData.participant(testData.batch(), testData.student("S3", network));
        participants = "/api/admin/batches/" + batchId + "/participants";
    }

    @Test
    @DisplayName("查询参与名单：含专业快照；人员的当前专业与快照不同时一并返回")
    void listsParticipants() {
        send(HttpMethod.POST, "/api/admin/students/" + student + "/correct-major", majorChange(network));

        assertThat(send(HttpMethod.GET, participants + "?size=1", "")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"total": 2, "items": [{"studentId": %d, "studentNo": "S1", "name": "学生 S1", "className": "一班",
                  "major": {"id": %d, "name": "软件"}, "presentMajor": {"id": %d, "name": "网络"},
                  "matchStatus": "UNMATCHED"}]}
                """.formatted(student, software, network));
        assertThat(send(HttpMethod.GET, participants + "?page=2&size=1", "")).bodyJson()
                .extractingPath("$.items[0].presentMajor").isNull();
    }

    @ParameterizedTest
    @CsvSource({"keyword=s1, 1", "keyword=学生, 2", "keyword=%, 0", "matchStatus=UNMATCHED, 2", "matchStatus=MANUAL, 0",
            "majorId={network}, 1", "majorId={network}&keyword=S1, 0"})
    @DisplayName("按部分学号或姓名、专业和匹配状态筛选")
    void filtersParticipants(String query, int expected) {
        MvcTestResult result = mvc.get().uri(participants + "?"
                + query.replace("{network}", String.valueOf(network)).replace("=%", "=%25"))
                .with(user(accounts.loadUserByUsername("root-admin"))).exchange();

        assertThat(result).hasStatusOk().bodyJson().extractingPath("$.total").isEqualTo(expected);
        assertThat(result).bodyJson().extractingPath("$.items").asArray().hasSize(expected);
    }

    @Test
    @DisplayName("导入、补充、更正和删除：返回变化后的数据；重复补充返回 200，不再加入")
    void changesTheList() {
        testData.student("S4", software);

        assertThat(mvc.post().uri(participants + "/import").multipart()
                .file(new MockMultipartFile("file", "a.xlsx", null, TableFiles.xlsx("学号", "S1", "S3")))
                .with(user(accounts.loadUserByUsername("root-admin"))).with(csrf()).exchange())
                .hasStatusOk().bodyJson().isStrictlyEqualTo("{\"added\": 1, \"unchanged\": 1}");
        assertThat(send(HttpMethod.POST, participants, "{\"studentNo\": \" S4 \", \"reason\": \"补录\"}"))
                .hasStatus(HttpStatus.CREATED).bodyJson().extractingPath("$.studentNo").isEqualTo("S4");
        // Imported by the same administrator above
        assertThat(send(HttpMethod.POST, participants, "{\"studentNo\": \"S3\", \"reason\": \"补录\"}"))
                .hasStatus(HttpStatus.OK).bodyJson().extractingPath("$.studentNo").isEqualTo("S3");
        assertThat(send(HttpMethod.POST, participants + "/" + student + "/correct-major", majorChange(network)))
                .hasStatusOk().bodyJson().extractingPath("$.major.name").isEqualTo("网络");
        assertThat(send(HttpMethod.DELETE, participants + "/" + student, "")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(send(HttpMethod.GET, participants, "")).bodyJson().extractingPath("$.items[*].studentNo").asArray()
                .containsExactly("S2", "S3", "S4");
    }

    @Test
    @DisplayName("AC-50 ④ 更正人员的专业：返回更正后的学生")
    void correctsTheMajorOfAStudent() {
        assertThat(send(HttpMethod.POST, "/api/admin/students/" + student + "/correct-major", majorChange(network)))
                .hasStatusOk().bodyJson().isStrictlyEqualTo("""
                        {"id": %d, "studentNo": "S1", "name": "学生 S1", "className": "一班",
                         "major": {"id": %d, "name": "网络"}}
                        """.formatted(student, network));
        assertThat(testData.operationLogs()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"students", "participants", "add"})
    @DisplayName("AC-50 ④、AC-51 ② 更正专业或补充学生不填原因：400 VALIDATION_FAILED，数据不变")
    void requiresAReason(String target) {
        Object before = testData.businessRows();
        String path = switch (target) {
            case "students" -> "/api/admin/students/" + student + "/correct-major";
            case "participants" -> participants + "/" + student + "/correct-major";
            default -> participants;
        };

        MvcTestResult result = send(HttpMethod.POST, path,
                "{\"majorId\": " + network + ", \"studentNo\": \"S3\", \"reason\": \" \"}");

        assertRejected(result, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray().containsExactly("reason");
        assertThat(testData.businessRows()).isEqualTo(before);
    }

    @Test
    @DisplayName("批次不存在：404 NOT_FOUND；AC-22 教师不能查询和修改名单：403 ACCESS_DENIED")
    void protectsTheList() {
        assertRejected(send(HttpMethod.GET, "/api/admin/batches/0/participants", ""),
                HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertRejected(sendAs("T001", HttpMethod.GET, participants, ""), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
        assertRejected(sendAs("T001", HttpMethod.DELETE, participants + "/" + student, ""),
                HttpStatus.FORBIDDEN, "ACCESS_DENIED");
    }

    private static String majorChange(long majorId) {
        return "{\"majorId\": " + majorId + ", \"reason\": \"转专业\"}";
    }

    private MvcTestResult send(HttpMethod method, String path, String body) {
        return sendAs("root-admin", method, path, body);
    }

    private MvcTestResult sendAs(String username, HttpMethod method, String path, String body) {
        return mvc.method(method).uri(path).with(user(accounts.loadUserByUsername(username))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private static void assertRejected(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
