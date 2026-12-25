package com.cinema.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cinema.account.Browser.Response;
import com.cinema.account.error.ApiException;
import com.cinema.account.error.ErrorCode;
import com.cinema.account.user.UserRepository;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;
import org.springframework.transaction.support.TransactionTemplate;

class PasswordChangeTest extends IntegrationTest {

  private static final String CHANGE = "/api/auth/password";
  private static final String EMAIL = "an@example.com";
  private static final String OTHER_EMAIL = "binh@example.com";
  private static final String NEW = "brand new password";
  private static final String WRONG = "wrong password 123";

  @Autowired JdbcIndexedSessionRepository sessions;
  @Autowired UserRepository users;
  @Autowired TransactionTemplate transaction;

  @Test
  void changesThePassword() {
    Browser browser = registered(EMAIL);

    Response response = change(browser, PASSWORD, NEW);

    assertThat(response.status()).isEqualTo(204);
    assertThat(response.body()).isEmpty();
    assertThat(login(browser(), EMAIL, NEW).status()).isEqualTo(200);
    assertThat(login(browser(), EMAIL, PASSWORD).status()).isEqualTo(401);
  }

  @ParameterizedTest
  @ValueSource(strings = {"CUSTOMER", "STAFF", "ADMIN"})
  void worksForEveryRole(String role) {
    Browser browser = loggedInAs(role, EMAIL);

    assertThat(change(browser, PASSWORD, NEW).status()).isEqualTo(204);

    // The session that stays also keeps its permissions.
    assertThat(browser.get("/api/auth/me").json().path("role").asString()).isEqualTo(role);
    assertThat(browser.get("/api/admin/users").status())
        .isEqualTo(role.equals("ADMIN") ? 200 : 403);
  }

  @Test
  void keepsThisSessionAndEndsTheOthers() {
    Browser browser = registered(EMAIL);
    Browser secondDevice = loggedIn(EMAIL);
    Browser otherUser = registered(OTHER_EMAIL);
    assertThat(sessionsOf(EMAIL)).isEqualTo(2);
    assertThat(sessionsOf(OTHER_EMAIL)).isEqualTo(1);

    assertThat(change(browser, PASSWORD, NEW).status()).isEqualTo(204);

    assertThat(browser.get("/api/auth/me").status()).isEqualTo(200);
    assertThat(secondDevice.get("/api/auth/me").code()).isEqualTo("UNAUTHENTICATED");
    assertThat(otherUser.get("/api/auth/me").status()).isEqualTo(200);
    assertThat(sessionsOf(EMAIL)).isEqualTo(1);
    assertThat(sessionsOf(OTHER_EMAIL)).isEqualTo(1);
  }

  @Test
  void replacesTheHashOnlyTogetherWithAllSessions() {
    Browser browser = registered(EMAIL);
    loggedIn(EMAIL);
    String otherUsersSession = sessionId(registered(OTHER_EMAIL));
    long id = userId(EMAIL);
    String hash = users.findCredentialsById(id).orElseThrow().passwordHash();

    assertThat(users.replacePassword(id, "outdated", "new", sessionId(browser))).isFalse();
    assertThatThrownBy(() -> users.replacePassword(id, hash, "new", otherUsersSession))
        .isInstanceOfSatisfying(
            ApiException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.UNAUTHENTICATED));
    assertThat(users.findCredentialsById(id).orElseThrow().passwordHash()).isEqualTo(hash);
    assertThat(sessionsOf(EMAIL)).isEqualTo(2);

