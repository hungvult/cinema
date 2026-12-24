package com.cinema.account.user;

public record Credentials(User user, String passwordHash) {

  @Override
  public String toString() {
    return "Credentials[masked]";
  }
}
