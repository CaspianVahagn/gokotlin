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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
