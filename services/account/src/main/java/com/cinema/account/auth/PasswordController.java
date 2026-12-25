package com.cinema.account.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth/password")
class PasswordController {

  private final PasswordService passwordService;
  private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
  private final SecurityContextRepository securityContextRepository;

  PasswordController(
      PasswordService passwordService,
      SessionAuthenticationStrategy sessionAuthenticationStrategy,
      SecurityContextRepository securityContextRepository) {
    this.passwordService = passwordService;
    this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
    this.securityContextRepository = securityContextRepository;
  }

  @PostMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void change(
      @Valid @RequestBody PasswordChangeRequest body,
      @AuthenticationPrincipal SessionUser sessionUser,
      Authentication authentication,
      HttpServletRequest request,
      HttpServletResponse response) {
    HttpSession session = request.getSession();
    passwordService.change(sessionUser.id(), body, session.getId());
    // Already deleted together with the user's other sessions; this makes the request forget it, so
    // that a new one is started below.
    session.invalidate();
    sessionAuthenticationStrategy.onAuthentication(authentication, request, response);
    securityContextRepository.saveContext(SecurityContextHolder.getContext(), request, response);
  }
}
