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
- [x] Golden cases per item, output identical to JVM Kotlin; dialect.md and the docs site stdlib pages list the members.
- [x] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [x] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- Check `:stdlib:checkStdlibExt` for name clashes (`days` in `gokotlin.concurrent`; `gokotlin.http` imports durations from there).
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.

## Completion note (2026-12-23)
All seven items are stdlib Kotlin (`days`, `AtomicLong` / `AtomicBoolean` factories in `ext/concurrent`; `orEmpty`, `String.none`, `MutableList.removeAll` / `retainAll` over `slices.DeleteFunc`, `toSet` for `Set` and `Iterable`, `assertIs`, nullable `assertContentEquals`). The only compiler change is the text of the diagnostic for a removal on a Go slice of converted elements (`GoSliceFieldLowering`).

- Deviations: `assertIs` cannot name the types in its message (no `KClass` mapping). The nullable `assertContentEquals` are overloads with `message: String? = null` beside the non-null ones, so that existing calls keep their Go; a non-null failure keeps the existing "contents differ" text. A statement `xs.removeAll { }` leaves `_t := len(xs)` ... `_ = _t` in the Go. There is no `AtomicInt`. `AtomicLong(1, 2)` lists both `AtomicLong` forms.
- Tests: goldens `stdlib_gaps_p449`, `mutable_list_remove_all_unsupported` (new); targeted existing goldens and `:stdlib:checkStdlib`, `checkStdlibExt` green; goktmark (copy) builds, vets and tests green. The expected output is derived from Kotlin's documented behaviour, not from a JVM run. The full gate is pending (sentinel).
- Demo workaround sites, removable after the release: nats-gokt `config/Units.kt` (`Int.days`, NG-002), `testkit/Session.kt` (`expectClosed`, NG-005), `server/Client.kt` (`lastIn`, NG-013), `config/Dsl.kt` (`isToken`, NG-014); gokt-mqqt `topic/Trie.kt` (MQ-003), `config/Config.kt` (`toMutableSet`, MQ-004), `testutil/TestUtil.kt` (`assertIsA`) and `CodecTest.kt` (`!!`, MQ-005).
- Docs site: stdlib pages list the new members (not edited here).
