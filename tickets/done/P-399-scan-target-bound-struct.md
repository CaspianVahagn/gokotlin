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
- [x] decision recorded (ADR-0055 amendment or a won't-fix entry with the reason)
- [x] (not changed: won't fix; golden `ptr_go_struct_variable` pins the decided forms) if changed: golden showing `Scan(createdAt)` (or the chosen form), realworld allocs per request re-measured
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-19
- Summary: design check, decided **won't fix as a compiler change**. `ptr(v)` is the address of the variable for every type (`Ptr<Time>` is `**time.Time`, TypeMapper.pointerType), so `&createdAt` is what the program asked for; `database/sql` fills a `**time.Time` by reflection (`reflect.New`), which costs two allocations per time column and row (measured with a Go probe: 100 rows x 2 time columns, `Scan(&a, &b)` 908 allocs/op 70 us, `Scan(a, b)` 508 allocs/op 30 us). Passing `v` for `ptr(v)` is unsafe without knowing the callee: a variable declared before a row loop gets every row written into one struct (`2 2 2` instead of `0 1 2`), `errors.As(err, pe)` panics (and `go vet` rejects it), `ptr` of a parameter would write into the caller's struct, a typed `Ptr<Time>` parameter needs `**T`. The Go form already exists in the dialect: pass the struct itself, `rows.scan(ptr(id), createdAt)` is `r.Scan(&id, createdAt)` (P-270 keeps a struct with a pointer-receiver method a pointer in an `any`). Golden `ptr_go_struct_variable` pins both forms (into `any`, the struct itself and `Scan`'s shape, a typed `Ptr<Time>` parameter, a `var` reassigned after `ptr`, a `val`, a field, `errors.As`, a value class with several properties: `&s`, a `*Span`).
- Deviations from ticket/spec (+ ADR link): no compiler change, so no realworld re-measure; expected effect of the source change in gokt-realword (`ptr(createdAt), ptr(updatedAt)` -> `createdAt, updatedAt` in `sqlite/Queries.kt`, six queries): -2 allocations per time column and row (`Rows_listRow`: -4 per row). Decision in [ADR-0055](../../docs/adr/0055-struct-values.md) "Amended in P-399", CHANGELOG Won't fix row P-399, `docs/dialect.md` (Interop intrinsics bullet). Docs site pages to update: `interop/pointers.mdx` ("When you do not need `ptr`": the `scan(createdAt)` example and the cost of `ptr` of a struct), `interop/dsl/sql.mdx` (a `Time` column: pass the struct), `reference/agents.mdx` (pointer rule).
- Findings / open questions added to docs/open-questions.md: Q980 (`queryValue<Time>` scans through `**time.Time`; a NULL becomes a nil non-null `Time`, against its KDoc), Q981 (no hint towards the cheaper form; a warning needs Q668's destination hint).
- Verification: `goldenTest -Pcase=ptr_go_struct_variable` PASS; every golden whose `.kt` calls `ptr(` (`sql_dsl`, `ptr_param_escape_warning`, `ptr_inline_param`, `docs_interop_examples`, `reified_zero_value_class`, `bytearray_any_boundary`, `ptr_deref`, `ptr_field_index`, `reified_zero_value`, `interop_unsupported`, `ptr_inline_param_errors`, `local_shadows_parameter`) and `go_struct_value_to_any` PASS, no `.go` changed; `:compiler:backend:test` pass.
