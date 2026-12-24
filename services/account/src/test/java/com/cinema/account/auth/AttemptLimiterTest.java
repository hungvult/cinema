package com.cinema.account.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cinema.account.MutableClock;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AttemptLimiterTest {

  private final MutableClock clock = new MutableClock();
  private final AttemptLimiter limiter = new AttemptLimiter(2, Duration.ofMinutes(15), clock);

  @Test
  void countsAttemptsInASlidingWindow() {
    limiter.acquire("key");
    clock.advance(Duration.ofMinutes(10));
    limiter.acquire("key");

    assertThatThrownBy(() -> limiter.acquire("key"))
        .isInstanceOfSatisfying(
            TooManyAttemptsException.class,
            e -> assertThat(e.retryAfter()).isEqualTo(Duration.ofMinutes(5)));

    clock.advance(Duration.ofMinutes(5));
    assertThatCode(() -> limiter.acquire("key")).doesNotThrowAnyException();
    assertThatThrownBy(() -> limiter.acquire("key")).isInstanceOf(TooManyAttemptsException.class);
  }

  @Test
  void clearForgetsOnlyThatKey() {
    for (String key : new String[] {"a", "a", "b", "b"}) {
      limiter.acquire(key);
    }

    limiter.clear("a");

    assertThatCode(() -> limiter.acquire("a")).doesNotThrowAnyException();
    assertThatThrownBy(() -> limiter.acquire("b")).isInstanceOf(TooManyAttemptsException.class);
  }

  @Test
  void keepsBoundedNumberOfKeys() {
    for (int i = 0; i < AttemptLimiter.MAX_KEYS + 5_000; i++) {
      limiter.acquire(i);
    }

    assertThat(limiter.trackedKeys()).isLessThanOrEqualTo(AttemptLimiter.MAX_KEYS);
  }

  @Test
  void dropsKeysThatNoLongerCount() {
    limiter.acquire("a");
    limiter.acquire("b");
    assertThat(limiter.trackedKeys()).isEqualTo(2);

    clock.advance(Duration.ofMinutes(20));

    assertThat(limiter.trackedKeys()).isZero();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void letsExactlyTheLimitThroughWhenManyThreadsCompete(boolean virtual) throws Exception {
    var shared = new AttemptLimiter(50, Duration.ofMinutes(15), clock);
    var successes = new AtomicInteger();
    var refusals = new AtomicInteger();
    var start = new CountDownLatch(1);
    try (var executor =
        virtual ? Executors.newVirtualThreadPerTaskExecutor() : Executors.newFixedThreadPool(32)) {
      for (int thread = 0; thread < 32; thread++) {
        executor.submit(() -> {
          start.await();
          for (int i = 0; i < 100; i++) {
            try {
              shared.acquire("key");
              successes.incrementAndGet();
            } catch (TooManyAttemptsException e) {
              refusals.incrementAndGet();
            }
          }
          return null;
        });
      }
      start.countDown();
    }

    assertThat(successes).hasValue(50);
    assertThat(refusals).hasValue(3150);
  }

  @Test
  void takesBackOnlyOneAttempt() {
    var attempt = limiter.acquire("key");
    limiter.acquire("key");

    attempt.takeBack();

    assertThatCode(() -> limiter.acquire("key")).doesNotThrowAnyException();
    assertThatThrownBy(() -> limiter.acquire("key")).isInstanceOf(TooManyAttemptsException.class);
  }
}
