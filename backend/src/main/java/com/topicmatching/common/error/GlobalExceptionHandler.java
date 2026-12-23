package com.topicmatching.common.error;

import java.util.List;
import java.util.stream.Stream;

import org.apache.tomcat.util.http.InvalidParameterException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.validation.Errors;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;

/**
 * Turns every exception raised while handling a request into the error body of section 9.2 of the
 * requirements specification.
 *
 * <p>Log lines contain the method, the path, the error code and the trace id, never request bodies,
 * query strings, passwords or session ids (decision 0019, item 8).
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final String WRONG_FORMAT = "格式不正确";

    @ExceptionHandler
    ResponseEntity<Object> handleBusinessException(BusinessException ex, WebRequest request) {
        return respond(ex, ex.getCode(), ex.getMessage(), ex.getErrors(), new HttpHeaders(), request);
    }

    /** Leaves security exceptions to the Spring Security filter chain, which knows whether the user is logged in. */
    @ExceptionHandler({AuthenticationException.class, AccessDeniedException.class})
    void rethrowSecurityException(RuntimeException ex) {
        throw ex;
    }

    /**
     * A parameter that cannot be decoded or has a control character in its name, noticed when parameters are read,
     * or a damaged multipart body.
     */
    @ExceptionHandler({InvalidParameterException.class, RequestRejectedException.class, MultipartException.class})
    ResponseEntity<Object> handleUnreadableParameter(RuntimeException ex, WebRequest request) {
        return respond(ex, ErrorCode.VALIDATION_FAILED, new HttpHeaders(), request);
    }

    @ExceptionHandler
    ResponseEntity<Object> handleUnexpectedException(Exception ex, WebRequest request) {
        return respond(ex, ErrorCode.INTERNAL_ERROR, new HttpHeaders(), request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return respondInvalid(ex, bindingErrors(ex.getBindingResult()).toList(), headers, request);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (status.is5xxServerError()) {
            // The return value of a controller method is invalid: a server error, not a bad request
            return respond(ex, ErrorCode.INTERNAL_ERROR, headers, request);
        }
        List<ErrorItem> errors = ex.getParameterValidationResults().stream()
                .flatMap(GlobalExceptionHandler::parameterErrors)
                .toList();
        return respondInvalid(ex, errors, headers, request);
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(MissingServletRequestParameterException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return respondInvalid(ex, List.of(new ErrorItem(ex.getParameterName(), "缺少参数")), headers, request);
    }

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException ex, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        return respondInvalid(ex, List.of(new ErrorItem(ex.getPropertyName(), WRONG_FORMAT)), headers, request);
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(MaxUploadSizeExceededException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return respond(ex, ErrorCode.VALIDATION_FAILED, "上传的文件过大", List.of(), headers, request);
    }

    /** The parser's own message names Java types, so only the position of the wrong value is reported. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (ex.getCause() instanceof JacksonException cause && !cause.getPath().isEmpty()) {
            return respondInvalid(ex, List.of(new ErrorItem(fieldPath(cause), WRONG_FORMAT)), headers, request);
        }
        return respond(ex, ErrorCode.VALIDATION_FAILED, "请求体缺失或格式不正确", List.of(), headers, request);
    }

    /** All other exceptions that Spring MVC itself maps to a status end up here. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        return respond(ex, ErrorCode.fromStatus(status.value()), headers, request);
    }

    private ResponseEntity<Object> respondInvalid(Exception ex, List<ErrorItem> errors, HttpHeaders headers,
            WebRequest request) {
        return respond(ex, ErrorCode.VALIDATION_FAILED, "部分字段没有通过校验", errors, headers, request);
    }

    private ResponseEntity<Object> respond(Exception ex, ErrorCode code, HttpHeaders headers, WebRequest request) {
        return respond(ex, code, code.title(), List.of(), headers, request);
    }

    private ResponseEntity<Object> respond(Exception ex, ErrorCode code, String detail, List<ErrorItem> errors,
            HttpHeaders headers, WebRequest request) {
        HttpServletRequest servletRequest = ((ServletWebRequest) request).getRequest();
        if (code.status().is5xxServerError()) {
            log.error("{} {} failed", servletRequest.getMethod(), servletRequest.getRequestURI(), ex);
        } else {
            log.info("{} {} rejected: {}", servletRequest.getMethod(), servletRequest.getRequestURI(), code);
        }
        // Without a content type Spring MVC drops the body if it cannot parse the client's Accept header
        HttpHeaders problemHeaders = HttpHeaders.copyOf(headers);
        problemHeaders.setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        return super.handleExceptionInternal(ex, ProblemDetails.of(code, detail, errors), problemHeaders,
                code.status(), request);
    }

    /** For an element of a list the field contains its position, for example {@code [1].title} or {@code ids[1]}. */
    private static Stream<ErrorItem> parameterErrors(ParameterValidationResult result) {
        String position = result.getContainerIndex() == null ? "" : "[" + result.getContainerIndex() + "]";
        if (result instanceof ParameterErrors errors) {
            return bindingErrors(errors).map(item -> position.isEmpty() ? item : new ErrorItem(
                    item.field() == null ? position : position + "." + item.field(), item.reason()));
        }
        String name = result.getMethodParameter().getParameterName();
        return result.getResolvableErrors().stream()
                .map(MessageSourceResolvable::getDefaultMessage)
                .map(message -> new ErrorItem(name + position, message));
    }

    /** An error about the object as a whole has no field. */
    private static Stream<ErrorItem> bindingErrors(Errors errors) {
        return errors.getAllErrors().stream().map(error -> {
            if (error instanceof FieldError fieldError) {
                // The default message of a failed conversion names Java types
                String reason = fieldError.isBindingFailure() ? WRONG_FORMAT : fieldError.getDefaultMessage();
                return new ErrorItem(fieldError.getField(), reason);
            }
            return new ErrorItem(null, error.getDefaultMessage());
        });
    }

    /** The path in the notation Spring uses for nested fields, for example {@code rounds[0].startAt}. */
    private static String fieldPath(JacksonException ex) {
        StringBuilder path = new StringBuilder();
        for (JacksonException.Reference reference : ex.getPath()) {
            if (reference.getPropertyName() == null) {
                path.append('[').append(reference.getIndex()).append(']');
            } else {
                path.append(path.isEmpty() ? "" : ".").append(reference.getPropertyName());
            }
        }
        return path.toString();
    }
}
