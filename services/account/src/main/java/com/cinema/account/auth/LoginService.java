package com.cinema.account.auth;

import com.cinema.account.auth.AttemptLimiter.Attempt;
import com.cinema.account.error.ApiException;
import com.cinema.account.error.ErrorCode;
import com.cinema.account.user.Credentials;
import com.cinema.account.user.User;
import com.cinema.account.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
class LoginService {

  private static final Logger log = LoggerFactory.getLogger(LoginService.class);
  private static final Duration WINDOW = Duration.ofMinutes(15);

  private record Account(String email, String address) {}

  private final UserRepository users;
  private final PasswordEncoder passwordEncoder;
  private final AttemptLimiter accountLimiter;
  private final AttemptLimiter addressLimiter;
  private final String unknownUserHash;

  LoginService(UserRepository users, PasswordEncoder passwordEncoder, Clock clock) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
    this.accountLimiter = new AttemptLimiter(5, WINDOW, clock);
    this.addressLimiter = new AttemptLimiter(50, WINDOW, clock);
    this.unknownUserHash = passwordEncoder.encode(UUID.randomUUID().toString());
  }

  User authenticate(String email, String password, String address) {
    var account = new Account(email, address);
    Attempt byAddress = addressLimiter.acquire(address);
    Attempt byAccount = null;
    boolean checked = false;
    try {
      byAccount = accountLimiter.acquire(account);
      Optional<User> user = findByCredentials(email, password);
      checked = true;
      if (user.isEmpty()) {
        // The email is left out: it is raw input, and people type passwords into that field.
        log.warn("Failed login from address {}", address);
        throw new ApiException(ErrorCode.BAD_CREDENTIALS);
      }
      accountLimiter.clear(account);
      return user.get();
    } finally {
      // Nothing was learned about the password, for example because the database is down.
      if (!checked) {
        byAddress.takeBack();
        if (byAccount != null) {
          byAccount.takeBack();
        }
      }
    }
  }

  private Optional<User> findByCredentials(String email, String password) {
    Optional<Credentials> found = users.findCredentialsByEmail(email);
    // Also hash for unknown emails, so that the response time does not reveal them.
    boolean matches =
        passwordEncoder.matches(
            password, found.map(Credentials::passwordHash).orElse(unknownUserHash));
    return matches ? found.map(Credentials::user) : Optional.empty();
  }
}
