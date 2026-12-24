# 1. Use a small number of microservices

- Status: Accepted
- Date: 2026-12-24

## Context

The system covers several areas: accounts, films and showtimes, ticket sales,
projection room equipment and staff. It is a learning project that should stay
extensible. Practicing communication between services is one of its goals.

## Decision

Build a few services split by business area, starting with the account service.
Services talk over REST. Each service owns its data and never reads another
service's tables. A message queue is added only when a feature needs one.

## Consequences

- Each area can be built, run and replaced separately.
- Every call between services needs a timeout and a defined failure behavior.
- Keeping seats, payments and tickets consistent needs careful design.
- Revisit if running several services slows feature work more than it teaches.

## Alternatives considered

- Modular monolith: faster to build and easier to debug. Not chosen: it would
  not exercise service communication.
