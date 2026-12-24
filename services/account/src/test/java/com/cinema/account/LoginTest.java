package com.cinema.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.cinema.account.Browser.Response;
import java.net.http.HttpRequest.BodyPublishers;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

class LoginTest extends IntegrationTest {

  private static final String LOGIN = "/api/auth/login";
  private static final String EMAIL = "an@example.com";
  private static final String WRONG = "wrong password 123";

  @Test
  void logsInWithEmailInAnyLetterCase() {
    registered(EMAIL);
    Browser browser = browser();

    Response response = browser.post(LOGIN, credentials(" AN@Example.com ", PASSWORD));

    assertThat(response.status()).isEqualTo(200);
    assertThat(response.json().path("email").asString()).isEqualTo(EMAIL);
    assertThat(browser.get("/api/auth/me").status()).isEqualTo(200);
  }

  @Test
  void answersTheSameForWrongEmailAndWrongPassword() {
    registered(EMAIL);

    Response wrongPassword = browser().post(LOGIN, credentials(EMAIL, WRONG));
    Response wrongEmail = browser().post(LOGIN, credentials("nobody@example.com", WRONG));

    assertThat(wrongPassword.status()).isEqualTo(401);
    assertThat(wrongPassword.code()).isEqualTo("BAD_CREDENTIALS");
    assertThat(wrongEmail.status()).isEqualTo(401);
    assertThat(wrongEmail.body()).isEqualTo(wrongPassword.body());
  }

  @Test
  void reportsMissingFields() {
    Response response = browser().post(LOGIN, Map.of());

    assertThat(response.status()).isEqualTo(400);
    assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
    assertThat(response.errorFields()).containsExactlyInAnyOrder("email", "password");
  }

  @Test
  void rejectsNulCharacter() {
    Response response =
        browser().postRaw(LOGIN, "{\"email\":\"a\\u0000@example.com\",\"password\":\"x\\u0000\"}");

    assertThat(response.status()).isEqualTo(400);
    assertThat(response.errorFields()).containsExactlyInAnyOrder("email", "password");
  }

  @Test
  void changesSessionIdAndClearsCsrfTokenAtLogin() {
    Browser browser = registered(EMAIL);
    String oldSession = browser.cookies.get("SESSION");
    browser.get("/api/auth/csrf");
    assertThat(browser.cookies).containsKey("XSRF-TOKEN");

    browser.post(LOGIN, credentials(EMAIL, PASSWORD));

    assertThat(browser.cookies.get("SESSION")).isNotNull().isNotEqualTo(oldSession);
    Browser thief = browser();
    thief.cookies.put("SESSION", oldSession);
    assertThat(thief.get("/api/auth/me").status()).isEqualTo(401);
    // The old CSRF token is cleared, and the next action works after fetching a new one.
    assertThat(browser.cookies).doesNotContainKey("XSRF-TOKEN");
    assertThat(browser.post("/api/auth/logout", null).status()).isEqualTo(204);
  }

  @Test
  void setsProtectedSessionCookie() {
    registered(EMAIL);

    Response response = browser().post(LOGIN, credentials(EMAIL, PASSWORD));

    assertThat(response.setCookie("SESSION"))
        .contains("HttpOnly", "SameSite=Lax", "Secure", "Path=/");
    assertThat(browser().get("/api/auth/csrf").setCookie("XSRF-TOKEN"))
        .contains("SameSite=Lax", "Secure", "Path=/")
        .doesNotContain("HttpOnly");
  }

  @Test
  void blocksSixthFailedLoginUntilWindowEnds() {
    registered(EMAIL);
    for (int i = 0; i < 5; i++) {
      assertThat(browser().post(LOGIN, credentials(EMAIL, WRONG)).status()).isEqualTo(401);
    }

    Response blocked = browser().post(LOGIN, credentials("AN@example.com", PASSWORD));
    assertThat(blocked.status()).isEqualTo(429);
    assertThat(blocked.code()).isEqualTo("TOO_MANY_ATTEMPTS");
    assertThat(blocked.raw().headers().firstValue("Retry-After")).contains("900");
    // Another account from the same address is not affected.
    assertThat(browser().post(LOGIN, credentials("binh@example.com", WRONG)).status())
        .isEqualTo(401);

    clock.advance(Duration.ofMinutes(15));
    assertThat(browser().post(LOGIN, credentials(EMAIL, PASSWORD)).status()).isEqualTo(200);
  }

