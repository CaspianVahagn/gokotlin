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
- [ ] golden `mutex` passes under `-race`; the final count is exact
- [ ] an exception or non-local return in the block releases the lock (test)
- [ ] no leftover call to `withLock` in the output
- [ ] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [ ] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
A bare `defer m.Unlock()` unlocks at the end of the function; use the try/finally lowering or a func literal with defer.
