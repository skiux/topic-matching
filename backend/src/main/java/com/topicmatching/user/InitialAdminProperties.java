package com.topicmatching.user;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/** Credentials of the administrator created on the first start; may be removed from the environment afterwards. */
@ConfigurationProperties("app.initial-admin")
record InitialAdminProperties(String username, String password) {

    boolean isComplete() {
        return StringUtils.hasText(username) && StringUtils.hasText(password);
    }
}