  @Test
  void cannotAvoidTheLimitWithAForwardedAddress() {
    Browser browser = browser();
    browser.get("/api/auth/csrf");
    int last = 0;
    for (int i = 0; i < 6; i++) {
      last =
          browser
              .send(
                  browser
                      .request(LOGIN)
                      .header("X-XSRF-TOKEN", browser.cookies.get("XSRF-TOKEN"))
                      .header("X-Forwarded-For", "203.0.113." + i)
                      .POST(
                          BodyPublishers.ofString(
                              Browser.JSON.writeValueAsString(credentials(EMAIL, WRONG)))))
              .status();
    }
    assertThat(last).isEqualTo(429);
  }

  @Test
  void clearsFailuresAfterSuccess() {
    registered(EMAIL);
    for (int round = 0; round < 2; round++) {
      for (int i = 0; i < 4; i++) {
        assertThat(browser().post(LOGIN, credentials(EMAIL, WRONG)).status()).isEqualTo(401);
      }
      assertThat(browser().post(LOGIN, credentials(EMAIL, PASSWORD)).status()).isEqualTo(200);
    }
  }

  @Test
  void holdsLimitForParallelWrongLogins() throws Exception {
    registered(EMAIL);

    List<Response> responses =
        atTheSameTime(12, () -> browser().post(LOGIN, credentials(EMAIL, WRONG)));

    assertThat(responses).filteredOn(r -> r.status() == 401).hasSize(5);
    assertThat(responses).filteredOn(r -> r.status() == 429).hasSize(7);
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void neverRevealsPasswordOrHash(CapturedOutput output) {
    Browser browser = browser();
    var bodies =
        List.of(
            browser.post("/api/auth/register", account(EMAIL)),
            browser().post("/api/auth/register", account(EMAIL)),
            browser.post(LOGIN, credentials(EMAIL, PASSWORD)),
            browser().post(LOGIN, credentials(EMAIL, WRONG)),
            browser().post(LOGIN, credentials("x\n" + EMAIL, PASSWORD)),
            browser()
                .post(
                    "/api/auth/register",
                    Map.of("name", "", "email", "", "password", PASSWORD.repeat(10))),
            browser.get("/api/auth/me"));

    assertThat(output.getAll()).doesNotContain(PASSWORD, WRONG, "argon2id");
    assertThat(bodies)
        .allSatisfy(r -> assertThat(r.body()).doesNotContain(PASSWORD, WRONG, "argon2id"));
  }

  @Test
  void countsFailuresPerAddress() {
    registered(EMAIL);
    for (int i = 0; i < 6; i++) {
      browser().post(LOGIN, credentials(EMAIL, WRONG));
    }

    assertThat(browser().post(LOGIN, credentials(EMAIL, PASSWORD)).status()).isEqualTo(429);
    assertThat(browserAt("127.0.0.2").post(LOGIN, credentials(EMAIL, PASSWORD)).status())
        .isEqualTo(200);
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void limitsAttemptsOfOneAddressAcrossAllEmails(CapturedOutput output) {
    registered(EMAIL);
    // A success does not reset this limit.
    assertThat(browser().post(LOGIN, credentials(EMAIL, PASSWORD)).status()).isEqualTo(200);
    Browser browser = browser();
    for (int i = 0; i < 49; i++) {
      assertThat(browser.post(LOGIN, credentials("user" + i + "@example.com", WRONG)).status())
          .isEqualTo(401);
    }

    Response blocked = browser.post(LOGIN, credentials("forged\nline@example.com", WRONG));
    assertThat(blocked.status()).isEqualTo(400);
    blocked = browser.post(LOGIN, credentials("other@example.com", WRONG));
    assertThat(blocked.status()).isEqualTo(429);
    assertThat(blocked.raw().headers().firstValue("Retry-After")).contains("900");
    assertThat(browserAt("127.0.0.2").post(LOGIN, credentials("other@example.com", WRONG)).status())
        .isEqualTo(401);

    assertThat(output.getOut())
        .contains("Failed login from address 127.0.0.1")
        .contains("TOO_MANY_ATTEMPTS for address 127.0.0.1")
        .doesNotContain(WRONG, PASSWORD, "forged");
    clock.advance(Duration.ofMinutes(15));
    assertThat(browser.post(LOGIN, credentials(EMAIL, PASSWORD)).status()).isEqualTo(200);
  }
}
