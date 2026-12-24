package com.cinema.account;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("account")
public record AccountProperties(boolean cookieSecure, FirstAdmin firstAdmin) {

  public record FirstAdmin(String email, String password, String name) {

    @Override
    public String toString() {
      return "FirstAdmin[masked]";
    }
  }
}
