# S3-16 · Interface delegation `by`, `lazy`

| Field | Value |
|---|---|
| Stage / WP | S3.16 (plan) |
| Depends on | S3-05 |
| Route | drone |
| Spec | docs/spec/04-type-system.md#type-mapping-decision |

## Goal
Compile `class C(b: I) : I by b` to forwarding methods and `by lazy {}` to a `sync.Once`-based rt wrapper.

## Scope
- in: interface delegation (forward every non-overridden interface method, including S3-05 defaults, to the delegate field), explicit overrides win, delegate expression stored in a hidden field; `val x by lazy { ... }` -> `rt.Lazy[T]` with `Get()` using `sync.Once`; thread-safe default, `LazyThreadSafetyMode.NONE` variant skips Once.
- out: user-defined property delegates (`getValue/setValue`), `Delegates.observable/vetoable`, `by map` (post-POC; record in dialect.md as unsupported with diagnostic); class (non-interface) delegation (not Kotlin).

## Deliverables
- `tests/golden/delegation.kt` + `.out` + `.go` (new) – delegation with override, lazy evaluated once, lazy in object (S3-03)
- `rt/lazy.go` (new) – `type Lazy[T any]`, `NewLazy`, `Get`; `rt/lazy_test.go` (concurrent Get computes once, `go test -race ./...`)
- `stdlib/src/kotlin/Lazy.kt` (new) – `lazy` intrinsic mapping
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/DelegationLowering.kt` (new)
- `docs/dialect.md` – "Delegation and lazy"

## Acceptance criteria
- [ ] `class C(b: Base) : Base by b` emits forwarding methods calling `c.b.M()` for all interface methods not overridden
- [ ] lazy initialiser runs on first access only (counter in `.out` shows 1)
- [ ] exception thrown in lazy initialiser propagates and is retried on next access (Kotlin semantics) -- or documented deviation
- [ ] `go test -race ./...` green in rt/
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Generic `Lazy[T]` depends on Go generics (S3-13 ADR); rt itself is plain Go.
- Delegated interface calls on a nil delegate -> NullPointerException via S4-03 conversion.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `class C(b: I) : I by b`: the IR has the delegate field (origin DELEGATE) and the DELEGATED_MEMBER forwarders. `ClassLowering` initialises the delegate field from the constructor expression, `ClassCodegen` declares it as a struct field (`base_`), reads it in `fieldTarget`, and emits the forwarders through the method path (`func (w *Wrap) Twice() string { return w.base_.Twice() }`). `val x by lazy {}` is the property's backing field `x_ *rt.Lazy[T]` (set in the constructor, `rt.NewLazy(func() T {...})`), and its getter is `c.x_.Get()`: `DelegationLowering` (new, after `DataClassLowering`) replaces the stdlib `getValue` call of the getter (whose property-reference argument has no Go form) by the read of `Lazy.value`. `TypeMapper` maps `kotlin.Lazy<T>` to `*rt.Lazy[T]`. Stdlib: `stdlib/src/kotlin/Lazy.kt` (`lazy` and `Lazy.value` as `@GoIntrinsic`, `getValue` as the frontend operator). `rt/lazy.go` with `rt/lazy_test.go` (value, retry after panic, concurrent first read computes once; `go test -race`). Goldens `delegation` (run) and `delegation_unsupported` (diagnostics for another delegate and for a top-level `by lazy`), both in LineCoverageTest for `delegation`. `docs/dialect.md`: "Delegation and `lazy`".
- Deviations from ticket/spec (+ ADR link):
  - `rt.Lazy` uses a mutex and a done flag, not `sync.Once`: a `sync.Once` counts a panicking initialiser as done, so the retry of Kotlin's `lazy` would not happen. Kotlin's default is synchronized, which a mutex matches.
  - The delegate field is named after the interface (`base_` for `Base`), not after the constructor parameter; the forwarders are the IR's DELEGATED_MEMBER bodies, so `forwarder()` was not reused.
  - `DelegationLowering` is a separate pass (the ticket's name); `LazyThreadSafetyMode` variants, a top-level `by lazy`, and the Kotlin-level retry test are not done (Q121, Q122).
- Findings / open questions added to docs/open-questions.md: Q121, Q122
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=delegation` and `-Pcase=delegation_unsupported` PASS; `mise exec -- ./gradlew check :stdlib:checkStdlib` 97 passed, 0 failed (BUILD SUCCESSFUL); `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` clean.
