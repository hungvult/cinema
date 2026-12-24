package com.cinema.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;

/** Starts further copies of the service against the shared database. */
class FirstAdminTest extends IntegrationTest {

  @Autowired JdbcConnectionDetails database;
  private final List<String> adminsWhenServerStarted = new ArrayList<>();

  @Test
  void createsAdminBeforeTheServerAcceptsRequests() {
    start("first@example.com", PASSWORD, "");

    assertThat(adminsWhenServerStarted).containsExactly("first@example.com");
  }

  @Test
  void createsAdminOnlyWhenNoneExists() {
    start("First@Example.com", PASSWORD, "Quản Trị");
    start("second@example.com", PASSWORD, "");

    assertThat(emailsOfAdmins()).containsExactly("first@example.com");
    Browser browser = browser();
    assertThat(
            browser
                .post("/api/auth/login", credentials("first@example.com", PASSWORD))
                .json()
                .path("name")
                .asString())
        .isEqualTo("Quản Trị");
    assertThat(browser.get("/api/admin/users").status()).isEqualTo(200);
  }

  @Test
  void createsNoneWithoutSettings() {
    start("", "", "");

    assertThat(emailsOfAdmins()).isEmpty();
  }

  @Test
  void usesDefaultNameWhenNoneIsGiven() {
    start("first@example.com", PASSWORD, "");

    assertThat(jdbc.sql("SELECT name FROM users").query(String.class).single()).isNotBlank();
  }

  @Test
  void stopsStartupWhenPasswordIsTooShort() {
    assertThatThrownBy(() -> start("first@example.com", "only-eleven", ""))
        .hasStackTraceContaining("ADMIN_PASSWORD")
        .hasStackTraceContaining("12")
        .satisfies(e -> assertThat(e.toString()).doesNotContain("only-eleven"));

    assertThat(emailsOfAdmins()).isEmpty();
  }

  @Test
  void stopsStartupWhenOnlyOneSettingIsGiven() {
    assertThatThrownBy(() -> start("first@example.com", "", ""))
        .hasStackTraceContaining("ADMIN_PASSWORD");
    assertThatThrownBy(() -> start("", PASSWORD, "")).hasStackTraceContaining("ADMIN_EMAIL");
  }

  @Test
  void stopsStartupWhenEmailBelongsToAnotherAccount() {
    registered("an@example.com");

    assertThatThrownBy(() -> start("an@example.com", PASSWORD, ""))
        .hasStackTraceContaining("ADMIN_EMAIL");
  }

  private void start(String email, String password, String name) {
    new SpringApplicationBuilder(AccountApplication.class)
        .listeners(
            (ApplicationListener<WebServerInitializedEvent>)
                event -> adminsWhenServerStarted.addAll(emailsOfAdmins()))
        .run(
            "--server.port=0",
            "--spring.datasource.url=" + database.getJdbcUrl(),
            "--spring.datasource.username=" + database.getUsername(),
            "--spring.datasource.password=" + database.getPassword(),
            "--account.cookie-secure=true",
            "--account.first-admin.email=" + email,
            "--account.first-admin.password=" + password,
            "--account.first-admin.name=" + name)
        .close();
  }

  private List<String> emailsOfAdmins() {
    return jdbc.sql("SELECT email FROM users WHERE role = 'ADMIN'").query(String.class).list();
  }
}
