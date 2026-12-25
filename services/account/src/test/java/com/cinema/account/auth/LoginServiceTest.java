package com.cinema.account.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cinema.account.MutableClock;
import com.cinema.account.error.ApiException;
import com.cinema.account.error.ErrorCode;
import com.cinema.account.error.RetryLaterException;
import com.cinema.account.user.Credentials;
import com.cinema.account.user.Role;
import com.cinema.account.user.User;
import com.cinema.account.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Failures of the database and of the hashing are hard to cause for real, so they are mocked. */
class LoginServiceTest {

  private static final String EMAIL = "an@example.com";
  private static final String ADDRESS = "192.0.2.1";
  private static final User USER = new User(1, "An", EMAIL, Role.CUSTOMER, Instant.EPOCH);

  private final UserRepository users = mock();
  private final PasswordEncoder encoder = mock();
  private LoginService service;

  @BeforeEach
  void createService() {
    when(encoder.encode(any())).thenReturn("unknown-user-hash");
    when(encoder.matches("right", "hash")).thenReturn(true);
    when(users.findCredentialsByEmail(EMAIL))
        .thenReturn(Optional.of(new Credentials(USER, "hash")));
    service = new LoginService(users, encoder, new MutableClock());
  }

  @Test
  void hashesThePasswordForUnknownEmailsToo() {
    when(users.findCredentialsByEmail("nobody@example.com")).thenReturn(Optional.empty());

    assertFails("nobody@example.com", "guess", ErrorCode.BAD_CREDENTIALS);

    verify(encoder).matches("guess", "unknown-user-hash");
  }

  @Test
  void neverAcceptsAnUnknownEmailEvenIfTheHashMatches() {
    when(users.findCredentialsByEmail("nobody@example.com")).thenReturn(Optional.empty());
    when(encoder.matches("guess", "unknown-user-hash")).thenReturn(true);

    assertFails("nobody@example.com", "guess", ErrorCode.BAD_CREDENTIALS);
  }

  @Test
  void databaseErrorsDoNotCountAsFailures() {
    when(users.findCredentialsByEmail(EMAIL))
        .thenThrow(new DataAccessResourceFailureException("down"));
    // More than the limit per email and the limit per address.
    for (int i = 0; i < 60; i++) {
      assertThatThrownBy(() -> service.authenticate(EMAIL, "right", ADDRESS))
          .isInstanceOf(DataAccessResourceFailureException.class);
    }

    mockUserFound();
    assertThat(service.authenticate(EMAIL, "right", ADDRESS))
        .isEqualTo(new Credentials(USER, "hash"));
  }

  @Test
  void busyHashingDoesNotCountAndKeepsEarlierFailures() {
    for (int i = 0; i < 4; i++) {
      assertFails(EMAIL, "wrong", ErrorCode.BAD_CREDENTIALS);
    }
    when(encoder.matches(anyString(), eq("hash")))
        .thenThrow(new RetryLaterException(ErrorCode.SERVICE_BUSY, Duration.ofSeconds(1)));
    for (int i = 0; i < 60; i++) {
      assertFails(EMAIL, "wrong", ErrorCode.SERVICE_BUSY);
    }

    doReturn(false).when(encoder).matches("wrong", "hash");
    assertFails(EMAIL, "wrong", ErrorCode.BAD_CREDENTIALS);
    assertFails(EMAIL, "wrong", ErrorCode.TOO_MANY_ATTEMPTS);
  }

  private void mockUserFound() {
    doReturn(Optional.of(new Credentials(USER, "hash"))).when(users).findCredentialsByEmail(EMAIL);
  }

  private void assertFails(String email, String password, ErrorCode code) {
    assertThatThrownBy(() -> service.authenticate(email, password, ADDRESS))
        .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(code));
  }
}
