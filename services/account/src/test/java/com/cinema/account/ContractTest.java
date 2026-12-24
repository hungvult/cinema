package com.cinema.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.cinema.account.Browser.Response;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** Promises of the API contract that the tests of the single features leave open. */
class ContractTest extends IntegrationTest {

  private static final String USERS = "/api/admin/users";

  @Test
  void refusesGuestsOnUnknownAdminPaths() {
    Response response = browser().get("/api/admin/missing");

    assertThat(response.status()).isEqualTo(401);
    assertThat(response.code()).isEqualTo("UNAUTHENTICATED");
  }

  @ParameterizedTest
  @ValueSource(strings = {"CUSTOMER", "STAFF"})
  void refusesOtherRolesOnUnknownAdminPaths(String role) {
    Response response = loggedInAs(role, "an@example.com").get("/api/admin/missing");

    assertThat(response.status()).isEqualTo(403);
    assertThat(response.code()).isEqualTo("FORBIDDEN");
  }

  @Test
  void loginAndStaffCreationAnswerWithTheWholeUser() {
    Browser admin = loggedInAs("ADMIN", "admin@example.com");

    Response created = admin.post(USERS, account("staff@example.com"));
    Browser staff = browser();
    Response loggedIn = staff.post("/api/auth/login", credentials("staff@example.com", PASSWORD));

    assertThat(created.json().propertyNames())
        .containsExactlyInAnyOrder("id", "name", "email", "role", "createdAt");
    assertThat(loggedIn.json()).isEqualTo(created.json());
    assertThat(staff.get("/api/auth/me").json()).isEqualTo(created.json());
  }

  @Test
  void registrationClearsTheCsrfTokenAndTheNextActionWorks() {
    Browser browser = registered("an@example.com");

    assertThat(browser.cookies).doesNotContainKey("XSRF-TOKEN");
    assertThat(browser.post("/api/auth/logout", null).status()).isEqualTo(204);
  }

  @Test
  void acceptsTheLargestPageSizeAndPagesPastTheEnd() {
    Browser admin = loggedInAs("ADMIN", "admin@example.com");

    Response largest = admin.get(USERS + "?size=100");
    assertThat(largest.status()).isEqualTo(200);
    assertThat(largest.json().path("size").asInt()).isEqualTo(100);
    assertThat(largest.json().path("items").size()).isEqualTo(1);

    Response pastTheEnd = admin.get(USERS + "?page=2147483647&size=100");
    assertThat(pastTheEnd.status()).isEqualTo(200);
    assertThat(pastTheEnd.json().path("items").isArray()).isTrue();
    assertThat(pastTheEnd.json().path("items").size()).isZero();
    assertThat(pastTheEnd.json().path("totalItems").asInt()).isEqualTo(1);
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void staffCreationNeverRevealsPasswordOrHash(CapturedOutput output) {
    Browser admin = loggedInAs("ADMIN", "admin@example.com");
    String tooLong = PASSWORD.repeat(10);

    var responses =
        List.of(
            admin.post(USERS, account("staff@example.com")),
            admin.post(USERS, account("staff@example.com")),
            admin.post(USERS, credentials("other@example.com", tooLong)));

    assertThat(responses).extracting(Response::status).containsExactly(201, 409, 400);
    assertThat(responses)
        .allSatisfy(r -> assertThat(r.body()).doesNotContain(PASSWORD, "argon2id"));
    assertThat(output.getAll()).doesNotContain(PASSWORD, "argon2id");
  }
}
