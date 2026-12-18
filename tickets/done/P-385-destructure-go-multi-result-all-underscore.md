# P-385 · `val (_, _) = g.readRune()` of a Go call with an `error`: no unused temporary (Q884)

| Field | Value |
|---|---|
| Stage / WP | post-POC (bug fix, from P-375) |
| Depends on | — |
| Route | drone (one-line lowering fix) |
| Spec | Q884 in `docs/close_questions.md`; `GoMultiResultLowering` (S5 Go interop, P-345) |

## Goal
A destructuring of a Go call with several values whose components are all `_` compiles: the call as a statement, its error checked.

## Scope
- in: `GoMultiResultLowering.tryRewrite`, the Go stub call with 2..3 results and no named component.
- out: Q885 (twin call through a type parameter, performance only).

## Deliverables
- `compiler/backend/.../lower/GoMultiResultLowering.kt`: no component and the temporary unread -> the call replaces the temporary.
- golden `go_multi_result_destructure_unused`.

## Acceptance criteria
- [x] golden `go_multi_result_destructure_unused`: `val (_, _) = g.readRune()` is `rt.Must2(g.ReadRune())`, `go vet` clean, EOF still throws.
- [x] Definition of Done (CLAUDE.md) satisfied.

## Completion note
- Date: 2026-12-18
- Summary: `tryRewrite` gave up when the destructuring declared no component, so the IR temporary stayed and printed as `_t1 := rt.Must2(g.ReadRune())`, never read ("declared and not used"). Now, when nothing reads the temporary, the call replaces it as a statement: `rt.Must2(g.ReadRune())` (values dropped, error still thrown).
- Deviations: none. Created and closed in one step (owner: "start with Q884").
- Findings: none.
- Verification: `./gradlew goldenTest -Pcase=go_multi_result_destructure_unused` PASS (stdout `2 / l / eof`, gofmt, vet); `./gradlew goldenTest` 627 passed, 0 failed, 0 skipped, no other golden changed.
