# P-810 · Support context parameters

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-801 |
| Route | major |
| Spec | docs/dialect.md ("Lambdas with receiver"), ADR-0029 |

## Goal
`context(l: Log) fun work(n: Int)` is `func Work(l *Log, n int)` in Go, and a call passes the value. Decision of the owner (2026-12-29): build it. Until then P-801 reports every context parameter with the declaration to write instead, which is a safe state.

## What the spike of P-801 showed (2026-12-29)
- A pass placed first in `Phases.kt` turns `IrParameterKind.Context` into `Regular` and names the unnamed ones (`_`). fir2ir already puts the contexts first in parameters and arguments, so calls need no change:

```kotlin
override fun visitFunction(declaration: IrFunction) {
    for ((i, p) in declaration.parameters.withIndex()) if (p.kind == IrParameterKind.Context) {
        p.kind = IrParameterKind.Regular
        if (!p.name.asString().all { it.isJavaIdentifierPart() } || p.name.asString() == "_") p.name = Name.identifier("ctx$i")
    }
    super.visitFunction(declaration)
}
```

- `Standard.kt` got `context(context: A) public inline fun <A> contextOf(): A = context` and `public inline fun <T, R> context(with: T, block: context(T) () -> R): R = block(with)`.
- 34 of 35 probes printed what JVM Kotlin prints; the other one is refused for an unrelated `is Function<*>`. Covered: top-level functions, members, overrides, interfaces, `by` delegation, extension and local functions, properties, operators, generics, defaults, `vararg`, overloads, function types and lambdas, inline functions.

## Scope
- in: the pass; `contextOf` and `context` for one and several values; type inference in the sample projects (P-337), because `context` is a new public name
- in: `LibraryHeader.kt` (an inferred contextual function type), `FreshCollectionTypes.kt` (expects the receiver first), the messages of `TestLowering` and of `funcLit`; look through the other backend files that name `IrParameterKind`
- in: Go names of `context(l: Log) fun work()` beside `fun work(l: Log)`, exported names and `api.txt`; `suspend` functions and `path:` libraries compared with the JVM
- in: callable references stay refused by Kotlin 2.5 without a flag; a message of ours
- in: `ContextParameters.kt` and its goldens shrink to what is still refused

## Acceptance criteria
- [x] Decision of the owner (2026-12-29: yes)
- [x] The output of JVM Kotlin 2.5.0 for all forms of the golden `context_parameters_unsupported` that Kotlin allows
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: text handed to the coordinator)

## Completion note
2026-12-29. Context parameters are supported (ADR-0070).

- `ContextParameterLowering` is the first pass: a context becomes an ordinary parameter (origin `CONTEXT_PARAMETER`), an unnamed one `_` or a name from its type when something reads it. The kind `Context` does not reach any other pass.
- Stdlib: `contextOf<T>()` and `context(a, ..) { }` for one to six values, as in Kotlin.
- Library headers write inferred function types with contexts. Checked with the golden `context_parameters_library` (also compiled against its header) and with a `path:` library: `suspend`, defaults that read private declarations of the library, `inline` with a reified type.
- Audit of the backend files that name `IrParameterKind`: only `IrToGo.storedAs` and the test for `main(args)` needed a change. `FreshCollectionTypes`, `WiderElementLowering`, `GoSliceFieldLowering`, `OwnedMaps` and `GoCalls` ask about stdlib functions and Go stubs, which have no contexts, or do nothing when the receiver is not first.
- The checks of P-801 are gone (`ContextParameters.kt`, the parts in `DestructuringCascade` and `ImportDiagnostics`). Kotlin's two checkers of context parameters now run in `UserCheckers`, before fir2ir: as platform checkers they did not see function bodies, and `context(l: Log) val z = 1` in a function compiled.
- Still refused: callable references (message with the lambda to write), `x[i] += v` with a contextual `get` or `set` (Kotlin 2.5 drops the contexts, kotlinc crashes on it), a context on a test, a hook or `main`, and the positions that Kotlin refuses.
- Deviation from the JVM: `context(l: Log) fun work()` beside `fun work(l: Log)` compiles, with the clash warning of ADR-0047; the JVM has one signature for both.
- Kotlin 2.5 itself fails with an internal error on `fun pick(b: Boolean): Step = if (b) next else { n -> work("x"); n }`, where `Step` is a function type with a context and the lambda calls a contextual function; `gokt` shows that as `internal compiler error` with the place. A local `val` of the type avoids it.
- Goldens: `context_parameters`, `_library`, `_suspend`, `_values`, `context_parameter_types`, `_names`, `_operators` (output of JVM Kotlin 2.5.0), `context_parameters_unsupported`, `_positions_unsupported`, `_references_unsupported`, `_index_unsupported`, `_test_unsupported`. `context_parameter_types_unsupported` and `context_parameters_way_out` are removed.
- Sample projects (P-337): the nine showcase projects give byte-identical Go with and without the change, `go vet` clean. `3d-transform` needs `[r, h]` for `(r, h)` in `Teapot.kt` first (Kotlin 2.5, P-514).
- Verification: `goldenTest` 1234 passed, 0 failed, 0 skipped; `:compiler:frontend-bridge:test`, `:compiler:backend:test`, `:compiler:driver:test` and `:stdlib:checkStdlib` without a failure; every running golden except the library one also compared with the JVM under `--prod`. e2e, interop, launcher and Gradle plugin tests are left to the batch gate.
