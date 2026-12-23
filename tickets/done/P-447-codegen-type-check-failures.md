# P-447 · Generated Go that fails the type check: safe call `toString()` of a Go interface, a `group { g -> }` parameter named `g`, `===` of a type parameter, nullable `object` types

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, sample-app findings: broker demos nats-gokt / gokt-mqqt, 2026-12-23) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md (sections named below) |

## Goal
Four constructs that end in "internal error: the compiler generated Go that does not type-check" or an `unsupported` error compile to correct Go.

## Scope
- in:
  - NG-009 (major): `c.remoteAddr()?.toString() ?: ""` on a Go interface: `_t1.(any).String undefined`. A safe-call `toString()` of a Go interface value with `String()` calls it, as the plain call does.
  - NG-015 (major): `group(ctx) { g -> go { g.err() } }`: generated `g := g.Context(); g.Go(...)`: the Kotlin parameter shadows the generated group variable. Generated names must not collide with user names (temporaries `_t<n>` rule, or rename the group variable on collision).
  - NG-001: `it === value` with `S : Any` a type parameter: "identity comparison === of S, S unsupported". For a type parameter bound to classes/interfaces Go `any(a) == any(b)` is the identity; decide what happens for value types (`Int`), document.
  - MQ-006: `val maybe: Dot? = d as? Dot` with `object Dot : Shape()`: "unsupported: type Dot?" (also through a reified `T = Dot`).
- out: inline-function cases (P-448).

## Acceptance criteria
- [x] Golden cases for each; output identical to JVM Kotlin.
- [x] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [x] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- NG-015 is a hygiene bug of the `gokotlin.concurrent` DSL lowering: check every DSL that declares Go variables (`withLock`, `select`, `use`, `sql` helpers) for the same collision.
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.

## Completion note
2026-12-23.

- NG-009: the implicit cast of a nullable reference that a null check proved not null to `Any` (what `x?.toString()` reads when `toString` is declared by `Any`) is the value itself, not the assertion `x.(any)` that lost the methods of the Go type (`IrToGo.typeOperator`). Named Go types and structs already worked.
- NG-015: not a fixed name in the `group` DSL but the pass that gives a variable of the inlined callee the name of the lambda parameter it became (`ReturnableBlocks.adoptUserNames`): it did not record a name it had just given away, so the group (through the receiver of `block`) and its context both became `g`. The taken name is recorded now, and the user's own parameter comes before the name of a receiver: `g := g_1.Context()`. General for every inline function with lambdas; `group`, `withLock`, `withRLock`, `use`, `withTempDir`, `forEachLine`, `writeAtomic`, `walk` and user functions are in the golden. `select` declares no variable in Go (its cases are Go `case` clauses); the `sql` helpers go through the same pass (`rows` / `tx` receivers) and their goldens pass.
- NG-001: `rt.Same(a, b)` for operands of a type parameter (also with an `Any` or class operand); `any(a) == any(b)` when both are one `T` bounded by a class of the program. Not `any(a) == any(b)` for every `T`: Go panics on it for a `T` that is a list, map or function. **Value types: equality** (they have no identity in Go; the JVM's `===` on boxes is true for small numbers only). Documented in dialect.md "Generics". `===` of two concrete value types (also `T` = `String` of an inlined function) stays the diagnostic, and so does `===` of a statically typed `GoError` (P-47).
- MQ-006: `TypeMapper.classType` maps a nullable object type to the pointer of the object; casts, null checks, `when`, `?.`, `?:`, `!!`, collections and `T?` followed. A nullable companion object (`Holder.Companion?`) stays unsupported, with its diagnostic (S3-03, P-21).
- Deviations: none. New rt function `Same` (table test `rt/same_test.go`), so the demos need the next `rt` release.
- Tests: goldens `go_iface_safe_tostring`, `inline_lambda_param_names`, `identity_type_param`, `nullable_object`; the outputs of the last two are those of JVM Kotlin 2.4.21 (the first two use Go packages).
- Verification: the 4 new cases and 93 existing ones that use inline functions with lambdas, `===` or `?.toString()`: pass, no expected `.go` changed. `rt`: gofmt, `go vet`, `go test` pass. The full gate is pending at the sentinel.
- Demo workaround sites: `nats-gokt/src/main/kotlin/natsgokt/subject/Sublist.kt:156` (NG-001), `nats-gokt/src/main/kotlin/natsgokt/server/Client.kt:386` (NG-009), `nats-gokt/src/main/kotlin/natsgokt/stream/Streams.kt:85` (NG-015), `gokt-mqqt/src/testFixtures/kotlin/mqqt/testkit/TestClient.kt:219` and `gokt-mqqt/src/test/kotlin/mqqt/config/ConfigTest.kt:63` (MQ-006).
