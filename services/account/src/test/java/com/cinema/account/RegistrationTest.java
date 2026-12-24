package com.cinema.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.cinema.account.Browser.Response;
import java.net.http.HttpRequest.BodyPublishers;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

class RegistrationTest extends IntegrationTest {

  private static final String REGISTER = "/api/auth/register";

  @Autowired PasswordEncoder passwordEncoder;

  @Test
  void createsCustomerWithNormalizedFieldsAndLogsIn() {
    Browser browser = browser();

    Response response =
        browser.post(
            REGISTER,
            Map.of("name", "  Nguyễn Ân ", "email", " An@Example.COM ", "password", PASSWORD));

    assertThat(response.status()).isEqualTo(201);
    assertThat(response.json().propertyNames())
        .containsExactlyInAnyOrder("id", "name", "email", "role", "createdAt");
    assertThat(response.json().path("id").isNumber()).isTrue();
    assertThat(response.json().path("name").asString()).isEqualTo("Nguyễn Ân");
    assertThat(response.json().path("email").asString()).isEqualTo("an@example.com");
    assertThat(response.json().path("role").asString()).isEqualTo("CUSTOMER");
    assertThat(Instant.parse(response.json().path("createdAt").asString())).isNotNull();
    Response me = browser.get("/api/auth/me");
    assertThat(me.status()).isEqualTo(200);
    assertThat(me.json()).isEqualTo(response.json());
  }

  @Test
  void ignoresRoleSentByClient() {
    var body = new HashMap<>(account("an@example.com"));
    body.put("role", "ADMIN");

    Browser browser = browser();
    Response response = browser.post(REGISTER, body);

    assertThat(response.status()).isEqualTo(201);
    assertThat(response.json().path("role").asString()).isEqualTo("CUSTOMER");
    assertThat(browser.get("/api/admin/users").status()).isEqualTo(403);
  }

  @Test
  void rejectsUsedEmailInAnyLetterCase() {
    registered("an@example.com");

    Response response = browser().post(REGISTER, account("AN@example.Com"));

    assertThat(response.status()).isEqualTo(409);
    assertThat(response.code()).isEqualTo("EMAIL_TAKEN");
    assertThat(response.errorFields()).containsExactly("email");
  }

  @Test
  void createsOneAccountWhenSameEmailRegistersAtTheSameMoment() throws Exception {
    List<Response> responses =
        atTheSameTime(4, () -> browser().post(REGISTER, account("an@example.com")));

    assertThat(responses)
        .extracting(Response::status)
        .containsExactlyInAnyOrder(201, 409, 409, 409);
  }

  @Test
  void reportsEveryInvalidField() {
    Response response =
        browser().post(REGISTER, Map.of("name", "  ", "email", "nope", "password", "short"));

    assertThat(response.status()).isEqualTo(400);
    assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
    assertThat(response.errorFields()).containsExactlyInAnyOrder("name", "email", "password");
    assertThat(response.json().path("errors").valueStream())
        .allSatisfy(e -> assertThat(e.path("message").asString()).isNotBlank());
  }

  @Test
  void reportsMissingFields() {
    Response response = browser().post(REGISTER, Map.of());

    assertThat(response.status()).isEqualTo(400);
    assertThat(response.errorFields()).containsExactlyInAnyOrder("name", "email", "password");
  }

  @ParameterizedTest
  @CsvSource({"1,12,201", "100,128,201", "101,12,400", "1,11,400", "1,129,400"})
  void enforcesLengthLimits(int nameLength, int passwordLength, int status) {
    var body =
        Map.of(
            "name", "n".repeat(nameLength),
            "email", "an@example.com",
            "password", "p".repeat(passwordLength));

    assertThat(browser().post(REGISTER, body).status()).isEqualTo(status);
  }

  @Test
  void enforcesEmailLengthLimit() {
    // 64 + 1 + 189 = 254 characters, the longest address allowed.
    String longest = "a".repeat(64) + "@" + ("b".repeat(61) + ".").repeat(3) + "com";
    assertThat(longest).hasSize(254);

    assertThat(browser().post(REGISTER, account(longest)).status()).isEqualTo(201);
    assertThat(browser().post(REGISTER, account(longest + "m")).errorFields())
        .containsExactly("email");
  }

