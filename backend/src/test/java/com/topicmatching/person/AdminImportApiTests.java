package com.topicmatching.person;

import static com.topicmatching.support.BrowserClient.json;
import static com.topicmatching.support.TableFiles.content;
import static com.topicmatching.support.TableFiles.csv;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.support.BrowserClient;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;
import com.topicmatching.user.Role;
import com.topicmatching.user.UserService;

/** Over real HTTP, because the container refuses uploads that are too large or damaged. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class AdminImportApiTests {

    private static final String STUDENTS = "/api/admin/imports/students";
    private static final String TEACHERS = "/api/admin/imports/teachers";
    private static final String STUDENT_HEADER = "学号,姓名,专业,班级";

    @LocalServerPort
    private int port;

    @Autowired
    private UserService userService;

    @Autowired
    private TestData testData;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private BrowserClient admin;
    private long software;

    @BeforeEach
    void logInAsAdministrator() {
        databaseCleaner.clean();
        software = testData.major("软件工程");
        testData.major("Network");
        userService.save("admin", "admin-password", Role.ADMIN);
        jdbcTemplate.update("DELETE FROM operation_log");
        admin = loggedIn("admin", "admin-password");
    }

    @Test
    @DisplayName("AC-52 导入新学生：用户名为学号，初始密码各不相同，可以登录；账号的创建写入流水")
    void createsStudentsWithAccounts(CapturedOutput output) {
        HttpResponse<String> response = admin.upload(STUDENTS, "students.csv",
                csv(STUDENT_HEADER, "S001,张三,软件工程,一班", "S002,李四,network,二班"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(BrowserClient.<Map<String, Object>>json(response, "$"))
                .containsEntry("created", 2).containsEntry("updated", 0).containsEntry("unchanged", 0);
        assertThat(BrowserClient.<List<String>>json(response, "$.accounts[*].username"))
                .containsExactly("S001", "S002");
        assertThat(BrowserClient.<List<String>>json(response, "$.accounts[*].name")).containsExactly("张三", "李四");
        assertThat(students()).containsExactly("S001 S001 STUDENT 张三 软件工程 一班", "S002 S002 STUDENT 李四 Network 二班");

        List<String> passwords = json(response, "$.accounts[*].password");
        assertThat(new HashSet<>(passwords)).hasSize(2).doesNotContain("S001", "S002");
        loggedIn("S001", passwords.get(0));
        loggedIn("S002", passwords.get(1));
        List<Long> accounts = jdbcTemplate.queryForList("SELECT user_id FROM student ORDER BY student_no", Long.class);
        String created = " by admin -> {\"role\": \"STUDENT\", \"enabled\": true}";
        assertThat(testData.operationLogs()).containsExactly(
                "CREATE_ACCOUNT ACCOUNT " + accounts.get(0) + created,
                "CREATE_ACCOUNT ACCOUNT " + accounts.get(1) + created);

        assertThat(output.toString()).doesNotContain(passwords).doesNotContain("张三");
        // Spring MVC logs response objects at debug level
        assertThat(new ImportResponse(1, 0, 0, List.of(new NewAccountResponse("S001", "张三", "secret"))).toString())
                .doesNotContain("secret");
    }

    @ParameterizedTest
    @ValueSource(strings = {"students.xlsx", "students.csv"})
    @DisplayName("AC-50 ① 学号已存在：更新姓名和班级，不建立账号；内容相同的不算更新")
    void updatesStudents(String filename) {
        testData.student("S001", software);
        testData.student("S002", software);

        HttpResponse<String> response = admin.upload(STUDENTS, filename,
                content(filename, "班级,专业,姓名,学号", "二班,软件工程,张三,s001", "一班,软件工程,学生 S002,S002"));

        assertThat(response.body()).isEqualTo("{\"created\":0,\"updated\":1,\"unchanged\":1,\"accounts\":[]}");
        assertThat(students()).containsExactly(
                "S001 S001 STUDENT 张三 软件工程 二班", "S002 S002 STUDENT 学生 S002 软件工程 一班");
        assertThat(testData.operationLogs()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"teachers.xlsx", "teachers.csv"})
    @DisplayName("AC-50 ① 工号已存在：可选字段只按非空单元格更新，不清除教师填写的内容")
    void updatesTeachers(String filename) {
        testData.teacher("T001");
        jdbcTemplate.update("UPDATE teacher SET title = '讲师', research_area = '数据库', contact = '电话'");

        HttpResponse<String> response = admin.upload(TEACHERS, filename,
                content(filename, "工号,姓名,职称,研究方向", "T001,王五,教授,", "T002,赵六,,编译"));

        assertThat(BrowserClient.<Map<String, Object>>json(response, "$"))
                .containsEntry("created", 1).containsEntry("updated", 1);
        assertThat(teachers()).containsExactly(
                "T001 T001 TEACHER 王五 教授 数据库 电话", "T002 T002 TEACHER 赵六 - 编译 -");
        assertThat(testData.operationLogs()).singleElement().asString().startsWith("CREATE_ACCOUNT ACCOUNT ")
                .endsWith(" by admin -> {\"role\": \"TEACHER\", \"enabled\": true}");
        loggedIn("T002", json(response, "$.accounts[0].password"));

        // Without the optional columns
        assertThat(admin.upload(TEACHERS, filename, content(filename, "工号,姓名", "T001,王五")).body())
                .contains("\"unchanged\":1");
        assertThat(teachers()).contains("T001 T001 TEACHER 王五 教授 数据库 电话");
    }

    @Test
    @DisplayName("AC-46、AC-50 ②③ 重复学号、未知专业、用户名冲突、专业不同、缺少内容或超长：一次列出全部行号和原因，数据不变")
    void reportsAllErrorsOfTheRows() {
        testData.teacher("T001");
        testData.student("S001", software);
        List<Object> before = everything();

        HttpResponse<String> response = admin.upload(STUDENTS, "students.csv", csv(STUDENT_HEADER,
                "S100,新生,软件工程,一班", "s100,重复,软件工程,一班", "S101,新生,哲学,一班", "t001,新生,软件工程,一班",
                "ADMIN,新生,软件工程,一班", "S001,张三,Network,一班", "学号,,,", "S1 02,新生,软件工程,"
                        + "班".repeat(101)));

        assertRejected(response, ErrorCode.IMPORT_INVALID);
        assertThat(BrowserClient.<List<Map<String, Object>>>json(response, "$.errors")).extracting(
                error -> error.get("row") + " " + error.get("field") + " " + error.get("reason")).containsExactly(
                        "3 学号 与第 2 行重复",
                        "4 专业 系统中没有这个专业",
                        "5 学号 与管理员或另一角色的用户名相同",
                        "6 学号 与管理员或另一角色的用户名相同",
                        "7 专业 与系统中该学生的专业不同，请单独更正专业",
                        "8 学号 只能包含字母、数字、“-”和“_”，最多 50 个字符",
                        "8 姓名 不能为空", "8 专业 不能为空", "8 班级 不能为空",
                        "9 学号 只能包含字母、数字、“-”和“_”，最多 50 个字符", "9 班级 不能超过 100 个字");
        assertThat(everything()).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-50 ② 教师的工号重复、与学生或管理员的用户名相同，或内容超长：列出行号，数据不变")
    void reportsErrorsOfTeachers() {
        testData.student("S001", software);
        List<Object> before = everything();

        HttpResponse<String> response = admin.upload(TEACHERS, "teachers.csv", csv("工号,姓名,职称,研究方向",
                "S001,王五,,", "admin,王五,,", "T1,王五," + "长".repeat(51) + "," + "长".repeat(501), "t1,,,"));

        assertRejected(response, ErrorCode.IMPORT_INVALID);
        assertThat(BrowserClient.<List<Map<String, Object>>>json(response, "$.errors")).extracting(
                error -> error.get("row") + " " + error.get("field")).containsExactly(
                        "2 工号", "3 工号", "4 职称", "4 研究方向", "5 工号", "5 姓名");
        assertThat(everything()).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-50 ② 用户名只在全角、重音上与工号不同，数据库视为相同：列出行号，不返回 500")
    void comparesNumbersLikeTheDatabase() {
        testData.admin("２０２６");
        testData.admin("José");

        HttpResponse<String> response = admin.upload(TEACHERS, "teachers.csv",
                csv("工号,姓名", "2026,王五", "jose,赵六", "T1,钱七"));

        assertRejected(response, ErrorCode.IMPORT_INVALID);
        assertThat(BrowserClient.<List<Integer>>json(response, "$.errors[*].row")).containsExactly(2, 3);
    }

    @Test
    @DisplayName("专业名称只在全角、半角标点上不同时视为同一专业")
    void findsMajorsLikeTheDatabase() {
        testData.major("计算机（师范）");

        assertThat(admin.upload(STUDENTS, "students.csv", csv("学号,姓名,专业,班级", "S001,张三,计算机(师范),一班"))
                .statusCode()).isEqualTo(200);
    }

    @Test
    @DisplayName("文件中没有一个合法的工号：列出行号，不返回 500")
    void rejectsAFileWithoutAnyValidNumber() {
        assertRejected(admin.upload(TEACHERS, "teachers.csv", csv("工号,姓名", "王 五,王五", "9".repeat(100_000) + ",赵六")),
                ErrorCode.IMPORT_INVALID);
    }

    @Test
    @DisplayName("AC-46 文件级错误（缺少表头、不是 UTF-8 编码）：errors 中没有行号，数据不变")
    void reportsErrorsOfTheFileWithoutARow() {
        List<Object> before = everything();

        assertThat(errorOfTheFile(csv("学号,姓名,班级", "S001,张三,一班"))).isEqualTo("第 1 行缺少表头“专业”");
        assertThat(errorOfTheFile((STUDENT_HEADER + "\nS001,张三,软件工程,一班").getBytes(Charset.forName("GBK"))))
                .contains("不是 UTF-8");

        assertThat(everything()).isEqualTo(before);
    }

    private String errorOfTheFile(byte[] content) {
        HttpResponse<String> response = admin.upload(STUDENTS, "students.csv", content);
        assertRejected(response, ErrorCode.IMPORT_INVALID);
        assertThat(BrowserClient.<List<Map<String, Object>>>json(response, "$.errors")).singleElement()
                .satisfies(error -> assertThat(error).doesNotContainKey("row"));
        return json(response, "$.errors[0].reason");
    }

    @ParameterizedTest
    @ValueSource(ints = {(2 << 20) + 1, 9 << 20})
    @DisplayName("文件超过 2 MB：400 VALIDATION_FAILED，有完整的错误体")
    void refusesLargeFiles(int size) {
        HttpResponse<String> response = admin.upload(STUDENTS, "students.xlsx", new byte[size]);

        assertRejected(response, ErrorCode.VALIDATION_FAILED);
        assertThat(BrowserClient.<String>json(response, "$.detail")).isEqualTo("上传的文件过大");
    }

    @Test
    @DisplayName("没有文件、请求体残缺或不是上传：400 VALIDATION_FAILED")
    void refusesRequestsWithoutAFile() {
        assertRejected(admin.post(STUDENTS, "{}"), ErrorCode.VALIDATION_FAILED);
        assertRejected(admin.postMultipart(STUDENTS, BodyPublishers.ofString("--boundary--\r\n")),
                ErrorCode.VALIDATION_FAILED);
        assertRejected(admin.postMultipart(STUDENTS, BodyPublishers.ofString(
                "--boundary\r\nContent-Disposition: form-data; name=\"file\"")), ErrorCode.VALIDATION_FAILED);
    }

    @Test
    @DisplayName("AC-22 教师不能导入人员：403 ACCESS_DENIED")
    void onlyAdministratorsImportPeople() {
        userService.save("T001", "password", Role.TEACHER);

        assertRejected(loggedIn("T001", "password").upload(STUDENTS, "students.csv", csv(STUDENT_HEADER, "S001,a,a,a")),
                ErrorCode.ACCESS_DENIED);
    }

    private BrowserClient loggedIn(String username, String password) {
        BrowserClient browser = new BrowserClient(port);
        assertThat(browser.login(username, password).statusCode()).isEqualTo(200);
        // The login has replaced the CSRF token
        browser.get("/api/auth/me");
        return browser;
    }

    private List<String> students() {
        return jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' ', student_no, username, role, s.name, m.name, class_name)
                FROM student s JOIN sys_user u ON u.id = s.user_id JOIN major m ON m.id = s.major_id
                ORDER BY student_no
                """, String.class);
    }

    private List<String> teachers() {
        return jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' ', teacher_no, username, role, name, COALESCE(title, '-'),
                                 COALESCE(research_area, '-'), COALESCE(contact, '-'))
                FROM teacher t JOIN sys_user u ON u.id = t.user_id
                ORDER BY teacher_no
                """, String.class);
    }

    private List<Object> everything() {
        return List.of(jdbcTemplate.queryForList("SELECT * FROM sys_user").toString(), students(), teachers(),
                testData.businessRows());
    }

    private static void assertRejected(HttpResponse<String> response, ErrorCode code) {
        assertThat(response.statusCode()).isEqualTo(code.status().value());
        assertThat(BrowserClient.<String>json(response, "$.code")).isEqualTo(code.name());
        assertThat(BrowserClient.<String>json(response, "$.traceId")).isNotBlank();
    }
}
