# P-34 · `context.Context` into Go library calls from suspend functions

| Field | Value |
|---|---|
| Stage / WP | S7.4 (plan) |
| Depends on | P-29, P-19 |
| Route | scout |
| Spec | docs/adr/0029-coroutines-on-goroutines.md (section 4, Open decision 4) |

## Goal
A suspend function can pass its coroutine context to Go functions that take `context.Context`, so that blocking Go calls (HTTP, DB) are cancelled with the coroutine.

## Scope
- in: how bind stubs show `context.Context` today (check ADR-0009 / ADR-0025; Q250 asks), `goContext()` / `currentCoroutineContext().asGo()` usable as the Go argument, golden with `net/http` request (httptest server) cancelled by `withTimeout`
- in (only if the owner chooses option 4(b)): gokt-bind emits first-parameter-`context.Context` functions as `suspend` with automatic ctx behind a `gokt.yaml` flag
- out: the S6.6 export of suspend functions (P-01)

## Deliverables
- stdlib edit, possibly `bind/` change, golden `ctx_http`, dialect.md

## Acceptance criteria
- [ ] a blocked HTTP call is cancelled by the surrounding `withTimeout`, the Go error becomes the `CancellationException` / `GoError` documented in the ticket
- [ ] without opt-in nothing changes for existing programs
- [ ] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [ ] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
Depends on the owner's answer to Open decision 4.