  @Test
  void neverTrimsPassword() {
    String password = " " + PASSWORD + " ";
    browser().post(REGISTER, Map.of("name", "An", "email", "an@example.com", "password", password));

    assertThat(browser().post("/api/auth/login", credentials("an@example.com", PASSWORD)).status())
        .isEqualTo(401);
    assertThat(browser().post("/api/auth/login", credentials("an@example.com", password)).status())
        .isEqualTo(200);
  }

  @ParameterizedTest
  @ValueSource(strings = {"\\u0000", "\\ud800"})
  void rejectsCharactersThatCannotBeStored(String escape) {
    for (String field : List.of("name", "email", "password")) {
      var values =
          new HashMap<>(Map.of("name", "An", "email", "an@example.com", "password", PASSWORD));
      values.computeIfPresent(field, (k, v) -> v.charAt(0) + escape + v.substring(1));
      String json =
          "{\"name\":\"%s\",\"email\":\"%s\",\"password\":\"%s\"}"
              .formatted(values.get("name"), values.get("email"), values.get("password"));

      Response response = browser().postRaw(REGISTER, json);

      assertThat(response.status()).as(field).isEqualTo(400);
      assertThat(response.errorFields()).containsExactly(field);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"{\"name\":", "", "null", "[]", "\"text\"", "{\"name\":{\"a\":1}}"})
  void rejectsMalformedBody(String body) {
    Response response = browser().postRaw(REGISTER, body);

    assertThat(response.status()).isEqualTo(400);
    assertThat(response.code()).isEqualTo("MALFORMED_REQUEST");
    assertThat(response.json().path("errors").isArray()).isTrue();
  }

  @Test
  void limitsRegistrationsPerAddressToTenPerHour() {
    for (int i = 0; i < 10; i++) {
      registered("user" + i + "@example.com");
    }

    Response blocked = browser().post(REGISTER, account("user10@example.com"));
    assertThat(blocked.status()).isEqualTo(429);
    assertThat(blocked.code()).isEqualTo("TOO_MANY_ATTEMPTS");
    assertThat(blocked.raw().headers().firstValue("Retry-After")).contains("3600");

    clock.advance(Duration.ofHours(1));
    registered("user10@example.com");
  }

  @Test
  void hashesThroughTheMemoryLimit() {
    assertThat(passwordEncoder).isInstanceOf(BoundedPasswordEncoder.class);
  }

  @Test
  void storesArgon2idHashWithAlgorithmAndCost() {
    registered("an@example.com");

    assertThat(jdbc.sql("SELECT password_hash FROM users").query(String.class).single())
        .startsWith("{argon2id}$argon2id$v=19$m=19456,t=2,p=1$");
  }

  @Test
  void countsRegistrationsPerAddress() {
    for (int i = 0; i < 10; i++) {
      registered("user" + i + "@example.com");
    }

    assertThat(browser().post(REGISTER, account("user10@example.com")).status()).isEqualTo(429);
    assertThat(browserAt("127.0.0.2").post(REGISTER, account("user10@example.com")).status())
        .isEqualTo(201);
  }

  @Test
  void rejectsBodyOverTheSizeLimit() {
    // Many short fields, so that only the total length is too large.
    var large = new HashMap<>(account("an@example.com"));
    for (int i = 0; i < 20; i++) {
      large.put("extra" + i, "x".repeat(1000));
    }

    Response response = browser().post(REGISTER, large);

    assertThat(response.status()).isEqualTo(400);
    assertThat(response.code()).isEqualTo("MALFORMED_REQUEST");
  }

  @Test
  void reportsTheFieldWhenOnlyOneValueIsVeryLong() {
    var longText = new HashMap<>(account("an@example.com"));
    longText.put("name", "x".repeat(5000));

    Response response = browser().post(REGISTER, longText);

    assertThat(response.status()).isEqualTo(400);
    assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
    assertThat(response.errorFields()).containsExactly("name");
  }

  @Test
  void databaseErrorsDoNotUseUpRegistrations() {
    jdbc.sql("ALTER TABLE users RENAME TO users_away").update();
    try {
      for (int i = 0; i < 11; i++) {
        assertThat(browser().post(REGISTER, account("an@example.com")).status()).isEqualTo(500);
      }
    } finally {
      jdbc.sql("ALTER TABLE users_away RENAME TO users").update();
    }

    registered("an@example.com");
  }

