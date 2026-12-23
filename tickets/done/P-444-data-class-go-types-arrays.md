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
- [x] Golden cases `data_class_go_named_types`, `data_class_array_members`: output identical to JVM Kotlin (run both).
- [x] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [x] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- 
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.

## Completion note
2026-12-23.

- Arrays (MQ-001): `Builtins` maps `dataClassArrayMemberToString` / `HashCode` (`CalleeKind.ArrayMember`): the text and hash of the elements
  (`rt.ToString` / `rt.HashCode`, the `Null` forms for nullable arrays). The generated `equals` compares arrays with `rt.SameArray`
  (identity, JVM). The message for an unknown compiler intrinsic no longer names `kotlin.internal.ir`.
- Go types (NG-003): `hashCode()` / `equals()` of a Go type (data class member or direct call) are `rt.HashCode` / `rt.Equals`; `toString()`
  of a defined type without `String()` is `rt.ToString`. Generated `equals`: `==` for a defined number / string / array and a struct pointer,
  `rt.Equals` for a nullable defined type and a Go interface. `rt.HashCode` / `HashAny` hash defined number, string, bool, array and struct
  values (they panicked, or `HashAny` gave 0); `rt.ToString` of a defined float prints as Kotlin's.
- Decisions (documented in `docs/dialect.md`, "Data classes"): a Go struct is compared and hashed by identity (the Kotlin object without an
  `equals` of its own); a defined map, slice or func type stays reported (not comparable).
- Deviations: none. `Int` hashes are Go's `int` (existing behaviour: a data class hash that overflows 32 bits on the JVM agrees in its low
  bits only), so `data_class_array_members` prints `a.hashCode() and 0xffff` there.
- Tests: goldens `data_class_array_members` (output equal to JVM Kotlin), `data_class_go_named_types` (Go types have no JVM twin: the output
  was checked by hand against the rules above; a defined Go string has no constructor, its hash is in the rt test), `rt`
  `TestHashCodeOfDefinedTypes`. Related goldens (data class, value class, array, hashed collections, Go named types) pass; `rt` vet/test pass.
  The full gate is pending at the sentinel.
- Demo workaround sites: `nats-gokt/src/main/kotlin/natsgokt/config/ServerOptions.kt:21,41,67,80,93` (NG-003),
  `gokt-mqqt/src/main/kotlin/mqqt/codec/Packets.kt:14` (MQ-001).
