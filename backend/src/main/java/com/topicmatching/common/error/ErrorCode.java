package com.topicmatching.common.error;

import org.springframework.http.HttpStatus;

/**
 * Error codes of the API. Codes, statuses and meanings are fixed by section 9.5 of the requirements
 * specification; each code has exactly one HTTP status.
 */
public enum ErrorCode {

    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "身份认证未通过"),
    LOGIN_LOCKED(HttpStatus.TOO_MANY_REQUESTS, "登录失败次数过多"),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "操作过于频繁"),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "没有权限执行此操作"),
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "请求参数不合法"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "资源不存在"),
    IMPORT_INVALID(HttpStatus.BAD_REQUEST, "导入文件没有通过校验"),
    STAGE_CLOSED(HttpStatus.CONFLICT, "当前阶段不允许此操作"),
    NOT_CURRENT_PREFERENCE_STAGE(HttpStatus.CONFLICT, "现在不处理这一志愿序号的申请"),
    INVALID_STATE_TRANSITION(HttpStatus.CONFLICT, "当前状态不允许此操作"),
    DUPLICATE_APPLICATION(HttpStatus.CONFLICT, "已提交过该题目的志愿"),
    APPLICATION_LIMIT_REACHED(HttpStatus.CONFLICT, "该题目的选报人数已满"),
    PREFERENCE_LIMIT_REACHED(HttpStatus.CONFLICT, "本轮的志愿数已达上限"),
    REAPPLY_NOT_ALLOWED(HttpStatus.CONFLICT, "被退回或已拒绝录取的题目不能再报"),
    TOPIC_NOT_ELIGIBLE(HttpStatus.CONFLICT, "该题目不面向学生的专业"),
    TOPIC_QUOTA_EXHAUSTED(HttpStatus.CONFLICT, "该题目已录满"),
    MAJOR_QUOTA_EXHAUSTED(HttpStatus.CONFLICT, "学生的专业在该题目的配额已满"),
    TEACHER_QUOTA_EXHAUSTED(HttpStatus.CONFLICT, "教师名额已满"),
    STUDENT_ALREADY_ADMITTED(HttpStatus.CONFLICT, "学生在本批次已有录取"),
    STUDENT_EXCLUDED_FROM_BATCH(HttpStatus.CONFLICT, "学生已退出本批次"),
    CONFIRM_EXPIRED(HttpStatus.CONFLICT, "确认时间已过"),
    CAPACITY_BELOW_OCCUPIED(HttpStatus.CONFLICT, "名额低于已占用的数量"),
    QUOTA_SUM_EXCEEDED(HttpStatus.CONFLICT, "题目容量之和超过教师名额"),
    SUPPLY_INSUFFICIENT(HttpStatus.CONFLICT, "可录名额不足"),
    CONFIRMATION_REQUIRED(HttpStatus.CONFLICT, "需要确认并填写原因"),
    RECONCILIATION_FAILED(HttpStatus.CONFLICT, "数据核对不一致"),
    ALLOCATION_NOT_READY(HttpStatus.CONFLICT, "现在不能执行调剂"),
    ALLOCATION_FROZEN(HttpStatus.CONFLICT, "调剂已冻结，提交或作废方案后才能进行此操作"),
    ALLOCATION_ALREADY_EXECUTED(HttpStatus.CONFLICT, "调剂结果已经提交"),
    ALLOCATION_SNAPSHOT_MISMATCH(HttpStatus.CONFLICT, "数据与冻结时不一致"),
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
