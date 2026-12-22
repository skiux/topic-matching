package com.topicmatching.common.error;

/**
 * A request rejected by a business rule. It is unchecked so that throwing it rolls back the
 * surrounding transaction (ADR 0004).
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode code;

    public BusinessException(ErrorCode code) {
        this(code, code.title());
    }

    /**
     * @param detail explanation returned to the client; must not contain internal details
     */
    public BusinessException(ErrorCode code, String detail) {
        super(detail);
        this.code = code;
    }

    public ErrorCode getCode() {
        return code;
    }
}
