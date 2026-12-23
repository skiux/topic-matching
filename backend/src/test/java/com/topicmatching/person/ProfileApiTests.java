package com.topicmatching.person;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;
import com.topicmatching.user.Role;
import com.topicmatching.user.UserService;

@SpringBootTest
@AutoConfigureMockMvc
class ProfileApiTests {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Autowired
    private UserService userService;

    @Autowired
    private TestData testData;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @BeforeEach
    void createPeople() {
        databaseCleaner.clean();
        long majorId = testData.major("计算机");
        testData.student("S001", majorId);
        testData.student("S002", majorId);
        testData.teacher("T001");
        testData.teacher("T002");
    }

    @Test
    @DisplayName("§4.4 教师维护本人的职称、研究方向和联系方式，可以清空；不影响他人")
    void teachersMaintainTheirProfile() {
        assertThat(get("T001", "teacher")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"teacherNo": "T001", "name": "教师 T001", "title": null, "researchArea": null, "contact": null}
                """);

        assertThat(put("T001", "teacher",
                "{\"title\": \"教授\", \"researchArea\": \"数据挖掘\", \"contact\": \"A101\"}")).hasStatusOk();

        assertThat(get("T001", "teacher")).bodyJson().isLenientlyEqualTo(
                "{\"title\": \"教授\", \"researchArea\": \"数据挖掘\", \"contact\": \"A101\"}");
        assertThat(get("T002", "teacher")).bodyJson().extractingPath("$.title").isNull();
        assertThat(put("T001", "teacher", "{\"title\": \"教授\"}")).hasStatusOk().bodyJson()
                .extractingPath("$.contact").isNull();
    }

    @Test
    @DisplayName("§4.4 学生维护本人的简介和技能，学号、姓名、专业和班级只读；不影响他人")
    void studentsMaintainTheirProfile() {
        assertThat(put("S001", "student", "{\"profile\": \"熟悉 Java\\n会 SQL\", \"name\": \"改名\"}")).hasStatusOk()
                .bodyJson().isStrictlyEqualTo("""
                {"studentNo": "S001", "name": "学生 S001", "majorName": "计算机", "className": "一班",
                 "profile": "熟悉 Java\\n会 SQL"}
                """);
        assertThat(get("S002", "student")).hasStatusOk().bodyJson().extractingPath("$.profile").isNull();
    }

    @Test
    @DisplayName("内容超长：400 VALIDATION_FAILED，指出字段；不能访问另一角色的资料：403")
    void rejectsLongTextsAndOtherRoles() {
        MvcTestResult result = put("T001", "teacher", "{\"title\": \"%s\", \"contact\": \"%s\"}".formatted(
                "长".repeat(51), "长".repeat(201)));
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[*].field").asArray()
                .containsExactlyInAnyOrder("title", "contact");
        assertThat(put("S001", "student", "{\"profile\": \"" + "长".repeat(2001) + "\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(get("S001", "teacher")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get("T001", "student")).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("没有对应学生或教师的账号（开发环境）：查询和修改都返回 403 ACCESS_DENIED")
    void needsAPerson() {
        userService.save("student", "password", Role.STUDENT);
        userService.save("teacher", "password", Role.TEACHER);

        for (String role : new String[] {"student", "teacher"}) {
            assertThat(get(role, role)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(put(role, role, "{}")).hasStatus(HttpStatus.FORBIDDEN);
        }
    }

    private MvcTestResult get(String username, String area) {
        return mvc.get().uri("/api/" + area + "/profile").with(user(accounts.loadUserByUsername(username))).exchange();
    }

    private MvcTestResult put(String username, String area, String request) {
        return mvc.put().uri("/api/" + area + "/profile").with(user(accounts.loadUserByUsername(username)))
                .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(request).exchange();
    }
}
