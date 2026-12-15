# P-198f · Library cache parity: `@file:GoBuild`, `@GoEmbed`/resources, `internal`, `module:` libraries

| Field | Value |
|---|---|
| Stage / WP | P-198 (ADR-0045 B') |
| Depends on | P-198e |
| Route | major |
| Spec | ADR-0045 amendment "Amended for P-198 (2026-12-14)"; docs/research/2026-12-p198-header-spike.md (rough size, parity); ADR-0045 rules 5, P-175 |

## Goal
Everything a library could do under A works the same through the header and the cache.

## Scope
- in: `@file:GoBuild` selection (P-126) on header files and copied Go; `@GoEmbed` and library resources (P-175) copied with the Go; the "internal of a dependency" error with `.kt:line:col` of the program; `module:` libraries whose sources sit in the read-only module cache; e2e on a genki copy.
- out: —

## Acceptance criteria
- [ ] golden / e2e case per item; the internal-use diagnostic text unchanged from A
- [ ] `./gradlew check` and `e2eTest` green
- [ ] Definition of Done (CLAUDE.md) satisfied
