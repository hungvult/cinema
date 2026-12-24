package com.cinema.account.error;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.TreeMap;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

  @ExceptionHandler
  ResponseEntity<Object> handle(ApiException e) {
    return respond(e.code(), e.errors(), new HttpHeaders());
  }

  @ExceptionHandler
  ResponseEntity<Object> handle(RetryLaterException e, HttpServletRequest request) {
    log.warn("{} for address {}", e.code(), request.getRemoteAddr());
    // Rounded up, so that a client waiting this long is always let through.
    long seconds = e.retryAfter().plusMillis(999).toSeconds();
    var headers = new HttpHeaders();
    headers.set(HttpHeaders.RETRY_AFTER, Long.toString(seconds));
    return respond(e.code(), e.errors(), headers);
  }

  /** Tomcat could not read the form parameters, for example because the body is too large. */
  @ExceptionHandler
  ResponseEntity<Object> handle(InvalidParameterException e) {
    return respond(ErrorCode.MALFORMED_REQUEST, List.of(), new HttpHeaders());
  }

  @ExceptionHandler
  ResponseEntity<Object> handle(Exception e) {
    log.error("Unexpected error", e);
    return respond(ErrorCode.INTERNAL_ERROR, List.of(), new HttpHeaders());
  }

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException e,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    // One message per field is enough for a form.
    var messages = new TreeMap<String, String>();
    for (FieldError error : e.getFieldErrors()) {
      messages.putIfAbsent(error.getField(), error.getDefaultMessage());
    }
    return invalid(
        messages.entrySet().stream()
            .map(entry -> new ApiError.Field(entry.getKey(), entry.getValue()))
            .toList());
  }

  @Override
  protected ResponseEntity<Object> handleHandlerMethodValidationException(
      HandlerMethodValidationException e,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    return invalid(
        e.getParameterValidationResults().stream()
            .map(result ->
                new ApiError.Field(
                    result.getMethodParameter().getParameterName(),
                    result.getResolvableErrors().getFirst().getDefaultMessage()))
            .toList());
  }

  @Override
  protected ResponseEntity<Object> handleTypeMismatch(
      TypeMismatchException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    if (e instanceof MethodArgumentTypeMismatchException mismatch) {
      return invalid(List.of(new ApiError.Field(mismatch.getName(), "Giá trị không hợp lệ.")));
    }
    return super.handleTypeMismatch(e, headers, status, request);
  }

  /** Every other Spring MVC error ends up here. */
  @Override
  protected ResponseEntity<Object> handleExceptionInternal(
      Exception e, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    if (status.is5xxServerError()) {
      log.error("Unexpected error", e);
    }
    return json(status, headers, ApiError.of(status));
  }

  private static ResponseEntity<Object> invalid(List<ApiError.Field> errors) {
    return respond(ErrorCode.VALIDATION_FAILED, errors, new HttpHeaders());
  }

  private static ResponseEntity<Object> respond(
      ErrorCode code, List<ApiError.Field> errors, HttpHeaders headers) {
    return json(code.status(), headers, ApiError.of(code, errors));
  }

  private static ResponseEntity<Object> json(
      HttpStatusCode status, HttpHeaders headers, ApiError error) {
    return ResponseEntity.status(status)
        .headers(headers)
        .contentType(MediaType.APPLICATION_JSON)
        .body(error);
  }
}
