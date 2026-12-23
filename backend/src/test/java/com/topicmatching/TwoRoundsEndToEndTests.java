package com.topicmatching;

import static com.topicmatching.support.BrowserClient.json;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

import com.jayway.jsonpath.JsonPath;
import com.topicmatching.support.BrowserClient;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.ReconciliationInvariant;
import com.topicmatching.support.TableFiles;
import com.topicmatching.support.TestData;

/**
 * A batch from the import of the people to the end of the second dual selection round, only through the API and with
 * a session for everybody. The data are reconciled after every step.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class TwoRoundsEndToEndTests {

    @LocalServerPort
    private int port;

    @Autowired
    private TestData testData;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private ReconciliationInvariant reconciliation;

    /** By user name; the students are S1 to S5, the teachers T1 and T2. */
    private final Map<String, BrowserClient> browsers = new HashMap<>();
    private int batchId;

    @BeforeEach
    void createAdministrator() {
        databaseCleaner.clean();
        testData.admin("root-admin");
        login("root-admin", "password");
    }

    @Test
    @DisplayName("两轮双选：导入、出题、审核、填报、分段处理、确认、结算、公示，第二轮后全部匹配，调剂轮被跳过")
    void runsTwoRounds() {
        importPeople();
        createBatch();
        List<Integer> topics = List.of(createTopic("T1", "数据库"), createTopic("T1", "编译器"),
                createTopic("T2", "操作系统"), createTopic("T2", "计算机网络"), createTopic("T2", "人工智能"));

        // Round 1: everybody applies, S1 and S2 for the same topic
        advance("FILLING");
        assertThat(this.<Integer>read("S1", "/api/student/topics?batchId=" + batchId, "$.topics.total")).isEqualTo(5);
        submit("S1", topics.get(0));
        submit("S2", topics.get(0));
        submit("S2", topics.get(1));
        submit("S3", topics.get(2));
        submit("S4", topics.get(3));
        withdraw("S4", submit("S4", topics.get(4)));
        submit("S5", topics.get(1));
        order("S2", topics.get(1), topics.get(0));

        // S2 prefers the second topic now, for which S5 applies too
        advance("PROCESSING_1");
        decide("T1", "S1", "admit");
        decide("T1", "S2", "admit");
        decide("T1", "S5", "return");
        decide("T2", "S3", "admit");
        advance("PROCESSING_2");
        advance("PROCESSING_3");
        advance("CONFIRMING");
        answer("S1", "confirm");
        answer("S2", "decline");
        // S3 forgets to answer and S4 has not been decided on
        advance("CLOSED");
        publish(1, "S1");
        assertThat(statusesOf("S1")).containsExactly("CONFIRMED");
        assertThat(statusesOf("S2")).containsExactly("CANCELLED", "CANCELLED");
        assertThat(statusesOf("S3")).containsExactly("CANCELLED");
        assertThat(statusesOf("S4")).containsExactly("RETURNED", "WITHDRAWN");
        assertThat(statusesOf("S5")).containsExactly("RETURNED");

        // Round 2: a topic that was declined or returned by the teacher is out of reach, one that timed out is not
        advance("FILLING");
        assertThat(codeOf(apply("S1", topics.get(1)))).isEqualTo("STUDENT_ALREADY_ADMITTED");
        assertThat(codeOf(apply("S2", topics.get(1)))).isEqualTo("REAPPLY_NOT_ALLOWED");
        assertThat(codeOf(apply("S5", topics.get(1)))).isEqualTo("REAPPLY_NOT_ALLOWED");
        assertThat(codeOf(apply("S2", topics.get(0)))).isEqualTo("TOPIC_QUOTA_EXHAUSTED");
        submit("S2", topics.get(4));
        submit("S3", topics.get(2));
        submit("S4", topics.get(3));
        excludeS5();
        advance("PROCESSING_1");
        decide("T2", "S2", "admit");
        decide("T2", "S3", "admit");
        decide("T2", "S4", "admit");
        advance("PROCESSING_2");
        advance("PROCESSING_3");
        advance("CONFIRMING");
        for (String student : List.of("S2", "S3", "S4")) {
            answer(student, "confirm");
        }
        advance("SKIPPED");
        publish(2, "S2", "S3", "S4");
        assertThat(this.<Integer>read("root-admin", "/api/admin/rounds/" + roundId(2) + "/statistics",
                "$.participants.MATCHED")).isEqualTo(4);
        assertThat(this.<List<String>>read("T2", "/api/teacher/admissions?batchId=" + batchId, "$[*].status"))
                .containsExactly("EFFECTIVE", "EFFECTIVE", "EFFECTIVE");
    }

    private void importPeople() {
        ok(browser("root-admin").post("/api/admin/majors", "{\"name\": \"计算机\"}"));
        HttpResponse<String> students = browser("root-admin").upload("/api/admin/imports/students", "students.csv",
                TableFiles.csv(IntStream.rangeClosed(0, 5)
                        .mapToObj(number -> number == 0 ? "学号,姓名,专业,班级" : "S%d,学生%d,计算机,一班".formatted(number, number))
                        .toArray(String[]::new)));
        HttpResponse<String> teachers = browser("root-admin").upload("/api/admin/imports/teachers", "teachers.csv",
                TableFiles.csv("工号,姓名", "T1,教师1", "T2,教师2"));
        for (HttpResponse<String> accounts : List.of(ok(students), ok(teachers))) {
            BrowserClient.<List<Map<String, String>>>json(accounts, "$.accounts")
                    .forEach(account -> login(account.get("username"), account.get("password")));
        }
    }

    private void createBatch() {
        BrowserClient admin = browser("root-admin");
        batchId = json(ok(admin.post("/api/admin/batches", "{\"name\": \"2027 届\", \"topicReviewStartAt\": \"%s\"}"
                .formatted(Instant.now().minus(1, ChronoUnit.HOURS)))), "$.id");
        String batch = "/api/admin/batches/" + batchId;
        ok(admin.upload(batch + "/participants/import", "participants.csv",
                TableFiles.csv("学号", "S1", "S2", "S3", "S4", "S5")));
        List<Integer> teachers = read("root-admin", batch + "/teacher-quotas", "$.items[*].teacherId");
        ok(admin.put(batch + "/teacher-quotas", """
                {"quotas": [{"teacherId": %d, "capacity": 3}, {"teacherId": %d, "capacity": 3}]}
                """.formatted(teachers.get(0), teachers.get(1))));
        ok(admin.post(batch + "/start", ""));
        reconciliation.verify();
    }

    /** A topic with one place that the administrator approves; returns its id. */
    private int createTopic(String teacher, String title) {
        int id = json(ok(browser(teacher).post("/api/teacher/topics?batchId=" + batchId, """
                {"title": "%s", "requirements": "要求", "topicType": "设计", "topicSource": "科研", "content": "内容"}
                """.formatted(title))), "$.id");
        ok(browser(teacher).post("/api/teacher/topics/" + id + "/submit", ""));
        ok(browser("root-admin").post("/api/admin/topics/" + id + "/review", "{\"decision\": \"APPROVE\"}"));
        reconciliation.verify();
        return id;
    }

    /** Goes on to the next stage, as the page does: with the stage that the batch is in according to the server. */
    private void advance(String expected) {
        String batch = ok(browser("root-admin").get("/api/admin/batches/" + batchId)).body();
        Integer presentRound = JsonPath.read(batch, "$.currentStage.roundNo");
        String presentStage = JsonPath.read(batch, "$.currentStage.stage");
        int round = JsonPath.<List<Integer>>read(batch, "$.rounds[?(@.status != 'CLOSED')].id").get(0);
        HttpResponse<String> response = ok(browser("root-admin").post("/api/admin/rounds/" + round + "/advance",
                "{\"currentStage\": {\"roundNo\": %s, \"stage\": \"%s\"}}".formatted(presentRound, presentStage)));
        assertThat(BrowserClient.<String>json(response, "$.currentStage.stage")).isEqualTo(expected);
        reconciliation.verify();
    }

    private HttpResponse<String> apply(String student, int topic) {
        int round = read(student, "/api/student/applications?batchId=" + batchId, "$.round.id");
        return browser(student).post("/api/student/applications",
                "{\"roundId\": %d, \"topicId\": %d}".formatted(round, topic));
    }

    /** Returns the id of the application. */
    private int submit(String student, int topic) {
        int id = json(ok(apply(student, topic)), "$.id");
        reconciliation.verify();
        return id;
    }

    private void withdraw(String student, int application) {
        ok(browser(student).post("/api/student/applications/" + application + "/withdraw", ""));
        reconciliation.verify();
    }

    private void order(String student, int first, int second) {
        String applications = "/api/student/applications?batchId=" + batchId;
        List<Integer> ids = List.of(first, second).stream().map(topic -> this.<List<Integer>> read(student,
                applications, "$.applications[?(@.topicId == " + topic + ")].id").get(0)).toList();
        int round = read(student, applications, "$.round.id");
        ok(browser(student).put("/api/student/rounds/" + round + "/application-order",
                "{\"applicationIds\": " + ids + "}"));
    }

    /** The teacher decides on the only application of the student that belongs to the present stage. */
    private void decide(String teacher, String student, String decision) {
        List<Integer> decidable = read(teacher, "/api/teacher/applications?decidableOnly=true&batchId=" + batchId,
                "$.applications.items[?(@.studentNo == '" + student + "')].id");
        ok(browser(teacher).post("/api/teacher/applications/" + decidable.get(0) + "/" + decision, "{}"));
        reconciliation.verify();
    }

    private void answer(String student, String answer) {
        List<Integer> open = read(student, "/api/student/admissions?batchId=" + batchId,
                "$[?(@.unavailableReason == null)].id");
        ok(browser(student).post("/api/student/admissions/" + open.get(0) + "/" + answer, ""));
        reconciliation.verify();
    }

    /** Publishes the results of the round and checks what a student and a teacher can read. */
    private void publish(int roundNo, String... students) {
        int id = json(ok(browser("root-admin").post("/api/admin/rounds/" + roundId(roundNo) + "/publications", "")),
                "$.publication.id");
        for (String reader : List.of("S5", "T1")) {
            assertThat(this.<List<String>> read(reader, "/api/publications/" + id, "$.admissions[*].studentNo"))
                    .containsExactly(students);
        }
    }

    /** Excluding a student has no page before milestone M5. */
    private void excludeS5() {
        testData.exclude("S5");
        reconciliation.verify();
    }

    private int roundId(int roundNo) {
        return read("root-admin", "/api/admin/batches/" + batchId, "$.rounds[" + (roundNo - 1) + "].id");
    }

    /** The statuses of the applications in the latest round. */
    private List<String> statusesOf(String student) {
        return read(student, "/api/student/applications?batchId=" + batchId, "$.applications[*].status");
    }

    private <T> T read(String username, String path, String jsonPath) {
        return json(ok(browser(username).get(path)), jsonPath);
    }

    private static String codeOf(HttpResponse<String> response) {
        return json(response, "$.code");
    }

    private static HttpResponse<String> ok(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isBetween(200, 299);
        return response;
    }

    private BrowserClient browser(String username) {
        return browsers.get(username);
    }

    private void login(String username, String password) {
        BrowserClient browser = new BrowserClient(port);
        ok(browser.login(username, password));
        browsers.put(username, browser);
    }
}
