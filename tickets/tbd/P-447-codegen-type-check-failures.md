# P-447 · Generated Go that fails the type check: safe call `toString()` of a Go interface, a `group { g -> }` parameter named `g`, `===` of a type parameter, nullable `object` types

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, sample-app findings: broker demos nats-gokt / gokt-mqqt, 2026-12-23) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md (sections named below) |

## Goal
Four constructs that end in "internal error: the compiler generated Go that does not type-check" or an `unsupported` error compile to correct Go.

## Scope
- in:
  - NG-009 (major): `c.remoteAddr()?.toString() ?: ""` on a Go interface: `_t1.(any).String undefined`. A safe-call `toString()` of a Go interface value with `String()` calls it, as the plain call does.
  - NG-015 (major): `group(ctx) { g -> go { g.err() } }`: generated `g := g.Context(); g.Go(...)`: the Kotlin parameter shadows the generated group variable. Generated names must not collide with user names (temporaries `_t<n>` rule, or rename the group variable on collision).
  - NG-001: `it === value` with `S : Any` a type parameter: "identity comparison === of S, S unsupported". For a type parameter bound to classes/interfaces Go `any(a) == any(b)` is the identity; decide what happens for value types (`Int`), document.
  - MQ-006: `val maybe: Dot? = d as? Dot` with `object Dot : Shape()`: "unsupported: type Dot?" (also through a reified `T = Dot`).
- out: inline-function cases (P-448).

## Acceptance criteria
- [ ] Golden cases for each; output identical to JVM Kotlin.
- [ ] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [ ] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- NG-015 is a hygiene bug of the `gokotlin.concurrent` DSL lowering: check every DSL that declares Go variables (`withLock`, `select`, `use`, `sql` helpers) for the same collision.
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.
