package com.topicmatching.support;

import java.io.IOException;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.jayway.jsonpath.JsonPath;

/**
 * Calls a running server the way the web client does: it keeps cookies and returns the CSRF token
 * from the {@code XSRF-TOKEN} cookie in the {@code X-XSRF-TOKEN} header. Redirects are not followed.
 */
public class BrowserClient {

    private static final String CSRF_HEADER = "X-XSRF-TOKEN";

    private final CookieManager cookies = new CookieManager();
    private final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();
    private final String baseUrl;

    public BrowserClient(int port) {
        this.baseUrl = "http://localhost:" + port;
    }

    public HttpResponse<String> get(String path, String... headers) {
        return send(request(path, headers).GET());
    }

    /** Fetches a CSRF token first, as the login page does. */
    public HttpResponse<String> login(String username, String password, String... headers) {
        get("/api/auth/me");
        return sendForm("POST", "/api/auth/login", loginForm(username, password), csrfToken(), headers);
    }

    public HttpResponse<String> logout() {
        return postForm("/api/auth/logout", "", csrfToken());
    }

    /** Sends a JSON body with the CSRF token. */
    public HttpResponse<String> post(String path, String json) {
        return post(path, json, csrfToken());
    }

    /** @param csrfToken value of the header; null to leave it out */
    public HttpResponse<String> post(String path, String json, String csrfToken) {
        HttpRequest.Builder request = request(path, "Content-Type", "application/json")
                .POST(BodyPublishers.ofString(json));
        if (csrfToken != null) {
            request.header(CSRF_HEADER, csrfToken);
        }
        return send(request);
    }

    /** Like {@link #post}. */
    public HttpResponse<String> put(String path, String json) {
        return send(request(path, "Content-Type", "application/json", CSRF_HEADER, csrfToken())
                .PUT(BodyPublishers.ofString(json)));
    }

    /** Sends one file with the CSRF token, as a form with a file field does. */
    public HttpResponse<String> upload(String path, String filename, byte[] content) {
        String head = "--boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + filename
                + "\"\r\nContent-Type: application/octet-stream\r\n\r\n";
        return postMultipart(path, BodyPublishers.concat(BodyPublishers.ofString(head),
                BodyPublishers.ofByteArray(content), BodyPublishers.ofString("\r\n--boundary--\r\n")));
    }

    /** @param body its parts are separated by the word boundary */
    public HttpResponse<String> postMultipart(String path, BodyPublisher body) {
        return send(request(path, "Content-Type", "multipart/form-data; boundary=boundary", CSRF_HEADER, csrfToken())
                .POST(body));
    }

    public HttpResponse<String> postForm(String path, String form, String csrfToken) {
        return sendForm("POST", path, form, csrfToken);
    }

    /** @param csrfToken value of the header; null to leave it out */
    public HttpResponse<String> sendForm(String method, String path, String form, String csrfToken,
            String... headers) {
        HttpRequest.Builder request = request(path, headers)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .method(method, BodyPublishers.ofString(form));
        if (csrfToken != null) {
            request.header(CSRF_HEADER, csrfToken);
        }
        return send(request);
    }

    public static String loginForm(String username, String password) {
        return "username=" + URLEncoder.encode(username, StandardCharsets.UTF_8)
                + "&password=" + URLEncoder.encode(password, StandardCharsets.UTF_8);
    }

    public String csrfToken() {
        return cookie("XSRF-TOKEN");
    }

    /** The value of a stored cookie, or null. */
    public String cookie(String name) {
        return cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals(name))
                .map(HttpCookie::getValue)
                .findFirst().orElse(null);
    }

    /** The {@code Set-Cookie} headers of a response for one cookie. */
    public static List<String> setCookieHeaders(HttpResponse<?> response, String name) {
        return response.headers().allValues("Set-Cookie").stream()
                .filter(header -> header.startsWith(name + "="))
                .toList();
    }

    public static <T> T json(HttpResponse<String> response, String path) {
        return JsonPath.read(response.body(), path);
    }

    private HttpRequest.Builder request(String path, String... headers) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path));
        return headers.length == 0 ? request : request.headers(headers);
    }

    private HttpResponse<String> send(HttpRequest.Builder request) {
        try {
            return http.send(request.build(), BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
