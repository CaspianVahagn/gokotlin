# P-198b · Library header emission from FIR with Go names

| Field | Value |
|---|---|
| Stage / WP | P-198 (ADR-0045 B') |
| Depends on | P-198a |
| Route | major |
| Spec | ADR-0045 amendment "Amended for P-198 (2026-12-14)"; docs/research/2026-12-p198-header-spike.md (Q1 table, prototype gaps) |

## Goal
A library compile writes a header `.kt` that a consumer's frontend accepts in place of the library's sources and that names every Go declaration.

## Scope
- in: header writer in `frontend-bridge` (FIR decides; source ranges for `inline` bodies and defaults, nothing chosen by text scanning); everything in the spike's Q1 table, including the prototype gaps: Go-name annotation per declaration (from `GoNaming` of the library's backend run), field vs accessor shape, inferred types with type-alias abbreviations and type annotations (`@GoNamedType`), private declarations reached from a default, non-public sealed subclasses, `internal` with a marker; deterministic output.
- out: reading the header on the consumer side (P-198c); library mode and helpers (P-198d); cache (P-198e).

## Acceptance criteria
- [ ] golden cases: header of a library covering every Q1 row (sealed with internal subclass, private default, accessor property, inferred `@GoNamedType` type, overloads with mangled names, clash-numbered names)
- [ ] genki's library header is accepted by the frontend of `app/` without errors
- [ ] new Kotlin internals named in ADR-0001
- [ ] Definition of Done (CLAUDE.md) satisfied
