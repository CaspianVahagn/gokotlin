# P-444 · Data classes with properties of Go named types (`time.Duration`) or arrays (`ByteArray`)

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, sample-app findings: broker demos nats-gokt / gokt-mqqt, 2026-12-23) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (sections named below) |

## Goal
`data class` works with every property type the dialect has; immutable option classes of a configuration DSL hold durations and byte arrays.

## Scope
- in:
  - NG-003 (major): `data class Timeouts(val read: Duration = 2.seconds)`: "call to go.time.Duration.hashCode has no Go mapping". `hashCode` / `toString` / `equals` of a Go named number type are those of its underlying number (`Duration` prints as Go prints it, `2s`, as a template does since P-433). Check other bound named types (named strings, named structs: pointer identity or Go `==`, decide and document).
  - MQ-001: `data class Publish(val topic: ByteArray)`: "unsupported: intrinsic kotlin.internal.ir.dataClassArrayMemberToString / ...HashCode" and "EQEQ on ByteArray". Follow JVM Kotlin: `toString` / `hashCode` of an array member are content-based (`Arrays.toString` / `Arrays.hashCode`), `equals` is identity (Kotlin warns about it); every primitive array and `Array<T>`.
  - The diagnostics must not name compiler internals (`kotlin.internal.ir...`).
- out: —

## Acceptance criteria
- [ ] Golden cases `data_class_go_named_types`, `data_class_array_members`: output identical to JVM Kotlin (run both).
- [ ] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [ ] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- 
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.
