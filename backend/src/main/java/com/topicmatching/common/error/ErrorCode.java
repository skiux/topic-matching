package com.topicmatching.common.error;

import org.springframework.http.HttpStatus;

/**
 * Error codes of the API. Codes, statuses and meanings are fixed by section 9.5 of the requirements
 * specification; each code has exactly one HTTP status.
 */
public enum ErrorCode {

    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "身份认证未通过"),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "没有权限执行此操作"),
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "请求参数不合法"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "资源不存在"),
    STAGE_CLOSED(HttpStatus.CONFLICT, "当前阶段不允许此操作"),
    INVALID_STATE_TRANSITION(HttpStatus.CONFLICT, "当前状态不允许此操作"),
    CAPACITY_BELOW_OCCUPIED(HttpStatus.CONFLICT, "名额低于已占用的数量"),
    QUOTA_SUM_EXCEEDED(HttpStatus.CONFLICT, "题目容量之和超过教师名额"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "服务器内部错误");

    private final HttpStatus status;
    private final String title;

    ErrorCode(HttpStatus status, String title) {
        this.status = status;
        this.title = title;
    }

    public HttpStatus status() {
        return status;
    }

    public String title() {
        return title;
    }

    /**
     * The code for an error that the framework reports only as an HTTP status. Client errors without
     * a code of their own, such as 405 and 415, are reported as invalid requests.
     */
    static ErrorCode fromStatus(int status) {
        return switch (status) {
            case 401 -> UNAUTHENTICATED;
            case 403 -> ACCESS_DENIED;
            case 404 -> NOT_FOUND;
            default -> status >= 400 && status < 500 ? VALIDATION_FAILED : INTERNAL_ERROR;
        };
    }
}
