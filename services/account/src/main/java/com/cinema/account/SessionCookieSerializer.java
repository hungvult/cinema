package com.cinema.account;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.session.web.http.DefaultCookieSerializer;
import org.springframework.stereotype.Component;

/**
 * The session cookie. Ignores values that cannot be a session ID, because PostgreSQL refuses some
 * of them, such as text with a NUL character, and the request would end as a server error.
 */
@Component
class SessionCookieSerializer extends DefaultCookieSerializer {

  private static final Pattern UUID =
      Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

  SessionCookieSerializer(AccountProperties properties) {
    setCookieName("SESSION");
    setUseHttpOnlyCookie(true);
    setSameSite("Lax");
    setUseSecureCookie(properties.cookieSecure());
  }

  @Override
  public List<String> readCookieValues(HttpServletRequest request) {
    return super.readCookieValues(request).stream()
        .filter(id -> UUID.matcher(id).matches())
        .toList();
  }
}