  @Test
  void rejectsLargeFormBody() {
    // The CSRF filter reads form parameters before any controller runs.
    Browser browser = browser();
    Response response =
        browser.send(
            browser
                .request(REGISTER)
                .setHeader("Content-Type", "application/x-www-form-urlencoded")
                .POST(BodyPublishers.ofString("a=" + "x".repeat(20_000))));

    assertThat(response.status()).isBetween(400, 499);
    assertThat(response.code()).isEqualTo("MALFORMED_REQUEST");
  }

  @ParameterizedTest
  // Too large, and not valid form encoding.
  @CsvSource({"x,20000", "%zz,1"})
  @ExtendWith(OutputCaptureExtension.class)
  void rejectsBadFormBodyWithValidCsrfTokenWithoutStackTrace(
      String text, int count, CapturedOutput output) {
    Browser browser = browser();
    browser.get("/api/auth/csrf");
    Response response =
        browser.send(
            browser
                .request(REGISTER)
                .setHeader("Content-Type", "application/x-www-form-urlencoded")
                .header("X-XSRF-TOKEN", browser.cookies.get("XSRF-TOKEN"))
                .POST(BodyPublishers.ofString("a=" + text.repeat(count))));

    assertThat(response.status()).isBetween(400, 499);
    assertThat(response.code()).isEqualTo("MALFORMED_REQUEST");
    assertThat(output.getAll()).doesNotContain("Unexpected error", "\tat ");
  }

  @ParameterizedTest
  // Both ends of the two ranges of text-direction controls.
  @ValueSource(strings = {"\u202a", "\u202e", "\u2066", "\u2069"})
  void rejectsNameWithTextDirectionControls(String control) {
    var body =
        Map.of("name", "An" + control + "nimdA", "email", "an@example.com", "password", PASSWORD);

    assertThat(browser().post(REGISTER, body).errorFields()).containsExactly("name");
  }

  @ParameterizedTest
  // The neighbours of those ranges, and the zero-width joiners that some scripts need.
  @ValueSource(strings = {"\u2029", "\u202f", "\u2065", "\u206a", "\u200c", "\u200d"})
  void acceptsOtherSpecialCharactersInName(String character) {
    var body =
        Map.of("name", "A" + character + "n", "email", "an@example.com", "password", PASSWORD);

    assertThat(browser().post(REGISTER, body).status()).isEqualTo(201);
  }

  @ParameterizedTest
  // Zero-width space, word joiner, Hangul filler, soft hyphen, no-break space.
  @ValueSource(strings = {"\u200b", "\u2060\u200d", "\u3164", "\u00ad", "\u00a0", "..."})
  void rejectsNameWithoutLetterOrDigit(String name) {
    var body = Map.of("name", name, "email", "an@example.com", "password", PASSWORD);

    assertThat(browser().post(REGISTER, body).errorFields()).containsExactly("name");
  }

  @Test
  void acceptsNamesOfAnyScriptInComposedAndDecomposedForm() {
    String composed = Normalizer.normalize("Nguyễn Thị Ánh", Normalizer.Form.NFC);
    String decomposed = Normalizer.normalize(composed, Normalizer.Form.NFD);
    assertThat(decomposed).isNotEqualTo(composed);

    int i = 0;
    for (String name : List.of(composed, decomposed, "Đ", "李雷", "7")) {
      var body = Map.of("name", name, "email", i++ + "@example.com", "password", PASSWORD);
      Response response = browser().post(REGISTER, body);
      assertThat(response.status()).as(name).isEqualTo(201);
      assertThat(response.json().path("name").asString()).isEqualTo(name);
    }
  }

  @ParameterizedTest
  // Zero-width space, no-break space, Cyrillic a.
  @ValueSource(strings = {"a\u200bn@example.com", "an\u00a0@example.com", "\u0430n@example.com"})
  void rejectsEmailsOutsideVisibleAscii(String email) {
    assertThat(browser().post(REGISTER, account(email)).errorFields()).containsExactly("email");
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void logsNoHashWhenTheDatabaseRefusesARow(CapturedOutput output) {
    jdbc.sql("ALTER TABLE users ADD CONSTRAINT test_refuse_all CHECK (id < 0)").update();
    try {
      assertThat(browser().post(REGISTER, account("an@example.com")).status()).isEqualTo(500);
    } finally {
      jdbc.sql("ALTER TABLE users DROP CONSTRAINT test_refuse_all").update();
    }
    assertThat(output.getAll()).contains("test_refuse_all").doesNotContain("argon2id", PASSWORD);
  }
}
