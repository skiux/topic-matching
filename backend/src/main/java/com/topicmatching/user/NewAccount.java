package com.topicmatching.user;

/** An account that is about to be created, with its generated password. */
public record NewAccount(String username, String password, String passwordHash) {

    /** Keeps the password out of the logs. */
    @Override
    public String toString() {
        return "NewAccount[username=" + username + "]";
    }
}
