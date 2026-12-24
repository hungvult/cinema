# 3. Use server sessions for login

- Status: Accepted
- Date: 2026-12-24

## Context

Every later service depends on knowing who the user is. Logout must take
effect immediately. Only one service exists at first.

## Decision

The account service keeps sessions in PostgreSQL. The browser holds only a
session ID in an `HttpOnly` cookie. When a second service arrives, add a
gateway: the browser keeps using the session, and the gateway passes a
short-lived signed JWT to the internal services.

## Consequences

- Logout is immediate, and no token is readable by browser scripts.
- State-changing requests need CSRF protection.
- The gateway must exist before a second service serves logged-in users.
- Revisit if a mobile app or external clients need access.

## Alternatives considered

- JWT held by the browser: each service can verify it alone. Not chosen: it
  stays valid after logout unless revocation is built.
- Keycloak: close to company practice, many features ready. Not chosen: heavy
  to run and leaves little of the login flow to build.
