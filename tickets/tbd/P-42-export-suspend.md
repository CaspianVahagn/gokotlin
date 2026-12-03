# P-42 · Export 6: `suspend` functions seen from Go

| Field | Value |
|---|---|
| Stage / WP | S6.6 (plan) |
| Depends on | P-37, P-39 (if decision #6 maps cancellation to `ctx.Err()`), ADR-0030 decision #6 (owner) |
| Route | scout |
| Spec | docs/adr/0030-export-to-go.md (section 7), ADR-0029 (section 1, 4), plan S6.6 |

## Goal
A Go caller invokes `suspend fun` as `F(ctx, ...)` with its own context, cancellation and deadlines work through the export, and Go can implement `suspend` interface methods.

## Open decisions
| # | Question | Options | Assumed (recommendation) |
|---|---|---|---|
| 6 | Cancellation at the export boundary | A `ctx.Err()` in the `@Throws` wrapper; B the `CancellationException` itself; C `suspend` requires `@Throws` | A |

## Scope
- in: tests and fixes: `Fetch(ctx, n)` with `context.Background()`, `WithTimeout`, `WithCancel` mid-call (a `delay` inside returns promptly; the panic or the error is the agreed one); `suspend` interface method implemented by a Go type (`Fetch(ctx, n)`), and a Kotlin suspend function value parameter written in Go as `func(ctx context.Context, x int) int`; `suspend` extension / member of a final class; `@Throws suspend` wrapper per decision #6; `go test -race` on the interop case; scope builders are not part of the export (a `CoroutineScope` receiver in a public signature is a diagnostic or `*rt.Scope`: decide in the ticket, default diagnostic).
- out: `Flow` / `Channel` in signatures (Go `chan` forms exist, tested by P-40's table only if trivial).

## Deliverables
- `tests/interop/export_suspend/` (Kotlin library + Go test under `-race`), `tests/golden/export_suspend` (`.go` shape).
- `docs/dialect.md` "Export to Go": suspend; mention that the consumer must pass a live `ctx`.

## Acceptance criteria
- [ ] Cancelling the context during `Fetch` unwinds the Kotlin coroutine; the Go caller sees the error / panic of decision #6 and `errors.Is(err, context.Canceled)` holds for option A.
- [ ] A Go implementation of a `suspend` interface method is called from Kotlin with the caller's context.
- [ ] `go test -race ./...` clean in the case.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
`suspend` export already compiles to `func Fetch(ctx context.Context, n int) int` (spike).

<!-- On completion: append the Completion note (see TEMPLATE), git mv to tickets/done/, tick it in tickets/README.md -->
