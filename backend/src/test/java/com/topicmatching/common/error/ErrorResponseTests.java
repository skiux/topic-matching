package com.topicmatching.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jayway.jsonpath.JsonPath;
import com.topicmatching.common.web.TraceIdFilter;

import jakarta.servlet.RequestDispatcher;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;

/** The error body of section 9.2 of the requirements specification, for errors raised by a test controller. */
@WebMvcTest(ApiErrorController.class)
@Import({ErrorResponseTests.ProbeController.class, ProblemDetailWriter.class})
@WithMockUser
@ExtendWith(OutputCaptureExtension.class)
class ErrorResponseTests {

    @Autowired
    private MockMvcTester mvc;

    @Test
    @DisplayName("请求体字段校验失败：400 VALIDATION_FAILED，errors 列出字段和中文原因")
    void invalidBodyField() {
        MvcTestResult result = post("""
                {"name": " ", "rounds": [{"startAt": "2026-12-20T01:00:00Z", "title": ""}]}
                """);

        assertProblem(result, ErrorCode.VALIDATION_FAILED);
        assertThat(errorsOf(result)).containsExactlyInAnyOrder(
                Map.of("field", "name", "reason", "不能为空"),
                Map.of("field", "rounds[0].title", "reason", "不能为空"));
    }

    @Test
    @DisplayName("请求体字段类型错误：errors 指出字段，不暴露 Java 类型")
    void wrongTypeInBody() {
        MvcTestResult result = post("""
                {"name": "A", "rounds": [{"startAt": "tomorrow", "title": "B"}]}
                """);

        assertProblem(result, ErrorCode.VALIDATION_FAILED);
        assertThat(errorsOf(result)).containsExactly(Map.of("field", "rounds[0].startAt", "reason", "格式不正确"));
        assertThat(bodyOf(result)).doesNotContain("java.", "Instant");
    }

