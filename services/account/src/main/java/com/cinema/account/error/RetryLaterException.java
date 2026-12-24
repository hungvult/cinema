package com.cinema.account.error;

import java.time.Duration;

/** Refuses the request for now and tells the client how long to wait. */
public class RetryLaterException extends ApiException {

  private final Duration retryAfter;

  public RetryLaterException(ErrorCode code, Duration retryAfter) {
    super(code);
    this.retryAfter = retryAfter;
  }

  public Duration retryAfter() {
    return retryAfter;
  }
}
