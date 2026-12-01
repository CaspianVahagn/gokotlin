# S3-24 · Delegation follow-ups: top-level `by lazy`, lazy modes

| Field | Value |
|---|---|
| Stage / WP | S3.16 follow-up (plan) |
| Depends on | S3-16, S1-09 |
| Route | drone |
| Spec | docs/spec/04-type-system.md#type-mapping-decision |

## Goal
Make `by lazy` work for top-level properties and with the `LazyThreadSafetyMode` argument, which S3-16 left out (Q122).

## Scope
- in: `val x by lazy { ... }` at file level (a package variable `x_` set by its initialiser, read through `x_.Get()`); `lazy(mode, initializer)` with `LazyThreadSafetyMode.SYNCHRONIZED` (the default), `NONE` (no lock in rt) and `PUBLICATION`.
- out: other property delegates (`observable`, `map`, user `getValue`): a diagnostic stays (a separate ticket if wanted).

## Deliverables
- `stdlib/src/kotlin/Lazy.kt` – `LazyThreadSafetyMode` enum and the `lazy(mode, init)` overload (`@GoIntrinsic`)
- `rt/lazy.go` – a `NONE` constructor without the lock (`NewLazyUnsynchronized`), `rt/lazy_test.go` for it
- `compiler/backend/.../IrToGo.kt` – top-level delegated property (`property()` reports it now)
- `tests/golden/delegation_top.kt` + `.out` + `.go` (new), `docs/dialect.md` "Delegation and `lazy`" updated

## Acceptance criteria
- [ ] `val top by lazy { ... }` at file level: the initialiser runs once, on the first read (`.out` shows it)
- [ ] `lazy(LazyThreadSafetyMode.NONE) { }` compiles to the unlocked rt constructor
- [ ] `delegation_unsupported` golden: the top-level diagnostic is removed, the other delegates still reported
- [ ] `cd rt && go test -race ./...` green
- [ ] `./gradlew check :stdlib:checkStdlib` green; gofmt/vet clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Top-level property initialisers run in dependency order in Go (docs/dialect.md, S1-09): a lazy read before its variable is set is a nil pointer; decide whether the variable is initialised eagerly with a `NewLazy` (preferred, no ordering issue).
- `PUBLICATION` may be implemented as `SYNCHRONIZED` (a stronger guarantee), documented.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->

## Completion note
- Date: 2026-12-01
- Summary: closed by S3-28. Top-level `val x by lazy` (S3-24 progress note: `IrToGo.property`, golden `delegation_top`); `rt.NewLazyUnsynchronized`
  (rt/lazy.go, tests); `lazy(LazyThreadSafetyMode.SYNCHRONIZED / PUBLICATION / NONE, init)` (S3-28: rt enum, `stdlib/src/kotlin/Lazy.kt`);
  the top-level initializer of an inlined `lazy(mode, init)` is converted by `ReturnableBlocks.lowerBuilt` (the "return from an enclosing function
  inside a lambda" that S3-24 found). Golden `delegation_top` has the three modes at top level.
- Deviations from ticket/spec (+ ADR link): `PUBLICATION` is the locked Lazy (stronger than Kotlin's contract, as the ticket allowed; documented in
  dialect.md "Delegation and `lazy`"). The rt enum instead of a generated one (S3-28).
- Findings / open questions added to docs/open-questions.md: Q122 resolved.
- Verification: `mise exec -- ./gradlew check :stdlib:checkStdlib` BUILD SUCCESSFUL (119 goldens); `cd rt && go test -race ./...` green.
