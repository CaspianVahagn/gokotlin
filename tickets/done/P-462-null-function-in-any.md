# P-462 · **Silently wrong.** A null function value stored in an `Any?` is not `null`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, noticed in P-461, confirmed by the sentinel 2026-12-23) |
| Depends on | P-461 |
| Route | scout |
| Spec | docs/dialect.md (nullable types; function values) |

## Goal
A nullable function value that is null stays null when it becomes an `Any?`, a type parameter value or an element of a `List<Any?>`.

## Scope
- in:
  - Repro: `val n: (() -> Unit)? = null; val a: Any? = n; println(a == null)` prints `false`, Kotlin `true`. Go puts the nil func into a non-nil interface.
  - Every conversion of a nullable function type to `Any?`: assignment, argument, return, `List<Any?>`, `?:`, `?.let`, a string template. See how a nullable collection or class pointer does it.
  - Also noticed: `fun <T> id(t: T) = t; listOf<(Int) -> Int>(::id).contains(::id)` generates Go that does not type-check (`cannot infer T`).
- out: function identity (P-461).

## Acceptance criteria
- [x] Golden, output identical to JVM Kotlin (run it).
- [x] dialect.md, CHANGELOG; Definition of Done (CLAUDE.md) satisfied.

## Completion note

- Date: 2026-12-24
- Summary: `rt.FuncOrNil` (`rt/iface.go`, no reflection) wraps a nullable function value wherever it goes into Go's `any` (`IrToGo`: `exprAs`, `convertGo`, `widenPart`, `intrinsicArg`, `switchOperand`, `argFor`, templates, `functionOperand`); `isNilValue` counts a nil func as null, so that `rt.IsNil`, `rt.Erase`, `rt.Widen`, `ToString` and `HashCode` of a type parameter value agree. A nullable named Go func type keeps its name in an `any` (`rt.FuncOrNil(context.CancelFunc(c))`; `GoCalls.aliasAsAny`, which wrote a conversion around the `any` before).
- Generic function references (`functionReference` / `functionValue`): instantiated (`Id[int]`) unless the place is one where Go infers the type arguments (`inferredReference`, `goInfers`: an argument, a result, an assignment to a local, an element of a slice literal). A `T?`, a `Pair` or a nullable value class in the signature gets the adapter of `optAdapter` with the types of the instantiation.
- Q1180: `Any?.toString()` in the stdlib (`Standard.kt`, the template `"$x"`); `is` / `!is` / `as` / `as?` of a function value to `Any` / `Any?` (`functionOperand`). Q1181: `println(f)`, `"$f"`, `f.toString()` are `rt.ToString(f)` (`functionText`), the address of the code.
- Audit of the other conversion sites: `ownConversion` (`rt.WidenPair`), `widenListFn` (`rt.WidenList`), `rt.WidenIterable`, `rt.OptNil` and `Opt.Any` read a nil func as null through `isNilValue`, so they need no case of their own; `nilCollectionAny`, `bytesToAny` and `errorIntoAny` never see a function type; a cast or test of a function value to another type is a diagnostic.
- Goldens (outputs of JVM Kotlin 2.4.21 unless noted): `null_function_any`, `null_function_any_sites`, `null_function_any_members`, `null_function_any_coroutines`, `null_function_any_go` (Go parameters, no JVM counterpart), `generic_function_reference`, `generic_function_reference_adapted`, `nullable_to_string`; rt `TestFuncOrNil`. `docs/dialect.md`, CHANGELOG.
- Deviations: a function value in a string template is supported (was a diagnostic). In a call of an `rt` function (`rt.SeqMap(seq, Id[int])`) and in a property initializer the instantiation is written although Go would infer it.
- Findings: Q1180, Q1181 closed; Q1182, Q1183, Q1184 new (all compile errors, also 0.18.0-alpha).
- Verification: `rt` gofmt, `go vet`, `go test ./...`; `:compiler:backend:test`, `:compiler:driver:test`, `:cli:test`; full `goldenTest` 773 passed, 0 failed, 0 skipped; `interopTest` 10 passed; `launcherSync`, `launcherCheck`: all pass. Copies of gokt-realword, goktmark, nats-gokt, gokt-mqqt and eva-ui-task-manager: build, `go vet`, gofmt, `gokt test` pass; their generated Go differs from that of the compiler before this change only in the `rt.Unboxed` lines of P-475 (20, 3, 3 in goktmark, nats-gokt, gokt-mqqt). Parity scripts: goktmark 1944 of 1944, nats-gokt 25 of 25, gokt-mqqt 31 same, 6 documented, 0 different.
