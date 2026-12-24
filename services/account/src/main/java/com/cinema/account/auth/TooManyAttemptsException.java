package com.cinema.account.auth;

import com.cinema.account.error.ErrorCode;
import com.cinema.account.error.RetryLaterException;
import java.time.Duration;

class TooManyAttemptsException extends RetryLaterException {

  TooManyAttemptsException(Duration retryAfter) {
    super(ErrorCode.TOO_MANY_ATTEMPTS, retryAfter);
  }
}
