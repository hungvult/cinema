package com.cinema.account;

import com.cinema.account.error.ErrorCode;
import com.cinema.account.error.RetryLaterException;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Limits how many passwords are hashed at once. Each Argon2 hash needs 19 MiB, so without a limit a
 * burst of logins exhausts the memory. Requests wait a short time for their turn, then get 503.
 *
 * <p>Hashing runs on platform threads. Requests use virtual threads, which share one carrier thread
 * per CPU core and are never interrupted by the scheduler, so hashing there would stop all others.
 */
class BoundedPasswordEncoder implements PasswordEncoder {

  private static final Duration RETRY_AFTER = Duration.ofSeconds(2);

  private final PasswordEncoder delegate;
  private final Semaphore permits;
  private final Duration maxWait;

  BoundedPasswordEncoder(PasswordEncoder delegate, int maxConcurrent, Duration maxWait) {
    this.delegate = delegate;
    this.permits = new Semaphore(maxConcurrent, true);
    this.maxWait = maxWait;
  }

  @Override
  public String encode(CharSequence rawPassword) {
    return withPermit(() -> delegate.encode(rawPassword));
  }

  @Override
  public boolean matches(CharSequence rawPassword, String encodedPassword) {
    return withPermit(() -> delegate.matches(rawPassword, encodedPassword));
  }

  @Override
  public boolean upgradeEncoding(String encodedPassword) {
    return delegate.upgradeEncoding(encodedPassword);
  }

  int freePermits() {
    return permits.availablePermits();
  }

  private <T> T withPermit(Supplier<T> work) {
    if (!acquirePermit()) {
      throw new RetryLaterException(ErrorCode.SERVICE_BUSY, RETRY_AFTER);
    }
    var task =
        new FutureTask<T>(() -> {
          try {
            return work.get();
          } finally {
            permits.release();
          }
        });
    try {
      Thread.ofPlatform().daemon().name("password-hash").start(task);
    } catch (Throwable e) {
      permits.release();
      throw e;
    }
    return resultOf(task);
  }

  private static <T> T resultOf(FutureTask<T> task) {
    try {
      return task.get();
    } catch (InterruptedException e) {
      // The hash still finishes, and frees its permit only then.
      Thread.currentThread().interrupt();
      throw new RetryLaterException(ErrorCode.SERVICE_BUSY, RETRY_AFTER);
    } catch (ExecutionException e) {
      switch (e.getCause()) {
        case RuntimeException cause -> throw cause;
        case Error cause -> throw cause;
        default -> throw new IllegalStateException(e.getCause());
      }
    }
  }

  private boolean acquirePermit() {
    try {
      return permits.tryAcquire(maxWait.toMillis(), TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
  }
}
