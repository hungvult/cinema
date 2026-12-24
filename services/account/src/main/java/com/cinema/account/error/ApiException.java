package com.cinema.account.error;

import java.util.List;

/** Ends the request with the given error code. */
public class ApiException extends RuntimeException {

  private final ErrorCode code;
  private final transient List<ApiError.Field> errors;

  public ApiException(ErrorCode code, ApiError.Field... errors) {
    super(code.name());
    this.code = code;
    this.errors = List.of(errors);
  }

  public ErrorCode code() {
    return code;
  }

  public List<ApiError.Field> errors() {
    return errors;
  }
}
