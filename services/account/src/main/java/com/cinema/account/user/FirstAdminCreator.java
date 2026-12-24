package com.cinema.account.user;

import com.cinema.account.AccountProperties;
import com.cinema.account.error.ApiException;
import jakarta.validation.Validator;
import java.util.Locale;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;

/**
 * Creates the first admin from the settings when no admin exists. Settings that are present but
 * invalid stop the startup, even if an admin already exists. Runs after the migrations and before
 * the web server accepts requests.
 */
@Component
class FirstAdminCreator implements SmartInitializingSingleton {

  private static final Logger log = LoggerFactory.getLogger(FirstAdminCreator.class);

  private final AccountProperties.FirstAdmin settings;
  private final Validator validator;
  private final UserRepository users;
  private final UserService userService;

  FirstAdminCreator(
      AccountProperties properties,
      Validator validator,
      UserRepository users,
      UserService userService) {
    this.settings = properties.firstAdmin();
    this.validator = validator;
    this.users = users;
    this.userService = userService;
  }

  @Override
  public void afterSingletonsInstantiated() {
    if (settings.email().isBlank() && settings.password().isEmpty()) {
      return;
    }
    String name = settings.name().isBlank() ? "Quản trị viên" : settings.name();
    var request = new CreateUserRequest(name, settings.email(), settings.password());
    // Names the variable and the rule, never the value.
    String problems =
        validator.validate(request).stream()
            .map(v ->
                "ADMIN_%s: %s"
                    .formatted(
                        v.getPropertyPath().toString().toUpperCase(Locale.ROOT), v.getMessage()))
            .sorted()
            .collect(Collectors.joining(" "));
    if (!problems.isEmpty()) {
      throw new IllegalStateException("Invalid first admin settings. " + problems);
    }
    if (users.adminExists()) {
      return;
    }
    try {
      userService.create(request, Role.ADMIN);
    } catch (ApiException e) {
      throw new IllegalStateException(
          "Cannot create the first admin: ADMIN_EMAIL belongs to an existing account.", e);
    }
    log.info("Created the first admin account.");
  }
}
