# P-32 · `Mutex` and `withLock`

| Field | Value |
|---|---|
| Stage / WP | S7.6 (plan) |
| Depends on | P-28 |
| Route | drone |
| Spec | docs/adr/0029-coroutines-on-goroutines.md (section 8) |

## Goal
`kotlinx.coroutines.sync.Mutex` on `sync.Mutex` with an inline `withLock` that unlocks on every way out.

## Scope
- in: `Mutex()`, `lock()`, `unlock()`, `tryLock()`, `isLocked`, inline `withLock { }` (value-returning)
- out: `Semaphore`, cancellable lock (ADR-0029 Open decision 7)

## Deliverables
- `stdlib/src/kotlinx/coroutines/sync/Mutex.kt`
- golden `mutex` (counter incremented by many coroutines under `-race`; exception inside `withLock` unlocks; `return` from inside `withLock`)

## Acceptance criteria
- [x] golden `mutex` passes under `-race`; the final count is exact
- [x] an exception or non-local return in the block releases the lock (test)
- [x] no leftover call to `withLock` in the output
- [x] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [x] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
A bare `defer m.Unlock()` unlocks at the end of the function; use the try/finally lowering or a func literal with defer.

## Completion note
- Date: 2026-12-03
- Summary: `stdlib/src/kotlinx/coroutines/sync/Mutex.kt`: `class Mutex` (`new(sync.Mutex)`, `lock()` suspend and not cancellable, `unlock()`, `tryLock()`, `isLocked`) and inline `suspend fun <T> Mutex.withLock(action: () -> T): T` (`lock()`, `try`/`finally` `unlock()`, as `use`). `compiler/backend/.../TypeMapper.kt`: `kotlinx.coroutines.sync.Mutex` is `*sync.Mutex`. `rt/mutex.go`: `MutexIsLocked` (tries the lock) with `rt/mutex_test.go`. Golden `tests/golden/mutex/` (100 coroutines counter, `return` and exception out of `withLock`, `isLocked`, `tryLock`) with `.race`.
- Deviations from ticket/spec (+ ADR link): `unlock()` is not suspend (kotlinx has it non-suspend; the ticket said suspend) (Q266); `Mutex` is a class with `Mutex()` and no `owner` parameters (Q267); `isLocked` is a snapshot (Q268); `lock()` not cancellable and not reentrant as ADR-0029 section 8 and Open decision 7 (owner: `sync.Mutex`), Q269. ADR-0029 is Accepted with decision 7 answered, no amendment needed.
- Findings / open questions added to docs/open-questions.md: Q266, Q267, Q268, Q269.
- Docs: `docs/dialect.md`, section "Coroutines: `Mutex` and `withLock` (P-32)".
- Verification: `goldenTest -Pcase=mutex -PupdateGolden` wrote `mutex.go` (no `withLock` call in the output; `gofmt -l` clean; `go vet` clean; `go run -race` clean); `goldenTest -Pcase=mutex --rerun-tasks` 3 times: PASS each time; `./gradlew check :stdlib:checkStdlib :cli:test e2eTest`: BUILD SUCCESSFUL (goldenTest 242 passed, e2e 5 passed); `cd rt && go vet ./... && go test ./...`: pass.
