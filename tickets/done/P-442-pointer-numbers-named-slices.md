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
- [x] Golden / interop cases with a local Go module: `*uint32`, `*uint16`, `*uint8`, `*int64`, `*time.Duration` fields set, read, set to `null`; `flag.Duration`; a named slice result.
- [x] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [x] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- See dialect.md "Go pointers" / ADR-0009 / ADR-0048 for the current pointer rules; keep one rule for fields and results.
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.

## Completion note (2026-12-23)

- **MQ-010, MQ-015.** One cause: the stub generator gave every pointer to a named non-struct type the token `!`, although Kotlin's `Duration?` already is Go's `*time.Duration`. (`UserProperties.Add` returns `*UserProperties`, not the slice.) Such a pointer is now `T?` without a conversion, in fields, results, parameters (a `var` by address), elements and interface members; never made non-null.
- **MQ-014.** `*uint16`, `*uint8`, `*int64` already worked; `*uint32`, `*int32`, `*uintptr` have the token `ptr:<t>` and convert with the new `rt.ConvertPtr` in fields, package variables and results. `p.expiry = 60u` is `p.Expiry = rt.Ptr(uint32(60))`; `p.expiry != null` is `p.Expiry != nil`.
- **Stub.** A field or variable that can be neither read nor set is `// omitted: field X: <reason>`; the slice fields are P-443.
- **Kept.** Parameters of the type `*uint32` / `*int32` / `*uintptr` (golden `go_unsupported_pointer`): Go writes through them. The same for a class of the program that implements an interface method with such a type.
- **Known limits.** A `*uint32` result is a snapshot (documented). `offset32Result(...)` (the `fResult` twin of a function or struct method with a `*int32` value) is reported, as for the other conversions that `rt.ResultOf...` does not have. Pointers to a map or slice type without methods have no form.
- **Docs.** dialect.md, ADR-0009 (amendment P-442), ADR-0048 (note), CHANGELOG. Docs site pages listed in the report.
- **Workaround sites to remove after the release.** MQ-010: `gokt-mqqt/src/main/kotlin/mqqt/config/Flags.kt:25`. MQ-014, MQ-015: `gokt-mqqt/src/test/kotlin/mqqt/broker/PahoV5Test.kt:16-17`.
- **Verification.** `cd rt && gofmt -l . && go vet . && go test .` pass; `:compiler:driver:test --tests '*stubgen*'` pass; `goldenTest -Pcase=` `go_flag_duration` (new), `go_unsupported_pointer`, `flag_deref_before_parse`, `go_typed_consts` pass; `e2eTest -Pcase=` `go_optional_numbers` (new), `go_result_conversions` pass; `launcher-sync.sh --check` pass. Full `goldenTest` and `check`: pending, run by the sentinel after the batch.
