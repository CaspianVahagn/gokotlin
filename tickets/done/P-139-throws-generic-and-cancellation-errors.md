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
- [x] golden `export_throws_generic` (the diagnostic of `export_throws_unsupported` for `get`, `fetchFirst`, `first` goes away); interop case with a Go caller of a generic wrapper
- [x] interop `export_suspend`: `errors.Is(err, context.DeadlineExceeded)` for `withTimeout` inside the body
- [x] ADR-0030 #5 / #6, dialect.md, docs site updated; Q407 and Q416 set to `resolved (P-139)`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-08
- Summary: `@Throws` on a generic top-level function and on a member of a generic final class (also `suspend`): `GoNames.throwsProblem` no longer rejects them; `IrToGo.throwsWrapper` gives the wrapper the type parameter list of the body and `GoThrows.wrapperBody` passes it as explicit type arguments (`return rt.Try(func() T { return first[T](xs) })`); a member of a generic class needs nothing more (the receiver `*Box[T]` carries the parameters). Still an error, with a new text: a member function with type parameters of its own (lifted to a Go function), `inline`, interface / open / abstract members, overrides. Q416: `rt.TryCtx` / `TryCtxErr` return a `cancelledError` for a CancellationException of a still-live ctx (`Unwrap` is the exception, `Is` holds for `context.DeadlineExceeded` for a `TimeoutCancellationException`, `context.Canceled` otherwise); `rt.MustCtx` / `CheckCtx` throw the original exception again. Goldens: `export_throws_generic` (new; `.go` blessed and reviewed, `.out` by hand), `export_throws_unsupported` (`get`, `fetchFirst`, `first` removed, one case for the member with type parameters of its own, `.err` edited by hand). Interop: `export_errors` (generic wrapper from Go, from Kotlin of another package, method of a generic class), `export_suspend` (`errors.Is(err, context.DeadlineExceeded)` for `withTimeout` in the body, `context.Canceled` for a thrown CancellationException, generic suspend wrapper). rt table tests added. Docs: ADR-0030 amendment, `docs/dialect.md`, docs site `interop/export-to-go.mdx`, `decisions/export-to-go.md` (not published: the sentinel publishes).
- Deviations from ticket/spec (+ ADR link): ADR-0030 amendment (P-139); a generic member function (own type parameters) of a final class keeps a diagnostic (clearer text), the ticket named only top-level generic functions and members of generic classes.
- Findings / open questions added to docs/open-questions.md: none new; Q407 and Q416 resolved (P-139). Noticed, not touched: `fun <V> f(...): V = m[k] ?: throw ...` hits `_t1.Value undefined (type *V ...)` (generic nullable elvis), and a generic `K` used with `indexOf` / as a map key is not `comparable` in the Go output.
- Verification: `(cd bind && go vet ./... && go test ./...)` pass; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` pass; `./gradlew goldenTest -Pcase=export_throws_generic` / `export_throws_unsupported` / `export_suspend` pass; `./gradlew interopTest` 9 passed; `./gradlew :compiler:driver:test :compiler:backend:test :cli:test` pass.
