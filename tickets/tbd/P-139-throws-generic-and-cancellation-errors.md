# P-139 · `@Throws` on generic functions, cancellation as context errors

| Field | Value |
|---|---|
| Stage / WP | post-POC, split from P-133 |
| Depends on | — |
| Route | scout |
| Spec | docs/adr/0030-export-to-go.md (#5, #6), docs/open-questions.md (Q407, Q416) |

## Goal
A `@Throws` function may be generic, and a Go caller can use `errors.Is(err, context.DeadlineExceeded)` for timeouts that the Kotlin body raised.

## Scope
- in: the `(T, error)` wrapper of a generic top-level function or a member of a generic final class (type parameter list on the wrapper, explicit type arguments on the body call; `codegen/GoThrows.kt`, `generics.typeParams`), also for `suspend`; `TimeoutCancellationException` / cancellation of an inner job inside a `@Throws suspend` body mapped so that `errors.Is` holds for the context error and the exception stays the `Unwrap` cause (ADR-0030 #6)
- out: `@Throws` on interface / open / abstract members, overrides, `inline` (decision #5 D stays)

## Acceptance criteria
- [ ] golden `export_throws_generic` (the diagnostic of `export_throws_unsupported` for `get`, `fetchFirst`, `first` goes away); interop case with a Go caller of a generic wrapper
- [ ] interop `export_suspend`: `errors.Is(err, context.DeadlineExceeded)` for `withTimeout` inside the body
- [ ] ADR-0030 #5 / #6, dialect.md, docs site updated; Q407 and Q416 set to `resolved (P-139)`
- [ ] Definition of Done (CLAUDE.md) satisfied
