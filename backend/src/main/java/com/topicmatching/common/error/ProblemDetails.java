package com.topicmatching.common.error;

import java.util.List;

import org.slf4j.MDC;
import org.springframework.http.ProblemDetail;

import com.topicmatching.common.web.TraceIdFilter;

/**
 * Builds the error body described in section 9.2 of the requirements specification:
 * RFC 9457 fields plus {@code code}, {@code traceId} and {@code errors}.
 */
public final class ProblemDetails {

    private ProblemDetails() {
    }

    public static ProblemDetail of(ErrorCode code, String detail) {
        return of(code, detail, List.of());
    }

    public static ProblemDetail of(ErrorCode code, String detail, List<ErrorItem> errors) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setTitle(code.title());
        problem.setProperty("code", code.name());
        problem.setProperty("traceId", MDC.get(TraceIdFilter.MDC_KEY));
        problem.setProperty("errors", errors);
        return problem;
    }
}
