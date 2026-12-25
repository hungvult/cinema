package com.cinema.account;

import com.cinema.account.error.ApiException;
import com.cinema.account.error.ErrorCode;
import jakarta.servlet.DispatcherType;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.servlet.HandlerExceptionResolver;

@Configuration
class SecurityConfig {

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      CsrfTokenRepository csrfTokenRepository,
      SecurityContextRepository securityContextRepository,
      @Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors) {
    return http.authorizeHttpRequests(requests ->
            requests
                .dispatcherTypeMatchers(DispatcherType.ERROR)
                .permitAll()
                .requestMatchers(HttpMethod.GET, "/api/auth/csrf", "/actuator/health")
                .permitAll()
                .requestMatchers("/api/auth/register", "/api/auth/login")
                .permitAll()
                .requestMatchers("/api/auth/me", "/api/auth/logout", "/api/auth/password")
                .authenticated()
                .requestMatchers("/api/admin/**")
                .hasRole("ADMIN")
                .anyRequest()
                .denyAll())
        .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokenRepository))
        .securityContext(context -> context.securityContextRepository(securityContextRepository))
        // Otherwise every refused guest request would create a session.
        .requestCache(cache -> cache.disable())
        .logout(logout -> logout.disable())
        // Filters run before the controllers, so hand their errors to the same handler.
        .exceptionHandling(handling ->
            handling
                .authenticationEntryPoint((request, response, e) ->
                    errors.resolveException(
                        request, response, null, new ApiException(ErrorCode.UNAUTHENTICATED)))
                .accessDeniedHandler((request, response, e) ->
                    errors.resolveException(
                        request,
                        response,
                        null,
                        new ApiException(
                            e instanceof CsrfException
                                ? ErrorCode.CSRF_INVALID
                                : ErrorCode.FORBIDDEN))))
        .build();
  }

  @Bean
  CsrfTokenRepository csrfTokenRepository(AccountProperties properties) {
    var repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
    repository.setCookieCustomizer(
        cookie -> cookie.secure(properties.cookieSecure()).sameSite("Lax"));
    return repository;
  }

  @Bean
  SecurityContextRepository securityContextRepository() {
    return new HttpSessionSecurityContextRepository();
  }

  /** What must happen at login: a new session ID and a new CSRF token. */
  @Bean
  SessionAuthenticationStrategy sessionAuthenticationStrategy(
      CsrfTokenRepository csrfTokenRepository) {
    return new CompositeSessionAuthenticationStrategy(
        List.of(
            new ChangeSessionIdAuthenticationStrategy(),
            new CsrfAuthenticationStrategy(csrfTokenRepository)));
  }

  @Bean
  PasswordEncoder passwordEncoder() {
    // OWASP Password Storage Cheat Sheet, checked 2026-12: Argon2id, 19 MiB, 2 passes, 1 lane.
    var argon2id = new Argon2PasswordEncoder(16, 32, 1, 19_456, 2);
    return new BoundedPasswordEncoder(
        new DelegatingPasswordEncoder("argon2id", Map.of("argon2id", argon2id)),
        Runtime.getRuntime().availableProcessors(),
        Duration.ofSeconds(2));
  }
}