    assertThat(users.replacePassword(id, hash, "new", sessionId(browser))).isTrue();
    assertThat(users.findCredentialsById(id).orElseThrow().passwordHash()).isEqualTo("new");
    assertThat(sessionsOf(EMAIL)).isZero();
    assertThat(sessionsOf(OTHER_EMAIL)).isEqualTo(1);
  }

  @Test
  void replacesSessionIdAndCsrfToken() {
    Browser browser = registered(EMAIL);
    browser.get("/api/auth/csrf");
    String oldToken = browser.cookies.get("XSRF-TOKEN");
    Browser copy = browser();
    copy.cookies.putAll(browser.cookies);

    Response response = change(browser, PASSWORD, NEW);

    assertThat(response.setCookie("SESSION"))
        .contains("HttpOnly", "SameSite=Lax", "Secure", "Path=/");
    assertThat(browser.cookies.get("SESSION")).isNotEqualTo(copy.cookies.get("SESSION"));
    assertThat(copy.get("/api/auth/me").code()).isEqualTo("UNAUTHENTICATED");
    assertThat(response.setCookie("XSRF-TOKEN")).startsWith("XSRF-TOKEN=;");
    assertThat(browser.cookies).doesNotContainKey("XSRF-TOKEN");
    browser.get("/api/auth/csrf");
    assertThat(browser.cookies.get("XSRF-TOKEN")).isNotEqualTo(oldToken);
    assertThat(browser.post("/api/auth/logout", null).status()).isEqualTo(204);
  }

  @Test
  void slowerRequestCannotBringTheOldSessionIdBack() {
    Browser browser = registered(EMAIL);
    Browser copy = browser();
    copy.cookies.putAll(browser.cookies);
    // Another request of the same session, which reads it before the change and writes it after.
    Runnable restOfSlowRequest = startRequest(sessions, sessionId(browser));

    assertThat(change(browser, PASSWORD, NEW).status()).isEqualTo(204);
    restOfSlowRequest.run();

    assertThat(copy.get("/api/auth/me").code()).isEqualTo("UNAUTHENTICATED");
    assertThat(browser.get("/api/auth/me").status()).isEqualTo(200);
  }

  @Test
  void rejectsWrongCurrentPassword() {
    Browser browser = registered(EMAIL);
    Browser secondDevice = loggedIn(EMAIL);

    Response response = change(browser, WRONG, NEW);

    assertWrongPassword(response);
    assertThat(browser.get("/api/auth/me").status()).isEqualTo(200);
    assertThat(secondDevice.get("/api/auth/me").status()).isEqualTo(200);
    assertThat(login(browser(), EMAIL, PASSWORD).status()).isEqualTo(200);
    assertThat(login(browser(), EMAIL, NEW).status()).isEqualTo(401);
  }

  @Test
  void rejectsSamePassword() {
    Browser browser = registered(EMAIL);

    // More often than the limit, because this is no attempt to guess the password.
    for (int i = 0; i < 6; i++) {
      Response response = change(browser, PASSWORD, PASSWORD);

      assertThat(response.status()).isEqualTo(400);
      assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
      assertThat(response.errorFields()).containsExactly("newPassword");
    }
    assertThat(change(browser, PASSWORD, NEW).status()).isEqualTo(204);
  }

  static Stream<String> invalidNewPasswords() {
    return Stream.of(null, "", "a".repeat(11), "a".repeat(129), "nul \0 character");
  }

  @ParameterizedTest
  @MethodSource("invalidNewPasswords")
  void rejectsInvalidNewPassword(String newPassword) {
    Browser browser = registered(EMAIL);

    Response response = change(browser, PASSWORD, newPassword);

    assertThat(response.status()).isEqualTo(400);
    assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
    assertThat(response.errorFields()).containsExactly("newPassword");
    assertThat(login(browser(), EMAIL, PASSWORD).status()).isEqualTo(200);
  }

  @ParameterizedTest
  @ValueSource(ints = {12, 128})
  void acceptsShortestAndLongestNewPassword(int length) {
    Browser browser = registered(EMAIL);

    assertThat(change(browser, PASSWORD, "a".repeat(length)).status()).isEqualTo(204);
    assertThat(login(browser(), EMAIL, "a".repeat(length)).status()).isEqualTo(200);
  }

  @Test
  void reportsMissingFields() {
    Response response = registered(EMAIL).post(CHANGE, Map.of());

    assertThat(response.status()).isEqualTo(400);
    assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
    assertThat(response.errorFields()).containsExactlyInAnyOrder("currentPassword", "newPassword");
  }

  @Test
  void refusesGuests() {
    Response response = change(browser(), PASSWORD, NEW);

    assertThat(response.status()).isEqualTo(401);
    assertThat(response.code()).isEqualTo("UNAUTHENTICATED");
  }

  @Test
  void refusesMissingCsrfToken() {
    Browser browser = registered(EMAIL);

    Response response =
        browser.postWithoutCsrf(CHANGE, Map.of("currentPassword", PASSWORD, "newPassword", NEW));

    assertThat(response.status()).isEqualTo(403);
    assertThat(response.code()).isEqualTo("CSRF_INVALID");
    assertThat(login(browser(), EMAIL, PASSWORD).status()).isEqualTo(200);
  }

  @Test
  void blocksSixthWrongAttemptUntilWindowEnds() {
    Browser browser = registered(EMAIL);
    Browser secondDevice = loggedIn(EMAIL);
    Browser otherUser = registered(OTHER_EMAIL);
    for (int i = 0; i < 5; i++) {
      assertWrongPassword(change(browser, WRONG, NEW));
    }

    Response blocked = change(browser, PASSWORD, NEW);
    assertThat(blocked.status()).isEqualTo(429);
    assertThat(blocked.code()).isEqualTo("TOO_MANY_ATTEMPTS");
    assertThat(blocked.raw().headers().firstValue(HttpHeaders.RETRY_AFTER)).contains("900");
    // The limit belongs to the user, not to one session or address.
    assertThat(change(secondDevice, PASSWORD, NEW).status()).isEqualTo(429);
    assertThat(change(otherUser, PASSWORD, NEW).status()).isEqualTo(204);

    clock.advance(Duration.ofMinutes(15));
    assertThat(change(browser, PASSWORD, NEW).status()).isEqualTo(204);
  }

  @Test
  void successClearsEarlierFailures() {
    Browser browser = registered(EMAIL);
    String current = PASSWORD;
    for (String next : List.of(NEW, PASSWORD)) {
      for (int i = 0; i < 4; i++) {
        assertWrongPassword(change(browser, WRONG, next));
      }
      assertThat(change(browser, current, next).status()).isEqualTo(204);
      current = next;
    }
  }

  @Test
  void holdsLimitForParallelWrongAttempts() throws Exception {
    Browser browser = registered(EMAIL);
    browser.get("/api/auth/csrf");

    List<Response> responses = atTheSameTime(12, () -> change(browser, WRONG, NEW));

    assertThat(responses).filteredOn(r -> r.status() == 400).hasSize(5);
    assertThat(responses).filteredOn(r -> r.status() == 429).hasSize(7);
  }

  @Test
  void onlyOneOfTwoParallelChangesWins() throws Exception {
    Browser first = registered(EMAIL);
    Browser second = loggedIn(EMAIL);
    var newPasswords = List.of("first new password", "second new password");

    try (var executor = Executors.newFixedThreadPool(2)) {
      // Holding the row makes both compare the old password before either of them can replace it.
      List<Future<Response>> changes =
          transaction.execute(status -> {
            lockUser(EMAIL);
            var started =
                List.of(
                    executor.submit(() -> change(first, PASSWORD, newPasswords.get(0))),
                    executor.submit(() -> change(second, PASSWORD, newPasswords.get(1))));
            waitUntil(() -> blockedStatements() == 2);
            return started;
          });

      int winner = changes.get(0).get().status() == 204 ? 0 : 1;
      assertThat(changes.get(winner).get().status()).isEqualTo(204);
      assertWrongPassword(changes.get(1 - winner).get());
      assertThat(login(browser(), EMAIL, newPasswords.get(winner)).status()).isEqualTo(200);
      assertThat(login(browser(), EMAIL, newPasswords.get(1 - winner)).status()).isEqualTo(401);
      assertThat(List.of(first, second).get(winner).get("/api/auth/me").status()).isEqualTo(200);
      assertThat(List.of(first, second).get(1 - winner).get("/api/auth/me").status())
          .isEqualTo(401);
    }
  }

  @Test
  void refusesLoginWithTheOldPasswordDuringTheChange() throws Exception {
    registered(EMAIL);
    Browser browser = browser();

    Response response =
        loginDuringChange(
            browser,
            // The session is stored before the login looks at the password again. A change that
            // starts after that look therefore finds the session and ends it.
            () -> assertThat(sessionsOf(EMAIL)).isEqualTo(1));

    assertThat(response.status()).isEqualTo(401);
    assertThat(response.code()).isEqualTo("BAD_CREDENTIALS");
    assertThat(browser.cookies).doesNotContainKey("SESSION");
    assertThat(sessionsOf(EMAIL)).isZero();
  }

  @Test
  void refusedLoginDuringTheChangeLeavesNoSessionInABrowserThatHadOne() throws Exception {
    registered(EMAIL);
    Browser browser = registered(OTHER_EMAIL);
    Browser copy = browser();
    copy.cookies.putAll(browser.cookies);

    Response response = loginDuringChange(browser, () -> {});

    assertThat(response.code()).isEqualTo("BAD_CREDENTIALS");
    assertThat(browser.get("/api/auth/me").status()).isEqualTo(401);
    assertThat(copy.get("/api/auth/me").status()).isEqualTo(401);
    assertThat(jdbc.sql("SELECT count(*) FROM spring_session").query(Long.class).single()).isZero();
  }

  @Test
  void loginLeavesNoSessionWhenThePasswordCannotBeConfirmed() throws Exception {
    registered(EMAIL);
    Browser browser = browser();

    Response response =
        loginDuringChange(
            browser,
            () ->
                jdbc.sql("SELECT pg_cancel_backend(pid) FROM pg_locks WHERE NOT granted")
                    .query(Boolean.class)
                    .list());

    assertThat(response.code()).isEqualTo("INTERNAL_ERROR");
    assertThat(browser.cookies).doesNotContainKey("SESSION");
    assertThat(sessionsOf(EMAIL)).isZero();
  }

  @Test
  void logoutDuringTheChangeWins() throws Exception {
    Browser browser = registered(EMAIL);
    browser.get("/api/auth/csrf");
    Browser otherTab = browser();
    otherTab.cookies.putAll(browser.cookies);

    try (var executor = Executors.newSingleThreadExecutor()) {
      Future<Response> change =
          transaction.execute(status -> {
            lockUser(EMAIL);
            var started = executor.submit(() -> change(browser, PASSWORD, NEW));
            waitUntil(() -> blockedStatements() == 1);
            assertThat(otherTab.post("/api/auth/logout", null).status()).isEqualTo(204);
            return started;
          });

      assertThat(change.get().status()).isEqualTo(401);
      assertThat(change.get().code()).isEqualTo("UNAUTHENTICATED");
    }
    assertThat(sessionsOf(EMAIL)).isZero();
    assertThat(login(browser(), EMAIL, NEW).status()).isEqualTo(401);
    assertThat(login(browser(), EMAIL, PASSWORD).status()).isEqualTo(200);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void keepsTheOldPasswordWhenASessionCannotBeEnded(boolean ownSession) {
    Browser browser = registered(EMAIL);
    Browser secondDevice = loggedIn(EMAIL);
    jdbc.sql(
            """
            CREATE FUNCTION refuse_delete() RETURNS trigger LANGUAGE plpgsql
            AS 'BEGIN RAISE EXCEPTION ''refused''; END'
            """)
        .update();
    jdbc.sql(
            """
            CREATE TRIGGER refuse_delete BEFORE DELETE ON spring_session
            FOR EACH ROW WHEN (OLD.session_id = '%s') EXECUTE FUNCTION refuse_delete()
            """
                .formatted(sessionId(ownSession ? browser : secondDevice)))
        .update();
    try {
      // More often than the limit: such errors are not wrong attempts.
      for (int i = 0; i < 6; i++) {
        assertThat(change(browser, PASSWORD, NEW).code()).isEqualTo("INTERNAL_ERROR");
      }
    } finally {
      jdbc.sql("DROP FUNCTION refuse_delete CASCADE").update();
    }

    assertThat(login(browser(), EMAIL, NEW).status()).isEqualTo(401);
    assertThat(login(browser(), EMAIL, PASSWORD).status()).isEqualTo(200);
    assertThat(secondDevice.get("/api/auth/me").status()).isEqualTo(200);
    assertThat(change(browser, PASSWORD, NEW).status()).isEqualTo(204);
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void neverRevealsPasswordOrHash(CapturedOutput output) {
    Browser browser = registered(EMAIL);

    var responses =
        List.of(
            change(browser, WRONG, NEW),
            change(browser, PASSWORD, PASSWORD),
            change(browser, PASSWORD, NEW.repeat(10)),
            browser.postRaw(CHANGE, "{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":["),
            change(browser, PASSWORD, NEW));

    assertThat(responses).extracting(Response::status).containsExactly(400, 400, 400, 400, 204);
    assertThat(responses)
        .allSatisfy(r -> assertThat(r.body()).doesNotContain(PASSWORD, NEW, WRONG, "argon2id"));
    assertThat(output.getAll())
        .contains("Wrong current password from user " + userId(EMAIL))
        .contains("Changed the password of user " + userId(EMAIL))
        .doesNotContain(PASSWORD, NEW, WRONG, "argon2id");
  }

  private static Response change(Browser browser, String currentPassword, String newPassword) {
    var body = new HashMap<String, String>();
    body.put("currentPassword", currentPassword);
    body.put("newPassword", newPassword);
    return browser.post(CHANGE, body);
  }

  private static Response login(Browser browser, String email, String password) {
    return browser.post("/api/auth/login", credentials(email, password));
  }

  private Browser loggedIn(String email) {
    Browser browser = browser();
    assertThat(login(browser, email, PASSWORD).status()).isEqualTo(200);
    return browser;
  }

  private static void assertWrongPassword(Response response) {
    assertThat(response.status()).isEqualTo(400);
    assertThat(response.code()).isEqualTo("WRONG_PASSWORD");
    assertThat(response.errorFields()).containsExactly("currentPassword");
  }

  private long userId(String email) {
    return jdbc.sql("SELECT id FROM users WHERE email = ?").param(email).query(Long.class).single();
  }

  private void lockUser(String email) {
    jdbc.sql("SELECT id FROM users WHERE email = ? FOR UPDATE")
        .param(email)
        .query(Long.class)
        .single();
  }

  /** Counts by principal name, which has to be the user ID for the sessions to be found. */
  private long sessionsOf(String email) {
    return jdbc.sql("SELECT count(*) FROM spring_session WHERE principal_name = ?")
        .param(Long.toString(userId(email)))
        .query(Long.class)
        .single();
  }

  private static String sessionId(Browser browser) {
    byte[] id = Base64.getDecoder().decode(browser.cookies.get("SESSION"));
    return new String(id, StandardCharsets.UTF_8);
  }

  /** Reads the session as a request does; the returned action updates and saves it. */
  private static <S extends Session> Runnable startRequest(
      SessionRepository<S> sessions, String sessionId) {
    S session = sessions.findById(sessionId);
    return () -> {
      session.setLastAccessedTime(Instant.now());
      sessions.save(session);
    };
  }

  /**
   * Sends a login with the old password while a change is not committed yet. The given action runs
   * when the login has got as far as it can.
   */
  private Response loginDuringChange(Browser browser, Runnable beforeCommit) throws Exception {
    long id = userId(EMAIL);
    String hash = users.findCredentialsById(id).orElseThrow().passwordHash();
    String changingSession = sessionId(loggedIn(EMAIL));
    try (var executor = Executors.newSingleThreadExecutor()) {
      Future<Response> login =
          transaction.execute(status -> {
            assertThat(users.replacePassword(id, hash, "new", changingSession)).isTrue();
            var started = executor.submit(() -> login(browser, EMAIL, PASSWORD));
            waitUntil(() -> started.isDone() || blockedStatements() == 1);
            beforeCommit.run();
            return started;
          });
      return login.get();
    }
  }

  private long blockedStatements() {
    return jdbc.sql("SELECT count(*) FROM pg_locks WHERE NOT granted").query(Long.class).single();
  }

  private static void waitUntil(BooleanSupplier condition) {
    Instant deadline = Instant.now().plusSeconds(10);
    while (!condition.getAsBoolean()) {
      assertThat(Instant.now()).isBefore(deadline);
      try {
        Thread.sleep(10);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException(e);
      }
    }
  }
}
