package com.topicmatching.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.user.Role;
import com.topicmatching.user.SysUser;
import com.topicmatching.user.UserService;

@SpringBootTest
class DbUserDetailsServiceTests {

    @Autowired
    private DbUserDetailsService userDetailsService;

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
    @DisplayName("按用户名加载账号，角色对应一个 ROLE_ 权限")
    void loadsAnAccount() {
        SysUser saved = userService.save("T001", "password", Role.TEACHER);

        Authentication authentication = authenticate("t001", "password");

        CurrentUser user = (CurrentUser) authentication.getPrincipal();
        assertThat(user.getId()).isEqualTo(saved.getId());
        assertThat(user.getUsername()).isEqualTo("T001");
        assertThat(user.getRole()).isEqualTo(Role.TEACHER);
        assertThat(user.getAuthorities()).extracting(GrantedAuthority::getAuthority).containsExactly("ROLE_TEACHER");
    }

    @Test
    @DisplayName("停用的账号不能登录")
    void rejectsADisabledAccount() {
        userService.save("T001", "password", Role.TEACHER);
        jdbcTemplate.update("UPDATE sys_user SET enabled = 0 WHERE username = 'T001'");

        assertThatThrownBy(() -> authenticate("T001", "password")).isInstanceOf(DisabledException.class);
    }

    @Test
    @DisplayName("用户名不存在与密码错误得到同一种异常")
    void rejectsAnUnknownAccountLikeAWrongPassword() {
        userService.save("T001", "password", Role.TEACHER);

        assertThatThrownBy(() -> authenticate("T002", "password")).isInstanceOf(BadCredentialsException.class);
        assertThatThrownBy(() -> authenticate("T001", "wrong")).isInstanceOf(BadCredentialsException.class);
    }

    private Authentication authenticate(String username, String password) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return provider.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(username, password));
    }
}
