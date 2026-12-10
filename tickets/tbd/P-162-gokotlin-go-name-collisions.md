# P-162 · Name collisions between `go.*` bindings and `gokotlin.*` libraries (GK-021, GK-030)

| Field | Value |
|---|---|
| Stage / WP | stdlib ext / diagnostics, genki findings 2026-12-10 |
| Depends on | P-160 (`background()` result nullability) |
| Route | major (owner 2026-12-10: compiler / runtime work goes to the major) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-021 / GK-030"; `stdlib/ext/concurrent/Concurrent.kt`, `stdlib/ext/http/Http.kt` |

## Goal
`import go.context.*` + `import gokotlin.concurrent.*` + `import gokotlin.http.*` with `background()` and `5.seconds` no longer give an unreadable ambiguity.

## Scope
- in: `Int.seconds` (and siblings) declared once in one `gokotlin.*` package that both `http` and `concurrent` use, so star-importing both is not ambiguous. Check what other duplicate declarations exist across `stdlib/ext`.
- in: `background()`: remove the duplicate from `gokotlin.concurrent` if the Go binding (non-null after P-160) is equivalent, or otherwise resolve; document the choice.
- in: ambiguity diagnostics list fully qualified candidates (`gokotlin.concurrent.background(): Context` vs `go.context.background(): Context?`) and suggest an explicit import.

## Acceptance criteria
- [ ] golden/e2e with all three star imports using `background()` and `5.seconds` compiles
- [ ] diagnostic golden showing the qualified ambiguity message for a remaining real clash
- [ ] docs updated; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
