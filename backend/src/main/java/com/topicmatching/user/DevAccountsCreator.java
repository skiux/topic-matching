package com.topicmatching.user;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/** Creates one account per role for local development, if missing. Active in the dev profile only. */
@Slf4j
@Component
@Profile("dev")
// Before InitialAdminCreator, which otherwise warns that there is no administrator
@Order(1)
class DevAccountsCreator implements ApplicationRunner {

    private static final Map<String, Role> ACCOUNTS =
            Map.of("admin", Role.ADMIN, "teacher", Role.TEACHER, "student", Role.STUDENT);

    private final UserService userService;
    private final String password;

    DevAccountsCreator(UserService userService, @Value("${app.dev-accounts.password}") String password) {
        this.userService = userService;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        ACCOUNTS.forEach((username, role) -> {
            if (userService.getByUsername(username).isEmpty()) {
                userService.save(username, password, role);
                log.info("Created the development account {}", username);
            }
        });
    }
}
