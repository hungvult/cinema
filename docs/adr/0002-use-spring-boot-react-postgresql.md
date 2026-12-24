# 2. Use Spring Boot, React and PostgreSQL

- Status: Accepted
- Date: 2026-12-24

## Context

The priority is stability. Java is the backend language already known.

## Decision

- Backend: Java 25 and Spring Boot 4.2
- Frontend: React 19 with TypeScript, built by Vite on Node.js 26
- Database: PostgreSQL 18, run locally with Docker

## Consequences

- Spring Security covers most of the login work.
- Spring Boot open-source support per release line is short (about a year), so
  minor upgrades must be planned.
- A later service may use another language if it has a concrete reason.

## Alternatives considered

- NestJS: lighter, one language everywhere. Not chosen: less familiar.
- Go: very light, good for network tools. Not chosen: new language to learn.
- Next.js: good for search engines. Not chosen: adds a second server.
- Angular: stable and structured. Not chosen: harder to learn.
