package com.cinema.account.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
class PasswordServiceTest {

  private static final long ID = 1;
  private static final String SESSION = "own-session";
  private static final Credentials CREDENTIALS =
      new Credentials(
          new User(ID, "An", "an@example.com", Role.CUSTOMER, Instant.EPOCH), "old-hash");
  private static final RetryLaterException BUSY =
      new RetryLaterException(ErrorCode.SERVICE_BUSY, Duration.ofSeconds(1));
  private static final DataAccessResourceFailureException DOWN =
      new DataAccessResourceFailureException("down");

  private final UserRepository users = mock();
  private final PasswordEncoder encoder = mock();
  private PasswordService service;

  @BeforeEach
  void createService() {
    everythingWorks();
    service = new PasswordService(users, encoder, new MutableClock());
    // One more wrong attempt is allowed, so an error that counts would be noticed.
    for (int i = 0; i < 4; i++) {
      assertFails("wrong", ErrorCode.WRONG_PASSWORD);
    }
  }

  @Test
  void busyHashingDoesNotCount() {
    when(encoder.matches(anyString(), anyString())).thenThrow(BUSY);
    assertFails("right", ErrorCode.SERVICE_BUSY);
    assertFails("wrong", ErrorCode.SERVICE_BUSY);
    everythingWorks();
    when(encoder.encode(any())).thenThrow(BUSY);
    assertFails("right", ErrorCode.SERVICE_BUSY);
    assertFails("right", ErrorCode.SERVICE_BUSY);

    assertOneAttemptIsLeft();
  }

  @Test
  void databaseErrorsDoNotCount() {
    when(users.findCredentialsById(ID)).thenThrow(DOWN);
    assertThatThrownBy(() -> change("wrong")).isSameAs(DOWN);
    assertThatThrownBy(() -> change("wrong")).isSameAs(DOWN);
    everythingWorks();
    when(users.replacePassword(ID, "old-hash", "new-hash", SESSION)).thenThrow(DOWN);
    assertThatThrownBy(() -> change("right")).isSameAs(DOWN);
    assertThatThrownBy(() -> change("right")).isSameAs(DOWN);

    assertOneAttemptIsLeft();
  }

  @Test
  void losingAgainstAnotherChangeDoesNotCount() {
    when(users.replacePassword(ID, "old-hash", "new-hash", SESSION)).thenReturn(false);
    assertFails("right", ErrorCode.WRONG_PASSWORD);
    assertFails("right", ErrorCode.WRONG_PASSWORD);

    assertOneAttemptIsLeft();
  }

  @Test
  void loggingOutDuringTheChangeDoesNotCount() {
    when(users.replacePassword(ID, "old-hash", "new-hash", SESSION))
        .thenThrow(new ApiException(ErrorCode.UNAUTHENTICATED));
    assertFails("right", ErrorCode.UNAUTHENTICATED);
    assertFails("right", ErrorCode.UNAUTHENTICATED);

    assertOneAttemptIsLeft();
  }

  @Test
  void deletedAccountIsUnauthenticated() {
    when(users.findCredentialsById(ID)).thenReturn(Optional.empty());

    assertFails("right", ErrorCode.UNAUTHENTICATED);

    verify(users, never()).replacePassword(anyLong(), any(), any(), any());
  }

  private void assertOneAttemptIsLeft() {
    everythingWorks();
    assertFails("wrong", ErrorCode.WRONG_PASSWORD);
    assertFails("right", ErrorCode.TOO_MANY_ATTEMPTS);
  }

  private void everythingWorks() {
    doReturn(Optional.of(CREDENTIALS)).when(users).findCredentialsById(ID);
    doReturn(true).when(users).replacePassword(ID, "old-hash", "new-hash", SESSION);
    doReturn(false).when(encoder).matches(anyString(), anyString());
    doReturn(true).when(encoder).matches("right", "old-hash");
    doReturn("new-hash").when(encoder).encode("new password");
  }

  private void change(String currentPassword) {
    service.change(ID, new PasswordChangeRequest(currentPassword, "new password"), SESSION);
  }

  private void assertFails(String currentPassword, ErrorCode code) {
    assertThatThrownBy(() -> change(currentPassword))
        .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(code));
  }
}
