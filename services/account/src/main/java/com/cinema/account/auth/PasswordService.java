package com.cinema.account.auth;

import com.cinema.account.auth.AttemptLimiter.Attempt;
import com.cinema.account.error.ApiError;
import com.cinema.account.error.ApiException;
import com.cinema.account.error.ErrorCode;
import com.cinema.account.user.Credentials;
import com.cinema.account.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
class PasswordService {

  private static final Logger log = LoggerFactory.getLogger(PasswordService.class);

  private final UserRepository users;
  private final PasswordEncoder passwordEncoder;
  private final AttemptLimiter limiter;

  PasswordService(UserRepository users, PasswordEncoder passwordEncoder, Clock clock) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
    this.limiter = new AttemptLimiter(5, Duration.ofMinutes(15), clock);
  }

  /** Also ends every session of the user, including the given one that asks for the change. */
  void change(long userId, PasswordChangeRequest request, String ownSessionId) {
    if (request.newPassword().equals(request.currentPassword())) {
      throw new ApiException(
          ErrorCode.VALIDATION_FAILED,
          new ApiError.Field("newPassword", "Mật khẩu mới phải khác mật khẩu hiện tại."));
    }
    Attempt attempt = limiter.acquire(userId);
    boolean wrong = false;
    try {
      String oldHash =
          users
              .findCredentialsById(userId)
              .map(Credentials::passwordHash)
              .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED));
      wrong = !passwordEncoder.matches(request.currentPassword(), oldHash);
      if (wrong) {
        log.warn("Wrong current password from user {}", userId);
        throw wrongPassword();
      }
      // Hashed before the transaction starts, so that it does not hold a database connection.
      String newHash = passwordEncoder.encode(request.newPassword());
      if (!users.replacePassword(userId, oldHash, newHash, ownSessionId)) {
        // Another change was faster, so the password that matched is no longer the current one.
        throw wrongPassword();
      }
      limiter.clear(userId);
      log.info("Changed the password of user {}", userId);
    } finally {
      // Only a password that was compared and found wrong stays counted.
      if (!wrong) {
        attempt.takeBack();
      }
    }
  }

  private static ApiException wrongPassword() {
    return new ApiException(
        ErrorCode.WRONG_PASSWORD,
        new ApiError.Field("currentPassword", ErrorCode.WRONG_PASSWORD.message()));
  }
}
