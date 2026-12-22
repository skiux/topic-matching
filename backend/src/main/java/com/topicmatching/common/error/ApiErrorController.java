package com.topicmatching.common.error;

import java.io.IOException;
import java.util.Objects;

import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Error body for errors raised outside Spring MVC, for example in a servlet filter. The container
 * forwards them to this path; without this controller Spring Boot would answer in its own format.
 */
@Slf4j
@Controller
@RequiredArgsConstructor
class ApiErrorController implements ErrorController {

    private final ProblemDetailWriter problemDetailWriter;

    @RequestMapping("${spring.web.error.path:/error}")
    void handleError(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // Without a status attribute the client has requested this path directly
        int status = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE) instanceof Integer value
                ? value
                : HttpStatus.NOT_FOUND.value();
        ErrorCode code = ErrorCode.fromStatus(status);
        log(request, code);
        problemDetailWriter.write(response, ProblemDetails.of(code, code.title()));
    }

    private static void log(HttpServletRequest request, ErrorCode code) {
        // The container forwards every failed request as a GET request
        Object method = Objects.requireNonNullElse(
                request.getAttribute(RequestDispatcher.ERROR_METHOD), request.getMethod());
        // A path parameter can contain the session id
        String path = Objects.requireNonNullElse(
                request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI), request.getRequestURI())
                .toString().replaceAll(";[^/]*", "");
        if (code.status().is5xxServerError()) {
            log.error("{} {} failed", method, path, request.getAttribute(RequestDispatcher.ERROR_EXCEPTION));
        } else {
            // Without the exception: the message about an undecodable parameter quotes its value, even a password
            log.info("{} {} rejected: {}", method, path, code);
        }
    }
}