    @Test
    @DisplayName("请求体不是合法的 JSON：400，errors 为空数组")
    void malformedBody() {
        MvcTestResult result = post("{");

        assertProblem(result, ErrorCode.VALIDATION_FAILED);
        assertThat(errorsOf(result)).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"/page, 缺少参数", "/page?size=abc, 格式不正确", "/page?size=101, 最大不能超过100",
            "/search?size=abc, 格式不正确", "/search?size=101, 最大不能超过100"})
    @DisplayName("查询参数缺失、类型错误或超出范围：errors 指出参数")
    void invalidQueryParameter(String uri, String reason) {
        MvcTestResult result = mvc.get().uri("/api/probe" + uri).exchange();

        assertProblem(result, ErrorCode.VALIDATION_FAILED);
        assertThat(errorsOf(result)).containsExactly(Map.of("field", "size", "reason", reason));
    }

    @Test
    @DisplayName("请求体或参数本身是列表：errors 指出是第几个元素")
    void invalidListElement() {
        MvcTestResult body = mvc.post().uri("/api/probe/rounds").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("[{\"title\": \"A\"}, {\"title\": \"\"}]").exchange();
        MvcTestResult parameter = mvc.get().uri("/api/probe/ids?ids=1,101").exchange();

        assertProblem(body, ErrorCode.VALIDATION_FAILED);
        assertThat(errorsOf(body)).containsExactly(Map.of("field", "[1].title", "reason", "不能为空"));
        assertProblem(parameter, ErrorCode.VALIDATION_FAILED);
        assertThat(errorsOf(parameter)).containsExactly(Map.of("field", "ids[1]", "reason", "最大不能超过100"));
    }

    @Test
    @DisplayName("业务规则拒绝：使用异常携带的错误码和说明")
    void businessException() {
        MvcTestResult result = mvc.get().uri("/api/probe/business").exchange();

        assertProblem(result, ErrorCode.NOT_FOUND);
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("题目不存在");
        assertThat(errorsOf(result)).isEmpty();
    }

    @Test
    @DisplayName("Accept 头无法解析：错误体仍然完整")
    void unreadableAcceptHeader() {
        assertProblem(mvc.get().uri("/api/probe/business").header(HttpHeaders.ACCEPT, "garbage").exchange(),
                ErrorCode.NOT_FOUND);
    }

    @Test
    @DisplayName("路径不存在：404 NOT_FOUND")
    void unknownPath() {
        assertProblem(mvc.get().uri("/api/no-such-path").exchange(), ErrorCode.NOT_FOUND);
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"DELETE,application/json", "POST,text/plain"})
    @DisplayName("请求方法或媒体类型不受支持：归为 400 VALIDATION_FAILED")
    void unsupportedMethodOrMediaType(String method, String contentType) {
        MvcTestResult result = mvc.method(HttpMethod.valueOf(method)).uri("/api/probe/batches").with(csrf())
                .contentType(contentType).content("{}").exchange();

        assertProblem(result, ErrorCode.VALIDATION_FAILED);
    }

    @Test
    @DisplayName("未预期的异常：500 INTERNAL_ERROR，响应不含内部细节，日志有堆栈和相同的 traceId")
    void unexpectedException(CapturedOutput output) {
        MvcTestResult result = mvc.get().uri("/api/probe/failure?keyword=private").exchange();

        assertProblem(result, ErrorCode.INTERNAL_ERROR);
        assertThat(bodyOf(result)).doesNotContain("secret detail", "IllegalStateException");
        assertThat(output).contains("[" + traceIdOf(result) + "] ", "secret detail", "IllegalStateException");
        assertThat(output).doesNotContain("keyword=private");
    }

    @Test
    @DisplayName("被拒绝的请求：日志有错误码和相同的 traceId，没有堆栈")
    void rejectionIsLogged(CapturedOutput output) {
        MvcTestResult result = mvc.get().uri("/api/probe/business").exchange();

        assertThat(output).containsPattern("\\[" + traceIdOf(result) + "] .*GET /api/probe/business rejected: NOT_FOUND");
        assertThat(output).doesNotContain("BusinessException");
    }

    @Test
    @DisplayName("Spring MVC 之外的错误：由 /error 返回同样的错误体")
    void errorDispatch(CapturedOutput output) {
        MvcTestResult result = mvc.get().uri("/error")
                .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 500)
                .requestAttr(RequestDispatcher.ERROR_METHOD, "PUT")
                .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/api/batches")
                .requestAttr(RequestDispatcher.ERROR_EXCEPTION, new IllegalStateException("filter failed"))
                .exchange();

        assertProblem(result, ErrorCode.INTERNAL_ERROR);
        assertThat(bodyOf(result)).doesNotContain("filter failed");
        assertThat(output).contains("[" + traceIdOf(result) + "] ", "PUT /api/batches failed", "filter failed");
    }

    @Test
    @DisplayName("直接请求 /error：404 NOT_FOUND")
    void errorPathRequestedDirectly() {
        assertProblem(mvc.get().uri("/error").exchange(), ErrorCode.NOT_FOUND);
    }

    @Test
    @DisplayName("每个请求的 traceId 不同，成功的响应也带 X-Trace-Id")
    void everyRequestHasItsOwnTraceId() {
        MvcTestResult first = mvc.get().uri("/api/probe/page?size=1").exchange();
        MvcTestResult second = mvc.get().uri("/api/probe/page?size=1").exchange();

        assertThat(first).hasStatusOk();
        assertThat(traceIdOf(first)).matches("[0-9a-f]{32}").isNotEqualTo(traceIdOf(second));
    }

    private MvcTestResult post(String body) {
        return mvc.post().uri("/api/probe/batches").with(csrf())
                .header(HttpHeaders.ACCEPT_LANGUAGE, "en-US")
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private static void assertProblem(MvcTestResult result, ErrorCode code) {
        assertThat(result).hasStatus(code.status()).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(code.status().value());
        assertThat(result).bodyJson().extractingPath("$.title").isEqualTo(code.title());
        assertThat(result).bodyJson().extractingPath("$.detail").asString().isNotBlank();
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code.name());
        assertThat(result).bodyJson().extractingPath("$.traceId").isEqualTo(traceIdOf(result));
        assertThat(result).bodyJson().extractingPath("$.errors").asArray();
    }

    private static List<Object> errorsOf(MvcTestResult result) {
        return JsonPath.read(bodyOf(result), "$.errors");
    }

    private static String bodyOf(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private static String traceIdOf(MvcTestResult result) {
        return result.getResponse().getHeader(TraceIdFilter.RESPONSE_HEADER);
    }

    @RestController
    @RequestMapping("/api/probe")
    static class ProbeController {

        record Round(Instant startAt, @NotBlank String title) {
        }

        record Batch(@NotBlank String name, List<@Valid Round> rounds) {
        }

        @PostMapping(path = "/batches", consumes = MediaType.APPLICATION_JSON_VALUE)
        void create(@Valid @RequestBody Batch batch) {
        }

        record Search(@Max(100) Integer size) {
        }

        @PostMapping("/rounds")
        void createRounds(@RequestBody List<@Valid Round> rounds) {
        }

        @GetMapping("/page")
        void page(@RequestParam @Max(100) int size) {
        }

        @GetMapping("/search")
        void search(@Valid Search search) {
        }

        @GetMapping("/ids")
        void ids(@RequestParam List<@Max(100) Long> ids) {
        }

        @GetMapping("/business")
        void business() {
            throw new BusinessException(ErrorCode.NOT_FOUND, "题目不存在");
        }

        @GetMapping("/failure")
        void failure() {
            throw new IllegalStateException("secret detail");
        }
    }
}
