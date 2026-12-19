package com.hj802.ott.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.hj802.ott.support.MySqlIntegrationTest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Runs the sign-up, login and logout contract against a real Tomcat so the session cookie, session
 * ID change and session-stored CSRF token behave as they do outside tests.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthFlowIntegrationTest extends MySqlIntegrationTest {
  private static final String PASSWORD = "correct horse battery";

  @Value("${local.server.port}")
  private int port;

  @Autowired private JdbcTemplate jdbc;
  @Autowired private ObjectMapper json;

  private final HttpClient http = HttpClient.newHttpClient();

  @BeforeEach
  void clear() {
    clearTables(jdbc);
  }

  @Test
  void signsUpLogsInListsWorksAndLogsOut() throws Exception {
    Browser browser = new Browser(null);
    Reply csrf = browser.send("GET", "/api/auth/csrf", null);
    assertThat(csrf.status()).isEqualTo(200);
    assertThat(csrf.body().get("headerName").asString()).isEqualTo("X-CSRF-TOKEN");
    assertThat(csrf.setCookie())
        .startsWith("session_id=")
        .contains("Path=/", "HttpOnly", "SameSite=Lax", "Secure")
        .doesNotContain("Max-Age", "Expires");
    assertThat(csrf.header("Cache-Control")).contains("no-store");
    browser.csrfToken = csrf.body().get("token").asString();
    String anonymousSession = browser.sessionId;

    Reply signUp = browser.post("/api/users", credentials("  Viewer_01 ", PASSWORD));
    assertThat(signUp.status()).isEqualTo(201);
    assertThat(signUp.body().get("username").asString()).isEqualTo("viewer_01");
    assertThat(signUp.body().get("role").asString()).isEqualTo("USER");
    assertThat(signUp.body().get("id").asLong()).isPositive();
    assertThat(signUp.body().propertyNames()).containsExactlyInAnyOrder("id", "username", "role");
    assertThat(browser.send("GET", "/api/me", null).code()).isEqualTo("AUTHENTICATION_REQUIRED");

    Reply login = browser.post("/api/auth/login", credentials("VIEWER_01", PASSWORD));
    assertThat(login.status()).isEqualTo(200);
    assertThat(login.body().get("username").asString()).isEqualTo("viewer_01");
    assertThat(browser.sessionId).isNotNull().isNotEqualTo(anonymousSession);
    assertThat(new Browser(anonymousSession).send("GET", "/api/me", null).status()).isEqualTo(401);

    // Login rotates the CSRF token, so the token from before login no longer works.
    assertThat(browser.post("/api/auth/logout", null).code()).isEqualTo("CSRF_INVALID");
    browser.refreshCsrf();

    assertThat(browser.send("GET", "/api/me", null).body().get("username").asString())
        .isEqualTo("viewer_01");
    Reply works = browser.send("GET", "/api/works", null);
    assertThat(works.status()).isEqualTo(200);
    assertThat(works.body().get("items").isArray()).isTrue();
    assertThat(browser.post("/api/auth/login", credentials("viewer_01", PASSWORD)).code())
        .isEqualTo("ALREADY_AUTHENTICATED");
    assertThat(browser.post("/api/users", credentials("other_user", PASSWORD)).code())
        .isEqualTo("ALREADY_AUTHENTICATED");

    String loggedInSession = browser.sessionId;
    Reply logout = browser.post("/api/auth/logout", null);
    assertThat(logout.status()).isEqualTo(204);
    // Tomcat writes Max-Age=0 as an Expires date in 1970; browsers delete the cookie either way.
    assertThat(logout.setCookie())
        .startsWith("session_id=;")
        .contains("Path=/")
        .containsPattern("Max-Age=0|Expires=Thu, 01 Jan 1970");
    assertThat(new Browser(loggedInSession).send("GET", "/api/me", null).status()).isEqualTo(401);
  }

  @Test
  void reportsWrongPasswordAndUnknownUserWithTheSameError() throws Exception {
    Browser browser = anonymousWithToken();
    assertThat(browser.post("/api/users", credentials("viewer", "  " + PASSWORD + "  ")).status())
        .isEqualTo(201);

    Reply wrongPassword = browser.post("/api/auth/login", credentials("viewer", PASSWORD + "!"));
    Reply unknownUser = browser.post("/api/auth/login", credentials("nobody", PASSWORD));
    // The password is not trimmed, so the value without the spaces is also wrong.
    Reply trimmed = browser.post("/api/auth/login", credentials("viewer", PASSWORD));
    for (Reply reply : List.of(wrongPassword, unknownUser, trimmed)) {
      assertThat(reply.status()).isEqualTo(401);
      assertThat(reply.code()).isEqualTo("INVALID_CREDENTIALS");
      assertThat(reply.body().get("message").asString())
          .isEqualTo(wrongPassword.body().get("message").asString());
    }
    assertThat(
            browser.post("/api/auth/login", credentials("viewer", "  " + PASSWORD + "  ")).status())
        .isEqualTo(200);
  }

  @Test
  void rejectsDuplicateUsernamesIgnoringCase() throws Exception {
    Browser browser = anonymousWithToken();
    assertThat(browser.post("/api/users", credentials("dup_user", PASSWORD)).status())
        .isEqualTo(201);
    Reply duplicate = browser.post("/api/users", credentials(" DUP_USER", PASSWORD));
    assertThat(duplicate.status()).isEqualTo(409);
    assertThat(duplicate.code()).isEqualTo("USERNAME_TAKEN");
  }

  @Test
  void acceptsPasswordsAtTheCodePointAndByteBoundaries() throws Exception {
    Browser browser = anonymousWithToken();
    // 15 Hangul syllables: 15 code points, 45 bytes. 24 syllables: exactly 72 bytes.
    assertThat(browser.post("/api/users", credentials("min_hangul", "가".repeat(15))).status())
        .isEqualTo(201);
    assertThat(browser.post("/api/users", credentials("max_bytes", "가".repeat(24))).status())
        .isEqualTo(201);
    // 15 emoji are 30 UTF-16 units but 15 code points and 60 bytes.
    assertThat(browser.post("/api/users", credentials("emoji_user", "😀".repeat(15))).status())
        .isEqualTo(201);
  }

  static List<Object[]> invalidCredentialBodies() {
    String valid = "\"" + PASSWORD + "\"";
    return List.of(
        new Object[] {"{\"username\":\"ab\",\"password\":" + valid + "}", "username"},
        new Object[] {"{\"username\":\"한글이름\",\"password\":" + valid + "}", "username"},
        // Kelvin sign: Java toLowerCase would turn it into ASCII 'k'.
        new Object[] {"{\"username\":\"\\u212Aelvin\",\"password\":" + valid + "}", "username"},
        new Object[] {"{\"password\":" + valid + "}", "username"},
        new Object[] {"{\"username\":\"viewer\",\"password\":\"fourteen_chars\"}", "password"},
        new Object[] {
          "{\"username\":\"viewer\",\"password\":\"" + "😀".repeat(14) + "\"}", "password"
        },
        new Object[] {
          "{\"username\":\"viewer\",\"password\":\"" + "가".repeat(25) + "\"}", "password"
        },
        new Object[] {
          "{\"username\":\"viewer\",\"password\":\"fifteen_chars_with\\u0000nul\"}", "password"
        },
        new Object[] {"{\"username\":\"viewer\",\"password\":null}", "password"});
  }

  @ParameterizedTest
  @MethodSource("invalidCredentialBodies")
  void reportsTheInvalidCredentialField(String body, String field) throws Exception {
    Reply reply = anonymousWithToken().post("/api/users", body);
    assertThat(reply.status()).isEqualTo(400);
    assertThat(reply.code()).isEqualTo("INVALID_REQUEST");
    assertThat(reply.body().get("errors").get(0).get("field").asString()).isEqualTo(field);
  }

  static List<String> malformedBodies() {
    String password = "\"" + PASSWORD + "\"";
    return List.of(
        "{\"username\":\"viewer\",\"password\":" + password + ",\"role\":\"ADMIN\"}",
        "{\"username\":\"viewer\",\"username\":\"admin\",\"password\":" + password + "}",
        "{\"username\":12345,\"password\":" + password + "}",
        "{\"username\":\"viewer\",\"password\":" + password + "} {}",
        "{\"username\":\"viewer\",",
        "");
  }

  @ParameterizedTest
  @MethodSource("malformedBodies")
  void rejectsMalformedOrUnexpectedJson(String body) throws Exception {
    Reply reply = anonymousWithToken().post("/api/users", body);
    assertThat(reply.status()).isEqualTo(400);
    assertThat(reply.code()).isEqualTo("INVALID_REQUEST");
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isZero();
  }

  @Test
  void rejectsNonJsonBodies() throws Exception {
    Browser browser = anonymousWithToken();
    Reply reply =
        browser.send("POST", "/api/users", credentials("viewer", PASSWORD), "text/plain", true);
    assertThat(reply.status()).isEqualTo(415);
    assertThat(reply.code()).isEqualTo("UNSUPPORTED_MEDIA_TYPE");
  }

  @Test
  void ordersAuthenticationAndAdminChecksBeforeCsrf() throws Exception {
    Browser anonymous = new Browser(null);
    assertThat(anonymous.post("/api/auth/logout", null).code())
        .isEqualTo("AUTHENTICATION_REQUIRED");
    Browser anonymousWithToken = anonymousWithToken();
    assertThat(anonymousWithToken.post("/api/auth/logout", null).code())
        .isEqualTo("AUTHENTICATION_REQUIRED");
    assertThat(anonymous.post("/api/users", credentials("viewer", PASSWORD)).code())
        .isEqualTo("CSRF_INVALID");

    Browser user = loggedInUser();
    String token = user.csrfToken;
    user.csrfToken = null;
    assertThat(user.post("/api/admin/works", "{}").code()).isEqualTo("FORBIDDEN");
    assertThat(user.post("/api/auth/logout", null).code()).isEqualTo("CSRF_INVALID");
    user.csrfToken = token;
    assertThat(user.post("/api/admin/works", "{}").code()).isEqualTo("FORBIDDEN");
    assertThat(user.send("GET", "/api/admin/works", null).status()).isEqualTo(403);
    assertThat(user.send("GET", "/api/missing", null).code()).isEqualTo("NOT_FOUND");
    assertThat(user.send("DELETE", "/api/me", null, null, true).code())
        .isEqualTo("METHOD_NOT_ALLOWED");
  }

  private Browser anonymousWithToken() throws Exception {
    Browser browser = new Browser(null);
    browser.refreshCsrf();
    return browser;
  }

  private Browser loggedInUser() throws Exception {
    Browser browser = anonymousWithToken();
    assertThat(browser.post("/api/users", credentials("member", PASSWORD)).status()).isEqualTo(201);
    assertThat(browser.post("/api/auth/login", credentials("member", PASSWORD)).status())
        .isEqualTo(200);
    browser.refreshCsrf();
    return browser;
  }

  private String credentials(String username, String password) {
    return json.writeValueAsString(new Credentials(username, password));
  }

  private record Credentials(String username, String password) {}

  private record Reply(int status, HttpResponse<String> raw, JsonNode body) {
    String code() {
      return body.get("code").asString();
    }

    String header(String name) {
      return raw.headers().firstValue(name).orElse("");
    }

    String setCookie() {
      return raw.headers().allValues("Set-Cookie").stream()
          .filter(cookie -> cookie.startsWith("session_id="))
          .findFirst()
          .orElse("");
    }
  }

  /** Minimal browser: keeps the session cookie and the CSRF token kept in memory by the UI. */
  private final class Browser {
    private String sessionId;
    private String csrfToken;

    private Browser(String sessionId) {
      this.sessionId = sessionId;
    }

    void refreshCsrf() throws Exception {
      csrfToken = send("GET", "/api/auth/csrf", null).body().get("token").asString();
    }

    Reply post(String path, String body) throws Exception {
      return send("POST", path, body, body == null ? null : "application/json", true);
    }

    Reply send(String method, String path, String body) throws Exception {
      return send(method, path, body, null, false);
    }

    Reply send(String method, String path, String body, String contentType, boolean withCsrf)
        throws IOException, InterruptedException {
      HttpRequest.Builder request =
          HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
              .method(
                  method,
                  body == null
                      ? HttpRequest.BodyPublishers.noBody()
                      : HttpRequest.BodyPublishers.ofString(body));
      if (contentType != null) {
        request.header("Content-Type", contentType);
      }
      if (sessionId != null) {
        request.header("Cookie", "session_id=" + sessionId);
      }
      if (withCsrf && csrfToken != null) {
        request.header("X-CSRF-TOKEN", csrfToken);
      }
      HttpResponse<String> response =
          http.send(request.build(), HttpResponse.BodyHandlers.ofString());
      Reply reply =
          new Reply(
              response.statusCode(),
              response,
              response.body().isBlank() ? null : json.readTree(response.body()));
      rememberCookie(reply.setCookie());
      return reply;
    }

    private void rememberCookie(String setCookie) {
      if (setCookie.isEmpty()) {
        return;
      }
      String value = setCookie.substring("session_id=".length()).split(";", 2)[0];
      sessionId = value.isEmpty() || setCookie.contains("Max-Age=0") ? null : value;
    }
  }
}
