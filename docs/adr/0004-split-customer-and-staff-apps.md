# 4. Split the customer and staff apps

- Status: Accepted
- Date: 2026-12-25

## Context

Customers buy tickets. Staff manage films, showtimes, accounts and the
projection room, some of them on a screen that stays open for a whole shift.
Projection room equipment must not be reachable by customers. One person
maintains the project.

## Decision

```
apps/
  web/          customers: films and tickets
  staff/        internal: films, showtimes, staff, projection room
services/
  account/      login, used by both apps
  equipment/    receives equipment state and sends commands
simulators/     simulated projectors, sound and lights
```

- Both apps are web apps built with React.
- The projection room is an area of `staff` with its own screen, open only to
  a new technician role and to admins.
- Apps never talk to equipment directly. Every command goes through the
  `equipment` service, which checks the role itself and records who sent it.
- The gateway for customers has no route to `equipment`.
- `web/` moves to `apps/web/` when work on films and showtimes starts. The
  account list moves to `apps/staff/` at the same time.
- The projection room comes after films, rooms and showtimes, because it needs
  the schedule to know when to start the equipment.

## Consequences

- The staff app can be limited to the cinema's internal network.
- Hiding the staff app is not protection: the gateway and the services must
  refuse the requests themselves.
- Two apps share code such as the API client and form fields, so a shared
  package may be needed.
- Revisit if technicians need a separate release or a different network from
  other staff.

## Alternatives considered

- One app for everyone: least work. Not chosen: customers would download the
  staff screens, and the two could not be kept on separate networks.
- A third app only for the projection room: clearest separation. Not chosen:
  more to maintain for one person, and it can still be split out later.
- An installed desktop program: can use hardware plugged into the machine. Not
  chosen: nothing needs that, and every machine would need installing.
