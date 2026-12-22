package com.topicmatching.user;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Creates the first administrator from the configuration when there is none yet (ADR 0002, item 6). */
@Slf4j
@Component
@EnableConfigurationProperties(InitialAdminProperties.class)
@RequiredArgsConstructor
class InitialAdminCreator implements ApplicationRunner {

    private final UserService userService;
    private final InitialAdminProperties properties;

    @Override
    public void run(ApplicationArguments args) {
        if (userService.countByRole(Role.ADMIN) > 0) {
            return;
        }
        if (!properties.isComplete()) {
            log.warn("There is no administrator account. Set INITIAL_ADMIN_USERNAME and INITIAL_ADMIN_PASSWORD"
                    + " and restart to create one.");
            return;
        }
        // The login trims the user name as well, so a blank in the environment would lock the administrator out
        userService.save(properties.username().trim(), properties.password(), Role.ADMIN);
        log.info("Created the initial administrator account");
    }
}
