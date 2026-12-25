package com.cinema.account.error;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
  VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Thông tin chưa hợp lệ, vui lòng kiểm tra lại."),
  MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "Yêu cầu không đúng định dạng."),
  UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Bạn cần đăng nhập để tiếp tục."),
  BAD_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Email hoặc mật khẩu không đúng."),
  WRONG_PASSWORD(HttpStatus.BAD_REQUEST, "Mật khẩu hiện tại không đúng."),
  FORBIDDEN(HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này."),
  CSRF_INVALID(HttpStatus.FORBIDDEN, "Phiên làm việc đã thay đổi, vui lòng thử lại."),
  NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy nội dung bạn yêu cầu."),
  EMAIL_TAKEN(HttpStatus.CONFLICT, "Email này đã được sử dụng."),
  TOO_MANY_ATTEMPTS(
      HttpStatus.TOO_MANY_REQUESTS, "Bạn đã thử quá nhiều lần, vui lòng thử lại sau."),
  SERVICE_BUSY(HttpStatus.SERVICE_UNAVAILABLE, "Hệ thống đang bận, vui lòng thử lại sau giây lát."),
  INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Hệ thống gặp sự cố, vui lòng thử lại sau.");

  private final HttpStatus status;
  private final String message;

  ErrorCode(HttpStatus status, String message) {
    this.status = status;
    this.message = message;
  }

  public HttpStatus status() {
    return status;
  }

  public String message() {
    return message;
  }
}
