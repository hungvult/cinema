package com.cinema.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.cinema.account.Browser.Response;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Runs the real server against a real PostgreSQL. All subclasses share one context. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(IntegrationTest.Config.class)
// Set explicitly so that a developer's own .env cannot change the result.
@TestPropertySource(
    properties = {
      "spring.datasource.password=unused",
      "account.cookie-secure=true",
      "account.first-admin.email=",
      "account.first-admin.password=",
      "account.first-admin.name="
    })
abstract class IntegrationTest {

  static final String PASSWORD = "correct horse battery";

  @TestConfiguration
  static class Config {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
      return new PostgreSQLContainer("postgres:18");
    }

    @Bean
    @Primary
    MutableClock testClock() {
      return new MutableClock();
    }
  }

  @LocalServerPort int port;
  @Autowired JdbcClient jdbc;
  @Autowired MutableClock clock;
  @Autowired Clock injectedClock;

  @BeforeEach
  void reset() {
    assertThat(injectedClock).isSameAs(clock);
    jdbc.sql("TRUNCATE users, spring_session CASCADE").update();
    // Longer than any rate limit window, so earlier tests cannot use up the limits.
    clock.advance(Duration.ofHours(2));
  }

  Browser browser() {
    return browserAt("127.0.0.1");
  }

  Browser browserAt(String localAddress) {
    return new Browser(port, localAddress);
  }

  static Map<String, Object> account(String email) {
    return Map.of("name", "An", "email", email, "password", PASSWORD);
  }

  static Map<String, Object> credentials(String email, String password) {
    return Map.of("email", email, "password", password);
  }

  Browser registered(String email) {
    Browser browser = browser();
    assertThat(browser.post("/api/auth/register", account(email)).status()).isEqualTo(201);
    return browser;
  }

  Browser loggedInAs(String role, String email) {
    registered(email);
    jdbc.sql("UPDATE users SET role = ? WHERE email = ?").params(role, email).update();
    Browser browser = browser();
    assertThat(browser.post("/api/auth/login", credentials(email, PASSWORD)).status())
        .isEqualTo(200);
    return browser;
  }

  /** Runs the call in several threads that start together. */
  static List<Response> atTheSameTime(int count, Callable<Response> call) throws Exception {
    CyclicBarrier barrier = new CyclicBarrier(count);
    try (var executor = Executors.newFixedThreadPool(count)) {
      var futures =
          IntStream.range(0, count)
              .mapToObj(i ->
                  executor.submit(() -> {
                    barrier.await();
                    return call.call();
                  }))
              .toList();
      var responses = new ArrayList<Response>();
      for (var future : futures) {
        responses.add(future.get());
      }
      return responses;
    }
  }
}
