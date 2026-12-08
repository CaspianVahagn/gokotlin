# P-125 · Readable Go for `const val` arguments and `Mutex.withLock`

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by koktbench (Q482) |
| Depends on | — |
| Route | scout |
| Spec | CLAUDE.md DoD 3 (readable output) |

## Goal
The generated Go reads like hand-written Go: a `const val` is referenced by name, and `withLock` on `go.sync.Mutex` / `RWMutex` uses `Lock(); defer Unlock()`.

## Scope
- in: references to a top-level / companion `const val` emit the Go const name instead of the inlined literal (Kotlin's constant folding is undone where the const is used as-is; concatenations of consts may stay folded); `withLock { }` lowered to `mu.Lock()` + `defer mu.Unlock()` inside a function literal or, when the block is the whole remaining function body, directly; non-local `return` from the block stays correct
- out: other inline-function shapes (`for { ...; break }` wrappers elsewhere: separate ticket if found)

## Acceptance criteria
- [ ] golden `const_reference` (string and int consts used as arguments: Go refers to the const name) and `sync_withlock_readable` (value result, early return, nested locks); outputs unchanged, `-race` clean
- [ ] koktbench-like `Db.kt` (a multi-line SQL const passed to `db.exec`) contains the SQL text once in the Go output
- [ ] Q482 resolved; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-08
- Summary: (1) `Mutex.withLock` / `RWMutex.withLock` / `withRLock` are written as `return try { block() } finally { unlock() }` so the inlined body has no `return` inside the try: the `for { ...; break }` wrapper is gone; IrToGo's try lowering makes a finally block that is one call without arguments on a lowering temporary or `this` a plain `defer _t1.Unlock()` (`deferFinally`). Result: `mu.Lock(); func() { defer mu.Unlock(); ... }()`. (2) fir2ir folds const reads; new bridge pass `ConstReferences` puts a read of a top-level String/Int/Long/Boolean `const val` back as the property getter call (found through `IrConst.wasInlined` + the source text at its offsets), which prints as the Go constant's name. Goldens const_reference, sync_withlock_readable (race-clean via go run -race); int_consts, int64_semantics, toplevel_props, concurrent_sync re-blessed; launcher Go (gokt/) re-synced (`launcherSync`). Q482 resolved.
- Deviations from ticket/spec (+ ADR link): The Kotlin internal `wasInlined` is listed in ADR-0001 ("Added in P-125"); the pass is fail-safe (consts stay folded). Checked with the JVM CLI on a copy of the koktbench app: `Db.go` has `db.Exec(SCHEMA)` and the text once. Limits: constants of a companion/object, Char/Double constants, constants in annotations and in other const initializers stay folded (documented in dialect.md); the func literal around the lock body stays (a whole-function `defer` was not done).
- Findings / open questions added to docs/open-questions.md: none new
- Verification: `./gradlew build goldenTest` (all golden cases green), `./gradlew check`, `(cd rt && go vet ./... && go test ./...)`
