package com.topicmatching.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.support.ConcurrentTest;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.Race;

@SpringBootTest
class UserServiceTests {

    @Autowired
    private UserService userService;

    @Autowired
    private SysUserMapper userMapper;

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
    @DisplayName("新账号默认启用，密码以带 {bcrypt} 前缀的哈希保存")
    void savesAnEnabledAccountWithAHashedPassword() {
        SysUser saved = userService.save("20260001", "initial-password", Role.STUDENT);

        SysUser loaded = userService.getByUsername("20260001").orElseThrow();
        assertThat(loaded).usingRecursiveComparison().isEqualTo(saved);
        assertThat(loaded.isEnabled()).isTrue();
        assertThat(loaded.getPasswordHash()).startsWith("{bcrypt}");
        assertThat(passwordEncoder.matches("initial-password", loaded.getPasswordHash())).isTrue();
    }

    @Test
    @DisplayName("时间取自注入的时钟，数据库中保存 UTC")
    void takesTimesFromTheClockAndStoresUtc() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-20T16:30:00.123Z"), ZoneOffset.UTC);

        new UserService(userMapper, passwordEncoder, Mockito.mock(OperationLogService.class), clock)
                .save("teacher-1", "password", Role.TEACHER);

        SysUser loaded = userService.getByUsername("teacher-1").orElseThrow();
        assertThat(loaded.getCreatedAt()).isEqualTo(clock.instant());
        assertThat(loaded.getUpdatedAt()).isEqualTo(clock.instant());
        assertThat(jdbcTemplate.queryForObject("SELECT CAST(created_at AS CHAR) FROM sys_user", String.class))
                .isEqualTo("2026-12-20 16:30:00.123");
    }

    @Test
    @DisplayName("用户名与已有账号重复，不区分大小写：VALIDATION_FAILED，指出字段")
    void usernamesAreUniqueIgnoringCase() {
        userService.save("T001", "password", Role.TEACHER);

        assertThat(userService.getByUsername("t001")).isPresent();
        assertThatThrownBy(() -> userService.save("t001", "password", Role.STUDENT))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                    assertThat(ex.getErrors()).extracting(ErrorItem::field).containsExactly("username");
                });
    }

    @ConcurrentTest
    @DisplayName("并发创建同名账号：只有一个成功")
    void concurrentCreationOfOneUsername() throws Exception {
        List<Race.Outcome<SysUser>> outcomes =
                Race.run(Collections.nCopies(8, () -> userService.save("T001", "password", Role.TEACHER)));

        assertThat(outcomes).filteredOn(Race.Outcome::succeeded).hasSize(1);
        assertThat(outcomes).filteredOn(outcome -> !outcome.succeeded()).hasSize(7)
                .allSatisfy(outcome -> assertThat(outcome.error()).isInstanceOf(BusinessException.class));
        assertThat(userService.countByRole(Role.TEACHER)).isEqualTo(1);
    }

    @ConcurrentTest
    @DisplayName("两名管理员同时停用对方：只有一个成功，总有一名管理员可用")
    void administratorsDisableEachOther() throws Exception {
        long first = userService.save("admin-1", "password", Role.ADMIN).getId();
        long second = userService.save("admin-2", "password", Role.ADMIN).getId();

        List<Race.Outcome<SysUser>> outcomes = Race.run(List.of(
                () -> userService.disable(second, first), () -> userService.disable(first, second)));

        assertThat(outcomes).filteredOn(Race.Outcome::succeeded).hasSize(1);
        assertThat(outcomes).filteredOn(outcome -> !outcome.succeeded()).singleElement()
                .satisfies(outcome -> assertThat(outcome.error()).isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.UNAUTHENTICATED)));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sys_user WHERE enabled", int.class)).isOne();
    }
}
