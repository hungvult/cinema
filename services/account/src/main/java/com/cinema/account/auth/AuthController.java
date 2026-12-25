package com.cinema.account.auth;

import com.cinema.account.auth.AttemptLimiter.Attempt;
import com.cinema.account.error.ApiException;
import com.cinema.account.error.ErrorCode;
import com.cinema.account.user.CreateUserRequest;
import com.cinema.account.user.Credentials;
import com.cinema.account.user.Role;
import com.cinema.account.user.User;
import com.cinema.account.user.UserResponse;
import com.cinema.account.user.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
class AuthController {

  private final UserService userService;
  private final LoginService loginService;
  private final SecurityContextRepository securityContextRepository;
  private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
  private final CsrfTokenRepository csrfTokenRepository;
  private final AttemptLimiter registrationLimiter;

  AuthController(
      UserService userService,
      LoginService loginService,
      SecurityContextRepository securityContextRepository,
      SessionAuthenticationStrategy sessionAuthenticationStrategy,
      CsrfTokenRepository csrfTokenRepository,
      Clock clock) {
    this.userService = userService;
    this.loginService = loginService;
    this.securityContextRepository = securityContextRepository;
    this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
    this.csrfTokenRepository = csrfTokenRepository;
    this.registrationLimiter = new AttemptLimiter(10, Duration.ofHours(1), clock);
  }

  @GetMapping("/csrf")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void csrf(CsrfToken token) {
    // The token is created, and its cookie written, only when it is read.
    token.getToken();
  }

  @PostMapping("/register")
  @ResponseStatus(HttpStatus.CREATED)
  UserResponse register(
      @Valid @RequestBody CreateUserRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    Attempt attempt = registrationLimiter.acquire(request.getRemoteAddr());
    User user;
    boolean counts = false;
    try {
      user = userService.create(body, Role.CUSTOMER);
      counts = true;
    } catch (ApiException e) {
      // A taken email counts, because it tells the client which emails have an account.
      counts = e.code() == ErrorCode.EMAIL_TAKEN;
      throw e;
    } finally {
      // Server errors must not use up the registrations of an address.
      if (!counts) {
        attempt.takeBack();
      }
    }
    startSession(user, request, response);
    return UserResponse.of(user);
  }

  @PostMapping("/login")
  UserResponse login(
      @Valid @RequestBody LoginRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    Credentials credentials =
        loginService.authenticate(body.email(), body.password(), request.getRemoteAddr());
    startSession(credentials.user(), request, response);
    boolean valid = false;
    try {
      valid = loginService.isStillValid(credentials);
    } finally {
      // Also when the check itself fails.
      if (!valid) {
        new SecurityContextLogoutHandler().logout(request, response, null);
      }
    }
    if (!valid) {
      throw new ApiException(ErrorCode.BAD_CREDENTIALS);
    }
    return UserResponse.of(credentials.user());
  }

  @PostMapping("/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void logout(HttpServletRequest request, HttpServletResponse response) {
    new SecurityContextLogoutHandler().logout(request, response, null);
    csrfTokenRepository.saveToken(null, request, response);
  }

  @GetMapping("/me")
  UserResponse me(@AuthenticationPrincipal SessionUser sessionUser) {
    return userService
        .find(sessionUser.id())
        .map(UserResponse::of)
        .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED));
  }

  private void startSession(User user, HttpServletRequest request, HttpServletResponse response) {
    var authentication =
        UsernamePasswordAuthenticationToken.authenticated(
            new SessionUser(user.id()),
            null,
            List.of(new SimpleGrantedAuthority("ROLE_" + user.role())));
    sessionAuthenticationStrategy.onAuthentication(authentication, request, response);
    var context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(authentication);
    SecurityContextHolder.setContext(context);
    securityContextRepository.saveContext(context, request, response);
  }
}
