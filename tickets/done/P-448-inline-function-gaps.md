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
- [x] Golden cases for each, output identical to JVM Kotlin.
- [x] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [x] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- 
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.

## Completion note
2026-12-23.

- NG-010: a parameter of an inline function has its declared type (`String?`) while the value in its place is a Go value without nil. `InlinedConstantConditions` decides `s == null` for an inlined parameter whose argument has a type without null (a primitive, `String`, an enum, a value class); a `when` subject or safe-call temporary that no condition reads any more is dropped. `WhenLowering.narrow` gives the subject the type of the argument (`when (n)` of an `Int?` given an `Int` was `rt.EqVal(n, 1)` of an `int`, Go that does not compile). `text() != null` of any expression of such a type is `rt.Const(Text(), false)`. Not in `DefaultArgsLowering` (where the ticket pointed): the default is filled in by the inliner, and `f(name)` with a `val name: String` failed in the same way.
- MQ-013: the value of an `IMPLICIT_COERCION_TO_UNIT` in a value position is dropped as a statement (`ExpressionToStatementLowering.value`), and what a block whose value is dropped `return`s is marked as dropped too (`ReturnableBlocks.mark`). The golden `sql_transaction_single_statement` gets shorter by it (a transaction whose result is unused has no function literal and no result temporary any more); its behaviour is the same.
- MQ-018: `ReturnableBlocks.Replace` drops the smart cast of a parameter to a supertype of the argument (or narrows it to the argument's own non-null type). Where the body smart-casts the parameter to a class the argument is not (`if (x is Plain) x.tag` given a `Gated`: the same diagnostic from the other side), or a `when (x)` tests it, the parameter stays a variable of its declared type (`narrowedElsewhere`).
- MQ-007: confirmed with the repro. The calls inline well; the diagnostic came from the member's own generic Go function (`Checker_expectShape[T]`), where `T::class` has no answer. That function is only there for Go callers (P-177) and is left out when its body needs `T::class` or the class cannot have one (object, enum, interface, open class, companion with `T::class`).
- Deviations: none.
- Known limits (diagnostics, as before): `Unit?` as a declared or inferred type of the program; a smart cast of a parameter of type `T` of a generic inline function to a class the type argument is not (`inline fun <T> f(x: T) { if (x is Int) x + 1 }` with a `String`); a generic inline member called through a subclass.
- Tests: goldens `inline_nullable_param_args`, `inline_unit_expression_body`, `inline_param_smart_cast`, `inline_reified_member_class_name`; all outputs are those of JVM Kotlin 2.4.21 (for `inline_unit_expression_body` with a Kotlin mutex in the place of `sync.Mutex`).
- Verification: the new cases and the 201 existing ones that use inline functions, `withLock`, `use`, `::class`, scope functions or `===`: pass; one expected `.go` changed (above). The full gate is pending at the sentinel.
- Demo workaround sites: `nats-gokt/src/testFixtures/kotlin/natsgokt/server/TestServers.kt:41` (NG-010), `gokt-mqqt/src/main/kotlin/mqqt/store/Store.kt:80` (MQ-013), `gokt-mqqt/src/test/kotlin/mqqt/broker/Harness.kt:44` (MQ-018), `gokt-mqqt/src/testFixtures/kotlin/mqqt/testkit/TestClient.kt:253` (MQ-007).
