package com.cinema.account.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cinema.account.MutableClock;
import com.cinema.account.error.ApiException;
import com.cinema.account.error.ErrorCode;
import com.cinema.account.error.RetryLaterException;
import com.cinema.account.user.CreateUserRequest;
import com.cinema.account.user.Role;
import com.cinema.account.user.User;
import com.cinema.account.user.UserResponse;
import com.cinema.account.user.UserService;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Which failed registrations use up the limit of 10 per address. */
class AuthControllerTest {

  private static final CreateUserRequest BODY =
      new CreateUserRequest("An", "an@example.com", "correct horse battery");

  private final UserService userService = mock();
  private final AuthController controller =
      new AuthController(userService, mock(), mock(), mock(), mock(), new MutableClock());

  @Test
  void busyHashingDoesNotUseUpRegistrations() {
    failElevenTimes(new RetryLaterException(ErrorCode.SERVICE_BUSY, Duration.ofSeconds(1)));

    doReturn(new User(1, "An", "an@example.com", Role.CUSTOMER, Instant.EPOCH))
        .when(userService)
        .create(any(), any());
    assertThat(register().id()).isEqualTo(1);
  }

  @Test
  void takenEmailsUseUpRegistrations() {
    var taken = new ApiException(ErrorCode.EMAIL_TAKEN);
    when(userService.create(any(), any())).thenThrow(taken);
    for (int i = 0; i < 10; i++) {
      assertThatThrownBy(this::register).isSameAs(taken);
    }

    assertThatThrownBy(this::register).isInstanceOf(TooManyAttemptsException.class);
  }

  private void failElevenTimes(RuntimeException error) {
    when(userService.create(any(), any())).thenThrow(error);
    for (int i = 0; i < 11; i++) {
      assertThatThrownBy(this::register).isSameAs(error);
    }
  }

  private UserResponse register() {
    return controller.register(BODY, new MockHttpServletRequest(), new MockHttpServletResponse());
  }
}
