package com.topicmatching.common.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;

import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.PathItem.HttpMethod;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.servers.Server;
import jakarta.validation.constraints.NotNull;

/**
 * Completes the API document that springdoc generates from the controllers: the error responses, which are the
 * same everywhere, and login and logout, which have no controller. {@code OpenApiDocumentTests} exports it.
 */
@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

    private static final List<HttpStatus> ERROR_STATUSES = Arrays.stream(ErrorCode.values())
            .map(ErrorCode::status).distinct().toList();

    /** The error body of section 9.2 of the requirements specification, see {@code ProblemDetails}. */
    private record ProblemResponse(int status, String title, String detail, ErrorCode code, String traceId,
            List<ErrorItem> errors) {
    }

    private record LoginRequest(@NotNull String username, @NotNull String password) {
    }

    @Bean
    OpenAPI openApi() {
        return new OpenAPI()
                .info(new Info().title("选题双选与调剂系统").version("1")
                        .description("除 GET 以外的请求须在 X-XSRF-TOKEN 请求头中带上 XSRF-TOKEN cookie 的值，否则返回 403。"))
                // Otherwise springdoc writes the address of the request into the document
                .addServersItem(new Server().url("/"));
    }

    @Bean
    OpenApiCustomizer completeDocument() {
        return document -> {
            addSchemas(document, LoginRequest.class);
            addSchemas(document, ProblemResponse.class);
            document.getComponents().getSchemas().forEach((name, schema) -> {
                // Jackson writes every property of a response, also those that are null
                if (name.endsWith("Response") || name.equals(ErrorItem.class.getSimpleName())) {
                    schema.setRequired(new ArrayList<>(schema.getProperties().keySet()));
                }
            });
            // Except this one, which only the errors of an imported file have
            document.getComponents().getSchemas().get("ErrorItem").getRequired().remove("row");
            ERROR_STATUSES.forEach(status -> document.getComponents()
                    .addResponses(String.valueOf(status.value()), errorResponse(status)));

            document.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
                // Method names repeat, and springdoc numbers equal ids in an order that a new controller can change
                operation.setOperationId(null);
                addErrors(operation, errorsOf(path, method, operation));
            }));
            document.path("/api/auth/login", new PathItem().post(login()));
            document.path("/api/auth/logout", new PathItem().post(logout()));
        };
    }

    private static List<Integer> errorsOf(String path, HttpMethod method, Operation operation) {
        boolean write = method != HttpMethod.GET;
        List<Integer> errors = new ArrayList<>(List.of(401, 500));
        if (operation.getParameters() != null || operation.getRequestBody() != null) {
            errors.add(400);
        }
        if (write || path.matches("/api/(admin|teacher|student|publications)(/.*)?")) {
            errors.add(403);
        }
        // Without an id in the path, but not there before the allocation is committed
        if (write || path.contains("{") || path.equals("/api/student/allocation-result")) {
            errors.add(404);
        }
        // The export and the preview depend on the stage
        if (write || path.endsWith("/results/export") || path.endsWith("/advance-preview")) {
            errors.add(409);
        }
        // Submitting, withdrawing and ordering applications (decision 0019, item 10)
        if (write && path.matches("/api/student/(applications.*|rounds/.*/application-order)")) {
            errors.add(429);
        }
        return errors;
    }

    /** Handled by the security filter chain, see {@code SecurityConfig}. */
    private static Operation login() {
        Operation login = new Operation().addTagsItem("auth-controller")
                .requestBody(new RequestBody().required(true)
                        .content(content(MediaType.APPLICATION_FORM_URLENCODED_VALUE, "LoginRequest")))
                .responses(new ApiResponses().addApiResponse("200", new ApiResponse().description("OK")
                        .content(content(MediaType.APPLICATION_JSON_VALUE, "CurrentUserResponse"))));
        addErrors(login, List.of(400, 401, 403, 429, 500));
        return login;
    }

    private static Operation logout() {
        Operation logout = new Operation().addTagsItem("auth-controller")
                .responses(new ApiResponses().addApiResponse("204", new ApiResponse().description("No Content")));
        addErrors(logout, List.of(403, 500));
        return logout;
    }

    private static void addErrors(Operation operation, List<Integer> statuses) {
        statuses.forEach(status -> operation.getResponses()
                .addApiResponse(status.toString(), new ApiResponse().$ref(status.toString())));
    }

    /** The description lists the error codes with this status. */
    private static ApiResponse errorResponse(HttpStatus status) {
        return new ApiResponse()
                .description(Arrays.stream(ErrorCode.values()).filter(code -> code.status() == status)
                        .map(code -> code + "：" + code.title()).collect(Collectors.joining("；")))
                .content(content(MediaType.APPLICATION_PROBLEM_JSON_VALUE, "ProblemResponse"));
    }

    private static Content content(String mediaType, String schema) {
        return new Content().addMediaType(mediaType,
                new io.swagger.v3.oas.models.media.MediaType().schema(new Schema<>().$ref(schema)));
    }

    private static void addSchemas(OpenAPI document, Class<?> type) {
        ModelConverters.getInstance(true).readAll(type).forEach(document.getComponents()::addSchemas);
    }
}
