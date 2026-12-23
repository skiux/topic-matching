package com.topicmatching.person;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.topicmatching.support.DatabaseCleaner;

@SpringBootTest
@AutoConfigureMockMvc
class AdminMajorApiTests {

    private static final String MAJORS = "/api/admin/majors";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @BeforeEach
    void emptyDatabase() {
        databaseCleaner.clean();
    }

    @Test
    @DisplayName("新增专业：201；查询按建立的顺序列出")
    void addsMajors() {
        assertThat(add(" 软件工程 ")).hasStatus(HttpStatus.CREATED)
                .bodyJson().extractingPath("$.name").isEqualTo("软件工程");
        assertThat(add("AI")).hasStatus(HttpStatus.CREATED);

        assertThat(mvc.get().uri(MAJORS).with(user("admin").roles("ADMIN"))).hasStatusOk()
                .bodyJson().extractingPath("$[*].name").asArray().containsExactly("软件工程", "AI");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ai", " "})
    @DisplayName("专业重名（不区分大小写）或为空：400 VALIDATION_FAILED，errors 指出字段")
    void validatesTheName(String name) {
        add("AI");

        MvcTestResult result = add(name);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code")
                .isEqualTo("VALIDATION_FAILED");
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray().containsExactly("name");
    }

    private MvcTestResult add(String name) {
        return mvc.post().uri(MAJORS).with(user("admin").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"" + name + "\"}").exchange();
    }
}
