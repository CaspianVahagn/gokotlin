# P-412 · Nil prologue for exported functions that Go calls (Q903)

| Field | Value |
|---|---|
| Stage / WP | pre-beta (open-questions decisions, owner 2026-12-19) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (Nullability, Export to Go); P-346 (nil prologue) |

## Goal
A non-null collection / array parameter of a function Go can call directly is non-nil on entry, as P-346 does for lambdas and Go interface implementations (possibly silently wrong for Go callers today).

## Scope
- in: first check what the `gokt export` wrappers already normalise and record it; then the P-346 prologue (`if p == nil { p = ... }`, only where the body lets the value reach a nullable place) for exported top-level functions and members of exported classes that Go code can call.
- out: internal / private functions (Kotlin callers never pass nil).

## Solution (decided with the owner 2026-12-19)
Reuse the P-346 analysis that decides whether a prologue is needed; extend its set of Go entry points by the exported declarations.

## Acceptance criteria
- [ ] golden `export_nil_prologue` with a Go caller (test fixture) passing nil to `fun f(b: ByteArray)` / `fun g(xs: List<Int>)` that stores into a nullable and tests it: Kotlin sees empty, not null
- [ ] no prologue where the body never reaches a nullable place (golden diff shows none added elsewhere)
- [ ] Q903 closed
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-20)

- What the export wrappers already do: the `@Throws` wrapper (`(T, error)` around the unexported panicking body) and the `@GoOverloads` variants (fill omitted arguments) only change results and defaults; neither looks at a nil array / collection argument (generated `export_errors`, `export_defaults`), and a plain exported function has no wrapper at all. So nothing normalised nil.
- Summary: `GoNilReads` gets `exportedApi` (set by `IrToGo` for a non-library-mode project without a top-level `fun main`, tests excluded): `goMayCall` is true for a function or constructor that Go can name (`exported`: not `private` / local anywhere up the chain, `internal` only when the project has several packages, as `GoNaming.exportInternal`). The P-346 analysis (`needsEntry`, `readsHarmless`) is unchanged, so only a parameter whose reads reach a nullable place gets `if p == nil { p = []T{} }`.
- Test: `tests/interop/export_nil_prologue` (Kotlin library `core` + Go test calling `F(nil)`, `G(nil)`, `Store.Keep(nil)`; it fails without the change: Kotlin saw null). The golden runner cannot run a program without `main`, so the Go-caller case is an interop case (`./gradlew interopTest -Pcase=export_nil_prologue`). `Total` / `Count` (the parameter never reaches a nullable place) and the private / internal functions get no prologue. Existing golden Go unchanged (goldens are programs with `main`; see the scout report for the full run).
- dialect.md (Nullable collections, P-346 paragraph) updated. Q903 closed.
- Not done: properties of exported classes that Go may write (library classes as `goFilled` seeds) stay as before (out of scope).
