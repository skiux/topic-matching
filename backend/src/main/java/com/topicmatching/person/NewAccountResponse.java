package com.topicmatching.person;

/** The account of a new person with its password in plain text. This is the only time the password is shown. */
record NewAccountResponse(String username, String name, String password) {

    /** Leaves out the password: Spring MVC logs response objects at debug level. */
    @Override
    public String toString() {
        return "NewAccountResponse[username=" + username + "]";
    }
}
