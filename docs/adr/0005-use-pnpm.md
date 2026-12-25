# 5. Use pnpm for JavaScript packages

- Status: Accepted
- Date: 2026-12-25

## Context

The project will have two web apps (ADR 0004) that use the same libraries and
probably share code.

## Decision

Use pnpm instead of npm. `packageManager` in `package.json` names the version
for developers, CI and the image build. When the second app arrives, `apps/`
becomes one pnpm workspace with a single lockfile.

## Consequences

- Packages are stored once per machine, so a second app costs little space.
- Code can only import packages its own `package.json` lists.
- pnpm refuses releases younger than one day, which protects against freshly
  hijacked packages. Pick an older version instead of turning this off.
- Developers must install pnpm. Do not add a `package-lock.json`.

## Alternatives considered

- npm: comes with Node.js. Not chosen: larger installs and a weaker workspace.
