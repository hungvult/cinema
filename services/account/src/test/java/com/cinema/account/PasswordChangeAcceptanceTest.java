package com.cinema.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.cinema.account.Browser.Response;
import java.net.http.HttpRequest.BodyPublishers;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Checks the promises of the password change design that span several requests or features. */
class PasswordChangeAcceptanceTest extends IntegrationTest {

  private static final String CHANGE = "/api/auth/password";
  private static final String EMAIL = "an@example.com";
  private static final String OTHER_EMAIL = "binh@example.com";
  private static final String NEW = "brand new password";
  private static final String WRONG = "wrong password 123";
  private static final String EMOJI = "🎬";

  @Test
  void keepsSpacesAndUnicodeOfTheNewPassword() {
    String password = "  mật khẩu rạp phim 🎬  ";
    Browser browser = registered(EMAIL);

    assertThat(change(browser, PASSWORD, password).status()).isEqualTo(204);

    assertThat(login(browser(), password).status()).isEqualTo(200);
    assertThat(login(browser(), password.strip()).status()).isEqualTo(401);
    // It is also accepted as the current password.
    assertThat(change(browser, password.strip(), NEW).code()).isEqualTo("WRONG_PASSWORD");
    assertThat(change(browser, password, NEW).status()).isEqualTo(204);
  }

  /** changePassword.acceptance.test.tsx expects the same limits from the form. */
  @ParameterizedTest
  @CsvSource({"5, false", "6, true", "12, true", "64, true", "65, false"})
  void measuresEmojiLikeRegistration(int count, boolean accepted) {
    String password = EMOJI.repeat(count);
    Browser browser = registered(EMAIL);

    Response registration =
        browser()
            .post(
                "/api/auth/register",
                Map.of("name", "Binh", "email", OTHER_EMAIL, "password", password));

    assertThat(registration.status()).isEqualTo(accepted ? 201 : 400);
    assertThat(change(browser, PASSWORD, password).status()).isEqualTo(accepted ? 204 : 400);
  }

  @Test
  void onlyTheLastOfSeveralChangesCounts() {
    Browser first = registered(EMAIL);
    assertThat(change(first, PASSWORD, "second password").status()).isEqualTo(204);
    Browser second = browser();
    assertThat(login(second, "second password").status()).isEqualTo(200);
    Browser third = browser();
    assertThat(login(third, "second password").status()).isEqualTo(200);

    // The session that survived a change has to be found and ended by the next one.
    assertThat(change(second, "second password", "third password").status()).isEqualTo(204);
    assertThat(first.get("/api/auth/me").code()).isEqualTo("UNAUTHENTICATED");
    assertThat(third.get("/api/auth/me").code()).isEqualTo("UNAUTHENTICATED");
    assertThat(change(second, "third password", "fourth password").status()).isEqualTo(204);

    assertThat(second.post("/api/auth/logout", null).status()).isEqualTo(204);
    assertThat(jdbc.sql("SELECT count(*) FROM spring_session").query(Long.class).single()).isZero();
    for (String old : List.of(PASSWORD, "second password", "third password")) {
      assertThat(login(second, old).status()).isEqualTo(401);
    }
    assertThat(login(second, "fourth password").status()).isEqualTo(200);
  }

  @Test
  void wrongChangesDoNotBlockLoginAndLoginDoesNotLiftTheirLimit() {
    Browser browser = registered(EMAIL);
    for (int i = 0; i < 5; i++) {
      assertThat(change(browser, WRONG, NEW).code()).isEqualTo("WRONG_PASSWORD");
    }

    Browser secondDevice = browser();
    assertThat(login(secondDevice, PASSWORD).status()).isEqualTo(200);

    assertThat(change(secondDevice, PASSWORD, NEW).code()).isEqualTo("TOO_MANY_ATTEMPTS");
  }

  @Test
  void strangersFailingToLogInDoNotBlockTheChange() {
    Browser browser = registered(EMAIL);
    for (int i = 0; i < 5; i++) {
      assertThat(login(browser(), WRONG).status()).isEqualTo(401);
    }
    assertThat(login(browser(), PASSWORD).status()).isEqualTo(429);

    assertThat(change(browser, PASSWORD, NEW).status()).isEqualTo(204);
  }

  @Test
  void refusesTheSessionOfADeletedUser() {
    Browser browser = registered(EMAIL);
    jdbc.sql("DELETE FROM users").update();

    Response response = change(browser, PASSWORD, NEW);

    assertThat(response.status()).isEqualTo(401);
    assertThat(response.code()).isEqualTo("UNAUTHENTICATED");
  }

  @Test
  void refusesTheCsrfTokenFromBeforeTheLastChange() {
    Browser browser = registered(EMAIL);
    browser.get("/api/auth/csrf");
    String oldToken = browser.cookies.get("XSRF-TOKEN");
    assertThat(change(browser, PASSWORD, NEW).status()).isEqualTo(204);
    browser.get("/api/auth/csrf");

    Response response =
        browser.send(
            browser
                .request(CHANGE)
                .header("X-XSRF-TOKEN", oldToken)
                .POST(
                    BodyPublishers.ofString(
                        Browser.JSON.writeValueAsString(passwords(NEW, PASSWORD)))));

    assertThat(response.status()).isEqualTo(403);
    assertThat(response.code()).isEqualTo("CSRF_INVALID");
    assertThat(login(browser(), NEW).status()).isEqualTo(200);
  }

  @Test
  void extraFieldsCannotSelectAnotherUser() {
    Browser browser = registered(EMAIL);
    Browser otherUser = registered(OTHER_EMAIL);
    long otherId =
        jdbc.sql("SELECT id FROM users WHERE email = ?")
            .param(OTHER_EMAIL)
            .query(Long.class)
            .single();

    Response response =
        browser.post(
            CHANGE,
            Map.of(
                "currentPassword", PASSWORD,
                "newPassword", NEW,
                "id", otherId,
                "userId", otherId,
                "email", OTHER_EMAIL));

    // Unknown fields are ignored, as at registration.
    assertThat(response.status()).isEqualTo(204);
    assertThat(login(browser(), NEW).status()).isEqualTo(200);
    assertThat(otherUser.get("/api/auth/me").status()).isEqualTo(200);
    assertThat(browser().post("/api/auth/login", credentials(OTHER_EMAIL, PASSWORD)).status())
        .isEqualTo(200);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "null",
        "[]",
        "{\"currentPassword\":",
        "{\"currentPassword\":{},\"newPassword\":\"brand new password\"}"
      })
  void refusesABodyOfTheWrongShape(String body) {
    Response response = registered(EMAIL).postRaw(CHANGE, body);

    assertThat(response.status()).isEqualTo(400);
    assertThat(response.code()).isEqualTo("MALFORMED_REQUEST");
  }

  @Test
  void doesNotAnswerGet() {
    Response response = registered(EMAIL).get(CHANGE);

    assertThat(response.status()).isEqualTo(405);
    assertThat(response.code()).isEqualTo("MALFORMED_REQUEST");
  }

  private static Map<String, String> passwords(String currentPassword, String newPassword) {
    return Map.of("currentPassword", currentPassword, "newPassword", newPassword);
  }

  private static Response change(Browser browser, String currentPassword, String newPassword) {
    return browser.post(CHANGE, passwords(currentPassword, newPassword));
  }

  private static Response login(Browser browser, String password) {
    return browser.post("/api/auth/login", credentials(EMAIL, password));
  }
}
