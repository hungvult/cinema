package com.cinema.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cinema.account.error.ErrorCode;
import com.cinema.account.error.RetryLaterException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

class BoundedPasswordEncoderTest {

  private final CountDownLatch started = new CountDownLatch(2);
  private final CountDownLatch finish = new CountDownLatch(1);

  /** Hashes "slow" until the test lets it finish. */
  private final PasswordEncoder slow =
      new PasswordEncoder() {
        @Override
        public String encode(CharSequence password) {
          work(password);
          return "hash";
        }

        @Override
        public boolean matches(CharSequence password, String hash) {
          work(password);
          return true;
        }

        private void work(CharSequence password) {
          if (password.equals("broken")) {
            throw new IllegalStateException();
          }
          if (password.equals("slow")) {
            started.countDown();
            await(finish);
          }
        }
      };

  private final PasswordEncoder encoder =
      new BoundedPasswordEncoder(slow, 2, Duration.ofMillis(50));

  @Test
  void refusesWorkBeyondTheLimitSharedByEncodeAndMatches() throws Exception {
    try (var executor = Executors.newFixedThreadPool(2)) {
      var encoding = executor.submit(() -> encoder.encode("slow"));
      var matching = executor.submit(() -> encoder.matches("slow", "hash"));
      try {
        await(started);

        assertThatThrownBy(() -> encoder.encode("next")).satisfies(this::isBusy);
        assertThatThrownBy(() -> encoder.matches("next", "hash")).satisfies(this::isBusy);
      } finally {
        finish.countDown();
      }
      assertThat(encoding.get()).isEqualTo("hash");
      assertThat(matching.get()).isTrue();
    }
    assertThat(encoder.encode("next")).isEqualTo("hash");
  }

  @Test
  void refusesAnInterruptedWaiterWithoutChangingTheLimit() throws Exception {
    var patient = new BoundedPasswordEncoder(slow, 2, Duration.ofMinutes(1));
    try (var executor = Executors.newFixedThreadPool(2)) {
      var first = executor.submit(() -> patient.encode("slow"));
      var second = executor.submit(() -> patient.encode("slow"));
      try {
        await(started);
        var error = new AtomicReference<Throwable>();
        var stillInterrupted = new AtomicBoolean();
        Thread waiter =
            Thread.ofPlatform()
                .start(() -> {
                  error.set(catchThrowable(() -> patient.encode("next")));
                  stillInterrupted.set(Thread.currentThread().isInterrupted());
                });
        // Works whether the thread is already waiting or only about to wait.
        waiter.interrupt();
        assertThat(waiter.join(Duration.ofSeconds(10))).isTrue();

        assertThat(error.get()).satisfies(this::isBusy);
        assertThat(stillInterrupted).isTrue();
        assertThat(patient.freePermits()).isZero();
      } finally {
        finish.countDown();
      }
      first.get();
      second.get();
    }
    assertThat(patient.freePermits()).isEqualTo(2);
  }

  @Test
  void neverExceedsTheLimitOnVirtualThreads() {
    var running = new AtomicInteger();
    var highest = new AtomicInteger();
    PasswordEncoder counting =
        new PasswordEncoder() {
          @Override
          public String encode(CharSequence password) {
            highest.accumulateAndGet(running.incrementAndGet(), Math::max);
            // Sleeping lets other virtual threads run, so an open gate would be noticed.
            LockSupport.parkNanos(1_000_000);
            running.decrementAndGet();
            return "hash";
          }

          @Override
          public boolean matches(CharSequence password, String hash) {
            throw new UnsupportedOperationException();
          }
        };
    var bounded = new BoundedPasswordEncoder(counting, 2, Duration.ofMinutes(1));

    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      for (int i = 0; i < 500; i++) {
        executor.submit(() -> bounded.encode("next"));
      }
    }

    assertThat(highest).hasValue(2);
    assertThat(bounded.freePermits()).isEqualTo(2);
  }

  @Test
  void hashesOutsideVirtualThreadsSoThatOtherRequestsKeepRunning() throws Exception {
    PasswordEncoder reporting = mock();
    when(reporting.encode(any()))
        .thenAnswer(call -> "virtual=" + Thread.currentThread().isVirtual());
    var bounded = new BoundedPasswordEncoder(reporting, 1, Duration.ofSeconds(5));

    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      assertThat(executor.submit(() -> bounded.encode("next")).get()).isEqualTo("virtual=false");
    }
  }

  @Test
  void freesThePlaceAfterAnError() {
    for (int i = 0; i < 3; i++) {
      assertThatThrownBy(() -> encoder.encode("broken")).isInstanceOf(IllegalStateException.class);
    }

    assertThat(encoder.encode("next")).isEqualTo("hash");
  }

  private void isBusy(Throwable e) {
    assertThat(e)
        .isInstanceOfSatisfying(
            RetryLaterException.class,
            busy -> {
              assertThat(busy.code()).isEqualTo(ErrorCode.SERVICE_BUSY);
              assertThat(busy.retryAfter()).isPositive();
            });
  }

  private static void await(CountDownLatch latch) {
    try {
      assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }
}
