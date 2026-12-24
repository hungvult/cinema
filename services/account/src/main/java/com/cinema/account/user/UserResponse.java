package com.cinema.account.user;

import java.time.Instant;

public record UserResponse(long id, String name, String email, Role role, Instant createdAt) {

  public static UserResponse of(User user) {
    return new UserResponse(user.id(), user.name(), user.email(), user.role(), user.createdAt());
  }
}
