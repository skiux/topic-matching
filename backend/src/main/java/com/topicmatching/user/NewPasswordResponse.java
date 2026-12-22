package com.topicmatching.user;

/** An account with its new password in plain text. This is the only time the password is shown. */
record NewPasswordResponse(UserResponse user, String password) {

    /** Leaves out the password: Spring MVC logs response objects at debug level. */
    @Override
    public String toString() {
        return "NewPasswordResponse[user=" + user + "]";
    }
}
