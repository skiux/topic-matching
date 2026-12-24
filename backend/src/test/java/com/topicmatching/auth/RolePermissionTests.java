package com.topicmatching.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ProblemDetailWriter;
import com.topicmatching.person.PersonService;
import com.topicmatching.user.Role;
import com.topicmatching.user.UserService;

/**
 * The three role areas (section 2.3 of the requirements specification). The endpoints here only
 * exist in this test; add each real endpoint of an area to it when the area gets its first ones.
 */
@WebMvcTest(RolePermissionTests.AreaController.class)
@Import({RolePermissionTests.AreaController.class, SecurityConfig.class, SecurityResponses.class,
        ProblemDetailWriter.class})
class RolePermissionTests {

    @Autowired
    private MockMvcTester mvc;

    /** This and the next one are needed by the login only. */
    @MockitoBean
    private UserService userService;

    @MockitoBean
    private PersonService personService;

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("rolesAndAreas")
    @DisplayName("AC-22 每个角色只能访问本角色的区域，其余 403 ACCESS_DENIED")
    void eachRoleReachesOnlyItsOwnArea(Role role, Role area) {
        MvcTestResult result = mvc.get().uri(pathOf(area)).with(user("someone").roles(role.name())).exchange();

        if (role == area) {
            assertThat(result).hasStatusOk();
        } else {
            assertRejected(result, ErrorCode.ACCESS_DENIED);
        }
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    @DisplayName("AC-44 未登录访问任何区域：401 UNAUTHENTICATED")
    void anonymousReachesNoArea(Role area) {
        assertRejected(mvc.get().uri(pathOf(area)).with(anonymous()).exchange(), ErrorCode.UNAUTHENTICATED);
    }

    static Stream<Arguments> rolesAndAreas() {
        return Arrays.stream(Role.values())
                .flatMap(role -> Arrays.stream(Role.values()).map(area -> Arguments.of(role, area)));
    }

    private static String pathOf(Role area) {
        return "/api/" + area.name().toLowerCase(Locale.ROOT) + "/probe";
    }

    private static void assertRejected(MvcTestResult result, ErrorCode code) {
        assertThat(result).hasStatus(code.status());
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code.name());
    }

    @RestController
    static class AreaController {

        @GetMapping({"/api/admin/probe", "/api/teacher/probe", "/api/student/probe"})
        void probe() {
        }
    }
}
