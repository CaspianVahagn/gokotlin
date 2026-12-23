# P-449 · Stdlib gaps from the broker demos: `days`, `orEmpty`, `AtomicLong(initial)`, `CharSequence.none`, `MutableList.removeAll { }`, `Iterable.toSet()`, `assertIs` / nullable `assertContentEquals`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, sample-app findings: broker demos nats-gokt / gokt-mqqt, 2026-12-23) |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md (sections named below) |

## Goal
Close the small stdlib gaps both demos hit, so their workarounds can go.

## Scope
- in:
  - NG-002: `Int.days` / `Long.days` in `gokotlin.concurrent` (`n * 24 * time.Hour`).
  - NG-005: `String?.orEmpty()` (and the collection forms `List<T>?.orEmpty()`, `Map?.orEmpty()`, `Set?.orEmpty()` if missing).
  - NG-013: `AtomicLong(initial)` / `AtomicBoolean(initial)` (zero value + `Store`); the arity error should name `AtomicLong`, not `Int64`.
  - NG-014: `CharSequence.none { }` (an inline loop like `any`), plus `none()` without a predicate if missing.
  - MQ-003: `MutableList.removeAll(predicate)` / `retainAll(predicate)` returning Kotlin's `Boolean` (in-place, `slices.DeleteFunc` shape).
  - MQ-004: `Iterable<T>.toSet()` for sets and every collection (a copy).
  - MQ-005: `kotlin.test.assertIs<T>(value): T` (with its contract) and the nullable `assertContentEquals(T?, T?)` overloads.
- out: —

## Acceptance criteria
- [ ] Golden cases per item, output identical to JVM Kotlin; dialect.md and the docs site stdlib pages list the members.
- [ ] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [ ] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- Check `:stdlib:checkStdlibExt` for name clashes (`days` in `gokotlin.concurrent`; `gokotlin.http` imports durations from there).
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.
