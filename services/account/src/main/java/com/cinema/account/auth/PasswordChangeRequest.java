package com.cinema.account.auth;

import com.cinema.account.user.CreateUserRequest;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The current password is checked as at login, the new one as at registration. */
record PasswordChangeRequest(
    @NotEmpty(message = "Vui lòng nhập mật khẩu hiện tại.")
        @Size(max = 128, message = "Mật khẩu không được dài quá 128 ký tự.")
        @Pattern(
            regexp = CreateUserRequest.PASSWORD_TEXT,
            message = "Mật khẩu chứa ký tự không hợp lệ.")
        String currentPassword,
    @NotNull(message = "Vui lòng nhập mật khẩu.")
        @Size(min = 12, max = 128, message = "Mật khẩu phải có từ 12 đến 128 ký tự.")
        @Pattern(
            regexp = CreateUserRequest.PASSWORD_TEXT,
            message = "Mật khẩu chứa ký tự không hợp lệ.")
        String newPassword) {

  @Override
  public String toString() {
    return "PasswordChangeRequest[masked]";
  }
}
