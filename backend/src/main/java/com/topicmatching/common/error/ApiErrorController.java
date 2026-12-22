package com.topicmatching.common.error;

import java.io.IOException;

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
        if (request.getAttribute(RequestDispatcher.ERROR_EXCEPTION) instanceof Throwable exception) {
            log.error("{} {} failed", request.getMethod(), request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI),
                    exception);
        }
        ErrorCode code = ErrorCode.fromStatus(status);
        problemDetailWriter.write(response, ProblemDetails.of(code, code.title()));
    }
}
