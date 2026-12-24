package com.cinema.account.auth;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Allows a number of attempts per key within a sliding window. An attempt is counted before its
 * outcome is known, so parallel requests cannot pass the limit. Counts live in this process only.
 */
class AttemptLimiter {

  static final int MAX_KEYS = 100_000;

  private final int limit;
  private final Duration window;
  private final Clock clock;
  private final Cache<Object, List<Instant>> attempts;

  AttemptLimiter(int limit, Duration window, Clock clock) {
    this.limit = limit;
    this.window = window;
    this.clock = clock;
    this.attempts =
        Caffeine.newBuilder()
            .maximumSize(MAX_KEYS)
            // Only frees memory; acquire() decides what still counts. The extra minute is there
            // because the cache may round write times.
            .expireAfterWrite(window.plusMinutes(1))
            .ticker(() -> TimeUnit.MILLISECONDS.toNanos(clock.millis()))
            .executor(Runnable::run)
            .build();
  }

  /** One counted attempt. */
  interface Attempt {

    /** Removes this attempt from the count and leaves the others. */
    void takeBack();
  }

  /** Counts one attempt, or throws when the limit is already reached. */
  Attempt acquire(Object key) {
    Instant now = clock.instant();
    attempts
        .asMap()
        .compute(
            key,
            (k, previous) -> {
              List<Instant> recent =
                  previous == null
                      ? List.of()
                      : previous.stream().filter(t -> t.plus(window).isAfter(now)).toList();
              if (recent.size() >= limit) {
                throw new TooManyAttemptsException(
                    Duration.between(now, recent.getFirst().plus(window)));
              }
              return Stream.concat(recent.stream(), Stream.of(now)).toList();
            });
    return () -> remove(key, now);
  }

  private void remove(Object key, Instant attempt) {
    attempts
        .asMap()
        .computeIfPresent(
            key,
            (k, previous) -> {
              // Attempts at the same instant are interchangeable, so removing any one is right.
              var remaining = new ArrayList<>(previous);
              remaining.remove(attempt);
              return remaining.isEmpty() ? null : List.copyOf(remaining);
            });
  }

  void clear(Object key) {
    attempts.invalidate(key);
  }

  long trackedKeys() {
    attempts.cleanUp();
    return attempts.estimatedSize();
  }
}
