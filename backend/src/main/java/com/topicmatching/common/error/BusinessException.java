package com.topicmatching.common.error;

import java.util.List;

/**
 * A request rejected by a business rule. It is unchecked so that throwing it rolls back the
 * surrounding transaction (ADR 0004).
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode code;
    private final transient List<ErrorItem> errors;

    public BusinessException(ErrorCode code) {
        this(code, code.title());
    }

    /**
     * @param detail explanation returned to the client; must not contain internal details
     */
    public BusinessException(ErrorCode code, String detail) {
        this(code, detail, List.of());
    }

    /**
     * @param errors the entries of the {@code errors} list, for example the fields that were rejected
     */
    public BusinessException(ErrorCode code, String detail, List<ErrorItem> errors) {
        super(detail);
        this.code = code;
        this.errors = errors;
    }

    public ErrorCode getCode() {
        return code;
    }

    public List<ErrorItem> getErrors() {
        return errors;
    }
}
