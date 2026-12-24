package com.cinema.account.auth;

import java.io.Serial;
import java.io.Serializable;
import org.springframework.security.core.AuthenticatedPrincipal;

/** The principal kept in a session, next to the role. Other details are read from the database. */
record SessionUser(long id) implements AuthenticatedPrincipal, Serializable {

  @Serial private static final long serialVersionUID = 1L;

  @Override
  public String getName() {
    return Long.toString(id);
  }
}
