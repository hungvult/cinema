package com.cinema.account.error;

import java.util.List;
import org.springframework.http.HttpStatusCode;

/** The one error format of the API. */
public record ApiError(String code, String message, List<Field> errors) {

  public record Field(String field, String message) {}

  static ApiError of(ErrorCode code, List<Field> errors) {
    return new ApiError(code.name(), code.message(), errors);
  }

  /** For errors raised by the framework, which only carry a status. */
  static ApiError of(HttpStatusCode status) {
    ErrorCode code =
        switch (status.value()) {
          case 401 -> ErrorCode.UNAUTHENTICATED;
          case 403 -> ErrorCode.FORBIDDEN;
          case 404 -> ErrorCode.NOT_FOUND;
          default ->
              status.is4xxClientError() ? ErrorCode.MALFORMED_REQUEST : ErrorCode.INTERNAL_ERROR;
        };
    return of(code, List.of());
  }
}
