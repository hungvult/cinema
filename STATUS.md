# Project status

## Verify anchor

- **Last updated**: 2026-12-25
- **Run / test**: see `README.md`
- **Last verified**: 128 service tests, 100 web tests, and registration, login,
  logout and staff creation in a browser. All CI jobs passed on GitHub.
- **Goal and stage**: accounts and login - ready to use on one machine

## Locked decisions

- `docs/adr/0001` microservices, `0002` stack, `0003` server sessions, `0004`
  separate customer and staff apps, `0005` pnpm

## Known limits

- An admin knows the first password of a staff account, because nobody can
  change or reset a password yet.
- Very common passwords are accepted. Sessions have no maximum age, only an
  idle limit of 30 minutes.
- More than 5 logins for one account at the same moment can get a false 429.
  This is accepted: it is what makes the limit hold for parallel guesses.
- Rate limit counters live in memory, so they reset on restart and allow only
  one instance of the service.

## Not verified

- Node.js 26 outside the Docker build, Windows, macOS, Firefox, Safari and
  screen readers
- The VS Code settings in a real editor

## Next steps

1. Password change
2. Move `web/` to `apps/web/`, add `apps/staff/`, then films, rooms, showtimes
   and booking. This is the second service, so it also needs the gateway
   described in `docs/adr/0003`.
3. Projection room: `equipment` service and simulators
