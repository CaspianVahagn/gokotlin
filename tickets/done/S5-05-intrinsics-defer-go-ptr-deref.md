# S5-05 · Intrinsics: defer, go, ptr, deref

| Field | Value |
|---|---|
| Stage / WP | S5.4 (plan) |
| Depends on | S1-07 |
| Route | drone |
| Spec | docs/spec/06-go-interop.md#interop-intrinsics-s5-05-s5-06 |

## Goal
Support `defer {}`, `go {}`, `ptr(x)` and `deref(p)` as compiler intrinsics emitting the Go constructs.

## Scope
- in: runtime-free stubs in the gokotlin stdlib: `defer(block: () -> Unit)`, `go(block: () -> Unit)`, `ptr<T>(x: T): T`, `deref<T>(p: T): T`
- in: mapping per spec table: `defer func() { ... }()`, `go func() { ... }()`, `&x`, `*p`
- in: `defer` runs at function exit in LIFO order, closure captures per S1-07
- out: `Chan`/`select` (S5-06); `goErrors {}` (post-POC); structured concurrency (S7)

## Deliverables
- stdlib intrinsic declarations (new), intrinsic lowering in the Go backend
- `tests/golden/defer.kt`, `.out`, `.go`; `tests/golden/ptr_deref.kt`, `.out`

## Acceptance criteria
- [ ] Golden `defer` passes: multiple defers LIFO, defer capturing a variable, defer in loop, defer + recovered panic
- [ ] Golden `ptr_deref` passes: `ptr(x)` of a local, mutation through pointer visible
- [ ] Golden `go_block` using `sync.WaitGroup` (via stub or rt) passes and `go run -race` / `go test -race` is clean
- [ ] Expected `.go` shows direct `defer func() {...}()` with no wrapper helper
- [ ] `./gradlew goldenTest` passes
- [ ] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Pitfalls: `defer` evaluates arguments at defer time, lambdas don't: document; `ptr(x)` forces x onto heap (escape) and the variable must be addressable; `deref` of nil panics with a Go nil-deref trace (mapping via //line).
- Intrinsic must reject non-lambda arguments with a diagnostic.
- Add to docs/dialect.md.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-02
- Summary: `stdlib/src/gokotlin/Interop.kt` (package `kotlin`, so `defer`, `go`, `ptr`, `deref` need no import): `class Ptr<T>`, `ptr`/`deref` as `&$0` / `*$0` templates, `Ptr<T>.set(value)` as `*$0 = $1` (`into`), and bodyless `defer(block)` / `go(block)` for the statements. `IrToGo.callStatement` emits `Defer` / `Go` with the lambda's `funcLit` called at once (`lambdaStatement`); `IrToGo.call` rejects `defer`/`go` used as a value, and `ptr` of a non-variable. `TypeMapper.pointerType`: `Ptr<T>` is `*T`. `stdlib/src/gokotlin/Sync.kt`: `gokotlin.sync.WaitGroup` (`*sync.WaitGroup`, `new(sync.WaitGroup)`, `Add`/`Done`/`Wait`), mapped in `TypeMapper.mapFq` as `StringBuilder` is. Goldens: `defer` (LIFO, captured variable, loop, defer during a panic caught by the caller), `ptr_deref` (`ptr` of a `var`, write through `set`, read after the variable changes), `go_block` (three goroutines, each writes its own element, `WaitGroup`), `interop_unsupported` (`.err`: lambda argument, `ptr` of a non-variable, `defer` in a `try`, `defer` as a value). `LineCoverageTest` has the three goldens. `docs/dialect.md`: "Interop intrinsics (S5-05)".
- Deviations from ticket/spec (+ ADR link): (1) the declarations are in a new file `stdlib/src/gokotlin/Interop.kt` with `package kotlin`, not in `Intrinsics.kt`: that file is the `gokotlin.internal` annotation, and the spec table has unqualified `defer { }` / `ptr(x)`. (2) `ptr<T>(x: T): T` of the ticket cannot be `&x` with a value type, so `ptr<T>(x: T): Ptr<T>` and `deref<T>(p: Ptr<T>): T`; the mutation the golden needs is `p.set(v)` (a Kotlin call cannot be assigned). (3) `defer` in a `try` block is a diagnostic (not in the ticket; Q151). (4) `WaitGroup` is a stub class over the Go type, not an `rt` helper (no `rt` code was needed). (5) The runner has no `-race` flag: `go_block` was checked by `go run -race .` in `build/golden/golden/go_block` (no DATA RACE, output `0 1 4`), and no `rt` race test was added because the code under test is generated (Q150). `defer` / `go` / `ptr` / `deref` are the stdlib intrinsics of the spec only; the Chan/select part is S5-06.
- Findings / open questions added to docs/open-questions.md: Q150 (no `-race` in the runner), Q151 (`defer` in a `try`), Q152 (`ptr` of a field or an element).
- Verification: `./gradlew check :stdlib:checkStdlib` pass (131 goldens); `./gradlew goldenTest -Pcase=defer|ptr_deref|go_block|interop_unsupported` pass; `gofmt -l` and `go vet` clean on each generated case (run by the golden runner); `go run -race .` clean for `go_block` and `defer`.
