package com.topicmatching.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.user.Role;
import com.topicmatching.user.UserService;

@SpringBootTest
@AutoConfigureMockMvc
class LogoutTests {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserService userService;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @BeforeEach
    void createAccount() {
        databaseCleaner.clean();
        userService.save("T001", "right-password", Role.TEACHER);
    }

    @Test
    @DisplayName("退出使会话失效，但不清除会话中其他正在处理的请求所用的登录信息，否则它们会返回 500")
    void requestsInProgressKeepTheirUser() {
        MockHttpSession session = new MockHttpSession();
        assertThat(mvc.post().uri("/api/auth/login").session(session).with(csrf())
                .param("username", "T001").param("password", "right-password")).hasStatusOk();
        // All requests of a session share this object
        SecurityContext shared = (SecurityContext) session.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);

        assertThat(mvc.post().uri("/api/auth/logout").session(session).with(csrf())).hasStatus(204);

        assertThat(session.isInvalid()).isTrue();
        assertThat(shared.getAuthentication()).isNotNull();
    }
}
