# S4-04 · `use {}`

| Field | Value |
|---|---|
| Stage / WP | S4.4 (plan) |
| Depends on | S4-02 |
| Route | drone |
| Spec | docs/spec/05-exceptions.md#constraints |

## Goal
Lower `use {}` on `Closeable`/Go `io.Closer` to a deferred close with suppressed close errors.

## Scope
- in: `resource.use { r -> ... }` -> block with `defer` close; result of lambda returned; if body throws and `close` throws too, the close exception is added as suppressed to the primary (`addSuppressed`); if body succeeds, close exception propagates; `Closeable`/`AutoCloseable` stdlib interfaces; adapting Go `io.Closer` (`Close() error` -> throws `GoError`).
- out: Go-interop bindings declaring `io.Closer` (S5-04); `@Throws`/error-returning exports (S6, not POC); `use` on multiple resources (nest manually).

## Deliverables
- `stdlib/src/kotlin/Closeable.kt` (new) – `Closeable`, `AutoCloseable`, inline `use`
- `rt/throwable.go` – `AddSuppressed`, `Suppressed()`; `rt/suppressed_test.go`
- `tests/golden/use.kt` + `.out` (new) – close on normal exit, on exception, close failing, suppressed order
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/UseLowering.kt` (new, only if inlining `use` through S2-01 does not yield the `defer` shape)
- `docs/dialect.md` – "use"

## Acceptance criteria
- [ ] `File.use`-style resource closed exactly once in all paths (`.out` log)
- [ ] body exception + close exception: body exception propagates, `e.suppressed.size == 1`
- [ ] `return` from inside the `use` lambda closes the resource
- [ ] resource is closed before the `finally` of an enclosing try runs
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Closing order with `defer` is LIFO, matching nested `use`.
- Do not use plain `defer r.Close()` ignoring errors: need explicit recover to collect close error.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `stdlib/src/kotlin/Closeable.kt` (`AutoCloseable`, `Closeable`, inline `use` as Kotlin's own try/catch/finally with `addSuppressed`; no `UseLowering.kt`, the S4-02 try lowering gives the `defer` shape). Go side: `rt/closeable.go` (`rt.AutoCloseable`, `rt.Closeable` with `Close()`), `TypeMapper.closeableType`, `ClassCodegen.LIBRARY_SUPERTYPES`, `StdlibMembers.overridesCloseable` / `libraryCloseableName` (call of `close()` is `.Close()`), `IrToGo` call branch. `rt/throwable.go`: `AddSuppressed` (null and self rejected as on the JVM) and `Suppressed` (a copy); `rt/suppressed_test.go` table-driven. `stdlib/src/kotlin/Throwable.kt`: `addSuppressed`, `suppressed`. `tests/golden/use.kt` + `.out` + `.go`: normal exit, body throws, body and close throw (suppressed), close throws, return from the block, order before an enclosing `finally`.
- Deviations from ticket/spec (+ ADR link): the golden's blocks that only throw are written as `if (...) throw` followed by nothing (Unit), not `{ throw }`: those trigger Q144, and a block with an `Int` result discarded at statement level triggers Q143. Go `io.Closer` adaptation is not done (Q145, S5-04). The `Closeable` mapping follows the `Iterator` precedent (S3-19), not a new mechanism.
- Findings / open questions added to docs/open-questions.md: Q143, Q144, Q145
- Verification: `./gradlew goldenTest -Pcase=use` pass; full `./gradlew check` (125 cases) pass.
