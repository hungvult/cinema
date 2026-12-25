# Cinema

A cinema system: ticket sales for customers, management tools for staff, and
monitoring and control of (simulated) projection room equipment.

What works today: accounts. Customers register, log in and log out. An admin
creates staff accounts. Everyone can change their own password. Films, tickets
and equipment come later.

| Part | Folder | Built with |
|---|---|---|
| Account service | `services/account` | Java 25, Spring Boot, PostgreSQL |
| Web app | `web` | React, TypeScript, Vite |

Current state and known limits: `STATUS.md`. Decision records: `docs/adr/`. Read them before changing the architecture.

## Run everything with Docker

Needs Docker with Compose v2.

1. Copy `.env.example` to `.env`. Fill in both database passwords, and
   `ADMIN_EMAIL` and `ADMIN_PASSWORD` (at least 12 characters) to get an admin.
2. Run `docker compose up --build --wait`.
3. Open <http://localhost:5173>.

| Task | Command |
|---|---|
| See logs | `docker compose logs --follow account` |
| Stop, keep the data | `docker compose down` |
| Stop and **delete all data** | `docker compose down --volumes` |

If a container is reported as unhealthy, `docker compose logs account` shows
the reason. If the very first start was interrupted, run
`docker compose down --volumes` (deletes all data) and start again.

If the log only says `exec ... operation not permitted`, Docker was installed as
a snap on Ubuntu, which refuses the `no-new-privileges` option in
`compose.yaml`. Install Docker from a package (`docker.io` or Docker's own)
instead.

The database passwords are set when the database is first created. Changing
them in `.env` later does not change the database.

## Develop

Needs Docker, Java 25, Node.js 26 and pnpm (`npm install --global pnpm`; it
switches to the version the project names by itself). Stop the containers first
(`docker compose down`), because the ports are the same.

```sh
docker compose up --wait postgres             # database only
cd services/account && ./mvnw spring-boot:run # port 8081
cd web && pnpm install && pnpm dev            # port 5173, another terminal
```

On Windows, run these in Git Bash. In PowerShell 7 or newer, use `.\mvnw.cmd`
in place of `./mvnw`.

| Check | `services/account` | `web` |
|---|---|---|
| Format the code | `./mvnw spotless:apply` | `pnpm format` |
| All checks | `./mvnw verify` (needs Docker) | `pnpm format:check && pnpm lint && pnpm test && pnpm build` |

On macOS some service tests need a second loopback address:
`sudo ifconfig lo0 alias 127.0.0.2`.

VS Code suggests the extensions this project uses, and formats on save.

## Commits

Linux kernel style: `web: Add login page`. The subject has at most 72
characters, a capital letter after the component and no period. The body is
wrapped at 72 characters. Turn on the local check once per clone:

```sh
git config core.hooksPath .githooks
```

CI runs the same check, then formatting, linting, tests and a start of the
whole system in Docker.

## Before using this on the internet

The Compose file is meant for one machine. A real server also needs HTTPS with
HSTS in front, `COOKIE_SECURE=true`, backups, and a trusted path for the client
address from that HTTPS proxy to the service, because rate limits rely on it.
Users cannot reset a forgotten password yet.
