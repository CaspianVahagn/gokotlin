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
- [x] Golden cases `inline_early_return_guard`, `hoisted_args_val_reads`; existing goldens updated where the Go gets shorter; no behaviour change (the order tests of P-232 stay green).
- [x] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [x] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- Measure: goldens diff only; no new temporaries anywhere.
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.

## Completion note
2026-12-23.

- MQ-012, `ReturnableBlocks`: an early return of an inlined body needs no loop any more in the usual cases.
  - The block ends its function, or is the value the function returns (`markTails`; also at the end of a `withLock { }` / `use { }` there, which is a `defer`): the returns are the function's own `return`. `private inline fun guarded(..)` at the end of a method is `if !s.Enabled { return }; s.Count++`.
  - Elsewhere (`restructured`): what follows the guard moves to the branch that goes on, `if s.Enabled { s.Count++ }`, `if n < 0 { _t1 = -1 } else { ... }`; also `val x = y ?: return` and a `when` with one way on. Nothing is duplicated or evaluated in another order; either all early returns of a body go this way or none.
  - `for { ...; break }` stays for a return out of a loop or a `try` of the body, and for a guard with more than one branch that goes on, where code follows the call. Lambdas are not treated as functions with a tail (constructs like `select` read their returns), they get the second form.
- MQ-019, `ExpressionToStatementLowering.isStableField`: a `val` property that is a plain field of a final class of the program, read through a parameter, a local or top-level `val`, `this` or such a field, is not hoisted before an argument that needs statements: `NewMessage(p.Topic, p.Qos, _t2)`. Of the stdlib only the size of an array and the properties of a `String` / `Char` / number (`StringBuilder.length` and `List.size` change). Keeps its temporary: a `var` (property or receiver), a getter, a delegate, an interface or open member, a Go struct field, `p!!.x` (its panic comes first).
- `GoTidy` / `IrToGo`: a guard that leaves an empty `if` turns its test around, `if 9 < len(xs) {` for `getOrNull`; `<` and friends only when no float can be in it (NaN), else `!( )`.
- Existing goldens: 53 expected `.go` changed, all read (`+522 / -1033` lines, `.kt` / `.out` of the changed case included), shorter or of equal length, no new temporaries, no `.out` changed. `fixed_size_array_table` got a function that still needs the temporary its old comment is about (its receiver is a `var` now); its `.out` has two lines more.
- `gokt/`: `launcherSync` (22 files, -255 lines), `launcherCheck` OK.
- Deviations: none.
- Tests: goldens `inline_early_return_guard` (guards, elvis, `when`, loops, `try`, nested helpers, `break` / `continue` of the caller, `defer`, `return@withLock`, locals, lambdas) and `hoisted_args_val_reads`; both outputs are those of JVM Kotlin 2.4.21 (the first with a Kotlin mutex and a simulated `defer`). `GoTidyTest` has a new test.
- Verification: one full `goldenTest` with `-PupdateGolden`: 720 passed; the 3 others were the two new cases without an `.out` yet and the changed `fixed_size_array_table`, all three pass since. After the last changes (the turned `if`, a `when` subject that stays a `switch`) the 234 related cases were run again: all pass. Copies of both demos built with this tree: `nats-gokt` tests pass; in `gokt-mqqt` two broker tests fail now and then, and they do with the released 0.17.0-alpha too (`RestartTest` persistent sessions 22 of 60 runs, released 14 of 60; `Mqtt5Test` will delay 5 of 24, released 5 of 24): races of the demo. The full gate is pending at the sentinel.
- Demo workaround sites: `gokt-mqqt/src/main/kotlin/mqqt/broker/Broker.kt:307`, `gokt-mqqt/src/main/kotlin/mqqt/session/Session.kt:178` (MQ-012). MQ-019 has none (cosmetic, `Broker.forward`).
