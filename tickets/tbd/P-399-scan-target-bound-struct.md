# P-399 · `ptr(v)` of a bound Go struct variable is a `**T` (extra allocations in `Scan`)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, found in P-338 idle-machine run 2026-12-19) |
| Depends on | — |
| Route | major (design check first) |
| Spec | ADR-0055 (bound Go struct representation), docs/research/2026-12-alloc-leak-smells.md "Idle-machine results (2026-12-19)" |

## Goal
`var createdAt = Time(); rows.scan(ptr(createdAt))` scans into a `*time.Time` (one allocation per row and column at most), as Go code would, not into the address of a pointer.

## Scope
- in: today `createdAt := &time.Time{}; rows.Scan(&createdAt)` is a `**time.Time` (gokt-realword `gen/sqlite/Queries.go:211`, `Rows_listRow`: 15 % of all objects, mallocs per request +41 % against the reference; 3 extra allocations per time column and row). Check against ADR-0055 whether `ptr(v)` of a pointer-represented bound struct can pass `v` itself (it already is the `*T`) or whether a value representation of such locals is wanted; correctness first (`database/sql` accepts both, other APIs may not).
- out: other bound-struct representation changes not needed for this.

## Acceptance criteria
- [ ] decision recorded (ADR-0055 amendment or a won't-fix entry with the reason)
- [ ] if changed: golden showing `Scan(createdAt)` (or the chosen form), realworld allocs per request re-measured
- [ ] Definition of Done (CLAUDE.md) satisfied
