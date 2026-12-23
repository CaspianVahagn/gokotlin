# P-448 · Inline-function gaps: nullable `val` default, `Unit?` expression body, smart cast of a nullable interface parameter, `T::class.simpleName` in a member

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, sample-app findings: broker demos nats-gokt / gokt-mqqt, 2026-12-23) |
| Depends on | P-447 |
| Route | major |
| Spec | docs/dialect.md (sections named below) |

## Goal
Four inline-function shapes that work on JVM Kotlin compile after inlining.

## Scope
- in:
  - NG-010: `val DEFAULT = "a"; inline fun f(s: String? = DEFAULT, block: () -> Unit) { if (s != null) println(s); block() }`, `f { }`: "unsupported: operator EQEQ on kotlin.String, kotlin.Nothing?" (a literal default works, so does a non-inline function).
  - MQ-013: `fun show(id: String) = withBox(id) { ... }` where `withBox` is inline and ends in `boxes[id]?.let(block)` (a `Unit?` expression): "unsupported: type kotlin.Unit?".
  - MQ-018: `inline fun withStore(store: Store?, block: (Broker?) -> Unit) { block(if (store != null) Broker(store) else null) }` called with a local of a class type: the smart cast of the parameter fails after inlining.
  - MQ-007: `inline fun <reified T : Shape> expectShape(...)` as a **member** with `${T::class.simpleName}`: fails (the top-level form works?). Confirm with the repro.
- out: —

## Acceptance criteria
- [ ] Golden cases for each, output identical to JVM Kotlin.
- [ ] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [ ] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- 
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.
