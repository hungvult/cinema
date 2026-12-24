package com.cinema.account.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;

public record CreateUserRequest(
    @NotBlank(message = "Vui lòng nhập họ tên.")
        @Size(max = 100, message = "Họ tên không được dài quá 100 ký tự.")
        @Pattern(regexp = NAME_TEXT, message = "Họ tên chứa ký tự không hợp lệ.")
        @Pattern(
            regexp = EMPTY_OR_READABLE,
            message = "Họ tên phải có ít nhất một chữ cái hoặc chữ số.")
        String name,
    @NotBlank(message = "Vui lòng nhập email.")
        @Size(max = 254, message = "Email không được dài quá 254 ký tự.")
        @Email(message = "Email không đúng định dạng.")
        @Pattern(regexp = VISIBLE_ASCII, message = "Email chứa ký tự không hợp lệ.")
        String email,
    @NotNull(message = "Vui lòng nhập mật khẩu.")
        @Size(min = 12, max = 128, message = "Mật khẩu phải có từ 12 đến 128 ký tự.")
        @Pattern(regexp = PASSWORD_TEXT, message = "Mật khẩu chứa ký tự không hợp lệ.")
        String password) {

  /** No control characters and no broken Unicode, which PostgreSQL cannot store. */
  public static final String PLAIN_TEXT = "[^\\p{Cc}\\p{Cs}]*";

  /** Also without text-direction controls, which can make a name display as another one. */
  private static final String NAME_TEXT = "[^\\p{Cc}\\p{Cs}\\u202A-\\u202E\\u2066-\\u2069]*";

  /**
   * At least one letter or digit of any script. The Hangul fillers are excluded: Unicode calls them
   * letters, but they are invisible. Empty text has its own message.
   */
  private static final String EMPTY_OR_READABLE =
      "(?s)|.*[\\p{L}\\p{N}&&[^\\u115F\\u1160\\u3164\\uFFA0]].*";

  /** Keeps out lookalike and invisible characters, which allow two emails that look the same. */
  private static final String VISIBLE_ASCII = "[\\x21-\\x7E]*";

  public static final String PASSWORD_TEXT = "[^\\x00\\p{Cs}]*";

  public CreateUserRequest {
    name = name == null ? null : name.strip();
    email = normalizeEmail(email);
  }

  /** The form in which emails are stored and compared. */
  public static String normalizeEmail(String email) {
    return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
  }

  @Override
  public String toString() {
    return "CreateUserRequest[masked]";
  }
}
