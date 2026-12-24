package com.cinema.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.cinema.account.Browser.Response;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SessionTest extends IntegrationTest {

  @Test
  void logoutEndsTheSessionImmediately() {
    Browser browser = registered("an@example.com");
    Browser copy = browser();
    copy.cookies.putAll(browser.cookies);

    assertThat(browser.post("/api/auth/logout", null).status()).isEqualTo(204);

    assertThat(browser.cookies).doesNotContainKey("SESSION");
    Response me = copy.get("/api/auth/me");
    assertThat(me.status()).isEqualTo(401);
    assertThat(me.code()).isEqualTo("UNAUTHENTICATED");
    assertThat(jdbc.sql("SELECT count(*) FROM spring_session").query(Long.class).single()).isZero();
  }

  @Test
  void canLogInAgainInTheSameTabAfterLogout() {
    Browser browser = registered("an@example.com");
    browser.post("/api/auth/logout", null);

    assertThat(browser.post("/api/auth/login", credentials("an@example.com", PASSWORD)).status())
        .isEqualTo(200);
  }

  @Test
  void endsAfterThirtyIdleMinutes() {
    Browser browser = registered("an@example.com");
    assertThat(
            jdbc.sql("SELECT max_inactive_interval FROM spring_session")
                .query(Integer.class)
                .single())
        .isEqualTo(1800);

    idleFor(Duration.ofMinutes(29));
    assertThat(browser.get("/api/auth/me").status()).isEqualTo(200);

    idleFor(Duration.ofMinutes(31));
    assertThat(browser.get("/api/auth/me").code()).isEqualTo("UNAUTHENTICATED");
  }

  @Test
  void guestRequestsCreateNoSession() {
    browser().get("/api/auth/me");
    browser().get("/api/auth/csrf");
    browser().post("/api/auth/login", credentials("nobody@example.com", PASSWORD));

    assertThat(jdbc.sql("SELECT count(*) FROM spring_session").query(Long.class).single()).isZero();
  }

  @Test
  void treatsSessionOfDeletedUserAsLoggedOut() {
    Browser browser = registered("an@example.com");
    jdbc.sql("DELETE FROM users").update();

    assertThat(browser.get("/api/auth/me").code()).isEqualTo("UNAUTHENTICATED");
  }

  private void idleFor(Duration duration) {
    long lastAccess = System.currentTimeMillis() - duration.toMillis();
    jdbc.sql("UPDATE spring_session SET last_access_time = ?, expiry_time = ?")
        .params(lastAccess, lastAccess + Duration.ofMinutes(30).toMillis())
        .update();
  }

  @Test
  void logoutClearsTheCsrfCookie() {
    Browser browser = registered("an@example.com");

    Response response = browser.post("/api/auth/logout", null);

    assertThat(response.setCookie("XSRF-TOKEN")).startsWith("XSRF-TOKEN=;");
    assertThat(browser.cookies).doesNotContainKey("XSRF-TOKEN");
  }

  @ParameterizedTest
  // Base64 of "a\0", "abc" and an empty value; the last one is not Base64.
  @ValueSource(strings = {"YQBi", "YWJj", "", "%%%"})
  void treatsMalformedSessionCookieAsLoggedOut(String value) {
    Browser browser = browser();
    browser.cookies.put("SESSION", value);

    assertThat(browser.get("/api/auth/me").code()).isEqualTo("UNAUTHENTICATED");
  }
}
