# Project status

## Verify anchor

- **Last updated**: 2026-12-24
- **Run / test**: see `README.md`
- **Last verified**: 128 service tests, 100 web tests, and registration, login,
  logout and staff creation in a browser. The CI workflow has not run on GitHub.
- **Goal and stage**: accounts and login - ready to use on one machine

## Locked decisions

- `docs/adr/0001` microservices, `0002` stack, `0003` server sessions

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

## Next step

Password change, then films, rooms, showtimes and booking. A second service
needs the gateway described in `docs/adr/0003`.
