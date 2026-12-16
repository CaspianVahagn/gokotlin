# P-350 · Go structs held by value: `time.Time` and other immutable Go value types (ADR-0055 phase 4, Q790)

| Field | Value |
|---|---|
| Stage / WP | post-POC (gokt-realword RW-15, P-332 follow-up) |
| Depends on | P-332 (ADR-0055 accepted), P-310 (explicit pointers, `GoOut`, `GOKT-PTR001`) |
| Route | research (type list) -> major (binder, stubs, backend) |
| Spec | ADR-0055 §3, ADR-0009 (stubs, `recv = "value"`), Q790, P-310 |
| Release | **0.11.0** (Go signatures of existing code change from `*T` to `T`) |

## Goal
`class ArticleRow(val createdAt: Time)` is `CreatedAt time.Time` in Go and `unix(...)` is not boxed (measured: 136 -> 72 allocs for 64 rows).

## Scope
- in:
  - Which Go struct types are values: a curated list in the binder (`time.Time`, `net/netip.Addr`, `netip.Prefix`, `netip.AddrPort`; candidates from a survey of the standard library: all methods with value receivers except the decoding family `Unmarshal*` / `GobDecode` / `Scan`, no exported fields) plus `gokt.yaml` `bind.values` (Q814 decides the default list and whether a heuristic is allowed).
  - Stubs: the class carries `@GoName(recv = "value")` (the existing marker of named non-struct Go types); the constructor / `copy()` forms adapt.
  - Backend: properties, parameters, results, locals, elements of such a type are the value; `T?` the box (or `rt.Opt[T]` where P-348's rule applies); a Go function result / field read is no longer `rt.Ptr(...)`.
  - A pointer-receiver method (`t.unmarshalJSON(b)`) on an addressable place (`var`, property: `&row.CreatedAt`), reported on a `val` or another expression; an out-parameter use requires P-310's `x.ptr` (`GOKT-PTR001` names the fix).
- out: Kotlin value classes (P-347), mutable Go structs (stay pointers, D11).

## Acceptance criteria
- [ ] Survey table (standard library types that qualify, with the method-receiver evidence) in the completion note.
- [ ] goldens `go_value_struct` (field, list, map, parameter, result, nullable, `==` / `equals`, pointer-receiver call on a `var` and on a property, `json.unmarshal` / `rows.scan` with `.ptr`), `go_value_struct_unsupported` (pointer-receiver call on a `val`, out-parameter without `.ptr`).
- [ ] gokt-realword `createdAt: Time` rows: no `rt.Ptr(time...)` in the generated Go; allocs measured.
- [ ] `docs/dialect.md` (Go interop: structs), docs site (`interop/`), CHANGELOG (0.11.0 breaking), Q790 moved to `close_questions.md`.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Evidence: `docs/research/2026-12-p332-struct-values/` (`Rows`). Without P-310 a by-value field given to `scan` would be scanned into a copy and the property
would stay unchanged: silently wrong. That is why this ticket waits for P-310.
