# P-450 · Readable Go: an early `return` in an inline helper is a `for { ... break }`; arguments before a hoisted one are copied into temporaries

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, sample-app findings: broker demos nats-gokt / gokt-mqqt, 2026-12-23) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md (sections named below) |

## Goal
Inlined helpers and hoisted arguments produce the Go a developer would write (DoD 3, readable output).

## Scope
- in:
  - MQ-012: `private inline fun guarded(block: () -> Unit) { if (!enabled) return; block() }` gives `for { if !b.enabled { break }; ...; break }` at every call site; when the inlined body is the tail of the caller (or is followed only by code the return skips), emit an `if` / guard return or an `if !cond { ... }` block. Two demo sites (`Session.deliver` was rewritten by hand into a `when` table to avoid it).
  - MQ-019: `Message(p.topic, p.qos, p.extra?.let { stamp() + it })` copies `p.topic` and `p.qos` into `_t1`, `_t2` because a later argument is hoisted; reads of `val` properties of a parameter (or of a local `val`) cannot be changed by the hoisted code and need no temporary (P-232 order rule refined).
- out: —

## Acceptance criteria
- [ ] Golden cases `inline_early_return_guard`, `hoisted_args_val_reads`; existing goldens updated where the Go gets shorter; no behaviour change (the order tests of P-232 stay green).
- [ ] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [ ] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- Measure: goldens diff only; no new temporaries anywhere.
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.
