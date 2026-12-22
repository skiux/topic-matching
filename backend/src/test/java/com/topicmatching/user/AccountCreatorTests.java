package com.topicmatching.user;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.topicmatching.support.DatabaseCleaner;

@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class AccountCreatorTests {

    @Autowired
    private UserService userService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void emptyDatabase() {
        databaseCleaner.clean();
    }

    @Test
    @DisplayName("没有管理员时，用配置的用户名和密码创建一个，用户名去掉首尾空格")
    void createsTheInitialAdministrator(CapturedOutput output) {
        userService.save("20260001", "password", Role.STUDENT);

        runInitialAdminCreator(" root-admin ", "first-password");

        SysUser admin = userService.getByUsername("root-admin").orElseThrow();
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(passwordEncoder.matches("first-password", admin.getPasswordHash())).isTrue();
        assertThat(output).doesNotContain("first-password");
    }

    @Test
    @DisplayName("已有管理员时不再创建")
    void keepsAnExistingAdministrator() {
        userService.save("existing-admin", "password", Role.ADMIN);

        runInitialAdminCreator("root-admin", "first-password");

        assertThat(userService.countByRole(Role.ADMIN)).isEqualTo(1);
        assertThat(userService.getByUsername("root-admin")).isEmpty();
    }

    @ParameterizedTest(name = "username={0}, password={1}")
    @CsvSource(nullValues = "-", value = {"-,-", "root-admin,''", "' ',first-password"})
    @DisplayName("没有管理员也没有完整的配置：不创建账号，记录警告")
    void warnsWithoutCompleteConfiguration(String username, String password, CapturedOutput output) {
        runInitialAdminCreator(username, password);

        assertThat(userService.countByRole(Role.ADMIN)).isZero();
        assertThat(output).contains("There is no administrator account");
    }

    @Test
    @DisplayName("开发账号：三个角色各一个，重复启动不重复创建")
    void createsDevelopmentAccountsOnce() {
        DevAccountsCreator creator = new DevAccountsCreator(userService, "dev-password");

        creator.run(null);
        creator.run(null);

        assertThat(jdbcTemplate.queryForList("SELECT CONCAT(username, ' ', role) FROM sys_user", String.class))
                .containsExactlyInAnyOrder("admin ADMIN", "teacher TEACHER", "student STUDENT");
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"dev,true", "test,false", "prod,false"})
    @DisplayName("只有 dev profile 创建开发账号")
    void developmentAccountsExistInTheDevProfileOnly(String profile, boolean expected) {
        new ApplicationContextRunner()
                .withInitializer(context -> context.getEnvironment().setActiveProfiles(profile))
                .withPropertyValues("app.dev-accounts.password=dev-password")
                .withBean(UserService.class, () -> Mockito.mock(UserService.class))
                .withUserConfiguration(DevAccountsCreator.class)
                .run(context -> assertThat(context.containsBean("devAccountsCreator")).isEqualTo(expected));
    }

    private void runInitialAdminCreator(String username, String password) {
        new InitialAdminCreator(userService, new InitialAdminProperties(username, password)).run(null);
    }
}
