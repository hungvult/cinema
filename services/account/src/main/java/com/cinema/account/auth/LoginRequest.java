package com.cinema.account.auth;

import com.cinema.account.user.CreateUserRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Only checks what is needed to look up the account; anything else is a failed login. */
record LoginRequest(
    @NotBlank(message = "Vui lòng nhập email.")
        @Size(max = 254, message = "Email không được dài quá 254 ký tự.")
        @Pattern(regexp = CreateUserRequest.PLAIN_TEXT, message = "Email chứa ký tự không hợp lệ.")
        String email,
    @NotEmpty(message = "Vui lòng nhập mật khẩu.")
        @Size(max = 128, message = "Mật khẩu không được dài quá 128 ký tự.")
        @Pattern(
            regexp = CreateUserRequest.PASSWORD_TEXT,
            message = "Mật khẩu chứa ký tự không hợp lệ.")
        String password) {

  LoginRequest {
    email = CreateUserRequest.normalizeEmail(email);
  }

  @Override
  public String toString() {
    return "LoginRequest[masked]";
  }
}
