# P-442 · Go conversions: pointers to unsigned and named numbers (`*uint32` fields, `*time.Duration` results), named slice results

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, sample-app findings: broker demos nats-gokt / gokt-mqqt, 2026-12-23) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (sections named below) |

## Goal
Optional numbers of Go APIs (paho.golang 5.0 properties, `flag.Duration`) and named slice results can be read and set from Kotlin.

## Scope
- in:
  - MQ-014 (major): a Go `*uint32` / `*uint16` struct field (`paho.golang` `ConnectProperties.SessionExpiryInterval`) shows as `UInt?` in the stub but cannot be set (`p.sessionExpiryInterval = 60u` is refused). Setting it should take the address of a fresh value (`v := uint32(60); p.SessionExpiryInterval = &v`), reading it dereference with a nil check; the stub must not advertise a property that does not compile.
  - MQ-010: `FlagSet.duration(...)` (`*time.Duration` result) is "a result type that has no conversion to Kotlin yet"; `*bool`, `*int`, `*string` work. A pointer to a named Go number type converts like the other pointer results.
  - MQ-015: a method that returns a named slice type (`type UserProperties []UserProperty`, `func (u UserProperties) Add(k, v string) UserProperties`) has no conversion; it converts as the named type the stub already declares.
- out: what a `*T` result means for Kotlin `val` semantics (MQ-009, open question Q1127).

## Acceptance criteria
- [ ] Golden / interop cases with a local Go module: `*uint32`, `*uint16`, `*uint8`, `*int64`, `*time.Duration` fields set, read, set to `null`; `flag.Duration`; a named slice result.
- [ ] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [ ] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- See dialect.md "Go pointers" / ADR-0009 / ADR-0048 for the current pointer rules; keep one rule for fields and results.
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.
