package com.cinema.account.user;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** SecurityConfig limits everything under /api/admin to administrators. */
@RestController
@RequestMapping("/api/admin/users")
class AdminUserController {

  private static final Logger log = LoggerFactory.getLogger(AdminUserController.class);

  private final UserService userService;

  AdminUserController(UserService userService) {
    this.userService = userService;
  }

  @GetMapping
  UserPage list(
      @RequestParam(defaultValue = "0") @Min(value = 0, message = "Số trang không hợp lệ.")
          int page,
      @RequestParam(defaultValue = "20")
          @Min(value = 1, message = "Kích thước trang phải từ 1 đến 100.")
          @Max(value = 100, message = "Kích thước trang phải từ 1 đến 100.")
          int size) {
    return userService.page(page, size);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  UserResponse createStaff(
      @Valid @RequestBody CreateUserRequest body, Authentication authentication) {
    User staff = userService.create(body, Role.STAFF);
    log.info("Admin {} created staff account {}", authentication.getName(), staff.id());
    return UserResponse.of(staff);
  }
}
