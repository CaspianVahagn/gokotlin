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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
