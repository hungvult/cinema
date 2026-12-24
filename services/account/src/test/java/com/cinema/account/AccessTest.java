package com.cinema.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.cinema.account.Browser.Response;
import java.net.Socket;
import java.net.http.HttpRequest.BodyPublishers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AccessTest extends IntegrationTest {

  private static void assertError(Response response, int status, String code) {
    assertThat(response.status()).isEqualTo(status);
    assertThat(response.raw().headers().firstValue("Content-Type").orElseThrow())
        .startsWith("application/json");
    assertThat(response.code()).isEqualTo(code);
    assertThat(response.json().propertyNames())
        .containsExactlyInAnyOrder("code", "message", "errors");
    assertThat(response.json().path("message").asString()).isNotBlank();
    assertThat(response.json().path("errors").isArray()).isTrue();
  }

  @Test
  void refusesGuestsOnProtectedEndpoints() {
    assertError(browser().get("/api/auth/me"), 401, "UNAUTHENTICATED");
    assertError(browser().post("/api/auth/logout", null), 401, "UNAUTHENTICATED");
    assertError(browser().get("/api/admin/users"), 401, "UNAUTHENTICATED");
    assertError(
        browser().post("/api/admin/users", account("b@example.com")), 401, "UNAUTHENTICATED");
  }

  @ParameterizedTest
  @ValueSource(strings = {"CUSTOMER", "STAFF"})
  void refusesOtherRolesOnAdminEndpoints(String role) {
    Browser browser = loggedInAs(role, "an@example.com");

    assertError(browser.get("/api/admin/users"), 403, "FORBIDDEN");
    assertError(browser.post("/api/admin/users", account("b@example.com")), 403, "FORBIDDEN");
    assertThat(jdbc.sql("SELECT count(*) FROM users").query(Long.class).single()).isEqualTo(1);
  }

  @Test
  void refusesStateChangesWithoutValidCsrfToken() {
    Browser admin = loggedInAs("ADMIN", "admin@example.com");

    assertError(
        browser().postWithoutCsrf("/api/auth/register", account("b@example.com")),
        403,
        "CSRF_INVALID");
    assertError(
        browser().postWithoutCsrf("/api/auth/login", credentials("admin@example.com", PASSWORD)),
        403,
        "CSRF_INVALID");
    assertError(admin.postWithoutCsrf("/api/auth/logout", null), 403, "CSRF_INVALID");
    assertError(
        admin.postWithoutCsrf("/api/admin/users", account("b@example.com")), 403, "CSRF_INVALID");
    admin.get("/api/auth/csrf");
    assertError(
        admin.send(
            admin
                .request("/api/auth/logout")
                .header("X-XSRF-TOKEN", "forged")
                .POST(BodyPublishers.noBody())),
        403,
        "CSRF_INVALID");
    assertThat(admin.get("/api/auth/me").status()).isEqualTo(200);
  }

  @Test
  void csrfEndpointSetsReadableCookie() {
    Response response = browser().get("/api/auth/csrf");

    assertThat(response.status()).isEqualTo(204);
    assertThat(response.setCookie("XSRF-TOKEN")).isNotBlank();
  }

  @Test
  void deniesEverythingNotListed() {
    Browser customer = registered("an@example.com");

    for (String path : new String[] {"/", "/error", "/api/other", "/actuator", "/actuator/env"}) {
      assertError(browser().get(path), 401, "UNAUTHENTICATED");
      assertError(customer.get(path), 403, "FORBIDDEN");
    }
  }

  @Test
  void showsHealthWithoutDetails() {
    Response response = browser().get("/actuator/health");

    assertThat(response.status()).isEqualTo(200);
    assertThat(response.body()).isEqualTo("{\"status\":\"UP\"}");
  }

  @Test
  void answersWhileManySlowClientsAreSending() throws Exception {
    Browser browser = browser();
    browser.get("/api/auth/csrf");
    String token = browser.cookies.get("XSRF-TOKEN");
    // Announces 100 bytes and sends one, so that the server keeps waiting for the rest.
    String unfinished =
        """
        POST /api/auth/login HTTP/1.1
        Host: localhost
        Content-Type: application/json
        Content-Length: 100
        Cookie: XSRF-TOKEN=%s
        X-XSRF-TOKEN: %s

        {\
        """
            .formatted(token, token)
            .replace("\n", "\r\n");
    var slowClients = new ArrayList<Socket>();
    try {
      for (int i = 0; i < 250; i++) {
        var socket = new Socket("127.0.0.1", port);
        slowClients.add(socket);
        socket.getOutputStream().write(unfinished.getBytes(StandardCharsets.US_ASCII));
      }

      Response health =
          browser.send(browser.request("/actuator/health").timeout(Duration.ofSeconds(5)).GET());

      assertThat(health.status()).isEqualTo(200);
    } finally {
      for (Socket socket : slowClients) {
        socket.close();
      }
    }
  }

  @Test
  void usesErrorFormatWhenSessionsCannotBeRead() {
    Browser browser = registered("an@example.com");
    jdbc.sql("ALTER TABLE spring_session RENAME TO spring_session_away").update();
    try {
      assertError(browser.get("/api/auth/me"), 500, "INTERNAL_ERROR");
    } finally {
      jdbc.sql("ALTER TABLE spring_session_away RENAME TO spring_session").update();
    }
    assertThat(browser.get("/api/auth/me").status()).isEqualTo(200);
  }

  @Test
  void usesErrorFormatForUnusualRequests() {
    Browser admin = loggedInAs("ADMIN", "admin@example.com");

    assertError(admin.get("/api/admin/missing"), 404, "NOT_FOUND");
    // Refused by the HTTP firewall before any controller runs.
    assertError(browser().get("/api//auth/me"), 400, "MALFORMED_REQUEST");
    assertError(browser().get("/api/auth/login"), 405, "MALFORMED_REQUEST");
    admin.get("/api/auth/csrf");
    assertError(
        admin.send(
            admin
                .request("/api/auth/login")
                .setHeader("Content-Type", "text/plain")
                .header("X-XSRF-TOKEN", admin.cookies.get("XSRF-TOKEN"))
                .POST(BodyPublishers.ofString("x"))),
        415,
        "MALFORMED_REQUEST");
  }
}
