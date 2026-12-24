package com.cinema.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.cinema.account.Browser.Response;
import java.util.HashMap;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

class AdminUsersTest extends IntegrationTest {

  private static final String USERS = "/api/admin/users";

  private Browser admin;

  @BeforeEach
  void logInAsAdmin() {
    admin = loggedInAs("ADMIN", "admin@example.com");
    admin.get("/api/auth/csrf");
  }

  @Test
  void createsStaffWhoCanLogIn() {
    var body = new HashMap<>(account("Staff@Example.com"));
    body.put("role", "ADMIN");

    Response created = admin.post(USERS, body);

    assertThat(created.status()).isEqualTo(201);
    assertThat(created.json().path("role").asString()).isEqualTo("STAFF");
    assertThat(
            browser()
                .post("/api/auth/login", credentials("staff@example.com", PASSWORD))
                .json()
                .path("role")
                .asString())
        .isEqualTo("STAFF");
    // The admin stays logged in as themselves.
    assertThat(admin.get("/api/auth/me").json().path("email").asString())
        .isEqualTo("admin@example.com");
  }

  @Test
  void rejectsUsedEmailAndInvalidInput() {
    Response taken = admin.post(USERS, account("ADMIN@example.com"));
    assertThat(taken.status()).isEqualTo(409);
    assertThat(taken.code()).isEqualTo("EMAIL_TAKEN");
    assertThat(taken.errorFields()).containsExactly("email");

    Response invalid = admin.post(USERS, credentials("b@example.com", "short"));
    assertThat(invalid.status()).isEqualTo(400);
    assertThat(invalid.errorFields()).containsExactlyInAnyOrder("name", "password");
  }

  @Test
  void listsPagesNewestFirst() {
    registered("b@example.com");
    registered("c@example.com");

    Response first = admin.get(USERS + "?page=0&size=2");
    assertThat(first.status()).isEqualTo(200);
    assertThat(emails(first)).containsExactly("c@example.com", "b@example.com");
    assertThat(first.json().path("page").asInt()).isZero();
    assertThat(first.json().path("size").asInt()).isEqualTo(2);
    assertThat(first.json().path("totalItems").asInt()).isEqualTo(3);
    assertThat(first.json().path("totalPages").asInt()).isEqualTo(2);
    assertThat(first.json().path("items").path(0).propertyNames())
        .containsExactlyInAnyOrder("id", "name", "email", "role", "createdAt");

    assertThat(emails(admin.get(USERS + "?page=1&size=2"))).containsExactly("admin@example.com");
    assertThat(emails(admin.get(USERS + "?page=2147483647&size=100"))).isEmpty();
    assertThat(admin.get(USERS).json().path("size").asInt()).isEqualTo(20);
  }

  @ParameterizedTest
  @CsvSource({
    "page=-1,page",
    "size=0,size",
    "size=101,size",
    "page=abc,page",
    "size=99999999999,size"
  })
  void rejectsInvalidPaging(String query, String field) {
    Response response = admin.get(USERS + "?" + query);

    assertThat(response.status()).isEqualTo(400);
    assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
    assertThat(response.errorFields()).containsExactly(field);
  }

  private static List<String> emails(Response response) {
    return response
        .json()
        .path("items")
        .valueStream()
        .map(u -> u.path("email").asString())
        .toList();
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void logsWhoCreatedAStaffAccount(CapturedOutput output) {
    long adminId = admin.get("/api/auth/me").json().path("id").asLong();

    long staffId = admin.post(USERS, account("staff@example.com")).json().path("id").asLong();

    assertThat(output.getOut()).contains("Admin " + adminId + " created staff account " + staffId);
  }
}
