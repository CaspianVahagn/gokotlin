# P-198e · Library cache: key, demand set, relocating copy, byte-identical `gen/`

| Field | Value |
|---|---|
| Stage / WP | P-198 (ADR-0045 B') |
| Depends on | P-198c, P-198d |
| Route | major |
| Spec | ADR-0045 amendment "Amended for P-198 (2026-12-14)"; docs/research/2026-12-p198-header-spike.md (decision #3, #4, #5); ADR-0045 P-183 amendment (cache location) |

## Goal
The second program that uses an unchanged library skips the library's frontend and backend work and gets a `gen/` byte-identical to an uncached build.

## Scope
- in: entries `libs/<key>/{header/,gen/,manifest}` in the shared `build/gokt/cache` (P-183), written with a rename; key = library sources, resources, `gokt.yaml`, compiler identity, binding closure keys, tags, line policy, demand set; copy into the program's `gen/` with a Go-AST rewrite of the import prefix and `//line` paths; `--no-cache` runs the same path without reading; B' replaces A's library generation (no fallback).
- out: parity items (P-198f).

## Acceptance criteria
- [ ] tests: a hit skips the library compile; each key part changed (source, resource, `gokt.yaml`, compiler, binding, tag, line policy, demand set) is a miss
- [ ] cached and uncached `gen/` byte-identical (test); two programs of one workspace share one entry
- [ ] measured gain on genki `app/` (cold + warm) recorded in the ADR-0045 P-198 amendment
- [ ] `docs/dialect.md` and docs site updated (library build caching)
- [ ] Definition of Done (CLAUDE.md) satisfied
