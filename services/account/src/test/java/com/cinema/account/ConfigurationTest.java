package com.cinema.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

/** Reads application.yaml alone, without the variables or .env of the machine running the test. */
class ConfigurationTest {

  @Test
  void isSafeWhenNothingIsSet() throws IOException {
    var environment = new MockEnvironment();
    new YamlPropertySourceLoader()
        .load("application", new ClassPathResource("application.yaml"))
        .forEach(environment.getPropertySources()::addLast);

    assertThat(environment.getProperty("account.cookie-secure")).isEqualTo("true");
    assertThat(environment.getProperty("server.address")).isEqualTo("127.0.0.1");
    assertThat(environment.getProperty("account.first-admin.password")).isEmpty();
  }
}
