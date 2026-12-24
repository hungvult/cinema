package com.cinema.account.user;

import java.time.Instant;

/** An account without its password hash, which only {@link Credentials} carries. */
public record User(long id, String name, String email, Role role, Instant createdAt) {}
